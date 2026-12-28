package com.villo.truco.domain.model.match.events;

import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

public final class SetStartedEvent extends MatchDomainEvent {

  private final int setNumber;

  public SetStartedEvent(final MatchId matchId, final PlayerId playerOne, final PlayerId playerTwo,
      final int setNumber) {

    super("SET_STARTED", matchId, playerOne, playerTwo);
    this.setNumber = setNumber;
  }

  public int getSetNumber() {

    return this.setNumber;
  }

}
