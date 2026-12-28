package com.villo.truco.application.dto;

public record PublicCupLobbyDTO(String cupId, String host, int setsToPlay, int totalSlots,
                                int occupiedSlots, String status, String joinCode) {

}
