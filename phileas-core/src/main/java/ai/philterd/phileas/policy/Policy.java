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

import ai.philterd.phisql.CompileResult;
import ai.philterd.phisql.Compiler;
import ai.philterd.phisql.PhiSQL;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.annotations.SerializedName;
import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

public class Policy {

    private static final Logger LOGGER = LogManager.getLogger(Policy.class);

    /**
     * Creates a {@link Policy} from a PhiSQL document. The PhiSQL is compiled to a JSON policy, which is read with
     * {@link #fromJson(String)}. The compiler's warnings are logged. {@link #fromPhiSQLWithWarnings(String)} returns
     * them.
     * @param phisql The PhiSQL document source.
     * @return The compiled {@link Policy}.
     * @throws PolicyCompilationException if the PhiSQL cannot be parsed or compiled, or compiles to a policy that is
     * not valid.
     */
    public static Policy fromPhiSQL(final String phisql) {
        return fromPhiSQLWithWarnings(phisql).policy();
    }

    /**
     * Creates a {@link Policy} from a PhiSQL document, as {@link #fromPhiSQL(String)} does, and returns the compiler's
     * warnings with it.
     * @param phisql The PhiSQL document source.
     * @return The compiled {@link Policy} and the warnings.
     * @throws PolicyCompilationException if the PhiSQL cannot be parsed or compiled, or compiles to a policy that is
     * not valid.
     */
    public static PolicyWithWarnings fromPhiSQLWithWarnings(final String phisql) {

        final CompileResult result;
        final Policy policy;
        try {
            result = new Compiler().compile(phisql);
            policy = fromJson(result.toJsonString());
        } catch (final PhiSQL.ParseException | Compiler.CompileException | InvalidPolicySchemaException ex) {
            // ParseException is for syntax errors, CompileException for semantic ones (unknown entity type,
            // strategy, and so on), and InvalidPolicySchemaException for what the compiler does not check, such as a
            // name set in OPTIONS. Wrap them in one type to catch, and keep the original message.
            throw new PolicyCompilationException("The PhiSQL document could not be compiled into a policy: "
                    + ex.getMessage(), ex);
        }

        // A warning can name an environment variable the policy reads a key from, but never quotes a key or a term.
        result.warnings().forEach(warning -> LOGGER.warn("PhiSQL compiler warning: {}", warning));

        return new PolicyWithWarnings(policy, result.warnings());

    }

    /**
     * Reads a {@link Policy} from JSON, refusing one that does not match the redaction policy schema. A misspelled or
     * unknown key is an error here. Reading a policy with Gson directly ignores the key, so the setting it meant to
     * make is lost. A top-level <code>name</code>, which policies from Philter have, is allowed and ignored.
     * @param json The JSON policy.
     * @return The {@link Policy}.
     * @throws InvalidPolicySchemaException if the policy is not valid. Its message lists what is wrong without quoting
     * a value from the policy.
     */
    public static Policy fromJson(final String json) {

        final JsonNode policy = PolicySchema.parse(json);
        if (policy == null) {
            throw new InvalidPolicySchemaException(List.of(PolicySchemaError.notJson()));
        }

        if (policy instanceof ObjectNode object) {
            object.remove("name");
        }

        final List<PolicySchemaError> errors = PolicySchema.check(policy);
        if (!errors.isEmpty()) {
            throw new InvalidPolicySchemaException(errors);
        }

        try {
            return new Gson().fromJson(json, Policy.class);
        } catch (final IllegalArgumentException | JsonParseException ex) {
            // The schema cannot express every rule, such as that a csv encoding exists. The cause is left out because
            // its message can quote the value.
            throw new InvalidPolicySchemaException(List.of(PolicySchemaError.unreadable(policy, Policy::isReadable)));
        }

    }

    private static boolean isReadable(final JsonNode policy) {
        try {
            new Gson().fromJson(policy.toString(), Policy.class);
            return true;
        } catch (final IllegalArgumentException | JsonParseException ex) {
            return false;
        }
    }

    /** The key of the policy description within the metadata. */
    private static final String DESCRIPTION = "description";

    // Descriptive information carried with the policy. Held as raw JSON so keys the
    // engine does not know about survive a load-and-save round trip. Never read during
    // filtering.
    @SerializedName("metadata")
    @Expose
    private JsonObject metadata;

    @SerializedName("config")
    @Expose
    private Config config = new Config();

    @SerializedName("crypto")
    @Expose
    private Crypto crypto;

    @SerializedName("fpe")
    @Expose
    private FPE fpe;

    @SerializedName("hmac")
    @Expose
    private Hmac hmac;

    @SerializedName("identifiers")
    @Expose
    private Identifiers identifiers = new Identifiers();

    @SerializedName("ignored")
    @Expose
    private List<Ignored> ignored = Collections.emptyList();

    @SerializedName("ignoredPatterns")
    @Expose
    private List<IgnoredPattern> ignoredPatterns = Collections.emptyList();

    @SerializedName("graphical")
    @Expose
    private Graphical graphical = new Graphical();

    @SerializedName("tabular")
    @Expose
    @JsonAdapter(Tabular.Adapter.class)
    private Tabular tabular;

    @SerializedName("generators")
    @Expose
    private Map<String, Generator> generators = Collections.emptyMap();

    @SerializedName("classifiers")
    @Expose
    private Map<String, Classifier> classifiers = Collections.emptyMap();

    // Memoized cache key. transient/static so it is excluded from JSON serialization and from
    // reflectionEquals.
    private static final Gson CACHE_KEY_GSON = new Gson();
    private transient volatile String cacheKey;

    /**
     * Returns a stable cache key for this policy: a SHA-256 hash of its JSON form, computed once and
     * memoized. Reusing one policy across many filter() calls (for example a per-row Spark or Kafka UDF)
     * then avoids re-serializing and re-hashing it on every call.
     *
     * <p>The key is a cryptographic hash because a filter cache can be shared by policies from different
     * authors, and two policies with the same key share one set of built filters, with the dictionaries,
     * keys and settings of whichever was built first. A key that could be made to collide would let one
     * policy be filtered with another's filters.
     *
     * <p>A policy is treated as immutable once it has been used for filtering: the key is computed on
     * first use and is not recomputed for that instance, so mutating the policy afterwards (at any
     * level, top-level or nested) does not change its key and is not supported. To change a policy,
     * build a new one.
     * @return The memoized SHA-256 hex key for this policy.
     */
    public String getCacheKey() {
        String key = cacheKey;
        if (key == null) {
            key = sha256(CACHE_KEY_GSON.toJson(this));
            cacheKey = key;
        }
        return key;
    }

    private static String sha256(final String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (final NoSuchAlgorithmException ex) {
            // Every Java platform is required to provide SHA-256.
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public boolean equals(Object o) {
        return EqualsBuilder.reflectionEquals(this, o);
    }

    @Override
    public int hashCode() {
        return new HashCodeBuilder(17, 37).
                append(crypto).
                append(identifiers).
                append(ignored).
                append(ignoredPatterns).
                append(config).
                toHashCode();
    }

    public Identifiers getIdentifiers() {
        return identifiers;
    }

    public void setIdentifiers(Identifiers identifiers) {
        this.identifiers = identifiers;
    }

    public List<Ignored> getIgnored() {
        return ignored;
    }

    public void setIgnored(List<Ignored> ignored) {
        this.ignored = ignored;
    }

    public Crypto getCrypto() {
        return crypto;
    }

    public void setCrypto(Crypto crypto) {
        this.crypto = crypto;
    }

    public List<IgnoredPattern> getIgnoredPatterns() {
        return ignoredPatterns;
    }

    public void setIgnoredPatterns(List<IgnoredPattern> ignoredPatterns) {
        this.ignoredPatterns = ignoredPatterns;
    }

    public JsonObject getMetadata() {
        return metadata;
    }

    public void setMetadata(JsonObject metadata) {
        this.metadata = metadata;
    }

    /**
     * Returns the policy's description, held in the metadata as {@code metadata.description} and
     * written there by a PhiSQL {@code DESCRIPTION} clause.
     * @return The description, or <code>null</code> when the policy has none.
     */
    public String getDescription() {

        if (metadata == null || !metadata.has(DESCRIPTION)) {
            return null;
        }

        final JsonElement description = metadata.get(DESCRIPTION);

        // The schema defines description as a string. Anything else (an object, an array, a null) has
        // no string form, so report it as absent rather than guessing at one.
        return description.isJsonPrimitive() ? description.getAsString() : null;

    }

    /**
     * Sets the policy's description, held in the metadata as {@code metadata.description}. Any other
     * metadata keys are left in place.
     * @param description The description. A <code>null</code> removes the description.
     */
    public void setDescription(final String description) {

        if (description == null) {

            if (metadata != null) {
                metadata.remove(DESCRIPTION);

                // Drop the section entirely once it is empty so it is not serialized as "metadata": {}.
                if (metadata.isEmpty()) {
                    metadata = null;
                }
            }

            return;

        }

        if (metadata == null) {
            metadata = new JsonObject();
        }

        metadata.addProperty(DESCRIPTION, description);

    }

    public Config getConfig() {
        return config;
    }

    public void setConfig(Config config) {
        this.config = config;
    }

    public Graphical getGraphical() {
        return graphical;
    }

    public void setGraphical(Graphical graphical) {
        this.graphical = graphical;
    }

    public FPE getFpe() {
        return fpe;
    }

    public void setFpe(FPE fpe) {
        this.fpe = fpe;
    }

    public Hmac getHmac() {
        return hmac;
    }

    public void setHmac(Hmac hmac) {
        this.hmac = hmac;
    }

    /**
     * The column rules for CSV and Excel documents.
     * @return The {@link Tabular} section, or <code>null</code> when the policy has none.
     */
    public Tabular getTabular() {
        return tabular;
    }

    public void setTabular(Tabular tabular) {
        this.tabular = tabular;
    }

    public Map<String, Generator> getGenerators() {
        return generators;
    }

    public void setGenerators(Map<String, Generator> generators) {
        this.generators = generators;
    }

    public Map<String, Classifier> getClassifiers() {
        return classifiers;
    }

    public void setClassifiers(Map<String, Classifier> classifiers) {
        this.classifiers = classifiers;
    }

}