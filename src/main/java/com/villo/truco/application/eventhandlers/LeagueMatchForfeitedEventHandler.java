package com.villo.truco.application.eventhandlers;

import com.villo.truco.application.commands.AdvanceLeagueCommand;
import com.villo.truco.application.commands.ForfeitLeagueCommand;
import com.villo.truco.application.events.MatchForfeited;
import com.villo.truco.application.ports.in.AdvanceLeagueUseCase;
import com.villo.truco.application.ports.in.ForfeitLeagueUseCase;
import com.villo.truco.application.ports.out.ApplicationEventHandler;
import com.villo.truco.domain.ports.LeagueQueryRepository;
import java.util.Objects;

/**
 * Quien no confirma una partida pierde también las que le quedan en la liga; a quien se le vence un
 * turno ya jugando pierde sólo esa, igual que si la abandonara.
 */
public final class LeagueMatchForfeitedEventHandler implements
    ApplicationEventHandler<MatchForfeited> {

  private final LeagueQueryRepository leagueQueryRepository;
  private final ForfeitLeagueUseCase forfeitLeagueUseCase;
  private final AdvanceLeagueUseCase advanceLeagueUseCase;

  public LeagueMatchForfeitedEventHandler(final LeagueQueryRepository leagueQueryRepository,
      final ForfeitLeagueUseCase forfeitLeagueUseCase,
      final AdvanceLeagueUseCase advanceLeagueUseCase) {

    this.leagueQueryRepository = Objects.requireNonNull(leagueQueryRepository);
    this.forfeitLeagueUseCase = Objects.requireNonNull(forfeitLeagueUseCase);
    this.advanceLeagueUseCase = Objects.requireNonNull(advanceLeagueUseCase);
  }

  @Override
  public Class<MatchForfeited> eventType() {

    return MatchForfeited.class;
  }

  @Override
  public void handle(final MatchForfeited event) {

    this.leagueQueryRepository.findByMatchId(event.matchId()).ifPresent(league -> {
      if (event.beforeStart()) {
        this.forfeitLeagueUseCase.handle(
            new ForfeitLeagueCommand(league.getId(), event.loserId()));
      } else {
        this.advanceLeagueUseCase.handle(
            new AdvanceLeagueCommand(league.getId(), event.matchId(), event.winnerId()));
      }
    });
  }

}
