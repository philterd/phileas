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
package ai.philterd.phileas.services.strategies.rules;

import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.PolicyEnvironment;
import ai.philterd.phileas.policy.ShiftKey;
import ai.philterd.phileas.policy.filters.Identifier;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DocumentContextService;
import ai.philterd.phileas.services.context.DocumentStep;
import ai.philterd.phileas.services.context.DocumentUnit;
import org.apache.commons.lang3.Strings;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

/**
 * A keyed date shift: the offset, in days, that a date filter's {@code SHIFT} with a {@link ShiftKey} moves every date
 * in a unit of a document by. The offset is computed from an identifier's normalized value under a secret key, so the
 * same value and key always give the same offset, and an ETL job outside Phileas can compute it too:
 * <ol>
 *     <li>Normalize the value (see {@link #normalize(String, FilterType, boolean)}).</li>
 *     <li>Compute HMAC-SHA256 of the normalized value's UTF-8 bytes, with the key's UTF-8 bytes as the HMAC key.</li>
 *     <li>Read the first 8 bytes of the result, big-endian, as an unsigned integer {@code n}, and let
 *         {@code w = maxDays - minDays + 1}.</li>
 *     <li>The offset is {@code minDays + (n mod w)} days, negated when {@code n div w} is odd.</li>
 * </ol>
 */
public final class KeyedDateShift {

    /** The built-in filters a shift key may name, by their key under {@code identifiers}. */
    public static final Map<String, FilterType> FILTERS;

    static {
        final Map<String, FilterType> filters = new LinkedHashMap<>();
        filters.put("ssn", FilterType.SSN);
        filters.put("itin", FilterType.ITIN);
        filters.put("canadaSin", FilterType.CANADA_SIN);
        filters.put("medicalRecordNumber", FilterType.MEDICAL_RECORD_NUMBER);
        filters.put("healthPlanMemberId", FilterType.HEALTH_PLAN_MEMBER_ID);
        filters.put("mbi", FilterType.MBI);
        filters.put("driversLicense", FilterType.DRIVERS_LICENSE_NUMBER);
        filters.put("passportNumber", FilterType.PASSPORT_NUMBER);
        FILTERS = Collections.unmodifiableMap(filters);
    }

    /** What a document step found in a unit, stored in the unit for the strategy to read. */
    record Found(boolean ambiguous, long offset) {
    }

    private KeyedDateShift() {
    }

    /**
     * Normalizes an identifier's value before it is hashed and before values are compared. Every value is first
     * converted with Unicode NFKC. Then an SSN, ITIN, or Canadian SIN keeps only its ASCII digits; a medical record
     * number, health plan member ID, MBI, driver's license number, passport number, or financial account number is upper-cased, with spaces
     * (U+0020) and hyphens (U+002D) removed; and a custom identifier's value has surrounding whitespace removed, and is
     * lowercased when every custom identifier with its classification is case-insensitive. Changing this changes every
     * offset.
     * @param value The value as found in the text.
     * @param filterType The type of the filter that found it.
     * @param caseInsensitive For a custom identifier, whether every custom identifier with its classification is
     *                        case-insensitive.
     * @return The normalized value.
     */
    public static String normalize(final String value, final FilterType filterType, final boolean caseInsensitive) {

        final String nfkc = Normalizer.normalize(value, Normalizer.Form.NFKC);

        return switch (filterType) {
            case SSN, ITIN, CANADA_SIN -> {
                final StringBuilder digits = new StringBuilder();
                for (int i = 0; i < nfkc.length(); i++) {
                    final char c = nfkc.charAt(i);
                    if (c >= '0' && c <= '9') {
                        digits.append(c);
                    }
                }
                yield digits.toString();
            }
            case MEDICAL_RECORD_NUMBER, HEALTH_PLAN_MEMBER_ID, MBI, DRIVERS_LICENSE_NUMBER, PASSPORT_NUMBER,
                    FINANCIAL_ACCOUNT ->
                    nfkc.toUpperCase(Locale.ROOT).replace(" ", "").replace("-", "");
            default -> caseInsensitive ? nfkc.strip().toLowerCase(Locale.ROOT) : nfkc.strip();
        };

    }

    /**
     * The offset for a normalized value, in days, in {@code [-maxDays, -minDays]} or {@code [minDays, maxDays]}.
     * @param normalized The normalized value.
     * @param key The secret key.
     * @param minDays The fewest days a date is moved, at least 1.
     * @param maxDays The most days a date is moved, at least {@code minDays}.
     * @return The offset in days.
     */
    public static long offsetDays(final String normalized, final String key, final int minDays, final int maxDays) {

        final byte[] hmac;
        try {
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            hmac = mac.doFinal(normalized.getBytes(StandardCharsets.UTF_8));
        } catch (final GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available.", e);
        }

        final long n = ByteBuffer.wrap(hmac, 0, 8).getLong();
        final long window = (long) maxDays - minDays + 1;
        final long offset = minDays + Long.remainderUnsigned(n, window);

        return (Long.divideUnsigned(n, window) & 1) == 1 ? -offset : offset;

    }

    /**
     * The step that finds a unit's values of the identifier a shift key names and stores what the strategy needs: one
     * offset, or that the unit has none or several different values. The values considered are the spans of the
     * named filter or custom identifier that are not ignored, that remain once overlapping spans are resolved
     * provisionally, and that are not fragments of a value cut at the edge of a part.
     * @param shiftKey The shift key.
     * @return The step.
     */
    static DocumentStep step(final ShiftKey shiftKey) {

        final FilterType filterType = shiftKey.getFilter() != null ? FILTERS.get(shiftKey.getFilter()) : FilterType.IDENTIFIER;

        return unit -> {

            // A fragment is in no distinct span, so only whole values remain.
            final Set<List<Object>> whole = new HashSet<>();
            for (final Span span : unit.distinctSpans()) {
                whole.add(List.of(span.getFilterType(), String.valueOf(span.getClassification()), String.valueOf(span.getText())));
            }

            final List<String> values = new ArrayList<>();
            for (final Span span : unit.resolvedSpans()) {
                if (span.isIgnored() || span.getFilterType() != filterType || span.getText() == null) {
                    continue;
                }
                if (shiftKey.getClassification() != null && !shiftKey.getClassification().equals(span.getClassification())) {
                    continue;
                }
                if (!whole.contains(List.of(span.getFilterType(), String.valueOf(span.getClassification()), span.getText()))) {
                    continue;
                }
                final String normalized = normalize(span.getText(), filterType, shiftKey.isCaseInsensitive());
                if (!normalized.isEmpty() && !values.contains(normalized)) {
                    values.add(normalized);
                }
            }

            if (!values.isEmpty()) {
                final long offset = offsetDays(values.get(0), key(shiftKey), shiftKey.getMinDays(), shiftKey.getMaxDays());
                unit.put(stateKey(shiftKey), new Found(values.size() > 1, offset));
            }

        };

    }

    /**
     * The offset a date is moved by under a shift key in this filter call: from the value the caller passed, if any;
     * otherwise from the identifier found in the date's unit, or from the first one found when the unit has several
     * and {@code whenAmbiguous} is {@code FIRST}. Empty when the date is to be handled as {@code whenMissing} or
     * {@code whenAmbiguous} says instead, which for {@code REDACT} is redaction.
     * @param shiftKey The shift key.
     * @param contextService The filter call's context service.
     * @return The offset in days, or empty.
     */
    static OptionalLong offset(final ShiftKey shiftKey, final ContextService contextService) {

        final DocumentContextService document = DocumentContextService.of(contextService);
        final String callerValue = document != null ? document.getShiftKeyValue() : null;
        if (callerValue != null && !callerValue.isBlank()) {
            return OptionalLong.of(offsetDays(callerValue.strip(), key(shiftKey), shiftKey.getMinDays(), shiftKey.getMaxDays()));
        }

        final DocumentUnit unit = DocumentContextService.currentUnit(contextService);
        if (unit == null || !(unit.get(stateKey(shiftKey)) instanceof Found found)) {
            return OptionalLong.empty();
        }

        if (found.ambiguous() && !Strings.CI.equals(shiftKey.getWhenAmbiguous(), ShiftKey.FIRST)) {
            return OptionalLong.empty();
        }

        return OptionalLong.of(found.offset());

    }

    /**
     * Refuses a policy whose date strategies use a shift key wrongly, before any filter is built, and records whether
     * a custom identifier a shift key names is case-insensitive.
     * @param policy The policy.
     * @throws IllegalArgumentException if a shift key is invalid.
     */
    public static void validate(final Policy policy) {

        if (policy.getIdentifiers() == null || policy.getIdentifiers().getDate() == null
                || policy.getIdentifiers().getDate().getDateFilterStrategies() == null) {
            return;
        }

        for (final DateFilterStrategy strategy : policy.getIdentifiers().getDate().getDateFilterStrategies()) {
            if (strategy != null && strategy.getShiftKey() != null) {
                validate(policy, strategy, strategy.getShiftKey());
            }
        }

    }

    private static void validate(final Policy policy, final DateFilterStrategy strategy, final ShiftKey shiftKey) {

        if (!Strings.CI.equals(strategy.getStrategy(), DateFilterStrategy.SHIFT)) {
            throw invalid("applies only to the SHIFT strategy, not " + strategy.getStrategy());
        }

        if (strategy.isShiftRandom() || nonZero(strategy.getShiftDays()) || nonZero(strategy.getShiftMonths())
                || nonZero(strategy.getShiftYears())) {
            throw invalid("cannot be combined with shiftDays, shiftMonths, shiftYears, or shiftRandom");
        }

        final boolean hasFilter = shiftKey.getFilter() != null;
        final boolean hasClassification = shiftKey.getClassification() != null;
        if (hasFilter == hasClassification) {
            throw invalid("needs exactly one of filter, naming a built-in filter, or classification, naming a custom "
                    + "identifier, and has " + (hasFilter ? "both" : "neither"));
        }

        if (hasFilter) {
            final FilterType filterType = FILTERS.get(shiftKey.getFilter());
            if (filterType == null) {
                throw invalid("filter is " + shiftKey.getFilter() + ", which does not identify one subject; it may be "
                        + String.join(", ", FILTERS.keySet()));
            }
            if (!policy.getIdentifiers().hasFilter(filterType)) {
                throw invalid("filter is " + shiftKey.getFilter() + ", which is not configured in the policy's identifiers");
            }
        } else {
            final List<Identifier> identifiers = policy.getIdentifiers().getIdentifiers() == null ? List.of()
                    : policy.getIdentifiers().getIdentifiers().stream()
                            .filter(identifier -> shiftKey.getClassification().equals(identifier.getClassification()))
                            .toList();
            if (identifiers.isEmpty()) {
                throw invalid("classification is " + shiftKey.getClassification() + ", which no custom identifier "
                        + "in the policy's identifiers has");
            }
            shiftKey.setCaseInsensitive(identifiers.stream().noneMatch(Identifier::isCaseSensitive));
        }

        if (shiftKey.getKey() == null || shiftKey.getKey().isEmpty()) {
            throw invalid("needs a key");
        }
        final String key = PolicyEnvironment.resolve("date shift key", shiftKey.getKey());
        if (key == null || key.isEmpty()) {
            throw invalid("key " + (shiftKey.getKey().startsWith("env:")
                    ? "names the environment variable " + shiftKey.getKey().substring(4) + ", which is not set or is empty"
                    : "is empty"));
        }

        if (shiftKey.getMinDays() == null || shiftKey.getMaxDays() == null) {
            throw invalid("needs minDays and maxDays");
        }
        if (shiftKey.getMinDays() < 1 || shiftKey.getMaxDays() < shiftKey.getMinDays()) {
            throw invalid("needs 1 <= minDays <= maxDays, and has minDays " + shiftKey.getMinDays() + " and maxDays "
                    + shiftKey.getMaxDays());
        }

        if (!Strings.CI.equals(shiftKey.getWhenMissing(), ShiftKey.REDACT)) {
            throw invalid("whenMissing is " + shiftKey.getWhenMissing() + "; it may be REDACT");
        }
        if (!Strings.CI.equalsAny(shiftKey.getWhenAmbiguous(), ShiftKey.REDACT, ShiftKey.FIRST)) {
            throw invalid("whenAmbiguous is " + shiftKey.getWhenAmbiguous() + "; it may be REDACT or FIRST");
        }

    }

    private static boolean nonZero(final Integer value) {
        return value != null && value != 0;
    }

    private static IllegalArgumentException invalid(final String problem) {
        return new IllegalArgumentException("The date filter's shiftKey " + problem + ".");
    }

    // The secret, resolving env:NAME. Its presence is checked when the policy is loaded.
    private static String key(final ShiftKey shiftKey) {
        return PolicyEnvironment.resolve("date shift key", shiftKey.getKey());
    }

    private static List<Object> stateKey(final ShiftKey shiftKey) {
        return List.of(KeyedDateShift.class, shiftKey);
    }

}
