package ru.vsu.cs.uvarovdp.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Тестирование DatabaseConfig")
class DatabaseConfigTest {

    @Test
    void shouldReadConfiguredChangelogAndUseDefaultForBlank() {
        assertEquals("custom.yaml", new ConfigReader(Map.of("DB_CHANGELOG", "custom.yaml")).readChangelog());
        assertEquals(ConfigReader.DEFAULT_CHANGELOG, new ConfigReader(Map.of()).readChangelog());
        assertEquals(ConfigReader.DEFAULT_CHANGELOG,
                new ConfigReader(Map.of("DB_CHANGELOG", "  ")).readChangelog());
    }

    @Test
    @DisplayName("Без переменных окружения используются значения по умолчанию")
    void shouldUseDefaultsWhenEnvironmentIsEmpty() {
        DatabaseConfig config = new ConfigReader(Map.of()).readDatabaseConfig();

        assertEquals("jdbc:postgresql://localhost:5432/library", config.url());
        assertEquals("library", config.user());
        assertEquals("library", config.password());
    }

    @Test
    @DisplayName("Переменные окружения переопределяют значения по умолчанию")
    void shouldReadValuesFromEnvironment() {
        DatabaseConfig config = new ConfigReader(Map.of(
                "DB_URL", "jdbc:postgresql://db:5432/other",
                "DB_USER", "reader",
                "DB_PASSWORD", "secret"
        )).readDatabaseConfig();

        assertEquals("jdbc:postgresql://db:5432/other", config.url());
        assertEquals("reader", config.user());
        assertEquals("secret", config.password());
    }

    @Test
    @DisplayName("Пустые переменные окружения заменяются значениями по умолчанию")
    void shouldFallBackToDefaultsForBlankValues() {
        DatabaseConfig config = new ConfigReader(Map.of("DB_URL", "  ", "DB_USER", "", "DB_PASSWORD", " ")).readDatabaseConfig();

        assertEquals("jdbc:postgresql://localhost:5432/library", config.url());
        assertEquals("library", config.user());
        assertEquals("library", config.password());
    }

    @Test
    @DisplayName("Конструктор отклоняет null")
    void shouldRejectNullValues() {
        assertThrows(NullPointerException.class, () -> new DatabaseConfig(null, "user", "password"));
        assertThrows(NullPointerException.class, () -> new DatabaseConfig("url", null, "password"));
        assertThrows(NullPointerException.class, () -> new DatabaseConfig("url", "user", null));
    }

    @Test
    void shouldHidePasswordInConfigDescription() {
        DatabaseConfig config = new ConfigReader(Map.of("DB_PASSWORD", "private-password")).readDatabaseConfig();
        org.junit.jupiter.api.Assertions.assertFalse(config.toString().contains("private-password"));
    }
}
