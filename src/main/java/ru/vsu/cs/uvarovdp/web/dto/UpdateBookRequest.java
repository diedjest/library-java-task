package ru.vsu.cs.uvarovdp.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import ru.vsu.cs.uvarovdp.domain.BookConstraints;
import ru.vsu.cs.uvarovdp.dto.BookData;

import java.util.List;

public record UpdateBookRequest(
        @NotBlank String title,
        @NotBlank String author,
        @NotBlank String isbn,
        @NotEmpty @Size(max = BookConstraints.MAX_GENRES) List<@NotBlank String> genres,
        @NotNull @PositiveOrZero @Schema(description = "Версия книги из ответа API") Long version
) {
    public BookData toBookData() {
        return new BookData(title, author, isbn, genres, version);
    }
}
