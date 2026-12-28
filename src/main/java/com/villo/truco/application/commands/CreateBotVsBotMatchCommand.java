package com.villo.truco.application.commands;

import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

public record CreateBotVsBotMatchCommand(PlayerId ownerId, SetsToPlay setsToPlay,
                                         PlayerId botOneId, PlayerId botTwoId) {

  public CreateBotVsBotMatchCommand(final String ownerId, final int setsToPlay,
      final String botOneId, final String botTwoId) {

    this(PlayerId.of(ownerId), SetsToPlay.of(setsToPlay), PlayerId.of(botOneId),
        PlayerId.of(botTwoId));
  }

}
