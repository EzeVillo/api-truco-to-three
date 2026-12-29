package com.villo.truco.domain.model.cup;

import com.villo.truco.domain.model.cup.events.CupAdvancedEvent;
import com.villo.truco.domain.model.cup.events.CupBoutActivatedEvent;
import com.villo.truco.domain.model.cup.events.CupCancelledEvent;
import com.villo.truco.domain.model.cup.events.CupCreatedEvent;
import com.villo.truco.domain.model.cup.events.CupDomainEvent;
import com.villo.truco.domain.model.cup.events.CupFinishedEvent;
import com.villo.truco.domain.model.cup.events.CupMatchActivatedEvent;
import com.villo.truco.domain.model.cup.events.CupPlayerForfeitedEvent;
import com.villo.truco.domain.model.cup.events.CupPlayerJoinedEvent;
import com.villo.truco.domain.model.cup.events.CupPlayerLeftEvent;
import com.villo.truco.domain.model.cup.events.CupStartedEvent;
import com.villo.truco.domain.model.cup.events.PublicCupLobbyOpenedEvent;
import com.villo.truco.domain.model.cup.exceptions.BoutAlreadyResolvedException;
import com.villo.truco.domain.model.cup.exceptions.BracketCorruptedException;
import com.villo.truco.domain.model.cup.exceptions.CupFullException;
import com.villo.truco.domain.model.cup.exceptions.CupNotReadyException;
import com.villo.truco.domain.model.cup.exceptions.CupNotWaitingException;
import com.villo.truco.domain.model.cup.exceptions.InvalidCupPlayersException;
import com.villo.truco.domain.model.cup.exceptions.MatchNotPartOfCupException;
import com.villo.truco.domain.model.cup.exceptions.OnlyCreatorCanStartCupException;
import com.villo.truco.domain.model.cup.exceptions.PlayerAlreadyInCupException;
import com.villo.truco.domain.model.cup.exceptions.PlayerNotInCupException;
import com.villo.truco.domain.model.cup.exceptions.PrivateCupVisibilityAccessException;
import com.villo.truco.domain.model.cup.exceptions.PublicCupLobbyUnavailableException;
import com.villo.truco.domain.model.cup.exceptions.WinnerNotInBoutException;
import com.villo.truco.domain.model.cup.valueobjects.BoutId;
import com.villo.truco.domain.model.cup.valueobjects.BoutPairing;
import com.villo.truco.domain.model.cup.valueobjects.BoutStatus;
import com.villo.truco.domain.model.cup.valueobjects.CupId;
import com.villo.truco.domain.model.cup.valueobjects.CupStatus;
import com.villo.truco.domain.shared.AggregateBase;
import com.villo.truco.domain.shared.valueobjects.SetsToPlay;
import com.villo.truco.domain.shared.valueobjects.JoinCode;
import com.villo.truco.domain.shared.valueobjects.MatchId;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.domain.shared.valueobjects.Visibility;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Cup extends AggregateBase<CupId> {

  private static final Logger LOGGER = LoggerFactory.getLogger(Cup.class);

  private final List<PlayerId> participants;
  private final List<Bout> bouts;
  private final Set<PlayerId> forfeitedPlayers;
  private final int numberOfPlayers;
  private final SetsToPlay setsToPlay;
  private final Visibility visibility;
  private final JoinCode joinCode;
  private CupStatus status;
  private PlayerId champion;
  private Instant lastActivityAt;

  private Cup(final CupId id, final List<PlayerId> participants, final List<Bout> bouts,
      final Set<PlayerId> forfeitedPlayers, final int numberOfPlayers,
      final SetsToPlay setsToPlay, final Visibility visibility, final JoinCode joinCode,
      final CupStatus status, final PlayerId champion) {

    super(id);
    this.participants = participants;
    this.bouts = bouts;
    this.forfeitedPlayers = forfeitedPlayers;
    this.numberOfPlayers = numberOfPlayers;
    this.setsToPlay = setsToPlay;
    this.visibility = visibility;
    this.joinCode = joinCode;
    this.status = status;
    this.champion = champion;
  }

  public static Cup create(final PlayerId creatorId, final int numberOfPlayers,
      final SetsToPlay setsToPlay, final Visibility visibility) {

    Objects.requireNonNull(creatorId, "Creator cannot be null");
    Objects.requireNonNull(setsToPlay, "SetsToPlay cannot be null");
    Objects.requireNonNull(visibility, "Visibility cannot be null");

    if (numberOfPlayers < 4 || numberOfPlayers > 8) {
      throw new InvalidCupPlayersException("Cup numberOfPlayers must be between 4 and 8");
    }

    final var participants = new ArrayList<PlayerId>();
    participants.add(creatorId);

    final var cup = new Cup(CupId.generate(), participants, new ArrayList<>(), new HashSet<>(),
        numberOfPlayers, setsToPlay, visibility, JoinCode.generate(),
        CupStatus.WAITING_FOR_PLAYERS, null);
    cup.addDomainEvent(new CupCreatedEvent(cup.getId(), List.copyOf(participants)));
    if (visibility == Visibility.PUBLIC) {
      cup.addDomainEvent(new PublicCupLobbyOpenedEvent(cup.getId(), creatorId));
    }
    LOGGER.info(
        "Cup created: cupId={}, creator={}, visibility={}, numberOfPlayers={}, " + "setsToPlay={}",
        cup.getId(), creatorId, visibility, numberOfPlayers, setsToPlay);
    return cup;
  }

  static Cup reconstruct(final CupId id, final List<PlayerId> participants, final List<Bout> bouts,
      final Set<PlayerId> forfeitedPlayers, final int numberOfPlayers,
      final SetsToPlay setsToPlay, final Visibility visibility, final JoinCode joinCode,
      final CupStatus status, final PlayerId champion, final Instant lastActivityAt) {

    final var cup = new Cup(id, participants, bouts, forfeitedPlayers, numberOfPlayers, setsToPlay,
        visibility, joinCode, status, champion);
    cup.lastActivityAt = lastActivityAt;
    return cup;
  }

  private static int nextPowerOfTwo(final int n) {

    if (n <= 1) {
      return 1;
    }
    return Integer.highestOneBit(n - 1) << 1;
  }

  public List<BoutPairing> join(final PlayerId playerId) {

    Objects.requireNonNull(playerId, "PlayerId cannot be null");

    if (this.visibility == Visibility.PUBLIC) {
      return this.joinPublic(playerId);
    }

    return this.joinPrivate(playerId);
  }

  private List<BoutPairing> joinPrivate(final PlayerId playerId) {

    if (this.visibility != Visibility.PRIVATE) {
      throw new PrivateCupVisibilityAccessException();
    }

    if (this.status != CupStatus.WAITING_FOR_PLAYERS) {
      throw new CupNotWaitingException();
    }

    if (this.participants.contains(playerId)) {
      throw new PlayerAlreadyInCupException();
    }

    if (this.participants.size() >= this.numberOfPlayers) {
      throw new CupFullException();
    }

    this.participants.add(playerId);
    LOGGER.info("Player joined cup: cupId={}, playerId={}, participants={}/{}", this.id, playerId,
        this.participants.size(), this.numberOfPlayers);
    this.addDomainEvent(
        new CupPlayerJoinedEvent(this.id, List.copyOf(this.participants), playerId));

    if (this.participants.size() == this.numberOfPlayers) {
      this.status = CupStatus.WAITING_FOR_START;
      LOGGER.info("Cup ready: cupId={}, participants={}", this.id, this.participants.size());
    }

    return List.of();
  }

  private List<BoutPairing> joinPublic(final PlayerId playerId) {

    if (this.status != CupStatus.WAITING_FOR_PLAYERS) {
      throw new PublicCupLobbyUnavailableException();
    }

    if (this.participants.contains(playerId)) {
      throw new PlayerAlreadyInCupException();
    }

    if (this.participants.size() >= this.numberOfPlayers) {
      throw new CupFullException();
    }

    this.participants.add(playerId);
    LOGGER.info("Player joined public cup: cupId={}, playerId={}, participants={}/{}", this.id,
        playerId, this.participants.size(), this.numberOfPlayers);
    this.addDomainEvent(
        new CupPlayerJoinedEvent(this.id, List.copyOf(this.participants), playerId));

    if (this.participants.size() != this.numberOfPlayers) {
      return List.of();
    }

    this.status = CupStatus.WAITING_FOR_START;
    LOGGER.info("Public cup ready: cupId={}, participants={}", this.id, this.participants.size());

    return this.startInternal();
  }

  public void cancel() {

    if (this.status == CupStatus.WAITING_FOR_PLAYERS
        || this.status == CupStatus.WAITING_FOR_START) {
      final var participantsCopy = List.copyOf(this.participants);
      this.participants.clear();
      this.status = CupStatus.CANCELLED;
      LOGGER.info("Cup cancelled by timeout: cupId={}", this.id);
      this.addDomainEvent(new CupCancelledEvent(this.id, participantsCopy));
    }
  }

  public void leave(final PlayerId playerId) {

    Objects.requireNonNull(playerId, "PlayerId cannot be null");

    if (this.status != CupStatus.WAITING_FOR_PLAYERS
        && this.status != CupStatus.WAITING_FOR_START) {
      throw new CupNotWaitingException();
    }

    this.validatePlayerInCup(playerId);

    if (this.participants.getFirst().equals(playerId)) {
      final var participantsCopy = List.copyOf(this.participants);
      this.participants.clear();
      this.status = CupStatus.CANCELLED;
      LOGGER.info("Cup cancelled by creator: cupId={}, creatorId={}", this.id, playerId);
      this.addDomainEvent(new CupCancelledEvent(this.id, participantsCopy));
      return;
    }

    this.participants.remove(playerId);
    this.status = CupStatus.WAITING_FOR_PLAYERS;
    LOGGER.info("Player left cup: cupId={}, playerId={}, participants={}/{}", this.id, playerId,
        this.participants.size(), this.numberOfPlayers);
    this.addDomainEvent(new CupPlayerLeftEvent(this.id, List.copyOf(this.participants), playerId));
  }

  public List<BoutPairing> start(final PlayerId playerId) {

    Objects.requireNonNull(playerId, "PlayerId cannot be null");

    if (this.status != CupStatus.WAITING_FOR_START) {
      throw new CupNotReadyException();
    }

    if (!this.participants.getFirst().equals(playerId)) {
      throw new OnlyCreatorCanStartCupException();
    }

    return this.startInternal();
  }

  private void generateBracket() {

    final var shuffled = new ArrayList<>(this.participants);
    Collections.shuffle(shuffled);

    final var n = shuffled.size();
    final var p = nextPowerOfTwo(n);
    final var totalRounds = Integer.numberOfTrailingZeros(p);
    final var pendingBouts = n - p / 2;
    final var byeBouts = p - n;

    for (var round = 1; round <= totalRounds; round++) {
      final var boutsInRound = p / (1 << round);
      for (var pos = 0; pos < boutsInRound; pos++) {
        this.bouts.add(Bout.awaiting(BoutId.generate(), round, pos));
      }
    }

    for (var i = 0; i < pendingBouts; i++) {
      final var bout = this.findBout(1, i);
      bout.assignPlayerOne(shuffled.get(2 * i));
      bout.assignPlayerTwo(shuffled.get(2 * i + 1));
      bout.transitionToPending();
    }

    for (var i = 0; i < byeBouts; i++) {
      final var boutPos = pendingBouts + i;
      final var player = shuffled.get(2 * pendingBouts + i);
      final var bout = this.findBout(1, boutPos);
      bout.resolveAsBye(player);
      this.advancePlayerToNextRound(1, boutPos, player);
    }
  }

  private List<BoutPairing> startInternal() {

    this.generateBracket();
    this.status = CupStatus.IN_PROGRESS;
    LOGGER.info("Cup started: cupId={}, participants={}, bouts={}", this.id,
        this.participants.size(), this.bouts.size());
    this.addDomainEvent(new CupStartedEvent(this.id, List.copyOf(this.participants)));

    return this.bouts.stream().filter(b -> b.status() == BoutStatus.PENDING)
        .map(b -> new BoutPairing(b.id(), b.playerOne(), b.playerTwo())).toList();
  }

  private void advancePlayerToNextRound(final int currentRound, final int currentPos,
      final PlayerId player) {

    final var nextRound = currentRound + 1;
    final var nextPos = currentPos / 2;
    final var nextBout = this.findBout(nextRound, nextPos);

    if (currentPos % 2 == 0) {
      nextBout.assignPlayerOne(player);
    } else {
      nextBout.assignPlayerTwo(player);
    }

    if (nextBout.hasBothPlayers()) {
      if (this.forfeitedPlayers.contains(nextBout.playerOne())) {
        nextBout.resolve(nextBout.playerTwo());
        this.advancePlayerToNextRound(nextRound, nextPos, nextBout.playerTwo());
      } else if (this.forfeitedPlayers.contains(nextBout.playerTwo())) {
        nextBout.resolve(nextBout.playerOne());
        this.advancePlayerToNextRound(nextRound, nextPos, nextBout.playerOne());
      } else {
        nextBout.transitionToPending();
      }
    }
  }

  public void linkBoutMatch(final BoutId boutId, final MatchId matchId) {

    Objects.requireNonNull(boutId, "BoutId cannot be null");
    Objects.requireNonNull(matchId, "MatchId cannot be null");

    final var bout = this.bouts.stream().filter(b -> b.id().equals(boutId)).findFirst()
        .orElseThrow(() -> new MatchNotPartOfCupException(matchId));

    if (matchId.equals(bout.matchId())) {
      return;
    }

    bout.linkMatch(matchId);
    this.addDomainEvent(
        new CupMatchActivatedEvent(this.id, List.copyOf(this.participants), matchId,
            bout.playerOne(), bout.playerTwo()));
    LOGGER.info("Bout linked: cupId={}, boutId={}, matchId={}", this.id, boutId, matchId);
  }

  public MatchAdvancementResult recordMatchWinner(final MatchId matchId, final PlayerId winner) {

    Objects.requireNonNull(matchId, "MatchId cannot be null");
    Objects.requireNonNull(winner, "Winner cannot be null");

    final var bout = this.bouts.stream()
        .filter(b -> b.matchId() != null && b.matchId().equals(matchId)).findFirst()
        .orElseThrow(() -> new MatchNotPartOfCupException(matchId));

    if (bout.status() == BoutStatus.FINISHED) {
      if (winner.equals(bout.winner())) {
        return MatchAdvancementResult.empty();
      }
      throw new BoutAlreadyResolvedException();
    }

    if (!bout.containsPlayer(winner)) {
      throw new WinnerNotInBoutException();
    }

    final var pairings = new ArrayList<BoutPairing>();
    bout.resolve(winner);
    LOGGER.info("Cup result registered: cupId={}, matchId={}, winner={}", this.id, matchId, winner);

    if (this.isFinalRound(bout)) {
      this.champion = winner;
      this.status = CupStatus.FINISHED;
      LOGGER.info("Cup finished: cupId={}, champion={}", this.id, winner);
      this.addDomainEvent(new CupFinishedEvent(this.id, List.copyOf(this.participants), winner));
    } else {
      this.advanceWinnerToNextRound(bout.roundNumber(), bout.bracketPosition(), winner, matchId,
          pairings);
    }

    return new MatchAdvancementResult(List.copyOf(pairings), this.status == CupStatus.FINISHED,
        this.champion);
  }

  public MatchAdvancementResult forfeitPlayer(final PlayerId forfeiter) {

    Objects.requireNonNull(forfeiter, "Forfeiter cannot be null");

    this.validatePlayerInCup(forfeiter);

    this.forfeitedPlayers.add(forfeiter);

    final var activeBout = this.bouts.stream().filter(
        b -> (b.status() == BoutStatus.PENDING || b.status() == BoutStatus.AWAITING)
            && b.containsPlayer(forfeiter)).findFirst();

    final var pairings = new ArrayList<BoutPairing>();

    activeBout.ifPresent(bout -> {
      if (bout.status() == BoutStatus.PENDING) {
        final var opponent =
            bout.playerOne().equals(forfeiter) ? bout.playerTwo() : bout.playerOne();
        bout.resolve(opponent);
        LOGGER.info("Cup bout auto-resolved by forfeit: cupId={}, boutId={}, winner={}", this.id,
            bout.id(), opponent);
        if (this.isFinalRound(bout)) {
          this.champion = opponent;
          this.status = CupStatus.FINISHED;
          LOGGER.info("Cup finished by forfeit: cupId={}, champion={}", this.id, opponent);
          this.addDomainEvent(
              new CupFinishedEvent(this.id, List.copyOf(this.participants), opponent));
        } else {
          this.advanceWinnerToNextRound(bout.roundNumber(), bout.bracketPosition(), opponent,
              bout.matchId(), pairings);
        }
      }
    });

    this.addDomainEvent(
        new CupPlayerForfeitedEvent(this.id, List.copyOf(this.participants), forfeiter));

    return new MatchAdvancementResult(List.copyOf(pairings), this.status == CupStatus.FINISHED,
        this.champion);
  }

  private void advanceWinnerToNextRound(final int currentRound, final int currentPos,
      final PlayerId winner, final MatchId matchId, final List<BoutPairing> pairings) {

    this.addDomainEvent(
        new CupAdvancedEvent(this.id, List.copyOf(this.participants), matchId, winner));

    final var nextRound = currentRound + 1;
    final var nextPos = currentPos / 2;
    final var nextBout = this.findBout(nextRound, nextPos);

    if (currentPos % 2 == 0) {
      nextBout.assignPlayerOne(winner);
    } else {
      nextBout.assignPlayerTwo(winner);
    }

    if (nextBout.hasBothPlayers()) {
      if (this.forfeitedPlayers.contains(nextBout.playerOne())) {
        nextBout.resolve(nextBout.playerTwo());
        if (this.isFinalRound(nextBout)) {
          this.champion = nextBout.playerTwo();
          this.status = CupStatus.FINISHED;
          this.addDomainEvent(
              new CupFinishedEvent(this.id, List.copyOf(this.participants), nextBout.playerTwo()));
        } else {
          this.advanceWinnerToNextRound(nextRound, nextPos, nextBout.playerTwo(), null, pairings);
        }
      } else if (this.forfeitedPlayers.contains(nextBout.playerTwo())) {
        nextBout.resolve(nextBout.playerOne());
        if (this.isFinalRound(nextBout)) {
          this.champion = nextBout.playerOne();
          this.status = CupStatus.FINISHED;
          this.addDomainEvent(
              new CupFinishedEvent(this.id, List.copyOf(this.participants), nextBout.playerOne()));
        } else {
          this.advanceWinnerToNextRound(nextRound, nextPos, nextBout.playerOne(), null, pairings);
        }
      } else {
        nextBout.transitionToPending();
        pairings.add(new BoutPairing(nextBout.id(), nextBout.playerOne(), nextBout.playerTwo()));
        this.addDomainEvent(
            new CupBoutActivatedEvent(this.id, List.copyOf(this.participants), nextBout.id()));
      }
    }
  }

  private boolean isFinalRound(final Bout bout) {

    final var totalRounds = Integer.numberOfTrailingZeros(nextPowerOfTwo(this.participants.size()));
    return bout.roundNumber() == totalRounds;
  }

  private Bout findBout(final int roundNumber, final int bracketPosition) {

    return this.bouts.stream()
        .filter(b -> b.roundNumber() == roundNumber && b.bracketPosition() == bracketPosition)
        .findFirst().orElseThrow(() -> new BracketCorruptedException(roundNumber, bracketPosition));
  }

  public boolean hasPlayer(final PlayerId playerId) {

    return this.participants.contains(playerId);
  }

  public boolean isPublicLobbyOpen() {

    return this.visibility == Visibility.PUBLIC && this.status == CupStatus.WAITING_FOR_PLAYERS;
  }

  public void validatePlayerInCup(final PlayerId playerId) {

    if (!this.participants.contains(playerId)) {
      throw new PlayerNotInCupException();
    }
  }

  public boolean isPlayerStillCompeting(final PlayerId playerId) {

    if (this.forfeitedPlayers.contains(playerId)) {
      return false;
    }
    final var eliminated = this.bouts.stream().anyMatch(
        b -> b.status() == BoutStatus.FINISHED && b.containsPlayer(playerId) && !playerId.equals(
            b.winner()));
    return !eliminated;
  }

  public CupStatus getStatus() {

    return this.status;
  }

  public JoinCode getJoinCode() {

    return this.joinCode;
  }

  public SetsToPlay getSetsToPlay() {

    return this.setsToPlay;
  }

  public Visibility getVisibility() {

    return this.visibility;
  }

  public PlayerId getChampion() {

    return this.champion;
  }

  public Instant getLastActivityAt() {

    return this.lastActivityAt;
  }

  public List<BoutView> getBouts() {

    return this.bouts.stream().map(Bout::toView).toList();
  }

  public List<RoundView> getRounds() {

    final var rounds = new LinkedHashMap<Integer, List<BoutView>>();
    for (final var bout : this.bouts) {
      rounds.computeIfAbsent(bout.roundNumber(), ignored -> new ArrayList<>()).add(bout.toView());
    }
    return rounds.entrySet().stream().map(entry -> new RoundView(entry.getKey(), entry.getValue()))
        .toList();
  }

  public List<PlayerId> getParticipants() {

    return this.participants;
  }

  public PlayerId getCreator() {

    return this.participants.getFirst();
  }

  public int getNumberOfPlayers() {

    return this.numberOfPlayers;
  }

  List<Bout> getBoutsInternal() {

    return this.bouts;
  }

  Set<PlayerId> getForfeitedPlayersInternal() {

    return this.forfeitedPlayers;
  }

  public List<CupDomainEvent> getCupDomainEvents() {

    return getDomainEvents().stream().map(CupDomainEvent.class::cast).toList();
  }

}
