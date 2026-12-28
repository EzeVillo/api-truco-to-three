package com.villo.truco.campaign.domain.model.events;

import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Objects;

public final class CampaignTopOneReachedEvent extends CampaignDomainEvent {

  private final MatchId matchId;
  private final int setNumber;

  public CampaignTopOneReachedEvent(final PlayerId playerId, final MatchId matchId,
      final int setNumber) {

    super("CAMPAIGN_TOP_ONE_REACHED", playerId);
    this.matchId = Objects.requireNonNull(matchId);
    this.setNumber = setNumber;
  }

  public MatchId getMatchId() {

    return this.matchId;
  }

  public int getSetNumber() {

    return this.setNumber;
  }

}
