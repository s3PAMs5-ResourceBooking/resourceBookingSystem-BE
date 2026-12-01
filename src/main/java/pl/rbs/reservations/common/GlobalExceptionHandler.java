package pl.rbs.reservations.common;

import jakarta.persistence.OptimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.net.URI;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wszystkie błędy API w formacie Problem Details (RFC 9457) z dodatkowym polem {@code code}.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String ERROR_TYPE_BASE = "https://reservations.local/errors/";
    static final String VALIDATION_ERROR = ErrorCodes.VALIDATION_ERROR;
    /** SQLSTATE naruszenia więzów wykluczenia (EXCLUDE USING gist). */
    static final String EXCLUSION_VIOLATION = "23P01";

    @ExceptionHandler(ApiException.class)
    public ProblemDetail handleApiException(ApiException ex) {
        ProblemDetail problem = problem(ex.getStatus(), ex.getCode(), ex.getTitle(), ex.getMessage());
        ex.getProperties().forEach(problem::setProperty);
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, VALIDATION_ERROR,
                "Niepoprawne dane wejściowe", "Żądanie zawiera niepoprawne pola.");
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::toFieldError)
                .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ProblemDetail handleMethodValidation(HandlerMethodValidationException ex) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, VALIDATION_ERROR,
                "Niepoprawne dane wejściowe", "Żądanie zawiera niepoprawne parametry.");
        List<Map<String, String>> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> Map.of(
                                "field", String.valueOf(result.getMethodParameter().getParameterName()),
                                "message", String.valueOf(error.getDefaultMessage()))))
                .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ProblemDetail handleMalformed(Exception ex) {
        return problem(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST,
                "Niepoprawne żądanie", "Nie udało się odczytać żądania: " + ex.getMessage());
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    public ProblemDetail handleOptimisticLock(Exception ex) {
        return problem(HttpStatus.CONFLICT, ErrorCodes.CONCURRENT_MODIFICATION, "Równoległa modyfikacja",
                "Obiekt został w międzyczasie zmieniony przez innego użytkownika. Odśwież dane i spróbuj ponownie.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex) {
        if (isExclusionViolation(ex)) {
            return problem(HttpStatus.CONFLICT, ErrorCodes.RESERVATION_CONFLICT, "Termin jest już zajęty",
                    "Zasób jest zarezerwowany w wybranym przedziale czasu.");
        }
        log.warn("Naruszenie integralności danych", ex);
        return problem(HttpStatus.CONFLICT, ErrorCodes.DATA_INTEGRITY, "Konflikt danych",
                "Operacja narusza ograniczenia integralności danych.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Brak uprawnień",
                "Nie masz uprawnień do wykonania tej operacji.");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail handleUploadTooLarge(MaxUploadSizeExceededException ex) {
        return problem(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "Plik jest za duży",
                "Przesłany plik przekracza dopuszczalny rozmiar.");
    }

    /**
     * Czy wyjątek (lub któraś z jego przyczyn) to naruszenie więzów wykluczenia PostgreSQL.
     */
    public static boolean isExclusionViolation(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    static ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(ERROR_TYPE_BASE + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setTitle(title);
        problem.setProperty("code", code);
        return problem;
    }

    private static Map<String, String> toFieldError(FieldError error) {
        return Map.of(
                "field", error.getField(),
                "message", String.valueOf(error.getDefaultMessage()));
    }
}
