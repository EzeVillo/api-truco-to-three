package com.villo.truco.domain.model.bot.solver;

import java.util.Optional;

/** Las estrategias ya resueltas, por marcador con el que arrancó la ronda. */
public interface SolverBook {

  /**
   * Probabilidad de cada acción, en el orden de {@link RoundState#legalActions()}. Vacío si la
   * situación no está o el libro no se puede leer.
   */
  Optional<double[]> strategyFor(int scoreMano, int scorePie, RoundState state);

}
