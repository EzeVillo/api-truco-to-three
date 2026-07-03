package com.villo.truco.solver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.SplittableRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Runner manual del solver GTO: resuelve el game a 3 puntos por MCCFR con descomposición de
 * marcador y escribe un reporte en {@code build/reports/solver/} con:
 *
 * <ul>
 *   <li>La tabla de valores V(a,b) = prob. de ganar el game siendo mano con marcador (a,b).</li>
 *   <li>La estrategia de apertura del mano en 2-2 agrupada por tanto (¿envido o falta?).</li>
 *   <li>El análisis del pie en (2,1) tras la primera carta del mano (¿matar y cantar?).</li>
 * </ul>
 *
 * <p>Configurable con {@code -Dsolver.iterations} (default 200k por marcador) y
 * {@code -Dsolver.playouts} (default 200k). Con los defaults tarda del orden de decenas de
 * minutos; subir iteraciones mejora la convergencia.
 */
@EnabledIfSystemProperty(named = "solver.run", matches = "true",
    disabledReason = "Corrida manual del solver (larga): pasar -Dsolver.run=true para habilitar")
@DisplayName("Solver GTO (manual): valores por marcador y validación de heurísticas")
class GtoSolverExplorationTest {

  private static final Path REPORT_DIR = Path.of("build", "reports", "solver");

  @Test
  @DisplayName("resuelve los 9 marcadores y reporta valores + estrategias clave")
  void solveAndReport() throws IOException {

    final int iterations = Integer.getInteger("solver.iterations", 200_000);
    final int playouts = Integer.getInteger("solver.playouts", 200_000);
    final int brDeals = Integer.getInteger("solver.brDeals", 2000);
    final int brRollouts = Integer.getInteger("solver.brRollouts", 32);
    final long seed = Long.getLong("solver.seed", 20260702L);
    final boolean resume = Boolean.parseBoolean(System.getProperty("solver.resume", "true"));

    Files.createDirectories(REPORT_DIR);
    final var file = REPORT_DIR.resolve("solver-gto.txt");
    final var checkpoint = resume ? REPORT_DIR.resolve("checkpoint.properties") : null;
    Files.writeString(file, "Solver GTO truco-to-three — iteraciones=" + iterations
        + " playouts=" + playouts + " brDeals=" + brDeals + " seed=" + seed
        + " resume=" + resume + "\n", StandardCharsets.UTF_8,
        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    report(file, "Leyenda: (a,b) = (puntos del MANO de la round, puntos del PIE). "
        + "V = P(gana el game quien es mano de esa round); el pie gana con 1-V. "
        + "explotabilidad>=e = cota inferior (best response codicioso). "
        + "infosets en el tope de solver.maxNodesPerState = cap de memoria alcanzado "
        + "(las lineas profundas raras quedan sin refinar).");

    final var solver = new GameValueSolver();
    solver.solveAll(iterations, playouts, brDeals, brRollouts, seed, checkpoint,
        (a, b, value, infosets, seconds, exploitability, resumed) -> {
          if (resumed) {
            report(file, String.format(Locale.ROOT,
                "reanudado (%d,%d): V=%.4f (checkpoint)", a, b, value));
          } else {
            report(file, String.format(Locale.ROOT,
                "resuelto (%d,%d): V=%.4f  explotabilidad≥%.4f  infosets=%,d  %.1fs",
                a, b, value, exploitability, infosets, seconds));
          }
        });

    this.reportValueTable(file, solver);
    this.reportTwoTwoOpening(file, solver);
    this.reportPieDownTwoOne(file, solver, playouts);
  }

  private void reportValueTable(final Path file, final GameValueSolver solver) {

    report(file, "\n== Tabla de valores: V(a,b) = P(gana el game) del MANO con (mano=a, pie=b) ==");
    for (int a = 0; a < 3; a++) {
      final var row = new StringBuilder();
      for (int b = 0; b < 3; b++) {
        row.append(String.format(Locale.ROOT, "V(%d,%d)=%.4f   ", a, b, solver.value(a, b)));
      }
      report(file, row.toString());
    }
    report(file, String.format(Locale.ROOT,
        "P(gana el game el que arranca de mano, 0-0): %.4f", solver.value(0, 0)));
    report(file, String.format(Locale.ROOT,
        "Pie en 2-2: %.4f | Pie abajo (mano 2, pie 1): %.4f",
        1 - solver.value(2, 2), 1 - solver.value(2, 1)));
    // Vara de convergencia: 2-2 tiene solución exacta en forma cerrada (ver docs/SOLVER_GTO.md).
    report(file, String.format(Locale.ROOT,
        "Chequeo de convergencia: V(2,2) solver=%.4f vs exacto=0.7504 (delta=%+.4f)",
        solver.value(2, 2), solver.value(2, 2) - 0.7504));
  }

  /** Apertura del mano en 2-2 (sin cartas jugadas): mezcla de acciones por tanto. */
  private void reportTwoTwoOpening(final Path file, final GameValueSolver solver) {

    report(file, "\n== 2-2, mano, primera decisión de la round: estrategia promedio por tanto ==");
    report(file, "tanto | manos |  jugar  truco  envido   real  falta");

    final var subgame = solver.solverAt(2, 2);
    // 34 tantos posibles (0..7 y 20..33); acumulamos masa de probabilidad por acción.
    final var mass = new double[34][5];
    final var count = new int[34];
    int missing = 0;

    final int[] dummyPie = new int[3];
    for (int a = 0; a < Cards.DECK_SIZE; a++) {
      for (int b = a + 1; b < Cards.DECK_SIZE; b++) {
        for (int c = b + 1; c < Cards.DECK_SIZE; c++) {
          int dummy = 0;
          for (int id = 0; id < Cards.DECK_SIZE && dummy < 3; id++) {
            if (id != a && id != b && id != c) {
              dummyPie[dummy++] = id;
            }
          }
          final var state = new RoundState(new int[] {a, b, c}, dummyPie.clone(), 2, 2);
          final double[] strategy = subgame.averageStrategyFor(state);
          if (strategy == null) {
            missing++;
            continue;
          }
          final int[] actions = state.legalActions();
          final int tanto = Cards.envidoScore(a, b, c);
          count[tanto]++;
          for (int i = 0; i < actions.length; i++) {
            final int bucket = switch (actions[i]) {
              case RoundState.CALL_TRUCO -> 1;
              case RoundState.ENVIDO -> 2;
              case RoundState.REAL_ENVIDO -> 3;
              case RoundState.FALTA_ENVIDO -> 4;
              default -> 0;
            };
            mass[tanto][bucket] += strategy[i];
          }
        }
      }
    }

    for (int tanto = 0; tanto < 34; tanto++) {
      if (count[tanto] == 0) {
        continue;
      }
      report(file, String.format(Locale.ROOT, "%5d | %5d | %6.3f %6.3f %6.3f %6.3f %6.3f",
          tanto, count[tanto], mass[tanto][0] / count[tanto], mass[tanto][1] / count[tanto],
          mass[tanto][2] / count[tanto], mass[tanto][3] / count[tanto],
          mass[tanto][4] / count[tanto]));
    }
    report(file, "manos sin visitar (excluidas): " + missing);
  }

  /**
   * Pie con el marcador (mano=2, pie=1): tras la primera carta del mano (jugando el equilibrio),
   * qué hace el pie según pueda o no matarla, y cuánto vale cada rama para el pie.
   */
  private void reportPieDownTwoOne(final Path file, final GameValueSolver solver,
      final int playouts) {

    report(file, "\n== (mano 2, pie 1): decisión del pie tras la primera carta del mano ==");

    final var subgame = solver.solverAt(2, 1);
    final var rng = new SplittableRandom(7L);

    // [puedeMatar 0/1][categoría 0..5: jugar,truco,envido,real,falta,fold]
    final var actionMass = new double[2][6];
    final var strategyCount = new int[2];
    final var branchValue = new double[2];
    final var branchCount = new int[2];
    int pieNodesMissing = 0;

    for (int i = 0; i < playouts; i++) {
      var state = subgame.dealRound();

      // Primera decisión del mano bajo estrategia promedio.
      final int[] manoActions = state.legalActions();
      final int manoChoice = subgame.sampleFrom(subgame.playStrategyFor(state));
      final int manoAction = manoActions[manoChoice];
      if (manoAction >= Cards.DECK_SIZE) {
        continue; // el mano abrió cantando: fuera del escenario analizado
      }
      state.apply(manoAction);

      // ¿El pie puede matar la carta del mano?
      final int manoRank = Cards.trucoRank(manoAction);
      boolean canBeat = false;
      for (final int action : state.legalActions()) {
        if (action < Cards.DECK_SIZE && Cards.trucoRank(action) > manoRank) {
          canBeat = true;
          break;
        }
      }
      final int branch = canBeat ? 1 : 0;

      // La mezcla de acciones solo se acumula sobre infosets realmente visitados por el
      // solver; si no se visitó, el playout sigue con fallback uniforme pero no ensucia
      // la estadística de estrategia.
      final int[] pieActions = state.legalActions();
      final double[] pieStrategy = subgame.averageStrategyFor(state);
      if (pieStrategy != null) {
        for (int j = 0; j < pieActions.length; j++) {
          actionMass[branch][categoryOf(pieActions[j])] += pieStrategy[j];
        }
        strategyCount[branch]++;
      } else {
        pieNodesMissing++;
      }

      // Playout completo para estimar el valor del pie en esta rama.
      while (!state.isTerminal()) {
        final int[] actions = state.legalActions();
        state.apply(actions[subgame.sampleFrom(subgame.playStrategyFor(state))]);
      }
      branchValue[branch] += 1 - subgame.terminalUtilityForMano(state);
      branchCount[branch]++;
    }

    for (int branch = 0; branch < 2; branch++) {
      if (branchCount[branch] == 0 || strategyCount[branch] == 0) {
        continue;
      }
      final double total = strategyCount[branch];
      report(file, String.format(Locale.ROOT,
          "%s (%d casos, %d con estrategia): P(gana el pie)=%.4f | jugar=%.3f truco=%.3f "
              + "envido=%.3f real=%.3f falta=%.3f fold=%.3f",
          branch == 1 ? "puede matar " : "NO puede matar", branchCount[branch],
          strategyCount[branch], branchValue[branch] / branchCount[branch],
          actionMass[branch][0] / total, actionMass[branch][1] / total,
          actionMass[branch][2] / total, actionMass[branch][3] / total,
          actionMass[branch][4] / total, actionMass[branch][5] / total));
    }
    report(file, "decisiones del pie sin infoset visitado: " + pieNodesMissing);
  }

  private static int categoryOf(final int action) {

    return switch (action) {
      case RoundState.CALL_TRUCO -> 1;
      case RoundState.ENVIDO -> 2;
      case RoundState.REAL_ENVIDO -> 3;
      case RoundState.FALTA_ENVIDO -> 4;
      case RoundState.FOLD -> 5;
      default -> 0;
    };
  }

  private static void report(final Path file, final String line) {

    System.out.println(line);
    try {
      Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
          StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (final IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

}
