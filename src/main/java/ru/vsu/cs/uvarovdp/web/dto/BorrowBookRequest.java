package ru.vsu.cs.uvarovdp.web.dto;

import jakarta.validation.constraints.NotBlank;

public record BorrowBookRequest(@NotBlank String borrowerName) {
}
