package tr.edu.iyte.esgfx.web.controller;

import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import tr.edu.iyte.esgfx.api.InvalidConfigurationException;
import tr.edu.iyte.esgfx.api.SamplerUnavailableException;
import tr.edu.iyte.esgfx.web.service.InvalidModelException;

/**
 * Turns what a request handler throws into the answers the page reads.
 *
 * <p>A request that cannot be served because of what it carries is a 400 with
 * a message in {@code error}; a product configuration that the feature model
 * does not allow is a 400 with {@code valid: false} and its {@code errors}.
 * Anything else is a fault of the server: it is logged, and answered in the
 * same shape without the internal message.
 */
@RestControllerAdvice
class ApiErrors {

    private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

    static ResponseEntity<Map<String, Object>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }

    static ResponseEntity<Map<String, Object>> unavailable(String message) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", message));
    }

    @ExceptionHandler({InvalidModelException.class, IllegalArgumentException.class,
            SamplerUnavailableException.class})
    ResponseEntity<Map<String, Object>> refused(RuntimeException e) {
        return badRequest(String.valueOf(e.getMessage()));
    }

    @ExceptionHandler(InvalidConfigurationException.class)
    ResponseEntity<Map<String, Object>> invalidConfiguration(InvalidConfigurationException e) {
        return ResponseEntity.badRequest().body(Map.of("valid", false, "errors", e.getErrors()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> unreadable(HttpMessageNotReadableException e) {
        return badRequest("The request could not be read: it is not the JSON this address expects.");
    }

    @ExceptionHandler(RejectedExecutionException.class)
    ResponseEntity<Map<String, Object>> busy(RejectedExecutionException e) {
        return unavailable("The server is busy generating for other requests. Try again in a moment.");
    }

    /** One request needed more memory than there was; the others go on. */
    @ExceptionHandler(OutOfMemoryError.class)
    ResponseEntity<Map<String, Object>> outOfMemory(OutOfMemoryError e) {
        LOG.error("A request ran out of memory", e);
        return unavailable("The server did not have the memory for this request. "
                + "Try a smaller sample, or again in a moment.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> fault(Exception e) {
        LOG.error("A request failed", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "The server could not process the request."));
    }
}
