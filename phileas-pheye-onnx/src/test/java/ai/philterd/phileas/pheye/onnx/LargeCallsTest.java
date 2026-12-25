/*
 *     Copyright 2026 Philterd, LLC @ https://www.philterd.ai
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ai.philterd.phileas.pheye.onnx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The limits on the model calls that run at once, as the detector applies them. */
@Timeout(60)
class LargeCallsTest {

    private static final UnaryOperator<String> NONE = name -> null;

    private static final List<String> LABELS = List.of("name");

    /** 300 words of several tokens each: one model call, over the tokens that make it large. */
    private static final String LARGE = "qzxvjkwq ".repeat(300);

    private static final String SMALL = "The clerk filed the report.";

    /** Interrupts the calls still running and waits for them, so none uses the detector after it is closed. */
    private static void stop(final ExecutorService executor) throws InterruptedException {
        executor.shutdownNow();
        assertTrue(executor.awaitTermination(20, TimeUnit.SECONDS));
    }

    /** Stands in for the model, counting the large calls. */
    private static class CountingDetector extends LocalPhEyeDetector {

        final AtomicInteger large = new AtomicInteger();

        CountingDetector(final Path dir) throws Exception {
            super(dir);
        }

        void onLargeCall() throws Exception {
        }

        @Override
        float[][][] runModel(final long[] inputIds, final long[] attentionMask, final long[] wordsMask,
                             final int textLength, final long[][] spanIdx, final boolean[] spanMask,
                             final int numWords) throws Exception {
            if (inputIds.length > LARGE_CALL_TOKENS) {
                large.incrementAndGet();
                onLargeCall();
            }
            return new float[numWords][maxWidth()][1];
        }

    }

    private static Path fixture() {
        final Path dir = FixtureModel.dir();
        assumeTrue(dir != null, "GLiNER fixture not on the classpath; skipping.");
        return dir;
    }

    @Test
    void oneLargeCallRunsAtATimeAcrossModels() throws Exception {
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger most = new AtomicInteger();
        final class Shared extends CountingDetector {
            Shared() throws Exception {
                super(fixture());
            }
            @Override
            void onLargeCall() throws Exception {
                most.accumulateAndGet(running.incrementAndGet(), Math::max);
                Thread.sleep(50);
                running.decrementAndGet();
            }
        }
        final ExecutorService executor = Executors.newFixedThreadPool(8);
        try (final CountingDetector first = new Shared(); final CountingDetector second = new Shared()) {
            final List<Future<?>> calls = new ArrayList<>();
            try {
                for (int i = 0; i < 8; i++) {
                    final CountingDetector detector = i % 2 == 0 ? first : second;
                    calls.add(executor.submit(() -> detector.detect(LARGE, LABELS, "ctx", 0)));
                }
                for (final Future<?> call : calls) {
                    call.get(20, TimeUnit.SECONDS);
                }
            } finally {
                stop(executor);
            }
            assertEquals(8, first.large.get() + second.large.get());
            assertEquals(1, most.get());
        }
    }

    @Test
    void aSmallCallDoesNotWaitForALargeOne() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);
        final ExecutorService executor = Executors.newFixedThreadPool(2);
        try (final CountingDetector detector = new CountingDetector(fixture()) {
                 @Override
                 void onLargeCall() throws Exception {
                     started.countDown();
                     finish.await();
                 }
             }) {
            final Future<?> large = executor.submit(() -> detector.detect(LARGE, LABELS, "ctx", 0));
            try {
                assertTrue(started.await(20, TimeUnit.SECONDS));
                executor.submit(() -> detector.detect(SMALL, LABELS, "ctx", 0)).get(20, TimeUnit.SECONDS);
                assertFalse(large.isDone());
                finish.countDown();
                large.get(20, TimeUnit.SECONDS);
            } finally {
                stop(executor);
            }
        }
    }

    @Test
    void aFailedLargeCallLetsTheNextOneRun() throws Exception {
        try (final CountingDetector detector = new CountingDetector(fixture()) {
            @Override
            void onLargeCall() {
                if (large.get() == 1) {
                    throw new IllegalStateException("failed");
                }
            }
        }) {
            assertThrows(IllegalStateException.class, () -> detector.detect(LARGE, LABELS, "ctx", 0));
            detector.detect(LARGE, LABELS, "ctx", 0);
            assertEquals(2, detector.large.get());
        }
    }

    @Test
    void theSettingDefaultsToOneAndThePropertyTakesPrecedence() {
        final UnaryOperator<String> environment = Map.of("PHEYE_ONNX_MAX_LARGE_CALLS", "2")::get;
        assertEquals(1, LocalPhEyeDetector.maxLargeCalls(NONE, NONE));
        assertEquals(2, LocalPhEyeDetector.maxLargeCalls(NONE, environment));
        assertEquals(3, LocalPhEyeDetector.maxLargeCalls(Map.of("pheye.onnx.max.large.calls", "3")::get, environment));
    }

    @Test
    void callsOfAnySizeAreLimited() throws Exception {
        final int processors = Runtime.getRuntime().availableProcessors();
        final int limit = LocalPhEyeDetector.maxCalls(System::getProperty, System::getenv, processors,
                LocalPhEyeDetector.threads(System::getProperty, System::getenv, processors));
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger most = new AtomicInteger();
        final ExecutorService executor = Executors.newFixedThreadPool(4 * limit);
        try (final LocalPhEyeDetector detector = new LocalPhEyeDetector(fixture()) {
                 @Override
                 float[][][] runModel(final long[] inputIds, final long[] attentionMask, final long[] wordsMask,
                                      final int textLength, final long[][] spanIdx, final boolean[] spanMask,
                                      final int numWords) throws Exception {
                     most.accumulateAndGet(running.incrementAndGet(), Math::max);
                     Thread.sleep(50);
                     running.decrementAndGet();
                     return new float[numWords][maxWidth()][1];
                 }
             }) {
            final List<Future<?>> calls = new ArrayList<>();
            try {
                for (int i = 0; i < 4 * limit; i++) {
                    calls.add(executor.submit(() -> detector.detect(SMALL, LABELS, "ctx", 0)));
                }
                for (final Future<?> call : calls) {
                    call.get(20, TimeUnit.SECONDS);
                }
            } finally {
                stop(executor);
            }
            assertTrue(most.get() <= limit, most.get() + " calls ran at once");
        }
    }

    @Test
    void theLimitOnAllCallsDefaultsToWhatKeepsTheProcessorsBusy() {
        assertEquals(2, LocalPhEyeDetector.maxCalls(NONE, NONE, 4, 4));
        assertEquals(2, LocalPhEyeDetector.maxCalls(NONE, NONE, 1, 4));
        assertEquals(12, LocalPhEyeDetector.maxCalls(NONE, NONE, 12, 1));
        final UnaryOperator<String> environment = Map.of("PHEYE_ONNX_MAX_CALLS", "5")::get;
        assertEquals(5, LocalPhEyeDetector.maxCalls(NONE, environment, 12, 1));
        assertEquals(1, LocalPhEyeDetector.maxCalls(Map.of("pheye.onnx.max.calls", "1")::get, environment, 12, 1));
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> LocalPhEyeDetector.maxCalls(NONE, Map.of("PHEYE_ONNX_MAX_CALLS", "0")::get, 12, 1));
        assertTrue(e.getMessage().contains("PHEYE_ONNX_MAX_CALLS"));
    }

    @Test
    void rejectsValuesThatAreNotPositiveWholeNumbers() {
        for (final String value : List.of("0", "-1", "two", "1.5")) {
            final IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> LocalPhEyeDetector.maxLargeCalls(NONE, Map.of("PHEYE_ONNX_MAX_LARGE_CALLS", value)::get));
            assertTrue(e.getMessage().contains("PHEYE_ONNX_MAX_LARGE_CALLS"));
        }
    }

}
