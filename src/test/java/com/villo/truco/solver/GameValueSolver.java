package com.villo.truco.solver;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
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
 * <p>Con un archivo de checkpoint, las corridas interrumpidas se reanudan a granularidad de
 * subjuego: los marcadores ya resueltos con las mismas iteraciones se saltean (se pierde solo
 * el que estaba en curso). Los dos marcadores que alimentan los reportes de estrategia — (2,2)
 * y (2,1) — se re-resuelven siempre, porque sus tablas viven solo en memoria.
 */
final class GameValueSolver {

  /** De mayor a menor total: garantiza que los sucesores ya estén resueltos. */
  private static final int[][] SOLVE_ORDER =
      {{2, 2}, {2, 1}, {1, 2}, {2, 0}, {1, 1}, {0, 2}, {1, 0}, {0, 1}, {0, 0}};

  /**
   * Tope de infosets por marcador (acota la memoria de corridas largas). Regla orientativa:
   * heap necesario ≈ tope × 0,3 KB × 3 (subjuego en curso + los dos retenidos para reportes).
   */
  private static final int MAX_NODES_PER_STATE =
      Integer.getInteger("solver.maxNodesPerState", 6_000_000);

  private final double[][] values = new double[3][3];
  private final Map<String, SubgameSolver> solvers = new LinkedHashMap<>();

  double[][] solveAll(final int iterationsPerState, final int valuePlayouts, final int brDeals,
      final int brRollouts, final long seed, final Path checkpointFile,
      final ProgressListener listener) {

    final var solvedValues = loadCheckpoint(checkpointFile, iterationsPerState);

    long solverSeed = seed;
    for (final int[] score : SOLVE_ORDER) {
      final int a = score[0];
      final int b = score[1];
      solverSeed++;
      final var key = a + "-" + b;
      final boolean isReportState = (a == 2 && b == 2) || (a == 2 && b == 1);

      if (!isReportState && solvedValues.containsKey(key)) {
        this.values[a][b] = solvedValues.get(key);
        if (listener != null) {
          listener.onStateSolved(a, b, this.values[a][b], 0, 0, Double.NaN, true);
        }
        continue;
      }

      final var solver = new SubgameSolver(a, b, this.values, solverSeed, MAX_NODES_PER_STATE);
      final long startedAt = System.nanoTime();
      // Los marcadores altos tienen árboles mucho más chicos y son los que definen el final
      // del game (y los que consultan los reportes): se les dedica más iteraciones.
      final int multiplier = switch (a + b) {
        case 4 -> 8;
        case 3 -> 4;
        case 2 -> 2;
        default -> 1;
      };
      solver.run(iterationsPerState * multiplier);
      this.values[a][b] = solver.estimateValue(valuePlayouts);
      final double exploitability = brDeals > 0
          ? solver.exploitabilityLowerBound(brDeals, brRollouts) : Double.NaN;

      // Solo se retienen los subjuegos que los reportes consultan después; el resto se
      // descarta para que la memoria pico sea ~un subjuego (las tablas de regrets son enormes).
      if (isReportState) {
        this.solvers.put(key, solver);
      }

      solvedValues.put(key, this.values[a][b]);
      saveCheckpoint(checkpointFile, iterationsPerState, solvedValues);

      if (listener != null) {
        listener.onStateSolved(a, b, this.values[a][b], solver.infosetCount(),
            (System.nanoTime() - startedAt) / 1_000_000_000.0, exploitability, false);
      }
    }
    return this.values;
  }

  double value(final int scoreMano, final int scorePie) {

    return this.values[scoreMano][scorePie];
  }

  SubgameSolver solverAt(final int scoreMano, final int scorePie) {

    return this.solvers.get(scoreMano + "-" + scorePie);
  }

  /**
   * Carga los valores ya resueltos si el checkpoint corresponde a las mismas iteraciones;
   * ante cualquier diferencia (o ausencia) arranca de cero.
   */
  private static Map<String, Double> loadCheckpoint(final Path file, final int iterations) {

    final var solved = new LinkedHashMap<String, Double>();
    if (file == null || !Files.exists(file)) {
      return solved;
    }
    try (var reader = Files.newBufferedReader(file)) {
      final var properties = new Properties();
      properties.load(reader);
      if (!String.valueOf(iterations).equals(properties.getProperty("iterations"))) {
        return solved;
      }
      for (final var name : properties.stringPropertyNames()) {
        if (name.startsWith("V.")) {
          solved.put(name.substring(2), Double.parseDouble(properties.getProperty(name)));
        }
      }
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
    return solved;
  }

  private static void saveCheckpoint(final Path file, final int iterations,
      final Map<String, Double> solvedValues) {

    if (file == null) {
      return;
    }
    final var content = new StringBuilder("iterations=").append(iterations).append('\n');
    solvedValues.forEach((key, value) -> content.append("V.").append(key).append('=')
        .append(value).append('\n'));
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(file, content.toString());
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  interface ProgressListener {

    /**
     * @param exploitability cota inferior de explotabilidad (NaN si no se midió)
     * @param resumed true si el valor vino del checkpoint (no se re-resolvió)
     */
    void onStateSolved(int scoreMano, int scorePie, double value, int infosets, double seconds,
        double exploitability, boolean resumed);

  }

}
