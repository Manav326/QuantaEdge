package com.quantaedge.api;

import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {
  private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler(InstitutionTenantContextService.InvalidInstitutionContextException.class)
  public ResponseEntity<Map<String,String>> institutionContext(
      InstitutionTenantContextService.InvalidInstitutionContextException ex) {
    return ResponseEntity.status(ex.statusCode())
        .body(Map.of("error", ex.errorCode(), "message", ex.getMessage()));
  }

  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<Map<String,String>> responseStatus(ResponseStatusException ex) {
    String message=ex.getReason();
    if(message==null || message.isBlank()) message=ex.getStatusCode().toString();
    return ResponseEntity.status(ex.getStatusCode())
        .body(Map.of("error","HTTP_"+ex.getStatusCode().value(),"message",message));
  }

  @ExceptionHandler({
    NoResourceFoundException.class,
    NoHandlerFoundException.class,
    HttpRequestMethodNotSupportedException.class,
    HttpMediaTypeNotSupportedException.class,
    ErrorResponseException.class
  })
  public ResponseEntity<Map<String,String>> springMvcErrorResponse(Exception ex) {
    ErrorResponse err = (ErrorResponse) ex;
    int statusCode = err.getStatusCode().value();
    String message = err.getBody() != null && err.getBody().getDetail() != null
        ? err.getBody().getDetail()
        : err.getStatusCode().toString();
    return ResponseEntity.status(err.getStatusCode())
        .body(Map.of("error","HTTP_"+statusCode,"message",message));
  }

  @ExceptionHandler(LessonNotFoundException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public Map<String,String> lessonNotFound(LessonNotFoundException ex){return Map.of("error","LESSON_NOT_FOUND","message",ex.getMessage());}

  @ExceptionHandler(SecurityException.class)
  public ResponseEntity<Map<String,String>> security(SecurityException ex){
    String message=ex.getMessage()==null?"Access denied":ex.getMessage();
    boolean unauthenticated="Authentication required".equalsIgnoreCase(message)
        || message.startsWith("Session expired");
    HttpStatus status=unauthenticated?HttpStatus.UNAUTHORIZED:HttpStatus.FORBIDDEN;
    return ResponseEntity.status(status)
        .body(Map.of("error",unauthenticated?"UNAUTHENTICATED":"FORBIDDEN","message",message));
  }

  @ExceptionHandler(TutorUnavailableException.class)
  @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
  public Map<String,String> tutorUnavailable(TutorUnavailableException ex){return Map.of("error","TUTOR_UNAVAILABLE","message",ex.getMessage());}

  @ExceptionHandler(TutorProviderException.class)
  @ResponseStatus(HttpStatus.BAD_GATEWAY)
  public Map<String,String> tutorProvider(TutorProviderException ex){return Map.of("error","TUTOR_PROVIDER_ERROR","message",ex.getMessage());}

  @ExceptionHandler({
    IllegalArgumentException.class,
    IllegalStateException.class,
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String,String> badRequest(Exception ex){
    String message = ex instanceof HttpMessageNotReadableException
        ? "Malformed or unreadable JSON request body."
        : ex instanceof MethodArgumentTypeMismatchException
            ? "Invalid parameter format."
            : ex.getMessage() == null ? "Invalid request." : ex.getMessage();
    return Map.of("error","BAD_REQUEST","message",message);
  }

  @ExceptionHandler(EmptyResultDataAccessException.class)
  @ResponseStatus(HttpStatus.NOT_FOUND)
  public Map<String,String> notFound(EmptyResultDataAccessException ex) {
    return Map.of("error","NOT_FOUND","message","Requested record was not found.");
  }

  @ExceptionHandler(DuplicateKeyException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String,String> duplicateKey(DuplicateKeyException ex) {
    LOGGER.warn("Database uniqueness conflict: {}", ex.getMessage());
    return Map.of("error","CONFLICT","message","A conflicting record already exists.");
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String,String> dataIntegrity(DataIntegrityViolationException ex) {
    LOGGER.warn("Database integrity violation: {}", ex.getMessage());
    return Map.of("error","DATA_INTEGRITY_VIOLATION","message","The requested operation violates data constraints.");
  }

  @ExceptionHandler(DataAccessException.class)
  @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
  public Map<String,String> dataAccess(DataAccessException ex) {
    LOGGER.error("Unhandled database error", ex);
    return Map.of("error","DATABASE_ERROR","message","A database error occurred while processing the request.");
  }

  @ExceptionHandler(Exception.class)
  @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
  public Map<String,String> unexpected(Exception ex) {
    LOGGER.error("Unhandled server error", ex);
    return Map.of("error","INTERNAL_SERVER_ERROR","message","An unexpected server error occurred.");
  }
}
