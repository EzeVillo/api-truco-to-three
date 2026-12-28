package com.villo.truco.application.commands;

import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

public record EnqueueForQuickMatchCommand(PlayerId playerId, SetsToPlay setsToPlay,
                                          String webSocketSessionId) {

  public EnqueueForQuickMatchCommand(final String playerId, final int setsToPlay,
      final String webSocketSessionId) {

    this(PlayerId.of(playerId), SetsToPlay.of(setsToPlay), webSocketSessionId);
  }

}
