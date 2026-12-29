package com.villo.truco.infrastructure.persistence.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.cup.valueobjects.CupId;
import com.villo.truco.domain.model.league.valueobjects.LeagueId;
import com.villo.truco.domain.ports.CupQueryRepository;
import com.villo.truco.domain.ports.LeagueQueryRepository;
import com.villo.truco.infrastructure.persistence.entities.CupBoutJpaEntity;
import com.villo.truco.infrastructure.persistence.entities.CupJpaEntity;
import com.villo.truco.infrastructure.persistence.entities.CupParticipantJpaEntity;
import com.villo.truco.infrastructure.persistence.entities.LeagueFixtureJpaEntity;
import com.villo.truco.infrastructure.persistence.entities.LeagueJpaEntity;
import com.villo.truco.infrastructure.persistence.entities.LeagueParticipantJpaEntity;
import com.villo.truco.infrastructure.persistence.repositories.spring.SpringDataCupRepository;
import com.villo.truco.infrastructure.persistence.repositories.spring.SpringDataLeagueRepository;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Orden de cruces y fechas al leer un torneo")
class TournamentOrderTest {

  @Autowired
  private SpringDataCupRepository springDataCupRepository;

  @Autowired
  private CupQueryRepository cupQueryRepository;

  @Autowired
  private SpringDataLeagueRepository springDataLeagueRepository;

  @Autowired
  private LeagueQueryRepository leagueQueryRepository;

  private static CupBoutJpaEntity bout(final CupJpaEntity cup, final int round,
      final int position) {

    final var bout = new CupBoutJpaEntity();
    bout.setId(UUID.randomUUID());
    bout.setCup(cup);
    bout.setRoundNumber(round);
    bout.setBracketPosition(position);
    bout.setStatus("AWAITING");
    return bout;
  }

  private static LeagueFixtureJpaEntity fixture(final LeagueJpaEntity league, final int matchday) {

    final var fixture = new LeagueFixtureJpaEntity();
    fixture.setId(UUID.randomUUID());
    fixture.setLeague(league);
    fixture.setMatchdayNumber(matchday);
    fixture.setPlayerOne(UUID.randomUUID());
    fixture.setPlayerTwo(UUID.randomUUID());
    fixture.setStatus("SCHEDULED");
    return fixture;
  }

  @Test
  @DisplayName("la copa devuelve las rondas y sus cruces en el orden del cuadro")
  void cupRoundsFollowTheBracket() {

    final var cup = new CupJpaEntity();
    cup.setId(UUID.randomUUID());
    cup.setNumberOfPlayers(4);
    cup.setSetsToPlay(3);
    cup.setJoinCode("ORDCUP");
    cup.setVisibility("PRIVATE");
    cup.setStatus("IN_PROGRESS");
    cup.addParticipant(new CupParticipantJpaEntity(cup, UUID.randomUUID(), 0));
    cup.addBout(bout(cup, 2, 0));
    cup.addBout(bout(cup, 1, 1));
    cup.addBout(bout(cup, 1, 0));
    this.springDataCupRepository.saveAndFlush(cup);

    final var rounds = this.cupQueryRepository.findById(new CupId(cup.getId())).orElseThrow()
        .getRounds();

    assertThat(rounds).extracting(round -> round.roundNumber()).containsExactly(1, 2);
    assertThat(rounds.getFirst().bouts()).extracting(bout -> bout.bracketPosition())
        .containsExactly(0, 1);
  }

  @Test
  @DisplayName("la liga devuelve las fechas en orden")
  void leagueMatchdaysAreSorted() {

    final var league = new LeagueJpaEntity();
    league.setId(UUID.randomUUID());
    league.setNumberOfPlayers(3);
    league.setSetsToPlay(3);
    league.setJoinCode("ORDLEA");
    league.setVisibility("PRIVATE");
    league.setStatus("IN_PROGRESS");
    league.addParticipant(new LeagueParticipantJpaEntity(league, UUID.randomUUID(), 0));
    league.addFixture(fixture(league, 3));
    league.addFixture(fixture(league, 1));
    league.addFixture(fixture(league, 2));
    this.springDataLeagueRepository.saveAndFlush(league);

    assertThat(this.leagueQueryRepository.findById(new LeagueId(league.getId())).orElseThrow()
        .getMatchdays()).extracting(matchday -> matchday.matchdayNumber()).containsExactly(1, 2, 3);
  }

}
