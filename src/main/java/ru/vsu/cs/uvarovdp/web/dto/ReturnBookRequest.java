package ru.vsu.cs.uvarovdp.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record ReturnBookRequest(
        @NotNull @PositiveOrZero @Schema(description = "Версия книги из ответа API") Long version
) {
}
