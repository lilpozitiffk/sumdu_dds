package ua.sumdu.traveler.error;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.sql.SQLException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import software.amazon.awssdk.core.exception.SdkException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private final MeterRegistry meters;

    public ApiExceptionHandler(MeterRegistry meters) {
        this.meters = meters;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> onBeanValidation(MethodArgumentNotValidException e) {
        List<String> details = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .toList();
        return error(HttpStatus.BAD_REQUEST, "Validation error", details);
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<Map<String, Object>> onValidation(ValidationException e) {
        return error(HttpStatus.BAD_REQUEST, "Validation error", e.getDetails());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> onUnreadable(HttpMessageNotReadableException e) {
        return error(HttpStatus.BAD_REQUEST, "Validation error", List.of("Malformed JSON or invalid field format"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> onTypeMismatch(MethodArgumentTypeMismatchException e) {
        return error(HttpStatus.BAD_REQUEST, "Validation error", List.of(e.getName() + ": invalid format"));
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Map<String, Object>> onNotFound(NotFoundException e) {
        return error(HttpStatus.NOT_FOUND, e.getMessage(), List.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> onNoRoute(NoResourceFoundException e) {
        return error(HttpStatus.NOT_FOUND, "Route not found", List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> onMethod(HttpRequestMethodNotSupportedException e) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed", List.of());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> onMediaType(HttpMediaTypeNotSupportedException e) {
        return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content-Type must be application/json", List.of());
    }

    @ExceptionHandler(VersionConflictException.class)
    public ResponseEntity<Map<String, Object>> onConflict(VersionConflictException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", "Conflict: " + e.getMessage());
        body.put("current_version", e.getCurrentVersion());
        body.put("message", "Reload the resource and apply your changes to the current version");
        body.put("timestamp", now());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(StateConflictException.class)
    public ResponseEntity<Map<String, Object>> onState(StateConflictException e) {
        return error(HttpStatus.CONFLICT, "Conflict: " + e.getMessage(), List.of());
    }

    @ExceptionHandler(SdkException.class)
    public ResponseEntity<Map<String, Object>> onStorage(SdkException e) {
        log.error("Photo storage error", e);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "Photo storage unavailable", List.of());
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<Map<String, Object>> onConcurrency(ConcurrencyFailureException e) {
        return serializationConflict(sqlState(e));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> onIntegrity(DataIntegrityViolationException e) {
        String state = sqlState(e);
        if ("23505".equals(state)) {
            countConflict(state);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("error", "Conflict: data was modified concurrently, retry the request");
            body.put("timestamp", now());
            return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
        }
        if (state != null && (state.startsWith("23") || state.startsWith("22"))) {
            return error(HttpStatus.BAD_REQUEST, "Validation error", List.of("Data violates database constraints"));
        }
        log.error("Unexpected database error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error", List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> onAny(Exception e) {
        String state = sqlState(e);
        if ("40001".equals(state) || "40P01".equals(state)) {
            return serializationConflict(state);
        }
        log.error("Unhandled error", e);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error", List.of());
    }

    private ResponseEntity<Map<String, Object>> serializationConflict(String state) {
        countConflict(state == null ? "40001" : state);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", "Conflict: transaction could not be serialized, retry the request");
        body.put("timestamp", now());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    private void countConflict(String state) {
        Counter.builder("traveler.db.conflicts")
                .tag("sqlstate", state)
                .register(meters)
                .increment();
    }

    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }

    private static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message, List<String> details) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", message);
        if (!details.isEmpty()) {
            body.put("details", details);
        }
        body.put("timestamp", now());
        return ResponseEntity.status(status).body(body);
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
