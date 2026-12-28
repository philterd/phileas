/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.util.Comparator;
import java.util.List;

/**
 * Describes the redaction policy JSON schema that this release of Phileas supports.
 * Each Phileas release supports exactly one schema version. The canonical schema
 * version is owned and versioned by the {@code phisql} dependency.
 */
public final class PolicySchema {

    private static final Logger LOGGER = LogManager.getLogger(PolicySchema.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    // Built on first use and kept, since building it parses the whole schema.
    private static Schema schema;

    private PolicySchema() {
        // Access the members of this class through its static methods.
    }

    /**
     * Returns the redaction policy schema.
     * @return The redaction policy schema.
     */
    public static String getSchema() {
        return ai.philterd.phisql.PolicySchema.getSchema();
    }

    /**
     * Returns the redaction policy schema version supported by this release of Phileas.
     * @return The supported schema version.
     */
    public static String getSupportedSchemaVersion() {
        return ai.philterd.phisql.PolicySchema.getSupportedSchemaVersion();
    }

    /**
     * Validates a JSON policy against the schema.
     * @param jsonPolicy The JSON policy to validate.
     * @return <code>true</code> if the policy is valid; otherwise <code>false</code>.
     */
    public static boolean validate(final String jsonPolicy) {
        return check(jsonPolicy).isEmpty();
    }

    /**
     * Checks a JSON policy against the schema and returns what is wrong with it. No error quotes a value from the
     * policy. The schema does not define a top-level <code>name</code>, so one is an error here, although
     * {@link Policy#fromJson(String)} allows it.
     * @param jsonPolicy The JSON policy to check.
     * @return The errors, or an empty list if the policy is valid. A policy that is not valid JSON has one error.
     */
    public static List<PolicySchemaError> check(final String jsonPolicy) {
        final JsonNode policy = parse(jsonPolicy);
        return policy == null ? List.of(PolicySchemaError.notJson()) : check(policy);
    }

    /** Parses a policy, or returns <code>null</code> when it is not well-formed JSON. */
    static JsonNode parse(final String jsonPolicy) {
        try {
            final JsonNode policy = MAPPER.readTree(jsonPolicy);
            return policy == null || policy.isMissingNode() ? null : policy;
        } catch (final Exception ex) {
            // The policy is not well-formed JSON. That is an invalid policy, not a validator failure. The
            // exception is not logged: its message can quote a token of the policy, such as part of a pattern.
            LOGGER.debug("Policy is not well-formed JSON: {}.", ex.getClass().getName());
            return null;
        }
    }

    static List<PolicySchemaError> check(final JsonNode policy) {
        try {
            // One setting can break a rule in several ways, such as each branch of a dependent schema: list it once.
            // Sorted, because the validator's order varies.
            return schema().validate(policy).stream().map(error -> PolicySchemaError.of(error, policy)).distinct()
                    .sorted(Comparator.comparing(PolicySchemaError::message)).toList();
        } catch (final Exception ex) {
            // A failure here means validation itself could not run (an unreadable schema, an unsupported
            // draft, and so on) - not that the policy is invalid. Surface it rather than silently reporting
            // the policy as invalid, which would mask a real defect in the schema or its wiring.
            throw new IllegalStateException("Could not validate the policy against the redaction policy schema.", ex);
        }
    }

    private static synchronized Schema schema() {
        if (schema == null) {
            final JsonNode schemaNode = MAPPER.readTree(getSchema());
            // Build the validator for the draft the schema actually declares (its $schema) rather than
            // assuming one. The redaction policy schema is Draft 2020-12; hardcoding an older draft would
            // silently ignore newer keywords and under-enforce the contract.
            final SpecificationVersion version = SpecificationVersion.fromSchemaNode(schemaNode)
                    .orElseThrow(() -> new IllegalStateException("The policy schema does not declare a known $schema."));
            schema = SchemaRegistry.withDefaultDialect(version).getSchema(schemaNode);
        }
        return schema;
    }

}
