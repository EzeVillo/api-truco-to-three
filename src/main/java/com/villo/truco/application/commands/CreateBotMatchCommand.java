package com.villo.truco.application.commands;

import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

public record CreateBotMatchCommand(PlayerId humanPlayerId, SetsToPlay setsToPlay,
                                    PlayerId botPlayerId) {

  public CreateBotMatchCommand(final String humanPlayerId, final int setsToPlay,
      final String botPlayerId) {

    this(PlayerId.of(humanPlayerId), SetsToPlay.of(setsToPlay), PlayerId.of(botPlayerId));
  }

}
