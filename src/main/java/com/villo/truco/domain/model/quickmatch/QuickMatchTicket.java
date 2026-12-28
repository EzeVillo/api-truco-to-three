package com.villo.truco.domain.model.quickmatch;

import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.time.Instant;
import java.util.Objects;

public record QuickMatchTicket(PlayerId playerId, SetsToPlay setsToPlay, Instant enqueuedAt,
                               String webSocketSessionId) {

  public QuickMatchTicket(final PlayerId playerId, final SetsToPlay setsToPlay,
      final Instant enqueuedAt, final String webSocketSessionId) {

    this.playerId = Objects.requireNonNull(playerId, "PlayerId cannot be null");
    this.setsToPlay = Objects.requireNonNull(setsToPlay, "SetsToPlay cannot be null");
    this.enqueuedAt = Objects.requireNonNull(enqueuedAt, "EnqueuedAt cannot be null");
    this.webSocketSessionId = webSocketSessionId;
  }

}
