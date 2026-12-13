package ru.vsu.cs.uvarovdp.db;

import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ru.vsu.cs.uvarovdp.entity.Book;
import ru.vsu.cs.uvarovdp.entity.BookStatus;
import ru.vsu.cs.uvarovdp.repository.impl.JdbcBookRepository;
import ru.vsu.cs.uvarovdp.service.LibraryService;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DisplayName("Тестирование миграций Liquibase на PostgreSQL")
class DatabaseMigratorIntegrationTest {

    private static final String MASTER_CHANGELOG = "db/changelog/db.changelog-master.yaml";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @Autowired
    private DataSource dataSource;

    @Autowired
    private LibraryService libraryService;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_USER", POSTGRES::getUsername);
        registry.add("DB_PASSWORD", POSTGRES::getPassword);
    }

    @Test
    void shouldUpgradeExistingCatalogueWithoutLosingData() throws Exception {
        execute("CREATE SCHEMA upgrade_test");
        PGSimpleDataSource upgrade = new PGSimpleDataSource();
        upgrade.setUrl(POSTGRES.getJdbcUrl());
        upgrade.setUser(POSTGRES.getUsername());
        upgrade.setPassword(POSTGRES.getPassword());
        upgrade.setCurrentSchema("upgrade_test");
        try {
            migrate(upgrade, "db/legacy-changelog.yaml");
            migrate(upgrade, MASTER_CHANGELOG);
            JdbcBookRepository repository = new JdbcBookRepository(upgrade);
            assertEquals(4, repository.findAll().size());
            Book book = repository.findAll().getFirst();
            assertEquals(0, book.getVersion());
            book.setTitle("Upgraded title");
            repository.save(book);
            assertEquals(1, repository.findById(book.getId()).orElseThrow().getVersion());
        } finally {
            execute("DROP SCHEMA upgrade_test CASCADE");
        }
    }

    @Test
    void shouldRejectEmptyAndWhitespaceBookFields() {
        for (String assignment : List.of("title = ' '", "author = E'\\t'", "isbn = ''",
                "status = 'BORROWED', borrower_name = E'\\n'")) {
            assertThrows(SQLException.class, () -> execute("UPDATE books SET " + assignment
                    + " WHERE id = '0b1f6a54-6f3c-4e5b-9d57-1f0f3c9a0001'"));
        }
    }

    @Test
    void shouldRejectInvalidGenresAndDeletingLastGenre() throws SQLException {
        Book book = new Book("Title", "Author", "4444444444", List.of("Genre"));
        JdbcBookRepository repository = new JdbcBookRepository(dataSource);
        repository.save(book);
        try {
            String id = book.getId().toString();
            for (String values : List.of("1, ' '", "-1, 'Other'", "3, 'Other'", "1, ' GENRE '")) {
                assertThrows(SQLException.class, () -> execute("INSERT INTO book_genres VALUES ('" + id + "', " + values + ")"));
            }
            assertThrows(SQLException.class, () -> execute("DELETE FROM book_genres WHERE book_id = '" + id + "'"));
            assertEquals(List.of("Genre"), repository.findById(book.getId()).orElseThrow().getGenres());
        } finally {
            repository.delete(book);
        }
    }

    @Test
    void shouldRejectBookWithoutGenresAtCommit() {
        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO books (id, title, author, isbn, status, created_at, updated_at)
                VALUES (gen_random_uuid(), 'T', 'A', '4444444444', 'AVAILABLE', now(), now())
                """));
    }

    @Test
    void shouldUseExplicitChangelogPath() throws Exception {
        migrate(dataSource, "db/custom-changelog.yaml");
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT count(*) FROM custom_migration_probe")) {
            assertTrue(rows.next());
            assertEquals(0, rows.getInt(1));
        } finally {
            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("DROP TABLE IF EXISTS custom_migration_probe");
                statement.execute("DELETE FROM databasechangelog WHERE id = 'custom-changelog-test'");
            }
        }
    }

    private static void migrate(DataSource source, String changelog) throws Exception {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(source);
        liquibase.setChangeLog("classpath:" + changelog);
        liquibase.afterPropertiesSet();
    }

    private int count(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             var resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    @Test
    @DisplayName("Применяются все changeset'ы")
    void shouldApplyAllChangeSets() throws SQLException {
        assertEquals(6, count("SELECT count(*) FROM databasechangelog"));
    }

    @Test
    @DisplayName("Повторный запуск миграций ничего не меняет")
    void shouldBeIdempotent() throws Exception {
        migrate(dataSource, MASTER_CHANGELOG);

        assertEquals(6, count("SELECT count(*) FROM databasechangelog"));
        assertEquals(4, count("SELECT count(*) FROM books"));
    }

    @Test
    @DisplayName("Демонстрационные данные: 4 книги и 11 жанров, одна книга выдана")
    void shouldSeedDemoBooks() throws SQLException {
        assertEquals(4, libraryService.getAllBooks().size());
        assertEquals(4, count("SELECT count(*) FROM books"));
        assertEquals(11, count("SELECT count(*) FROM book_genres"));
        assertEquals(1, count("SELECT count(*) FROM books WHERE status = 'BORROWED' AND borrower_name = 'Алексей Смирнов'"));
    }

    @Test
    @DisplayName("Демонстрационные книги читаются репозиторием как валидные сущности")
    void shouldLoadSeedBooksThroughRepository() {
        List<Book> books = new JdbcBookRepository(dataSource).findAll();

        Set<String> authors = books.stream().map(Book::getAuthor).collect(Collectors.toSet());
        assertEquals(Set.of("Фёдор Достоевский", "Лев Толстой", "Михаил Булгаков", "Николай Гоголь"), authors);
        assertEquals(BookStatus.BORROWED, books.stream()
                .filter(book -> book.getAuthor().equals("Лев Толстой")).findFirst().orElseThrow().getStatus());
    }

    @Test
    @DisplayName("Уникальный индекс не позволяет вставить повторяющийся ISBN")
    void shouldEnforceUniqueIsbn() {
        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO books (id, title, author, isbn, status, created_at, updated_at)
                VALUES (gen_random_uuid(), 'T', 'A', '9785041166410', 'AVAILABLE', now(), now())
                """));
    }

    @Test
    @DisplayName("CHECK не позволяет выданную книгу без читателя и свободную книгу с читателем")
    void shouldEnforceBorrowerConsistency() {
        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO books (id, title, author, isbn, status, created_at, updated_at)
                VALUES (gen_random_uuid(), 'T', 'A', '1111111111', 'BORROWED', now(), now())
                """));
        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO books (id, title, author, isbn, status, borrower_name, created_at, updated_at)
                VALUES (gen_random_uuid(), 'T', 'A', '2222222222', 'AVAILABLE', 'Иван', now(), now())
                """));
    }

    @Test
    @DisplayName("CHECK не позволяет неизвестный статус")
    void shouldRejectUnknownStatus() {
        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO books (id, title, author, isbn, status, borrower_name, created_at, updated_at)
                VALUES (gen_random_uuid(), 'T', 'A', '3333333333', 'LOST', 'Иван', now(), now())
                """));
    }

    @Test
    @DisplayName("Жанр нельзя привязать к несуществующей книге")
    void shouldEnforceGenreForeignKey() {
        assertThrows(SQLException.class, () -> execute(
                "INSERT INTO book_genres (book_id, position, genre) VALUES (gen_random_uuid(), 0, 'Драма')"));
    }

    @Test
    @DisplayName("Позиция жанра уникальна в пределах книги")
    void shouldEnforceUniqueGenrePositionPerBook() {
        assertThrows(SQLException.class, () -> execute("""
                INSERT INTO book_genres (book_id, position, genre)
                VALUES ('0b1f6a54-6f3c-4e5b-9d57-1f0f3c9a0001', 0, 'Дубликат позиции')
                """));
    }

    @Test
    @DisplayName("Удаление книги каскадно удаляет её жанры")
    void shouldCascadeDeleteGenres() throws SQLException {
        JdbcBookRepository repository = new JdbcBookRepository(dataSource);
        Book book = new Book("Title", "Author", "4444444444", List.of("Genre"));
        repository.save(book);
        repository.delete(book);
        assertEquals(0, count("SELECT count(*) FROM book_genres WHERE book_id = '" + book.getId() + "'"));
    }
}
