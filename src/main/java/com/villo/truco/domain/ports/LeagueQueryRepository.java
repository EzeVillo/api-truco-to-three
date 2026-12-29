package com.villo.truco.domain.ports;

import com.villo.truco.domain.model.league.League;
import com.villo.truco.domain.model.league.valueobjects.LeagueId;
import com.villo.truco.domain.shared.pagination.CursorPageQuery;
import com.villo.truco.domain.shared.pagination.CursorPageResult;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface LeagueQueryRepository {

  Optional<League> findById(LeagueId leagueId);

  Optional<League> findByMatchId(MatchId matchId);

  /**
   * Un jugador puede figurar en más de una liga en progreso: quien ya jugó todas sus fechas sigue
   * figurando hasta que termina, y mientras tanto puede jugar otra. Devuelve la que todavía tiene
   * partidas suyas por jugar o, si no hay ninguna, la de actividad más reciente.
   */
  Optional<League> findInProgressByPlayer(PlayerId playerId);

  Optional<League> findWaitingByPlayer(PlayerId playerId);

  /**
   * Igual que {@link #findInProgressByPlayer}, para varios jugadores a la vez.
   */
  Map<PlayerId, League> findInProgressByPlayers(Set<PlayerId> playerIds);

  Set<PlayerId> findPlayersWaitingInLeague(Set<PlayerId> playerIds);

  List<LeagueId> findIdleLeagueIds(Instant idleSince);

  List<League> findPublicWaiting();

  CursorPageResult<League> findPublicWaiting(CursorPageQuery pageQuery);

}
