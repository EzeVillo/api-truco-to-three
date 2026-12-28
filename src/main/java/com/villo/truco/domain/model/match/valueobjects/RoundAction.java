package com.villo.truco.domain.model.match.valueobjects;

import com.villo.truco.domain.shared.cards.valueobjects.Card;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.Objects;

/**
 * Una acción pública ya hecha en la ronda. {@code card} sólo existe si se jugó una carta y
 * {@code detail} es el canto o la respuesta ({@code null} al jugar carta o irse al mazo).
 */
public record RoundAction(PlayerId playerId, ActionType type, Card card, String detail) {

  public RoundAction {

    Objects.requireNonNull(playerId);
    Objects.requireNonNull(type);
  }

}
