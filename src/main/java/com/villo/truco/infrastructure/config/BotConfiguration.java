package com.villo.truco.infrastructure.config;

import com.villo.truco.application.eventhandlers.BotDomainEventTranslator;
import com.villo.truco.application.ports.BotRegistry;
import com.villo.truco.application.ports.HiddenBotIdsProvider;
import com.villo.truco.application.ports.RevealedBotIdsProvider;
import com.villo.truco.application.ports.in.AbandonBotVsBotMatchUseCase;
import com.villo.truco.application.ports.in.AdvanceBotVsBotMatchUseCase;
import com.villo.truco.application.ports.in.CallEnvidoUseCase;
import com.villo.truco.application.ports.in.CallTrucoUseCase;
import com.villo.truco.application.ports.in.CreateBotMatchUseCase;
import com.villo.truco.application.ports.in.CreateBotVsBotMatchUseCase;
import com.villo.truco.application.ports.in.ExecuteBotTurnUseCase;
import com.villo.truco.application.ports.in.FoldUseCase;
import com.villo.truco.application.ports.in.GetBotsUseCase;
import com.villo.truco.application.ports.in.PlayCardUseCase;
import com.villo.truco.application.ports.in.RespondEnvidoUseCase;
import com.villo.truco.application.ports.in.RespondTrucoUseCase;
import com.villo.truco.application.ports.out.ApplicationEventPublisher;
import com.villo.truco.application.usecases.commands.AbandonBotVsBotMatchCommandHandler;
import com.villo.truco.application.usecases.commands.AdvanceBotVsBotMatchCommandHandler;
import com.villo.truco.application.usecases.commands.CreateBotMatchCommandHandler;
import com.villo.truco.application.usecases.commands.CreateBotVsBotMatchCommandHandler;
import com.villo.truco.application.usecases.commands.ExecuteBotTurnCommandHandler;
import com.villo.truco.application.usecases.commands.MatchEnvidoScoring;
import com.villo.truco.application.usecases.commands.PlayerAvailabilityChecker;
import com.villo.truco.application.usecases.queries.GetBotsQueryHandler;
import com.villo.truco.domain.model.bot.EnvidoScoring;
import com.villo.truco.domain.model.bot.solver.SolverBook;
import com.villo.truco.domain.model.bot.solver.SolverDecisionEngine;
import com.villo.truco.domain.ports.BotVsBotMatchRegistry;
import com.villo.truco.domain.ports.MatchEventNotifier;
import com.villo.truco.domain.ports.MatchLockingRepository;
import com.villo.truco.domain.ports.MatchQueryRepository;
import com.villo.truco.domain.ports.MatchRepository;
import com.villo.truco.infrastructure.bot.AsyncBotActionExecutor;
import com.villo.truco.infrastructure.bot.BotCatalogInitializer;
import com.villo.truco.infrastructure.bot.FileSolverBook;
import com.villo.truco.infrastructure.pipeline.UseCasePipeline;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

@Configuration
public class BotConfiguration {

  private final BotRegistry botRegistry;
  private final BotVsBotMatchRegistry botVsBotMatchRegistry;
  private final MatchQueryRepository matchQueryRepository;
  private final MatchRepository matchRepository;
  private final MatchLockingRepository matchLockingRepository;
  private final MatchEventNotifier matchEventNotifier;
  private final PlayerAvailabilityChecker playerAvailabilityChecker;
  private final PlayCardUseCase playCardUseCase;
  private final CallTrucoUseCase callTrucoUseCase;
  private final RespondTrucoUseCase respondTrucoUseCase;
  private final CallEnvidoUseCase callEnvidoUseCase;
  private final RespondEnvidoUseCase respondEnvidoUseCase;
  private final FoldUseCase foldUseCase;
  private final UseCasePipeline retryTransactionalPipeline;
  private final SolverProperties solverProperties;

  public BotConfiguration(final BotRegistry botRegistry,
      final BotVsBotMatchRegistry botVsBotMatchRegistry,
      final MatchQueryRepository matchQueryRepository, final MatchRepository matchRepository,
      final MatchLockingRepository matchLockingRepository,
      @Lazy final MatchEventNotifier matchEventNotifier,
      final PlayerAvailabilityChecker playerAvailabilityChecker,
      @Lazy final PlayCardUseCase playCardUseCase, @Lazy final CallTrucoUseCase callTrucoUseCase,
      @Lazy final RespondTrucoUseCase respondTrucoUseCase,
      @Lazy final CallEnvidoUseCase callEnvidoUseCase,
      @Lazy final RespondEnvidoUseCase respondEnvidoUseCase, @Lazy final FoldUseCase foldUseCase,
      @Qualifier("retryTransactionalPipeline") final UseCasePipeline retryTransactionalPipeline,
      final SolverProperties solverProperties) {

    this.botRegistry = botRegistry;
    this.botVsBotMatchRegistry = botVsBotMatchRegistry;
    this.matchQueryRepository = matchQueryRepository;
    this.matchRepository = matchRepository;
    this.matchLockingRepository = matchLockingRepository;
    this.matchEventNotifier = matchEventNotifier;
    this.playerAvailabilityChecker = playerAvailabilityChecker;
    this.playCardUseCase = playCardUseCase;
    this.callTrucoUseCase = callTrucoUseCase;
    this.respondTrucoUseCase = respondTrucoUseCase;
    this.callEnvidoUseCase = callEnvidoUseCase;
    this.respondEnvidoUseCase = respondEnvidoUseCase;
    this.foldUseCase = foldUseCase;
    this.retryTransactionalPipeline = retryTransactionalPipeline;
    this.solverProperties = solverProperties;
  }

  @Bean
  Executor botExecutor() {

    return Executors.newVirtualThreadPerTaskExecutor();
  }

  @Bean
  EnvidoScoring envidoScoring() {

    return new MatchEnvidoScoring();
  }

  @Bean
  SolverBook solverBook() {

    return new FileSolverBook(Path.of(this.solverProperties.getBookPath()));
  }

  @Bean
  ExecuteBotTurnUseCase executeBotTurnCommandHandler() {

    final var random = new Random();
    return new ExecuteBotTurnCommandHandler(this.botRegistry, this.matchQueryRepository,
        this.playCardUseCase, this.callTrucoUseCase, this.respondTrucoUseCase,
        this.callEnvidoUseCase, this.respondEnvidoUseCase, this.foldUseCase, this.envidoScoring(),
        new SolverDecisionEngine(this.solverBook(), random), random);
  }

  @Bean
  AsyncBotActionExecutor asyncBotActionExecutor() {

    return new AsyncBotActionExecutor(this.executeBotTurnCommandHandler(), this.botExecutor());
  }

  @Bean
  BotDomainEventTranslator botDomainEventTranslator(
      @Lazy final ApplicationEventPublisher publisher) {

    return new BotDomainEventTranslator(this.botRegistry, this.botVsBotMatchRegistry, publisher);
  }

  @Bean
  CreateBotMatchUseCase createBotMatchCommandHandler() {

    final var handler = new CreateBotMatchCommandHandler(this.matchRepository,
        this.matchEventNotifier, this.botRegistry, this.playerAvailabilityChecker);
    return this.retryTransactionalPipeline.wrap(handler)::handle;
  }

  @Bean
  CreateBotVsBotMatchUseCase createBotVsBotMatchCommandHandler() {

    final var handler = new CreateBotVsBotMatchCommandHandler(this.matchRepository,
        this.matchEventNotifier, this.botRegistry, this.botVsBotMatchRegistry,
        this.playerAvailabilityChecker);
    return this.retryTransactionalPipeline.wrap(handler)::handle;
  }

  @Bean
  AbandonBotVsBotMatchUseCase abandonBotVsBotMatchCommandHandler() {

    final var handler = new AbandonBotVsBotMatchCommandHandler(this.botVsBotMatchRegistry,
        this.matchLockingRepository, this.matchRepository, this.matchEventNotifier);
    return this.retryTransactionalPipeline.wrap(handler)::handle;
  }

  @Bean
  AdvanceBotVsBotMatchUseCase advanceBotVsBotMatchCommandHandler() {

    final var handler = new AdvanceBotVsBotMatchCommandHandler(this.botVsBotMatchRegistry,
        this.matchLockingRepository, this.executeBotTurnCommandHandler());
    return this.retryTransactionalPipeline.wrap(handler)::handle;
  }

  @Bean
  GetBotsUseCase getBotsQueryHandler(final List<HiddenBotIdsProvider> hiddenBotIdsProviders,
      final List<RevealedBotIdsProvider> revealedBotIdsProviders) {

    return new GetBotsQueryHandler(this.botRegistry, hiddenBotIdsProviders,
        revealedBotIdsProviders);
  }

  @Bean
  BotCatalogInitializer botCatalogInitializer() {

    return new BotCatalogInitializer(this.botRegistry);
  }

}
