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
   * heap necesario ≈ tope × 0,06 KB + margen (solo hay un subjuego vivo a la vez).
   */
  private static final int MAX_NODES_PER_STATE =
      Integer.getInteger("solver.maxNodesPerState", 6_000_000);

  private final double[][] values = new double[3][3];
  private final boolean[][] known = new boolean[3][3];

  /**
   * @param onlyMarkers si no es null, resuelve SOLO esos marcadores con las iteraciones dadas
   *     (sin multiplicador), exigiendo sus sucesores en el checkpoint. Si hay más de uno,
   *     corren <b>en paralelo</b> (un hilo cada uno — el MCCFR es mono-hilo, así que en una
   *     máquina multinúcleo salen casi al precio de uno): deben ser del mismo nivel (misma
   *     suma de puntos) para que no dependan entre sí.
   */
  double[][] solveAll(final int iterationsPerState, final int valuePlayouts, final int brDeals,
      final int brRollouts, final long seed, final Path checkpointFile, final int[][] onlyMarkers,
      final ProgressListener listener) {

    final var iterationsByMarker = this.loadCheckpoint(checkpointFile);

    if (onlyMarkers != null) {
      this.solveBatchInParallel(onlyMarkers, iterationsPerState, valuePlayouts, brDeals,
          brRollouts, seed, checkpointFile, iterationsByMarker, listener);
      return this.values;
    }

    long solverSeed = seed;
    for (final int[] score : SOLVE_ORDER) {
      final int a = score[0];
      final int b = score[1];
      solverSeed++;

      // En corrida completa, un marcador ya resuelto con las mismas iteraciones se saltea.
      final var alreadySolvedWith = iterationsByMarker.getProperty("I." + a + "-" + b);
      if (this.known[a][b] && String.valueOf(iterationsPerState).equals(alreadySolvedWith)) {
        if (listener != null) {
          listener.onStateSolved(a, b, null, this.values[a][b], 0, 0, Double.NaN, true);
        }
        continue;
      }

      // Los marcadores altos (árboles chicos, valores de los que dependen todos los demás)
      // reciben más iteraciones en la corrida completa.
      final int multiplier = switch (a + b) {
        case 4 -> 8;
        case 3 -> 4;
        case 2 -> 2;
        default -> 1;
      };
      this.solveMarker(a, b, iterationsPerState * multiplier, iterationsPerState, valuePlayouts,
          brDeals, brRollouts, solverSeed, checkpointFile, iterationsByMarker, listener);
    }
    return this.values;
  }

  private void solveBatchInParallel(final int[][] markers, final int iterations,
      final int valuePlayouts, final int brDeals, final int brRollouts, final long seed,
      final Path checkpointFile, final Properties iterationsByMarker,
      final ProgressListener listener) {

    final int tier = markers[0][0] + markers[0][1];
    for (final int[] marker : markers) {
      if (marker[0] + marker[1] != tier) {
        throw new IllegalStateException("Los marcadores de un lote paralelo deben ser del mismo "
            + "nivel (misma suma de puntos), porque los de niveles distintos dependen entre sí. "
            + "Niveles: (2,2) | (2,1) (1,2) | (2,0) (1,1) (0,2) | (1,0) (0,1) | (0,0).");
      }
      this.validateSuccessorsKnown(marker[0], marker[1]);
    }

    final var failures = java.util.Collections.synchronizedList(
        new java.util.ArrayList<Throwable>());
    final var threads = new java.util.ArrayList<Thread>();
    int index = 0;
    for (final int[] marker : markers) {
      final long markerSeed = seed + 100L + index++;
      final var thread = new Thread(
          () -> {
            try {
              this.solveMarker(marker[0], marker[1], iterations, iterations, valuePlayouts,
                  brDeals, brRollouts, markerSeed, checkpointFile, iterationsByMarker, listener);
            } catch (final Throwable t) {
              failures.add(t);
            }
          }, "solver-" + marker[0] + "-" + marker[1]);
      threads.add(thread);
      thread.start();
    }
    for (final var thread : threads) {
      try {
        thread.join();
      } catch (final InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("Interrumpido esperando el lote de marcadores", e);
      }
    }
    if (!failures.isEmpty()) {
      throw new IllegalStateException("Falló un marcador del lote paralelo", failures.get(0));
    }
  }

  /**
   * Resuelve un marcador de punta a punta. Seguro para correr en paralelo con otros del mismo
   * nivel: cada hilo escribe solo su celda de {@code values} y lee celdas de niveles superiores
   * (finales antes de arrancar el lote); el checkpoint se guarda sincronizado.
   */
  private void solveMarker(final int a, final int b, final int iterationsTotal,
      final int iterationsToRecord, final int valuePlayouts, final int brDeals,
      final int brRollouts, final long solverSeed, final Path checkpointFile,
      final Properties iterationsByMarker, final ProgressListener listener) {

    final var solver = new SubgameSolver(a, b, this.values, solverSeed, MAX_NODES_PER_STATE);
    final long startedAt = System.nanoTime();
    solver.run(iterationsTotal);
    this.values[a][b] = solver.estimateValue(valuePlayouts);
    this.known[a][b] = true;
    final double exploitability = brDeals > 0
        ? solver.exploitabilityLowerBound(brDeals, brRollouts) : Double.NaN;

    synchronized (this) {
      this.saveCheckpoint(checkpointFile, iterationsByMarker, a, b, iterationsToRecord);
    }

    if (listener != null) {
      // El solver se entrega antes de descartarse: única oportunidad de exportar estrategia.
      listener.onStateSolved(a, b, solver, this.values[a][b], solver.infosetCount(),
          (System.nanoTime() - startedAt) / 1_000_000_000.0, exploitability, false);
    }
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
