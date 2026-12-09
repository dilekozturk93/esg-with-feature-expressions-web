package tr.edu.iyte.esgfx.web.controller;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;

/**
 * Runs a generation, or the loading of a model, under a time limit that
 * actually ends it.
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

    /**
     * One generation runs at a time. The engine keeps working data that
     * generations share (its shortest-path cache is one map for all of them),
     * so two that ran together failed now and then with a
     * ConcurrentModificationException, or did not end at all; a generation
     * over a large model also takes a large part of the heap for itself.
     * Run one after the other they give the suites of the records. A few
     * requests may wait their turn, for a short time; the rest are told that
     * the server is busy.
     */
    private static final int GENERATIONS_AT_ONCE = 1;
    private static final int GENERATIONS_WAITING = 8;

    /** How long a request waits for its turn before it is told the server is busy. */
    static final long MAX_WAIT_SECONDS = 30;

    /** Loading a model is short and light, so many more may run and wait. */
    private static final int LOADS_AT_ONCE = Math.max(4, 2 * Runtime.getRuntime().availableProcessors());
    private static final int LOADS_WAITING = 32;

    private final ExecutorService generations = boundedPool("generation", GENERATIONS_AT_ONCE, GENERATIONS_WAITING);
    private final ExecutorService loads = boundedPool("model-load", LOADS_AT_ONCE, LOADS_WAITING);

    /** A pool of a fixed size with a short queue; idle workers end after a minute. */
    private static ExecutorService boundedPool(String name, int workers, int waiting) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(workers, workers, 60, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(waiting), new NamedThreads(name));
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    /**
     * @throws TimeoutException if the work did not finish in time; it has been
     *         interrupted and stops at its next check
     * @throws ExecutionException carrying whatever the work itself threw
     * @throws RejectedExecutionException if the work could not start: the queue is full, or
     *         its turn did not come in {@link #MAX_WAIT_SECONDS} seconds
     */
    public <T> T run(Callable<T> work, long timeoutSeconds)
            throws TimeoutException, ExecutionException, InterruptedException {
        return run(generations, work, timeoutSeconds);
    }

    /** The same for loading a model, which does not wait behind the generations. */
    public <T> T runLoad(Callable<T> work, long timeoutSeconds)
            throws TimeoutException, ExecutionException, InterruptedException {
        return run(loads, work, timeoutSeconds);
    }

    private static <T> T run(ExecutorService executor, Callable<T> work, long timeoutSeconds)
            throws TimeoutException, ExecutionException, InterruptedException {
        // The time limit is for the work, not for the wait before it: it
        // starts when a worker takes the work up.
        CountDownLatch started = new CountDownLatch(1);
        Future<T> future = executor.submit(() -> {
            started.countDown();
            return work.call();
        });
        try {
            if (!started.await(MAX_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new RejectedExecutionException("no worker became free in " + MAX_WAIT_SECONDS + " seconds");
            }
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } finally {
            // A no-op once the work has finished; otherwise the request is over
            // (timed out, refused, or its own thread interrupted) and nobody
            // wants the result.
            future.cancel(true);
        }
    }

    @PreDestroy
    void shutdown() {
        generations.shutdownNow();
        loads.shutdownNow();
    }

    private static final class NamedThreads implements ThreadFactory {

        private final String name;
        private final AtomicInteger count = new AtomicInteger();

        NamedThreads(String name) {
            this.name = name;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, name + "-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
