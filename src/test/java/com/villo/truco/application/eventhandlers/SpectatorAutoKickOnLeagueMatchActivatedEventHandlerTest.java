package com.villo.truco.application.eventhandlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.villo.truco.application.usecases.commands.SpectatorCountChangedPublisher;
import com.villo.truco.application.usecases.commands.SpectatorshipLifecycleManager;
import com.villo.truco.domain.model.league.events.LeagueMatchActivatedEvent;
import com.villo.truco.domain.model.league.valueobjects.LeagueId;
import com.villo.truco.domain.model.spectator.Spectatorship;
import com.villo.truco.domain.ports.MatchQueryRepository;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.infrastructure.persistence.inmemory.InMemorySpectatorshipRepository;
import com.villo.truco.social.application.services.FriendAvailabilityChangeNotifier;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("SpectatorAutoKickOnLeagueMatchActivatedEventHandler")
class SpectatorAutoKickOnLeagueMatchActivatedEventHandlerTest {

  private final InMemorySpectatorshipRepository repository = new InMemorySpectatorshipRepository();
  private final PresenceNotifier presenceNotifier = mock(PresenceNotifier.class);

  private SpectatorAutoKickOnLeagueMatchActivatedEventHandler handler() {

    final var matchQueryRepository = mock(MatchQueryRepository.class);
    when(matchQueryRepository.findById(any())).thenReturn(Optional.empty());
    return new SpectatorAutoKickOnLeagueMatchActivatedEventHandler(
        new SpectatorshipLifecycleManager(this.repository,
            new SpectatorCountChangedPublisher(matchQueryRepository, this.repository, event -> {
            }), mock(FriendAvailabilityChangeNotifier.class), this.presenceNotifier));
  }

  private PlayerId spectatorOf(final MatchId matchId) {

    final var playerId = PlayerId.generate();
    final var spectatorship = Spectatorship.create(playerId);
    spectatorship.startWatching(matchId);
    this.repository.save(spectatorship);
    return playerId;
  }

  @Test
  @DisplayName("saca de espectador solo a los dos que van a jugar, no al resto de la liga")
  void stopsOnlyTheTwoPlayersOfTheActivatedMatch() {

    final var watched = MatchId.generate();
    final var playerOne = this.spectatorOf(watched);
    final var playerTwo = this.spectatorOf(watched);
    final var bystander = this.spectatorOf(watched);

    this.handler().handle(new LeagueMatchActivatedEvent(LeagueId.generate(),
        List.of(playerOne, playerTwo, bystander), MatchId.generate(), playerOne, playerTwo));

    assertThat(this.repository.findActiveSpectatorIdsByMatchId(watched)).containsExactly(bystander);
    verify(this.presenceNotifier).notifyPlayers(List.of(playerOne));
    verify(this.presenceNotifier).notifyPlayers(List.of(playerTwo));
  }

}
