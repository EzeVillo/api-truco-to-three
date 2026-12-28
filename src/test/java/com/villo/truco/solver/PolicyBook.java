package com.villo.truco.solver;

import com.villo.truco.domain.model.bot.solver.RoundState;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;

/**
 * Libro de un marcador ({@code libro-a-b.tsv.gz}) cargado en memoria para jugar con él. Solo trae los
 * infosets con visitas suficientes: para el resto {@link #strategyFor} devuelve {@code null}.
 */
final class PolicyBook {

  private static final double SCALE = 10_000;

  private long[] keys = new long[1 << 16];
  /** Las probabilidades del infoset i ocupan [starts[i], starts[i+1]). */
  private int[] starts = new int[(1 << 16) + 1];
  private short[] probabilities = new short[1 << 18];
  private int size = 0;
  /** Hash con sondeo lineal: posición + 1, o 0 si está libre. */
  private int[] index;

  static PolicyBook load(final Path file) throws IOException {

    final var book = new PolicyBook();
    try (var in = new GZIPInputStream(Files.newInputStream(file), 1 << 16)) {
      book.parse(in);
    }
    book.buildIndex();
    return book;
  }

  int size() {

    return this.size;
  }

  /** Probabilidades en el orden de {@link RoundState#legalActions()}, o {@code null} si no está. */
  double[] strategyFor(final RoundState state) {

    final var strategy = this.strategyFor(state.infosetKey());
    return strategy == null || strategy.length != state.legalActions().length ? null : strategy;
  }

  double[] strategyFor(final long key) {

    int slot = this.home(key);
    while (this.index[slot] != 0) {
      final int i = this.index[slot] - 1;
      if (this.keys[i] == key) {
        return this.read(i);
      }
      slot = (slot + 1) & (this.index.length - 1);
    }
    return null;
  }

  long[] keys() {

    return Arrays.copyOf(this.keys, this.size);
  }

  private double[] read(final int i) {

    final int start = this.starts[i];
    final int actions = this.starts[i + 1] - start;
    final var strategy = new double[actions];
    double sum = 0;
    for (int a = 0; a < actions; a++) {
      strategy[a] = this.probabilities[start + a] / SCALE;
      sum += strategy[a];
    }
    for (int a = 0; a < actions; a++) {
      strategy[a] /= sum;
    }
    return strategy;
  }

  private int home(final long key) {

    return (int) (key ^ (key >>> 32)) & (this.index.length - 1);
  }

  private void buildIndex() {

    this.index = new int[Integer.highestOneBit(Math.max(4, this.size + this.size / 2)) << 1];
    for (int i = 0; i < this.size; i++) {
      int slot = this.home(this.keys[i]);
      while (this.index[slot] != 0) {
        slot = (slot + 1) & (this.index.length - 1);
      }
      this.index[slot] = i + 1;
    }
  }

  /** Lee {@code clave<TAB>visitas<TAB>p p p} byte a byte: son millones de líneas. */
  private void parse(final InputStream in) throws IOException {

    final byte[] buffer = new byte[1 << 16];
    int column = 0;
    boolean comment = false;
    long key = 0;
    int value = 0;
    boolean digits = false;
    int count = 0;
    int read;
    while ((read = in.read(buffer)) > 0) {
      for (int i = 0; i < read; i++) {
        final byte c = buffer[i];
        if (c == '\n') {
          if (!comment && column == 2) {
            if (digits) {
              count = this.append(count, value);
            }
            this.endEntry(key, count);
          }
          column = 0;
          comment = false;
          key = 0;
          value = 0;
          digits = false;
        } else if (comment || c == '\r' || c == '.') {
          continue;
        } else if (c == '#') {
          comment = true;
        } else if (c == '\t') {
          column++;
        } else if (column == 0) {
          key = (key << 4) | Character.digit(c, 16);
        } else if (column == 2 && c == ' ') {
          count = this.append(count, value);
          value = 0;
        } else if (column == 2) {
          value = value * 10 + (c - '0');
          digits = true;
        }
      }
    }
  }

  private int append(final int count, final int value) {

    if (count == this.probabilities.length) {
      this.probabilities = Arrays.copyOf(this.probabilities, count + (count >> 1));
    }
    this.probabilities[count] = (short) value;
    return count + 1;
  }

  private void endEntry(final long key, final int count) {

    if (this.size == this.keys.length) {
      final int capacity = this.size + (this.size >> 1);
      this.keys = Arrays.copyOf(this.keys, capacity);
      this.starts = Arrays.copyOf(this.starts, capacity + 1);
    }
    this.keys[this.size++] = key;
    this.starts[this.size] = count;
  }

}
