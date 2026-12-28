package com.villo.truco.campaign.domain.model;

import com.villo.truco.campaign.domain.model.exceptions.InvalidCampaignVictoryException;

public final class CampaignScoringPolicy {

  private static final int POINTS_PER_SET_OF_MARGIN = 100;

  private CampaignScoringPolicy() {

  }

  public static int pointsForVictory(final int setsWonWinner, final int setsWonLoser) {

    if (setsWonWinner < 0 || setsWonLoser < 0) {
      throw new InvalidCampaignVictoryException(setsWonWinner, setsWonLoser);
    }

    final var margin = Math.max(1, setsWonWinner - setsWonLoser);
    return POINTS_PER_SET_OF_MARGIN * margin;
  }

}
