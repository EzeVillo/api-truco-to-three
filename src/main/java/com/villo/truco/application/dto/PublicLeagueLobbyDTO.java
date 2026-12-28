package com.villo.truco.application.dto;

public record PublicLeagueLobbyDTO(String leagueId, String host, int setsToPlay, int totalSlots,
                                   int occupiedSlots, String status, String joinCode) {

}
