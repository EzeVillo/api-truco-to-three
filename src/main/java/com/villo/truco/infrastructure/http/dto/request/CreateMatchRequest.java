package com.villo.truco.infrastructure.http.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Datos para crear una partida")
public record CreateMatchRequest(
    @NotNull @Min(1) @Schema(description = "Cantidad total de sets de la partida (opciones: 1, 3, 5)", example = "3", allowableValues = {
        "1", "3", "5"}) Integer setsToPlay,
    @NotNull @Schema(description = "Visibilidad de la sala", example = "PRIVATE", allowableValues = {
        "PUBLIC", "PRIVATE"}) String visibility) {

}
