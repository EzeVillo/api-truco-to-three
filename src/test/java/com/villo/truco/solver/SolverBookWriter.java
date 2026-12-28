package com.villo.truco.solver;

import com.villo.truco.infrastructure.bot.SolverBookFile;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/**
 * Junta los nueve libros exportados ({@code libro-a-b.tsv.gz}) en el archivo binario que consultan
 * los bots. El formato está descripto en {@link SolverBookFile}.
 */
public final class SolverBookWriter {

  /** El libro arrastra restos del entrenamiento: por debajo de esto no se juega. */
  private static final double MIN_PROBABILITY = 0.03;
  private static final int BUCKET_SIZE = 64;

  private SolverBookWriter() {

  }

  /** Uso: carpeta con los libros y archivo de salida. */
  public static void main(final String[] args) throws IOException {

    final var books = Path.of(args[0]);
    final var target = Path.of(args[1]);
    final var partial = target.resolveSibling(target.getFileName() + ".parcial");
    Files.deleteIfExists(partial);
    try (var file = new RandomAccessFile(partial.toFile(), "rw")) {
      file.setLength(SolverBookFile.HEADER_BYTES);
      file.writeInt(SolverBookFile.MAGIC);
      long end = SolverBookFile.HEADER_BYTES;
      for (int score = 0; score < SolverBookFile.SCORES; score++) {
        final var book = PolicyBook.load(
            books.resolve("libro-" + score / 3 + "-" + score % 3 + ".tsv.gz"));
        end = writeScore(file, score, end, book);
        System.out.printf("%d-%d: %,d situaciones, %,d bytes acumulados%n", score / 3, score % 3,
            book.size(), end);
      }
    }
    Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING);
  }

  private static long writeScore(final RandomAccessFile file, final int score, final long start,
      final PolicyBook book) throws IOException {

    final int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(book.size() / BUCKET_SIZE));
    final int[] offsets = new int[(1 << bits) + 1];
    final long dataAt = start + 4L * offsets.length;
    // Orden sin signo: el balde son los bits altos de la clave.
    final long[] keys = book.keys();
    for (int i = 0; i < keys.length; i++) {
      keys[i] ^= Long.MIN_VALUE;
    }
    Arrays.sort(keys);

    file.seek(dataAt);
    int position = 0;
    int bucket = 0;
    final var out = new DataOutputStream(
        new BufferedOutputStream(Channels.newOutputStream(file.getChannel()), 1 << 16));
    for (final long sortable : keys) {
      final long key = sortable ^ Long.MIN_VALUE;
      while (bucket < (int) (key >>> (64 - bits))) {
        offsets[++bucket] = position;
      }
      final byte[] strategy = encode(book.strategyFor(key));
      out.writeInt((int) ((key << bits) >>> 32));
      out.write(strategy);
      position = Math.addExact(position, 4 + strategy.length);
    }
    while (bucket < 1 << bits) {
      offsets[++bucket] = position;
    }
    out.flush();

    file.seek(start);
    final var index = new DataOutputStream(
        new BufferedOutputStream(Channels.newOutputStream(file.getChannel()), 1 << 16));
    for (final int offset : offsets) {
      index.writeInt(offset);
    }
    index.flush();
    file.seek(4 + (long) score * SolverBookFile.SCORE_BYTES);
    file.writeLong(start);
    file.writeLong(dataAt);
    file.writeInt(bits);
    return dataAt + position;
  }

  static byte[] encode(final double[] strategy) {

    final double best = Arrays.stream(strategy).max().orElseThrow();
    final double cut = Math.min(best, MIN_PROBABILITY);
    final double sum = Arrays.stream(strategy).filter(p -> p >= cut).sum();
    int played = 0;
    int last = 0;
    for (int a = 0; a < strategy.length; a++) {
      if (strategy[a] >= cut) {
        played++;
        last = a;
      }
    }
    if (played == 1) {
      return new byte[] {(byte) last};
    }
    final var encoded = new byte[1 + strategy.length];
    encoded[0] = (byte) (SolverBookFile.MIXED + strategy.length);
    for (int a = 0; a < strategy.length; a++) {
      encoded[1 + a] = (byte) (strategy[a] >= cut ? Math.round(255 * strategy[a] / sum) : 0);
    }
    return encoded;
  }

}
