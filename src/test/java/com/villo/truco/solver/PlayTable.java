package com.villo.truco.solver;

import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.stream.Collectors;

/**
 * Mesa de una persona contra el solver: lleva el set a 3 puntos exactos, alterna el mano y arma lo
 * que se ve. Las cartas del solver solo salen de acá cuando se juegan o cuando la round terminó.
 */
final class PlayTable {

  private static final int HUMAN = 0;
  private static final int SOLVER = 1;

  private record Option(String text, double probability, boolean chosen) {

  }

  private record Decision(int who, String text, List<Option> options, String origin) {

  }

  private final PlayPolicy policy;
  private final UsualBot bot;
  private final SplittableRandom random;

  /** Todo indexado por quién: 0 = persona, 1 = solver. */
  private final int[] points = new int[2];
  private final int[] sets = new int[2];
  private final int[][] dealt = new int[2][];
  private final List<List<Integer>> played = List.of(new ArrayList<>(), new ArrayList<>());

  private int firstMano;
  private int mano;
  private RoundState state;
  private int startMano;
  private int startPie;
  private final List<Integer> history = new ArrayList<>();
  private final List<Decision> decisions = new ArrayList<>();
  private boolean tantosRevealed;
  private String lastView;

  /** De cada 100 decisiones, cuántas toma el solver; el resto son del bot de siempre. */
  private int level;

  PlayTable(final PlayPolicy policy, final UsualBot bot, final SplittableRandom random,
      final int level) {

    this.policy = policy;
    this.random = random;
    this.bot = bot;
    this.level = level;
    this.firstMano = random.nextInt(2);
    this.mano = 1 - this.firstMano;
  }

  int setsWonByHuman() {

    return this.sets[HUMAN];
  }

  int setsWonBySolver() {

    return this.sets[SOLVER];
  }

  /** Lo último que se mostró, para recargar la página sin perder la partida. */
  String lastView() {

    return this.lastView;
  }

  boolean roundInProgress() {

    return this.state != null && !this.state.isTerminal();
  }

  int[] humanActions() {

    return this.roundInProgress() && this.whoseTurn() == HUMAN ? this.state.legalActions()
        : new int[0];
  }

  /** Abandona lo que se esté jugando y arranca un set nuevo en ese nivel, con su propia cuenta. */
  List<String> startSet(final int newLevel, final int humanSets, final int solverSets) {

    if (newLevel < 0 || newLevel > 100) {
      throw new IllegalArgumentException("Nivel desconocido");
    }
    this.level = newLevel;
    this.sets[HUMAN] = humanSets;
    this.sets[SOLVER] = solverSets;
    this.points[HUMAN] = 0;
    this.points[SOLVER] = 0;
    this.firstMano = 1 - this.firstMano;
    this.mano = 1 - this.firstMano;
    this.state = null;
    return this.nextRound();
  }

  int level() {

    return this.level;
  }

  /** Reparte otra round (o arranca otro set) y avanza hasta que le toque a la persona. */
  List<String> nextRound() {

    if (this.roundInProgress()) {
      throw new IllegalStateException("La ronda todavía no terminó");
    }
    if (this.state != null && this.state.gameWinner() >= 0) {
      this.points[HUMAN] = 0;
      this.points[SOLVER] = 0;
      this.firstMano = 1 - this.firstMano;
      this.mano = this.firstMano;
    } else {
      this.mano = 1 - this.mano;
    }
    this.deal(this.random.ints(0, Cards.DECK_SIZE).distinct().limit(6).toArray());

    final var frames = new ArrayList<String>();
    frames.add(this.view(-1, 0, null));
    this.playSolver(frames);
    return frames;
  }

  private void deal(final int[] cards) {

    this.dealt[HUMAN] = new int[] {cards[0], cards[1], cards[2]};
    this.dealt[SOLVER] = new int[] {cards[3], cards[4], cards[5]};
    this.startMano = this.points[this.mano];
    this.startPie = this.points[1 - this.mano];
    this.state = new RoundState(this.dealt[this.mano], this.dealt[1 - this.mano], this.startMano,
        this.startPie);
    this.history.clear();
    this.decisions.clear();
    this.played.forEach(List::clear);
    this.tantosRevealed = false;
  }

  /** Jugada de la persona y lo que conteste el solver, una vista por jugada. */
  List<String> play(final int action) {

    if (Arrays.stream(this.humanActions()).noneMatch(legal -> legal == action)) {
      throw new IllegalArgumentException("Esa jugada no se puede hacer ahora");
    }
    final var frames = new ArrayList<String>();
    final var strategy = this.policy.fromBook(this.startMano, this.startPie, this.state);
    frames.add(this.advance(HUMAN, action, strategy, strategy == null ? "sin datos" : "libro"));
    this.playSolver(frames);
    return frames;
  }

  private void playSolver(final List<String> frames) {

    while (this.roundInProgress() && this.whoseTurn() == SOLVER) {
      final int[] actions = this.state.legalActions();
      if (this.random.nextInt(100) >= this.level) {
        final int usual = this.bot.decide(this.state, this.played.get(SOLVER),
            this.played.get(HUMAN), this.history);
        frames.add(this.advance(SOLVER, usual, null, "bot"));
        continue;
      }
      final int certain = this.certainWin();
      var strategy = certain >= 0 ? only(certain, actions)
          : this.policy.fromBook(this.startMano, this.startPie, this.state);
      final String origin = strategy == null ? "calculada" : "libro";
      final int action;
      if (strategy == null) {
        final int role = this.state.turn();
        // Solo se usa si los tantos ya se cantaron, así que no revela nada oculto.
        final int humanTanto = this.tantosRevealed ? this.state.envidoScoreOf(1 - role) : -1;
        action = this.policy.search(role, this.dealt[SOLVER], this.startMano, this.startPie,
            this.history, humanTanto, this.random);
        strategy = only(action, actions);
      } else {
        action = actions[PlayPolicy.sample(strategy, this.random)];
      }
      frames.add(this.advance(SOLVER, action, strategy, origin));
    }
  }

  private int certainWin() {

    return Arrays.stream(this.state.legalActions()).filter(this.state::winsForSure).findFirst()
        .orElse(-1);
  }

  private static double[] only(final int action, final int[] actions) {

    return Arrays.stream(actions).mapToDouble(a -> a == action ? 1 : 0).toArray();
  }

  private String advance(final int who, final int action, final double[] strategy,
      final String origin) {

    final int[] actions = this.state.legalActions();
    final var options = new ArrayList<Option>();
    if (strategy != null) {
      for (int a = 0; a < actions.length; a++) {
        options.add(new Option(this.text(actions[a]), strategy[a], actions[a] == action));
      }
    }
    final String text = this.text(action);
    this.decisions.add(new Decision(who, text, options, origin));

    this.state.apply(action);
    this.history.add(action);
    if (action < Cards.DECK_SIZE) {
      this.played.get(who).add(action);
    }
    this.tantosRevealed |= action == RoundState.ENVIDO_QUIERO;
    this.points[this.mano] = this.state.scoreMano();
    this.points[1 - this.mano] = this.state.scorePie();
    if (this.state.isTerminal() && this.state.gameWinner() >= 0) {
      this.sets[this.who(this.state.gameWinner())]++;
    }
    return this.view(who, action, text);
  }

  private int who(final int role) {

    return role == 0 ? this.mano : 1 - this.mano;
  }

  private int whoseTurn() {

    return this.who(this.state.turn());
  }

  /** Nombre de la acción ANTES de aplicarla: el canto depende del nivel de truco vigente. */
  private String text(final int action) {

    if (action < Cards.DECK_SIZE) {
      return cardName(action);
    }
    return switch (action) {
      case RoundState.FOLD -> "Me voy al mazo";
      case RoundState.CALL_TRUCO -> switch (this.state.trucoLevel()) {
        case 0 -> "Truco";
        case 1 -> "Retruco";
        default -> "Vale cuatro";
      };
      case RoundState.ENVIDO -> "Envido";
      case RoundState.REAL_ENVIDO -> "Real envido";
      case RoundState.FALTA_ENVIDO -> "Falta envido";
      case RoundState.ENVIDO_QUIERO, RoundState.TRUCO_QUIERO -> "Quiero";
      case RoundState.ENVIDO_NO_QUIERO, RoundState.TRUCO_NO_QUIERO -> "No quiero";
      case RoundState.TRUCO_QYMVAM -> "Quiero y me voy al mazo";
      default -> throw new IllegalArgumentException("Acción desconocida: " + action);
    };
  }

  private static String suitName(final int card) {

    return new String[] {"espada", "basto", "copa", "oro"}[Cards.suit(card)];
  }

  private static String cardName(final int card) {

    return Cards.number(card) + " de " + suitName(card);
  }

  // --- vista (JSON) ---

  private String view(final int who, final int action, final String text) {

    final boolean over = this.state.isTerminal();
    final var json = new StringBuilder("{");
    if (who < 0) {
      json.append("\"paso\":null");
    } else {
      json.append("\"paso\":{\"quien\":").append(name(who)).append(",\"texto\":").append(quote(text))
          .append(",\"esCarta\":").append(action < Cards.DECK_SIZE).append('}');
    }
    json.append(",\"puntos\":").append(pair(this.points[HUMAN], this.points[SOLVER]))
        .append(",\"nivel\":").append(this.level).append(",\"sets\":")
        .append(pair(this.sets[HUMAN], this.sets[SOLVER]))
        .append(",\"mano\":").append(name(this.mano))
        .append(",\"turno\":").append(over ? "null" : name(this.whoseTurn()))
        .append(",\"cartas\":").append(this.humanHand())
        .append(",\"cartasSolver\":").append(3 - this.played.get(SOLVER).size())
        .append(",\"mesa\":").append(this.tricks())
        .append(",\"tanto\":").append(this.tantoOf(HUMAN))
        .append(",\"tantos\":").append(this.tantosRevealed
            ? pair(this.tantoOf(HUMAN), this.tantoOf(SOLVER)) : "null")
        .append(",\"acciones\":").append(this.actions())
        .append(",\"historia\":").append(this.decisions.stream()
            .map(d -> "{\"quien\":" + name(d.who) + ",\"texto\":" + quote(d.text) + "}")
            .collect(Collectors.joining(",", "[", "]")))
        .append(",\"fin\":").append(over ? this.ending() : "null");
    this.lastView = json.append('}').toString();
    return this.lastView;
  }

  private int tantoOf(final int who) {

    return Cards.envidoScore(this.dealt[who][0], this.dealt[who][1], this.dealt[who][2]);
  }

  private String humanHand() {

    return Arrays.stream(this.dealt[HUMAN])
        .filter(card -> !this.played.get(HUMAN).contains(card)).mapToObj(PlayTable::card)
        .collect(Collectors.joining(",", "[", "]"));
  }

  private String tricks() {

    final var mine = this.played.get(HUMAN);
    final var theirs = this.played.get(SOLVER);
    final var json = new ArrayList<String>();
    for (int i = 0; i < 3; i++) {
      final Integer human = i < mine.size() ? mine.get(i) : null;
      final Integer solver = i < theirs.size() ? theirs.get(i) : null;
      String winner = "null";
      if (human != null && solver != null) {
        final int difference = Cards.trucoRank(human) - Cards.trucoRank(solver);
        winner = difference == 0 ? "\"parda\"" : name(difference > 0 ? HUMAN : SOLVER);
      }
      json.add("{\"vos\":" + (human == null ? "null" : card(human)) + ",\"solver\":"
          + (solver == null ? "null" : card(solver)) + ",\"gana\":" + winner + "}");
    }
    return "[" + String.join(",", json) + "]";
  }

  private String actions() {

    return Arrays.stream(this.humanActions())
        .mapToObj(a -> "{\"id\":" + a + ",\"texto\":" + quote(this.text(a)) + "}")
        .collect(Collectors.joining(",", "[", "]"));
  }

  private String ending() {

    final int[] gained = {
        this.points[HUMAN] - (this.mano == HUMAN ? this.startMano : this.startPie),
        this.points[SOLVER] - (this.mano == SOLVER ? this.startMano : this.startPie)};
    final boolean setOver = this.state.gameWinner() >= 0;
    final String title;
    if (setOver) {
      final int winner = this.who(this.state.gameWinner());
      if (this.points[winner] == 3) {
        title = winner == HUMAN ? "Ganaste el set" : "El solver ganó el set";
      } else {
        title = winner == HUMAN ? "El solver se pasó: ganaste el set"
            : "Te pasaste: el solver ganó el set";
      }
    } else if (gained[HUMAN] > 0 && gained[SOLVER] > 0) {
      title = "Sumaste " + gained[HUMAN] + " y el solver " + gained[SOLVER];
    } else {
      title = gained[HUMAN] > 0 ? "Sumaste " + gained[HUMAN] : "El solver sumó " + gained[SOLVER];
    }

    final var review = this.decisions.stream().map(d -> "{\"quien\":" + name(d.who) + ",\"texto\":"
        + quote(d.text) + ",\"origen\":" + quote(d.origin) + ",\"opciones\":" + d.options.stream()
        .map(o -> "{\"texto\":" + quote(o.text) + ",\"prob\":" + String.format(Locale.ROOT, "%.3f",
            o.probability) + ",\"elegida\":" + o.chosen + "}")
        .collect(Collectors.joining(",", "[", "]")) + "}").collect(Collectors.joining(",", "[", "]"));
    return "{\"titulo\":" + quote(title) + ",\"setTerminado\":" + setOver + ",\"cartasSolver\":"
        + Arrays.stream(this.dealt[SOLVER]).mapToObj(PlayTable::card)
        .collect(Collectors.joining(",", "[", "]")) + ",\"tantoSolver\":" + this.tantoOf(SOLVER)
        + ",\"repaso\":" + review + "}";
  }

  private static String card(final int card) {

    return "{\"id\":" + card + ",\"nombre\":" + quote(cardName(card)) + ",\"img\":"
        + quote(Cards.number(card) + "_" + suitName(card)) + "}";
  }

  private static String name(final int who) {

    return who == HUMAN ? "\"vos\"" : "\"solver\"";
  }

  private static String pair(final int human, final int solver) {

    return "{\"vos\":" + human + ",\"solver\":" + solver + "}";
  }

  /** Todos los textos salen de este archivo: no hace falta escapar nada. */
  private static String quote(final String text) {

    return '"' + text + '"';
  }

}
