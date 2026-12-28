package com.villo.truco.domain.model.bot.solver;

/**
 * Representación entera de las 40 cartas para el solver: id = palo * 10 + índiceDeNúmero.
 * Palos en el orden del enum {@code Suit} del dominio: 0=ESPADA, 1=BASTO, 2=COPA, 3=ORO.
 * Números en orden {1,2,3,4,5,6,7,10,11,12}.
 *
 * <p>Los valores (jerarquía de truco y tantos de envido) replican
 * {@code CardEvaluationService}; {@code CardsTest} verifica la equivalencia carta por carta.
 */
public final class Cards {

  public static final int DECK_SIZE = 40;
  public static final int ANCHO_ESPADA = 0;

  private static final int[] NUMBERS = {1, 2, 3, 4, 5, 6, 7, 10, 11, 12};
  private static final String[] SUIT_NAMES = {"E", "B", "C", "O"};

  private static final int[] TRUCO_RANK = new int[DECK_SIZE];
  private static final int[] ENVIDO_VALUE = new int[DECK_SIZE];

  static {
    for (int id = 0; id < DECK_SIZE; id++) {
      TRUCO_RANK[id] = computeTrucoRank(suit(id), number(id));
      ENVIDO_VALUE[id] = number(id) >= 10 ? 0 : number(id);
    }
  }

  private Cards() {

  }

  public static int id(final int suit, final int number) {

    return suit * 10 + (number >= 10 ? number - 3 : number - 1);
  }

  public static int suit(final int id) {

    return id / 10;
  }

  public static int number(final int id) {

    return NUMBERS[id % 10];
  }

  public static int trucoRank(final int id) {

    return TRUCO_RANK[id];
  }

  public static int envidoValue(final int id) {

    return ENVIDO_VALUE[id];
  }

  /** Tantos de envido de una mano de 3 cartas (misma lógica que EnvidoCalculator). */
  public static int envidoScore(final int c1, final int c2, final int c3) {

    final int[] cards = {c1, c2, c3};
    int best = -1;
    for (int i = 0; i < 3; i++) {
      for (int j = i + 1; j < 3; j++) {
        if (suit(cards[i]) == suit(cards[j])) {
          best = Math.max(best, 20 + ENVIDO_VALUE[cards[i]] + ENVIDO_VALUE[cards[j]]);
        }
      }
    }
    if (best >= 0) {
      return best;
    }
    return Math.max(ENVIDO_VALUE[c1], Math.max(ENVIDO_VALUE[c2], ENVIDO_VALUE[c3]));
  }

  public static String name(final int id) {

    return number(id) + SUIT_NAMES[suit(id)];
  }

  private static int computeTrucoRank(final int suit, final int number) {

    if (number == 1 && suit == 0) {
      return 14;
    }
    if (number == 1 && suit == 1) {
      return 13;
    }
    if (number == 7 && suit == 0) {
      return 12;
    }
    if (number == 7 && suit == 3) {
      return 11;
    }
    return switch (number) {
      case 3 -> 10;
      case 2 -> 9;
      case 1 -> 8;
      case 12 -> 7;
      case 11 -> 6;
      case 10 -> 5;
      case 7 -> 4;
      case 6 -> 3;
      case 5 -> 2;
      case 4 -> 1;
      default -> throw new IllegalStateException("Carta inesperada: " + number);
    };
  }

}
