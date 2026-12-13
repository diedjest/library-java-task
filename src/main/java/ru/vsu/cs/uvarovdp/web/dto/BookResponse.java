package ru.vsu.cs.uvarovdp.web.dto;

import ru.vsu.cs.uvarovdp.entity.Book;
import ru.vsu.cs.uvarovdp.entity.BookStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record BookResponse(
        UUID id,
        String title,
        String author,
        String isbn,
        List<String> genres,
        BookStatus status,
        String borrowerName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        long version
) {
    public static BookResponse from(Book book) {
        return new BookResponse(
                book.getId(),
                book.getTitle(),
                book.getAuthor(),
                book.getIsbn(),
                List.copyOf(book.getGenres()),
                book.getStatus(),
                book.getBorrowerName(),
                book.getCreatedAt(),
                book.getUpdatedAt(),
                book.getVersion()
        );
    }
}
