package ru.vsu.cs.uvarovdp.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import ru.vsu.cs.uvarovdp.ex.ValidationException;
import ru.vsu.cs.uvarovdp.service.LibraryService;
import ru.vsu.cs.uvarovdp.web.dto.AddGenreRequest;
import ru.vsu.cs.uvarovdp.web.dto.BookResponse;
import ru.vsu.cs.uvarovdp.web.dto.BorrowBookRequest;
import ru.vsu.cs.uvarovdp.web.dto.CreateBookRequest;
import ru.vsu.cs.uvarovdp.web.dto.ReturnBookRequest;
import ru.vsu.cs.uvarovdp.web.dto.UpdateBookRequest;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(path = "/api/books", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Каталог книг")
class BookController {
    private final LibraryService libraryService;

    BookController(LibraryService libraryService) {
        this.libraryService = libraryService;
    }

    @GetMapping
    @Operation(summary = "Получить каталог", description = "Поиск по части имени автора или по точному ISBN. Укажите один фильтр")
    List<BookResponse> listBooks(@RequestParam(required = false) String author,
                                 @RequestParam(required = false) String isbn) {
        if (author != null && isbn != null) {
            throw new ValidationException("Укажите один критерий поиска: автора или ISBN");
        }
        if (isbn != null) {
            return libraryService.searchByIsbn(isbn).stream().map(BookResponse::from).toList();
        }
        return libraryService.searchByAuthor(author).stream().map(BookResponse::from).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Получить книгу")
    BookResponse getBook(@PathVariable UUID id) {
        return BookResponse.from(libraryService.getBookById(id));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Добавить книгу")
    @ApiResponse(responseCode = "201", description = "Книга добавлена", useReturnTypeSchema = true)
    ResponseEntity<BookResponse> createBook(@Valid @RequestBody CreateBookRequest request) {
        BookResponse book = BookResponse.from(libraryService.addBook(request.toBookData()));
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(book.id())
                .toUri();
        return ResponseEntity.created(location).body(book);
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Обновить книгу", description = "Передайте версию книги, которую редактировали")
    BookResponse updateBook(@PathVariable UUID id, @Valid @RequestBody UpdateBookRequest request) {
        return BookResponse.from(libraryService.editBook(id, request.toBookData()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Удалить доступную книгу")
    void deleteBook(@PathVariable UUID id) {
        libraryService.deleteBook(id);
    }

    @PostMapping(path = "/{id}/genres", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Добавить жанр")
    BookResponse addGenre(@PathVariable UUID id, @Valid @RequestBody AddGenreRequest request) {
        return BookResponse.from(libraryService.addGenre(id, request.genre()));
    }

    @PostMapping(path = "/{id}/borrow", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Выдать книгу читателю")
    BookResponse borrowBook(@PathVariable UUID id, @Valid @RequestBody BorrowBookRequest request) {
        return BookResponse.from(libraryService.borrowBook(id, request.borrowerName()));
    }

    @PostMapping(path = "/{id}/return", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Принять книгу обратно", description = "Передайте версию книги из открытой карточки")
    BookResponse returnBook(@PathVariable UUID id, @Valid @RequestBody ReturnBookRequest request) {
        return BookResponse.from(libraryService.returnBook(id, request.version()));
    }
}
