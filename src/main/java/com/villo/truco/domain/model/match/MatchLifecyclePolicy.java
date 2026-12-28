package com.villo.truco.domain.model.match;

import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Objects;

final class MatchLifecyclePolicy {

  private MatchLifecyclePolicy() {

  }

  static SetStartState startNextSet(final int currentSetNumber, final PlayerId playerOne,
      final PlayerId playerTwo) {

    Objects.requireNonNull(playerOne, "Player one cannot be null");
    Objects.requireNonNull(playerTwo, "Player two cannot be null");

    final var nextSetNumber = currentSetNumber + 1;
    final var firstManoOfSet = nextSetNumber % 2 == 1 ? playerOne : playerTwo;

    return new SetStartState(nextSetNumber, 0, 0, 0, firstManoOfSet);
  }

  static PlayerId resolveRoundMano(final int nextRoundNumber, final PlayerId firstManoOfSet,
      final PlayerId playerOne, final PlayerId playerTwo) {

    Objects.requireNonNull(firstManoOfSet, "First mano of set cannot be null");
    Objects.requireNonNull(playerOne, "Player one cannot be null");
    Objects.requireNonNull(playerTwo, "Player two cannot be null");

    if (nextRoundNumber % 2 == 1) {
      return firstManoOfSet;
    }

    return firstManoOfSet.equals(playerOne) ? playerTwo : playerOne;
  }

  record SetStartState(int setNumber, int scorePlayerOne, int scorePlayerTwo, int roundNumber,
                        PlayerId firstManoOfSet) {

  }

}
