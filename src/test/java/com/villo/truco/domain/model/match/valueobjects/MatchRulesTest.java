package com.villo.truco.domain.model.match.valueobjects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.villo.truco.domain.model.match.exceptions.InvalidMatchRulesException;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MatchRulesTest {

  @Test
  @DisplayName("falla si setsToWin es menor o igual a cero")
  void failsWhenSetsToWinIsNotPositive() {

    assertThatThrownBy(() -> new MatchRules(0, true)).isInstanceOf(InvalidMatchRulesException.class)
        .hasMessage("setsToWin must be greater than zero");
  }

  @Test
  @DisplayName("fromSetsToPlay convierte 1, 3 y 5 al setsToWin esperado")
  void fromSetsToPlayConvertsToExpectedSetsToWin() {

    assertThat(MatchRules.fromSetsToPlay(SetsToPlay.of(1), true).setsToWin()).isEqualTo(1);
    assertThat(MatchRules.fromSetsToPlay(SetsToPlay.of(3), true).setsToWin()).isEqualTo(2);
    assertThat(MatchRules.fromSetsToPlay(SetsToPlay.of(5), true).setsToWin()).isEqualTo(3);
  }

  @Test
  @DisplayName("SetsToPlay falla para valores fuera de 1, 3 o 5")
  void setsToPlayFailsForInvalidValues() {

    assertThatThrownBy(() -> SetsToPlay.of(2)).isInstanceOf(Exception.class);
  }

}
