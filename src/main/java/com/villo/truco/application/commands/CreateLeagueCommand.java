package com.villo.truco.application.commands;

import com.villo.truco.application.shared.EnumArgumentParser;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.Visibility;

public record CreateLeagueCommand(PlayerId playerId, int numberOfPlayers, SetsToPlay setsToPlay,
                                  Visibility visibility) {

  public CreateLeagueCommand(final String playerId, final int numberOfPlayers,
      final int setsToPlay, final String visibility) {

    this(PlayerId.of(playerId), numberOfPlayers, SetsToPlay.of(setsToPlay),
        EnumArgumentParser.parse(Visibility.class, "visibility", visibility));
  }

}
