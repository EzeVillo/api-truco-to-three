package com.villo.truco.application.events;

import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;

/**
 * Partida perdida por tiempo.
 *
 * @param beforeStart {@code true} si el perdedor no confirmó que estaba listo; {@code false} si se
 *                    le venció un turno con la partida ya empezada
 */
public record MatchForfeited(MatchId matchId, PlayerId winnerId, PlayerId loserId,
                             boolean beforeStart) implements InTransactionApplicationEvent {

}
