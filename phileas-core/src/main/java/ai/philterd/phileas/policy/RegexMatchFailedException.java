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
package ai.philterd.phileas.policy;

/**
 * Thrown when a regular expression exceeds its time budget or overflows the stack while matching.
 * Filtering the document fails rather than continuing without that pattern. See issue #357.
 */
public class RegexMatchFailedException extends RuntimeException {

    private static final String DEFAULT_SUMMARY =
            "A regular expression exceeded its time budget or overflowed the stack.";

    private final String summary;

    public RegexMatchFailedException(final String message) {
        this(message, DEFAULT_SUMMARY);
    }

    /**
     * @param message The message, which can quote the pattern so an application can fix its policy.
     * @param summary The failure without the pattern, which a policy can hold personal data in.
     */
    public RegexMatchFailedException(final String message, final String summary) {
        super(message);
        this.summary = summary;
    }

    /**
     * The failure without the pattern, so it can be logged: which pattern failed, by its filter type or its
     * ignored pattern's name or position, and whether it exceeded its time budget or overflowed the stack.
     * @return The summary.
     */
    public String getSummary() {
        return summary;
    }

}
