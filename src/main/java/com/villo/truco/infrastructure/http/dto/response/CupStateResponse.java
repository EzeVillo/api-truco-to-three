package com.villo.truco.infrastructure.http.dto.response;

import com.villo.truco.application.dto.CupStateDTO;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Estado completo de la copa")
public record CupStateResponse(
    @Schema(description = "ID de la copa", example = "cup-abc123") String cupId,
    @Schema(description = "Estado de la copa", example = "IN_PROGRESS") String status,
    @Schema(description = "Creador de la sala", example = "juancho") String host,
    @Schema(description = "Cupo total de jugadores", example = "4") int totalSlots,
    @Schema(description = "Cupo actualmente ocupado", example = "2") int occupiedSlots,
    @Schema(description = "Indica si el jugador autenticado puede iniciar la copa", example = "false") boolean canStart,
    @ArraySchema(schema = @Schema(implementation = CupParticipantResponse.class), arraySchema = @Schema(description = "Participantes de la copa, en orden de llegada")) List<CupParticipantResponse> participants,
    @Schema(description = "Rondas del bracket") List<CupRoundResponse> rounds,
    @Schema(description = "Nombre visible del campeon (cuando la copa finaliza)", example = "juancho") String champion,
    @Schema(description = "Visibilidad de la copa", example = "PRIVATE", allowableValues = {
        "PUBLIC", "PRIVATE"}) String visibility,
    @Schema(description = "Codigo para invitar/unirse a la copa", example = "ABCD2345") String joinCode,
    @Schema(description = "Epoch millis en que la sala expira por inactividad; null fuera de la espera", example = "1718246400000", nullable = true) Long lobbyTimeoutDeadline) {

  public static CupStateResponse from(final CupStateDTO dto) {

    return new CupStateResponse(dto.cupId(), dto.status(), dto.host(), dto.totalSlots(),
        dto.occupiedSlots(), dto.canStart(),
        dto.participants().stream().map(CupParticipantResponse::from).toList(),
        dto.rounds().stream().map(CupRoundResponse::from).toList(), dto.champion(),
        dto.visibility(), dto.joinCode(), dto.lobbyTimeoutDeadline());
  }

}
