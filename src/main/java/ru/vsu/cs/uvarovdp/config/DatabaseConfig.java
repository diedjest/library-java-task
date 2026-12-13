package ru.vsu.cs.uvarovdp.config;

import java.util.Objects;

public record DatabaseConfig(String url, String user, String password) {

    public DatabaseConfig {
        Objects.requireNonNull(url, "URL базы данных не может быть null");
        Objects.requireNonNull(user, "Пользователь базы данных не может быть null");
        Objects.requireNonNull(password, "Пароль базы данных не может быть null");
    }

    @Override
    public String toString() {
        return "DatabaseConfig[url=" + url + ", user=" + user + ", password=<redacted>]";
    }
}
