package com.villo.truco.application.usecases.queries;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.villo.truco.application.dto.CupParticipantDTO;
import com.villo.truco.application.queries.GetCupStateQuery;
import com.villo.truco.application.usecases.commands.CupResolver;
import com.villo.truco.domain.model.cup.Cup;
import com.villo.truco.domain.model.cup.exceptions.PlayerNotInCupException;
import com.villo.truco.domain.model.cup.valueobjects.CupId;
import com.villo.truco.domain.ports.CupQueryRepository;
import com.villo.truco.domain.shared.pagination.CursorPageQuery;
import com.villo.truco.domain.shared.pagination.CursorPageResult;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.Visibility;
import com.villo.truco.support.TestPublicActorResolver;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("GetCupStateQueryHandler")
class GetCupStateQueryHandlerTest {

  @Test
  @DisplayName("devuelve estado cuando el jugador pertenece a la copa")
  void returnsStateWhenPlayerBelongs() {

    final var player = PlayerId.generate();
    final var p2 = PlayerId.generate();
    final var p3 = PlayerId.generate();
    final var p4 = PlayerId.generate();
    final var cup = Cup.create(player, 4, SetsToPlay.of(3), Visibility.PRIVATE);
    cup.join(p2);
    cup.join(p3);
    cup.join(p4);

    final var handler = new GetCupStateQueryHandler(new CupResolver(new CupQueryRepository() {
      @Override
      public Optional<Cup> findById(CupId cupId) {

        return java.util.Optional.of(cup);
      }

      @Override
      public Optional<Cup> findByMatchId(MatchId matchId) {

        return Optional.empty();
      }

      @Override
      public Optional<Cup> findInProgressByPlayer(PlayerId playerId) {

        return Optional.empty();
      }

      @Override
      public Optional<Cup> findWaitingByPlayer(PlayerId playerId) {

        return Optional.empty();
      }

      @Override
      public List<CupId> findIdleCupIds(java.time.Instant idleSince) {

        return List.of();
      }

      private List<Cup> findPublicWaiting() {

        return List.of();
      }

      @Override
      public CursorPageResult<Cup> findPublicWaiting(final CursorPageQuery pageQuery) {

        return new CursorPageResult<>(findPublicWaiting(), null);
      }

      @Override
      public Map<PlayerId, Cup> findInProgressByPlayers(final Set<PlayerId> playerIds) {

        return Map.of();
      }

      @Override
      public Set<PlayerId> findPlayersWaitingInCup(final Set<PlayerId> playerIds) {

        return Set.of();
      }
    }), TestPublicActorResolver.guestStyle(), 600_000L);

    final var state = handler.handle(new GetCupStateQuery(cup.getId(), player));

    assertThat(state.cupId()).isEqualTo(cup.getId().value().toString());
    assertThat(state.status()).isEqualTo(cup.getStatus().name());
  }

  @Test
  @DisplayName("lanza PlayerNotInCupException si el solicitante no pertenece")
  void throwsWhenPlayerNotInCup() {

    final var owner = PlayerId.generate();
    final var stranger = PlayerId.generate();
    final var cup = Cup.create(owner, 4, SetsToPlay.of(3), Visibility.PRIVATE);

    final var handler = new GetCupStateQueryHandler(new CupResolver(new CupQueryRepository() {
      @Override
      public Optional<Cup> findById(CupId cupId) {

        return Optional.of(cup);
      }

      @Override
      public Optional<Cup> findByMatchId(MatchId matchId) {

        return Optional.empty();
      }

      @Override
      public Optional<Cup> findInProgressByPlayer(PlayerId playerId) {

        return Optional.empty();
      }

      @Override
      public Optional<Cup> findWaitingByPlayer(PlayerId playerId) {

        return Optional.empty();
      }

      @Override
      public List<CupId> findIdleCupIds(Instant idleSince) {

        return List.of();
      }

      private List<Cup> findPublicWaiting() {

        return List.of();
      }

      @Override
      public CursorPageResult<Cup> findPublicWaiting(final CursorPageQuery pageQuery) {

        return new CursorPageResult<>(findPublicWaiting(), null);
      }

      @Override
      public Map<PlayerId, Cup> findInProgressByPlayers(final Set<PlayerId> playerIds) {

        return Map.of();
      }

      @Override
      public Set<PlayerId> findPlayersWaitingInCup(final Set<PlayerId> playerIds) {

        return Set.of();
      }
    }), TestPublicActorResolver.guestStyle(), 600_000L);

    assertThatThrownBy(
        () -> handler.handle(new GetCupStateQuery(cup.getId(), stranger))).isInstanceOf(
        PlayerNotInCupException.class);
  }

  @Test
  @DisplayName("la sala dice quien creo la copa, quienes estan y cuantos faltan")
  void exposesWaitingRoom() {

    final var owner = PlayerId.generate();
    final var guest = PlayerId.generate();
    final var cup = Cup.create(owner, 4, SetsToPlay.of(3), Visibility.PRIVATE);
    cup.join(guest);

    final var state = handlerFor(cup).handle(new GetCupStateQuery(cup.getId(), guest));

    assertThat(state.totalSlots()).isEqualTo(4);
    assertThat(state.occupiedSlots()).isEqualTo(2);
    assertThat(state.canStart()).isFalse();
    assertThat(state.participants()).extracting(CupParticipantDTO::creator)
        .containsExactly(true, false);
    assertThat(state.host()).isEqualTo(state.participants().getFirst().player());
    assertThat(state.rounds()).isEmpty();
  }

  @Test
  @DisplayName("con el cupo completo solo el creador puede iniciarla")
  void onlyCreatorCanStart() {

    final var owner = PlayerId.generate();
    final var guest = PlayerId.generate();
    final var cup = Cup.create(owner, 4, SetsToPlay.of(3), Visibility.PRIVATE);

    assertThat(handlerFor(cup).handle(new GetCupStateQuery(cup.getId(), owner)).canStart())
        .isFalse();

    cup.join(guest);
    cup.join(PlayerId.generate());
    cup.join(PlayerId.generate());

    assertThat(handlerFor(cup).handle(new GetCupStateQuery(cup.getId(), owner)).canStart())
        .isTrue();
    assertThat(handlerFor(cup).handle(new GetCupStateQuery(cup.getId(), guest)).canStart())
        .isFalse();

    cup.start(owner);

    assertThat(handlerFor(cup).handle(new GetCupStateQuery(cup.getId(), owner)).canStart())
        .isFalse();
  }

  private static GetCupStateQueryHandler handlerFor(final Cup cup) {

    final var repository = mock(CupQueryRepository.class);
    when(repository.findById(cup.getId())).thenReturn(Optional.of(cup));
    return new GetCupStateQueryHandler(new CupResolver(repository),
        TestPublicActorResolver.guestStyle(), 600_000L);
  }

}
