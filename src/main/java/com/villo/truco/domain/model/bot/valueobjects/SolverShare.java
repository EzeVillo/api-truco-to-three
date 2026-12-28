package com.villo.truco.domain.model.bot.valueobjects;

import com.villo.truco.domain.model.bot.exceptions.InvalidSolverShareException;

/**
 * Qué porcentaje de las decisiones del bot salen del solver. El resto las toma su personalidad: 0 es
 * el bot de siempre y 100 el solver puro.
 */
public record SolverShare(int percentage) {

  public SolverShare {

    if (percentage < 0 || percentage > 100) {
      throw new InvalidSolverShareException(percentage);
    }
  }

}
