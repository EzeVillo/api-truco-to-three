package com.villo.truco.infrastructure.bot;

import com.villo.truco.domain.model.bot.solver.RoundState;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Optional;

/**
 * Archivo con las estrategias del solver, mapeado en memoria: las páginas que se tocan quedan en la
 * caché del sistema operativo, que las suelta cuando hace falta. En el heap sólo está el encabezado.
 *
 * <p>Formato (big endian): {@link #MAGIC} y, por cada marcador inicial (mano * 3 + pie), la posición
 * de su índice, la de sus datos y los bits de clave que eligen el balde. El índice tiene un int por
 * balde, más uno final, con el desplazamiento dentro de los datos. Cada registro son los 32 bits de
 * clave que siguen a los del balde y un byte: menor a {@link #MIXED}, es la única acción que se
 * juega; si no, {@code MIXED + n} y detrás n probabilidades de un byte.
 */
public final class SolverBookFile {

  public static final int MAGIC = 0x54524F31;
  public static final int SCORES = 9;
  public static final int SCORE_BYTES = 8 + 8 + 4;
  public static final int HEADER_BYTES = 4 + SCORES * SCORE_BYTES;
  public static final int MIXED = 16;

  private final ByteBuffer book;
  private final int[] indexAt = new int[SCORES];
  private final int[] dataAt = new int[SCORES];
  private final int[] bucketBits = new int[SCORES];

  public SolverBookFile(final Path file) throws IOException {

    try (var channel = FileChannel.open(file, StandardOpenOption.READ)) {
      this.book = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
    }
    if (this.book.capacity() < HEADER_BYTES || this.book.getInt(0) != MAGIC) {
      throw new IOException(file + " is not a solver book");
    }
    for (int score = 0; score < SCORES; score++) {
      final int entry = 4 + score * SCORE_BYTES;
      this.indexAt[score] = Math.toIntExact(this.book.getLong(entry));
      this.dataAt[score] = Math.toIntExact(this.book.getLong(entry + 8));
      this.bucketBits[score] = this.book.getInt(entry + 16);
    }
    final int last = SCORES - 1;
    if (this.dataAt[last] > this.book.capacity()
        || this.dataAt[last] + this.book.getInt(this.dataAt[last] - 4) != this.book.capacity()) {
      throw new IOException(file + " is truncated");
    }
  }

  /** Probabilidades en el orden de {@link RoundState#legalActions()}, o vacío si no está. */
  public Optional<double[]> strategyFor(final int scoreMano, final int scorePie,
      final RoundState state) {

    final int score = scoreMano * 3 + scorePie;
    final int actions = state.legalActions().length;
    final long key = state.infosetKey();
    final int bits = this.bucketBits[score];
    final int fingerprint = (int) ((key << bits) >>> 32);
    final int bucket = this.indexAt[score] + 4 * (int) (key >>> (64 - bits));
    int at = this.dataAt[score] + this.book.getInt(bucket);
    final int end = this.dataAt[score] + this.book.getInt(bucket + 4);

    while (at < end) {
      final int head = this.book.get(at + 4);
      if (this.book.getInt(at) == fingerprint) {
        return head < MIXED ? pure(head, actions) : this.mixed(at + 5, head - MIXED, actions);
      }
      at += 5 + Math.max(0, head - MIXED);
    }
    return Optional.empty();
  }

  private static Optional<double[]> pure(final int action, final int actions) {

    if (action >= actions) {
      return Optional.empty();
    }
    final var strategy = new double[actions];
    strategy[action] = 1;
    return Optional.of(strategy);
  }

  private Optional<double[]> mixed(final int at, final int count, final int actions) {

    if (count != actions) {
      return Optional.empty();
    }
    final var strategy = new double[actions];
    for (int i = 0; i < actions; i++) {
      strategy[i] = Byte.toUnsignedInt(this.book.get(at + i));
    }
    final double sum = Arrays.stream(strategy).sum();
    return Optional.of(Arrays.stream(strategy).map(weight -> weight / sum).toArray());
  }

}
