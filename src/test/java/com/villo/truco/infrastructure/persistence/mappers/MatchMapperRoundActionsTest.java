package com.villo.truco.infrastructure.persistence.mappers;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.villo.truco.domain.model.match.Match;
import com.villo.truco.domain.model.match.valueobjects.EnvidoCall;
import com.villo.truco.domain.model.match.valueobjects.MatchRules;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.infrastructure.persistence.entities.RoundData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("La historia de la ronda se guarda y se recupera")
class MatchMapperRoundActionsTest {

  private final MatchMapper mapper = new MatchMapper();
  private final ObjectMapper json = new ObjectMapper();

  private static Match matchWithEnvidoAccepted() {

    final var one = PlayerId.generate();
    final var two = PlayerId.generate();
    final var match = Match.createReady(one, two,
        MatchRules.fromSetsToPlay(SetsToPlay.of(5), true));
    match.startMatch(one);
    match.startMatch(two);
    final var mano = match.getCurrentTurn();
    match.playCard(mano, match.getCardsOf(mano).getFirst());
    final var pie = match.getCurrentTurn();
    match.callEnvido(pie, EnvidoCall.ENVIDO);
    match.acceptEnvido(mano);
    return match;
  }

  @Test
  @DisplayName("ida y vuelta por JSON")
  void roundTrip() throws Exception {

    final var match = matchWithEnvidoAccepted();
    final var entity = this.mapper.toEntity(match);
    entity.setCurrentRound(
        this.json.readValue(this.json.writeValueAsString(entity.getCurrentRound()),
            RoundData.class));

    final var history = match.getRoundHistoryFor(match.getPlayerOne()).orElseThrow();
    assertThat(history.actions()).hasSize(3);
    assertThat(this.mapper.toDomain(entity).getRoundHistoryFor(match.getPlayerOne())
        .orElseThrow()).usingRecursiveComparison().ignoringCollectionOrderInFields("dealtCards")
        .isEqualTo(history);
  }

  @Test
  @DisplayName("una ronda guardada por la versión anterior se lee con la historia vacía")
  void roundSavedWithoutActions() throws Exception {

    final var match = matchWithEnvidoAccepted();
    final var entity = this.mapper.toEntity(match);
    final ObjectNode old = this.json.valueToTree(entity.getCurrentRound());
    old.remove("actions");
    entity.setCurrentRound(this.json.treeToValue(old, RoundData.class));

    assertThat(this.mapper.toDomain(entity).getRoundHistoryFor(match.getPlayerOne())
        .orElseThrow().actions()).isEmpty();
  }

}
