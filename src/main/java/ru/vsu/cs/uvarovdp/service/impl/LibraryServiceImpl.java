package ru.vsu.cs.uvarovdp.service.impl;

import ru.vsu.cs.uvarovdp.dto.BookData;
import ru.vsu.cs.uvarovdp.entity.Book;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleException;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleType;
import ru.vsu.cs.uvarovdp.ex.NotFoundException;
import ru.vsu.cs.uvarovdp.ex.ValidationException;
import ru.vsu.cs.uvarovdp.ex.ConcurrentUpdateException;
import ru.vsu.cs.uvarovdp.repository.BookRepository;
import ru.vsu.cs.uvarovdp.service.LibraryService;
import ru.vsu.cs.uvarovdp.util.IsbnValidator;
import ru.vsu.cs.uvarovdp.validator.BookValidator;
import ru.vsu.cs.uvarovdp.validator.BookValidator.ValidatedData;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public class LibraryServiceImpl implements LibraryService {

    private final BookRepository bookRepository;
    private final IsbnValidator isbnValidator;

    public LibraryServiceImpl(BookRepository bookRepository, IsbnValidator isbnValidator) {
        this.bookRepository = Objects.requireNonNull(bookRepository, "Репозиторий книг не может быть null");
        this.isbnValidator = Objects.requireNonNull(isbnValidator, "Валидатор ISBN не может быть null");
    }

    @Override
    public Book addBook(BookData data) {
        checkIsbnAvailable(data.isbn(), null);
        String normalizedIsbn = isbnValidator.normalize(data.isbn());
        Book book = new Book(data.title(), data.author(), normalizedIsbn, data.genres());
        bookRepository.save(book);
        return book;
    }

    @Override
    public Book editBook(UUID bookId, BookData data) {
        Book book = getBookOrThrow(bookId);
        if (data.expectedVersion() != null) {
            requireVersion(book, data.expectedVersion());
        }
        checkIsbnAvailable(data.isbn(), bookId);
        String normalizedIsbn = isbnValidator.normalize(data.isbn());

        ValidatedData validated = BookValidator.validateAndNormalize(
                data.title(), data.author(), normalizedIsbn, data.genres());
        book.setTitle(validated.title());
        book.setAuthor(validated.author());
        book.setIsbn(validated.isbn());
        book.setGenres(validated.genres());
        bookRepository.save(book);
        return book;
    }

    @Override
    public void deleteBook(UUID bookId) {
        Book book = getBookOrThrow(bookId);
        if (!book.isAvailable()) {
            throw new BusinessRuleException(BusinessRuleType.DELETE_BORROWED_BOOK, "Нельзя удалить выданную книгу");
        }
        if (!bookRepository.deleteById(bookId)) {
            if (bookRepository.findById(bookId).isPresent()) {
                throw new BusinessRuleException(BusinessRuleType.DELETE_BORROWED_BOOK, "Нельзя удалить выданную книгу");
            }
            throw new NotFoundException("Книга с ID " + bookId + " не найдена");
        }
    }

    @Override
    public Book addGenre(UUID bookId, String genre) {
        Book book = getBookOrThrow(bookId);
        book.addGenre(genre);
        bookRepository.save(book);
        return book;
    }

    @Override
    public Book borrowBook(UUID bookId, String borrowerName) {
        Book book = getBookOrThrow(bookId);
        book.borrow(borrowerName);
        bookRepository.save(book);
        return book;
    }

    @Override
    public Book returnBook(UUID bookId, long expectedVersion) {
        Book book = getBookOrThrow(bookId);
        requireVersion(book, expectedVersion);
        book.giveBack();
        bookRepository.save(book);
        return book;
    }

    @Override
    public Book getBookById(UUID bookId) {
        return getBookOrThrow(bookId);
    }

    @Override
    public List<Book> getAllBooks() {
        return bookRepository.findAll();
    }

    @Override
    public List<Book> searchByAuthor(String query) {
        if (query == null || query.isBlank()) {
            return getAllBooks();
        }
        return bookRepository.findByAuthorContaining(query);
    }

    @Override
    public Optional<Book> searchByIsbn(String isbn) {
        String normalizedIsbn = normalizeAndValidateIsbn(isbn);
        return bookRepository.findByIsbn(normalizedIsbn);
    }

    @Override
    public void checkIsbnAvailable(String isbn, UUID excludeBookId) {
        String normalizedIsbn = normalizeAndValidateIsbn(isbn);
        ensureIsbnIsUnique(normalizedIsbn, excludeBookId);
    }

    private Book getBookOrThrow(UUID bookId) {
        if (bookId == null) {
            throw new NotFoundException("Идентификатор книги не может быть null");
        }
        return bookRepository.findById(bookId)
                .orElseThrow(() -> new NotFoundException("Книга с ID " + bookId + " не найдена"));
    }

    private static void requireVersion(Book book, long expectedVersion) {
        if (book.getVersion() != expectedVersion) {
            throw new ConcurrentUpdateException();
        }
    }

    private String normalizeAndValidateIsbn(String isbn) {
        String normalized = isbnValidator.normalize(isbn);
        if (!isbnValidator.isValid(normalized)) {
            throw new ValidationException("Некорректный формат ISBN");
        }
        return normalized;
    }

    private void ensureIsbnIsUnique(String isbn, UUID excludeId) {
        bookRepository.findByIsbn(isbn).ifPresent(existingBook -> {
            if (excludeId == null || !existingBook.getId().equals(excludeId)) {
                throw new BusinessRuleException(BusinessRuleType.DUPLICATE_ISBN, "Книга с ISBN " + isbn + " уже есть в каталоге");
            }
        });
    }
}
