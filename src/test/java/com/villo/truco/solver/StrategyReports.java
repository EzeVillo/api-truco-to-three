package com.villo.truco.solver;

import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.bot.solver.RoundState;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * Tablas de estrategia legibles por marcador. Para cada marcador recién resuelto escribe
 * {@code marcador-a-b.txt}: la política de apertura del mano por tanto, y las respuestas del
 * pie (a la primera carta del mano, según pueda matarla o no, y a cada canto de apertura),
 * también por tanto. Cada celda es la probabilidad de esa acción en el equilibrio aproximado.
 *
 * <p>Se apoya en que la clave de infoset del pie no depende de las cartas ocultas del mano:
 * los estados se reconstruyen con manos dummy consistentes y se consulta la política por clave.
 */
final class StrategyReports {

  /** Columnas universales de las tablas por tanto. */
  private static final String HEADER =
      "tanto | manos |  jugar  truco envido   real  falta   mazo quiero  no_qro qymvam";

  private static final int COLUMNS = 9;

  private StrategyReports() {

  }

  /** Escribe el reporte humano del marcador y devuelve la ruta escrita. */
  static Path writeMarkerReport(final Path outputDir, final int scoreMano, final int scorePie,
      final SubgameSolver subgame, final double value, final double exploitability,
      final int infosets, final int iterations) {

    final var lines = new StringBuilder();
    lines.append(String.format(Locale.ROOT,
        "Marcador (mano=%d, pie=%d) — V=%.4f (P de que gane el MANO; el pie gana %.4f)%n",
        scoreMano, scorePie, value, 1 - value));
    lines.append(String.format(Locale.ROOT,
        "explotabilidad>=%.4f | infosets=%,d | iteraciones=%,d | %s%n",
        exploitability, infosets, iterations, LocalDateTime.now()));

    lines.append(String.format(Locale.ROOT,
        "%n== Apertura del MANO (primera decisión de la round), por tanto ==%n"));
    appendManoOpening(lines, subgame, scoreMano, scorePie);

    lines.append(String.format(Locale.ROOT,
        "%n== Respuesta del PIE a la primera carta del mano — PUEDE matarla ==%n"));
    appendPieAfterCard(lines, subgame, scoreMano, scorePie, true);
    lines.append(String.format(Locale.ROOT,
        "%n== Respuesta del PIE a la primera carta del mano — NO puede matarla ==%n"));
    appendPieAfterCard(lines, subgame, scoreMano, scorePie, false);

    appendPieAfterCall(lines, subgame, scoreMano, scorePie, RoundState.ENVIDO, "ENVIDO");
    appendPieAfterCall(lines, subgame, scoreMano, scorePie, RoundState.REAL_ENVIDO,
        "REAL ENVIDO");
    appendPieAfterCall(lines, subgame, scoreMano, scorePie, RoundState.FALTA_ENVIDO,
        "FALTA ENVIDO");
    appendPieAfterCall(lines, subgame, scoreMano, scorePie, RoundState.CALL_TRUCO, "TRUCO");

    final var file = outputDir.resolve("marcador-" + scoreMano + "-" + scorePie + ".txt");
    try {
      Files.createDirectories(outputDir);
      Files.writeString(file, lines.toString(), StandardCharsets.UTF_8);
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
    return file;
  }

  /** Apertura del mano: agrega la política de la primera decisión sobre todas las manos. */
  private static void appendManoOpening(final StringBuilder lines, final SubgameSolver subgame,
      final int scoreMano, final int scorePie) {

    final var table = new TantoTable();
    final int[] dummyPie = new int[3];
    forEachHand((a, b, c) -> {
      int dummy = 0;
      for (int id = 0; id < Cards.DECK_SIZE && dummy < 3; id++) {
        if (id != a && id != b && id != c) {
          dummyPie[dummy++] = id;
        }
      }
      final var state = new RoundState(new int[] {a, b, c}, dummyPie.clone(), scoreMano,
          scorePie);
      table.accumulate(state, subgame, Cards.envidoScore(a, b, c));
    });
    table.render(lines);
  }

  /** Respuesta del pie tras cada carta posible del mano, partida por "puede matarla". */
  private static void appendPieAfterCard(final StringBuilder lines, final SubgameSolver subgame,
      final int scoreMano, final int scorePie, final boolean canBeat) {

    final var table = new TantoTable();
    for (int card = 0; card < Cards.DECK_SIZE; card++) {
      final int manoCard = card;
      final int manoRank = Cards.trucoRank(manoCard);
      forEachHand((a, b, c) -> {
        if (a == manoCard || b == manoCard || c == manoCard) {
          return;
        }
        final boolean beats = Cards.trucoRank(a) > manoRank || Cards.trucoRank(b) > manoRank
            || Cards.trucoRank(c) > manoRank;
        if (beats != canBeat) {
          return;
        }
        final var state = new RoundState(dummyManoWith(manoCard, a, b, c),
            new int[] {a, b, c}, scoreMano, scorePie);
        state.apply(manoCard);
        table.accumulate(state, subgame, Cards.envidoScore(a, b, c));
      });
    }
    table.render(lines);
  }

  /** Respuesta del pie cuando el mano abre cantando (envido/real/falta/truco). */
  private static void appendPieAfterCall(final StringBuilder lines, final SubgameSolver subgame,
      final int scoreMano, final int scorePie, final int call, final String label) {

    lines.append(String.format(Locale.ROOT,
        "%n== Respuesta del PIE cuando el mano abre cantando %s ==%n", label));
    final var table = new TantoTable();
    final int[] dummyMano = new int[3];
    forEachHand((a, b, c) -> {
      int dummy = 0;
      for (int id = 0; id < Cards.DECK_SIZE && dummy < 3; id++) {
        if (id != a && id != b && id != c) {
          dummyMano[dummy++] = id;
        }
      }
      final var state = new RoundState(dummyMano.clone(), new int[] {a, b, c}, scoreMano,
          scorePie);
      state.apply(call);
      table.accumulate(state, subgame, Cards.envidoScore(a, b, c));
    });
    table.render(lines);
  }

  private static int[] dummyManoWith(final int manoCard, final int a, final int b, final int c) {

    final int[] mano = new int[3];
    mano[0] = manoCard;
    int filled = 1;
    for (int id = 0; id < Cards.DECK_SIZE && filled < 3; id++) {
      if (id != manoCard && id != a && id != b && id != c) {
        mano[filled++] = id;
      }
    }
    return mano;
  }

  private interface HandVisitor {

    void visit(int a, int b, int c);

  }

  private static void forEachHand(final HandVisitor visitor) {

    for (int a = 0; a < Cards.DECK_SIZE; a++) {
      for (int b = a + 1; b < Cards.DECK_SIZE; b++) {
        for (int c = b + 1; c < Cards.DECK_SIZE; c++) {
          visitor.visit(a, b, c);
        }
      }
    }
  }

  /** Acumulador de masa de probabilidad por (tanto, categoría de acción). */
  private static final class TantoTable {

    private final double[][] mass = new double[34][COLUMNS];
    private final int[] count = new int[34];
    private int missing;

    void accumulate(final RoundState state, final SubgameSolver subgame, final int tanto) {

      final double[] strategy = subgame.averageStrategyFor(state);
      if (strategy == null) {
        this.missing++;
        return;
      }
      final int[] actions = state.legalActions();
      this.count[tanto]++;
      for (int i = 0; i < actions.length; i++) {
        this.mass[tanto][columnOf(actions[i])] += strategy[i];
      }
    }

    private static int columnOf(final int action) {

      if (action < Cards.DECK_SIZE) {
        return 0;
      }
      return switch (action) {
        case RoundState.CALL_TRUCO -> 1;
        case RoundState.ENVIDO -> 2;
        case RoundState.REAL_ENVIDO -> 3;
        case RoundState.FALTA_ENVIDO -> 4;
        case RoundState.FOLD -> 5;
        case RoundState.ENVIDO_QUIERO, RoundState.TRUCO_QUIERO -> 6;
        case RoundState.ENVIDO_NO_QUIERO, RoundState.TRUCO_NO_QUIERO -> 7;
        default -> 8;
      };
    }

    void render(final StringBuilder lines) {

      lines.append(HEADER).append(System.lineSeparator());
      for (int tanto = 0; tanto < 34; tanto++) {
        if (this.count[tanto] == 0) {
          continue;
        }
        final var row = new StringBuilder(String.format(Locale.ROOT, "%5d | %5d |",
            tanto, this.count[tanto]));
        for (int column = 0; column < COLUMNS; column++) {
          row.append(String.format(Locale.ROOT, " %6.3f",
              this.mass[tanto][column] / this.count[tanto]));
        }
        lines.append(row).append(System.lineSeparator());
      }
      lines.append("casos sin infoset visitado (excluidos): ").append(this.missing)
          .append(System.lineSeparator());
    }

  }

}
