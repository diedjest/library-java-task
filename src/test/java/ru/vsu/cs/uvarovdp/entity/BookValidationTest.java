package ru.vsu.cs.uvarovdp.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import ru.vsu.cs.uvarovdp.domain.BookConstraints;
import ru.vsu.cs.uvarovdp.ex.ValidationException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class BookValidationTest {
    private static final LocalDateTime CREATED = LocalDateTime.of(2020, 1, 1, 0, 0);
    private static final LocalDateTime UPDATED = CREATED.plusDays(1);

    private Book book() {
        return new Book(UUID.randomUUID(), "Title", "Author", "9785446109609",
                List.of("Fiction", "History"), BookStatus.BORROWED, "Reader", CREATED, UPDATED);
    }

    static Stream<Arguments> invalidMutations() {
        Stream<Arguments> text = Stream.of(null, "", " \t ").flatMap(value -> Stream.of(
                Arguments.of("title: " + value, (Consumer<Book>) b -> b.setTitle(value)),
                Arguments.of("author: " + value, (Consumer<Book>) b -> b.setAuthor(value)),
                Arguments.of("isbn: " + value, (Consumer<Book>) b -> b.setIsbn(value))));
        Stream<Arguments> genres = Stream.of(
                Arguments.of("null genres", (Consumer<Book>) b -> b.setGenres(null)),
                Arguments.of("empty genres", (Consumer<Book>) b -> b.setGenres(List.of())),
                Arguments.of("blank genre", (Consumer<Book>) b -> b.setGenres(List.of("New", " \t "))),
                Arguments.of("null genre", (Consumer<Book>) b -> b.setGenres(Arrays.asList("New", null))),
                Arguments.of("duplicate genres", (Consumer<Book>) b -> b.setGenres(List.of("New", " new "))),
                Arguments.of("too many genres", (Consumer<Book>) b -> b.setGenres(
                        IntStream.rangeClosed(0, BookConstraints.MAX_GENRES).mapToObj(i -> "Genre " + i).toList())));
        return Stream.concat(text, genres);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidMutations")
    void rejectedMutationPreservesAllFieldsAndTimestamps(String description, Consumer<Book> mutation) {
        Book book = book();
        UUID id = book.getId();
        book.setVersion(7);

        assertThrows(ValidationException.class, () -> mutation.accept(book));

        assertAll(
                () -> assertEquals(id, book.getId()),
                () -> assertEquals("Title", book.getTitle()),
                () -> assertEquals("Author", book.getAuthor()),
                () -> assertEquals("9785446109609", book.getIsbn()),
                () -> assertEquals(List.of("Fiction", "History"), book.getGenres()),
                () -> assertEquals(BookStatus.BORROWED, book.getStatus()),
                () -> assertEquals("Reader", book.getBorrowerName()),
                () -> assertEquals(7, book.getVersion()),
                () -> assertEquals(CREATED, book.getCreatedAt()),
                () -> assertEquals(UPDATED, book.getUpdatedAt()));
    }

    static Stream<Arguments> validMutations() {
        return Stream.of(
                Arguments.of("title", (Consumer<Book>) b -> b.setTitle(" New title \t"),
                        "New title", "Author", "9785446109609", List.of("Fiction", "History")),
                Arguments.of("author", (Consumer<Book>) b -> b.setAuthor(" New author \t"),
                        "Title", "New author", "9785446109609", List.of("Fiction", "History")),
                Arguments.of("isbn", (Consumer<Book>) b -> b.setIsbn(" 9785750200641 \t"),
                        "Title", "Author", "9785750200641", List.of("Fiction", "History")),
                Arguments.of("genres", (Consumer<Book>) b -> b.setGenres(List.of(" Science ", " Art\t")),
                        "Title", "Author", "9785446109609", List.of("Science", "Art")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validMutations")
    void validMutationNormalizesAndUpdatesTimestamp(String description, Consumer<Book> mutation,
            String title, String author, String isbn, List<String> genres) {
        Book book = book();

        mutation.accept(book);

        assertAll(
                () -> assertEquals(title, book.getTitle()),
                () -> assertEquals(author, book.getAuthor()),
                () -> assertEquals(isbn, book.getIsbn()),
                () -> assertEquals(genres, book.getGenres()),
                () -> assertEquals(CREATED, book.getCreatedAt()),
                () -> assertTrue(book.getUpdatedAt().isAfter(UPDATED)));
    }

    @Test
    void setGenresAcceptsBooksOwnUnmodifiableViewWithoutLosingGenres() {
        Book book = book();

        book.setGenres(book.getGenres());

        assertEquals(List.of("Fiction", "History"), book.getGenres());
        assertEquals(CREATED, book.getCreatedAt());
        assertTrue(book.getUpdatedAt().isAfter(UPDATED));
    }

    @Test
    void setGenresOwnsItsNormalizedCopy() {
        Book book = book();
        List<String> genres = new ArrayList<>(List.of(" Science ", " Art "));

        book.setGenres(genres);
        genres.clear();

        assertEquals(List.of("Science", "Art"), book.getGenres());
        assertThrows(UnsupportedOperationException.class, () -> book.getGenres().add("Other"));
    }
}
