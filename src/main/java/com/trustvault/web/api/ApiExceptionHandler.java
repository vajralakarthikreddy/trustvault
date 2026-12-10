package com.trustvault.web.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import com.trustvault.common.BadRequestException;
import com.trustvault.common.ConflictException;
import com.trustvault.common.ForbiddenException;
import com.trustvault.common.NotFoundException;
import com.trustvault.web.api.ApiDtos.ErrorDto;

/**
 * JSON errors for the API. Bodies are short and generic: no stack traces, no exception
 * class names, no hint whether a document id exists.
 */
@RestControllerAdvice(basePackages = "com.trustvault.web.api")
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ErrorDto> notFound(NotFoundException e) {
        return error(HttpStatus.NOT_FOUND, "not_found", e.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorDto> forbidden(ForbiddenException e) {
        return error(HttpStatus.FORBIDDEN, "forbidden", e.getMessage());
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorDto> badRequest(BadRequestException e) {
        return error(HttpStatus.BAD_REQUEST, "bad_request", e.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorDto> conflict(ConflictException e) {
        return error(HttpStatus.CONFLICT, "conflict", e.getMessage());
    }

    /** Malformed JSON, wrong types (e.g. {"email":{"$ne":null}}), missing parameters. */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class,
            MissingServletRequestParameterException.class, MissingServletRequestPartException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorDto> malformed(Exception e) {
        return error(HttpStatus.BAD_REQUEST, "bad_request", "The request was not understood.");
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorDto> unavailable(DataAccessException e) {
        log.error("Database error while handling an API request", e);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "unavailable", "Please try again shortly.");
    }

    private static ResponseEntity<ErrorDto> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ErrorDto(code, message));
    }
}
