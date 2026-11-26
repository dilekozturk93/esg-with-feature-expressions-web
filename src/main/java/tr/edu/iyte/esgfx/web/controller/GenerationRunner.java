package tr.edu.iyte.esgfx.web.controller;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;

/**
 * Runs a generation under a time limit that actually ends it.
 *
 * <p>A limit that only stops waiting leaves the computation running: it keeps a
 * core busy and keeps everything it has built reachable, so a few abandoned
 * requests are enough to exhaust the heap. Here a request that runs out of time
 * has its worker interrupted, and the engine checks for that inside its long
 * loops (walking the configuration space, generating product after product),
 * so the work stops within one iteration and what it held becomes garbage.
 */
@Component
public class GenerationRunner {

    private final ExecutorService executor = Executors.newCachedThreadPool(new GenerationThreads());

    /**
     * @throws TimeoutException if the work did not finish in time; it has been
     *         interrupted and stops at its next check
     * @throws ExecutionException carrying whatever the work itself threw
     */
    public <T> T run(Callable<T> work, long timeoutSeconds)
            throws TimeoutException, ExecutionException, InterruptedException {
        Future<T> future = executor.submit(work);
        try {
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } finally {
            // A no-op once the work has finished; otherwise the request is over
            // (timed out, or its own thread interrupted) and nobody wants the result.
            future.cancel(true);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    private static final class GenerationThreads implements ThreadFactory {

        private final AtomicInteger count = new AtomicInteger();

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "generation-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
