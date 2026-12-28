package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
import com.villo.truco.domain.model.bot.valueobjects.BotPersonality;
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

  private static final UsualBot BOT = new UsualBot(new BotPersonality(50, 50, 50, 50, 50));

  private static PlayTable table(final PlayPolicy.Source source, final long seed) {

    return new PlayTable(new PlayPolicy(source, EVEN), BOT,
        new SplittableRandom(seed), 100);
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
    assertThat(table.setsWonByHuman() + table.setsWonBySolver()).isGreaterThan(300);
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
  @DisplayName("cambiar de nivel arranca otro set, y en el nivel 0 decide siempre el bot de siempre")
  void changesLevel() {

    final var table = table((mano, pie, state) -> uniform(state), 11);
    table.nextRound();
    final var random = new SplittableRandom(12);

    assertThat(table.startSet(0, 4, 7).getFirst()).contains("\"nivel\":0",
        "\"puntos\":{\"vos\":0,\"solver\":0}", "\"sets\":{\"vos\":4,\"solver\":7}");
    int byTheBot = 0;
    for (int round = 0; round < 3_000; round++) {
      while (table.roundInProgress()) {
        final int[] actions = table.humanActions();
        table.play(actions[random.nextInt(actions.length)]);
      }
      byTheBot += table.lastView().contains("\"origen\":\"bot\"") ? 1 : 0;
      assertThat(table.lastView()).doesNotContain("\"origen\":\"calculada\"");
      table.nextRound();
    }
    assertThat(byTheBot).isGreaterThan(1_500);
    assertThatThrownBy(() -> table.startSet(101, 0, 0)).isInstanceOf(
        IllegalArgumentException.class);
  }

  @Test
  @DisplayName("si puede ganar el set en el acto, lo gana, diga lo que diga el libro")
  void takesCertainWins() {

    final var state = new RoundState(new int[] {13, 15, 24}, new int[] {0, 26, 37}, 2, 2);
    for (final int action : new int[] {13, 26, 0}) {
      state.apply(action);
    }

    assertThat(state.gameWinner()).isEqualTo(1);
    final var before = new RoundState(new int[] {13, 15, 24}, new int[] {0, 26, 37}, 2, 2);
    before.apply(13);
    before.apply(26);
    assertThat(before.winsForSure(0)).isTrue();
    assertThat(before.winsForSure(37)).isFalse();
  }

}
