package com.villo.truco.infrastructure.persistence.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.cup.Cup;
import com.villo.truco.domain.model.league.League;
import com.villo.truco.domain.ports.CupQueryRepository;
import com.villo.truco.domain.ports.LeagueQueryRepository;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.Visibility;
import com.villo.truco.infrastructure.persistence.mappers.CupMapper;
import com.villo.truco.infrastructure.persistence.mappers.LeagueMapper;
import com.villo.truco.infrastructure.persistence.repositories.spring.SpringDataCupRepository;
import com.villo.truco.infrastructure.persistence.repositories.spring.SpringDataLeagueRepository;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Jugador que figura en dos torneos en progreso")
class PlayerInTwoTournamentsTest {

  @Autowired
  private SpringDataCupRepository springDataCupRepository;

  @Autowired
  private CupMapper cupMapper;

  @Autowired
  private CupQueryRepository cupQueryRepository;

  @Autowired
  private SpringDataLeagueRepository springDataLeagueRepository;

  @Autowired
  private LeagueMapper leagueMapper;

  @Autowired
  private LeagueQueryRepository leagueQueryRepository;

  private static Cup startedCup(final PlayerId player) {

    final var tournament = Cup.create(player, 4, SetsToPlay.of(3), Visibility.PRIVATE);
    for (int i = 1; i < 4; i++) {
      tournament.join(PlayerId.generate());
    }
    tournament.start(player);
    return tournament;
  }

  private static League startedLeague(final PlayerId player) {

    final var tournament = League.create(player, 3, SetsToPlay.of(3), Visibility.PRIVATE);
    for (int i = 1; i < 3; i++) {
      tournament.join(PlayerId.generate());
    }
    tournament.start(player);
    return tournament;
  }

  @Test
  @DisplayName("copa: entre una que ya perdió y otra que sigue jugando, devuelve la segunda")
  void cupStillToPlayWinsOverTheOther() {

    final var player = PlayerId.generate();
    final var done = startedCup(player);
    done.forfeitPlayer(player);
    final var current = startedCup(player);
    // La que ya no juega queda con la actividad más reciente: el orden no alcanza para elegir.
    this.springDataCupRepository.saveAndFlush(this.cupMapper.toEntity(current));
    this.springDataCupRepository.saveAndFlush(this.cupMapper.toEntity(done));

    assertThat(this.cupQueryRepository.findInProgressByPlayer(player)).map(Cup::getId)
        .contains(current.getId());
    assertThat(this.cupQueryRepository.findInProgressByPlayers(Set.of(player)).get(player)
        .getId()).isEqualTo(current.getId());
  }

  @Test
  @DisplayName("copa: si sólo figura en una que ya perdió, devuelve esa")
  void cupAlreadyDoneIsStillFound() {

    final var player = PlayerId.generate();
    final var done = startedCup(player);
    done.forfeitPlayer(player);
    this.springDataCupRepository.saveAndFlush(this.cupMapper.toEntity(done));

    assertThat(this.cupQueryRepository.findInProgressByPlayer(player)).map(Cup::getId)
        .contains(done.getId());
  }

  @Test
  @DisplayName("liga: entre una que ya terminó de jugar y otra que sigue jugando, devuelve la segunda")
  void leagueStillToPlayWinsOverTheOther() {

    final var player = PlayerId.generate();
    final var done = startedLeague(player);
    done.forfeitPlayer(player);
    final var current = startedLeague(player);
    // La que ya no juega queda con la actividad más reciente: el orden no alcanza para elegir.
    this.springDataLeagueRepository.saveAndFlush(this.leagueMapper.toEntity(current));
    this.springDataLeagueRepository.saveAndFlush(this.leagueMapper.toEntity(done));

    assertThat(this.leagueQueryRepository.findInProgressByPlayer(player)).map(League::getId)
        .contains(current.getId());
    assertThat(this.leagueQueryRepository.findInProgressByPlayers(Set.of(player)).get(player)
        .getId()).isEqualTo(current.getId());
  }

  @Test
  @DisplayName("liga: si sólo figura en una que ya terminó de jugar, devuelve esa")
  void leagueAlreadyDoneIsStillFound() {

    final var player = PlayerId.generate();
    final var done = startedLeague(player);
    done.forfeitPlayer(player);
    this.springDataLeagueRepository.saveAndFlush(this.leagueMapper.toEntity(done));

    assertThat(this.leagueQueryRepository.findInProgressByPlayer(player)).map(League::getId)
        .contains(done.getId());
  }

}
