package com.villo.truco.infrastructure.persistence.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "matches")
public class MatchJpaEntity {

  @Id
  private UUID id;

  @Column(name = "player_one", nullable = false)
  private UUID playerOne;

  @Column(name = "player_two")
  private UUID playerTwo;

  @Column(name = "join_code", nullable = false)
  private String joinCode;

  @Column(nullable = false)
  private String visibility;

  @Column(nullable = false)
  private String status;

  @Column(name = "sets_to_win", nullable = false)
  private int setsToWin;

  @Column(name = "forfeits_on_inactivity", nullable = false)
  private boolean forfeitsOnInactivity;

  @Column(name = "sets_won_player_one", nullable = false)
  private int setsWonPlayerOne;

  @Column(name = "sets_won_player_two", nullable = false)
  private int setsWonPlayerTwo;

  @Column(name = "set_number", nullable = false)
  private int setNumber;

  @Column(name = "score_player_one", nullable = false)
  private int scorePlayerOne;

  @Column(name = "score_player_two", nullable = false)
  private int scorePlayerTwo;

  @Column(name = "round_number", nullable = false)
  private int roundNumber;

  @Column(name = "ready_player_one", nullable = false)
  private boolean readyPlayerOne;

  @Column(name = "ready_player_two", nullable = false)
  private boolean readyPlayerTwo;

  @Column(name = "first_mano_of_set")
  private UUID firstManoOfSet;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "current_round", columnDefinition = "jsonb")
  private RoundData currentRound;

  @Column(name = "last_activity_at", nullable = false)
  private Instant lastActivityAt;

  @Version
  private int version;

  @Column(name = "state_version", nullable = false)
  private long stateVersion;

  public MatchJpaEntity() {

  }

  @PrePersist
  void onPrePersist() {

    this.lastActivityAt = Instant.now();
  }

  @PreUpdate
  void onPreUpdate() {

    this.lastActivityAt = Instant.now();
  }

  public UUID getId() {

    return id;
  }

  public void setId(UUID id) {

    this.id = id;
  }

  public UUID getPlayerOne() {

    return playerOne;
  }

  public void setPlayerOne(UUID playerOne) {

    this.playerOne = playerOne;
  }

  public UUID getPlayerTwo() {

    return playerTwo;
  }

  public void setPlayerTwo(UUID playerTwo) {

    this.playerTwo = playerTwo;
  }

  public String getJoinCode() {

    return joinCode;
  }

  public void setJoinCode(String joinCode) {

    this.joinCode = joinCode;
  }

  public String getStatus() {

    return status;
  }

  public void setStatus(String status) {

    this.status = status;
  }

  public String getVisibility() {

    return visibility;
  }

  public void setVisibility(String visibility) {

    this.visibility = visibility;
  }

  public int getSetsToWin() {

    return setsToWin;
  }

  public void setSetsToWin(int setsToWin) {

    this.setsToWin = setsToWin;
  }

  public boolean isForfeitsOnInactivity() {

    return forfeitsOnInactivity;
  }

  public void setForfeitsOnInactivity(boolean forfeitsOnInactivity) {

    this.forfeitsOnInactivity = forfeitsOnInactivity;
  }

  public int getSetsWonPlayerOne() {

    return setsWonPlayerOne;
  }

  public void setSetsWonPlayerOne(int setsWonPlayerOne) {

    this.setsWonPlayerOne = setsWonPlayerOne;
  }

  public int getSetsWonPlayerTwo() {

    return setsWonPlayerTwo;
  }

  public void setSetsWonPlayerTwo(int setsWonPlayerTwo) {

    this.setsWonPlayerTwo = setsWonPlayerTwo;
  }

  public int getSetNumber() {

    return setNumber;
  }

  public void setSetNumber(int setNumber) {

    this.setNumber = setNumber;
  }

  public int getScorePlayerOne() {

    return scorePlayerOne;
  }

  public void setScorePlayerOne(int scorePlayerOne) {

    this.scorePlayerOne = scorePlayerOne;
  }

  public int getScorePlayerTwo() {

    return scorePlayerTwo;
  }

  public void setScorePlayerTwo(int scorePlayerTwo) {

    this.scorePlayerTwo = scorePlayerTwo;
  }

  public int getRoundNumber() {

    return roundNumber;
  }

  public void setRoundNumber(int roundNumber) {

    this.roundNumber = roundNumber;
  }

  public boolean isReadyPlayerOne() {

    return readyPlayerOne;
  }

  public void setReadyPlayerOne(boolean readyPlayerOne) {

    this.readyPlayerOne = readyPlayerOne;
  }

  public boolean isReadyPlayerTwo() {

    return readyPlayerTwo;
  }

  public void setReadyPlayerTwo(boolean readyPlayerTwo) {

    this.readyPlayerTwo = readyPlayerTwo;
  }

  public UUID getFirstManoOfSet() {

    return firstManoOfSet;
  }

  public void setFirstManoOfSet(UUID firstManoOfSet) {

    this.firstManoOfSet = firstManoOfSet;
  }

  public RoundData getCurrentRound() {

    return currentRound;
  }

  public void setCurrentRound(RoundData currentRound) {

    this.currentRound = currentRound;
  }

  public Instant getLastActivityAt() {

    return lastActivityAt;
  }

  public void setLastActivityAt(final Instant lastActivityAt) {

    this.lastActivityAt = lastActivityAt;
  }

  public int getVersion() {

    return version;
  }

  public void setVersion(int version) {

    this.version = version;
  }

  public long getStateVersion() {

    return stateVersion;
  }

  public void setStateVersion(long stateVersion) {

    this.stateVersion = stateVersion;
  }

}
