package com.villo.truco.campaign.domain.model.exceptions;

import com.villo.truco.domain.shared.DomainException;

public final class InvalidCampaignVictoryException extends DomainException {

  public InvalidCampaignVictoryException(final int setsWonWinner, final int setsWonLoser) {

    super("campaign victory sets cannot be negative: winner=" + setsWonWinner + ", loser="
        + setsWonLoser);
  }

}
