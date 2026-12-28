package com.villo.truco.infrastructure.bot;

import com.villo.truco.application.commands.ExecuteBotTurnCommand;
import com.villo.truco.application.events.BotTurnRequired;
import com.villo.truco.application.ports.in.ExecuteBotTurnUseCase;
import com.villo.truco.application.ports.out.ApplicationEventHandler;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AsyncBotActionExecutor implements ApplicationEventHandler<BotTurnRequired> {

  private static final Logger LOGGER = LoggerFactory.getLogger(AsyncBotActionExecutor.class);

  private final ExecuteBotTurnUseCase executeBotTurnUseCase;
  private final Executor executor;
  /** Turnos en curso; {@code true} si llegó otro aviso mientras se jugaba. */
  private final Map<BotTurnRequired, Boolean> inProgress = new ConcurrentHashMap<>();

  public AsyncBotActionExecutor(final ExecuteBotTurnUseCase executeBotTurnUseCase,
      final Executor executor) {

    this.executeBotTurnUseCase = Objects.requireNonNull(executeBotTurnUseCase);
    this.executor = Objects.requireNonNull(executor);
  }

  @Override
  public Class<BotTurnRequired> eventType() {

    return BotTurnRequired.class;
  }

  @Override
  public void handle(final BotTurnRequired event) {

    this.submit(event);
  }

  /**
   * Un mismo turno puede avisarse dos veces (al arrancar una ronda) y las decisiones se sortean: en
   * paralelo, la segunda saldría del estado viejo y podría jugarse de más. Por eso cada bot atiende un
   * aviso por vez en cada partida, y el que llega mientras tanto vuelve a mirar el estado nuevo.
   */
  private void submit(final BotTurnRequired event) {

    if (Boolean.FALSE.equals(this.inProgress.merge(event, false, (current, incoming) -> true))) {
      this.executor.execute(() -> this.drain(event));
    }
  }

  private void drain(final BotTurnRequired event) {

    try {
      do {
        this.inProgress.put(event, false);
        this.executeTurn(event);
      } while (!this.inProgress.remove(event, false));
    } catch (final Error error) {
      this.inProgress.remove(event);
      throw error;
    }
  }

  private void executeTurn(final BotTurnRequired event) {

    try {
      this.executeBotTurnUseCase.handle(
          new ExecuteBotTurnCommand(event.matchId(), event.botPlayerId()));
    } catch (final Exception ex) {
      LOGGER.error("Bot {} action in match {} was rejected ({})", event.botPlayerId(),
          event.matchId(), ex.getMessage());
    }
  }

}
