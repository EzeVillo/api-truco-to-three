package com.villo.truco.solver;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Resuelve el game completo (a 3 puntos exactos) por descomposición de marcador, estilo
 * "match equity table": los 9 estados (scoreMano, scorePie) forman un DAG porque toda round
 * suma al menos 1 punto, así que se resuelven de atrás hacia adelante — (2,2) primero,
 * (0,0) al final — alimentando cada subjuego con los valores ya resueltos de sus sucesores.
 *
 * <p>{@code value(0, 0)} es la probabilidad de ganar el game siendo mano en el arranque
 * bajo juego óptimo aproximado de ambos lados (equilibrio aproximado vía MCCFR).
 *
 * <p>El checkpoint es <b>por marcador</b> (valor + iteraciones con que se resolvió). En una
 * corrida completa se saltean los marcadores ya resueltos con las mismas iteraciones. En modo
 * {@code only} se resuelve un único marcador (toda la RAM y el tiempo para él) usando como
 * terminales los valores ya checkpointeados de sus sucesores — permite dedicarle una noche a
 * cada marcador, en orden de dependencia.
 *
 * <p>El listener recibe el {@link SubgameSolver} de cada marcador recién resuelto ANTES de que
 * se descarte: es el momento para exportar su estrategia a disco. No se retiene ninguno en
 * memoria, así el pico es ~un subjuego.
 */
final class GameValueSolver {

  /** De mayor a menor total: garantiza que los sucesores ya estén resueltos. */
  private static final int[][] SOLVE_ORDER =
      {{2, 2}, {2, 1}, {1, 2}, {2, 0}, {1, 1}, {0, 2}, {1, 0}, {0, 1}, {0, 0}};

  /**
   * Tope de infosets por marcador (acota la memoria de corridas largas). Regla orientativa:
   * heap necesario ≈ tope × 0,3 KB + margen (solo hay un subjuego vivo a la vez).
   */
  private static final int MAX_NODES_PER_STATE =
      Integer.getInteger("solver.maxNodesPerState", 6_000_000);

  private final double[][] values = new double[3][3];
  private final boolean[][] known = new boolean[3][3];

  /**
   * @param only si no es null, resuelve solo el marcador {a,b} con las iteraciones dadas
   *     (sin multiplicador), exigiendo que sus sucesores estén en el checkpoint.
   */
  double[][] solveAll(final int iterationsPerState, final int valuePlayouts, final int brDeals,
      final int brRollouts, final long seed, final Path checkpointFile, final int[] only,
      final ProgressListener listener) {

    final var iterationsByMarker = this.loadCheckpoint(checkpointFile);

    if (only != null) {
      this.validateSuccessorsKnown(only[0], only[1]);
    }

    long solverSeed = seed;
    for (final int[] score : SOLVE_ORDER) {
      final int a = score[0];
      final int b = score[1];
      solverSeed++;

      if (only != null && (a != only[0] || b != only[1])) {
        continue;
      }

      // En corrida completa, un marcador ya resuelto con las mismas iteraciones se saltea.
      final var alreadySolvedWith = iterationsByMarker.getProperty("I." + a + "-" + b);
      if (only == null && this.known[a][b]
          && String.valueOf(iterationsPerState).equals(alreadySolvedWith)) {
        if (listener != null) {
          listener.onStateSolved(a, b, null, this.values[a][b], 0, 0, Double.NaN, true);
        }
        continue;
      }

      final var solver = new SubgameSolver(a, b, this.values, solverSeed, MAX_NODES_PER_STATE);
      final long startedAt = System.nanoTime();
      // En corrida completa, los marcadores altos (árboles chicos, valores de los que dependen
      // todos los demás) reciben más iteraciones. En modo only no aplica: el número es tuyo.
      final int multiplier = only != null ? 1 : switch (a + b) {
        case 4 -> 8;
        case 3 -> 4;
        case 2 -> 2;
        default -> 1;
      };
      solver.run(iterationsPerState * multiplier);
      this.values[a][b] = solver.estimateValue(valuePlayouts);
      this.known[a][b] = true;
      final double exploitability = brDeals > 0
          ? solver.exploitabilityLowerBound(brDeals, brRollouts) : Double.NaN;

      this.saveCheckpoint(checkpointFile, iterationsByMarker, a, b, iterationsPerState);

      if (listener != null) {
        // El solver se entrega antes de descartarse: única oportunidad de exportar estrategia.
        listener.onStateSolved(a, b, solver, this.values[a][b], solver.infosetCount(),
            (System.nanoTime() - startedAt) / 1_000_000_000.0, exploitability, false);
      }
    }
    return this.values;
  }

  double value(final int scoreMano, final int scorePie) {

    return this.values[scoreMano][scorePie];
  }

  boolean isKnown(final int scoreMano, final int scorePie) {

    return this.known[scoreMano][scorePie];
  }

  private void validateSuccessorsKnown(final int a, final int b) {

    final var missing = new StringBuilder();
    for (final int[] score : SOLVE_ORDER) {
      if (score[0] + score[1] > a + b && !this.known[score[0]][score[1]]) {
        missing.append(" (").append(score[0]).append(',').append(score[1]).append(')');
      }
    }
    if (!missing.isEmpty()) {
      throw new IllegalStateException("Para resolver (" + a + "," + b + ") faltan en el "
          + "checkpoint los sucesores:" + missing + ". Orden de dependencia: (2,2) → (2,1) y "
          + "(1,2) → (2,0), (1,1) y (0,2) → (1,0) y (0,1) → (0,0).");
    }
  }

  /** Carga todos los valores disponibles (cualquier calidad: son los mejores que hay). */
  private Properties loadCheckpoint(final Path file) {

    final var properties = new Properties();
    if (file == null || !Files.exists(file)) {
      return properties;
    }
    try (var reader = Files.newBufferedReader(file)) {
      properties.load(reader);
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
    for (final int[] score : SOLVE_ORDER) {
      final var value = properties.getProperty("V." + score[0] + "-" + score[1]);
      if (value != null) {
        this.values[score[0]][score[1]] = Double.parseDouble(value);
        this.known[score[0]][score[1]] = true;
      }
    }
    return properties;
  }

  private void saveCheckpoint(final Path file, final Properties properties, final int a,
      final int b, final int iterations) {

    if (file == null) {
      return;
    }
    properties.setProperty("V." + a + "-" + b, String.valueOf(this.values[a][b]));
    properties.setProperty("I." + a + "-" + b, String.valueOf(iterations));
    try {
      if (file.getParent() != null) {
        Files.createDirectories(file.getParent());
      }
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
    try (var writer = Files.newBufferedWriter(file)) {
      properties.store(writer, "Checkpoint por marcador del solver GTO (valor + iteraciones)");
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  interface ProgressListener {

    /**
     * @param solver el subjuego recién resuelto, antes de descartarse (null si vino del
     *     checkpoint): exportar acá cualquier estrategia que deba sobrevivir
     * @param exploitability cota inferior de explotabilidad (NaN si no se midió)
     * @param resumed true si el valor vino del checkpoint (no se re-resolvió)
     */
    void onStateSolved(int scoreMano, int scorePie, SubgameSolver solver, double value,
        int infosets, double seconds, double exploitability, boolean resumed);

  }

}
