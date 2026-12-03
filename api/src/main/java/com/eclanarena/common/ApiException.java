package com.eclanarena.common;

import org.springframework.http.HttpStatus;

import java.util.List;

/** Business error rendered as application/problem+json with a stable code. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final List<FieldError> fields;

    public record FieldError(String path, String code, String message) {}

    public ApiException(HttpStatus status, String code, String detail) {
        this(status, code, detail, List.of());
    }

    public ApiException(HttpStatus status, String code, String detail, List<FieldError> fields) {
        super(detail);
        this.status = status;
        this.code = code;
        this.fields = fields;
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
    public List<FieldError> fields() { return fields; }

    public static ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found.");
    }

    public static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You don't have permission to do that.");
    }

    public static ApiException forbidden(String detail) {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", detail);
    }

    public static ApiException unauthenticated() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Please log in.");
    }

    public static ApiException conflict(String code, String detail) {
        return new ApiException(HttpStatus.CONFLICT, code, detail);
    }

    public static ApiException invalidState(String detail) {
        return new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", detail);
    }

    public static ApiException versionConflict() {
        return new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                "Someone else changed this just now. Reload and try again.");
    }

    public static ApiException validation(String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", detail);
    }

    public static ApiException unprocessable(String code, String detail, String path) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, detail,
                path == null ? List.of() : List.of(new FieldError(path, code, detail)));
    }
}
