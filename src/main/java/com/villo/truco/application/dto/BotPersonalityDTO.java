package com.villo.truco.application.dto;

import com.villo.truco.domain.model.bot.valueobjects.BotPersonality;
import com.villo.truco.domain.model.bot.valueobjects.SolverShare;

public record BotPersonalityDTO(int mentiroso, int pescador, int temerario, int envidoso,
                                int aguantador, int pragmatico) {

  /**
   * Con el solver al 100 % los demás rasgos van en 0: no influyen en cómo juega. Los que guarda el
   * dominio quedan sólo como respaldo por si el solver no tiene respuesta.
   */
  public static BotPersonalityDTO of(final BotPersonality personality,
      final SolverShare solverShare) {

    if (solverShare.percentage() == 100) {
      return new BotPersonalityDTO(0, 0, 0, 0, 0, 100);
    }
    return new BotPersonalityDTO(personality.mentiroso(), personality.pescador(),
        personality.temerario(), personality.envidoso(), personality.aguantador(),
        solverShare.percentage());
  }

}
