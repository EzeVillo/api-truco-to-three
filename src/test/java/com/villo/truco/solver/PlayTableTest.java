package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Mesa para jugar contra el solver")
class PlayTableTest {

  private static final double[][] EVEN = {{.5, .5, .5}, {.5, .5, .5}, {.5, .5, .5}};

  private static PlayTable table(final PlayPolicy.Source source, final long seed) {

    return new PlayTable(new PlayPolicy(source, EVEN), new SplittableRandom(seed), 0, 0);
  }

  private static double[] uniform(final RoundState state) {

    final var strategy = new double[state.legalActions().length];
    java.util.Arrays.fill(strategy, 1.0 / strategy.length);
    return strategy;
  }

  private static List<String> matches(final String regex, final String text) {

    final Matcher matcher = Pattern.compile(regex).matcher(text);
    final var found = new ArrayList<String>();
    while (matcher.find()) {
      found.add(matcher.group(1));
    }
    return found;
  }

  @Test
  @DisplayName("mientras se juega, la vista solo trae las cartas propias y las que están en la mesa")
  void neverLeaksHiddenCards() {

    final var table = table((mano, pie, state) -> uniform(state), 5);
    final var random = new SplittableRandom(6);
    int inProgress = 0;
    for (int round = 0; round < 2_000; round++) {
      final var views = new ArrayList<>(table.nextRound());
      while (table.roundInProgress()) {
        final int[] actions = table.humanActions();
        views.addAll(table.play(actions[random.nextInt(actions.length)]));
      }
      final String ending = views.getLast();
      final var solverHand = matches("\"img\":\"([^\"]+)\"",
          ending.substring(ending.indexOf("\"cartasSolver\":[")));
      assertThat(solverHand).hasSize(3);
      for (final var view : views.subList(0, views.size() - 1)) {
        inProgress++;
        assertThat(view).contains("\"fin\":null").doesNotContain("opciones");
        final var onTable = matches("\"solver\":\\{\"id\":\\d+,\"nombre\":\"[^\"]+\",\"img\":\"([^\"]+)",
            view);
        final var visible = matches("\"img\":\"([^\"]+)\"", view);
        assertThat(solverHand.stream().filter(visible::contains).toList())
            .containsExactlyInAnyOrderElementsOf(onTable);
      }
    }
    assertThat(inProgress).isGreaterThan(2_000);
    assertThat(table.gamesWonByHuman() + table.gamesWonBySolver()).isGreaterThan(300);
  }

  @Test
  @DisplayName("sin libro calcula la jugada: en 2-2 y abajo en la primera, no se va ni pierde la segunda")
  void searchesWhenTheBookHasNothing() {

    final var policy = new PlayPolicy((mano, pie, state) -> null, EVEN);
    final int fourOfClubs = 13;
    final int sixOfClubs = 15;
    final int fiveOfCups = 24;
    final int sevenOfCups = 26;
    // El pie ganó la primera y salió con el 7 de copa: solo el ancho lo mata.
    final var history = List.of(fourOfClubs, sixOfClubs, sevenOfCups);

    final int action = policy.search(0, new int[] {Cards.ANCHO_ESPADA, fourOfClubs, fiveOfCups}, 2,
        2, history, -1, new SplittableRandom(1));

    assertThat(action).isIn(Cards.ANCHO_ESPADA, RoundState.CALL_TRUCO);
  }

  @Test
  @DisplayName("juega partidas enteras aunque no haya ningún libro")
  void playsWithoutBooks() {

    final var table = table((mano, pie, state) -> null, 8);
    final var random = new SplittableRandom(9);
    for (int round = 0; round < 15; round++) {
      table.nextRound();
      while (table.roundInProgress()) {
        final int[] actions = table.humanActions();
        table.play(actions[random.nextInt(actions.length)]);
      }
    }
    assertThat(table.lastView()).contains("\"titulo\"");
  }

  @Test
  @DisplayName("rechaza jugadas ilegales y no reparte con una ronda en curso")
  void rejectsIllegalMoves() {

    final var table = table((mano, pie, state) -> uniform(state), 3);
    do {
      table.nextRound();
    } while (!table.roundInProgress());

    assertThatThrownBy(() -> table.play(999)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(table::nextRound).isInstanceOf(IllegalStateException.class);
  }

  @Test
  @DisplayName("descarta las jugadas de menos del 3 % y reparte su peso")
  void dropsRareActions() {

    assertThat(PlayTable.dropRare(new double[] {0.01, 0.495, 0.495})).containsExactly(0, 0.5, 0.5);
    assertThat(PlayTable.dropRare(null)).isNull();
  }

}
