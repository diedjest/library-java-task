package ru.vsu.cs.uvarovdp.config;

import java.util.Map;
import java.util.Objects;

public final class ConfigReader {
    public static final String DEFAULT_CHANGELOG = "db/changelog/db.changelog-master.yaml";
    private final Map<String, String> environment;

    public ConfigReader(Map<String, String> environment) {
        this.environment = Map.copyOf(Objects.requireNonNull(environment));
    }

    public DatabaseConfig readDatabaseConfig() {
        return new DatabaseConfig(
                valueOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/library"),
                valueOrDefault("DB_USER", "library_app"),
                required("DB_PASSWORD")
        );
    }

    public DatabaseConfig readMigrationConfig() {
        return new DatabaseConfig(
                valueOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/library"),
                valueOrDefault("DB_MIGRATION_USER", "library_migrator"),
                required("DB_MIGRATION_PASSWORD")
        );
    }

    private String required(String name) {
        String value = environment.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Set environment variable " + name);
        }
        return value;
    }

    public String readChangelog() {
        return valueOrDefault("DB_CHANGELOG", DEFAULT_CHANGELOG);
    }

    private String valueOrDefault(String name, String defaultValue) {
        String value = environment.get(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
