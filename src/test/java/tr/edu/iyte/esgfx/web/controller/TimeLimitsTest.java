package tr.edu.iyte.esgfx.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import tr.edu.iyte.esgfx.web.service.AllProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.MultiProductTestGenerator;
import tr.edu.iyte.esgfx.web.service.SampledProductsTestGenerator;
import tr.edu.iyte.esgfx.web.service.SingleProductTestGenerator;

/**
 * The time limits of a generation request: sixty seconds for one product and
 * three hundred for the other modes, and a limit that ends the work.
 */
class TimeLimitsTest {

    /** A controller whose runner reports a time-out for the given limit only. */
    private static GenerationController controllerThatTimesOutAt(long seconds) throws Exception {
        GenerationRunner runner = mock(GenerationRunner.class);
        when(runner.run(any(), eq(seconds))).thenThrow(new TimeoutException());
        return new GenerationController(mock(SingleProductTestGenerator.class),
                mock(MultiProductTestGenerator.class), mock(AllProductsTestGenerator.class),
                mock(SampledProductsTestGenerator.class), runner);
    }

    private static void assertTimedOut(ResponseEntity<?> response, long seconds) {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isEqualTo(Map.of("error", "Generation timed out after " + seconds + " seconds"));
    }

    @Test
    void oneProductIsGivenSixtySeconds() throws Exception {
        GenerationController controller = controllerThatTimesOutAt(60);

        assertTimedOut(controller.generate(
                new GenerationController.GenerateRequest("SVM", null, null, Map.of(), 2, null)), 60);
    }

    @Test
    void theOtherModesAreGivenThreeHundredSeconds() throws Exception {
        GenerationController controller = controllerThatTimesOutAt(300);

        assertTimedOut(controller.generateMulti(
                new GenerationController.GenerateMultiRequest("SVM", null, null, null, 2)), 300);
        assertTimedOut(controller.generateSampled(
                new GenerationController.GenerateSampledRequest("SVM", null, null, 4, 42L, "enumeration", 2)), 300);
        assertTimedOut(controller.generateAll(
                new GenerationController.GenerateAllRequest("SVM", null, null, 2)), 300);
    }

    @Test
    void workThatPassesItsLimitIsInterrupted() throws Exception {
        GenerationRunner runner = new GenerationRunner();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        try {
            assertThatThrownBy(() -> runner.run(() -> {
                started.countDown();
                try {
                    Thread.sleep(TimeUnit.MINUTES.toMillis(5));
                } catch (InterruptedException e) {
                    interrupted.set(true);
                } finally {
                    ended.countDown();
                }
                return null;
            }, 1)).isInstanceOf(TimeoutException.class);

            assertThat(started.getCount()).isZero();
            // The work does not go on after the request has been answered.
            assertThat(ended.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(interrupted).isTrue();
        } finally {
            runner.shutdown();
        }
    }

    @Test
    void generationsRunOneAtATime() throws Exception {
        GenerationRunner runner = new GenerationRunner();
        java.util.concurrent.atomic.AtomicInteger running = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger mostAtOnce = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.ExecutorService callers = java.util.concurrent.Executors.newFixedThreadPool(6);
        try {
            java.util.List<java.util.concurrent.Future<String>> answers = new java.util.ArrayList<>();
            for (int i = 0; i < 6; i++) {
                answers.add(callers.submit(() -> runner.run(() -> {
                    mostAtOnce.accumulateAndGet(running.incrementAndGet(), Math::max);
                    Thread.sleep(100);
                    running.decrementAndGet();
                    return "done";
                }, 5)));
            }
            for (java.util.concurrent.Future<String> answer : answers) {
                assertThat(answer.get(20, TimeUnit.SECONDS)).isEqualTo("done");
            }
            assertThat(mostAtOnce).hasValue(1);
        } finally {
            callers.shutdownNow();
            runner.shutdown();
        }
    }

    @Test
    void workThatEndsInTimeGivesItsResult() throws Exception {
        GenerationRunner runner = new GenerationRunner();
        try {
            assertThat(runner.run(() -> "done", 5)).isEqualTo("done");
        } finally {
            runner.shutdown();
        }
    }
}
