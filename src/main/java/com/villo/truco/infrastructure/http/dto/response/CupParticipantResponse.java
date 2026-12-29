package com.villo.truco.infrastructure.http.dto.response;

import com.villo.truco.application.dto.CupParticipantDTO;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Participante de la sala de copa")
public record CupParticipantResponse(
    @Schema(description = "Nombre visible del jugador", example = "juancho") String player,
    @Schema(description = "Indica si el jugador es el creador de la sala", example = "true") boolean creator) {

  public static CupParticipantResponse from(final CupParticipantDTO dto) {

    return new CupParticipantResponse(dto.player(), dto.creator());
  }

}
