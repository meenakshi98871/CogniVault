package com.cognivault;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

        private static final Logger log =
        LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleInvalidRequest(
            IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(
                Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler({RestClientException.class, ExternalServiceException.class})
    public ResponseEntity<Map<String, String>> handleExternalServiceFailure(
            RuntimeException exception) {
        String message = exception instanceof ExternalServiceException
                && exception.getMessage() != null
                ? exception.getMessage()
                : "An AI service could not be reached. Check that Ollama and the memory summarizer are running.";
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(
                Map.of("message", message));
    }

    @ExceptionHandler(DataAccessException.class)
public ResponseEntity<Map<String, String>> handleDatabaseFailure(
        DataAccessException exception) {

    log.error("Database operation failed:", exception);

    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
            Map.of("message", "The database is temporarily unavailable."));
}

    @ExceptionHandler(Exception.class)
public ResponseEntity<Map<String, String>> handleUnexpectedFailure(
        Exception exception) {

    log.error("Unexpected workflow execution failure:", exception);

    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
            Map.of("message", "CogniVault could not complete the request."));
}
}