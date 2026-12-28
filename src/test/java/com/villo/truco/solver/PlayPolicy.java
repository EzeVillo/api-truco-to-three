package com.villo.truco.solver;

import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Cómo juega el solver contra una persona: usa el libro del marcador y, si la situación no está,
 * calcula la jugada en el momento. Solo mira lo que ese jugador vería en la mesa.
 */
final class PlayPolicy {

  /** Estrategias resueltas, por marcador inicial de la round. {@code null} = no hay datos. */
  interface Source {

    double[] strategyFor(int scoreMano, int scorePie, RoundState state);

  }

  private static final int ROLLOUTS = 3_000;
  /** Peso mínimo de una acción que el libro no haría: la persona sí puede hacerla. */
  private static final double SURPRISE = 0.01;

  private final Source source;
  private final double[][] values;

  PlayPolicy(final Source source, final double[][] values) {

    this.source = source;
    this.values = values;
  }

  double[] fromBook(final int scoreMano, final int scorePie, final RoundState state) {

    return this.source.strategyFor(scoreMano, scorePie, state);
  }

  /**
   * Mejor acción contra las manos del rival compatibles con lo que pasó, pesadas por cuánto las
   * jugaría así el libro. De {@code own} para acá no entra ninguna carta oculta.
   */
  int search(final int role, final int[] own, final int scoreMano, final int scorePie,
      final List<Integer> history, final int rivalTanto, final SplittableRandom random) {

    final var hidden = new java.util.ArrayList<RoundState>();
    final double[] cumulative = new double[7_770];
    double sum = 0;
    for (int i = 0; i < Cards.DECK_SIZE; i++) {
      for (int j = i + 1; j < Cards.DECK_SIZE; j++) {
        for (int k = j + 1; k < Cards.DECK_SIZE; k++) {
          if (contains(own, i) || contains(own, j) || contains(own, k)) {
            continue;
          }
          final int[] rival = {i, j, k};
          final var state = role == 0 ? new RoundState(own, rival, scoreMano, scorePie)
              : new RoundState(rival, own, scoreMano, scorePie);
          final double weight = this.replay(state, role, scoreMano, scorePie, history, rivalTanto);
          if (weight > 0) {
            sum += weight;
            cumulative[hidden.size()] = sum;
            hidden.add(state);
          }
        }
      }
    }

    final int[] actions = hidden.getFirst().legalActions();
    final double[] value = new double[actions.length];
    for (int r = 0; r < ROLLOUTS; r++) {
      final int found = java.util.Arrays.binarySearch(cumulative, 0, hidden.size(),
          random.nextDouble() * sum);
      final var sampled = hidden.get(
          Math.min(found >= 0 ? found + 1 : -found - 1, hidden.size() - 1));
      for (int a = 0; a < actions.length; a++) {
        final var child = sampled.copy();
        child.apply(actions[a]);
        final double mano = this.playOut(child, scoreMano, scorePie, random);
        value[a] += role == 0 ? mano : 1 - mano;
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

  /** Repite la historia sobre esa mano del rival. 0 = no pudo haber pasado con esas cartas. */
  private double replay(final RoundState state, final int role, final int scoreMano,
      final int scorePie, final List<Integer> history, final int rivalTanto) {

    double weight = 1;
    for (final int action : history) {
      final int[] legal = state.legalActions();
      int position = -1;
      for (int a = 0; a < legal.length; a++) {
        if (legal[a] == action) {
          position = a;
        }
      }
      if (position < 0) {
        return 0;
      }
      if (state.turn() != role) {
        final var strategy = this.source.strategyFor(scoreMano, scorePie, state);
        weight *= Math.max(SURPRISE, strategy == null ? 1.0 / legal.length : strategy[position]);
      }
      state.apply(action);
      if (action == RoundState.ENVIDO_QUIERO && state.envidoScoreOf(1 - role) != rivalTanto) {
        return 0;
      }
    }
    return weight;
  }

  private double playOut(final RoundState state, final int scoreMano, final int scorePie,
      final SplittableRandom random) {

    while (!state.isTerminal()) {
      final int[] actions = state.legalActions();
      final var strategy = this.source.strategyFor(scoreMano, scorePie, state);
      state.apply(actions[strategy == null ? random.nextInt(actions.length)
          : sample(strategy, random)]);
    }
    return this.utilityForMano(state);
  }

  double utilityForMano(final RoundState state) {

    if (state.gameWinner() >= 0) {
      return state.gameWinner() == 0 ? 1 : 0;
    }
    return 1 - this.values[state.scorePie()][state.scoreMano()];
  }

  static int sample(final double[] strategy, final SplittableRandom random) {

    double roll = random.nextDouble();
    int last = 0;
    for (int i = 0; i < strategy.length; i++) {
      if (strategy[i] > 0) {
        last = i;
        roll -= strategy[i];
        if (roll < 0) {
          return i;
        }
      }
    }
    return last;
  }

  private static boolean contains(final int[] cards, final int card) {

    return cards[0] == card || cards[1] == card || cards[2] == card;
  }

}
