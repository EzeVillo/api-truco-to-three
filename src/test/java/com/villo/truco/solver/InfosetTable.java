package com.villo.truco.solver;

import java.util.Arrays;

/**
 * Tabla compacta de infosets: clave de 64 bits con direccionamiento abierto, y regrets + estrategia
 * acumulada como {@code float} en bloques contiguos. Ocupa unos 60 bytes por infoset contra unos 250
 * de un {@code HashMap<String, Node>}. Con 64 bits, la probabilidad de que choquen dos claves entre
 * 100 millones es menor a 1 en 1.000; no se detecta ni se resuelve.
 *
 * <p>Bloque de un infoset: cantidad de acciones, visitas (bits de int), regrets, estrategia.
 */
final class InfosetTable {

  private static final int CHUNK_BITS = 20;
  private static final int CHUNK = 1 << CHUNK_BITS;
  /**
   * Largo real de cada bloque: deja lugar para el encabezado del array, así ocupa 4 MB justos. Con
   * 4 MB + 16 bytes, G1 le reserva una región de más y se pierde hasta un tercio del heap.
   */
  private static final int USABLE = CHUNK - 4;
  private static final int HEADER = 2;

  private final int maxNodes;
  private long[] keys;
  /** Posición del bloque + 1, en unidades de 2 floats; 0 = casillero libre. */
  private int[] blocks;
  private int size;

  private float[][] chunks = new float[16][];
  private long next;

  /** Primer bloque libre por cantidad de acciones (+1; 0 = ninguno); cada uno apunta al siguiente. */
  private final int[] freeBlocks = new int[16];

  InfosetTable(final int maxNodes) {

    this.maxNodes = maxNodes;
    final int initial = (int) Math.min(1 << 16, capacityFor(maxNodes));
    this.keys = new long[initial];
    this.blocks = new int[initial];
  }

  interface Visitor {

    void visit(long key, int visits, double[] averageStrategy);

  }

  int size() {

    return this.size;
  }

  /** Posición del bloque del infoset, o -1 si no existe. */
  long find(final long key) {

    final int block = this.blocks[this.probe(this.keys, this.blocks, key)];
    return block == 0 ? -1 : (block - 1L) * 2;
  }

  /** Como {@link #find}, pero lo crea si falta. Devuelve -1 si la tabla llegó al tope. */
  long findOrCreate(final long key, final int actions) {

    int index = this.probe(this.keys, this.blocks, key);
    if (this.blocks[index] != 0) {
      return (this.blocks[index] - 1L) * 2;
    }
    if (this.size >= this.maxNodes) {
      return -1;
    }
    if (this.size >= this.keys.length * 0.8) {
      this.grow();
      index = this.probe(this.keys, this.blocks, key);
    }
    final long slot = this.recycleOrAllocate(actions);
    this.chunk(slot)[offset(slot)] = actions;
    this.keys[index] = key;
    this.blocks[index] = (int) (slot / 2) + 1;
    this.size++;
    return slot;
  }

  /** Regret matching: proporcional a los regrets positivos, uniforme si no hay ninguno. */
  void currentStrategy(final long slot, final double[] out) {

    final float[] chunk = this.chunk(slot);
    final int base = offset(slot) + HEADER;
    normalize(chunk, base, out);
  }

  void addRegret(final long slot, final int action, final double delta) {

    this.chunk(slot)[offset(slot) + HEADER + action] += (float) delta;
  }

  void accumulate(final long slot, final double[] strategy, final double weight) {

    final float[] chunk = this.chunk(slot);
    final int base = offset(slot);
    chunk[base + 1] = Float.intBitsToFloat(Float.floatToRawIntBits(chunk[base + 1]) + 1);
    for (int a = 0; a < strategy.length; a++) {
      chunk[base + HEADER + strategy.length + a] += (float) (weight * strategy[a]);
    }
  }

  double[] averageStrategy(final long key) {

    final long slot = this.find(key);
    return slot < 0 ? null : this.averageAt(slot);
  }

  void forEach(final Visitor visitor) {

    for (int i = 0; i < this.keys.length; i++) {
      if (this.blocks[i] != 0) {
        final long slot = (this.blocks[i] - 1L) * 2;
        visitor.visit(this.keys[i],
            Float.floatToRawIntBits(this.chunk(slot)[offset(slot) + 1]), this.averageAt(slot));
      }
    }
  }

  private double[] averageAt(final long slot) {

    final float[] chunk = this.chunk(slot);
    final int actions = (int) chunk[offset(slot)];
    final double[] average = new double[actions];
    normalize(chunk, offset(slot) + HEADER + actions, average);
    return average;
  }

  private static void normalize(final float[] chunk, final int base, final double[] out) {

    double sum = 0;
    for (int a = 0; a < out.length; a++) {
      out[a] = Math.max(chunk[base + a], 0);
      sum += out[a];
    }
    if (sum <= 0) {
      Arrays.fill(out, 1.0 / out.length);
      return;
    }
    for (int a = 0; a < out.length; a++) {
      out[a] /= sum;
    }
  }

  private long recycleOrAllocate(final int actions) {

    final int free = this.freeBlocks[actions];
    if (free == 0) {
      return this.allocate(HEADER + 2 * actions);
    }
    final long slot = (free - 1L) * 2;
    final float[] chunk = this.chunk(slot);
    final int base = offset(slot);
    this.freeBlocks[actions] = Float.floatToRawIntBits(chunk[base + 1]);
    Arrays.fill(chunk, base, base + HEADER + 2 * actions, 0);
    return slot;
  }

  private long allocate(final int floats) {

    if (offset(this.next) + floats > USABLE) {
      this.next = ((this.next >> CHUNK_BITS) + 1) << CHUNK_BITS;
    }
    final int chunk = (int) (this.next >> CHUNK_BITS);
    if (chunk >= this.chunks.length) {
      this.chunks = Arrays.copyOf(this.chunks, this.chunks.length * 2);
    }
    if (this.chunks[chunk] == null) {
      this.chunks[chunk] = new float[USABLE];
    }
    final long slot = this.next;
    this.next += floats;
    return slot;
  }

  private float[] chunk(final long slot) {

    return this.chunks[(int) (slot >> CHUNK_BITS)];
  }

  private static int offset(final long slot) {

    return (int) (slot & (CHUNK - 1));
  }

  double regret(final long slot, final int action) {

    return this.chunk(slot)[offset(slot) + HEADER + action];
  }

  boolean nearlyFull() {

    return this.size >= this.maxNodes * 0.98;
  }

  /**
   * Borra los infosets con menos de {@code minVisits} visitas y recicla su lugar. No llamar durante
   * un recorrido: invalida posiciones en uso.
   */
  int evictBelow(final int minVisits) {

    final int before = this.size;
    for (int i = 0; i < this.keys.length; i++) {
      while (this.blocks[i] != 0) {
        final long slot = (this.blocks[i] - 1L) * 2;
        final float[] chunk = this.chunk(slot);
        final int base = offset(slot);
        if (Float.floatToRawIntBits(chunk[base + 1]) >= minVisits) {
          break;
        }
        final int actions = (int) chunk[base];
        chunk[base + 1] = Float.intBitsToFloat(this.freeBlocks[actions]);
        this.freeBlocks[actions] = this.blocks[i];
        this.removeAt(i);
        this.size--;
      }
    }
    return before - this.size;
  }

  /** Borrado con corrimiento hacia atrás: mantiene contiguas las cadenas de sondeo. */
  private void removeAt(final int index) {

    int hole = index;
    int next = index;
    while (true) {
      next = next + 1 == this.keys.length ? 0 : next + 1;
      if (this.blocks[next] == 0) {
        break;
      }
      final int home = home(this.keys[next], this.keys.length);
      final boolean stays = hole <= next ? hole < home && home <= next
          : hole < home || home <= next;
      if (!stays) {
        this.keys[hole] = this.keys[next];
        this.blocks[hole] = this.blocks[next];
        hole = next;
      }
    }
    this.blocks[hole] = 0;
  }

  private static int home(final long key, final int length) {

    return (int) Math.multiplyHigh(key >>> 1, (long) length << 1);
  }

  private int probe(final long[] table, final int[] used, final long key) {

    int index = home(key, table.length);
    while (used[index] != 0 && table[index] != key) {
      index = index + 1 == table.length ? 0 : index + 1;
    }
    return index;
  }

  private void grow() {

    final int capacity = (int) Math.min(this.keys.length * 2L, capacityFor(this.maxNodes));
    final long[] newKeys = new long[capacity];
    final int[] newBlocks = new int[capacity];
    for (int i = 0; i < this.keys.length; i++) {
      if (this.blocks[i] != 0) {
        final int index = this.probe(newKeys, newBlocks, this.keys[i]);
        newKeys[index] = this.keys[i];
        newBlocks[index] = this.blocks[i];
      }
    }
    this.keys = newKeys;
    this.blocks = newBlocks;
  }

  private static long capacityFor(final int nodes) {

    return Math.min(Integer.MAX_VALUE - 8L, (long) (nodes / 0.8) + 16);
  }

}
