package com.villo.truco.application.dto;

import com.villo.truco.domain.model.bot.valueobjects.BotPersonality;
import com.villo.truco.domain.model.bot.valueobjects.SolverShare;

public record BotPersonalityDTO(int mentiroso, int pescador, int temerario, int envidoso,
                                int aguantador, int pragmatico) {

  public static BotPersonalityDTO of(final BotPersonality personality,
      final SolverShare solverShare) {

    return new BotPersonalityDTO(personality.mentiroso(), personality.pescador(),
        personality.temerario(), personality.envidoso(), personality.aguantador(),
        solverShare.percentage());
  }

}
