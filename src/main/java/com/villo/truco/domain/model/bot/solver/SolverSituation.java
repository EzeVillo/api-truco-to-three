package com.villo.truco.domain.model.bot.solver;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * La ronda en curso como la ve quien tiene que jugar: su rol (0 = mano, 1 = pie), los puntos
 * actuales, sus tres cartas y las acciones públicas en orden, con los códigos de
 * {@link RoundState}. {@code rivalEnvido} es el tanto que cantó el rival, o {@code null}.
 */
public record SolverSituation(int role, int myScore, int rivalScore, List<Integer> dealtCards,
                              List<Integer> actions, Integer rivalEnvido) {

  private static final int POINTS_TO_WIN = 3;

  public SolverSituation {

    dealtCards = List.copyOf(dealtCards);
    actions = List.copyOf(actions);
  }

  /**
   * La ronda reconstruida desde el reparto. Las cartas del rival que todavía no se vieron son de
   * relleno: respetan el tanto que cantó y no influyen en la clave ni en las acciones. Vacío si la
   * historia no alcanza para explicar los puntos actuales (rondas guardadas sin historia).
   */
  Optional<Reconstruction> reconstruct() {

    final int[] own = this.dealtCards.stream().mapToInt(Integer::intValue).toArray();
    final int[] rival = own.length == 3 ? this.possibleRivalHand(own) : null;
    if (rival == null) {
      return Optional.empty();
    }
    final int currentMano = this.role == 0 ? this.myScore : this.rivalScore;
    final int currentPie = this.role == 0 ? this.rivalScore : this.myScore;

    // El envido suma en el medio de la ronda: se busca el marcador inicial que da el actual.
    for (int mano = 0; mano < POINTS_TO_WIN; mano++) {
      for (int pie = 0; pie < POINTS_TO_WIN; pie++) {
        final var state = new RoundState(this.role == 0 ? own : rival,
            this.role == 0 ? rival : own, mano, pie);
        if (this.replayOn(state) && state.scoreMano() == currentMano
            && state.scorePie() == currentPie) {
          return Optional.of(new Reconstruction(mano, pie, state));
        }
      }
    }
    return Optional.empty();
  }

  private boolean replayOn(final RoundState state) {

    for (final int action : this.actions) {
      if (state.isTerminal() || Arrays.stream(state.legalActions())
          .noneMatch(legal -> legal == action)) {
        return false;
      }
      state.apply(action);
    }
    return !state.isTerminal() && state.turn() == this.role;
  }

  private int[] possibleRivalHand(final int[] own) {

    final int[] shown = this.actions.stream().mapToInt(Integer::intValue)
        .filter(action -> action < Cards.DECK_SIZE).filter(card -> !contains(own, card)).toArray();
    for (int i = 0; i < Cards.DECK_SIZE; i++) {
      for (int j = i + 1; j < Cards.DECK_SIZE; j++) {
        for (int k = j + 1; k < Cards.DECK_SIZE; k++) {
          final int[] hand = {i, j, k};
          if (!contains(own, i) && !contains(own, j) && !contains(own, k)
              && Arrays.stream(shown).allMatch(card -> contains(hand, card)) && (
              this.rivalEnvido == null || Cards.envidoScore(i, j, k) == this.rivalEnvido)) {
            return hand;
          }
        }
      }
    }
    return null;
  }

  private static boolean contains(final int[] cards, final int card) {

    return Arrays.stream(cards).anyMatch(other -> other == card);
  }

  record Reconstruction(int scoreMano, int scorePie, RoundState state) {

  }

}
