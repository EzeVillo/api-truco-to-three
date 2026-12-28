package com.villo.truco.domain.model.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.match.valueobjects.MatchRules;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import org.junit.jupiter.api.Test;

class MatchProgressionServiceTest {

  @Test
  void shouldOnlyUpdateScoreWhenSetIsNotOver() {

    final var playerOne = PlayerId.generate();
    final var playerTwo = PlayerId.generate();

    final var result = MatchProgressionService.applyPoints(1, 0, 0, 0, playerOne, playerTwo,
        MatchRules.fromSetsToPlay(SetsToPlay.of(3), true), playerOne, 1);

    assertThat(result.scorePlayerOne()).isEqualTo(2);
    assertThat(result.scorePlayerTwo()).isEqualTo(0);
    assertThat(result.setsWonPlayerOne()).isEqualTo(0);
    assertThat(result.setsWonPlayerTwo()).isEqualTo(0);
    assertThat(result.setOver()).isFalse();
    assertThat(result.matchFinished()).isFalse();
    assertThat(result.setWinner()).isNull();
  }

  @Test
  void shouldResolveSetWhenPlayerReachesThreePoints() {

    final var playerOne = PlayerId.generate();
    final var playerTwo = PlayerId.generate();

    final var result = MatchProgressionService.applyPoints(2, 1, 0, 0, playerOne, playerTwo,
        MatchRules.fromSetsToPlay(SetsToPlay.of(3), true), playerOne, 1);

    assertThat(result.scorePlayerOne()).isEqualTo(3);
    assertThat(result.scorePlayerTwo()).isEqualTo(1);
    assertThat(result.setsWonPlayerOne()).isEqualTo(1);
    assertThat(result.setsWonPlayerTwo()).isEqualTo(0);
    assertThat(result.setOver()).isTrue();
    assertThat(result.matchFinished()).isFalse();
    assertThat(result.setWinner()).isEqualTo(playerOne);
  }

  @Test
  void shouldResolveSetToOpponentWhenScoreExceedsThree() {

    final var playerOne = PlayerId.generate();
    final var playerTwo = PlayerId.generate();

    final var result = MatchProgressionService.applyPoints(2, 2, 0, 0, playerOne, playerTwo,
        MatchRules.fromSetsToPlay(SetsToPlay.of(3), true), playerOne, 2);

    assertThat(result.scorePlayerOne()).isEqualTo(4);
    assertThat(result.scorePlayerTwo()).isEqualTo(2);
    assertThat(result.setsWonPlayerOne()).isEqualTo(0);
    assertThat(result.setsWonPlayerTwo()).isEqualTo(1);
    assertThat(result.setOver()).isTrue();
    assertThat(result.matchFinished()).isFalse();
    assertThat(result.setWinner()).isEqualTo(playerTwo);
  }

  @Test
  void shouldMarkMatchFinishedWhenSetsToWinReached() {

    final var playerOne = PlayerId.generate();
    final var playerTwo = PlayerId.generate();

    final var result = MatchProgressionService.applyPoints(2, 0, 1, 0, playerOne, playerTwo,
        MatchRules.fromSetsToPlay(SetsToPlay.of(3), true), playerOne, 1);

    assertThat(result.scorePlayerOne()).isEqualTo(3);
    assertThat(result.scorePlayerTwo()).isEqualTo(0);
    assertThat(result.setsWonPlayerOne()).isEqualTo(2);
    assertThat(result.setsWonPlayerTwo()).isEqualTo(0);
    assertThat(result.setOver()).isTrue();
    assertThat(result.matchFinished()).isTrue();
    assertThat(result.setWinner()).isEqualTo(playerOne);
  }

}
