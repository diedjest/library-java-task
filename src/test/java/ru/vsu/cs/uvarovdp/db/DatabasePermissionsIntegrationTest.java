package ru.vsu.cs.uvarovdp.db;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;
import ru.vsu.cs.uvarovdp.entity.Book;
import ru.vsu.cs.uvarovdp.repository.impl.JdbcBookRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class DatabasePermissionsIntegrationTest {
    private static final String APP_PASSWORD = UUID.randomUUID().toString();
    private static final String MIGRATION_PASSWORD = UUID.randomUUID().toString();

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("library")
            .withUsername("library_admin")
            .withPassword(UUID.randomUUID().toString())
            .withEnv("DB_PASSWORD", APP_PASSWORD)
            .withEnv("DB_MIGRATION_PASSWORD", MIGRATION_PASSWORD)
            .withCopyFileToContainer(MountableFile.forHostPath("docker/init/01-library-roles.sh", 0644),
                    "/docker-entrypoint-initdb.d/01-library-roles.sh");

    private static DataSource source(String user, String password) {
        PGSimpleDataSource source = new PGSimpleDataSource();
        source.setUrl(POSTGRES.getJdbcUrl());
        source.setUser(user);
        source.setPassword(password);
        return source;
    }

    @BeforeAll
    static void migrateAsSchemaOwner() {
        new DatabaseMigrator(source("library_migrator", MIGRATION_PASSWORD),
                "db/changelog/db.changelog-master.yaml").migrate();
    }

    @Test
    void runtimeRoleCanUseCatalogue() {
        JdbcBookRepository repository = new JdbcBookRepository(source("library_app", APP_PASSWORD));
        Book book = new Book("Title", "Author", "4444444444", List.of("Genre"));
        repository.save(book);
        book.setTitle("Updated");
        repository.save(book);
        assertEquals("Updated", repository.findById(book.getId()).orElseThrow().getTitle());
        assertTrue(repository.delete(book));
    }

    @Test
    void runtimeRoleCannotChangeSchemaOrLiquibaseMetadata() throws SQLException {
        try (Connection connection = source("library_app", APP_PASSWORD).getConnection()) {
            for (String sql : List.of("CREATE TABLE forbidden(id int)", "TRUNCATE books",
                    "DELETE FROM databasechangelog", "UPDATE databasechangeloglock SET locked = false",
                    "CREATE ROLE forbidden_role")) {
                try (var statement = connection.createStatement()) {
                    SQLException failure = assertThrows(SQLException.class, () -> statement.execute(sql));
                    assertEquals("42501", failure.getSQLState(), sql);
                }
            }
        }
    }
}
