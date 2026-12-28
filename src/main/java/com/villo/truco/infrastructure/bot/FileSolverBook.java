package com.villo.truco.infrastructure.bot;

import com.villo.truco.domain.model.bot.solver.RoundState;
import com.villo.truco.domain.model.bot.solver.SolverBook;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * El libro del solver que consultan los bots. Si el archivo falta o está roto no hay estrategias, y
 * los bots juegan como si el solver no existiera: nunca impide arrancar ni jugar.
 */
public final class FileSolverBook implements SolverBook {

  private static final Logger LOGGER = LoggerFactory.getLogger(FileSolverBook.class);

  private final Optional<SolverBookFile> file;

  public FileSolverBook(final Path path) {

    this.file = open(path);
  }

  private static Optional<SolverBookFile> open(final Path path) {

    try {
      final var file = new SolverBookFile(path);
      LOGGER.info("Solver book ready: {}", path.toAbsolutePath());
      return Optional.of(file);
    } catch (final IOException e) {
      LOGGER.warn("No solver book at {}, bots play without it: {}", path.toAbsolutePath(),
          e.toString());
      return Optional.empty();
    }
  }

  public boolean isAvailable() {

    return this.file.isPresent();
  }

  @Override
  public Optional<double[]> strategyFor(final int scoreMano, final int scorePie,
      final RoundState state) {

    return this.file.flatMap(book -> book.strategyFor(scoreMano, scorePie, state));
  }

}
