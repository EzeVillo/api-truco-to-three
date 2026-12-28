package com.villo.truco.domain.shared.valueobjects;

import com.villo.truco.domain.shared.DomainException;

public record SetsToPlay(int value) {

  public SetsToPlay {

    if (value != 1 && value != 3 && value != 5) {
      throw new InvalidSetsToPlayException(value);
    }
  }

  public static SetsToPlay of(final int value) {

    return new SetsToPlay(value);
  }

  private static final class InvalidSetsToPlayException extends DomainException {

    InvalidSetsToPlayException(final int value) {

      super("setsToPlay must be one of: 1, 3, 5, but was: " + value);
    }

  }

}
