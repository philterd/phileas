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

import java.util.concurrent.Callable;
import java.util.concurrent.Semaphore;

/**
 * Limits how many model calls run at once, and how many of those are large. Each call needs native memory of its
 * own, so without a limit enough calls at once run the process out of memory. Calls wait their turn in order.
 */
final class CallLimits {

    private final Semaphore calls;
    private final Semaphore largeCalls;

    CallLimits(final int maxCalls, final int maxLargeCalls) {
        this.calls = new Semaphore(maxCalls, true);
        this.largeCalls = new Semaphore(maxLargeCalls, true);
    }

    /** Runs the call once it is allowed to. */
    <T> T run(final boolean large, final Callable<T> call) throws Exception {
        if (!large) {
            return run(calls, call);
        }
        // The large permit comes first, so a large call waiting its turn does not hold up smaller ones.
        return run(largeCalls, () -> run(calls, call));
    }

    private static <T> T run(final Semaphore permits, final Callable<T> call) throws Exception {
        permits.acquire();
        try {
            return call.call();
        } finally {
            permits.release();
        }
    }

}
