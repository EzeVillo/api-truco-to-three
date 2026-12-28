package com.villo.truco.domain.model.match;

import com.villo.truco.domain.model.match.valueobjects.MatchRules;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Objects;

final class MatchProgressionService {

  private MatchProgressionService() {

  }

  static ProgressionResult applyPoints(final int scorePlayerOne, final int scorePlayerTwo,
      final int setsWonPlayerOne, final int setsWonPlayerTwo, final PlayerId playerOne,
      final PlayerId playerTwo, final MatchRules rules, final PlayerId pointsWinner,
      final int points) {

    Objects.requireNonNull(playerOne, "Player one cannot be null");
    Objects.requireNonNull(playerTwo, "Player two cannot be null");
    Objects.requireNonNull(rules, "Rules cannot be null");
    Objects.requireNonNull(pointsWinner, "Points winner cannot be null");

    final int nextScorePlayerOne;
    final int nextScorePlayerTwo;

    if (pointsWinner.equals(playerOne)) {
      nextScorePlayerOne = scorePlayerOne + points;
      nextScorePlayerTwo = scorePlayerTwo;
    } else {
      nextScorePlayerOne = scorePlayerOne;
      nextScorePlayerTwo = scorePlayerTwo + points;
    }

    final var evaluation = ScoringPolicy.evaluate(nextScorePlayerOne, nextScorePlayerTwo,
        setsWonPlayerOne, setsWonPlayerTwo, playerOne, playerTwo, rules);

    if (!evaluation.isSetOver()) {
      return new ProgressionResult(nextScorePlayerOne, nextScorePlayerTwo, setsWonPlayerOne,
          setsWonPlayerTwo, null, false, false);
    }

    final var setWinner = evaluation.setWinner();

    final int nextSetsWonPlayerOne;
    final int nextSetsWonPlayerTwo;

    if (setWinner.equals(playerOne)) {
      nextSetsWonPlayerOne = setsWonPlayerOne + 1;
      nextSetsWonPlayerTwo = setsWonPlayerTwo;
    } else {
      nextSetsWonPlayerOne = setsWonPlayerOne;
      nextSetsWonPlayerTwo = setsWonPlayerTwo + 1;
    }

    return new ProgressionResult(nextScorePlayerOne, nextScorePlayerTwo, nextSetsWonPlayerOne,
        nextSetsWonPlayerTwo, setWinner, true, evaluation.matchFinished());
  }

  record ProgressionResult(int scorePlayerOne, int scorePlayerTwo, int setsWonPlayerOne,
                           int setsWonPlayerTwo, PlayerId setWinner, boolean setOver,
                           boolean matchFinished) {

  }

}
