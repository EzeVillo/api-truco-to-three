package com.villo.truco.domain.model.league.events;

import com.villo.truco.domain.model.league.valueobjects.LeagueId;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.List;
import java.util.Objects;

public final class LeagueMatchActivatedEvent extends LeagueDomainEvent {

  private final MatchId matchId;
  private final PlayerId playerOne;
  private final PlayerId playerTwo;

  public LeagueMatchActivatedEvent(final LeagueId leagueId, final List<PlayerId> participants,
      final MatchId matchId, final PlayerId playerOne, final PlayerId playerTwo) {

    super("LEAGUE_MATCH_ACTIVATED", leagueId, participants);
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
