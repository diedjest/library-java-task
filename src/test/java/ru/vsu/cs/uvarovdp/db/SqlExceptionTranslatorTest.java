package ru.vsu.cs.uvarovdp.db;

import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import ru.vsu.cs.uvarovdp.ex.*;

import java.sql.BatchUpdateException;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

class SqlExceptionTranslatorTest {
    private PSQLException constraintError(String state, String constraint) {
        return new PSQLException(new ServerErrorMessage(
                "SERROR\0C" + state + "\0n" + constraint + "\0Mconstraint failed\0\0"));
    }

    @Test
    void shouldTranslateDuplicateIsbnAndKeepCause() {
        SQLException cause = constraintError("23505", "uq_books_isbn");
        BusinessRuleException error = assertInstanceOf(BusinessRuleException.class,
                SqlExceptionTranslator.translate("save", cause));
        assertEquals(BusinessRuleType.DUPLICATE_ISBN, error.getType());
        assertSame(cause, error.getCause());
    }

    @Test
    void shouldTranslateBothCheckConstraints() {
        for (String constraint : new String[]{"ck_books_status", "ck_books_borrower",
                "ck_book_has_genres", "ck_book_title", "ck_genre_position"}) {
            SQLException cause = constraintError("23514", constraint);
            AppException error = SqlExceptionTranslator.translate("save", cause);
            assertInstanceOf(ValidationException.class, error);
            assertSame(cause, error.getCause());
            assertFalse(error.getMessage().contains("constraint failed"));
        }
    }

    @Test
    void shouldTranslateDuplicateGenre() {
        SQLException cause = constraintError("23505", "uq_book_genres_name");
        AppException error = SqlExceptionTranslator.translate("save", cause);
        assertInstanceOf(ValidationException.class, error);
        assertSame(cause, error.getCause());
    }

    @Test
    void shouldUnwrapBatchFailureWithoutLosingOriginalCause() {
        BatchUpdateException batch = new BatchUpdateException();
        batch.setNextException(constraintError("23514", "ck_books_borrower"));
        AppException error = SqlExceptionTranslator.translate("save", batch);
        assertInstanceOf(ValidationException.class, error);
        assertSame(batch, error.getCause());
    }

    @Test
    void shouldNotMisclassifyOtherConstraintsOrConnectionErrors() {
        for (SQLException cause : new SQLException[]{constraintError("23505", "other_unique"),
                constraintError("23514", "other_check"), new SQLException("connection failed", "08006")}) {
            AppException error = SqlExceptionTranslator.translate("save", cause);
            assertInstanceOf(RepositoryException.class, error);
            assertSame(cause, error.getCause());
        }
    }
}
