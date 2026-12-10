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

import ai.philterd.phileas.policy.Identifiers;
import ai.philterd.phisql.Catalog;
import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.policy.config.Analysis;
import ai.philterd.phileas.policy.config.Splitting;
import ai.philterd.phileas.policy.filters.AbstractFilter;
import ai.philterd.phileas.policy.filters.StreetAddress;
import ai.philterd.phileas.services.FilterPolicyLoader;
import ai.philterd.phileas.services.strategies.rules.DateFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.ZipCodeFilterStrategy;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Properties;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Guards against the redaction policy schema (the published contract) drifting away from what the
 * Phileas runtime actually implements. The schema is authored and versioned externally (in
 * philterd/phisql, published to philterd.ai) and provided to Phileas on the classpath by the
 * {@code phisql} dependency; this test fails the build if the schema declares a filter strategy, or
 * an identifier (filter type), for which Phileas has no corresponding runtime support.
 */
public class SchemaConformanceTest {

    @Test
    public void everyStrategyDeclaredBySchemaIsKnownToPhileas() throws Exception {

        final Set<String> phileasConstants = stringConstantsOf(AbstractFilterStrategy.class);
        final Set<String> schemaStrategies = strategyNamesIn(PolicySchema.getSchema());

        Assertions.assertFalse(schemaStrategies.isEmpty(),
                "expected the embedded policy schema to declare filter strategies");

        for (final String strategy : schemaStrategies) {
            Assertions.assertTrue(phileasConstants.contains(strategy),
                    "The policy schema declares strategy '" + strategy + "' but Phileas has no matching "
                            + "constant in AbstractFilterStrategy. The published schema and the runtime have drifted.");
        }
    }

    @Test
    public void everyIdentifierDeclaredBySchemaIsModeledByPhileas() {

        final Set<String> phileasIdentifiers = serializedNamesOf(Identifiers.class);
        final Set<String> schemaIdentifiers = identifierNamesIn(PolicySchema.getSchema());

        Assertions.assertFalse(schemaIdentifiers.isEmpty(),
                "expected the embedded policy schema to declare identifiers");

        for (final String identifier : schemaIdentifiers) {
            if (UNMODELED_IDENTIFIERS.containsKey(identifier)) {
                Assertions.assertFalse(phileasIdentifiers.contains(identifier), "'" + identifier + "' is listed "
                        + "as unmodeled but Identifiers models it now. Remove it from UNMODELED_IDENTIFIERS.");
                continue;
            }
            Assertions.assertTrue(phileasIdentifiers.contains(identifier),
                    "The policy schema declares identifier '" + identifier + "' but Phileas has no matching "
                            + "@SerializedName field in Identifiers. The published schema and the runtime have drifted.");
        }
    }

    @Test
    public void everyFilterPropertyDeclaredBySchemaIsModeledByPhileas() {

        final JsonObject schema = schema();

        final Set<String> properties = propertiesOf(schema, "abstractFilterProperties");
        Assertions.assertFalse(properties.isEmpty(), "expected the schema to declare shared filter properties");

        for (final String property : properties) {
            assertModeled("abstractFilterProperties", property, AbstractFilter.class);
        }

    }

    @Test
    public void everyPerFilterPropertyDeclaredBySchemaIsModeledByPhileas() {

        final JsonObject schema = schema();

        for (final String identifier : identifierNamesIn(PolicySchema.getSchema())) {

            if (UNMODELED_IDENTIFIERS.containsKey(identifier) || RETIRED_IDENTIFIERS.containsKey(identifier)) {
                continue;
            }

            final String definition = definitionFor(schema, "identifiers", identifier);
            final Class<?> type = policyTypeOf(Identifiers.class, identifier);

            Assertions.assertNotNull(type, "Identifiers has no field for schema identifier '" + identifier + "'");

            for (final String property : propertiesOf(schema, definition)) {
                assertModeled(definition, property, type);
            }

        }

    }

    @Test
    public void everyStrategyPropertyDeclaredBySchemaIsModeledByPhileas() {

        final JsonObject schema = schema();

        final Set<String> properties = propertiesOf(schema, "baseFilterStrategy");
        Assertions.assertFalse(properties.isEmpty(), "expected the schema to declare strategy properties");

        for (final String property : properties) {
            assertModeled("baseFilterStrategy", property, AbstractFilterStrategy.class);
        }

        for (final String property : propertiesOf(schema, "dateFilterStrategy")) {
            assertModeled("dateFilterStrategy", property, DateFilterStrategy.class);
        }

        for (final String property : propertiesOf(schema, "zipCodeFilterStrategy")) {
            assertModeled("zipCodeFilterStrategy", property, ZipCodeFilterStrategy.class);
        }

    }

    @Test
    public void everyTopLevelSectionDeclaredBySchemaIsModeledByPhileas() {

        final JsonObject schema = schema();

        for (final String property : schema.getAsJsonObject("properties").keySet()) {
            assertModeled("policy", property, Policy.class);
        }

    }

    @Test
    public void everyTabularPropertyDeclaredBySchemaIsModeledByPhileas() {

        final JsonObject schema = schema();

        for (final String property : propertiesOf(schema, "tabular")) {
            assertModeled("tabular", property, Tabular.class);
        }
        for (final String property : propertiesOf(schema, "tabularSheet")) {
            assertModeled("tabularSheet", property, Tabular.Sheet.class);
        }
        for (final String property : propertiesOf(schema, "tabularColumn")) {
            assertModeled("tabularColumn", property, Tabular.Column.class);
        }

    }

    @Test
    public void everyColumnFilterTypeDeclaredBySchemaHasAFilterType() {

        final JsonObject column = resolve(schema(), schema().getAsJsonObject("$defs").get("tabularColumn"));
        final Set<String> keys = new HashSet<>();
        column.getAsJsonObject("properties").getAsJsonObject("filterType").getAsJsonArray("enum")
                .forEach(key -> keys.add(key.getAsString()));

        Assertions.assertEquals(36, keys.size());
        Assertions.assertEquals(keys, Tabular.COLUMN_FILTER_TYPES.keySet());

    }

    @Test
    public void everyConfigPropertyDeclaredBySchemaIsModeledByPhileas() {

        final JsonObject schema = schema();

        final Set<String> properties = propertiesOf(schema, "config");
        Assertions.assertFalse(properties.isEmpty(), "expected the schema to declare config properties");

        for (final String property : properties) {

            assertModeled("config", property, Config.class);

            final String definition = definitionFor(schema, "config", property);
            final Class<?> type = policyTypeOf(Config.class, property);

            if (definition != null && type != null) {
                for (final String child : propertiesOf(schema, definition)) {
                    assertModeled(definition, child, type);
                }
            }

        }

    }

    @Test
    public void everyIdentifierDeclaredBySchemaProducesAFilter() throws Exception {

        final FilterPolicyLoader loader = new FilterPolicyLoader(
                new PhileasConfiguration(new Properties()), new SecureRandom(), null);

        for (final String identifier : identifierNamesIn(PolicySchema.getSchema())) {

            if (UNMODELED_IDENTIFIERS.containsKey(identifier)) {
                continue;
            }

            final Policy policy = new Gson().fromJson(minimalPolicyFor(identifier), Policy.class);

            if (RETIRED_IDENTIFIERS.containsKey(identifier)) {
                Assertions.assertThrows(IllegalArgumentException.class,
                        () -> loader.getFiltersForPolicy(policy, new HashMap<>()),
                        "'" + identifier + "' is retired, so a policy setting it must be refused when loaded");
                continue;
            }

            final boolean built = !loader.getFiltersForPolicy(policy, new HashMap<>()).isEmpty();

            if (EXPECTED_GAPS.containsKey(identifier)) {
                Assertions.assertFalse(built, "'" + identifier + "' is listed as an expected gap but now "
                        + "builds a filter. Remove it from EXPECTED_GAPS.");
            } else {
                Assertions.assertTrue(built, "The policy schema declares identifier '" + identifier + "' but "
                        + "FilterPolicyLoader builds no filter for it, so a policy enabling it does nothing.");
            }

        }

    }

    @Test
    public void everyCatalogStrategiesFieldIsReadableByPhileas() {

        final Catalog catalog = Catalog.loadDefault();
        int checked = 0;

        for (final String identifier : identifierNamesIn(PolicySchema.getSchema())) {

            final String entity = catalog.entityNameForField(identifier);

            if (entity == null || UNMODELED_IDENTIFIERS.containsKey(identifier) || RETIRED_IDENTIFIERS.containsKey(identifier)) {
                continue;
            }

            final Catalog.EntityType entityType = catalog.getEntity(entity);
            final Class<?> type = policyTypeOf(Identifiers.class, identifier);
            final Set<String> modeled = serializedNamesOf(type);

            Assertions.assertTrue(modeled.contains(entityType.phileasStrategiesField()),
                    entity + " compiles to '" + entityType.phileasStrategiesField() + "' but "
                            + type.getSimpleName() + " does not read that name, so its strategies are dropped.");

            for (final String alias : entityType.phileasStrategiesFieldAliases()) {
                Assertions.assertTrue(modeled.contains(alias), entity + " must still read the earlier name '"
                        + alias + "', but " + type.getSimpleName() + " does not.");
            }

            checked++;

        }

        Assertions.assertTrue(checked > 20, "expected the catalog to map most identifiers, mapped " + checked);

    }

    @Test
    public void everyStrategyPhileasAcceptsIsDeclaredBySchema() throws Exception {

        final Set<String> declared = strategyNamesIn(PolicySchema.getSchema());

        Assertions.assertFalse(STRATEGIES.isEmpty(), "expected to find filter strategies on the classpath");

        for (final AbstractFilterStrategy strategy : STRATEGIES) {
            for (final String accepted : strategy.getAcceptedStrategies()) {

                final String name = accepted.toUpperCase(Locale.ROOT);

                if (EXPECTED_GAPS.containsKey(name)) {
                    Assertions.assertFalse(declared.contains(name), "'" + name + "' is listed as an expected gap "
                            + "but the schema now declares it. Remove it from EXPECTED_GAPS.");
                } else {
                    Assertions.assertTrue(declared.contains(name), strategy.getClass().getSimpleName()
                            + " accepts strategy '" + name + "' but the policy schema does not declare it, so a "
                            + "policy using it fails validation.");
                }

            }
        }

    }

    @Test
    public void everyRetiredIdentifierIsStillDeclaredBySchema() {
        final Set<String> schemaIdentifiers = identifierNamesIn(PolicySchema.getSchema());
        for (final String identifier : RETIRED_IDENTIFIERS.keySet()) {
            Assertions.assertTrue(schemaIdentifiers.contains(identifier), "The schema no longer declares '"
                    + identifier + "'. Remove it from RETIRED_IDENTIFIERS and from Identifiers.");
        }
    }

    @Test
    public void everyExpectedGapIsStillAGap() {

        final JsonObject schema = schema();

        for (final Map.Entry<String, String> gap : EXPECTED_GAPS.entrySet()) {

            final String[] parts = gap.getKey().split("\\.", 2);

            if (parts.length == 2) {
                final Class<?> type = GAP_OWNERS.get(parts[0]);
                Assertions.assertNotNull(type, "no owner registered for expected gap " + gap.getKey());
                // "policy" is the top level, which is not a $defs entry.
                final Set<String> declared = "policy".equals(parts[0])
                        ? schema.getAsJsonObject("properties").keySet() : propertiesOf(schema, parts[0]);
                Assertions.assertTrue(declared.contains(parts[1]),
                        "the schema no longer declares " + gap.getKey() + "; remove it from EXPECTED_GAPS");
                Assertions.assertFalse(serializedNamesOf(type).contains(parts[1]),
                        gap.getKey() + " is modeled now. Remove it from EXPECTED_GAPS.");
            }

        }

    }

    @Test
    public void everyNestedPropertyDeclaredBySchemaIsModeledByPhileas() throws Exception {

        final Set<String> unmodeled = new java.util.TreeSet<>();
        walkSchema((definition, property, field, instance) -> {
            if (field == null && !EXPECTED_GAPS.containsKey(definition + "." + property)) {
                unmodeled.add(definition + "." + property + " on " + instance.getClass().getSimpleName());
            }
        });

        Assertions.assertTrue(unmodeled.isEmpty(), "The policy schema declares properties that Phileas does not "
                + "model, so a policy setting them is silently dropped: " + unmodeled);

    }

    @Test
    public void everyDefaultDeclaredBySchemaMatchesPhileas() throws Exception {

        final JsonObject definitions = schema().getAsJsonObject("$defs");
        final Set<String> mismatches = new java.util.TreeSet<>();
        final int[] checked = {0};

        walkSchema((definition, property, field, instance) -> {

            final JsonElement declared = definitions.getAsJsonObject(definition).has("properties")
                    ? propertyOf(definitions, definition, property) : null;

            if (field == null || declared == null || !declared.isJsonObject() || !declared.getAsJsonObject().has("default")) {
                return;
            }

            final String variable = ENVIRONMENT_DEFAULTS.get(definition + "." + property);
            if (variable != null && System.getenv(variable) != null) {
                return;
            }

            final JsonElement expected = declared.getAsJsonObject().get("default");
            final Object actual = effectiveValue(instance, field);
            checked[0]++;

            if (DEFAULT_GAPS.containsKey(definition + "." + property)) {
                Assertions.assertFalse(sameValue(expected, actual), definition + "." + property + " now matches the "
                        + "schema's default. Remove it from DEFAULT_GAPS.");
            } else if (!sameValue(expected, actual)) {
                mismatches.add(definition + "." + property + ": schema " + expected + ", "
                        + instance.getClass().getSimpleName() + " " + actual);
            }

        });

        Assertions.assertTrue(checked[0] > 50, "expected to compare most schema defaults, compared " + checked[0]);
        Assertions.assertTrue(mismatches.isEmpty(), "The policy schema documents defaults that Phileas does not "
                + "use: " + mismatches);

    }

    private static final String AUTO_DEFAULT = "the bundled lists default to auto (philterd/phileas#441); "
            + "the schema still declares medium";

    /**
     * Defaults Phileas has changed ahead of the schema, with why. Each is asserted to still differ, so the
     * entry goes once the schema's default matches.
     */
    private static final Map<String, String> DEFAULT_GAPS = Map.of(
            "filterCity.sensitivity", AUTO_DEFAULT,
            "filterCounty.sensitivity", AUTO_DEFAULT,
            "filterFirstName.sensitivity", AUTO_DEFAULT,
            "filterHospital.sensitivity", AUTO_DEFAULT,
            "filterState.sensitivity", AUTO_DEFAULT,
            "filterSurname.sensitivity", AUTO_DEFAULT);

    /** Defaults the model takes from an environment variable when it is set. */
    private static final Map<String, String> ENVIRONMENT_DEFAULTS = Map.of(
            "phEyeConfiguration.timeout", "PHEYE_TIMEOUT");

    private interface SchemaPropertyVisitor {
        void visit(String definition, String property, Field field, Object instance) throws Exception;
    }

    /**
     * Walks the schema from {@code config} and each identifier down through every {@code $ref}, alongside
     * a model instance built from an empty policy object, so each default is the one a policy gets.
     */
    private static void walkSchema(final SchemaPropertyVisitor visitor) throws Exception {

        final JsonObject definitions = schema().getAsJsonObject("$defs");

        walkDefinition(definitions, "config", Config.class, visitor);

        for (final String identifier : identifierNamesIn(PolicySchema.getSchema())) {
            final String definition = definitionFor(schema(), "identifiers", identifier);
            walkDefinition(definitions, definition, policyTypeOf(Identifiers.class, identifier), visitor);
        }

    }

    private static void walkDefinition(final JsonObject definitions, final String definition, final Class<?> type,
                                       final SchemaPropertyVisitor visitor) throws Exception {

        if (type == null || Modifier.isAbstract(type.getModifiers())) {
            return;
        }

        final Object instance = new Gson().fromJson("{}", type);

        for (final String property : inheritedPropertiesOf(definitions, definition)) {

            final Field field = fieldFor(type, property);
            visitor.visit(definitionDeclaring(definitions, definition, property), property, field, instance);

            final JsonElement declared = propertyOf(definitions, definitionDeclaring(definitions, definition, property), property);

            if (field != null && declared != null && declared.isJsonObject()) {
                JsonObject target = declared.getAsJsonObject();
                if (target.has("items") && target.get("items").isJsonObject()) {
                    target = target.getAsJsonObject("items");
                }
                if (target.has("$ref")) {
                    final String child = target.get("$ref").getAsString().replace("#/$defs/", "");
                    if (definitions.getAsJsonObject(child).has("properties")) {
                        walkDefinition(definitions, child, elementTypeOf(field), visitor);
                    }
                }
            }

        }

    }

    /** A definition's own properties plus those it takes from {@code allOf} references. */
    private static Set<String> inheritedPropertiesOf(final JsonObject definitions, final String definition) {
        final Set<String> properties = new java.util.LinkedHashSet<>();
        final JsonObject object = definitions.getAsJsonObject(definition);
        if (object.has("allOf")) {
            for (final JsonElement part : object.getAsJsonArray("allOf")) {
                if (part.getAsJsonObject().has("$ref")) {
                    properties.addAll(inheritedPropertiesOf(definitions,
                            part.getAsJsonObject().get("$ref").getAsString().replace("#/$defs/", "")));
                }
            }
        }
        if (object.has("properties")) {
            properties.addAll(object.getAsJsonObject("properties").keySet());
        }
        return properties;
    }

    /** The definition that describes a property: its own, unless it only re-allows an inherited one. */
    private static String definitionDeclaring(final JsonObject definitions, final String definition, final String property) {
        final JsonElement own = propertyOf(definitions, definition, property);
        if (own != null && own.isJsonObject()) {
            return definition;
        }
        final JsonObject object = definitions.getAsJsonObject(definition);
        if (object.has("allOf")) {
            for (final JsonElement part : object.getAsJsonArray("allOf")) {
                if (part.getAsJsonObject().has("$ref")) {
                    final String parent = part.getAsJsonObject().get("$ref").getAsString().replace("#/$defs/", "");
                    if (inheritedPropertiesOf(definitions, parent).contains(property)) {
                        return definitionDeclaring(definitions, parent, property);
                    }
                }
            }
        }
        return definition;
    }

    private static JsonElement propertyOf(final JsonObject definitions, final String definition, final String property) {
        final JsonObject object = definitions.getAsJsonObject(definition);
        return object.has("properties") ? object.getAsJsonObject("properties").get(property) : null;
    }

    private static Field fieldFor(final Class<?> type, final String serializedName) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (final Field field : c.getDeclaredFields()) {
                final SerializedName annotation = field.getAnnotation(SerializedName.class);
                if (annotation != null && (annotation.value().equals(serializedName)
                        || Arrays.asList(annotation.alternate()).contains(serializedName))) {
                    return field;
                }
            }
        }
        return null;
    }

    private static Class<?> elementTypeOf(final Field field) {
        if (List.class.isAssignableFrom(field.getType()) && field.getGenericType() instanceof ParameterizedType parameterized) {
            return (Class<?>) parameterized.getActualTypeArguments()[0];
        }
        return field.getType();
    }

    /** The value through the field's getter when there is one, since a getter may supply the default. */
    private static Object effectiveValue(final Object instance, final Field field) throws Exception {
        final String suffix = Character.toUpperCase(field.getName().charAt(0)) + field.getName().substring(1);
        for (final String name : List.of("get" + suffix, "is" + suffix)) {
            try {
                return instance.getClass().getMethod(name).invoke(instance);
            } catch (final NoSuchMethodException ignored) {
                // Try the next accessor name, then the field.
            }
        }
        field.setAccessible(true);
        return field.get(instance);
    }

    /** Compares a schema default with a model value. Strings compare without case, as Phileas reads them. */
    private static boolean sameValue(final JsonElement expected, Object actual) {
        if (actual instanceof java.util.Collection<?> collection && collection.size() == 1 && !expected.isJsonArray()) {
            actual = collection.iterator().next();
        }
        if (actual == null) {
            return expected.isJsonNull();
        }
        if (!expected.isJsonPrimitive()) {
            return expected.equals(new Gson().toJsonTree(actual));
        }
        final com.google.gson.JsonPrimitive primitive = expected.getAsJsonPrimitive();
        if (primitive.isNumber() && actual instanceof Number number) {
            return primitive.getAsDouble() == number.doubleValue();
        }
        if (primitive.isBoolean() && actual instanceof Boolean bool) {
            return primitive.getAsBoolean() == bool;
        }
        final String value = actual instanceof Enum<?> e ? e.name() : String.valueOf(actual);
        return primitive.isString() && primitive.getAsString().equalsIgnoreCase(value);
    }

    /** Fails unless the schema property has a matching field, allowing for a listed gap. */
    private static void assertModeled(final String definition, final String property, final Class<?> type) {

        final boolean modeled = serializedNamesOf(type).contains(property);
        final String key = definition + "." + property;

        if (EXPECTED_GAPS.containsKey(key)) {
            Assertions.assertFalse(modeled, key + " is modeled now. Remove it from EXPECTED_GAPS.");
        } else {
            Assertions.assertTrue(modeled, "The policy schema declares " + key + " but " + type.getSimpleName()
                    + " has no matching @SerializedName field, so a policy setting it is silently dropped.");
        }

    }

    private static JsonObject schema() {
        return new Gson().fromJson(PolicySchema.getSchema(), JsonObject.class);
    }

    /** A policy that enables just the one filter, with whatever that filter requires. */
    private static String minimalPolicyFor(final String identifier) {

        final String body = switch (identifier) {
            case "identifiers" -> "[ { \"pattern\": \"[0-9]{4}\" } ]";
            case "sections" -> "[ { \"startPattern\": \"START\", \"endPattern\": \"END\" } ]";
            case "dictionaries" -> "[ { \"terms\": [ \"ada\" ] } ]";
            case "pheyes" -> "[ { } ]";
            default -> "{ }";
        };

        return "{ \"identifiers\": { \"" + identifier + "\": " + body + " } }";

    }

    private static final List<AbstractFilterStrategy> STRATEGIES = strategies();

    /** Every concrete filter strategy on the classpath, so the list cannot drift. */
    private static List<AbstractFilterStrategy> strategies() {

        final List<AbstractFilterStrategy> strategies = new ArrayList<>();

        try {

            final Path root = Path.of(AbstractFilterStrategy.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());

            try (var paths = Files.walk(root.resolve("ai/philterd/phileas/services/strategies"))) {

                for (final Path path : paths.filter(p -> p.getFileName().toString().endsWith("FilterStrategy.class")).toList()) {

                    final String name = root.relativize(path).toString()
                            .replace(File.separatorChar, '.').replace(".class", "");

                    final Class<?> type = Class.forName(name);

                    if (!Modifier.isAbstract(type.getModifiers())) {
                        strategies.add((AbstractFilterStrategy) type.getDeclaredConstructor().newInstance());
                    }

                }

            }

        } catch (final Exception ex) {
            throw new IllegalStateException("Could not load the filter strategies.", ex);
        }

        return strategies;

    }

    /** Where an expected gap's property lives, for the staleness check. */
    private static final Map<String, Class<?>> GAP_OWNERS = Map.of(
            "splitting", Splitting.class,
            "analysis", Analysis.class,
            "baseFilterStrategy", AbstractFilterStrategy.class,
            "dateFilterStrategy", DateFilterStrategy.class,
            "policy", Policy.class,
            "filterStreetAddress", StreetAddress.class);

    /**
     * Conformance gaps that exist today, with why. Each is asserted to still be a gap, so
     * implementing one fails this test until its entry is removed.
     */
    private static final Map<String, String> EXPECTED_GAPS = Map.of(
            "policy.classifiers", "Decision-model classifiers are not implemented yet (#564).",
            "filterStreetAddress.classifications", "Decision-model classifications are not implemented yet (#564).");

    /**
     * Identifiers the schema still declares that Phileas has retired, with why. A policy setting one is refused
     * when it is loaded. Each is asserted to still be declared, so the entry goes once the schema drops it.
     */
    private static final Map<String, String> RETIRED_IDENTIFIERS = Map.of();

    /**
     * Identifiers the schema declares that Phileas does not model yet, with why. Each is asserted to
     * still be unmodeled, so implementing one fails this test until its entry is removed.
     */
    private static final Map<String, String> UNMODELED_IDENTIFIERS = Map.of();

    /** Every {@code @SerializedName} value and alternate on the class and its superclasses. */
    private static Set<String> serializedNamesOf(final Class<?> type) {
        final Set<String> values = new HashSet<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (final Field field : c.getDeclaredFields()) {
                final SerializedName annotation = field.getAnnotation(SerializedName.class);
                if (annotation != null) {
                    values.add(annotation.value());
                    values.addAll(Arrays.asList(annotation.alternate()));
                }
            }
        }
        return values;
    }

    /** The Java type a policy field deserializes into, unwrapping a list. */
    private static Class<?> policyTypeOf(final Class<?> owner, final String serializedName) {
        for (Class<?> c = owner; c != null && c != Object.class; c = c.getSuperclass()) {
            for (final Field field : c.getDeclaredFields()) {
                final SerializedName annotation = field.getAnnotation(SerializedName.class);
                if (annotation != null && annotation.value().equals(serializedName)) {
                    if (List.class.isAssignableFrom(field.getType())) {
                        final Type generic = field.getGenericType();
                        if (generic instanceof ParameterizedType parameterized) {
                            return (Class<?>) parameterized.getActualTypeArguments()[0];
                        }
                    }
                    return field.getType();
                }
            }
        }
        return null;
    }

    /** The property names declared by a schema definition, following a $ref or array items. */
    private static Set<String> propertiesOf(final JsonObject schema, final String definition) {
        final JsonObject resolved = resolve(schema, schema.getAsJsonObject("$defs").get(definition));
        return resolved.has("properties") ? resolved.getAsJsonObject("properties").keySet() : Set.of();
    }

    private static JsonObject resolve(final JsonObject schema, final JsonElement element) {
        JsonObject object = element.getAsJsonObject();
        if (object.has("items")) {
            object = object.getAsJsonObject("items");
        }
        if (object.has("$ref")) {
            final String name = object.get("$ref").getAsString().replace("#/$defs/", "");
            return resolve(schema, schema.getAsJsonObject("$defs").get(name));
        }
        return object;
    }

    /** The definition name an identifier or config property points at. */
    private static String definitionFor(final JsonObject schema, final String owner, final String property) {
        JsonObject object = schema.getAsJsonObject("$defs").getAsJsonObject(owner)
                .getAsJsonObject("properties").getAsJsonObject(property);
        if (object.has("items")) {
            object = object.getAsJsonObject("items");
        }
        return object.has("$ref") ? object.get("$ref").getAsString().replace("#/$defs/", "") : null;
    }

    /** The names of every identifier (filter) declared under {@code $defs.identifiers.properties}. */
    private static Set<String> identifierNamesIn(final String schemaJson) {
        final JsonObject schema = new Gson().fromJson(schemaJson, JsonObject.class);
        return schema.getAsJsonObject("$defs")
                .getAsJsonObject("identifiers")
                .getAsJsonObject("properties")
                .keySet();
    }

    /** Every public static final String constant value declared on the class. */
    private static Set<String> stringConstantsOf(final Class<?> type) throws IllegalAccessException {
        final Set<String> values = new HashSet<>();
        for (final Field field : type.getDeclaredFields()) {
            final int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers) && field.getType() == String.class) {
                values.add((String) field.get(null));
            }
        }
        return values;
    }

    /** The union of every {@code strategy} property enum anywhere in the schema. */
    private static Set<String> strategyNamesIn(final String schemaJson) {
        final Set<String> names = new HashSet<>();
        collectStrategyEnums(new Gson().fromJson(schemaJson, JsonElement.class), names);
        return names;
    }

    private static void collectStrategyEnums(final JsonElement element, final Set<String> out) {
        if (element != null && element.isJsonObject()) {
            final JsonObject object = element.getAsJsonObject();
            for (final Map.Entry<String, JsonElement> entry : object.entrySet()) {
                final JsonElement value = entry.getValue();
                if ("strategy".equals(entry.getKey()) && value.isJsonObject()
                        && value.getAsJsonObject().has("enum")) {
                    for (final JsonElement enumValue : value.getAsJsonObject().getAsJsonArray("enum")) {
                        out.add(enumValue.getAsString());
                    }
                }
                collectStrategyEnums(value, out);
            }
        } else if (element != null && element.isJsonArray()) {
            for (final JsonElement value : element.getAsJsonArray()) {
                collectStrategyEnums(value, out);
            }
        }
    }

}
