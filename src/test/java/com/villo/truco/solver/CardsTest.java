package com.villo.truco.solver;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.domain.model.bot.solver.Cards;
import com.villo.truco.domain.model.match.CardEvaluationService;
import com.villo.truco.domain.shared.cards.valueobjects.Card;
import com.villo.truco.domain.shared.cards.valueobjects.Suit;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Cards (solver): equivalencia exacta con CardEvaluationService del dominio")
class CardsTest {

  static Card toDomainCard(final int id) {

    return Card.of(Suit.values()[Cards.suit(id)], Cards.number(id));
  }

  @Test
  @DisplayName("la jerarquía de truco coincide con el dominio para las 40 cartas")
  void trucoRankMatchesDomain() {

    for (int id = 0; id < Cards.DECK_SIZE; id++) {
      assertThat(Cards.trucoRank(id))
          .as("trucoRank de %s", Cards.name(id))
          .isEqualTo(CardEvaluationService.trucoValue(toDomainCard(id)));
    }
  }

  @Test
  @DisplayName("los tantos de envido coinciden con el dominio para las 9.880 manos posibles")
  void envidoScoreMatchesDomainForAllHands() {

    for (int a = 0; a < Cards.DECK_SIZE; a++) {
      for (int b = a + 1; b < Cards.DECK_SIZE; b++) {
        for (int c = b + 1; c < Cards.DECK_SIZE; c++) {
          final var domainScore = CardEvaluationService.envidoScore(
              List.of(toDomainCard(a), toDomainCard(b), toDomainCard(c)));
          assertThat(Cards.envidoScore(a, b, c))
              .as("envido de %s %s %s", Cards.name(a), Cards.name(b), Cards.name(c))
              .isEqualTo(domainScore);
        }
      }
    }
  }

}
