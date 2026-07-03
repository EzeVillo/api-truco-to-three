package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Smoke test rápido del pipeline completo (MCCFR + descomposición por marcador) con pocas
 * iteraciones. No busca convergencia — solo que el solver corra de punta a punta y produzca
 * valores direccionales sanos. La corrida real es el runner manual
 * {@code GtoSolverExplorationTest}.
 */
@DisplayName("GameValueSolver: smoke del pipeline MCCFR + descomposición por marcador")
class GameValueSolverSmokeTest {

  @Test
  @DisplayName("resuelve los 9 marcadores y produce probabilidades direccionalmente sanas")
  void solvesAllScoreStatesWithSaneValues() {

    final var solver = new GameValueSolver();
    final double[][] values = solver.solveAll(800, 20_000, 0, 0, 42L, null, null, null);

    for (int a = 0; a < 3; a++) {
      for (int b = 0; b < 3; b++) {
        assertThat(values[a][b]).as("V(%d,%d)", a, b).isBetween(0.0, 1.0);
      }
    }

    // Ojo: en esta variante ir 2-0 arriba NO es mejor que ir 0-2 abajo — el que está en 2 queda
    // "envenenado" (todo canto aceptado que gane lo pasa de 3) y el rival fuerza la convergencia
    // a 2-2 cantando barato. Por eso acá no se asertan comparaciones entre marcadores asimétricos.
    // En 2-2 el mano tiene la iniciativa y gana los empates de envido: mejor que 50/50.
    assertThat(values[2][2]).as("V(2,2)").isGreaterThan(0.5);
  }

}
