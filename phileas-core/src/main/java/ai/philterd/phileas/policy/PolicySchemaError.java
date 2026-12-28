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

import com.networknt.schema.Error;
import com.networknt.schema.path.NodePath;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * One way a policy breaks the redaction policy schema. Nothing here quotes a value from the policy, since a policy can
 * hold sensitive terms. The name of a property the schema does not define is given. A key the policy's author chose,
 * such as a term in {@code mappings}, is given by its position, as in {@code mappings.(entry 2)}.
 *
 * @param location The setting, such as {@code identifiers.ssn.ssnFilterStrategies[0].strategy}, or an empty string for
 *                 the whole policy.
 * @param keyword  The schema keyword broken, such as {@code additionalProperties} or {@code enum}, or
 *                 {@code null} when the policy is not valid JSON or matches the schema but cannot be read.
 * @param property The undefined or missing property when the keyword has one, otherwise {@code null}.
 * @param message  The location and the rule broken.
 */
public record PolicySchemaError(String location, String keyword, String property, String message)
        implements Serializable {

    private static final int MAX_NAME_LENGTH = 100;
    // The settings whose keys the policy's author chooses.
    private static final Set<String> MAPS = Set.of("mappings", "generators", "classifiers", "thresholds");
    private static final String DEPENDENT_SCHEMAS = "dependentSchemas";

    static PolicySchemaError notJson() {
        return new PolicySchemaError("", null, null, "The policy is not valid JSON.");
    }

    /**
     * Describes a validator's error.
     * @param error  The error. Its own message is not used, because it can quote a value.
     * @param policy The policy that was validated.
     */
    static PolicySchemaError of(final Error error, final JsonNode policy) {

        final List<String> rule = names(error.getEvaluationPath());
        final List<String> location = location(error.getInstanceLocation(), rule, policy);
        final String keyword = error.getKeyword();
        final String property = error.getProperty() == null ? null : printable(error.getProperty());

        final int dependent = rule.indexOf(DEPENDENT_SCHEMAS);
        if (dependent >= 0 && dependent + 1 < rule.size()) {
            // A setting allowed only with others, such as hmacLength only with HMAC_SHA256_REPLACE. The errors are
            // about those others, so name the setting that needs them.
            final String setting = rule.get(dependent + 1);
            final long into = rule.subList(dependent + 2, rule.size()).stream().filter("properties"::equals).count();
            final List<String> owner = location.subList(0, (int) Math.max(0, location.size() - into));
            final String path = join(owner, setting);
            return new PolicySchemaError(path, DEPENDENT_SCHEMAS, setting,
                    path + " is not allowed with the strategy's other settings.");
        }

        if ("additionalProperties".equals(keyword)) {
            final String path = join(location, property);
            return new PolicySchemaError(path, keyword, property, path + " is not a setting the schema defines.");
        }

        final String path = join(location, null);
        return new PolicySchemaError(path, keyword, property,
                (path.isEmpty() ? "The policy" : path) + " " + broken(keyword, property, error.getSchemaNode()) + ".");

    }

    /**
     * Describes a policy that matches the schema but cannot be read, by finding the setting that has to be removed
     * for it to be read.
     */
    static PolicySchemaError unreadable(final JsonNode policy, final Predicate<JsonNode> readable) {

        final JsonNode copy = policy.deepCopy();
        final List<String> location = new ArrayList<>();

        JsonNode node = copy;
        while (node instanceof ObjectNode object) {
            String culprit = null;
            int culprits = 0;
            for (final String name : List.copyOf(object.propertyNames())) {
                final JsonNode value = object.get(name);
                object.remove(name);
                if (readable.test(copy)) {
                    culprit = name;
                    culprits++;
                }
                object.set(name, value);
            }
            // With more than one, the settings conflict with each other, so name the object that holds them.
            if (culprits != 1) {
                break;
            }
            location.add(MAPS.contains(location.isEmpty() ? "" : location.get(location.size() - 1))
                    ? entry(object, culprit) : culprit);
            node = object.get(culprit);
        }

        final String path = join(location, null);
        return new PolicySchemaError(path, null, null,
                (path.isEmpty() ? "The policy" : path) + " has a value Phileas cannot read.");

    }

    private static String broken(final String keyword, final String property, final JsonNode schema) {
        return switch (keyword) {
            case "required" -> "needs " + property;
            case "type" -> "is not of type " + schema;
            case "enum" -> "is not one of " + schema;
            case "const" -> "is not " + schema;
            case "minimum" -> "is less than " + schema;
            case "maximum" -> "is more than " + schema;
            case "minLength" -> "is shorter than " + schema + " characters";
            case "maxLength" -> "is longer than " + schema + " characters";
            case "minItems" -> "has fewer than " + schema + " items";
            case "maxItems" -> "has more than " + schema + " items";
            case "minProperties" -> "has fewer than " + schema + " settings";
            case "uniqueItems" -> "has the same item more than once";
            case "pattern" -> "does not match " + schema;
            case "not" -> schema.has("required")
                    ? "cannot have " + required(schema) + " with its other settings"
                    : "has a form the schema forbids: " + schema;
            case "oneOf" -> schema.valueStream().allMatch(branch -> branch.has("required") && branch.size() == 1)
                    ? "needs exactly one of " + schema.valueStream().map(PolicySchemaError::required)
                            .collect(Collectors.joining(", "))
                    : "does not have a form the schema allows";
            default -> "breaks the schema's " + keyword + " rule";
        };
    }

    private static String required(final JsonNode schema) {
        return schema.get("required").valueStream().map(JsonNode::asString).collect(Collectors.joining(" and "));
    }

    /** The names in the location, with each key the schema does not define replaced by its position. */
    private static List<String> location(final NodePath path, final List<String> rule, final JsonNode policy) {

        // The keywords that lead to the error say how each step into the policy was reached: "properties" for a
        // setting the schema names, "additionalProperties" for a key it does not, and "items" for a list item.
        final List<Boolean> defined = new ArrayList<>();
        for (int i = 0; i < rule.size() - 1; i++) {
            switch (rule.get(i)) {
                case "properties" -> {
                    defined.add(true);
                    i++;
                }
                case "additionalProperties" -> defined.add(false);
                case "items" -> defined.add(true);
                // The next name is a definition or a setting, not a keyword.
                case DEPENDENT_SCHEMAS -> i++;
                default -> { }
            }
        }

        final List<String> names = new ArrayList<>();
        JsonNode node = policy;
        for (int i = 0; i < path.getNameCount(); i++) {
            final Object element = path.getElement(i);
            if (element instanceof Integer index) {
                names.add("[" + index + "]");
                node = node.path(index);
            } else {
                final String name = String.valueOf(element);
                names.add(i < defined.size() && defined.get(i) ? name : entry(node, name));
                node = node.path(name);
            }
        }
        return names;

    }

    private static List<String> names(final NodePath path) {
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < path.getNameCount(); i++) {
            names.add(String.valueOf(path.getElement(i)));
        }
        return names;
    }

    /** The position of a key in its object, counting from 1. */
    private static String entry(final JsonNode object, final String name) {
        return "(entry " + (new ArrayList<>(object.propertyNames()).indexOf(name) + 1) + ")";
    }

    private static String join(final List<String> names, final String last) {
        final StringBuilder path = new StringBuilder();
        for (final String name : names) {
            path.append(path.isEmpty() || name.startsWith("[") ? "" : ".").append(name);
        }
        if (last != null) {
            path.append(path.isEmpty() ? "" : ".").append(last);
        }
        return path.toString();
    }

    /** A property name fit for one line of a log. */
    private static String printable(final String name) {
        final String line = name.replaceAll("[\\p{Cntrl}\\u2028\\u2029]", "?");
        return line.length() > MAX_NAME_LENGTH ? line.substring(0, MAX_NAME_LENGTH) + "..." : line;
    }

}
