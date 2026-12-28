package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.villo.truco.domain.model.bot.solver.RoundState;
import com.villo.truco.infrastructure.bot.FileSolverBook;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("Libro del solver en disco")
class SolverBookFileTest {

  @TempDir
  private Path folder;

  private static double[] randomStrategy(final int actions, final SplittableRandom random) {

    final var strategy = new double[actions];
    if (random.nextBoolean()) {
      strategy[random.nextInt(actions)] = 1;
      return strategy;
    }
    double sum = 0;
    for (int a = 0; a < actions; a++) {
      strategy[a] = random.nextDouble();
      sum += strategy[a];
    }
    for (int a = 0; a < actions; a++) {
      strategy[a] /= sum;
    }
    return strategy;
  }

  private static RoundState randomState(final SplittableRandom random) {

    while (true) {
      final int[] cards = random.ints(0, 40).distinct().limit(6).toArray();
      final var state = new RoundState(new int[] {cards[0], cards[1], cards[2]},
          new int[] {cards[3], cards[4], cards[5]}, 0, 0);
      for (int step = random.nextInt(5); step > 0 && !state.isTerminal(); step--) {
        final int[] legal = state.legalActions();
        state.apply(legal[random.nextInt(legal.length)]);
      }
      if (!state.isTerminal()) {
        return state;
      }
    }
  }

  private Path writeBooks(final Map<Long, double[]> strategies) throws IOException {

    for (int score = 0; score < 9; score++) {
      final var text = new StringBuilder("# prueba\n");
      // Sólo 1-2 tiene datos: el resto prueba que un marcador vacío no rompe nada.
      if (score == 5) {
        strategies.forEach((key, strategy) -> text.append(String.format("%016x", key)).append("\t9\t")
            .append(IntStream.range(0, strategy.length)
                .mapToObj(a -> String.format(Locale.ROOT, "%.4f", strategy[a]))
                .collect(Collectors.joining(" "))).append('\n'));
      }
      try (var out = new GZIPOutputStream(Files.newOutputStream(
          this.folder.resolve("libro-" + score / 3 + "-" + score % 3 + ".tsv.gz")))) {
        out.write(text.toString().getBytes(StandardCharsets.UTF_8));
      }
    }
    final var target = this.folder.resolve("solver.bin");
    SolverBookWriter.main(new String[] {this.folder.toString(), target.toString()});
    return target;
  }

  @Test
  @DisplayName("devuelve cada estrategia guardada, sin las jugadas de menos del 3 %")
  void readsBackEveryStrategy() throws IOException {

    final var random = new SplittableRandom(3);
    final var states = new HashMap<Long, RoundState>();
    final var strategies = new HashMap<Long, double[]>();
    for (int i = 0; i < 5_000; i++) {
      final var state = randomState(random);
      states.put(state.infosetKey(), state);
      strategies.put(state.infosetKey(), randomStrategy(state.legalActions().length, random));
    }
    final var book = new FileSolverBook(this.writeBooks(strategies));

    assertThat(book.isAvailable()).isTrue();
    strategies.forEach((key, strategy) -> {
      final var read = book.strategyFor(1, 2, states.get(key)).orElseThrow();
      final double kept = Arrays.stream(strategy).filter(p -> p >= 0.03).sum();
      assertThat(Arrays.stream(read).sum()).isCloseTo(1, within(1e-9));
      for (int a = 0; a < strategy.length; a++) {
        if (Math.abs(strategy[a] - 0.03) > 1e-3) {
          assertThat(read[a]).isCloseTo(strategy[a] >= 0.03 ? strategy[a] / kept : 0,
              within(0.04));
        }
      }
      assertThat(book.strategyFor(0, 0, states.get(key))).isEmpty();
    });
    for (int i = 0; i < 2_000; i++) {
      final var state = randomState(random);
      assertThat(book.strategyFor(1, 2, state).isPresent()).isEqualTo(
          strategies.containsKey(state.infosetKey()));
    }
  }

  @Test
  @DisplayName("sin archivo, o con uno que no es un libro, no hay estrategias y no falla")
  void missingOrForeignFile() throws IOException {

    final var state = randomState(new SplittableRandom(1));
    final var foreign = Files.write(this.folder.resolve("otro.bin"), new byte[500]);
    final var truncated = Files.write(this.folder.resolve("corto.bin"), new byte[3]);

    final var whole = Files.readAllBytes(this.writeBooks(Map.of(state.infosetKey(),
        randomStrategy(state.legalActions().length, new SplittableRandom(2)))));
    final var halfCopied = Files.write(this.folder.resolve("a-medias.bin"),
        Arrays.copyOf(whole, whole.length - 3));

    for (final var path : new Path[] {this.folder.resolve("nada.bin"), foreign, truncated,
        halfCopied}) {
      final var book = new FileSolverBook(path);
      assertThat(book.isAvailable()).isFalse();
      assertThat(book.strategyFor(0, 0, state)).isEmpty();
    }
  }

}
