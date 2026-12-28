package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
import java.util.HashMap;
import java.util.SplittableRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("RoundState: qué situaciones comparten infoset")
class InfosetAbstractionTest {

  // Ids: palo * 10 + índice en {1,2,3,4,5,6,7,10,11,12}; palos E, B, C, O.
  private static final int CUATRO_E = 3;
  private static final int CINCO_E = 4;
  private static final int SEIS_E = 5;
  private static final int CUATRO_B = 13;
  private static final int CINCO_B = 14;
  private static final int CUATRO_C = 23;
  private static final int SEIS_C = 25;
  private static final int REY_C = 29;
  private static final int REY_O = 39;
  private static final int TRES_O = 32;
  private static final int DOS_B = 11;

  @Test
  @DisplayName("misma clave implica mismas acciones legales, en todos los marcadores")
  void sameKeyMeansSameLegalActions() {

    final var random = new SplittableRandom(20261227);
    for (int score = 0; score < 9; score++) {
      final var seen = new HashMap<Long, String>();
      for (int i = 0; i < 40_000; i++) {
        final int[] deck = random.ints(0, Cards.DECK_SIZE).distinct().limit(6).toArray();
        final var state = new RoundState(new int[] {deck[0], deck[1], deck[2]},
            new int[] {deck[3], deck[4], deck[5]}, score / 3, score % 3);
        while (!state.isTerminal()) {
          final int[] actions = state.legalActions();
          final var signature = new StringBuilder();
          for (final int action : actions) {
            signature.append(action < Cards.DECK_SIZE ? Cards.trucoRank(action) : action)
                .append(' ');
          }
          final var previous = seen.putIfAbsent(state.infosetKey(), signature.toString());
          if (previous != null) {
            assertThat(signature.toString()).isEqualTo(previous);
          }
          state.apply(actions[random.nextInt(actions.length)]);
        }
      }
    }
  }

  @Test
  @DisplayName("con el envido abierto, el tanto propio distingue situaciones")
  void tantoMattersWhileEnvidoIsOpen() {

    assertThat(manoKeyAfter(new int[] {CUATRO_E, CINCO_E, SEIS_C}))
        .isNotEqualTo(manoKeyAfter(new int[] {CUATRO_E, CINCO_B, SEIS_C}));
  }

  @Test
  @DisplayName("cerrado el envido sin tantos cantados, el tanto propio deja de distinguir")
  void tantoIsDroppedOnceEnvidoIsClosed() {

    final int[] line = {CUATRO_E, REY_O};
    final var suited = after(new int[] {CUATRO_E, CINCO_E, SEIS_C}, line);
    final var unsuited = after(new int[] {CUATRO_E, CINCO_B, SEIS_C}, line);
    suited.apply(TRES_O);
    unsuited.apply(TRES_O);

    assertThat(suited.turn()).isZero();
    assertThat(suited.infosetKey()).isEqualTo(unsuited.infosetKey());
  }

  @Test
  @DisplayName("con tantos cantados, importa si el rival repite palo")
  void rivalSuitPatternMattersAfterTantosAreDeclared() {

    final int[] mano = {CUATRO_E, CINCO_E, SEIS_E};
    final int[] prefix = {RoundState.ENVIDO, RoundState.ENVIDO_QUIERO, CUATRO_E};
    // Mismos rangos y mismo tanto (6) del rival; en un caso repite palo y en el otro no.
    final var repeats = new RoundState(mano, new int[] {REY_O, TRES_O, DOS_B}, 0, 0);
    final var differs = new RoundState(mano, new int[] {REY_C, TRES_O, DOS_B}, 0, 0);
    for (final int action : prefix) {
      repeats.apply(action);
      differs.apply(action);
    }
    repeats.apply(REY_O);
    differs.apply(REY_C);
    repeats.apply(TRES_O);
    differs.apply(TRES_O);

    assertThat(repeats.infosetKey()).isNotEqualTo(differs.infosetKey());
  }

  @Test
  @DisplayName("el palo de la primera carta del rival no distingue situaciones")
  void firstRivalSuitIsIrrelevant() {

    final int[] pie = {REY_O, TRES_O, DOS_B};
    final var first = new RoundState(new int[] {CUATRO_B, CINCO_E, SEIS_C}, pie, 0, 0);
    final var second = new RoundState(new int[] {CUATRO_C, CINCO_E, SEIS_C}, pie, 0, 0);
    first.apply(CUATRO_B);
    second.apply(CUATRO_C);

    assertThat(first.infosetKey()).isEqualTo(second.infosetKey());
  }

  private static long manoKeyAfter(final int[] mano) {

    return new RoundState(mano, new int[] {REY_O, TRES_O, DOS_B}, 0, 0).infosetKey();
  }

  private static RoundState after(final int[] mano, final int[] actions) {

    final var state = new RoundState(mano, new int[] {REY_O, TRES_O, DOS_B}, 0, 0);
    for (final int action : actions) {
      state.apply(action);
    }
    return state;
  }

}
