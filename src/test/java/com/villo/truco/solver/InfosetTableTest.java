package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.SplittableRandom;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("InfosetTable: tabla compacta de infosets")
class InfosetTableTest {

  @Test
  @DisplayName("conserva regrets y promedios de cada clave al crecer")
  void keepsEveryNodeWhileGrowing() {

    final var table = new InfosetTable(400_000);
    final var random = new SplittableRandom(7);
    final var expected = new HashMap<Long, Integer>();
    while (expected.size() < 300_000) {
      final long key = random.nextLong();
      final int actions = 1 + random.nextInt(8);
      if (expected.putIfAbsent(key, actions) != null) {
        continue;
      }
      final long slot = table.findOrCreate(key, actions);
      final var strategy = new double[actions];
      strategy[actions - 1] = 1;
      table.accumulate(slot, strategy, 3);
      table.addRegret(slot, actions - 1, 2.5);
    }

    assertThat(table.size()).isEqualTo(expected.size());
    expected.forEach((key, actions) -> {
      final var current = new double[actions];
      table.currentStrategy(table.find(key), current);
      assertThat(current[actions - 1]).isEqualTo(1.0);
      final var average = table.averageStrategy(key);
      assertThat(average).hasSize(actions);
      assertThat(average[actions - 1]).isEqualTo(1.0);
    });
    final int[] visited = {0};
    table.forEach((key, visits, average) -> {
      assertThat(visits).isEqualTo(1);
      visited[0]++;
    });
    assertThat(visited[0]).isEqualTo(expected.size());
  }

  @Test
  @DisplayName("al llegar al tope no crea nodos nuevos y conserva los existentes")
  void stopsAtTheCap() {

    final var table = new InfosetTable(2);
    final long first = table.findOrCreate(10, 3);
    table.findOrCreate(20, 3);

    assertThat(table.findOrCreate(30, 3)).isEqualTo(-1);
    assertThat(table.find(30)).isEqualTo(-1);
    assertThat(table.findOrCreate(10, 3)).isEqualTo(first);
    assertThat(table.averageStrategy(30)).isNull();
  }

  @Test
  @DisplayName("la limpieza borra solo lo no visitado y recicla su lugar sin mezclar datos")
  void evictionKeepsVisitedNodesAndRecyclesTheRest() {

    final var table = new InfosetTable(200_000);
    final var random = new SplittableRandom(11);
    final var kept = new HashMap<Long, Integer>();
    for (int round = 0; round < 4; round++) {
      while (!table.nearlyFull()) {
        final long key = random.nextLong();
        final int actions = 1 + random.nextInt(8);
        final long slot = table.findOrCreate(key, actions);
        final var current = new double[actions];
        table.currentStrategy(slot, current);
        assertThat(current[0]).isEqualTo(1.0 / actions);
        table.addRegret(slot, 0, 4);
        if (random.nextInt(8) == 0) {
          final var strategy = new double[actions];
          strategy[actions - 1] = 1;
          table.accumulate(slot, strategy, 2);
          kept.put(key, actions);
        }
      }

      assertThat(table.evictBelow(1)).isPositive();
      assertThat(table.size()).isEqualTo(kept.size());
      kept.forEach((key, actions) -> {
        final var average = table.averageStrategy(key);
        assertThat(average).hasSize(actions);
        assertThat(average[actions - 1]).isEqualTo(1.0);
        assertThat(table.regret(table.find(key), 0)).isEqualTo(4.0);
      });
    }
  }

}
