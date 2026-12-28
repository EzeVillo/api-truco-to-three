package com.villo.truco.domain.model.match.valueobjects;

import com.villo.truco.domain.model.match.exceptions.InvalidMatchRulesException;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;

public record MatchRules(int setsToWin, boolean forfeitsOnInactivity) {

  public MatchRules {

    if (setsToWin <= 0) {
      throw new InvalidMatchRulesException("setsToWin must be greater than zero");
    }

  }

  public static MatchRules fromSetsToPlay(final SetsToPlay setsToPlay,
      final boolean forfeitsOnInactivity) {

    final var setsToWin = setsToPlay.value() / 2 + 1;
    return new MatchRules(setsToWin, forfeitsOnInactivity);
  }

}
