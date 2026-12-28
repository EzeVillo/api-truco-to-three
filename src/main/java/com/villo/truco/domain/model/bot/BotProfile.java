package com.villo.truco.domain.model.bot;

import com.villo.truco.domain.model.bot.valueobjects.BotPersonality;
import com.villo.truco.domain.model.bot.valueobjects.SolverShare;
import com.villo.truco.domain.shared.EntityBase;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Objects;

public final class BotProfile extends EntityBase<PlayerId> {

  private final String displayName;
  private final BotPersonality personality;
  private final SolverShare solverShare;

  public BotProfile(final PlayerId playerId, final String displayName,
      final BotPersonality personality, final SolverShare solverShare) {

    super(playerId);
    this.displayName = Objects.requireNonNull(displayName);
    this.personality = Objects.requireNonNull(personality);
    this.solverShare = Objects.requireNonNull(solverShare);
  }

  public PlayerId playerId() {

    return getId();
  }

  public String displayName() {

    return displayName;
  }

  public BotPersonality personality() {

    return personality;
  }

  public SolverShare solverShare() {

    return solverShare;
  }

}
