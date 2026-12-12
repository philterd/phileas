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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(60)
class CallLimitsTest {

    private final ExecutorService executor = Executors.newCachedThreadPool();

    @AfterEach
    void stop() {
        executor.shutdownNow();
    }

    @Test
    void noMoreThanTheLimitRunAtOnce() throws Exception {

        final CallLimits limits = new CallLimits(3, 1);
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger most = new AtomicInteger();

        final List<Future<?>> calls = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            final boolean large = i % 4 == 0;
            calls.add(executor.submit(() -> limits.run(large, () -> {
                most.accumulateAndGet(running.incrementAndGet(), Math::max);
                Thread.sleep(10);
                return running.decrementAndGet();
            })));
        }
        for (final Future<?> call : calls) {
            call.get(20, TimeUnit.SECONDS);
        }

        assertEquals(3, most.get());

    }

    @Test
    void aWaitingLargeCallDoesNotHoldUpASmallOne() throws Exception {

        final CallLimits limits = new CallLimits(2, 1);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);

        final Future<?> first = executor.submit(() -> limits.run(true, () -> {
            started.countDown();
            return finish.await(20, TimeUnit.SECONDS);
        }));
        assertTrue(started.await(20, TimeUnit.SECONDS));

        final Thread waiting = new Thread(() -> {
            try {
                limits.run(true, () -> true);
            } catch (final Exception e) {
                Thread.currentThread().interrupt();
            }
        });
        waiting.start();
        while (waiting.getState() != Thread.State.WAITING) {
            Thread.sleep(5);
        }

        assertEquals("small", executor.submit(() -> limits.run(false, () -> "small")).get(10, TimeUnit.SECONDS));
        assertFalse(first.isDone());

        finish.countDown();
        first.get(20, TimeUnit.SECONDS);
        waiting.join(20_000);
        assertFalse(waiting.isAlive());

    }

    @Test
    void aFailedCallLetsTheNextOneRun() throws Exception {
        final CallLimits limits = new CallLimits(1, 1);
        for (final boolean large : new boolean[] {true, false}) {
            assertThrows(IllegalStateException.class, () -> limits.run(large, () -> {
                throw new IllegalStateException("failed");
            }));
        }
        assertEquals("next", limits.run(true, () -> "next"));
    }

}
