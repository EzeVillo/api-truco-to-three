package com.villo.truco.domain.model.match.events;

import com.villo.truco.domain.model.match.valueobjects.PlayerSeat;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

public final class MatchForfeitedEvent extends MatchDomainEvent {

  private final PlayerSeat winnerSeat;
  private final int setsWonPlayerOne;
  private final int setsWonPlayerTwo;
  private final boolean beforeStart;

  public MatchForfeitedEvent(final MatchId matchId, final PlayerId playerOne,
      final PlayerId playerTwo, final PlayerSeat winnerSeat, final int setsWonPlayerOne,
      final int setsWonPlayerTwo, final boolean beforeStart) {

    super("MATCH_FORFEITED", matchId, playerOne, playerTwo);
    this.winnerSeat = winnerSeat;
    this.setsWonPlayerOne = setsWonPlayerOne;
    this.setsWonPlayerTwo = setsWonPlayerTwo;
    this.beforeStart = beforeStart;
  }

  public PlayerSeat getWinnerSeat() {

    return this.winnerSeat;
  }

  public int getSetsWonPlayerOne() {

    return this.setsWonPlayerOne;
  }

  public int getSetsWonPlayerTwo() {

    return this.setsWonPlayerTwo;
  }

  /**
   * {@code true} si se perdió por no confirmar que estaba listo; {@code false} si la partida ya
   * había empezado y se venció un turno.
   */
  public boolean isBeforeStart() {

    return this.beforeStart;
  }

}
