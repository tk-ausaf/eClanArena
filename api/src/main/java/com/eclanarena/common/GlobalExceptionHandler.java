package com.eclanarena.common;

import com.eclanarena.config.AppProperties;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final MediaType PROBLEM = MediaType.APPLICATION_PROBLEM_JSON;

    private final AppProperties props;

    public GlobalExceptionHandler(AppProperties props) {
        this.props = props;
    }

    public static Map<String, Object> problemBody(String baseUrl, HttpStatus status, String code, String detail,
                                                  List<ApiException.FieldError> fields) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", baseUrl + "/errors/" + code.toLowerCase().replace('_', '-'));
        body.put("title", status.getReasonPhrase());
        body.put("status", status.value());
        body.put("code", code);
        body.put("detail", detail);
        if (fields != null && !fields.isEmpty()) body.put("fields", fields);
        return body;
    }

    private ResponseEntity<Map<String, Object>> build(HttpStatus status, String code, String detail,
                                                      List<ApiException.FieldError> fields) {
        return ResponseEntity.status(status).contentType(PROBLEM)
                .body(problemBody(props.baseUrl(), status, code, detail, fields));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> api(ApiException e, jakarta.servlet.http.HttpServletRequest req) {
        if ("UNAUTHENTICATED".equals(e.code()) && req.getAttribute(com.eclanarena.auth.JwtCookieFilter.EXPIRED_ATTR) != null) {
            return build(e.status(), "TOKEN_EXPIRED", "Your session expired.", e.fields());
        }
        return build(e.status(), e.code(), e.getMessage(), e.fields());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        List<ApiException.FieldError> fields = e.getBindingResult().getFieldErrors().stream()
                .map(f -> new ApiException.FieldError(f.getField(), "VALIDATION_FAILED", f.getDefaultMessage()))
                .toList();
        String detail = fields.isEmpty() ? "Request is invalid." : fields.get(0).path() + ": " + fields.get(0).message();
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", detail, fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> constraint(ConstraintViolationException e) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", e.getMessage(), List.of());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, IllegalArgumentException.class})
    public ResponseEntity<Map<String, Object>> badInput(Exception e) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Request is invalid.", List.of());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, Object>> stale(OptimisticLockingFailureException e) {
        ApiException ex = ApiException.versionConflict();
        return build(ex.status(), ex.code(), ex.getMessage(), List.of());
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Map<String, Object>> duplicate(DuplicateKeyException e) {
        return build(HttpStatus.CONFLICT, "INVALID_STATE", "That already exists.", List.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> denied(AccessDeniedException e) {
        return build(HttpStatus.FORBIDDEN, "FORBIDDEN", "You don't have permission to do that.", List.of());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> tooBig(MaxUploadSizeExceededException e) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Images can be up to 2 MB.", List.of());
    }

    @ExceptionHandler({NoResourceFoundException.class})
    public ResponseEntity<Map<String, Object>> noRoute(Exception e) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "Not found.", List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> method(HttpRequestMethodNotSupportedException e) {
        return build(HttpStatus.METHOD_NOT_ALLOWED, "NOT_FOUND", "Method not allowed.", List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> unexpected(Exception e) {
        log.error("Unhandled error", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL", "Something went wrong.", List.of());
    }
}
