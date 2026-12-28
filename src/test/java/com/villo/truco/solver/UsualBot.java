package com.villo.truco.solver;

import com.villo.truco.domain.model.bot.BotDecisionEngine;
import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
import com.villo.truco.domain.model.bot.solver.SolverDecisionEngine;
import com.villo.truco.domain.model.bot.valueobjects.BotAction;
import com.villo.truco.domain.model.bot.valueobjects.BotCard;
import com.villo.truco.domain.model.bot.valueobjects.BotEnvidoCall;
import com.villo.truco.domain.model.bot.valueobjects.BotEnvidoLevel;
import com.villo.truco.domain.model.bot.valueobjects.BotEnvidoResponse;
import com.villo.truco.domain.model.bot.valueobjects.BotMatchView;
import com.villo.truco.domain.model.bot.valueobjects.BotPersonality;
import com.villo.truco.domain.model.bot.valueobjects.BotTrucoCall;
import com.villo.truco.domain.model.bot.valueobjects.BotTrucoResponse;
import com.villo.truco.domain.shared.cards.valueobjects.Card;
import com.villo.truco.domain.shared.cards.valueobjects.Suit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** El bot del backend sentado a la mesa local: traduce el estado del solver a lo que él ve. */
final class UsualBot {

  private static final int POINTS_TO_WIN = 3;

  private final BotDecisionEngine engine;

  UsualBot(final BotPersonality personality) {

    this.engine = new BotDecisionEngine(personality,
        cards -> cards.size() == 3 ? Cards.envidoScore(code(cards.get(0)), code(cards.get(1)),
            code(cards.get(2))) : Cards.envidoValue(code(cards.getFirst())));
  }

  private static int code(final Card card) {

    return SolverDecisionEngine.codeOf(card);
  }

  private static BotCard botCard(final int card) {

    return new BotCard(Cards.trucoRank(card),
        Card.of(Suit.values()[Cards.suit(card)], Cards.number(card)));
  }

  int decide(final RoundState state, final List<Integer> own, final List<Integer> rival,
      final List<Integer> history) {

    final int role = state.turn();
    final int mine = role == 0 ? state.scoreMano() : state.scorePie();
    final int theirs = role == 0 ? state.scorePie() : state.scoreMano();
    final var legal = Arrays.stream(state.legalActions()).boxed().toList();
    final var hand = Arrays.stream(state.cardsOf(role)).filter(card -> !own.contains(card))
        .mapToObj(UsualBot::botCard).toList();
    final int stake = state.trucoLevel() == 0 ? 1 : state.trucoLevel() + 1;
    final boolean canFold = legal.contains(RoundState.FOLD);

    final var play = new BotMatchView.PlayContext(hand, mine, theirs,
        rival.size() > own.size() ? botCard(rival.getLast()) : null, state.envidoScoreOf(role),
        state.tricksPlayed(), role == 0, state.status() == RoundState.PLAYING, canFold,
        canFold && theirs + stake > POINTS_TO_WIN, POINTS_TO_WIN, 3 - rival.size());

    final var responses = Arrays.stream(BotTrucoResponse.values())
        .filter(response -> legal.contains(SolverDecisionEngine.codeOf(response))).toList();
    final var truco = new BotMatchView.TrucoContext(
        legal.contains(RoundState.CALL_TRUCO) ? new BotTrucoCall(state.trucoLevel() + 2,
            state.trucoLevel() + 1) : null, responses,
        state.trucoLevel() > 0 ? new BotTrucoCall(state.trucoLevel() + 1, state.trucoLevel())
            : null);

    final var action = this.engine.decide(
        new BotMatchView(play, truco, envido(state, mine, theirs, legal, history)));
    return switch (action) {
      case BotAction.PlayCard card -> code(card.card().card());
      case BotAction.CallTruco ignored -> RoundState.CALL_TRUCO;
      case BotAction.CallEnvido call -> SolverDecisionEngine.codeOf(call.call().level());
      case BotAction.RespondEnvido answer -> SolverDecisionEngine.codeOf(answer.response());
      case BotAction.RespondTruco answer -> SolverDecisionEngine.codeOf(answer.response());
      case BotAction.Fold ignored -> RoundState.FOLD;
    };
  }

  private static BotMatchView.EnvidoContext envido(final RoundState state, final int mine,
      final int theirs, final List<Integer> legal, final List<Integer> history) {

    final boolean pending = state.status() == RoundState.ENVIDO_PENDING;
    final var chain = pending ? history.stream().filter(
        action -> action >= RoundState.ENVIDO && action <= RoundState.FALTA_ENVIDO).toList()
        : List.<Integer>of();
    final var calls = new ArrayList<BotEnvidoCall>();
    for (final var level : BotEnvidoLevel.values()) {
      final int code = SolverDecisionEngine.codeOf(level);
      if (legal.contains(code)) {
        final var raised = new ArrayList<>(chain);
        raised.add(code);
        calls.add(call(raised, level, mine, theirs));
      }
    }
    final var current = chain.stream()
        .map(code -> call(List.of(code), levelOf(code), mine, theirs)).toList();
    BotMatchView.PendingEnvidoOutcome outcome = null;
    if (pending) {
      final var whole = call(chain, levelOf(chain.getLast()), mine, theirs);
      outcome = new BotMatchView.PendingEnvidoOutcome(whole.acceptedPointsIfBotWins(),
          whole.acceptedPointsIfRivalWins(), whole.rejectedPointsIfRivalDeclines());
    }
    return new BotMatchView.EnvidoContext(calls,
        pending ? List.of(BotEnvidoResponse.values()) : List.of(), current, outcome);
  }

  private static BotEnvidoLevel levelOf(final int code) {

    return BotEnvidoLevel.values()[code - RoundState.ENVIDO];
  }

  private static BotEnvidoCall call(final List<Integer> chain, final BotEnvidoLevel level,
      final int mine, final int theirs) {

    final boolean falta = chain.contains(RoundState.FALTA_ENVIDO);
    final int accepted = points(chain);
    final int rejected = chain.size() == 1 ? 1 : points(chain.subList(0, chain.size() - 1));
    return new BotEnvidoCall(falta ? POINTS_TO_WIN - theirs : accepted,
        falta ? POINTS_TO_WIN - mine : accepted, rejected, level);
  }

  private static int points(final List<Integer> chain) {

    return chain.stream().mapToInt(code -> switch (code) {
      case RoundState.ENVIDO -> 2;
      case RoundState.REAL_ENVIDO -> 3;
      default -> 0;
    }).sum();
  }

}
