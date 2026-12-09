package tr.edu.iyte.esgfx.web.controller;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Runs what a request needs besides generation under a time limit: loading
 * a model and counting its products, checking a product configuration, and
 * writing a feature model as UVL.
 *
 * <p>These are short for the models the tool is meant for, but the count of
 * a large model without a model counter is a walk over its products, and a
 * request must not hold a thread for as long as a file can make it. They do
 * not wait behind the generations, which have a queue of their own.
 */
@Component
class ModelLoadRunner {

    /** The same as a generation over several products: a large model on a small server needs it. */
    static final long LOAD_TIMEOUT_SECONDS = 300;

    /** For a check of one configuration and for a translation, which are over in a moment. */
    static final long SHORT_TIMEOUT_SECONDS = 60;

    private final GenerationRunner runner;

    ModelLoadRunner(GenerationRunner runner) {
        this.runner = runner;
    }

    ResponseEntity<?> respond(Callable<?> load) {
        return respond(load, "Loading the model", LOAD_TIMEOUT_SECONDS);
    }

    /** @param what the work as the message names it, such as {@code Checking the configuration} */
    ResponseEntity<?> respond(Callable<?> work, String what, long timeoutSeconds) {
        try {
            return ResponseEntity.ok(runner.runLoad(work, timeoutSeconds));
        } catch (TimeoutException e) {
            return ApiErrors.unavailable(what + " timed out after " + timeoutSeconds + " seconds");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ApiErrors.unavailable(what + " was interrupted");
        } catch (ExecutionException e) {
            // Refusals and faults are answered in one place: ApiErrors.
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(e.getCause());
        }
    }
}
