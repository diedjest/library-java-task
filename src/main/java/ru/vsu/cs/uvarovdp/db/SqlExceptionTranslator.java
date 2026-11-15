package ru.vsu.cs.uvarovdp.db;

import org.postgresql.util.PSQLException;
import ru.vsu.cs.uvarovdp.ex.AppException;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleException;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleType;
import ru.vsu.cs.uvarovdp.ex.RepositoryException;
import ru.vsu.cs.uvarovdp.ex.ValidationException;

import java.sql.SQLException;

public final class SqlExceptionTranslator {
    private SqlExceptionTranslator() {
    }

    public static AppException translate(String operation, SQLException failure) {
        for (SQLException error = failure; error != null; error = error.getNextException()) {
            if (error instanceof PSQLException postgres && postgres.getServerErrorMessage() != null) {
                String constraint = postgres.getServerErrorMessage().getConstraint();
                if ("23505".equals(error.getSQLState()) && "uq_books_isbn".equals(constraint)) {
                    return withCause(new BusinessRuleException(BusinessRuleType.DUPLICATE_ISBN,
                            "Книга с таким ISBN уже есть в каталоге"), failure);
                }
                if ("23514".equals(error.getSQLState())) {
                    if ("ck_books_status".equals(constraint)) {
                        return withCause(new ValidationException("Недопустимый статус книги"), failure);
                    }
                    if ("ck_books_borrower".equals(constraint)) {
                        return withCause(new ValidationException("Статус книги не соответствует данным читателя"), failure);
                    }
                    if (constraint != null && (constraint.startsWith("ck_book_") || constraint.startsWith("ck_genre_"))) {
                        return withCause(new ValidationException("Данные книги или жанров нарушают правила каталога"), failure);
                    }
                }
                if ("23505".equals(error.getSQLState()) && "uq_book_genres_name".equals(constraint)) {
                    return withCause(new ValidationException("Жанры не должны повторяться"), failure);
                }
            }
        }
        return new RepositoryException(operation + ": " + failure.getMessage(), failure);
    }

    private static <T extends AppException> T withCause(T exception, SQLException cause) {
        exception.initCause(cause);
        return exception;
    }
}
