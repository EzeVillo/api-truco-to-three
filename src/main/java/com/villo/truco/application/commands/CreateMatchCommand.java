package com.villo.truco.application.commands;

import com.villo.truco.application.shared.EnumArgumentParser;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.Visibility;

public record CreateMatchCommand(PlayerId playerId, SetsToPlay setsToPlay,
                                 Visibility visibility) {

  public CreateMatchCommand(final String playerId, final int setsToPlay, final String visibility) {

    this(PlayerId.of(playerId), SetsToPlay.of(setsToPlay),
        EnumArgumentParser.parse(Visibility.class, "visibility", visibility));
  }

}
