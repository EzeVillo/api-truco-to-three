package com.villo.truco.domain.model.match;

import com.villo.truco.domain.model.match.valueobjects.MatchRules;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

final class ScoringPolicy {

  private static final int POINTS_TO_WIN_SET = 3;

  private ScoringPolicy() {

  }

  static int pointsToWinSet() {

    return POINTS_TO_WIN_SET;
  }

  static SetEvaluation evaluate(final int scorePlayerOne, final int scorePlayerTwo,
      final int setsWonPlayerOne, final int setsWonPlayerTwo, final PlayerId playerOne,
      final PlayerId playerTwo, final MatchRules rules) {

    final boolean oneExceeded = scorePlayerOne > POINTS_TO_WIN_SET;
    final boolean twoExceeded = scorePlayerTwo > POINTS_TO_WIN_SET;
    final boolean oneWon = scorePlayerOne == POINTS_TO_WIN_SET;
    final boolean twoWon = scorePlayerTwo == POINTS_TO_WIN_SET;

    final PlayerId setWinner;
    if (oneExceeded) {
      setWinner = playerTwo;
    } else if (twoExceeded) {
      setWinner = playerOne;
    } else if (oneWon) {
      setWinner = playerOne;
    } else if (twoWon) {
      setWinner = playerTwo;
    } else {
      return SetEvaluation.NO_WINNER;
    }

    final int projectedSetsOne =
        setWinner.equals(playerOne) ? setsWonPlayerOne + 1 : setsWonPlayerOne;
    final int projectedSetsTwo =
        setWinner.equals(playerTwo) ? setsWonPlayerTwo + 1 : setsWonPlayerTwo;
    final boolean matchFinished =
        projectedSetsOne >= rules.setsToWin() || projectedSetsTwo >= rules.setsToWin();

    return new SetEvaluation(setWinner, matchFinished);
  }

  record SetEvaluation(PlayerId setWinner, boolean matchFinished) {

    static final SetEvaluation NO_WINNER = new SetEvaluation(null, false);

    public boolean isSetOver() {

      return this.setWinner != null;
    }

  }

}
