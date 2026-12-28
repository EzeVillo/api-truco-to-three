package com.villo.truco.domain.model.match;

import com.villo.truco.domain.model.match.valueobjects.RoundAction;
import com.villo.truco.domain.shared.cards.valueobjects.Card;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.List;

/**
 * La ronda en curso contada desde la silla de un jugador: sus tres cartas repartidas y lo que se
 * hizo a la vista de ambos. {@code rivalEnvido} es el tanto que cantó el rival, o {@code null} si no
 * hubo envido querido. No incluye ninguna carta oculta.
 */
public record RoundHistoryView(PlayerId playerId, boolean isMano, int myScore, int rivalScore,
                               List<Card> dealtCards, List<RoundAction> actions,
                               Integer rivalEnvido) {

  public RoundHistoryView {

    dealtCards = List.copyOf(dealtCards);
    actions = List.copyOf(actions);
  }

}
