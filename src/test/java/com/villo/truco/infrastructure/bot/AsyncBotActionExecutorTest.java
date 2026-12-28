package com.villo.truco.infrastructure.bot;

import static org.assertj.core.api.Assertions.assertThat;

import com.villo.truco.application.commands.ExecuteBotTurnCommand;
import com.villo.truco.application.events.BotTurnRequired;
import com.villo.truco.application.ports.in.ExecuteBotTurnUseCase;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("AsyncBotActionExecutor")
class AsyncBotActionExecutorTest {

  private static ExecuteBotTurnUseCase useCaseRecording(
      final List<ExecuteBotTurnCommand> executed) {

    return command -> {
      executed.add(command);
      return null;
    };
  }

  @Test
  @DisplayName("sin transaccion ejecuta el turno del bot inmediatamente")
  void executesImmediatelyWithoutTransactionSynchronization() {

    final var executed = new ArrayList<ExecuteBotTurnCommand>();
    final var executor = new RecordingExecutor();
    final var handler = new AsyncBotActionExecutor(useCaseRecording(executed), executor);
    final var event = new BotTurnRequired(MatchId.generate(), PlayerId.generate());

    handler.handle(event);

    assertThat(executor.submitted).hasSize(1);
    executor.runAll();

    assertThat(executed).singleElement().satisfies(command -> {
      assertThat(command.matchId()).isEqualTo(event.matchId());
      assertThat(command.botPlayerId()).isEqualTo(event.botPlayerId());
    });
  }

  @Test
  @DisplayName("un aviso que llega mientras el bot juega se atiende después, no en paralelo")
  void noticeDuringATurnRunsAfterwards() {

    final var event = new BotTurnRequired(MatchId.generate(), PlayerId.generate());
    final var executor = new RecordingExecutor();
    final var handlers = new ArrayList<AsyncBotActionExecutor>();
    final var running = new AtomicInteger();
    final var turns = new AtomicInteger();
    final ExecuteBotTurnUseCase useCase = command -> {
      assertThat(running.incrementAndGet()).isEqualTo(1);
      if (turns.incrementAndGet() == 1) {
        handlers.getFirst().handle(event);
        assertThat(executor.submitted).hasSize(1);
      }
      running.decrementAndGet();
      return null;
    };
    handlers.add(new AsyncBotActionExecutor(useCase, executor));

    handlers.getFirst().handle(event);
    executor.runAll();

    assertThat(turns).hasValue(2);
  }

  @Test
  @DisplayName("si un turno falla, el siguiente aviso se atiende igual")
  void failedTurnDoesNotBlockTheNextOne() {

    final var event = new BotTurnRequired(MatchId.generate(), PlayerId.generate());
    final var turns = new AtomicInteger();
    final var handler = new AsyncBotActionExecutor(command -> {
      turns.incrementAndGet();
      throw new IllegalStateException("rechazada");
    }, Runnable::run);

    handler.handle(event);
    handler.handle(event);

    assertThat(turns).hasValue(2);
  }

  @Test
  @DisplayName("dos partidas del mismo bot no se esperan entre sí")
  void differentMatchesAreIndependent() {

    final var bot = PlayerId.generate();
    final var executor = new RecordingExecutor();
    final var handler = new AsyncBotActionExecutor(useCaseRecording(new ArrayList<>()), executor);

    handler.handle(new BotTurnRequired(MatchId.generate(), bot));
    handler.handle(new BotTurnRequired(MatchId.generate(), bot));

    assertThat(executor.submitted).hasSize(2);
  }

  private static final class RecordingExecutor implements Executor {

    private final List<Runnable> submitted = new ArrayList<>();

    @Override
    public void execute(final Runnable command) {

      this.submitted.add(command);
    }

    private void runAll() {

      new ArrayList<>(this.submitted).forEach(Runnable::run);
    }

  }

}
