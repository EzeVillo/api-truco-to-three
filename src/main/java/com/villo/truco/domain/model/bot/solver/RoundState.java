package com.villo.truco.domain.model.bot.solver;

import java.util.Arrays;

/**
 * Estado puro y rápido de una round del subjuego con marcador (scoreMano, scorePie).
 * Espeja exactamente la máquina de estados del agregado {@code Match}/{@code Round} del dominio:
 * turnos, checkpoints de turno al cantar, cadena de envido/truco, cierre por ancho de espada,
 * QYMVAM, restricciones de fold y la regla de punto exacto (el envido aplica puntos al resolverse
 * y puede terminar el game a mitad de round).
 *
 * <p>Roles: {@code 0} = mano de la round (juega primero), {@code 1} = pie.
 *
 * <p>La equivalencia con el dominio se verifica por fuzzing en
 * {@code RoundVsSolverEquivalenceTest}.
 */
public final class RoundState {

  // --- estados ---
  public static final int PLAYING = 0;
  public static final int ENVIDO_PENDING = 1;
  public static final int TRUCO_PENDING = 2;
  public static final int TERMINAL = 3;

  // --- acciones (0..39 = jugar esa carta) ---
  public static final int FOLD = 100;
  public static final int CALL_TRUCO = 101;
  public static final int ENVIDO = 102;
  public static final int REAL_ENVIDO = 103;
  public static final int FALTA_ENVIDO = 104;
  public static final int ENVIDO_QUIERO = 105;
  public static final int ENVIDO_NO_QUIERO = 106;
  public static final int TRUCO_QUIERO = 107;
  public static final int TRUCO_NO_QUIERO = 108;
  public static final int TRUCO_QYMVAM = 109;

  private static final int POINTS_TO_WIN = 3;
  private static final int NONE = -1;

  /** Etiqueta legible de una acción (para reportes y el libro exportado). */
  public static String actionLabel(final int action) {

    if (action >= 0 && action < Cards.DECK_SIZE) {
      return Cards.name(action);
    }
    return switch (action) {
      case FOLD -> "MAZO";
      case CALL_TRUCO -> "TRUCO";
      case ENVIDO -> "ENVIDO";
      case REAL_ENVIDO -> "REAL";
      case FALTA_ENVIDO -> "FALTA";
      case ENVIDO_QUIERO, TRUCO_QUIERO -> "QUIERO";
      case ENVIDO_NO_QUIERO, TRUCO_NO_QUIERO -> "NO_QUIERO";
      case TRUCO_QYMVAM -> "QYMVAM";
      default -> "?" + action;
    };
  }

  /**
   * Cartas originales en orden canónico (rango de truco desc, id asc): índices 0..2 = mano,
   * 3..5 = pie. El orden canónico hace que la posición i-ésima signifique lo mismo en todas
   * las manos de una misma clase (requisito para la abstracción de los infosets).
   */
  private final int[] orig;
  private final int handKeyMano;
  private final int handKeyPie;

  /** Bitmask de cartas aún en mano (bit i sobre las 3 propias). */
  private int remainingMano = 0b111;
  private int remainingPie = 0b111;

  private int status = PLAYING;
  private int turn = 0;

  private int tricksPlayed = 0;
  /** Ganador de cada mano jugada: 0/1, NONE = parda. */
  private final int[] trickWinners = {NONE, NONE, NONE};
  private int pendingCard = NONE;
  private int pendingBy = NONE;

  private int trucoLevel = 0;
  private int trucoCaller = NONE;
  private int pointsAtStake = 1;
  private int turnBeforeTruco = NONE;
  private int turnBeforeEnvido = NONE;

  private final int[] envidoChain = new int[4];
  private int envidoChainLen = 0;
  private boolean envidoResolved = false;

  private int scoreMano;
  private int scorePie;

  /** Al terminar: rol que ganó el game, o NONE si la round terminó sin cerrar el game. */
  private int gameWinner = NONE;

  /** Los tantos se cantaron: desde ahí la mano del rival queda condicionada por un tanto exacto. */
  private boolean tantosRevealed = false;

  /**
   * Historia observable POR ROL, resumida en hashes de 64 bits. La versión completa registra las
   * cartas del rival por rango + patrón de palos (si repite el palo de una anterior); la versión sin
   * palos, solo por rango. Las propias van siempre por rango. Ver {@link #infosetKey()}.
   */
  private long histMano = 1;
  private long histPie = 1;
  private long histMano0 = 1;
  private long histPie0 = 1;

  /** Palos mostrados por cada rol, en orden: 2 bits por carta. */
  private int suitsShownMano = 0;
  private int suitsShownPie = 0;
  private int shownMano = 0;
  private int shownPie = 0;

  public RoundState(final int[] manoCards, final int[] pieCards, final int scoreMano,
      final int scorePie) {

    this.orig = new int[6];
    copySortedByRank(manoCards, this.orig, 0);
    copySortedByRank(pieCards, this.orig, 3);
    this.scoreMano = scoreMano;
    this.scorePie = scorePie;
    this.handKeyMano = classKey(this.orig, 0);
    this.handKeyPie = classKey(this.orig, 3);
  }

  private RoundState(final RoundState other) {

    this.orig = other.orig;
    this.handKeyMano = other.handKeyMano;
    this.handKeyPie = other.handKeyPie;
    this.remainingMano = other.remainingMano;
    this.remainingPie = other.remainingPie;
    this.status = other.status;
    this.turn = other.turn;
    this.tricksPlayed = other.tricksPlayed;
    System.arraycopy(other.trickWinners, 0, this.trickWinners, 0, 3);
    this.pendingCard = other.pendingCard;
    this.pendingBy = other.pendingBy;
    this.trucoLevel = other.trucoLevel;
    this.trucoCaller = other.trucoCaller;
    this.pointsAtStake = other.pointsAtStake;
    this.turnBeforeTruco = other.turnBeforeTruco;
    this.turnBeforeEnvido = other.turnBeforeEnvido;
    System.arraycopy(other.envidoChain, 0, this.envidoChain, 0, 4);
    this.envidoChainLen = other.envidoChainLen;
    this.envidoResolved = other.envidoResolved;
    this.scoreMano = other.scoreMano;
    this.scorePie = other.scorePie;
    this.gameWinner = other.gameWinner;
    this.tantosRevealed = other.tantosRevealed;
    this.histMano = other.histMano;
    this.histPie = other.histPie;
    this.histMano0 = other.histMano0;
    this.histPie0 = other.histPie0;
    this.suitsShownMano = other.suitsShownMano;
    this.suitsShownPie = other.suitsShownPie;
    this.shownMano = other.shownMano;
    this.shownPie = other.shownPie;
  }

  public RoundState copy() {

    return new RoundState(this);
  }

  // --- consultas ---

  public int turn() {

    return this.turn;
  }

  public int status() {

    return this.status;
  }

  public boolean isTerminal() {

    return this.status == TERMINAL;
  }

  public int gameWinner() {

    return this.gameWinner;
  }

  public int scoreMano() {

    return this.scoreMano;
  }

  public int scorePie() {

    return this.scorePie;
  }

  public int tricksPlayed() {

    return this.tricksPlayed;
  }

  public int trucoLevel() {

    return this.trucoLevel;
  }

  /** Las tres cartas repartidas a ese rol, en orden canónico. */
  public int[] cardsOf(final int role) {

    final int base = role == 0 ? 0 : 3;
    return new int[] {this.orig[base], this.orig[base + 1], this.orig[base + 2]};
  }

  public int envidoScoreOf(final int role) {

    final int base = role == 0 ? 0 : 3;
    return Cards.envidoScore(this.orig[base], this.orig[base + 1], this.orig[base + 2]);
  }

  /**
   * Clave del infoset del jugador al turno, en 64 bits: rol + clase de mano + historia observable.
   * Dos estados con la misma clave tienen las mismas acciones legales (mismo multiset de rangos
   * restantes y mismo estado público de cantos).
   *
   * <p>Mientras el envido importa, la clase incluye el tanto y la historia los palos que repite el
   * rival. Cuando ya no se puede cantar y nadie declaró tantos, el resto de la round se decide solo
   * por rangos: se descartan el tanto propio y los palos, y esas situaciones comparten casillero.
   * Lo que se pierde es la inferencia por cartas bloqueadas.
   */
  public long infosetKey() {

    final boolean mano = this.turn == 0;
    final int hand = mano ? this.handKeyMano : this.handKeyPie;
    if (this.tantoIsIrrelevant()) {
      return mix(mix(mano ? this.histMano0 : this.histPie0, hand >> 6), mano ? 11 : 12);
    }
    return mix(mix(mano ? this.histMano : this.histPie, hand), mano ? 13 : 14);
  }

  private boolean tantoIsIrrelevant() {

    if (this.tantosRevealed || this.status == ENVIDO_PENDING) {
      return false;
    }
    return this.envidoResolved || this.tricksPlayed > 0 || this.trucoLevel >= 2
        || (this.status == PLAYING && this.trucoLevel == 1);
  }

  private static long mix(final long hash, final long token) {

    long z = (hash ^ (token + 1)) * 0xBF58476D1CE4E5B9L + 0x9E3779B97F4A7C15L;
    z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
    z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
    return z ^ (z >>> 31);
  }

  // --- acciones legales ---

  public int[] legalActions() {

    final int[] buffer = new int[12];
    int n = 0;

    if (this.status == PLAYING) {
      final int remaining = this.turn == 0 ? this.remainingMano : this.remainingPie;
      final int base = this.turn == 0 ? 0 : 3;
      for (int i = 0; i < 3; i++) {
        if ((remaining & (1 << i)) != 0) {
          buffer[n++] = this.orig[base + i];
        }
      }
      if (this.canFold()) {
        buffer[n++] = FOLD;
      }
      if (this.trucoLevel == 0 || (this.trucoLevel < 3 && this.trucoCaller != this.turn)) {
        buffer[n++] = CALL_TRUCO;
      }
      if (this.canInitiateEnvido()) {
        buffer[n++] = ENVIDO;
        buffer[n++] = REAL_ENVIDO;
        buffer[n++] = FALTA_ENVIDO;
      }
    } else if (this.status == TRUCO_PENDING) {
      buffer[n++] = TRUCO_QUIERO;
      buffer[n++] = TRUCO_NO_QUIERO;
      final int remaining = this.turn == 0 ? this.remainingMano : this.remainingPie;
      if (remaining != 0) {
        buffer[n++] = TRUCO_QYMVAM;
      }
      if (this.canInitiateEnvido()) {
        buffer[n++] = ENVIDO;
        buffer[n++] = REAL_ENVIDO;
        buffer[n++] = FALTA_ENVIDO;
      }
      if (this.trucoLevel < 3) {
        buffer[n++] = CALL_TRUCO;
      }
    } else if (this.status == ENVIDO_PENDING) {
      buffer[n++] = ENVIDO_QUIERO;
      buffer[n++] = ENVIDO_NO_QUIERO;
      final int last = this.envidoChain[this.envidoChainLen - 1];
      if (last == ENVIDO) {
        if (this.countEnvidosInChain() < 2) {
          buffer[n++] = ENVIDO;
        }
        buffer[n++] = REAL_ENVIDO;
        buffer[n++] = FALTA_ENVIDO;
      } else if (last == REAL_ENVIDO) {
        buffer[n++] = FALTA_ENVIDO;
      }
    }

    return Arrays.copyOf(buffer, n);
  }

  private boolean canFold() {

    return this.turn != 0 || this.tricksPlayed > 0 || this.envidoResolved || this.trucoLevel > 0;
  }

  private boolean canInitiateEnvido() {

    if (this.tricksPlayed > 0 || this.pendingBy == this.turn || this.envidoResolved
        || this.envidoChainLen > 0) {
      return false;
    }
    if (this.status == PLAYING) {
      return this.trucoLevel == 0;
    }
    // TRUCO_PENDING: solo se puede contestar con envido cuando el canto vigente es TRUCO.
    return this.trucoLevel == 1;
  }

  private int countEnvidosInChain() {

    int count = 0;
    for (int i = 0; i < this.envidoChainLen; i++) {
      if (this.envidoChain[i] == ENVIDO) {
        count++;
      }
    }
    return count;
  }

  /**
   * Si quien juega gana el set en el acto con esa acción, sin depender de cartas ocultas. Querer un
   * envido depende del tanto del rival: nunca se da por seguro.
   */
  public boolean winsForSure(final int action) {

    if (action == ENVIDO_QUIERO) {
      return false;
    }
    final var next = this.copy();
    next.apply(action);
    return next.isTerminal() && next.gameWinner() == this.turn;
  }

  // --- transiciones ---

  public void apply(final int action) {

    if (action < Cards.DECK_SIZE) {
      this.playCard(action);
      return;
    }
    switch (action) {
      case FOLD -> this.fold();
      case CALL_TRUCO -> this.callTruco();
      case ENVIDO, REAL_ENVIDO, FALTA_ENVIDO -> this.callEnvido(action);
      case ENVIDO_QUIERO -> this.acceptEnvido();
      case ENVIDO_NO_QUIERO -> this.rejectEnvido();
      case TRUCO_QUIERO -> this.acceptTruco();
      case TRUCO_NO_QUIERO -> this.rejectTruco();
      case TRUCO_QYMVAM -> this.acceptTrucoAndFold();
      default -> throw new IllegalArgumentException("Acción desconocida: " + action);
    }
  }

  private void playCard(final int card) {

    this.removeFromHand(this.turn, card);
    this.recordCard(card);

    if (this.pendingCard != NONE) {
      this.resolveTrick(card);
      return;
    }

    if (card == Cards.ANCHO_ESPADA && this.anchoClosesRound()) {
      this.trickWinners[this.tricksPlayed++] = this.turn;
      this.endRound(this.roundWinner(), this.pointsAtStake);
      return;
    }

    this.pendingCard = card;
    this.pendingBy = this.turn;
    this.turn = 1 - this.turn;
  }

  private void recordCard(final int card) {

    final int rank = Cards.trucoRank(card);
    final int suit = Cards.suit(card);
    final int ownToken = 200 + rank;
    final int rivalToken = 300 + rank;
    if (this.turn == 0) {
      final int pattern = suitPattern(this.suitsShownMano, this.shownMano, suit);
      this.suitsShownMano |= suit << (2 * this.shownMano++);
      this.histMano = mix(this.histMano, ownToken);
      this.histMano0 = mix(this.histMano0, ownToken);
      this.histPie = mix(this.histPie, rivalToken + 100L * pattern);
      this.histPie0 = mix(this.histPie0, rivalToken);
    } else {
      final int pattern = suitPattern(this.suitsShownPie, this.shownPie, suit);
      this.suitsShownPie |= suit << (2 * this.shownPie++);
      this.histPie = mix(this.histPie, ownToken);
      this.histPie0 = mix(this.histPie0, ownToken);
      this.histMano = mix(this.histMano, rivalToken + 100L * pattern);
      this.histMano0 = mix(this.histMano0, rivalToken);
    }
  }

  /** 0 = palo nuevo; i+1 = repite el palo de la i-ésima carta que mostró. */
  private static int suitPattern(final int shownSuits, final int shown, final int suit) {

    for (int i = 0; i < shown; i++) {
      if (((shownSuits >> (2 * i)) & 3) == suit) {
        return i + 1;
      }
    }
    return 0;
  }

  private boolean anchoClosesRound() {

    return this.tricksPlayed == 2 || (this.tricksPlayed == 1 && (this.trickWinners[0] == NONE
        || this.trickWinners[0] == this.turn));
  }

  private void resolveTrick(final int followerCard) {

    final int leaderRank = Cards.trucoRank(this.pendingCard);
    final int followerRank = Cards.trucoRank(followerCard);

    final int winner;
    if (leaderRank > followerRank) {
      winner = this.pendingBy;
    } else if (followerRank > leaderRank) {
      winner = this.turn;
    } else {
      winner = NONE;
    }

    this.trickWinners[this.tricksPlayed++] = winner;
    this.pendingCard = NONE;
    this.pendingBy = NONE;

    final int roundWinner = this.roundWinner();
    if (roundWinner != NONE) {
      this.endRound(roundWinner, this.pointsAtStake);
      return;
    }

    this.turn = winner != NONE ? winner : 0;
  }

  /** Réplica de RoundTerminationPolicy.resolveWinner. NONE = la round sigue. */
  private int roundWinner() {

    int winsMano = 0;
    int winsPie = 0;
    for (int i = 0; i < this.tricksPlayed; i++) {
      if (this.trickWinners[i] == 0) {
        winsMano++;
      } else if (this.trickWinners[i] == 1) {
        winsPie++;
      }
    }
    if (winsMano >= 2) {
      return 0;
    }
    if (winsPie >= 2) {
      return 1;
    }

    int firstNonTie = NONE;
    boolean hasTie = false;
    for (int i = 0; i < this.tricksPlayed; i++) {
      if (this.trickWinners[i] == NONE) {
        hasTie = true;
      } else if (firstNonTie == NONE) {
        firstNonTie = this.trickWinners[i];
      }
    }

    if (this.tricksPlayed == 2) {
      return hasTie && firstNonTie != NONE ? firstNonTie : NONE;
    }
    if (this.tricksPlayed == 3) {
      return firstNonTie != NONE ? firstNonTie : 0;
    }
    return NONE;
  }

  private void fold() {

    this.appendBoth('F');
    final int winner = 1 - this.turn;
    final int points = this.trucoLevel > 0 ? this.pointsAtStake : 1;
    this.endRound(winner, points);
  }

  private void callTruco() {

    if (this.status == PLAYING) {
      this.turnBeforeTruco = this.turn;
    }
    this.trucoLevel++;
    this.trucoCaller = this.turn;
    this.status = TRUCO_PENDING;
    this.appendBoth('T');
    this.turn = 1 - this.turn;
  }

  private void acceptTruco() {

    this.pointsAtStake = this.trucoLevel + 1;
    this.status = PLAYING;
    this.appendBoth('Q');
    this.turn = this.turnBeforeTruco;
    this.turnBeforeTruco = NONE;
  }

  private void rejectTruco() {

    this.appendBoth('N');
    this.endRound(this.trucoCaller, this.trucoLevel);
  }

  private void acceptTrucoAndFold() {

    this.appendBoth('M');
    this.endRound(this.trucoCaller, this.trucoLevel + 1);
  }

  private void callEnvido(final int call) {

    if (this.status == ENVIDO_PENDING) {
      // Suba dentro de la cadena: se conserva el checkpoint original.
      this.envidoChain[this.envidoChainLen++] = call;
    } else {
      this.turnBeforeEnvido = this.status == TRUCO_PENDING && this.turnBeforeTruco != NONE
          ? this.turnBeforeTruco : this.turn;
      if (this.status == TRUCO_PENDING && this.trucoLevel == 1) {
        // El envido está primero: cancela el TRUCO pendiente.
        this.trucoLevel = 0;
        this.trucoCaller = NONE;
        this.turnBeforeTruco = NONE;
      }
      this.envidoChain[this.envidoChainLen++] = call;
      this.status = ENVIDO_PENDING;
    }

    this.appendBoth(switch (call) {
      case ENVIDO -> 'e';
      case REAL_ENVIDO -> 'r';
      default -> 'l';
    });
    this.turn = 1 - this.turn;
  }

  private void acceptEnvido() {

    final int tantoMano = this.envidoScoreOf(0);
    final int tantoPie = this.envidoScoreOf(1);
    final int winner = tantoMano >= tantoPie ? 0 : 1;

    boolean hasFalta = false;
    int chainPoints = 0;
    for (int i = 0; i < this.envidoChainLen; i++) {
      if (this.envidoChain[i] == FALTA_ENVIDO) {
        hasFalta = true;
      } else {
        chainPoints += this.envidoChain[i] == ENVIDO ? 2 : 3;
      }
    }
    final int rivalScore = winner == 0 ? this.scorePie : this.scoreMano;
    final int points = hasFalta ? POINTS_TO_WIN - rivalScore : chainPoints;

    // Los tantos declarados son públicos: forman parte de la historia observable.
    this.tantosRevealed = true;
    this.appendBoth(1_000 + tantoMano * 40 + tantoPie);

    final int winnerOfGame = this.addGamePoints(winner, points);
    if (winnerOfGame != NONE) {
      this.gameWinner = winnerOfGame;
      this.status = TERMINAL;
      return;
    }

    this.envidoResolved = true;
    this.status = PLAYING;
    this.turn = this.turnBeforeEnvido;
    this.turnBeforeEnvido = NONE;
  }

  private void rejectEnvido() {

    final int winner = 1 - this.turn;

    int points;
    if (this.envidoChainLen == 1) {
      points = 1;
    } else {
      points = 0;
      for (int i = 0; i < this.envidoChainLen - 1; i++) {
        if (this.envidoChain[i] == ENVIDO) {
          points += 2;
        } else if (this.envidoChain[i] == REAL_ENVIDO) {
          points += 3;
        }
      }
    }

    this.appendBoth('n');

    final int winnerOfGame = this.addGamePoints(winner, points);
    if (winnerOfGame != NONE) {
      this.gameWinner = winnerOfGame;
      this.status = TERMINAL;
      return;
    }

    this.envidoResolved = true;
    this.status = PLAYING;
    this.turn = this.turnBeforeEnvido;
    this.turnBeforeEnvido = NONE;
  }

  private void endRound(final int winner, final int points) {

    this.status = TERMINAL;
    this.turn = NONE;
    this.gameWinner = this.addGamePoints(winner, points);
  }

  /** Regla de punto exacto: 3 justo gana, pasarse de 3 pierde. NONE = el game sigue. */
  private int addGamePoints(final int role, final int points) {

    if (role == 0) {
      this.scoreMano += points;
    } else {
      this.scorePie += points;
    }
    final int score = role == 0 ? this.scoreMano : this.scorePie;
    if (score > POINTS_TO_WIN) {
      return 1 - role;
    }
    if (score == POINTS_TO_WIN) {
      return role;
    }
    return NONE;
  }

  private void removeFromHand(final int role, final int card) {

    final int base = role == 0 ? 0 : 3;
    for (int i = 0; i < 3; i++) {
      if (this.orig[base + i] == card) {
        if (role == 0) {
          this.remainingMano &= ~(1 << i);
        } else {
          this.remainingPie &= ~(1 << i);
        }
        return;
      }
    }
    throw new IllegalStateException("La carta " + Cards.name(card) + " no está en la mano");
  }

  private void appendBoth(final int token) {

    this.histMano = mix(this.histMano, token);
    this.histPie = mix(this.histPie, token);
    this.histMano0 = mix(this.histMano0, token);
    this.histPie0 = mix(this.histPie0, token);
  }

  private static void copySortedByRank(final int[] cards, final int[] dest, final int base) {

    final int[] sorted = cards.clone();
    Arrays.sort(sorted);
    // Orden canónico: rango desc; a igual rango, id asc (Arrays.sort ya dejó los ids asc).
    for (int i = 0; i < 3; i++) {
      for (int j = i + 1; j < 3; j++) {
        if (Cards.trucoRank(sorted[j]) > Cards.trucoRank(sorted[i])) {
          final int tmp = sorted[i];
          sorted[i] = sorted[j];
          sorted[j] = tmp;
        }
      }
    }
    System.arraycopy(sorted, 0, dest, base, 3);
  }

  /** Clase de mano: rangos de truco ordenados (bits altos) + tanto de envido (6 bits bajos). */
  private static int classKey(final int[] orig, final int base) {

    final int tanto = Cards.envidoScore(orig[base], orig[base + 1], orig[base + 2]);
    return (Cards.trucoRank(orig[base]) << 14) | (Cards.trucoRank(orig[base + 1]) << 10)
        | (Cards.trucoRank(orig[base + 2]) << 6) | tanto;
  }

}
