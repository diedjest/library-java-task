package ru.vsu.cs.uvarovdp.repository.impl;

import ru.vsu.cs.uvarovdp.entity.Book;
import ru.vsu.cs.uvarovdp.entity.BookStatus;
import ru.vsu.cs.uvarovdp.db.SqlExceptionTranslator;
import ru.vsu.cs.uvarovdp.ex.RepositoryException;
import ru.vsu.cs.uvarovdp.ex.ConcurrentUpdateException;
import ru.vsu.cs.uvarovdp.validator.BookValidator;
import ru.vsu.cs.uvarovdp.repository.BookRepository;
import ru.vsu.cs.uvarovdp.util.BookComparators;
import ru.vsu.cs.uvarovdp.util.StringUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public class JdbcBookRepository implements BookRepository {

    private static final String SELECT_BOOKS = """
            SELECT b.id, b.title, b.author, b.isbn, b.status, b.borrower_name, b.created_at, b.updated_at, b.version, g.genre
            FROM books b
            LEFT JOIN book_genres g ON g.book_id = b.id
            """;
    private static final String ORDER_BY_GENRE_POSITION = " ORDER BY g.position";

    private static final String INSERT_BOOK = """
            INSERT INTO books (id, title, author, isbn, status, borrower_name, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """;
    private static final String UPDATE_BOOK = """
            UPDATE books SET title = ?, author = ?, isbn = ?, status = ?, borrower_name = ?,
                updated_at = ?, version = version + 1
            WHERE id = ? AND version = ?
            """;
    private static final String DELETE_GENRES = "DELETE FROM book_genres WHERE book_id = ?";
    private static final String INSERT_GENRE = "INSERT INTO book_genres (book_id, position, genre) VALUES (?, ?, ?)";
    private static final String DELETE_BOOK = "DELETE FROM books WHERE id = ? AND status = 'AVAILABLE'";

    private final DataSource dataSource;

    public JdbcBookRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "DataSource не может быть null");
    }

    @Override
    public void save(Book entity) {
        Objects.requireNonNull(entity, "Книга не может быть null");
        BookValidator.validateAndNormalize(entity.getTitle(), entity.getAuthor(), entity.getIsbn(), entity.getGenres());
        BookValidator.validateBorrower(entity.getStatus(), entity.getBorrowerName());
        long version = entity.getVersion();
        runInTransaction(connection -> {
            if (version < 0) {
                insertBook(connection, entity);
            } else {
                updateBook(connection, entity, version);
            }
            replaceGenres(connection, entity);
        });
        entity.setVersion(version + 1);
    }

    private void runInTransaction(TransactionWork work) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                work.execute(connection);
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("Не удалось сохранить книгу", e);
        }
    }

    @FunctionalInterface
    private interface TransactionWork {
        void execute(Connection connection) throws SQLException;
    }

    @Override
    public boolean delete(Book entity) {
        Objects.requireNonNull(entity, "Книга не может быть null");
        return deleteById(entity.getId());
    }

    @Override
    public boolean deleteById(UUID id) {
        if (id == null) {
            return false;
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(DELETE_BOOK)) {
            statement.setObject(1, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("Не удалось удалить книгу", e);
        }
    }

    @Override
    public Optional<Book> findById(UUID id) {
        if (id == null) {
            return Optional.empty();
        }
        List<Book> books = query(SELECT_BOOKS + " WHERE b.id = ?" + ORDER_BY_GENRE_POSITION, id);
        return books.stream().findFirst();
    }

    @Override
    public List<Book> findAll() {
        return sorted(query(SELECT_BOOKS + ORDER_BY_GENRE_POSITION));
    }

    @Override
    public List<Book> findByAuthorContaining(String query) {
        if (StringUtils.isNullOrBlank(query)) {
            return List.of();
        }
        String lowerQuery = query.trim().toLowerCase(Locale.ROOT);
        return sorted(query(SELECT_BOOKS + " WHERE position(? in lower(b.author)) > 0" + ORDER_BY_GENRE_POSITION, lowerQuery));
    }

    @Override
    public Optional<Book> findByIsbn(String isbn) {
        if (StringUtils.isNullOrBlank(isbn)) {
            return Optional.empty();
        }
        List<Book> books = query(SELECT_BOOKS + " WHERE b.isbn = ?" + ORDER_BY_GENRE_POSITION, isbn);
        return books.stream().findFirst();
    }

    private static List<Book> sorted(List<Book> books) {
        return books.stream().sorted(BookComparators.BY_AUTHOR_THEN_TITLE).toList();
    }

    private static void insertBook(Connection connection, Book book) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT_BOOK)) {
            statement.setObject(1, book.getId());
            statement.setString(2, book.getTitle());
            statement.setString(3, book.getAuthor());
            statement.setString(4, book.getIsbn());
            statement.setString(5, book.getStatus().name());
            statement.setString(6, book.getBorrowerName());
            statement.setObject(7, book.getCreatedAt());
            statement.setObject(8, book.getUpdatedAt());
            statement.executeUpdate();
        }
    }

    private static void updateBook(Connection connection, Book book, long version) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(UPDATE_BOOK)) {
            statement.setString(1, book.getTitle());
            statement.setString(2, book.getAuthor());
            statement.setString(3, book.getIsbn());
            statement.setString(4, book.getStatus().name());
            statement.setString(5, book.getBorrowerName());
            statement.setObject(6, book.getUpdatedAt());
            statement.setObject(7, book.getId());
            statement.setLong(8, version);
            if (statement.executeUpdate() != 1) {
                throw new ConcurrentUpdateException();
            }
        }
    }

    private static void replaceGenres(Connection connection, Book book) throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement(DELETE_GENRES)) {
            delete.setObject(1, book.getId());
            delete.executeUpdate();
        }
        try (PreparedStatement insert = connection.prepareStatement(INSERT_GENRE)) {
            List<String> genres = book.getGenres();
            for (int i = 0; i < genres.size(); i++) {
                insert.setObject(1, book.getId());
                insert.setInt(2, i);
                insert.setString(3, genres.get(i));
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private List<Book> query(String sql, Object... parameters) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                return mapBooks(resultSet);
            }
        } catch (SQLException e) {
            throw new RepositoryException("Не удалось прочитать книги: " + e.getMessage(), e);
        }
    }

    private static List<Book> mapBooks(ResultSet resultSet) throws SQLException {
        Map<UUID, ResultSetRow> rows = new LinkedHashMap<>();
        Map<UUID, List<String>> genresByBook = new HashMap<>();
        while (resultSet.next()) {
            UUID id = resultSet.getObject("id", UUID.class);
            rows.computeIfAbsent(id, key -> readRow(resultSet));
            String genre = resultSet.getString("genre");
            if (genre != null) {
                genresByBook.computeIfAbsent(id, key -> new ArrayList<>()).add(genre);
            }
        }
        return rows.entrySet().stream()
                .map(entry -> entry.getValue().toBook(genresByBook.getOrDefault(entry.getKey(), List.of())))
                .toList();
    }

    private static ResultSetRow readRow(ResultSet resultSet) {
        try {
            return new ResultSetRow(
                    resultSet.getObject("id", UUID.class),
                    resultSet.getString("title"),
                    resultSet.getString("author"),
                    resultSet.getString("isbn"),
                    BookStatus.valueOf(resultSet.getString("status")),
                    resultSet.getString("borrower_name"),
                    resultSet.getObject("created_at", LocalDateTime.class),
                    resultSet.getObject("updated_at", LocalDateTime.class),
                    resultSet.getLong("version")
            );
        } catch (SQLException e) {
            throw new RepositoryException("Не удалось прочитать книгу: " + e.getMessage(), e);
        }
    }

    private record ResultSetRow(
            UUID id,
            String title,
            String author,
            String isbn,
            BookStatus status,
            String borrowerName,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            long version
    ) {
        Book toBook(List<String> genres) {
            Book book = new Book(id, title, author, isbn, genres, status, borrowerName, createdAt, updatedAt);
            book.setVersion(version);
            return book;
        }
    }
}
