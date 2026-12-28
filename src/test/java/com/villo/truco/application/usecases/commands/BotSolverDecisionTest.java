package com.villo.truco.application.usecases.commands;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.bot.solver.RoundState;
import com.villo.truco.domain.model.bot.solver.SolverBook;
import com.villo.truco.domain.model.bot.solver.SolverDecisionEngine;
import com.villo.truco.domain.model.bot.solver.SolverSituation;
import com.villo.truco.domain.model.bot.valueobjects.BotAction;
import com.villo.truco.domain.model.match.Match;
import com.villo.truco.domain.model.match.valueobjects.MatchRules;
import com.villo.truco.domain.shared.cards.valueobjects.Card;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("El bot consulta al solver con la ronda real")
class BotSolverDecisionTest {

  private final PlayerId one = PlayerId.generate();
  private final PlayerId two = PlayerId.generate();

  private static int[] codes(final List<Card> cards) {

    return cards.stream().mapToInt(SolverDecisionEngine::codeOf).toArray();
  }

  private Match newMatch() {

    final var match = Match.createReady(this.one, this.two,
        MatchRules.fromSetsToPlay(SetsToPlay.of(5), true));
    match.startMatch(this.one);
    match.startMatch(this.two);
    return match;
  }

  private static void perform(final Match match, final PlayerId player, final BotAction action) {

    switch (action) {
      case BotAction.PlayCard play -> match.playCard(player, MatchToBotACL.toCard(play.card()));
      case BotAction.CallTruco ignored -> match.callTruco(player);
      case BotAction.CallEnvido call ->
          match.callEnvido(player, MatchToBotACL.toEnvidoCall(call.call()));
      case BotAction.RespondEnvido answer -> {
        switch (answer.response()) {
          case QUIERO -> match.acceptEnvido(player);
          case NO_QUIERO -> match.rejectEnvido(player);
        }
      }
      case BotAction.RespondTruco answer -> {
        switch (answer.response()) {
          case QUIERO -> match.acceptTruco(player);
          case NO_QUIERO -> match.rejectTruco(player);
          case QUIERO_Y_ME_VOY_AL_MAZO -> match.acceptTrucoAndFold(player);
        }
      }
      case BotAction.Fold ignored -> match.fold(player);
    }
  }

  @Test
  @DisplayName("en partidas enteras, la situación armada desde una silla es la misma que con todas las cartas")
  void rebuildsTheSameSituationWithoutHiddenCards() {

    final var random = new Random(20261228);
    int decisions = 0;
    int envidosQueridos = 0;
    int certainWins = 0;

    for (int m = 0; m < 400; m++) {
      final var match = this.newMatch();
      RoundState real = null;
      int realMano = 0;
      int realPie = 0;
      int previousActions = Integer.MAX_VALUE;
      while (!match.isFinished()) {
        final var player = match.getCurrentTurn();
        final var history = match.getRoundHistoryFor(player).orElseThrow();
        if (history.actions().isEmpty() || history.actions().size() < previousActions) {
          final var rival = player.equals(this.one) ? this.two : this.one;
          realMano = history.isMano() ? history.myScore() : history.rivalScore();
          realPie = history.isMano() ? history.rivalScore() : history.myScore();
          final var mine = codes(match.getCardsOf(player));
          final var theirs = codes(match.getCardsOf(rival));
          real = new RoundState(history.isMano() ? mine : theirs, history.isMano() ? theirs : mine,
              realMano, realPie);
        }
        previousActions = history.actions().size();

        final var expected = real;
        final int expectedMano = realMano;
        final int expectedPie = realPie;
        final SolverBook uniform = (mano, pie, state) -> {
          assertThat(state.infosetKey()).isEqualTo(expected.infosetKey());
          assertThat(new int[] {mano, pie}).containsExactly(expectedMano, expectedPie);
          final var strategy = new double[state.legalActions().length];
          Arrays.fill(strategy, 1.0 / strategy.length);
          return Optional.of(strategy);
        };
        final var situation = RoundToSolverACL.translate(history);
        final var action = new SolverDecisionEngine(uniform, random).decide(situation,
            MatchToBotACL.translate(match.getDecisionViewFor(player)));
        assertThat(action).as("acciones %s", situation.actions()).isPresent();

        decisions++;
        if (history.rivalEnvido() != null) {
          envidosQueridos++;
        }
        final int setsBefore = match.getSetsWonPlayerOne() + match.getSetsWonPlayerTwo();
        final int actionCode = this.codeOf(action.get());
        perform(match, player, action.get());
        expected.apply(actionCode);
        if (match.getSetsWonPlayerOne() + match.getSetsWonPlayerTwo() > setsBefore) {
          certainWins++;
          previousActions = Integer.MAX_VALUE;
        }
      }
    }
    assertThat(decisions).isGreaterThan(5_000);
    assertThat(envidosQueridos).isGreaterThan(100);
    assertThat(certainWins).isGreaterThan(1_000);
  }

  private int codeOf(final BotAction action) {

    return switch (action) {
      case BotAction.PlayCard play -> SolverDecisionEngine.codeOf(play.card().card());
      case BotAction.CallTruco ignored -> RoundState.CALL_TRUCO;
      case BotAction.CallEnvido call -> SolverDecisionEngine.codeOf(call.call().level());
      case BotAction.RespondEnvido answer -> SolverDecisionEngine.codeOf(answer.response());
      case BotAction.RespondTruco answer -> SolverDecisionEngine.codeOf(answer.response());
      case BotAction.Fold ignored -> RoundState.FOLD;
    };
  }

  @Test
  @DisplayName("si el libro no trae la situación, no decide")
  void yieldsWhenTheBookHasNothing() {

    final var match = this.newMatch();
    final var player = match.getCurrentTurn();
    final var engine = new SolverDecisionEngine((mano, pie, state) -> Optional.empty(),
        new Random(1));

    assertThat(engine.decide(RoundToSolverACL.translate(match.getRoundHistoryFor(player)
        .orElseThrow()), MatchToBotACL.translate(match.getDecisionViewFor(player)))).isEmpty();
  }

  @Test
  @DisplayName("una ronda guardada sin historia no se le pregunta al solver")
  void yieldsWhenTheHistoryIsIncomplete() {

    final var match = this.newMatch();
    final var mano = match.getCurrentTurn();
    match.playCard(mano, match.getCardsOf(mano).getFirst());
    final var pie = match.getCurrentTurn();
    final var history = match.getRoundHistoryFor(pie).orElseThrow();
    final var lost = new ArrayList<>(RoundToSolverACL.translate(history).dealtCards());
    final var withoutHistory = new SolverSituation(1, 0, 0,
        lost, List.of(), null);
    final var engine = new SolverDecisionEngine((a, b, state) -> {
      throw new AssertionError("no debía consultar");
    }, new Random(1));

    assertThat(engine.decide(withoutHistory,
        MatchToBotACL.translate(match.getDecisionViewFor(pie)))).isEmpty();
  }

}
