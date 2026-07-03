package com.villo.truco.solver;

import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * MCCFR con muestreo externo sobre el subjuego "una round que arranca con marcador
 * (scoreMano, scorePie)". Las utilidades terminales son probabilidades de ganar el game:
 * 1/0 si la round cerró el game (punto exacto incluido), o el valor ya resuelto del estado
 * de marcador siguiente (con la mano alternada) si la round terminó sin cerrar el game.
 */
final class SubgameSolver {

  private final int scoreMano;
  private final int scorePie;

  /** V[a][b] = prob. de que el mano de la round gane el game arrancando en (a, b). */
  private final double[][] valueTable;

  private final Map<String, Node> nodes = new HashMap<>(1 << 16);
  private final SplittableRandom rng;
  private final int[] deck = new int[Cards.DECK_SIZE];

  /**
   * Tope de infosets a materializar: acota la memoria en corridas largas. Alcanzado el tope,
   * los infosets nuevos se juegan uniforme (sin aprender) pero los ya existentes — los más
   * visitados y relevantes — se siguen refinando.
   */
  private final int maxNodes;

  SubgameSolver(final int scoreMano, final int scorePie, final double[][] valueTable,
      final long seed, final int maxNodes) {

    this.scoreMano = scoreMano;
    this.scorePie = scorePie;
    this.valueTable = valueTable;
    this.rng = new SplittableRandom(seed);
    this.maxNodes = maxNodes;
    for (int i = 0; i < Cards.DECK_SIZE; i++) {
      this.deck[i] = i;
    }
  }

  static final class Node {

    /** Acciones del infoset (códigos de RoundState; caben en byte), para el export. */
    final byte[] actions;
    final double[] regret;
    final double[] strategySum;
    /** Veces que se acumuló estrategia promedio (para filtrar el export por confiabilidad). */
    int visits;

    Node(final int[] actions) {

      this.actions = new byte[actions.length];
      for (int i = 0; i < actions.length; i++) {
        this.actions[i] = (byte) actions[i];
      }
      this.regret = new double[actions.length];
      this.strategySum = new double[actions.length];
    }

    void currentStrategy(final double[] out) {

      double positiveSum = 0;
      for (int i = 0; i < this.regret.length; i++) {
        out[i] = Math.max(this.regret[i], 0);
        positiveSum += out[i];
      }
      if (positiveSum <= 0) {
        java.util.Arrays.fill(out, 0, this.regret.length, 1.0 / this.regret.length);
        return;
      }
      for (int i = 0; i < this.regret.length; i++) {
        out[i] /= positiveSum;
      }
    }

    double[] averageStrategy() {

      final var avg = new double[this.strategySum.length];
      double sum = 0;
      for (final double s : this.strategySum) {
        sum += s;
      }
      if (sum <= 0) {
        java.util.Arrays.fill(avg, 1.0 / avg.length);
        return avg;
      }
      for (int i = 0; i < avg.length; i++) {
        avg[i] = this.strategySum[i] / sum;
      }
      return avg;
    }

  }

  void run(final int iterations) {

    for (int t = 1; t <= iterations; t++) {
      this.traverse(this.dealRound(), 0, t);
      this.traverse(this.dealRound(), 1, t);
    }
  }

  int infosetCount() {

    return this.nodes.size();
  }

  /**
   * Vuelca la política promedio a un TSV comprimido (una línea por infoset con al menos
   * {@code minVisits} acumulaciones): {@code clave<TAB>visitas<TAB>accion:prob ...}.
   * Es el "libro" consumible por el bot. Devuelve cuántos infosets exportó.
   */
  int exportPolicy(final java.nio.file.Path file, final int minVisits) {

    int exported = 0;
    try (var out = new java.io.PrintWriter(new java.io.OutputStreamWriter(
        new java.util.zip.GZIPOutputStream(java.nio.file.Files.newOutputStream(file)),
        java.nio.charset.StandardCharsets.UTF_8))) {
      out.println("# marcador (" + this.scoreMano + "," + this.scorePie
          + ") | clave: rol|claseMano|historia | visitas | accion:probabilidad");
      for (final var entry : this.nodes.entrySet()) {
        final var node = entry.getValue();
        if (node.visits < minVisits) {
          continue;
        }
        final var avg = node.averageStrategy();
        final var line = new StringBuilder(entry.getKey()).append('\t').append(node.visits)
            .append('\t');
        for (int i = 0; i < avg.length; i++) {
          if (i > 0) {
            line.append(' ');
          }
          line.append(RoundState.actionLabel(node.actions[i]))
              .append(':').append(String.format(java.util.Locale.ROOT, "%.4f", avg[i]));
        }
        out.println(line);
        exported++;
      }
    } catch (final java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    return exported;
  }

  Node node(final String infosetKey) {

    return this.nodes.get(infosetKey);
  }

  /** Estrategia promedio en el infoset del jugador al turno, o {@code null} si nunca se visitó. */
  double[] averageStrategyFor(final RoundState state) {

    final var node = this.nodes.get(state.infosetKey());
    return node != null ? node.averageStrategy() : null;
  }

  /** Como {@link #averageStrategyFor} pero con fallback uniforme, para playouts. */
  double[] playStrategyFor(final RoundState state) {

    final var average = this.averageStrategyFor(state);
    if (average != null) {
      return average;
    }
    final var uniform = new double[state.legalActions().length];
    java.util.Arrays.fill(uniform, 1.0 / uniform.length);
    return uniform;
  }

  double terminalUtilityForMano(final RoundState state) {

    return this.utilityForMano(state);
  }

  int sampleFrom(final double[] strategy) {

    return this.sample(strategy);
  }

  RoundState dealRound() {

    for (int i = 0; i < 6; i++) {
      final int j = i + this.rng.nextInt(Cards.DECK_SIZE - i);
      final int tmp = this.deck[i];
      this.deck[i] = this.deck[j];
      this.deck[j] = tmp;
    }
    final int[] manoCards = {this.deck[0], this.deck[1], this.deck[2]};
    final int[] pieCards = {this.deck[3], this.deck[4], this.deck[5]};
    return new RoundState(manoCards, pieCards, this.scoreMano, this.scorePie);
  }

  private double utilityForMano(final RoundState state) {

    final int gameWinner = state.gameWinner();
    if (gameWinner == 0) {
      return 1;
    }
    if (gameWinner == 1) {
      return 0;
    }
    // La round terminó sin cerrar el game: el pie pasa a ser mano de la próxima round.
    return 1 - this.valueTable[state.scorePie()][state.scoreMano()];
  }

  private double traverse(final RoundState state, final int traverser, final int iteration) {

    if (state.isTerminal()) {
      final double utilityMano = this.utilityForMano(state);
      return traverser == 0 ? utilityMano : 1 - utilityMano;
    }

    final int[] actions = state.legalActions();
    final var strategy = new double[actions.length];

    if (state.turn() == traverser) {
      var node = this.nodes.get(state.infosetKey());
      if (node == null && this.nodes.size() < this.maxNodes) {
        node = new Node(actions);
        this.nodes.put(state.infosetKey(), node);
      }
      if (node == null) {
        // Tope de memoria alcanzado: evaluar bajo mezcla uniforme sin acumular regrets.
        double expected = 0;
        for (final int action : actions) {
          final var child = state.copy();
          child.apply(action);
          expected += this.traverse(child, traverser, iteration) / actions.length;
        }
        return expected;
      }
      node.currentStrategy(strategy);
      final var utilities = new double[actions.length];
      double expected = 0;
      for (int a = 0; a < actions.length; a++) {
        final var child = state.copy();
        child.apply(actions[a]);
        utilities[a] = this.traverse(child, traverser, iteration);
        expected += strategy[a] * utilities[a];
      }
      for (int a = 0; a < actions.length; a++) {
        node.regret[a] += utilities[a] - expected;
      }
      return expected;
    }

    // Nodo del rival muestreado: no se crea si no existe (ahorro de memoria clave); el nodo
    // aparece cuando su dueño sea el traverser y acumula estrategia promedio desde entonces.
    final var node = this.nodes.get(state.infosetKey());
    if (node == null) {
      java.util.Arrays.fill(strategy, 1.0 / strategy.length);
    } else {
      node.currentStrategy(strategy);
      // Promediado lineal (LCFR): pondera por la iteración para que las estrategias tardías
      // (ya refinadas) dominen el promedio y la fase uniforme inicial se diluya rápido.
      for (int a = 0; a < actions.length; a++) {
        node.strategySum[a] += iteration * strategy[a];
      }
      node.visits++;
    }
    final var child = state.copy();
    child.apply(actions[this.sample(strategy)]);
    return this.traverse(child, traverser, iteration);
  }

  private int sample(final double[] strategy) {

    final double roll = this.rng.nextDouble();
    double cumulative = 0;
    for (int i = 0; i < strategy.length; i++) {
      cumulative += strategy[i];
      if (roll < cumulative) {
        return i;
      }
    }
    return strategy.length - 1;
  }

  /**
   * Cota INFERIOR de explotabilidad, estilo local best response: un agente codicioso juega
   * contra la estrategia promedio evaluando cada acción propia con rollouts y eligiendo la
   * mejor. El resultado de sus trayectorias es el valor de UNA estrategia concreta contra el
   * promedio — por definición ≤ al best response exacto — así que
   * ε̂ = max(0, BRmano + BRpie − 1) subestima la explotabilidad real. Si ε̂ es chico, ni este
   * explotador le saca ventaja al equilibrio aproximado (buena señal, no certificado).
   */
  double exploitabilityLowerBound(final int dealsPerRole, final int rolloutsPerAction) {

    final double brMano = this.greedyResponseValue(0, dealsPerRole, rolloutsPerAction);
    final double brPie = this.greedyResponseValue(1, dealsPerRole, rolloutsPerAction);
    return Math.max(0, brMano + brPie - 1);
  }

  private double greedyResponseValue(final int brRole, final int deals, final int rollouts) {

    double total = 0;
    for (int d = 0; d < deals; d++) {
      final var state = this.dealRound();
      while (!state.isTerminal()) {
        final int[] actions = state.legalActions();
        if (state.turn() == brRole && actions.length > 1) {
          int best = 0;
          double bestValue = Double.NEGATIVE_INFINITY;
          for (int a = 0; a < actions.length; a++) {
            double sum = 0;
            for (int r = 0; r < rollouts; r++) {
              final var child = state.copy();
              child.apply(actions[a]);
              sum += this.rolloutUtilityForMano(child);
            }
            final double value = brRole == 0 ? sum : -sum;
            if (value > bestValue) {
              bestValue = value;
              best = a;
            }
          }
          state.apply(actions[best]);
        } else {
          state.apply(actions[this.sample(this.playStrategyFor(state))]);
        }
      }
      final double utilityMano = this.utilityForMano(state);
      total += brRole == 0 ? utilityMano : 1 - utilityMano;
    }
    return total / deals;
  }

  /** Completa un playout con la estrategia promedio y devuelve la utilidad del mano. */
  private double rolloutUtilityForMano(final RoundState from) {

    var state = from;
    while (!state.isTerminal()) {
      final int[] actions = state.legalActions();
      state.apply(actions[this.sample(this.playStrategyFor(state))]);
    }
    return this.utilityForMano(state);
  }

  /**
   * Estima el valor del subjuego para el mano jugando ambos la estrategia promedio
   * (playouts Monte Carlo sobre repartos al azar).
   */
  double estimateValue(final int playouts) {

    double total = 0;
    for (int i = 0; i < playouts; i++) {
      var state = this.dealRound();
      while (!state.isTerminal()) {
        final int[] actions = state.legalActions();
        final var node = this.nodes.get(state.infosetKey());
        final int chosen;
        if (node == null) {
          chosen = this.rng.nextInt(actions.length);
        } else {
          chosen = this.sample(node.averageStrategy());
        }
        state.apply(actions[chosen]);
      }
      total += this.utilityForMano(state);
    }
    return total / playouts;
  }

}
