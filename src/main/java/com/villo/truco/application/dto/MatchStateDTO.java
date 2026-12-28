package com.villo.truco.application.dto;

public record MatchStateDTO(String matchId, String status, String viewerSeat,
                            String playerOneUsername, String playerTwoUsername, int setsToPlay,
                            int scorePlayerOne, int scorePlayerTwo, int setsWonPlayerOne,
                            int setsWonPlayerTwo, String matchWinner, LobbyStateDTO lobby,
                            RoundStateDTO currentRound, int spectatorCount, long stateVersion) {

}
