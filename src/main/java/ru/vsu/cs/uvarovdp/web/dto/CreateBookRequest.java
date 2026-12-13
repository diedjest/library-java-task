package ru.vsu.cs.uvarovdp.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import ru.vsu.cs.uvarovdp.domain.BookConstraints;
import ru.vsu.cs.uvarovdp.dto.BookData;

import java.util.List;

public record CreateBookRequest(
        @NotBlank String title,
        @NotBlank String author,
        @NotBlank String isbn,
        @NotEmpty @Size(max = BookConstraints.MAX_GENRES) List<@NotBlank String> genres
) {
    public BookData toBookData() {
        return new BookData(title, author, isbn, genres);
    }
}
