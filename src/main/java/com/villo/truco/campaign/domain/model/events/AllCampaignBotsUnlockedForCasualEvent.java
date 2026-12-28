package com.villo.truco.campaign.domain.model.events;

import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Objects;

public final class AllCampaignBotsUnlockedForCasualEvent extends CampaignDomainEvent {

  private final MatchId matchId;
  private final int setNumber;

  public AllCampaignBotsUnlockedForCasualEvent(final PlayerId playerId, final MatchId matchId,
      final int setNumber) {

    super("CAMPAIGN_ALL_BOTS_UNLOCKED_FOR_CASUAL", playerId);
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
