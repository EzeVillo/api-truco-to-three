package com.villo.truco.application.eventhandlers;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.match.events.ActionDeadlineClearedEvent;
import com.villo.truco.domain.model.match.events.ActionDeadlineSetEvent;
import com.villo.truco.domain.model.match.events.CardPlayedEvent;
import com.villo.truco.domain.model.match.events.EnvidoResolvedEvent;
import com.villo.truco.domain.model.match.events.HandResolvedEvent;
import com.villo.truco.domain.model.match.events.MatchAbandonedEvent;
import com.villo.truco.domain.model.match.events.MatchFinishedEvent;
import com.villo.truco.domain.model.match.events.MatchForfeitedEvent;
import com.villo.truco.domain.model.match.events.PlayerJoinedEvent;
import com.villo.truco.domain.model.match.events.TurnChangedEvent;
import com.villo.truco.domain.model.match.valueobjects.EnvidoResponse;
import com.villo.truco.domain.model.match.valueobjects.PlayerSeat;
import com.villo.truco.domain.shared.cards.valueobjects.Card;
import com.villo.truco.domain.shared.cards.valueobjects.Suit;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("MatchEventMapper")
class MatchEventMapperTest {

  private final MatchEventMapper mapper = new MatchEventMapper(30_000L);

  @Test
  @DisplayName("TurnChangedEvent → payload con seat")
  void turnChangedMapsToSeat() {

    final var payload = mapper.map(new TurnChangedEvent(PlayerSeat.PLAYER_TWO));

    assertThat(payload).containsEntry("seat", "PLAYER_TWO");
  }

  @Test
  @DisplayName("CardPlayedEvent → payload con seat y card")
  void cardPlayedMapsSeatAndCard() {

    final var card = Card.of(Suit.ESPADA, 1);
    final var payload = mapper.map(new CardPlayedEvent(PlayerSeat.PLAYER_ONE, card));

    assertThat(payload).containsEntry("seat", "PLAYER_ONE");
    @SuppressWarnings("unchecked") final var cardMap = (java.util.Map<String, Object>) payload.get(
        "card");
    assertThat(cardMap).containsEntry("suit", "ESPADA").containsEntry("number", 1);
  }

  @Test
  @DisplayName("HandResolvedEvent con carta rival nula a payload serializable")
  void handResolvedMapsNullCard() {

    final var card = Card.of(Suit.ESPADA, 1);
    final var payload = mapper.map(new HandResolvedEvent(card, null, PlayerSeat.PLAYER_ONE));

    assertThat(payload).containsEntry("winnerSeat", "PLAYER_ONE");
    @SuppressWarnings("unchecked") final var cardMap = (java.util.Map<String, Object>) payload.get(
        "cardPlayerOne");
    assertThat(cardMap).containsEntry("suit", "ESPADA").containsEntry("number", 1);
    assertThat(payload).containsEntry("cardPlayerTwo", null);
  }

  @Test
  @DisplayName("MatchFinishedEvent → payload con winnerSeat y juegos")
  void matchFinishedMapsCorrectly() {

    final var matchId = MatchId.generate();
    final var p1 = PlayerId.generate();
    final var p2 = PlayerId.generate();
    final var payload = mapper.map(
        new MatchFinishedEvent(matchId, p1, p2, PlayerSeat.PLAYER_ONE, 3, 1));

    assertThat(payload).containsEntry("winnerSeat", "PLAYER_ONE")
        .containsEntry("setsWonPlayerOne", 3).containsEntry("setsWonPlayerTwo", 1);
  }

  @Test
  @DisplayName("MatchAbandonedEvent - payload con winnerSeat, abandonerSeat y juegos")
  void matchAbandonedMapsCorrectly() {

    final var matchId = MatchId.generate();
    final var p1 = PlayerId.generate();
    final var p2 = PlayerId.generate();
    final var payload = mapper.map(
        new MatchAbandonedEvent(matchId, p1, p2, PlayerSeat.PLAYER_TWO, PlayerSeat.PLAYER_ONE, 0,
            3));

    assertThat(payload).containsEntry("winnerSeat", "PLAYER_TWO")
        .containsEntry("abandonerSeat", "PLAYER_ONE").containsEntry("setsWonPlayerOne", 0)
        .containsEntry("setsWonPlayerTwo", 3);
  }

  @Test
  @DisplayName("MatchForfeitedEvent - payload con winnerSeat y loserSeat")
  void matchForfeitedMapsCorrectly() {

    final var matchId = MatchId.generate();
    final var p1 = PlayerId.generate();
    final var p2 = PlayerId.generate();
    final var payload = mapper.map(
        new MatchForfeitedEvent(matchId, p1, p2, PlayerSeat.PLAYER_ONE, 3, 1, false));

    assertThat(payload).containsEntry("winnerSeat", "PLAYER_ONE")
        .containsEntry("loserSeat", "PLAYER_TWO").containsEntry("setsWonPlayerOne", 3)
        .containsEntry("setsWonPlayerTwo", 1);
  }

  @Test
  @DisplayName("EnvidoResolvedEvent mano gana → pointsPie ausente del payload")
  void envidoResolvedManoWonHidesPointsPie() {

    final var payload = mapper.map(
        new EnvidoResolvedEvent(EnvidoResponse.QUIERO, PlayerSeat.PLAYER_ONE, 33, 20, true));

    assertThat(payload).containsEntry("pointsMano", 33).doesNotContainKey("pointsPie");
  }

  @Test
  @DisplayName("EnvidoResolvedEvent pie gana → ambos puntos en payload")
  void envidoResolvedPieWonExposesBothPoints() {

    final var payload = mapper.map(
        new EnvidoResolvedEvent(EnvidoResponse.QUIERO, PlayerSeat.PLAYER_TWO, 20, 33, false));

    assertThat(payload).containsEntry("pointsMano", 20).containsEntry("pointsPie", 33);
  }

  @Test
  @DisplayName("EnvidoResolvedEvent NO_QUIERO → sin pointsMano ni pointsPie")
  void envidoResolvedNoQuieroHidesBothPoints() {

    final var payload = mapper.map(
        new EnvidoResolvedEvent(EnvidoResponse.NO_QUIERO, PlayerSeat.PLAYER_ONE, null, null,
            false));

    assertThat(payload).doesNotContainKey("pointsMano").doesNotContainKey("pointsPie");
  }

  @Test
  @DisplayName("ActionDeadlineSetEvent → payload con seat, actionDeadline (ancla + duración) y turnDurationMillis")
  void actionDeadlineSetMapsProjection() {

    final var matchId = MatchId.generate();
    final var p1 = PlayerId.generate();
    final var p2 = PlayerId.generate();
    final var event = new ActionDeadlineSetEvent(matchId, p1, p2, PlayerSeat.PLAYER_ONE);

    final var payload = mapper.map(event);

    assertThat(payload).containsEntry("seat", "PLAYER_ONE")
        .containsEntry("turnDurationMillis", 30_000L)
        .containsEntry("actionDeadline", event.getTimestamp() + 30_000L);
  }

  @Test
  @DisplayName("ActionDeadlineClearedEvent → payload vacío")
  void actionDeadlineClearedMapsToEmptyPayload() {

    final var matchId = MatchId.generate();
    final var p1 = PlayerId.generate();
    final var p2 = PlayerId.generate();

    final var payload = mapper.map(new ActionDeadlineClearedEvent(matchId, p1, p2));

    assertThat(payload).isEmpty();
  }

  @Test
  @DisplayName("PlayerJoinedEvent → payload vacío")
  void playerJoinedMapsToEmptyPayload() {

    final var matchId = MatchId.generate();
    final var p1 = PlayerId.generate();
    final var p2 = PlayerId.generate();
    final var payload = mapper.map(new PlayerJoinedEvent(matchId, p1, p2));

    assertThat(payload).isEmpty();
  }

}
