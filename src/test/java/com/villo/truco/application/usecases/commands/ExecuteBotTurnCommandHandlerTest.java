package com.villo.truco.application.usecases.commands;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.application.commands.CallEnvidoCommand;
import com.villo.truco.application.commands.CallTrucoCommand;
import com.villo.truco.application.commands.ExecuteBotTurnCommand;
import com.villo.truco.application.commands.FoldCommand;
import com.villo.truco.application.commands.PlayCardCommand;
import com.villo.truco.application.commands.RespondEnvidoCommand;
import com.villo.truco.application.commands.RespondTrucoCommand;
import com.villo.truco.application.ports.BotRegistry;
import com.villo.truco.application.ports.in.CallEnvidoUseCase;
import com.villo.truco.application.ports.in.CallTrucoUseCase;
import com.villo.truco.application.ports.in.FoldUseCase;
import com.villo.truco.application.ports.in.PlayCardUseCase;
import com.villo.truco.application.ports.in.RespondEnvidoUseCase;
import com.villo.truco.application.ports.in.RespondTrucoUseCase;
import com.villo.truco.domain.model.bot.BotProfile;
import com.villo.truco.domain.model.bot.solver.RoundState;
import com.villo.truco.domain.model.bot.solver.SolverBook;
import com.villo.truco.domain.model.bot.solver.SolverDecisionEngine;
import com.villo.truco.domain.model.bot.valueobjects.BotPersonality;
import com.villo.truco.domain.model.bot.valueobjects.SolverShare;
import com.villo.truco.domain.model.match.Match;
import com.villo.truco.domain.model.match.valueobjects.EnvidoCall;
import com.villo.truco.domain.model.match.valueobjects.MatchRules;
import com.villo.truco.domain.ports.MatchQueryRepository;
import com.villo.truco.domain.shared.pagination.CursorPageQuery;
import com.villo.truco.domain.shared.pagination.CursorPageResult;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ExecuteBotTurnCommandHandlerTest {

  private static BotRegistry registryWith(final PlayerId botPlayerId, final int solverShare) {

    final var profile = new BotProfile(botPlayerId, "bot", new BotPersonality(50, 50, 50, 50, 50),
        new SolverShare(solverShare));

    return new BotRegistry() {
      @Override
      public boolean isBot(final PlayerId playerId) {

        return botPlayerId.equals(playerId);
      }

      @Override
      public Optional<BotProfile> getProfile(final PlayerId playerId) {

        return botPlayerId.equals(playerId) ? Optional.of(profile) : Optional.empty();
      }

      @Override
      public List<BotProfile> getAll() {

        return List.of(profile);
      }

      @Override
      public void register(final BotProfile ignored) {

      }
    };
  }

  private static MatchQueryRepository repositoryWith(final Match match) {

    return new MatchQueryRepository() {
      @Override
      public Optional<Match> findById(final MatchId matchId) {

        return Optional.of(match);
      }

      @Override
      public boolean hasActiveMatch(final PlayerId playerId) {

        return false;
      }

      @Override
      public boolean hasUnfinishedMatch(final PlayerId playerId) {

        return false;
      }

      @Override
      public Optional<Match> findUnfinishedByPlayer(final PlayerId playerId) {

        return Optional.empty();
      }

      @Override
      public List<MatchId> findIdleMatchIds(final Instant idleSince) {

        return List.of();
      }

      @Override
      public List<Match> findPublicWaiting() {

        return List.of();
      }

      @Override
      public CursorPageResult<Match> findPublicWaiting(final CursorPageQuery pageQuery) {

        return new CursorPageResult<>(findPublicWaiting(), null);
      }

      @Override
      public Set<PlayerId> findPlayersWithUnfinishedMatch(final Set<PlayerId> playerIds) {

        return Set.of();
      }

      @Override
      public Map<PlayerId, Match> findUnfinishedByPlayers(final Set<PlayerId> playerIds) {

        return Map.of();
      }
    };
  }

  private static Match matchReadyForWinningFold(final PlayerId botPlayer,
      final PlayerId rivalPlayer) {

    final var match = Match.createReady(botPlayer, rivalPlayer,
        MatchRules.fromSetsToPlay(SetsToPlay.of(5), true));
    match.startMatch(botPlayer);
    match.startMatch(rivalPlayer);

    awardPoint(match, botPlayer, rivalPlayer);
    awardPoint(match, rivalPlayer, botPlayer);
    awardPoint(match, rivalPlayer, botPlayer);

    if (!match.getCurrentTurn().equals(botPlayer)) {
      match.playCard(rivalPlayer, match.getCardsOf(rivalPlayer).getFirst());
    }

    match.callTruco(botPlayer);
    match.acceptTruco(rivalPlayer);
    return match;
  }

  private static void awardPoint(final Match match, final PlayerId scorer, final PlayerId rival) {

    final var scoreBefore =
        scorer.equals(match.getPlayerOne()) ? match.getScorePlayerOne() : match.getScorePlayerTwo();

    while ((scorer.equals(match.getPlayerOne()) ? match.getScorePlayerOne()
        : match.getScorePlayerTwo()) == scoreBefore) {
      if (match.getCurrentTurn().equals(scorer)) {
        match.callTruco(scorer);
        match.rejectTruco(rival);
      } else {
        match.playCard(rival, match.getCardsOf(rival).getFirst());
      }
    }
  }

  private static void assertDispatchedFor(final Object command, final MatchId matchId,
      final PlayerId botPlayerId) {

    if (command instanceof PlayCardCommand playCardCommand) {
      assertThat(playCardCommand.matchId()).isEqualTo(matchId);
      assertThat(playCardCommand.playerId()).isEqualTo(botPlayerId);
      return;
    }
    if (command instanceof CallTrucoCommand(MatchId id, PlayerId playerId)) {
      assertThat(id).isEqualTo(matchId);
      assertThat(playerId).isEqualTo(botPlayerId);
      return;
    }
    if (command instanceof RespondTrucoCommand respondTrucoCommand) {
      assertThat(respondTrucoCommand.matchId()).isEqualTo(matchId);
      assertThat(respondTrucoCommand.playerId()).isEqualTo(botPlayerId);
      return;
    }
    if (command instanceof CallEnvidoCommand callEnvidoCommand) {
      assertThat(callEnvidoCommand.matchId()).isEqualTo(matchId);
      assertThat(callEnvidoCommand.playerId()).isEqualTo(botPlayerId);
      return;
    }
    if (command instanceof RespondEnvidoCommand respondEnvidoCommand) {
      assertThat(respondEnvidoCommand.matchId()).isEqualTo(matchId);
      assertThat(respondEnvidoCommand.playerId()).isEqualTo(botPlayerId);
      return;
    }
    if (command instanceof FoldCommand(MatchId id, PlayerId playerId)) {
      assertThat(id).isEqualTo(matchId);
      assertThat(playerId).isEqualTo(botPlayerId);
      return;
    }

    throw new AssertionError("Unexpected command type: " + command.getClass().getName());
  }

  @Test
  @DisplayName("usa la vista de decision del match y despacha exactamente una accion")
  void dispatchesExactlyOneBotAction() {

    final var botPlayer = PlayerId.generate();
    final var rivalPlayer = PlayerId.generate();
    final var match = Match.createReady(botPlayer, rivalPlayer,
        MatchRules.fromSetsToPlay(SetsToPlay.of(5), true));
    match.startMatch(botPlayer);
    match.startMatch(rivalPlayer);

    final var dispatchedCommands = new ArrayList<>();
    final PlayCardUseCase playCardUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final CallTrucoUseCase callTrucoUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final RespondTrucoUseCase respondTrucoUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final CallEnvidoUseCase callEnvidoUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final RespondEnvidoUseCase respondEnvidoUseCase = command -> {
      dispatchedCommands.add(command);
      return null;
    };
    final FoldUseCase foldUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };

    final var handler = new ExecuteBotTurnCommandHandler(registryWith(botPlayer, 0),
        repositoryWith(match), playCardUseCase, callTrucoUseCase, respondTrucoUseCase,
        callEnvidoUseCase, respondEnvidoUseCase, foldUseCase, new MatchEnvidoScoring(),
        new SolverDecisionEngine((mano, pie, state) -> Optional.empty(), new Random(1)),
        new Random(1));

    handler.handle(new ExecuteBotTurnCommand(match.getId(), botPlayer));

    assertThat(dispatchedCommands).singleElement()
        .satisfies(command -> assertDispatchedFor(command, match.getId(), botPlayer));
  }

  @Test
  @DisplayName("despacha fold cuando irse al mazo hace ganar al bot")
  void dispatchesFoldWhenThatWinsTheSet() {

    final var botPlayer = PlayerId.generate();
    final var rivalPlayer = PlayerId.generate();
    final var match = matchReadyForWinningFold(botPlayer, rivalPlayer);

    final var dispatchedCommands = new ArrayList<>();
    final PlayCardUseCase playCardUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final CallTrucoUseCase callTrucoUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final RespondTrucoUseCase respondTrucoUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final CallEnvidoUseCase callEnvidoUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };
    final RespondEnvidoUseCase respondEnvidoUseCase = command -> {
      dispatchedCommands.add(command);
      return null;
    };
    final FoldUseCase foldUseCase = command -> {
      dispatchedCommands.add(command);
      return command.matchId();
    };

    final var handler = new ExecuteBotTurnCommandHandler(registryWith(botPlayer, 0),
        repositoryWith(match), playCardUseCase, callTrucoUseCase, respondTrucoUseCase,
        callEnvidoUseCase, respondEnvidoUseCase, foldUseCase, new MatchEnvidoScoring(),
        new SolverDecisionEngine((mano, pie, state) -> Optional.empty(), new Random(1)),
        new Random(1));

    handler.handle(new ExecuteBotTurnCommand(match.getId(), botPlayer));

    assertThat(dispatchedCommands).singleElement().isInstanceOf(FoldCommand.class);
    assertDispatchedFor(dispatchedCommands.getFirst(), match.getId(), botPlayer);
  }

  private static Object dispatchedWith(final int solverShare, final SolverBook book,
      final Match match, final PlayerId botPlayer) {

    final var dispatched = new ArrayList<>();
    final var handler = new ExecuteBotTurnCommandHandler(registryWith(botPlayer, solverShare),
        repositoryWith(match), command -> {
      dispatched.add(command);
      return command.matchId();
    }, command -> {
      dispatched.add(command);
      return command.matchId();
    }, command -> {
      dispatched.add(command);
      return command.matchId();
    }, command -> {
      dispatched.add(command);
      return command.matchId();
    }, command -> {
      dispatched.add(command);
      return null;
    }, command -> {
      dispatched.add(command);
      return command.matchId();
    }, new MatchEnvidoScoring(), new SolverDecisionEngine(book, new Random(1)), new Random(1));

    handler.handle(new ExecuteBotTurnCommand(match.getId(), botPlayer));

    assertThat(dispatched).hasSize(1);
    return dispatched.getFirst();
  }

  private static Match freshMatch(final PlayerId one, final PlayerId two) {

    final var match = Match.createReady(one, two,
        MatchRules.fromSetsToPlay(SetsToPlay.of(5), true));
    match.startMatch(one);
    match.startMatch(two);
    return match;
  }

  /** Un libro que siempre elige esa acción. */
  private static SolverBook always(final int action) {

    return (mano, pie, state) -> Optional.of(
        Arrays.stream(state.legalActions()).mapToDouble(legal -> legal == action ? 1 : 0)
            .toArray());
  }

  @Test
  @DisplayName("con el solver al 100 % hace lo que dice el libro; al 0 % ni lo consulta")
  void solverShareDecidesWhoPlays() {

    final var match = freshMatch(PlayerId.generate(), PlayerId.generate());
    final var bot = match.getCurrentTurn();

    assertThat(dispatchedWith(100, always(RoundState.FALTA_ENVIDO), match, bot)).isInstanceOfSatisfying(
        CallEnvidoCommand.class,
        command -> assertThat(command.call()).isEqualTo(EnvidoCall.FALTA_ENVIDO));
    assertThat(dispatchedWith(100, always(RoundState.CALL_TRUCO), match, bot)).isInstanceOf(
        CallTrucoCommand.class);
    dispatchedWith(0, (mano, pie, state) -> {
      throw new AssertionError("no debía consultar el libro");
    }, match, bot);
  }

  @Test
  @DisplayName("si el libro no tiene la situación, decide el bot de siempre")
  void fallsBackToTheUsualBot() {

    final var match = freshMatch(PlayerId.generate(), PlayerId.generate());

    assertThat(dispatchedWith(100, (mano, pie, state) -> Optional.empty(), match,
        match.getCurrentTurn())).isNotNull();
  }

  @Test
  @DisplayName("con el solver, una victoria segura va antes que el libro")
  void certainWinBeatsTheBook() {

    final var bot = PlayerId.generate();
    final var match = matchReadyForWinningFold(bot, PlayerId.generate());

    assertThat(dispatchedWith(100, (mano, pie, state) -> {
      throw new AssertionError("no debía consultar el libro");
    }, match, bot)).isInstanceOf(FoldCommand.class);
  }

}
