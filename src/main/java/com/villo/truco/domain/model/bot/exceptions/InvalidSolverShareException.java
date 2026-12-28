package com.villo.truco.domain.model.bot.exceptions;

import com.villo.truco.domain.shared.DomainException;

public final class InvalidSolverShareException extends DomainException {

  public InvalidSolverShareException(final int percentage) {

    super("Solver share must be between 0 and 100, got " + percentage);
  }

}
