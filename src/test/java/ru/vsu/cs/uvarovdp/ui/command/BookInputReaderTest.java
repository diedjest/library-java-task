package ru.vsu.cs.uvarovdp.ui.command;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import ru.vsu.cs.uvarovdp.ex.AppException;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleException;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleType;
import ru.vsu.cs.uvarovdp.ex.NotFoundException;
import ru.vsu.cs.uvarovdp.ex.RepositoryException;
import ru.vsu.cs.uvarovdp.ex.ValidationException;
import ru.vsu.cs.uvarovdp.service.LibraryService;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookInputReaderTest {
    private static final String DEFAULT_ISBN = "9785446109609";
    private static final String VALID_ISBN = "9785750200641";
    private static final UUID BOOK_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    enum Mode { ADD, ADD_WITH_DEFAULT, EDIT }

    private final LibraryService service = mock(LibraryService.class);
    private final ConsoleInput input = mock(ConsoleInput.class);
    private final BookInputReader reader = new BookInputReader(service, input);

    @ParameterizedTest
    @EnumSource(Mode.class)
    void repositoryFailureEscapesUnchangedWithoutRetry(Mode mode) {
        assertNoRetry(mode, new RepositoryException("Database unavailable", new IllegalStateException("offline")));
    }

    @ParameterizedTest
    @EnumSource(Mode.class)
    void otherApplicationFailureEscapesUnchangedWithoutRetry(Mode mode) {
        assertNoRetry(mode, new NotFoundException("Book missing"));
    }

    @ParameterizedTest
    @EnumSource(Mode.class)
    void otherBusinessRuleEscapesUnchangedWithoutRetry(Mode mode) {
        assertNoRetry(mode, new BusinessRuleException(BusinessRuleType.BOOK_NOT_AVAILABLE, "Unavailable"));
    }

    @ParameterizedTest
    @EnumSource(Mode.class)
    void invalidThenValidIsbnRetries(Mode mode) {
        assertRetries(mode, "invalid", new ValidationException("Invalid ISBN"));
    }

    @ParameterizedTest
    @EnumSource(Mode.class)
    void duplicateThenValidIsbnRetries(Mode mode) {
        assertRetries(mode, DEFAULT_ISBN,
                new BusinessRuleException(BusinessRuleType.DUPLICATE_ISBN, "Duplicate ISBN"));
    }

    private void assertNoRetry(Mode mode, AppException failure) {
        stubInput(mode, DEFAULT_ISBN);
        doThrow(failure).when(service).checkIsbnAvailable(DEFAULT_ISBN, excludedId(mode));

        assertSame(failure, assertThrows(AppException.class, () -> read(mode)));

        InOrder order = inOrder(input, service);
        verifyRead(order, mode);
        order.verify(service).checkIsbnAvailable(DEFAULT_ISBN, excludedId(mode));
        verifyNoMoreInteractions(input, service);
    }

    private void assertRetries(Mode mode, String rejectedIsbn, AppException failure) {
        stubInput(mode, rejectedIsbn);
        doThrow(failure).when(service).checkIsbnAvailable(rejectedIsbn, excludedId(mode));

        assertEquals(VALID_ISBN, read(mode));

        InOrder order = inOrder(input, service);
        verifyRead(order, mode);
        order.verify(service).checkIsbnAvailable(rejectedIsbn, excludedId(mode));
        verifyRead(order, mode);
        order.verify(service).checkIsbnAvailable(VALID_ISBN, excludedId(mode));
        verifyNoMoreInteractions(input, service);
    }

    private void stubInput(Mode mode, String first) {
        if (mode == Mode.ADD) {
            when(input.readLine(anyString())).thenReturn(first, VALID_ISBN);
        } else {
            when(input.readWithDefault(anyString(), eq(DEFAULT_ISBN))).thenReturn(first, VALID_ISBN);
        }
    }

    private void verifyRead(InOrder order, Mode mode) {
        if (mode == Mode.ADD) {
            order.verify(input).readLine(anyString());
        } else {
            order.verify(input).readWithDefault(anyString(), eq(DEFAULT_ISBN));
        }
    }

    private UUID excludedId(Mode mode) {
        return mode == Mode.EDIT ? BOOK_ID : null;
    }

    private String read(Mode mode) {
        return switch (mode) {
            case ADD -> reader.readIsbnForAdd(null);
            case ADD_WITH_DEFAULT -> reader.readIsbnForAdd(DEFAULT_ISBN);
            case EDIT -> reader.readIsbnForEdit(DEFAULT_ISBN, BOOK_ID);
        };
    }
}
