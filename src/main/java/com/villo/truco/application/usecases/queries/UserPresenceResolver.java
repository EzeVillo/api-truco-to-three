package com.villo.truco.application.usecases.queries;

import com.villo.truco.application.dto.ActiveCupRefDTO;
import com.villo.truco.application.dto.ActiveLeagueRefDTO;
import com.villo.truco.application.dto.ActiveMatchRefDTO;
import com.villo.truco.application.dto.ActiveOwnedBotMatchRefDTO;
import com.villo.truco.application.dto.ActiveQuickMatchRefDTO;
import com.villo.truco.application.dto.ActiveRematchRefDTO;
import com.villo.truco.application.dto.ActiveSpectatingRefDTO;
import com.villo.truco.application.dto.UserPresenceDTO;
import com.villo.truco.domain.model.cup.valueobjects.CupStatus;
import com.villo.truco.domain.model.league.valueobjects.LeagueStatus;
import com.villo.truco.domain.ports.BotVsBotMatchRegistry;
import com.villo.truco.domain.ports.CupQueryRepository;
import com.villo.truco.domain.ports.LeagueQueryRepository;
import com.villo.truco.domain.ports.MatchQueryRepository;
import com.villo.truco.domain.ports.QuickMatchQueuePort;
import com.villo.truco.domain.ports.RematchSessionRepository;
import com.villo.truco.domain.ports.SpectatorshipRepository;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Objects;

/**
 * Resuelve el estado de presencia/ocupacion agregado de un jugador a partir de lecturas sobre los
 * repositorios de consulta. Unica fuente de verdad del shape de presencia: la usan tanto la
 * consulta pull (008, {@link GetUserPresenceQueryHandler}) como el push en tiempo real (009).
 *
 * <p>Operacion estrictamente de solo lectura: no modifica estado ni reinicia temporizadores.
 */
public final class UserPresenceResolver {

  private final MatchQueryRepository matchQueryRepository;
  private final LeagueQueryRepository leagueQueryRepository;
  private final CupQueryRepository cupQueryRepository;
  private final RematchSessionRepository rematchSessionRepository;
  private final QuickMatchQueuePort quickMatchQueuePort;
  private final SpectatorshipRepository spectatorshipRepository;
  private final BotVsBotMatchRegistry botVsBotMatchRegistry;

  public UserPresenceResolver(final MatchQueryRepository matchQueryRepository,
      final LeagueQueryRepository leagueQueryRepository,
      final CupQueryRepository cupQueryRepository,
      final RematchSessionRepository rematchSessionRepository,
      final QuickMatchQueuePort quickMatchQueuePort,
      final SpectatorshipRepository spectatorshipRepository,
      final BotVsBotMatchRegistry botVsBotMatchRegistry) {

    this.matchQueryRepository = Objects.requireNonNull(matchQueryRepository);
    this.leagueQueryRepository = Objects.requireNonNull(leagueQueryRepository);
    this.cupQueryRepository = Objects.requireNonNull(cupQueryRepository);
    this.rematchSessionRepository = Objects.requireNonNull(rematchSessionRepository);
    this.quickMatchQueuePort = Objects.requireNonNull(quickMatchQueuePort);
    this.spectatorshipRepository = Objects.requireNonNull(spectatorshipRepository);
    this.botVsBotMatchRegistry = Objects.requireNonNull(botVsBotMatchRegistry);
  }

  public UserPresenceDTO resolve(final PlayerId player) {

    Objects.requireNonNull(player);

    final var matchRef = resolveMatch(player);
    final var currentMatchId = matchRef != null ? matchRef.id() : null;
    final var leagueRef = resolveLeague(player, currentMatchId);
    final var cupRef = resolveCup(player, currentMatchId);
    final var rematchRef = resolveRematch(player);
    final var quickMatchRef = resolveQuickMatch(player);
    final var spectatingRef = resolveSpectating(player);
    final var ownedBotMatchRef = resolveOwnedBotMatch(player);

    return UserPresenceDTO.of(matchRef, leagueRef, cupRef, rematchRef, quickMatchRef, spectatingRef,
        ownedBotMatchRef);
  }

  private ActiveOwnedBotMatchRefDTO resolveOwnedBotMatch(final PlayerId player) {

    return this.botVsBotMatchRegistry.findActiveOwnedMatchId(player)
        .flatMap(this.matchQueryRepository::findById).map(
            match -> new ActiveOwnedBotMatchRefDTO(match.getId().value().toString(),
                match.getStatus().name())).orElse(null);
  }

  private ActiveMatchRefDTO resolveMatch(final PlayerId player) {

    return this.matchQueryRepository.findUnfinishedByPlayer(player).map(
            match -> new ActiveMatchRefDTO(match.getId().value().toString(), match.getStatus().name()))
        .orElse(null);
  }

  private ActiveLeagueRefDTO resolveLeague(final PlayerId player, final String currentMatchId) {

    // Una liga en la que ya no le queda nada por jugar no puede tapar a la que está esperando.
    final var inProgress = this.leagueQueryRepository.findInProgressByPlayer(player);
    final var league = inProgress.filter(candidate -> candidate.hasPlayerPendingFixtures(player))
        .or(() -> this.leagueQueryRepository.findWaitingByPlayer(player)).or(() -> inProgress)
        .orElse(null);

    if (league == null) {
      return null;
    }

    final var tournamentMatchId =
        league.getStatus() == LeagueStatus.IN_PROGRESS ? currentMatchId : null;
    return new ActiveLeagueRefDTO(league.getId().value().toString(), league.getStatus().name(),
        tournamentMatchId);
  }

  private ActiveCupRefDTO resolveCup(final PlayerId player, final String currentMatchId) {

    // Una copa en la que ya no le queda nada por jugar no puede tapar a la que está esperando.
    final var inProgress = this.cupQueryRepository.findInProgressByPlayer(player);
    final var cup = inProgress.filter(candidate -> candidate.isPlayerStillCompeting(player))
        .or(() -> this.cupQueryRepository.findWaitingByPlayer(player)).or(() -> inProgress)
        .orElse(null);

    if (cup == null) {
      return null;
    }

    final var tournamentMatchId = cup.getStatus() == CupStatus.IN_PROGRESS ? currentMatchId : null;
    return new ActiveCupRefDTO(cup.getId().value().toString(), cup.getStatus().name(),
        tournamentMatchId);
  }

  private ActiveRematchRefDTO resolveRematch(final PlayerId player) {

    return this.rematchSessionRepository.findOpenByPlayer(player).map(
        session -> new ActiveRematchRefDTO(session.getId().value().toString(),
            session.getOriginMatchId().value().toString())).orElse(null);
  }

  private ActiveQuickMatchRefDTO resolveQuickMatch(final PlayerId player) {

    return this.quickMatchQueuePort.findByPlayer(player)
        .map(ticket -> new ActiveQuickMatchRefDTO("SEARCHING", ticket.enqueuedAt())).orElse(null);
  }

  private ActiveSpectatingRefDTO resolveSpectating(final PlayerId player) {

    return this.spectatorshipRepository.findBySpectatorId(player).filter(s -> s.isActive())
        .map(s -> new ActiveSpectatingRefDTO(s.getActiveMatchId().get().value().toString()))
        .orElse(null);
  }

}
