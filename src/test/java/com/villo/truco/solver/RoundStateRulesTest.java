package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.bot.solver.RoundState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reglas finas del motor del solver verificadas contra escenarios deterministas.
 * La equivalencia exhaustiva contra el agregado del dominio se cubre por fuzzing en
 * {@code RoundVsSolverEquivalenceTest}.
 */
@DisplayName("RoundState (solver): reglas de la variante a 3 puntos")
class RoundStateRulesTest {

  private static final int[] NUMBER_INDEX = {-1, 0, 1, 2, 3, 4, 5, 6, -1, -1, 7, 8, 9};

  /** id de carta a partir de número y palo ('E','B','C','O'). */
  private static int card(final int number, final char suit) {

    final int suitBase = switch (suit) {
      case 'E' -> 0;
      case 'B' -> 10;
      case 'C' -> 20;
      default -> 30;
    };
    return suitBase + NUMBER_INDEX[number];
  }

  private static final int[] MANO_TANTO_33 = {card(7, 'E'), card(6, 'E'), card(12, 'C')};
  private static final int[] PIE_TANTO_5 = {card(4, 'B'), card(5, 'C'), card(12, 'O')};

  @Test
  @DisplayName("en 2-2, envido aceptado: el ganador del tanto se pasa de 3 y pierde el game")
  void envidoAcceptedAtTwoTwoOvershoots() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 2, 2);
    state.apply(RoundState.ENVIDO);
    state.apply(RoundState.ENVIDO_QUIERO);

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.scoreMano()).isEqualTo(4);
    assertThat(state.gameWinner()).isEqualTo(1);
  }

  @Test
  @DisplayName("en 2-2, falta envido aceptada vale 1: el ganador del tanto llega justo a 3")
  void faltaEnvidoAcceptedAtTwoTwoWinsExactly() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 2, 2);
    state.apply(RoundState.FALTA_ENVIDO);
    state.apply(RoundState.ENVIDO_QUIERO);

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.scoreMano()).isEqualTo(3);
    assertThat(state.gameWinner()).isEqualTo(0);
  }

  @Test
  @DisplayName("en 2-2, cualquier envido rechazado le da 1 punto al cantor: gana el game")
  void envidoRejectedAtTwoTwoGivesGameToCaller() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 2, 2);
    state.apply(RoundState.ENVIDO);
    state.apply(RoundState.ENVIDO_NO_QUIERO);

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.gameWinner()).isEqualTo(0);
  }

  @Test
  @DisplayName("falta envido aceptada en 0-0 vale 3: el ganador del tanto gana el game justo")
  void faltaEnvidoAtZeroZeroIsWorthThree() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 0, 0);
    state.apply(RoundState.FALTA_ENVIDO);
    state.apply(RoundState.ENVIDO_QUIERO);

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.scoreMano()).isEqualTo(3);
    assertThat(state.gameWinner()).isEqualTo(0);
  }

  @Test
  @DisplayName("cadena envido-envido rechazada: 2 puntos para el que subió, y la round sigue")
  void envidoEnvidoRejectedGivesTwoPointsAndPlayContinues() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 0, 0);
    state.apply(RoundState.ENVIDO);
    state.apply(RoundState.ENVIDO);
    state.apply(RoundState.ENVIDO_NO_QUIERO);

    assertThat(state.isTerminal()).isFalse();
    assertThat(state.scorePie()).isEqualTo(2);
    assertThat(state.status()).isEqualTo(RoundState.PLAYING);
    assertThat(state.turn()).isEqualTo(0);
    assertThat(state.legalActions()).doesNotContain(RoundState.ENVIDO, RoundState.REAL_ENVIDO,
        RoundState.FALTA_ENVIDO);
  }

  @Test
  @DisplayName("ancho de espada liderando la segunda mano tras ganar la primera cierra la round")
  void anchoClosesRoundWhenLeadingSecondTrick() {

    final int[] mano = {card(1, 'E'), card(3, 'E'), card(4, 'C')};
    final int[] pie = {card(2, 'B'), card(2, 'C'), card(4, 'E')};
    final var state = new RoundState(mano, pie, 0, 0);

    state.apply(card(3, 'E'));
    state.apply(card(2, 'B'));
    assertThat(state.turn()).isEqualTo(0);

    state.apply(card(1, 'E'));

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.gameWinner()).isEqualTo(-1);
    assertThat(state.scoreMano()).isEqualTo(1);
    assertThat(state.scorePie()).isZero();
  }

  @Test
  @DisplayName("el ancho de espada liderando la primera mano NO cierra la round")
  void anchoDoesNotCloseFirstTrick() {

    final int[] mano = {card(1, 'E'), card(3, 'E'), card(4, 'C')};
    final int[] pie = {card(2, 'B'), card(2, 'C'), card(4, 'E')};
    final var state = new RoundState(mano, pie, 0, 0);

    state.apply(card(1, 'E'));

    assertThat(state.isTerminal()).isFalse();
    assertThat(state.turn()).isEqualTo(1);
  }

  @Test
  @DisplayName("sin cartas en la mano no se ofrece 'quiero y me voy al mazo'")
  void qymvamUnavailableWithoutCards() {

    final int[] mano = {card(4, 'E'), card(5, 'E'), card(6, 'E')};
    final int[] pie = {card(4, 'B'), card(5, 'B'), card(7, 'C')};
    final var state = new RoundState(mano, pie, 0, 0);

    state.apply(card(4, 'E'));
    state.apply(card(4, 'B'));
    state.apply(card(5, 'E'));
    state.apply(card(5, 'B'));
    assertThat(state.tricksPlayed()).isEqualTo(2);
    assertThat(state.turn()).isEqualTo(0);

    state.apply(card(6, 'E'));
    assertThat(state.turn()).isEqualTo(1);

    state.apply(RoundState.CALL_TRUCO);

    assertThat(state.turn()).isZero();
    assertThat(state.legalActions())
        .containsExactlyInAnyOrder(RoundState.TRUCO_QUIERO, RoundState.TRUCO_NO_QUIERO,
            RoundState.CALL_TRUCO);
  }

  @Test
  @DisplayName("el mano no puede irse al mazo en primera mano sin envido resuelto ni truco")
  void manoCannotFoldEarlyButPieCan() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 0, 0);
    assertThat(state.legalActions()).doesNotContain(RoundState.FOLD);

    state.apply(MANO_TANTO_33[0]);
    assertThat(state.turn()).isEqualTo(1);
    assertThat(state.legalActions()).contains(RoundState.FOLD);
  }

  @Test
  @DisplayName("el envido está primero: responder al truco con envido lo cancela y restaura turno")
  void envidoCancelsPendingTrucoAndRestoresTurn() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 0, 0);

    state.apply(RoundState.CALL_TRUCO);
    assertThat(state.turn()).isEqualTo(1);
    assertThat(state.legalActions()).contains(RoundState.ENVIDO);

    state.apply(RoundState.ENVIDO);
    state.apply(RoundState.ENVIDO_QUIERO);

    assertThat(state.scoreMano()).isEqualTo(2);
    assertThat(state.status()).isEqualTo(RoundState.PLAYING);
    assertThat(state.turn()).isZero();
    assertThat(state.trucoLevel()).isZero();
    assertThat(state.legalActions()).contains(RoundState.CALL_TRUCO);
  }

  @Test
  @DisplayName("el que ya jugó carta en primera mano no puede responder al truco con envido")
  void responderWhoAlreadyPlayedCannotCounterTrucoWithEnvido() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 0, 0);

    state.apply(MANO_TANTO_33[0]);
    state.apply(RoundState.CALL_TRUCO);

    assertThat(state.turn()).isZero();
    assertThat(state.legalActions()).doesNotContain(RoundState.ENVIDO, RoundState.REAL_ENVIDO,
        RoundState.FALTA_ENVIDO);
  }

  @Test
  @DisplayName("tras aceptar el truco, solo el que aceptó puede escalar a retruco")
  void onlyAcceptorCanEscalateAfterAcceptingTruco() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 0, 0);

    state.apply(RoundState.CALL_TRUCO);
    state.apply(RoundState.TRUCO_QUIERO);

    assertThat(state.turn()).isZero();
    assertThat(state.legalActions()).doesNotContain(RoundState.CALL_TRUCO);

    state.apply(MANO_TANTO_33[0]);
    assertThat(state.turn()).isEqualTo(1);
    assertThat(state.legalActions()).contains(RoundState.CALL_TRUCO);
  }

  @Test
  @DisplayName("tres pardas: la round es del mano")
  void threeTiesGoToMano() {

    final int[] mano = {card(4, 'E'), card(5, 'E'), card(6, 'E')};
    final int[] pie = {card(4, 'B'), card(5, 'B'), card(6, 'B')};
    final var state = new RoundState(mano, pie, 0, 0);

    state.apply(card(4, 'E'));
    state.apply(card(4, 'B'));
    state.apply(card(5, 'E'));
    state.apply(card(5, 'B'));
    state.apply(card(6, 'E'));
    state.apply(card(6, 'B'));

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.scoreMano()).isEqualTo(1);
    assertThat(state.scorePie()).isZero();
  }

  @Test
  @DisplayName("primera parda y segunda ganada definen la round para el ganador de la segunda")
  void tieThenWinResolvesRound() {

    final int[] mano = {card(4, 'E'), card(5, 'E'), card(6, 'E')};
    final int[] pie = {card(4, 'B'), card(3, 'B'), card(6, 'B')};
    final var state = new RoundState(mano, pie, 0, 0);

    state.apply(card(4, 'E'));
    state.apply(card(4, 'B'));
    assertThat(state.turn()).isZero();

    state.apply(card(5, 'E'));
    state.apply(card(3, 'B'));

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.scorePie()).isEqualTo(1);
    assertThat(state.scoreMano()).isZero();
  }

  @Test
  @DisplayName("QYMVAM sobre retruco: el caller recibe 3 y en 2-x se pasa y pierde")
  void qymvamOverRetrucoOvershootsCallerAtTwo() {

    final var state = new RoundState(MANO_TANTO_33, PIE_TANTO_5, 2, 1);

    state.apply(RoundState.CALL_TRUCO);
    state.apply(RoundState.TRUCO_QUIERO);
    state.apply(MANO_TANTO_33[0]);
    state.apply(RoundState.CALL_TRUCO);

    assertThat(state.turn()).isZero();
    state.apply(RoundState.TRUCO_QYMVAM);

    assertThat(state.isTerminal()).isTrue();
    assertThat(state.scorePie()).isEqualTo(4);
    assertThat(state.gameWinner()).isZero();
  }

}
