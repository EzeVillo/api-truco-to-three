package com.villo.truco.domain.model.match.events;

import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

public final class SetScoreChangedEvent extends MatchDomainEvent {

  private final int setsWonPlayerOne;
  private final int setsWonPlayerTwo;

  public SetScoreChangedEvent(final MatchId matchId, final PlayerId playerOne,
      final PlayerId playerTwo, final int setsWonPlayerOne, final int setsWonPlayerTwo) {

    super("SET_SCORE_CHANGED", matchId, playerOne, playerTwo);
    this.setsWonPlayerOne = setsWonPlayerOne;
    this.setsWonPlayerTwo = setsWonPlayerTwo;
  }

  public int getSetsWonPlayerOne() {

    return this.setsWonPlayerOne;
  }

  public int getSetsWonPlayerTwo() {

    return this.setsWonPlayerTwo;
  }

}