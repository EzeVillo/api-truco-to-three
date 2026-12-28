package com.villo.truco.domain.model.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.match.valueobjects.ActionType;
import com.villo.truco.domain.model.match.valueobjects.EnvidoCall;
import com.villo.truco.domain.model.match.valueobjects.EnvidoResponse;
import com.villo.truco.domain.model.match.valueobjects.HandId;
import com.villo.truco.domain.model.match.valueobjects.RoundId;
import com.villo.truco.domain.model.match.valueobjects.RoundStatus;
import com.villo.truco.domain.model.match.valueobjects.TrucoResponse;
import com.villo.truco.domain.shared.cards.valueobjects.Card;
import com.villo.truco.domain.shared.cards.valueobjects.Suit;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Fuzzing de equivalencia: juega miles de rounds al azar aplicando cada acción en paralelo
 * sobre el {@code Round} real del dominio y sobre el {@code RoundState} del solver, y exige
 * que coincidan turno, acciones disponibles, puntos otorgados y terminación del game
 * (regla de punto exacto incluida). Si este test pasa, el solver está resolviendo el mismo
 * juego que implementa el backend.
 */
@DisplayName("Equivalencia Round (dominio) vs RoundState (solver) por fuzzing")
class RoundVsSolverEquivalenceTest {

  private static final int EPISODES = 4000;
  private static final int POINTS_TO_WIN = 3;

  private final SplittableRandom rng = new SplittableRandom(20260702L);

  @Test
  @DisplayName("miles de rounds al azar producen exactamente las mismas transiciones")
  void randomRoundsBehaveIdentically() {

    for (int episode = 0; episode < EPISODES; episode++) {
      this.playEpisode(episode);
    }
  }

  private void playEpisode(final int episode) {

    final int[] deck = new int[Cards.DECK_SIZE];
    for (int i = 0; i < Cards.DECK_SIZE; i++) {
      deck[i] = i;
    }
    for (int i = 0; i < 6; i++) {
      final int j = i + this.rng.nextInt(Cards.DECK_SIZE - i);
      final int tmp = deck[i];
      deck[i] = deck[j];
      deck[j] = tmp;
    }
    final int[] manoCards = {deck[0], deck[1], deck[2]};
    final int[] pieCards = {deck[3], deck[4], deck[5]};

    final int initialScoreMano = this.rng.nextInt(3);
    final int initialScorePie = this.rng.nextInt(3);

    final var playerOne = PlayerId.generate();
    final var playerTwo = PlayerId.generate();
    final boolean manoIsPlayerOne = this.rng.nextBoolean();
    final var manoId = manoIsPlayerOne ? playerOne : playerTwo;
    final var pieId = manoIsPlayerOne ? playerTwo : playerOne;

    final var handPlayerOne = Hand.reconstruct(HandId.generate(),
        toCards(manoIsPlayerOne ? manoCards : pieCards));
    final var handPlayerTwo = Hand.reconstruct(HandId.generate(),
        toCards(manoIsPlayerOne ? pieCards : manoCards));

    final var round = Round.reconstruct(RoundId.generate(), 1, manoId, playerOne, playerTwo,
        handPlayerOne, handPlayerTwo, List.of(), List.of(), RoundStatus.PLAYING, manoId, null,
        null);

    final var solver = new RoundState(manoCards, pieCards, initialScoreMano, initialScorePie);

    int scoreMano = initialScoreMano;
    int scorePie = initialScorePie;
    int expectedGameWinner = -1;

    final var trace = new StringBuilder("episode=").append(episode);

    while (!solver.isTerminal()) {

      final int roleTurn = solver.turn();
      final var currentId = roleTurn == 0 ? manoId : pieId;
      assertThat(round.getCurrentTurn()).as("turno (%s)", trace).isEqualTo(currentId);

      final var solverActions = new HashSet<Integer>();
      for (final int a : solver.legalActions()) {
        solverActions.add(a);
      }
      final var domainActions = domainActionCodes(round, currentId);
      assertThat(solverActions).as("acciones legales (%s)", trace).isEqualTo(domainActions);

      final var choices = new ArrayList<>(solverActions);
      final int action = choices.get(this.rng.nextInt(choices.size()));
      trace.append(' ').append(action);

      solver.apply(action);

      int pointsWinnerRole = -1;
      int points = 0;

      if (action < Cards.DECK_SIZE) {
        round.playCard(currentId, toCard(action));
        if (round.getStatus() == RoundStatus.FINISHED) {
          final var winner = round.getRoundWinner().orElseThrow();
          pointsWinnerRole = winner.equals(manoId) ? 0 : 1;
          points = round.getTrucoPointsAtStake();
        }
      } else {
        switch (action) {
          case RoundState.FOLD -> {
            final var result = round.fold(currentId);
            pointsWinnerRole = result.winner().equals(manoId) ? 0 : 1;
            points = result.points();
          }
          case RoundState.CALL_TRUCO -> round.callTruco(currentId);
          case RoundState.ENVIDO -> round.callEnvido(currentId, EnvidoCall.ENVIDO);
          case RoundState.REAL_ENVIDO -> round.callEnvido(currentId, EnvidoCall.REAL_ENVIDO);
          case RoundState.FALTA_ENVIDO -> round.callEnvido(currentId, EnvidoCall.FALTA_ENVIDO);
          case RoundState.ENVIDO_QUIERO -> {
            final int scorePlayerOne = manoIsPlayerOne ? scoreMano : scorePie;
            final int scorePlayerTwo = manoIsPlayerOne ? scorePie : scoreMano;
            final var result = round.acceptEnvido(currentId, scorePlayerOne, scorePlayerTwo);
            assertThat(result.pointsMano()).as("tanto mano (%s)", trace)
                .isEqualTo(solver.envidoScoreOf(0));
            assertThat(result.pointsPie()).as("tanto pie (%s)", trace)
                .isEqualTo(solver.envidoScoreOf(1));
            pointsWinnerRole = result.winner().equals(manoId) ? 0 : 1;
            points = result.pointsWon();
          }
          case RoundState.ENVIDO_NO_QUIERO -> {
            final var result = round.rejectEnvido(currentId);
            pointsWinnerRole = result.winner().equals(manoId) ? 0 : 1;
            points = result.points();
          }
          case RoundState.TRUCO_QUIERO -> round.acceptTruco(currentId);
          case RoundState.TRUCO_NO_QUIERO -> {
            final var result = round.rejectTruco(currentId);
            pointsWinnerRole = result.winner().equals(manoId) ? 0 : 1;
            points = result.points();
          }
          case RoundState.TRUCO_QYMVAM -> {
            final var result = round.acceptTrucoAndFold(currentId);
            pointsWinnerRole = result.winner().equals(manoId) ? 0 : 1;
            points = result.points();
          }
          default -> throw new IllegalStateException("Acción desconocida: " + action);
        }
      }

      if (pointsWinnerRole != -1) {
        if (pointsWinnerRole == 0) {
          scoreMano += points;
        } else {
          scorePie += points;
        }
        final int winnerScore = pointsWinnerRole == 0 ? scoreMano : scorePie;
        if (winnerScore > POINTS_TO_WIN) {
          expectedGameWinner = 1 - pointsWinnerRole;
        } else if (winnerScore == POINTS_TO_WIN) {
          expectedGameWinner = pointsWinnerRole;
        }
      }

      assertThat(solver.scoreMano()).as("score mano (%s)", trace).isEqualTo(scoreMano);
      assertThat(solver.scorePie()).as("score pie (%s)", trace).isEqualTo(scorePie);

      if (expectedGameWinner != -1) {
        // El game terminó (Match abandonaría la round acá, terminara o no la round del dominio).
        assertThat(solver.isTerminal()).as("terminal por fin de game (%s)", trace).isTrue();
        break;
      }
    }

    assertThat(solver.isTerminal()).as("terminal (%s)", trace).isTrue();
    assertThat(solver.gameWinner()).as("ganador del game (%s)", trace)
        .isEqualTo(expectedGameWinner);
    if (expectedGameWinner == -1) {
      assertThat(round.getStatus()).as("round del dominio terminada (%s)", trace)
          .isEqualTo(RoundStatus.FINISHED);
    }
  }

  private static Set<Integer> domainActionCodes(final Round round, final PlayerId playerId) {

    final var codes = new HashSet<Integer>();
    for (final var action : round.getAvailableActions(playerId)) {
      if (action.type() == ActionType.PLAY_CARD) {
        for (final var card : round.getHandOf(playerId).getCards()) {
          codes.add(toId(card));
        }
      } else if (action.type() == ActionType.FOLD) {
        codes.add(RoundState.FOLD);
      } else if (action.type() == ActionType.CALL_TRUCO) {
        codes.add(RoundState.CALL_TRUCO);
      } else if (action.type() == ActionType.CALL_ENVIDO) {
        codes.add(switch (EnvidoCall.valueOf(action.parameter())) {
          case ENVIDO -> RoundState.ENVIDO;
          case REAL_ENVIDO -> RoundState.REAL_ENVIDO;
          case FALTA_ENVIDO -> RoundState.FALTA_ENVIDO;
        });
      } else if (action.type() == ActionType.RESPOND_ENVIDO) {
        codes.add(EnvidoResponse.valueOf(action.parameter()) == EnvidoResponse.QUIERO
            ? RoundState.ENVIDO_QUIERO : RoundState.ENVIDO_NO_QUIERO);
      } else if (action.type() == ActionType.RESPOND_TRUCO) {
        codes.add(switch (TrucoResponse.valueOf(action.parameter())) {
          case QUIERO -> RoundState.TRUCO_QUIERO;
          case NO_QUIERO -> RoundState.TRUCO_NO_QUIERO;
          case QUIERO_Y_ME_VOY_AL_MAZO -> RoundState.TRUCO_QYMVAM;
        });
      }
    }
    return codes;
  }

  private static List<Card> toCards(final int[] ids) {

    final var cards = new ArrayList<Card>(3);
    for (final int id : ids) {
      cards.add(toCard(id));
    }
    return cards;
  }

  private static Card toCard(final int id) {

    return Card.of(Suit.values()[Cards.suit(id)], Cards.number(id));
  }

  private static int toId(final Card card) {

    final int suit = card.suit().ordinal();
    final int numberIndex = switch (card.number()) {
      case 10 -> 7;
      case 11 -> 8;
      case 12 -> 9;
      default -> card.number() - 1;
    };
    return suit * 10 + numberIndex;
  }

}
