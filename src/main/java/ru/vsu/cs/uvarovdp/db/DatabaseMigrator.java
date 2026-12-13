package ru.vsu.cs.uvarovdp.db;

import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import ru.vsu.cs.uvarovdp.ex.RepositoryException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.Objects;

public class DatabaseMigrator {

    private final String changelog;

    private final DataSource dataSource;

    public DatabaseMigrator(DataSource dataSource, String changelog) {
        this.dataSource = Objects.requireNonNull(dataSource, "DataSource не может быть null");
        this.changelog = Objects.requireNonNull(changelog, "Changelog cannot be null");
        if (changelog.isBlank()) {
            throw new IllegalArgumentException("Changelog cannot be blank");
        }
    }

    public void migrate() {
        try (Connection connection = dataSource.getConnection()) {
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            try (Liquibase liquibase = new Liquibase(changelog, new ClassLoaderResourceAccessor(), database)) {
                liquibase.update();
            }
        } catch (Exception e) {
            throw new RepositoryException("Не удалось применить миграции базы данных: " + e.getMessage(), e);
        }
    }
}
