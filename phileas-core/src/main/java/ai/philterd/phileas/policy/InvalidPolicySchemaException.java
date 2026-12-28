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

import java.util.List;
import java.util.stream.Collectors;

/**
 * Thrown when a policy read with {@link Policy#fromJson(String)} does not match the redaction policy schema, or has a
 * value Phileas cannot read. The message never quotes a value from the policy.
 */
public class InvalidPolicySchemaException extends IllegalArgumentException {

    /** The most errors listed in the message. {@link #getErrors()} has all of them. */
    public static final int MAX_LISTED_ERRORS = 10;

    private final List<PolicySchemaError> errors;

    public InvalidPolicySchemaException(final List<PolicySchemaError> errors) {
        super(describe(errors));
        this.errors = List.copyOf(errors);
    }

    /**
     * Gets every error found.
     * @return The errors.
     */
    public List<PolicySchemaError> getErrors() {
        return errors;
    }

    private static String describe(final List<PolicySchemaError> errors) {
        final String listed = errors.stream().limit(MAX_LISTED_ERRORS).map(e -> "\n  " + e.message())
                .collect(Collectors.joining());
        final int more = errors.size() - MAX_LISTED_ERRORS;
        return "The policy is not valid (redaction policy schema " + PolicySchema.getSupportedSchemaVersion() + "):"
                + listed + (more > 0 ? "\n  and " + more + " more." : "");
    }

}
