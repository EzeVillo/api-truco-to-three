package com.villo.truco.domain.model.bot.solver;

import com.villo.truco.domain.model.bot.valueobjects.BotAction;
import com.villo.truco.domain.model.bot.valueobjects.BotEnvidoLevel;
import com.villo.truco.domain.model.bot.valueobjects.BotEnvidoResponse;
import com.villo.truco.domain.model.bot.valueobjects.BotMatchView;
import com.villo.truco.domain.model.bot.valueobjects.BotTrucoResponse;
import com.villo.truco.domain.shared.cards.valueobjects.Card;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Juega lo que dice el libro del solver. Primero mira si hay una acción que gana el set en el acto,
 * sin depender de cartas ocultas; si no, sortea entre las acciones con las probabilidades del libro.
 * Devuelve vacío cuando no puede decidir, para que resuelva el bot de siempre.
 */
public final class SolverDecisionEngine {

  private final SolverBook book;
  private final RandomGenerator random;

  public SolverDecisionEngine(final SolverBook book, final RandomGenerator random) {

    this.book = Objects.requireNonNull(book);
    this.random = Objects.requireNonNull(random);
  }

  public Optional<BotAction> decide(final SolverSituation situation, final BotMatchView view) {

    final var reconstruction = situation.reconstruct();
    if (reconstruction.isEmpty()) {
      return Optional.empty();
    }
    final var state = reconstruction.get().state();
    final var available = availableActions(view);
    final int[] legal = state.legalActions();
    if (!available.keySet().equals(toSet(legal))) {
      return Optional.empty();
    }

    for (final int action : legal) {
      if (state.winsForSure(action)) {
        return Optional.of(available.get(action));
      }
    }
    return this.book.strategyFor(reconstruction.get().scoreMano(), reconstruction.get().scorePie(),
        state).map(strategy -> available.get(legal[this.sample(strategy)]));
  }

  private int sample(final double[] strategy) {

    double roll = this.random.nextDouble();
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

  private static HashSet<Integer> toSet(final int[] actions) {

    final var set = new HashSet<Integer>();
    for (final int action : actions) {
      set.add(action);
    }
    return set;
  }

  private static Map<Integer, BotAction> availableActions(final BotMatchView view) {

    final var actions = new HashMap<Integer, BotAction>();
    if (view.play().canPlayCard()) {
      view.play().myCards()
          .forEach(card -> actions.put(codeOf(card.card()), new BotAction.PlayCard(card)));
    }
    if (view.play().canFold()) {
      actions.put(RoundState.FOLD, new BotAction.Fold());
    }
    if (view.truco().canCall()) {
      actions.put(RoundState.CALL_TRUCO, new BotAction.CallTruco(view.truco().availableCall()));
    }
    view.truco().availableResponses().forEach(
        response -> actions.put(codeOf(response), new BotAction.RespondTruco(response)));
    view.envido().availableCalls()
        .forEach(call -> actions.put(codeOf(call.level()), new BotAction.CallEnvido(call)));
    view.envido().availableResponses().forEach(
        response -> actions.put(codeOf(response), new BotAction.RespondEnvido(response)));
    return actions;
  }

  public static int codeOf(final Card card) {

    return Cards.id(card.suit().ordinal(), card.number());
  }

  public static int codeOf(final BotTrucoResponse response) {

    return switch (response) {
      case QUIERO -> RoundState.TRUCO_QUIERO;
      case NO_QUIERO -> RoundState.TRUCO_NO_QUIERO;
      case QUIERO_Y_ME_VOY_AL_MAZO -> RoundState.TRUCO_QYMVAM;
    };
  }

  public static int codeOf(final BotEnvidoLevel level) {

    return switch (level) {
      case ENVIDO -> RoundState.ENVIDO;
      case REAL_ENVIDO -> RoundState.REAL_ENVIDO;
      case FALTA_ENVIDO -> RoundState.FALTA_ENVIDO;
    };
  }

  public static int codeOf(final BotEnvidoResponse response) {

    return switch (response) {
      case QUIERO -> RoundState.ENVIDO_QUIERO;
      case NO_QUIERO -> RoundState.ENVIDO_NO_QUIERO;
    };
  }

}
