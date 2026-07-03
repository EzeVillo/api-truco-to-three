package com.villo.truco.solver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Runner manual del solver GTO. Resuelve el game a 3 puntos por MCCFR con descomposición de
 * marcador y deja TODO en la carpeta durable {@code solver-output/} (no se borra con clean ni
 * entre corridas):
 *
 * <ul>
 *   <li>{@code marcador-a-b.txt}: tablas de estrategia por tanto de ese marcador (apertura del
 *       mano y respuestas del pie), escritas apenas el marcador se resuelve.</li>
 *   <li>{@code libro-a-b.tsv.gz}: la política completa por infoset (consumible por el bot).</li>
 *   <li>{@code checkpoint.properties}: valor e iteraciones por marcador (reanudación).</li>
 *   <li>{@code resumen.txt}: tabla de valores V(a,b) con lo mejor conocido hasta ahora.</li>
 *   <li>{@code corrida.log}: historial de todas las corridas (se anexa, nunca se trunca).</li>
 * </ul>
 *
 * <p>Flags: {@code -Dsolver.iterations} (base por marcador), {@code -Dsolver.playouts},
 * {@code -Dsolver.brDeals}/{@code brRollouts} (cota de explotabilidad),
 * {@code -Dsolver.maxNodesPerState}, {@code -Dsolver.exportMinVisits},
 * {@code -Dsolver.only=a,b} o {@code -Dsolver.only=a,b;c,d} (resuelve solo esos marcadores;
 * con varios del mismo nivel corren en paralelo, un hilo cada uno; exige los sucesores en el
 * checkpoint), {@code -Dsolver.resume=false} (ignora checkpoint).
 */
@EnabledIfSystemProperty(named = "solver.run", matches = "true",
    disabledReason = "Corrida manual del solver (larga): pasar -Dsolver.run=true para habilitar")
@DisplayName("Solver GTO (manual): valores por marcador y export de estrategia")
class GtoSolverExplorationTest {

  private static final Path OUTPUT_DIR = Path.of("solver-output");

  @Test
  @DisplayName("resuelve marcadores y exporta valores + estrategia durable")
  void solveAndReport() throws IOException {

    final int iterations = Integer.getInteger("solver.iterations", 200_000);
    final int playouts = Integer.getInteger("solver.playouts", 200_000);
    final int brDeals = Integer.getInteger("solver.brDeals", 2000);
    final int brRollouts = Integer.getInteger("solver.brRollouts", 32);
    final int exportMinVisits = Integer.getInteger("solver.exportMinVisits", 20);
    final long seed = Long.getLong("solver.seed", 20260702L);
    final boolean resume = Boolean.parseBoolean(System.getProperty("solver.resume", "true"));
    final int[][] only = parseOnly(System.getProperty("solver.only"));

    Files.createDirectories(OUTPUT_DIR);
    final var log = OUTPUT_DIR.resolve("corrida.log");
    final var checkpoint = resume ? OUTPUT_DIR.resolve("checkpoint.properties") : null;

    log(log, "");
    log(log, "=== corrida " + LocalDateTime.now() + " — iteraciones=" + iterations
        + " playouts=" + playouts + " brDeals=" + brDeals + " maxNodes="
        + Integer.getInteger("solver.maxNodesPerState", 6_000_000) + " seed=" + seed
        + " resume=" + resume + (only != null ? " only=" + onlyLabel(only) : "") + " ===");
    log(log, "Leyenda: (a,b) = (puntos del MANO de la round, puntos del PIE). "
        + "V = P(gana el game quien es mano de esa round); el pie gana con 1-V.");

    final var solver = new GameValueSolver();
    solver.solveAll(iterations, playouts, brDeals, brRollouts, seed, checkpoint, only,
        (a, b, subgame, value, infosets, seconds, exploitability, resumed) -> {
          if (resumed) {
            log(log, String.format(Locale.ROOT,
                "reanudado (%d,%d): V=%.4f (checkpoint)", a, b, value));
            return;
          }
          log(log, String.format(Locale.ROOT,
              "resuelto (%d,%d): V=%.4f  explotabilidad≥%.4f  infosets=%,d  %.1fs",
              a, b, value, exploitability, infosets, seconds));

          // Export durable ANTES de que el subjuego se descarte de memoria.
          final var report = StrategyReports.writeMarkerReport(OUTPUT_DIR, a, b, subgame,
              value, exploitability, infosets, infosetsSafeIterations(iterations, only, a, b));
          final var book = OUTPUT_DIR.resolve("libro-" + a + "-" + b + ".tsv.gz");
          final int exported = subgame.exportPolicy(book, exportMinVisits);
          log(log, String.format(Locale.ROOT,
              "  exportado: %s + %s (%,d infosets con ≥%d visitas)",
              report.getFileName(), book.getFileName(), exported, exportMinVisits));
        });

    this.writeSummary(solver);
    log(log, "resumen actualizado: " + OUTPUT_DIR.resolve("resumen.txt"));
  }

  private static int infosetsSafeIterations(final int iterations, final int[][] only, final int a,
      final int b) {

    if (only != null) {
      return iterations;
    }
    return iterations * switch (a + b) {
      case 4 -> 8;
      case 3 -> 4;
      case 2 -> 2;
      default -> 1;
    };
  }

  private static String onlyLabel(final int[][] markers) {

    final var label = new StringBuilder();
    for (final int[] marker : markers) {
      if (!label.isEmpty()) {
        label.append(';');
      }
      label.append('(').append(marker[0]).append(',').append(marker[1]).append(')');
    }
    return label.toString();
  }

  private void writeSummary(final GameValueSolver solver) throws IOException {

    final var lines = new StringBuilder("Tabla de valores — V(a,b) = P(gana el game) del MANO "
        + "con (mano=a, pie=b). Actualizado: " + LocalDateTime.now() + System.lineSeparator());
    for (int a = 0; a < 3; a++) {
      final var row = new StringBuilder();
      for (int b = 0; b < 3; b++) {
        row.append(solver.isKnown(a, b)
            ? String.format(Locale.ROOT, "V(%d,%d)=%.4f   ", a, b, solver.value(a, b))
            : String.format(Locale.ROOT, "V(%d,%d)=  ?      ", a, b));
      }
      lines.append(row).append(System.lineSeparator());
    }
    if (solver.isKnown(0, 0)) {
      lines.append(String.format(Locale.ROOT,
          "P(gana el game el que arranca de mano, 0-0): %.4f%n", solver.value(0, 0)));
    }
    if (solver.isKnown(2, 2)) {
      lines.append(String.format(Locale.ROOT,
          "Chequeo de convergencia: V(2,2)=%.4f vs exacto=0.7504 (delta=%+.4f)%n",
          solver.value(2, 2), solver.value(2, 2) - 0.7504));
    }
    Files.writeString(OUTPUT_DIR.resolve("resumen.txt"), lines.toString(),
        StandardCharsets.UTF_8);
  }

  /** Formato: {@code a,b} para un marcador, o {@code a,b;c,d} para un lote en paralelo. */
  private static int[][] parseOnly(final String raw) {

    if (raw == null || raw.isBlank()) {
      return null;
    }
    final var groups = raw.split(";");
    final var markers = new int[groups.length][];
    for (int i = 0; i < groups.length; i++) {
      final var parts = groups[i].split(",");
      final int a = Integer.parseInt(parts[0].trim());
      final int b = Integer.parseInt(parts[1].trim());
      if (a < 0 || a > 2 || b < 0 || b > 2) {
        throw new IllegalArgumentException(
            "solver.only debe ser a,b (o a,b;c,d) con valores 0..2: " + raw);
      }
      markers[i] = new int[] {a, b};
    }
    return markers;
  }

  /** Sincronizado: los lotes paralelos loguean desde varios hilos. */
  private static synchronized void log(final Path file, final String line) {

    System.out.println(line);
    try {
      Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
          StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (final IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

}
