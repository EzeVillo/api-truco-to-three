package com.villo.truco.domain.model.cup.events;

import com.villo.truco.domain.model.cup.valueobjects.CupId;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.List;
import java.util.Objects;

public final class CupMatchActivatedEvent extends CupDomainEvent {

  private final MatchId matchId;
  private final PlayerId playerOne;
  private final PlayerId playerTwo;

  public CupMatchActivatedEvent(final CupId cupId, final List<PlayerId> participants,
      final MatchId matchId, final PlayerId playerOne, final PlayerId playerTwo) {

    super("CUP_MATCH_ACTIVATED", cupId, participants);
    this.matchId = Objects.requireNonNull(matchId);
    this.playerOne = Objects.requireNonNull(playerOne);
    this.playerTwo = Objects.requireNonNull(playerTwo);
  }

  public MatchId getMatchId() {

    return this.matchId;
  }

  public PlayerId getPlayerOne() {

    return this.playerOne;
  }

  public PlayerId getPlayerTwo() {

    return this.playerTwo;
  }

}
