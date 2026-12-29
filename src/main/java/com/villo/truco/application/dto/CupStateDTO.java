package com.villo.truco.application.dto;

import java.util.List;

public record CupStateDTO(String cupId, String status, String host, int totalSlots,
                          int occupiedSlots, boolean canStart,
                          List<CupParticipantDTO> participants, List<CupRoundDTO> rounds,
                          String champion, String visibility, String joinCode,
                          Long lobbyTimeoutDeadline) {

}
