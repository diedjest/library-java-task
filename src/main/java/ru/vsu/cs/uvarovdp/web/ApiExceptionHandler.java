package ru.vsu.cs.uvarovdp.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleException;
import ru.vsu.cs.uvarovdp.ex.BusinessRuleType;
import ru.vsu.cs.uvarovdp.ex.ConcurrentUpdateException;
import ru.vsu.cs.uvarovdp.ex.NotFoundException;
import ru.vsu.cs.uvarovdp.ex.ValidationException;

import java.util.Comparator;
import java.util.List;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ValidationException.class)
    ProblemDetail handleValidation(ValidationException exception) {
        return problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", exception.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail handleNotFound(NotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "BOOK_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(ConcurrentUpdateException.class)
    ProblemDetail handleConcurrentUpdate(ConcurrentUpdateException exception) {
        return problem(HttpStatus.CONFLICT, "CONCURRENT_UPDATE", exception.getMessage());
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail handleBusinessRule(BusinessRuleException exception) {
        BusinessRuleType rule = exception.getType();
        HttpStatus status = rule == BusinessRuleType.EMPTY_BORROWER_NAME ? HttpStatus.BAD_REQUEST : HttpStatus.CONFLICT;
        return problem(status, rule.name(), exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception exception) {
        LOG.error("Ошибка обработки HTTP-запроса", exception);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Не удалось выполнить запрос");
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body, HttpHeaders headers,
                                                             HttpStatusCode status, WebRequest request) {
        ProblemDetail response = switch (exception) {
            case MethodArgumentNotValidException invalid -> validationProblem(invalid);
            case HttpMessageNotReadableException ignored ->
                    problem(status, "INVALID_REQUEST_BODY", "Проверьте JSON и типы полей запроса");
            case MethodArgumentTypeMismatchException mismatch ->
                    problem(status, "INVALID_PARAMETER", "Недопустимое значение параметра " + mismatch.getName());
            default -> frameworkProblem(exception, status);
        };
        return super.handleExceptionInternal(exception, response, headers, status, request);
    }

    private static ProblemDetail validationProblem(MethodArgumentNotValidException exception) {
        List<FieldViolation> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                .sorted(Comparator.comparing(FieldViolation::field))
                .toList();
        ProblemDetail response = problem(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Проверьте поля запроса");
        response.setProperty("errors", errors);
        return response;
    }

    private static ProblemDetail frameworkProblem(Exception exception, HttpStatusCode status) {
        if (status.is5xxServerError()) {
            LOG.error("Ошибка обработки HTTP-запроса", exception);
            return problem(status, "INTERNAL_ERROR", "Не удалось выполнить запрос");
        }
        String detail = switch (status.value()) {
            case 404 -> "Запрошенный адрес не найден";
            case 405 -> "HTTP-метод для этого адреса не поддерживается";
            case 406 -> "Запрошенный формат ответа не поддерживается";
            case 415 -> "Формат тела запроса не поддерживается";
            default -> "Проверьте HTTP-запрос";
        };
        return problem(status, "HTTP_" + status.value(), detail);
    }

    private static ProblemDetail problem(HttpStatusCode status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }

    private record FieldViolation(String field, String message) {
    }
}
