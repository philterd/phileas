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
package ai.philterd.phileas.services.strategies;

import ai.philterd.phileas.model.conditions.ParsedCondition;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.Hmac;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.anonymization.AnonymizationMethod;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.classes.DefaultClassCues;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DocumentContextService;
import ai.philterd.phileas.services.generators.ReplacementGenerator;
import ai.philterd.phileas.services.generators.ReplacementValidator;
import ai.philterd.phileas.services.strategies.rules.KeyedDateShift;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;
import org.apache.commons.codec.binary.Hex;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.MatchResult;

/** Base for filter strategies: produces the replacement for a detected token. */
public abstract class AbstractFilterStrategy {

    public static final String DEFAULT_REDACTION = "{{{REDACTED-%t}}}";

    // Strips everything except letters and spaces from a joined window before keyword matching.
    // Compiled once rather than on every birthdate/deathdate check.
    private static final Pattern WINDOW_LETTERS_ONLY = Pattern.compile("[^a-zA-Z ]");

    public static final String REDACT = "REDACT";
    public static final String RANDOM_REPLACE = "RANDOM_REPLACE";
    public static final String STATIC_REPLACE = "STATIC_REPLACE";
    public static final String CRYPTO_REPLACE = "CRYPTO_REPLACE";
    public static final String FPE_ENCRYPT_REPLACE = "FPE_ENCRYPT_REPLACE";
    public static final String HASH_SHA256_REPLACE = "HASH_SHA256_REPLACE";
    public static final String HMAC_SHA256_REPLACE = "HMAC_SHA256_REPLACE";
    public static final String LAST_4 = "LAST_4";

    // One letter or digit, with any combining marks that follow it.
    private static final Pattern LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{Nd}]\\p{M}*+");
    private static final Pattern DIGIT = Pattern.compile("\\p{Nd}");
    public static final String MASK = "MASK";
    public static final String SAME = "SAME";
    public static final String TRUNCATE = "TRUNCATE";
    public static final String MAP_REPLACE = "MAP_REPLACE";
    public static final String LEADING = "LEADING";
    public static final String TRAILING = "TRAILING";

    // NER Person's name strategies
    public static final String ABBREVIATE = "ABBREVIATE";

    // Date strategies
    public static final String TRUNCATE_TO_YEAR = "TRUNCATE_TO_YEAR";
    public static final String SHIFT = "SHIFT";
    public static final String RELATIVE = "RELATIVE";

    // Zip code strategies
    public static final String ZERO_LEADING = "ZERO_LEADING";
    public static final String SAFE_HARBOR = "SAFE_HARBOR";

    // Scopes
    public static final String REPLACEMENT_SCOPE_DOCUMENT = "DOCUMENT";
    public static final String REPLACEMENT_SCOPE_CONTEXT = "CONTEXT";

    // Conditions
    public static final String TOKEN = "token";
    public static final String CONTEXT = "context";
    public static final String CONFIDENCE = "confidence";
    public static final String BIRTHDATE = "birthdate";
    public static final String DEATHDATE = "deathdate";
    public static final String BIRTHDATE_OR_DEATHDATE = "birthdate or deathdate";
    public static final String RESIDENTIAL = "residential";
    public static final String ORGANIZATIONAL = "organizational";
    public static final String ROLE_UNKNOWN = "role-unknown";

    // Conditions comparators
    public static final String STARTSWITH = "startswith";
    public static final String EQUALS = "==";
    public static final String NOT_EQUALS = "!=";
    public static final String GREATER_THAN = ">";
    public static final String LESS_THAN = "<";
    public static final String GREATER_THAN_EQUALS = ">=";
    public static final String LESS_THAN_EQUALS = "<=";
    public static final String IS = "is";
    public static final String IS_NOT = "is not";

    // The strategies StandardFilterStrategy implements, and so the ones every filter accepts unless
    // it overrides getAcceptedStrategies(). A strategy outside a filter's set is not an error: the
    // filter falls back to REDACT, which fails closed, but Filter warns about it so that a typo in,
    // say, CRYPTO_REPLACE does not quietly produce irreversible redaction. See issue #344.
    protected static final Set<String> STANDARD_STRATEGIES = Set.of(REDACT, RANDOM_REPLACE, STATIC_REPLACE,
            CRYPTO_REPLACE, FPE_ENCRYPT_REPLACE, HASH_SHA256_REPLACE, HMAC_SHA256_REPLACE, LAST_4, MASK, TRUNCATE,
            ABBREVIATE, MAP_REPLACE);

    @SerializedName("id")
    @Expose
    // No generated default: a random one would give each parse of the same policy a different cache key.
    protected String id;

    @SerializedName("strategy")
    @Expose
    protected String strategy = REDACT;

    @SerializedName("redactionFormat")
    @Expose
    protected String redactionFormat = DEFAULT_REDACTION;

    @SerializedName("replacementScope")
    @Expose
    protected String replacementScope = REPLACEMENT_SCOPE_DOCUMENT;

    @SerializedName("staticReplacement")
    @Expose
    protected String staticReplacement = "";

    @SerializedName("maskCharacter")
    @Expose
    protected String maskCharacter = "*";

    @SerializedName("maskLength")
    @Expose
    protected String maskLength = SAME;

    /** How many characters {@code TRUNCATE} leaves when the strategy does not set {@code truncateLeaveCharacters}. */
    public static final int DEFAULT_TRUNCATE_LEAVE_CHARACTERS = 4;

    @SerializedName("truncateLeaveCharacters")
    @Expose
    protected Integer truncateLeaveCharacters;

    @SerializedName("truncateCharacter")
    @Expose
    protected String truncateCharacter = "*";

    @SerializedName("truncateDirection")
    @Expose
    protected String truncateDirection = LEADING;

    @SerializedName("condition")
    @Expose
    protected String condition = "";

    @SerializedName("salt")
    @Expose
    protected boolean salt;

    @SerializedName("anonymizationMethod")
    @Expose
    protected AnonymizationMethod anonymizationMethod = AnonymizationMethod.REALISTIC;

    @SerializedName("anonymizationCandidates")
    @Expose
    protected List<String> anonymizationCandidates = Collections.emptyList();

    // MAP_REPLACE: inline lookup table mapping a detected value to its replacement. Inline entries
    // take precedence over any loaded from mappingFiles.
    @SerializedName("mappings")
    @Expose
    protected Map<String, String> mappings = Collections.emptyMap();

    // MAP_REPLACE: local TSV file paths (one tab-delimited key/value pair per row) merged into the
    // lookup table at policy-load time. Inline mappings override entries loaded from files.
    @SerializedName("mappingFiles")
    @Expose
    protected List<String> mappingFiles = Collections.emptyList();

    // MAP_REPLACE: whether lookup-table keys are matched case-sensitively.
    @SerializedName("caseSensitive")
    @Expose
    protected boolean caseSensitive;

    // MAP_REPLACE: name of a generator declared in the policy's top-level generators block, invoked
    // to produce a replacement for a detected value absent from the lookup table.
    @SerializedName("generator")
    @Expose
    protected String generator;

    // MAP_REPLACE: terminal strategy applied when a detected value is absent from the lookup table and
    // no generator is set, or when the generator fails, times out, or returns invalid output.
    // Color of the redaction bar drawn for this strategy's spans in a PDF. No effect on text.
    @SerializedName("color")
    @Expose
    protected String color;

    @SerializedName("fallbackStrategy")
    @Expose
    protected String fallbackStrategy = REDACT;

    /** How many hex characters {@code HMAC_SHA256_REPLACE} keeps when the strategy does not set {@code hmacLength}. */
    public static final int DEFAULT_HMAC_LENGTH = 64;
    public static final int MIN_HMAC_LENGTH = 16;

    @SerializedName("hmacLength")
    @Expose
    protected Integer hmacLength;

    /** The {@code HMAC_SHA256_REPLACE} template when the strategy does not set {@code hmacFormat}: the token alone. */
    public static final String DEFAULT_HMAC_FORMAT = "%h";

    @SerializedName("hmacFormat")
    @Expose
    protected String hmacFormat;

    protected transient AnonymizationService anonymizationService;

    // HMAC_SHA256_REPLACE state, set when the filter is built: the policy's key, and whether a custom identifier's
    // values are lowercased before they are hashed.
    protected transient Hmac hmac;
    protected transient boolean hmacCaseInsensitive;

    // MAP_REPLACE resolved state, populated when the filter is built (see Filter): the normalized
    // lookup table (inline mappings merged over any loaded from mappingFiles), the resolved generator
    // instance, and the validator that re-scans generated values for reintroduced PII. All transient
    // so they are excluded from JSON.
    protected transient Map<String, String> resolvedMappings;
    protected transient ReplacementGenerator replacementGenerator;
    protected transient ReplacementValidator replacementValidator;

    // Guards against unbounded recursion when a generated MAP_REPLACE value is re-scanned for PII: the
    // re-scan runs the policy's filters over the candidate, and any MAP_REPLACE strategy encountered
    // during that pass must not itself invoke a generator (which would re-scan again). The flag is
    // per-thread because filtering can run concurrently on a shared filter set.
    private static final ThreadLocal<Boolean> RESCANNING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** @return whether the current thread is inside a generated-value PII re-scan. */
    public static boolean isRescanning() {
        return RESCANNING.get();
    }

    /** Marks (or clears) the current thread as being inside a generated-value PII re-scan. */
    public static void setRescanning(final boolean rescanning) {
        if (rescanning) {
            RESCANNING.set(Boolean.TRUE);
        } else {
            RESCANNING.remove();
        }
    }

    /**
     * Gets the replacement for a token.
     * @param classification The filter type classification.
     * @param context The name of the context.
     * @param token The token.
     * @param window The window containing the token.
     * @param crypto The encryption key used to encrypt values when enabled, otherwise <code>null</code>.
     * @param fpe The {@link FPE} information for format-preserving encryption.
     * @param anonymizationService The {@link AnonymizationService} for the token.
     * @param filterPattern The filter pattern that identified the filter, or <code>null</code> if no pattern was used.
     * @return A replacement value for a token.
     */
    public abstract Replacement getReplacement(ContextService contextService, String classification, String context, String token,
                                               String[] window, Crypto crypto, FPE fpe,
                                               AnonymizationService anonymizationService, FilterPattern filterPattern) throws Exception;

    /**
     * Evaluates the condition on the given token.
     * @param policy The policy being applied.
     * @param context The name of the context.
     * @param token The token.
     * @param window The window containing the token.
     * @param condition The condition to evaluate.
     * @param confidence The span's confidence.
     * @return <code>true</code> if the condition matches; otherwise <code>false</code>.
     */
    public abstract boolean evaluateCondition(Policy policy, String context, String token,
                                              String[] window, String condition, double confidence);

    /**
     * Evaluates the condition on a token whose classes are known, for {@code token is "birthdate"} and the like. Only
     * the strategies of filters whose values have classes use them.
     * @param policy The policy being applied.
     * @param context The name of the context.
     * @param token The token.
     * @param window The window containing the token.
     * @param condition The condition to evaluate.
     * @param confidence The span's confidence.
     * @param classes The token's classes, or <code>null</code> if they were not decided.
     * @return <code>true</code> if the condition matches; otherwise <code>false</code>.
     */
    public boolean evaluateCondition(Policy policy, String context, String token, String[] window, String condition,
                                     double confidence, Set<String> classes) {
        return evaluateCondition(policy, context, token, window, condition, confidence);
    }

    public abstract FilterType getFilterType();

    protected String getRedactedToken(String token, String label, FilterType filterType) {

        // These are literal placeholder substitutions, so use String.replace rather than
        // replaceAll: it avoids compiling a Pattern on every call, and (for %v) avoids treating the
        // detected token as a regex replacement string - a token containing '$' or '\' would
        // otherwise throw and abort redaction of the document.
        // A filter without a classification has no label, so %l becomes empty rather than staying literal.
        String replacement = getValueOrDefault(redactionFormat, DEFAULT_REDACTION)
                .replace("%t", filterType.getType())
                .replace("%l", StringUtils.defaultString(label));

        replacement = replacement.replace("%v", token);

        return replacement;

    }

    /**
     * Evaluates a token condition.
     * @param parsedCondition The {@link ParsedCondition} to evaluate.
     * @param token The token.
     * @param window The window surrounding the token.
     * @return <code>true</code> if the condition is satisfied; otherwise <code>false</code>.
     */
    protected boolean evaluateTokenCondition(ParsedCondition parsedCondition, String token, String[] window) {
        return evaluateTokenCondition(parsedCondition, token, window, null);
    }

    /**
     * Evaluates a token condition.
     * @param parsedCondition The {@link ParsedCondition} to evaluate.
     * @param token The token.
     * @param window The window surrounding the token.
     * @param classes The token's classes, or <code>null</code> to decide a date's from its window and the default
     *                cue words.
     * @return <code>true</code> if the condition is satisfied; otherwise <code>false</code>.
     */
    protected boolean evaluateTokenCondition(ParsedCondition parsedCondition, String token, String[] window,
                                             Set<String> classes) {

        boolean conditionSatisfied = false;

        final String value = parsedCondition.getValue().replace("\"", "");

        switch (parsedCondition.getOperator().toLowerCase(Locale.ROOT)) {
            case STARTSWITH:
                conditionSatisfied = (token.startsWith(value));
                break;
            case EQUALS:
                conditionSatisfied = (token.equalsIgnoreCase(value));
                break;
            case NOT_EQUALS:
                conditionSatisfied = !(token.equalsIgnoreCase(value));
                break;
            case IS:
                conditionSatisfied = isInClass(value, window, classes);
                break;
            case IS_NOT:
                conditionSatisfied = !isInClass(value, window, classes);
                break;

        }

        return conditionSatisfied;

    }

    private boolean isInClass(final String value, final String[] window, final Set<String> classes) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case BIRTHDATE -> classes == null ? isBirthdate(window) : classes.contains(BIRTHDATE);
            case DEATHDATE -> classes == null ? isDeathdate(window) : classes.contains(DEATHDATE);
            case BIRTHDATE_OR_DEATHDATE -> isInClass(BIRTHDATE, window, classes) || isInClass(DEATHDATE, window, classes);
            default -> {
                // Other values are refused when the policy loads.
                if (classes == null) {
                    throw new IllegalStateException("The class of a " + getFilterType().getType() + " was not decided.");
                }
                yield classes.contains(value.toLowerCase(Locale.ROOT));
            }
        };
    }

    /**
     * Joins the window tokens and strips them down to lower-cased letters and spaces, ready for
     * keyword matching. Uses a precompiled pattern.
     */
    public static String cleanWindow(final String[] window) {
        return WINDOW_LETTERS_ONLY.matcher(StringUtils.join(window, " ")).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /**
     * Determines if a token (date) is a birthdate based on the context.
     * @param window The window surrounding the token.
     * @return <code>true</code> if the date is found to be a birthdate, otherwise <code>false</code>.
     */
    protected boolean isBirthdate(String[] window) {
        return DefaultClassCues.isBirthdate(cleanWindow(window));
    }

    /**
     * Determines if a token (date) is a death date based on the context.
     * @param window The window surrounding the token.
     * @return <code>true</code> if the date is found to be a death date, otherwise <code>false</code>.
     */
    protected boolean isDeathdate(String[] window) {
        return DefaultClassCues.isDeathdate(cleanWindow(window));
    }

    /**
     * Gets the value of an object or the <code>defaultValue</code> if the value is <code>null</code>.
     * @param value The value.
     * @param defaultValue The default value.
     * @param <T> The type of object.
     * @return The value of the object or the <code>defaultValue</code> if the value is <code>null</code>.
     */
    protected static<T> T getValueOrDefault(T value, T defaultValue) {
        return value == null ? defaultValue : value;
    }

    /**
     * Reduces a token to the uppercase initials of its whitespace-separated words, so
     * <code>John Smith</code> and <code>john smith</code> both produce <code>JS</code> and a
     * single-token value such as <code>john</code> produces <code>J</code>. An empty or
     * whitespace-only token yields an empty string. This is the shared {@code ABBREVIATE} behavior
     * used by every strategy and matches the phileas-python and phileas-dotnet ports.
     * @param token The detected value.
     * @return The uppercase initials of the token's words.
     */
    protected static String abbreviate(final String token) {
        final StringBuilder initials = new StringBuilder();
        for (final String word : token.trim().split("\\s+")) {
            if (!word.isEmpty()) {
                initials.append(Character.toUpperCase(word.charAt(0)));
            }
        }
        return initials.toString();
    }

    /**
     * Applies the {@code TRUNCATE} strategy. At most <code>length - 1</code> characters are kept, so a
     * token is never returned unchanged.
     * @param token The detected value.
     * @return The truncated token.
     */
    protected String truncate(final String token) {
        final int leaveCharacters = Math.min(Math.max(getValueOrDefault(truncateLeaveCharacters, DEFAULT_TRUNCATE_LEAVE_CHARACTERS), 1),
                Math.max(token.length() - 1, 0));
        final String removed = StringUtils.repeat(getValueOrDefault(truncateCharacter, "*"), token.length() - leaveCharacters);
        if (Strings.CI.equals(getValueOrDefault(truncateDirection, LEADING), LEADING)) {
            return token.substring(0, leaveCharacters) + removed;
        }
        return removed + token.substring(token.length() - leaveCharacters);
    }

    /**
     * Gets the last four letters or digits of a token, leaving out any other characters, such as the spaces and
     * hyphens between groups, so a value gives the same result however it is grouped. A combining mark, such as an
     * accent, stays with its letter and is not counted.
     * @param token The token.
     * @return The last four letters or digits, or <code>null</code> if they could be all of the token's value: it has
     *         four or fewer digits, or, with no digits, four or fewer letters. Letters are not counted with digits
     *         because they can be a word matched with the value, as in <code>age 39</code> or <code>USD 12.50</code>.
     */
    protected static String lastFour(final String token) {
        final List<String> kept = LETTER_OR_DIGIT.matcher(token).results().map(MatchResult::group).toList();
        final long digits = DIGIT.matcher(token).results().count();
        final long counted = digits > 0 ? digits : kept.size();
        return counted <= 4 ? null : String.join("", kept.subList(kept.size() - 4, kept.size()));
    }

    /**
     * Gets an anonymized token for a token. This function is called by <code>getReplacement</code>.
     * @param replacementScope The replacement scope.
     * @param token The token to anonymize.
     * @param anonymizationService The {@link AnonymizationService} for the token.
     * @param filterType The {@link FilterType}.
     * @return An anonymized version of the token. Never <code>null</code>: a replacement is always
     *         produced so a detected token is never left unredacted.
     */
    protected String getAnonymizedToken(final ContextService contextService, final String replacementScope, final String token, AnonymizationService anonymizationService, final String filterType) {

        if (this.anonymizationService != null) {
            anonymizationService = this.anonymizationService;
        }

        // Effectively-final reference so it can be captured by the supplier lambda below.
        final AnonymizationService service = anonymizationService;

        final String replacement;

        if(replacementScope.equalsIgnoreCase(REPLACEMENT_SCOPE_CONTEXT)) {

            // CONTEXT scope: reuse a previously generated replacement for this token so the same
            // value is anonymized consistently across documents in the context. This is done
            // atomically: a separate contains/get/else-generate-put sequence let two threads that
            // saw the same token concurrently both miss, generate different replacements, and
            // store conflicting values - breaking the consistency guarantee and losing one of the
            // replacements. computeReplacementIfAbsent invokes the supplier at most once per token.
            // A replacement is always generated (rather than skipping when the token happens to
            // equal an existing replacement value, which previously produced a null replacement
            // and left the token unredacted), so the detected token is always redacted.
            replacement = contextService.computeReplacementIfAbsent(
                    token, filterType, () -> service.anonymize(token));

        } else {

            // DOCUMENT scope (the default): the same rule reuses the replacement for a value throughout one filter call,
            // from a map kept for that call only and never the caller's context. A filter used on its own, outside
            // a filter call, has no such map.
            final DocumentContextService document = DocumentContextService.of(contextService);
            replacement = document != null
                    ? document.computeDocumentReplacementIfAbsent(this, token, filterType, () -> service.anonymize(token))
                    : service.anonymize(token);

        }

        return replacement;

    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    /**
     * The strategy names this filter strategy implements, compared case-insensitively. A name
     * outside this set falls
     * back to redaction; {@link ai.philterd.phileas.filters.Filter} warns when a policy asks for one.
     * @return The accepted strategy names.
     */
    public Set<String> getAcceptedStrategies() {
        return STANDARD_STRATEGIES;
    }

    /**
     * The work this strategy needs done once per unit of a document before strategies are chosen, such as finding
     * the identifier a keyed date shift uses. A policy with any strategy that has one is filtered in two passes (see
     * {@link ai.philterd.phileas.services.context.DocumentPasses}). The same step object should be returned each
     * time, so it runs once however many strategies share it. The step runs for the policy's own strategies; a
     * copy of the strategy, such as one a CSV or Excel column rule filters with, reads what it stored by key, so
     * the key must not depend on the strategy or step object. Calls running at the same time share the step, so it
     * must keep what it finds in the unit, not in its own fields.
     * @return The step, or {@code null}, the default, if the strategy needs none.
     */
    public ai.philterd.phileas.services.context.DocumentStep getDocumentStep() {
        return null;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }

    public String getRedactionFormat() {
        return redactionFormat;
    }

    public void setRedactionFormat(String redactionFormat) {
        this.redactionFormat = redactionFormat;
    }

    public String getReplacementScope() {
        return replacementScope;
    }

    public void setReplacementScope(String replacementScope) {
        this.replacementScope = replacementScope;
    }

    public String getStaticReplacement() {
        return staticReplacement;
    }

    public void setStaticReplacement(String staticReplacement) {
        this.staticReplacement = staticReplacement;
    }

    public void setMaskCharacter(String maskCharacter) {
        this.maskCharacter = maskCharacter;
    }

    public String getMaskCharacter() {
        return maskCharacter;
    }

    public void setMaskLength(String maskLength) {
        this.maskLength = maskLength;
    }

    public String getMaskLength() {
        return maskLength;
    }

    public void setTruncateLeaveCharacters(Integer truncateLeaveCharacters) {

        // Make sure it is a valid value.
        if(truncateLeaveCharacters >= 1) {
            this.truncateLeaveCharacters = truncateLeaveCharacters;
        } else {
            throw new IllegalArgumentException("Truncate leave characters must be greater than or equal to 1");
        }

    }

    /**
     * How many characters {@code TRUNCATE} leaves.
     * @return The strategy's setting, or {@link #DEFAULT_TRUNCATE_LEAVE_CHARACTERS} when it has none.
     */
    public Integer getTruncateLeaveCharacters() {
        return getValueOrDefault(truncateLeaveCharacters, DEFAULT_TRUNCATE_LEAVE_CHARACTERS);
    }

    public String getTruncateCharacter() {
        return truncateCharacter;
    }

    public void setTruncateCharacter(String truncateCharacter) {
        this.truncateCharacter = truncateCharacter;
    }

    public String getTruncateDirection() {
        return truncateDirection;
    }

    public void setTruncateDirection(String truncateDirection) {
        this.truncateDirection = truncateDirection;
    }

    public void setConditions(String condition) {
        this.condition = condition;
    }

    public String getCondition() {
        return condition;
    }

    public boolean isSalt() {
        return salt;
    }

    public int getHmacLength() {
        return hmacLength == null ? DEFAULT_HMAC_LENGTH : hmacLength;
    }

    public void setHmacLength(final Integer hmacLength) {
        this.hmacLength = hmacLength;
    }

    public String getHmacFormat() {
        return hmacFormat == null ? DEFAULT_HMAC_FORMAT : hmacFormat;
    }

    public void setHmacFormat(final String hmacFormat) {
        this.hmacFormat = hmacFormat;
    }

    public Hmac getHmac() {
        return hmac;
    }

    public void setHmac(final Hmac hmac) {
        this.hmac = hmac;
    }

    public boolean isHmacCaseInsensitive() {
        return hmacCaseInsensitive;
    }

    public void setHmacCaseInsensitive(final boolean hmacCaseInsensitive) {
        this.hmacCaseInsensitive = hmacCaseInsensitive;
    }

    /**
     * The {@code HMAC_SHA256_REPLACE} replacement: the lowercase hex HMAC-SHA256 of the token, normalized as a keyed
     * date shift normalizes an identifier, under the policy's key, cut to {@code hmacLength} characters, and written
     * in {@code hmacFormat}.
     * @param token The value as found in the text.
     * @param label The filter's label, or {@code null} when it has none.
     * @param filterType The type of the filter that found it.
     * @return The replacement.
     */
    protected String getHmacReplacement(final String token, final String label, final FilterType filterType) {
        return getHmacReplacement(token, filterType, filterType.getType(), label);
    }

    /**
     * @param type What {@code %t} is replaced with.
     * @param label What {@code %l} is replaced with, or {@code null} for nothing.
     */
    protected String getHmacReplacement(final String token, final FilterType filterType, final String type,
                                        final String label) {

        final String key = hmac == null ? null : hmac.getKey();
        if (StringUtils.isEmpty(key)) {
            // Checked when the filter is built, so this is reached only by a filter built without its configuration.
            throw new IllegalStateException("HMAC_SHA256_REPLACE needs the policy's hmac key.");
        }

        final String normalized = KeyedDateShift.normalize(token, filterType, hmacCaseInsensitive);
        final String hex = Hex.encodeHexString(new HmacUtils(HmacAlgorithms.HMAC_SHA_256,
                key.getBytes(StandardCharsets.UTF_8)).hmac(normalized.getBytes(StandardCharsets.UTF_8)));

        return formatHmac(getHmacFormat(), hex.substring(0, getHmacLength()), type, label);

    }

    /*
     * One pass, left to right, so a substituted value, such as a label containing %h, is never scanned again. Any
     * other character, including a % not followed by h, t, or l, is written as it is.
     */
    static String formatHmac(final String format, final String token, final String type, final String label) {

        final StringBuilder out = new StringBuilder(format.length() + token.length());

        for (int i = 0; i < format.length(); i++) {
            final char c = format.charAt(i);
            final char next = i + 1 < format.length() ? format.charAt(i + 1) : 0;
            if (c == '%' && (next == 'h' || next == 't' || next == 'l')) {
                out.append(next == 'h' ? token : next == 't' ? type : StringUtils.defaultString(label));
                i++;
            } else {
                out.append(c);
            }
        }

        return out.toString();

    }

    public void setSalt(boolean salt) {
        this.salt = salt;
    }

    public AnonymizationMethod getAnonymizationMethod() {
        return anonymizationMethod;
    }

    public void setAnonymizationMethod(AnonymizationMethod anonymizationMethod) {
        this.anonymizationMethod = anonymizationMethod;
    }

    public List<String> getAnonymizationCandidates() {
        return anonymizationCandidates;
    }

    public void setAnonymizationCandidates(List<String> anonymizationCandidates) {
        this.anonymizationCandidates = anonymizationCandidates;
    }

    public AnonymizationService getAnonymizationService() {
        return anonymizationService;
    }

    public void setAnonymizationService(AnonymizationService anonymizationService) {
        this.anonymizationService = anonymizationService;
    }

    public Map<String, String> getMappings() {
        return mappings;
    }

    public void setMappings(Map<String, String> mappings) {
        this.mappings = mappings;
    }

    public List<String> getMappingFiles() {
        return mappingFiles;
    }

    public void setMappingFiles(List<String> mappingFiles) {
        this.mappingFiles = mappingFiles;
    }

    public boolean isCaseSensitive() {
        return caseSensitive;
    }

    public void setCaseSensitive(boolean caseSensitive) {
        this.caseSensitive = caseSensitive;
    }

    public String getGenerator() {
        return generator;
    }

    public void setGenerator(String generator) {
        this.generator = generator;
    }

    public String getFallbackStrategy() {
        return fallbackStrategy;
    }

    public void setFallbackStrategy(String fallbackStrategy) {
        this.fallbackStrategy = fallbackStrategy;
    }

    public ReplacementGenerator getReplacementGenerator() {
        return replacementGenerator;
    }

    public void setReplacementGenerator(ReplacementGenerator replacementGenerator) {
        this.replacementGenerator = replacementGenerator;
    }

    public ReplacementValidator getReplacementValidator() {
        return replacementValidator;
    }

    public void setReplacementValidator(ReplacementValidator replacementValidator) {
        this.replacementValidator = replacementValidator;
    }

    /**
     * Builds the resolved MAP_REPLACE lookup table by merging the inline {@code mappings} over any
     * entries provided from {@code mappingFiles}, normalizing each key for the configured case
     * sensitivity. Called once when the filter is built.
     * @param fileMappings Entries loaded from {@code mappingFiles}, or {@code null} if none.
     */
    public void initializeMappings(final Map<String, String> fileMappings) {

        final Map<String, String> resolved = new LinkedHashMap<>();

        if (fileMappings != null) {
            for (final Map.Entry<String, String> entry : fileMappings.entrySet()) {
                resolved.put(normalizeMappingKey(entry.getKey()), entry.getValue());
            }
        }

        // Inline mappings override entries loaded from files.
        if (mappings != null) {
            for (final Map.Entry<String, String> entry : mappings.entrySet()) {
                resolved.put(normalizeMappingKey(entry.getKey()), entry.getValue());
            }
        }

        this.resolvedMappings = resolved;

    }

    /**
     * Looks up a detected token in the resolved MAP_REPLACE lookup table.
     * @param token The detected value.
     * @return The mapped replacement, or {@code null} if the token is absent from the table.
     */
    protected String lookupMapping(final String token) {

        // The lookup table is normally built by Filter when the strategy is wired up; fall back to the
        // inline mappings only (single-threaded callers such as unit tests) if it was not.
        if (resolvedMappings == null) {
            initializeMappings(null);
        }

        return resolvedMappings.get(normalizeMappingKey(token));

    }

    private String normalizeMappingKey(final String key) {
        return caseSensitive ? key : key.toLowerCase(Locale.ROOT);
    }

}