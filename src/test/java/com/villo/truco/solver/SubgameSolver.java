package com.villo.truco.solver;

import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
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

  /**
   * Poda por arrepentimiento (Brown y Sandholm): una acción que la estrategia actual no juega y cuyo
   * regret acumulado es menor a este umbral se saltea el 95 % de las veces. El 5 % restante permite
   * recuperarla si deja de ser mala. Evita crear casilleros debajo de jugadas que nadie elegiría.
   */
  private static final double PRUNE_BELOW = -5;
  private static final double PRUNE_PROBABILITY = 0.95;

  private final InfosetTable table;

  /** Iteraciones hechas: pondera el promedio y sigue de largo entre llamadas a {@link #run}. */
  private int iterationsDone = 0;
  /** Visitas que necesita un infoset para sobrevivir a la próxima limpieza. */
  private int minVisitsToKeep = 1;
  private final SplittableRandom rng;
  private final int[] deck = new int[Cards.DECK_SIZE];

  SubgameSolver(final int scoreMano, final int scorePie, final double[][] valueTable,
      final long seed, final int maxNodes) {

    this.scoreMano = scoreMano;
    this.scorePie = scorePie;
    this.valueTable = valueTable;
    this.rng = new SplittableRandom(seed);
    this.table = new InfosetTable(maxNodes);
    for (int i = 0; i < Cards.DECK_SIZE; i++) {
      this.deck[i] = i;
    }
  }

  void run(final int iterations) {

    for (int i = 0; i < iterations; i++) {
      if (this.table.nearlyFull()) {
        this.makeRoom();
      }
      final int t = ++this.iterationsDone;
      this.traverse(this.dealRound(), 0, t);
      this.traverse(this.dealRound(), 1, t);
    }
  }

  /**
   * Recicla los infosets sin visitas: su dueño nunca llegó ahí jugando su propia estrategia, así que
   * su promedio es uniforme y borrarlos no cambia la política. Si con eso no alcanza, la próxima vez
   * exige una visita más, y ahí sí se pierden situaciones muy raras.
   */
  private void makeRoom() {

    final int evicted = this.table.evictBelow(this.minVisitsToKeep);
    if (evicted < this.table.size() / 10) {
      this.minVisitsToKeep++;
    }
  }

  int infosetCount() {

    return this.table.size();
  }

  /**
   * Vuelca la política promedio a un TSV comprimido (una línea por infoset con al menos
   * {@code minVisits} acumulaciones): {@code clave<TAB>visitas<TAB>prob ...}. La clave es
   * {@link RoundState#infosetKey()} en hexadecimal y las probabilidades siguen el orden de
   * {@link RoundState#legalActions()}. Devuelve cuántos infosets exportó.
   */
  int exportPolicy(final java.nio.file.Path file, final int minVisits) {

    final int[] exported = {0};
    try (var out = new java.io.PrintWriter(new java.io.OutputStreamWriter(
        new java.util.zip.GZIPOutputStream(java.nio.file.Files.newOutputStream(file)),
        java.nio.charset.StandardCharsets.UTF_8))) {
      out.println("# marcador (" + this.scoreMano + "," + this.scorePie
          + ") | clave (hex de infosetKey) | visitas | probabilidades en orden de legalActions");
      this.table.forEach((key, visits, average) -> {
        if (visits < minVisits) {
          return;
        }
        final var line = new StringBuilder(Long.toHexString(key)).append('\t').append(visits)
            .append('\t');
        for (int i = 0; i < average.length; i++) {
          // A mano: String.format es demasiado lento para decenas de millones de líneas.
          final int rounded = (int) Math.round(average[i] * 10_000);
          line.append(i > 0 ? " " : "").append(rounded / 10_000).append('.')
              .append(String.valueOf(10_000 + rounded % 10_000), 1, 5);
        }
        out.println(line);
        exported[0]++;
      });
    } catch (final java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    return exported[0];
  }

  /** Estrategia promedio en el infoset del jugador al turno, o {@code null} si nunca se visitó. */
  double[] averageStrategyFor(final RoundState state) {

    return this.table.averageStrategy(state.infosetKey());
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

  private static RoundState dealRound(final SplittableRandom random, final int scoreMano,
      final int scorePie) {

    final int[] cards = new int[Cards.DECK_SIZE];
    for (int i = 0; i < cards.length; i++) {
      cards[i] = i;
    }
    for (int i = 0; i < 6; i++) {
      final int j = i + random.nextInt(cards.length - i);
      final int tmp = cards[i];
      cards[i] = cards[j];
      cards[j] = tmp;
    }
    return new RoundState(new int[] {cards[0], cards[1], cards[2]},
        new int[] {cards[3], cards[4], cards[5]}, scoreMano, scorePie);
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

    final int n = actions.length;
    if (state.turn() == traverser) {
      final long slot = this.table.findOrCreate(state.infosetKey(), n);
      if (slot < 0) {
        // Tope de memoria alcanzado: evaluar bajo mezcla uniforme sin acumular regrets.
        double expected = 0;
        for (final int action : actions) {
          final var child = state.copy();
          child.apply(action);
          expected += this.traverse(child, traverser, iteration) / n;
        }
        return expected;
      }
      this.table.currentStrategy(slot, strategy);
      final var utilities = new double[n];
      double expected = 0;
      final boolean pruning = this.rng.nextDouble() < PRUNE_PROBABILITY;
      final var skipped = new boolean[n];
      for (int a = 0; a < n; a++) {
        if (pruning && strategy[a] == 0 && this.table.regret(slot, a) < PRUNE_BELOW) {
          skipped[a] = true;
          continue;
        }
        final var child = state.copy();
        child.apply(actions[a]);
        utilities[a] = this.traverse(child, traverser, iteration);
        expected += strategy[a] * utilities[a];
      }
      for (int a = 0; a < n; a++) {
        if (!skipped[a]) {
          this.table.addRegret(slot, a, utilities[a] - expected);
        }
      }
      return expected;
    }

    // Nodo del rival muestreado: no se crea si no existe (ahorro de memoria clave); el nodo
    // aparece cuando su dueño sea el traverser y acumula estrategia promedio desde entonces.
    final long slot = this.table.find(state.infosetKey());
    if (slot < 0) {
      java.util.Arrays.fill(strategy, 1.0 / n);
    } else {
      this.table.currentStrategy(slot, strategy);
      // Promediado lineal (LCFR): pondera por la iteración para que las estrategias tardías
      // (ya refinadas) dominen el promedio y la fase uniforme inicial se diluya rápido.
      this.table.accumulate(slot, strategy, iteration);
    }
    final var child = state.copy();
    child.apply(actions[this.sample(strategy)]);
    return this.traverse(child, traverser, iteration);
  }

  private int sample(final double[] strategy) {

    return sample(strategy, this.rng);
  }

  private static int sample(final double[] strategy, final SplittableRandom random) {

    final double roll = random.nextDouble();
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
   * Ventaja de un rival codicioso QUE VE LAS CARTAS OCULTAS: evalúa cada acción con rollouts sobre
   * el reparto real. NO es una cota de explotabilidad: da alto incluso contra un equilibrio exacto
   * (en 2-2 tiende a ~0,25 con la solución perfecta). Se conserva solo para poder comparar con las
   * corridas de 2026-07; para medir convergencia usar {@link #exploitabilityLowerBound}.
   */
  double clairvoyantAdvantage(final int dealsPerRole, final int rolloutsPerAction) {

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
   * Cota INFERIOR de explotabilidad (local best response, Lisý y Bowling 2017). El explotador solo
   * usa lo que vería en la mesa: sus cartas y la historia pública. Mantiene una creencia sobre las
   * 7.770 manos posibles del rival, la actualiza por Bayes con la estrategia promedio en cada acción
   * que observa, y elige la acción propia con mejor valor esperado sobre esa creencia. Como es UNA
   * estrategia legal del juego, lo que gana es ≤ al best response exacto. Puede dar levemente
   * negativo por ruido de muestreo o porque el explotador es peor que el equilibrio.
   */
  double exploitabilityLowerBound(final int dealsPerRole, final int rolloutsPerAction) {

    return this.legalResponseValue(0, dealsPerRole, rolloutsPerAction)
        + this.legalResponseValue(1, dealsPerRole, rolloutsPerAction) - 1;
  }

  /** Valor que obtiene el explotador legal en ese rol. La política queda fija: corre en paralelo. */
  double legalResponseValue(final int brRole, final int deals, final int rollouts) {

    final long base = this.rng.nextLong();
    return java.util.stream.IntStream.range(0, deals).parallel()
        .mapToDouble(d -> this.playLegalResponse(brRole, rollouts,
            independentRandom(base + d)))
        .average().orElse(Double.NaN);
  }

  /**
   * SplittableRandom avanza sumando una constante: dos semillas separadas por ella dan la misma
   * secuencia corrida un lugar. Mezclar la semilla evita que repartos vecinos compartan sorteos.
   */
  private static SplittableRandom independentRandom(final long seed) {

    return new SplittableRandom(new SplittableRandom(seed).nextLong());
  }

  private double playLegalResponse(final int brRole, final int rollouts,
      final SplittableRandom random) {

    final var state = dealRound(random, this.scoreMano, this.scorePie);
    final var beliefs = this.initialBeliefs(state, brRole);
    final int rivalTanto = state.envidoScoreOf(1 - brRole);

    while (!state.isTerminal()) {
      final int[] actions = state.legalActions();
      final int chosen;
      if (state.turn() == brRole) {
        chosen = actions.length == 1 ? actions[0]
            : this.bestActionAgainst(beliefs, brRole, actions, rollouts, random);
        for (final var belief : beliefs) {
          belief.state.apply(chosen);
        }
      } else {
        chosen = actions[sample(this.playStrategyFor(state), random)];
        beliefs.removeIf(belief -> !this.observe(belief, chosen));
      }
      state.apply(chosen);
      if (chosen == RoundState.ENVIDO_QUIERO) {
        // Los tantos se cantan: solo sobreviven las manos con el tanto declarado.
        beliefs.removeIf(belief -> belief.state.envidoScoreOf(1 - brRole) != rivalTanto);
      }
    }
    final double utilityMano = this.utilityForMano(state);
    return brRole == 0 ? utilityMano : 1 - utilityMano;
  }

  private static final class Belief {

    final RoundState state;
    double weight = 1;

    Belief(final RoundState state) {

      this.state = state;
    }

  }

  /** Todas las manos del rival compatibles con las cartas propias, equiprobables. */
  private java.util.ArrayList<Belief> initialBeliefs(final RoundState real, final int brRole) {

    final int[] own = real.cardsOf(brRole);
    final int[] rest = new int[Cards.DECK_SIZE - 3];
    int n = 0;
    for (int id = 0; id < Cards.DECK_SIZE; id++) {
      if (id != own[0] && id != own[1] && id != own[2]) {
        rest[n++] = id;
      }
    }
    final var beliefs = new java.util.ArrayList<Belief>(7_770);
    for (int i = 0; i < n; i++) {
      for (int j = i + 1; j < n; j++) {
        for (int k = j + 1; k < n; k++) {
          final int[] rival = {rest[i], rest[j], rest[k]};
          beliefs.add(new Belief(brRole == 0
              ? new RoundState(own, rival, this.scoreMano, this.scorePie)
              : new RoundState(rival, own, this.scoreMano, this.scorePie)));
        }
      }
    }
    return beliefs;
  }

  /** Bayes: pesa la mano por la probabilidad de esa acción. Falso si la vuelve imposible. */
  private boolean observe(final Belief belief, final int action) {

    final int[] actions = belief.state.legalActions();
    for (int a = 0; a < actions.length; a++) {
      if (actions[a] == action) {
        belief.weight *= this.playStrategyFor(belief.state)[a];
        if (belief.weight <= 0) {
          return false;
        }
        belief.state.apply(action);
        return true;
      }
    }
    return false;
  }

  private int bestActionAgainst(final java.util.List<Belief> beliefs, final int brRole,
      final int[] actions, final int rollouts, final SplittableRandom random) {

    final double[] cumulative = new double[beliefs.size()];
    double sum = 0;
    for (int i = 0; i < cumulative.length; i++) {
      sum += beliefs.get(i).weight;
      cumulative[i] = sum;
    }
    final double[] value = new double[actions.length];
    for (int r = 0; r < rollouts; r++) {
      final int found = java.util.Arrays.binarySearch(cumulative, random.nextDouble() * sum);
      final int index = Math.min(found >= 0 ? found + 1 : -found - 1, cumulative.length - 1);
      final var hidden = beliefs.get(index).state;
      for (int a = 0; a < actions.length; a++) {
        final var child = hidden.copy();
        child.apply(actions[a]);
        while (!child.isTerminal()) {
          child.apply(child.legalActions()[sample(this.playStrategyFor(child), random)]);
        }
        final double utilityMano = this.utilityForMano(child);
        value[a] += brRole == 0 ? utilityMano : 1 - utilityMano;
      }
    }
    int best = 0;
    for (int a = 1; a < actions.length; a++) {
      if (value[a] > value[best]) {
        best = a;
      }
    }
    return actions[best];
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
        state.apply(actions[this.sample(this.playStrategyFor(state))]);
      }
      total += this.utilityForMano(state);
    }
    return total / playouts;
  }

}
