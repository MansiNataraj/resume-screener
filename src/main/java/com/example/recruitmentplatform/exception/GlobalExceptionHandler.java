package com.example.recruitmentplatform.exception;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static com.example.recruitmentplatform.exception.ApiExceptions.AiScreeningException;
import static com.example.recruitmentplatform.exception.ApiExceptions.CandidateNotFoundException;
import static com.example.recruitmentplatform.exception.ApiExceptions.DuplicateEmailException;
import static com.example.recruitmentplatform.exception.ApiExceptions.EmailSendException;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidFileException;
import static com.example.recruitmentplatform.exception.ApiExceptions.InvalidRequestException;
import static com.example.recruitmentplatform.exception.ApiExceptions.JobDescriptionNotFoundException;
import static com.example.recruitmentplatform.exception.ApiExceptions.ReportNotFoundException;
import static com.example.recruitmentplatform.exception.ApiExceptions.ResumeNotFoundException;
import static com.example.recruitmentplatform.exception.ApiExceptions.ResumeTextExtractionException;
import static com.example.recruitmentplatform.exception.ApiExceptions.ScreeningBatchNotFoundException;

/**
 * Central place for turning exceptions into consistent JSON error responses.
 * Kept intentionally small - only handles the cases this application
 * currently produces. Unexpected exceptions fall through to a generic 500
 * so internal stack traces are never leaked to API clients (they're still
 * logged server-side).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({
            JobDescriptionNotFoundException.class,
            CandidateNotFoundException.class,
            ResumeNotFoundException.class,
            ReportNotFoundException.class,
            ScreeningBatchNotFoundException.class
    })
    public ResponseEntity<ApiError> handleNotFound(RuntimeException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), null);
    }

    @ExceptionHandler({
            InvalidFileException.class,
            ResumeTextExtractionException.class,
            DuplicateEmailException.class,
            InvalidRequestException.class
    })
    public ResponseEntity<ApiError> handleBadRequest(RuntimeException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleUploadTooLarge(MaxUploadSizeExceededException ex) {
        return build(HttpStatus.BAD_REQUEST, "Uploaded file exceeds the maximum allowed size", null);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiError> handleBadCredentials(BadCredentialsException ex) {
        return build(HttpStatus.UNAUTHORIZED, "Invalid email or password", null);
    }

    @ExceptionHandler(AiScreeningException.class)
    public ResponseEntity<ApiError> handleAiScreeningFailure(AiScreeningException ex) {
        return build(HttpStatus.BAD_GATEWAY, "AI screening failed: " + ex.getMessage(), null);
    }

    @ExceptionHandler(EmailSendException.class)
    public ResponseEntity<ApiError> handleEmailFailure(EmailSendException ex) {
        return build(HttpStatus.BAD_GATEWAY, ex.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return build(HttpStatus.BAD_REQUEST, "Validation failed", fieldErrors);
    }

    /**
     * @PreAuthorize denials throw this from inside the controller method
     * invocation, which would otherwise be swallowed by the generic
     * handleUnexpected() below and turned into a misleading 500. Rethrowing
     * it here lets it propagate out to Spring Security's own exception
     * handling (see SecurityConfig's exceptionHandling().accessDeniedHandler),
     * which is RestAccessDeniedHandler - the component actually meant to
     * produce the 403 response for this case.
     */
    @ExceptionHandler(AccessDeniedException.class)
    public void handleAccessDenied(AccessDeniedException ex) throws AccessDeniedException {
        throw ex;
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", null);
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message, Map<String, String> fieldErrors) {
        ApiError error = new ApiError(LocalDateTime.now(), status.value(), status.getReasonPhrase(), message, fieldErrors);
        return ResponseEntity.status(status).body(error);
    }
}
