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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.model.conditions.ConditionSupport;
import ai.philterd.phileas.model.conditions.InvalidConditionException;
import ai.philterd.phileas.model.conditions.ParsedCondition;
import ai.philterd.phileas.model.conditions.ParserListener;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Position;
import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.model.filtering.Replacer;
import ai.philterd.phileas.model.filtering.Selection;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.policy.IgnoredPattern;
import ai.philterd.phileas.policy.InvalidPolicyConditionException;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.filters.Identifier;
import ai.philterd.phileas.services.PolicyFiles;
import ai.philterd.phileas.services.anonymization.AbstractAnonymizationService;
import ai.philterd.phileas.services.anonymization.AgeAnonymizationService;
import ai.philterd.phileas.services.anonymization.AlphanumericAnonymizationService;
import ai.philterd.phileas.services.anonymization.AnonymizationMethod;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.anonymization.BitcoinAddressAnonymizationService;
import ai.philterd.phileas.services.anonymization.CanadaSinAnonymizationService;
import ai.philterd.phileas.services.anonymization.CityAnonymizationService;
import ai.philterd.phileas.services.anonymization.CountyAnonymizationService;
import ai.philterd.phileas.services.anonymization.CreditCardAnonymizationService;
import ai.philterd.phileas.services.anonymization.CurrencyAnonymizationService;
import ai.philterd.phileas.services.anonymization.DateAnonymizationService;
import ai.philterd.phileas.services.anonymization.EmailAddressAnonymizationService;
import ai.philterd.phileas.services.anonymization.FirstNameAnonymizationService;
import ai.philterd.phileas.services.anonymization.HospitalAnonymizationService;
import ai.philterd.phileas.services.anonymization.IbanCodeAnonymizationService;
import ai.philterd.phileas.services.anonymization.IpAddressAnonymizationService;
import ai.philterd.phileas.services.anonymization.DeaNumberAnonymizationService;
import ai.philterd.phileas.services.anonymization.ItinAnonymizationService;
import ai.philterd.phileas.services.anonymization.MbiAnonymizationService;
import ai.philterd.phileas.services.anonymization.NpiAnonymizationService;
import ai.philterd.phileas.services.anonymization.MacAddressAnonymizationService;
import ai.philterd.phileas.services.anonymization.PassportNumberAnonymizationService;
import ai.philterd.phileas.services.anonymization.PersonsAnonymizationService;
import ai.philterd.phileas.services.anonymization.PhoneNumberAnonymizationService;
import ai.philterd.phileas.services.anonymization.StateAnonymizationService;
import ai.philterd.phileas.services.anonymization.StreetAddressAnonymizationService;
import ai.philterd.phileas.services.anonymization.SurnameAnonymizationService;
import ai.philterd.phileas.services.anonymization.UrlAnonymizationService;
import ai.philterd.phileas.services.anonymization.VinAnonymizationService;
import ai.philterd.phileas.services.anonymization.ZipCodeAnonymizationService;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DetectionContextService;
import ai.philterd.phileas.services.generators.ReplacementGenerator;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.utils.CollectionUtils;
import java.security.SecureRandom;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public abstract class Filter {

    protected static final Logger LOGGER = LogManager.getLogger(Filter.class);

    // Precompiled patterns used when building the token window, compiled once rather than on every
    // span/token via String.split and String.replaceAll.
    private static final Pattern WINDOW_WHITESPACE = Pattern.compile("\\s");
    private static final Pattern WINDOW_PUNCTUATION = Pattern.compile("\\p{Punct}");

    /**
     * The {@link FilterType type} of identifiers handled by this filter.
     */
    protected final FilterType filterType;

    /**
     * A list of filter strategies.
     */
    protected final List<? extends AbstractFilterStrategy> strategies;

    /**
     * The label is a custom value that the user can give to some types (identifiers).
     */
    protected String classification;

    /**
     * A list of ignored terms.
     */
    protected Set<String> ignored;

    /**
     * A list of ignored patterns;
     */
    protected List<IgnoredPattern> ignoredPatterns;

    /**
     * The encryption key for encrypting values.
     */
    protected final Crypto crypto;

    /**
     * The encryption details for format-preserving encryption.
     */
    protected final FPE fpe;

    /**
     * The window size for token spans.
     */
    protected int windowSize;

    /** Whether a strategy's condition tests the class of a value, as in {@code token is "birthdate"}. */
    protected boolean testsClasses;

    /**
     * The priority of the filter.
     */
    protected int priority;

    /**
     * The maximum time, in milliseconds, a single regex match attempt may run before being aborted
     * as a suspected ReDoS pattern.
     */
    protected long regexTimeoutMs;
    protected PolicyFiles policyFiles = PolicyFiles.unrestricted();

    /** Opaque label from the policy, used only in logs. */
    protected String id;


    /**
     * Filters the input text.
     * @param policy The {@link Policy} to use.
     * @param context The name of the context.
     * @param piece A numbered piece of the document. Pass <code>0</code> if only one piece of a document.
     * @param input The input text.
     * @return A {@link Filtered} containing the identified {@link Span spans}.
     */
    public abstract Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception;

    /**
     * Finds spans in the input text without choosing a strategy or making a replacement for them. Each span is
     * pending: {@link Span#select()} and {@link Span#replace()} do both later, as {@link #filter} would have,
     * which lets overlapping spans be resolved before any replacement is made.
     * @param contextService The {@link ContextService} of the call, which the spans' replacements use when they are
     *                       made. It is not used while the spans are found.
     * @param policy The {@link Policy} to use.
     * @param context The name of the context.
     * @param piece A numbered piece of the document. Pass <code>0</code> if only one piece of a document.
     * @param input The input text.
     * @return A {@link Filtered} containing the identified, pending {@link Span spans}.
     */
    public Filtered detect(final ContextService contextService, final Policy policy, final String context,
                           final int piece, final String input) throws Exception {
        return filter(DetectionContextService.wrap(contextService), policy, context, piece, input);
    }

    /**
     * The replacement a span starts with. When the filter call is detection only (see {@link #detect}) nothing
     * is chosen or made: the span is marked pending by {@link #pend(Span, ContextService)}, and the replacement is
     * the token, applied for now. Otherwise the strategy is chosen and the replacement made, as before.
     * @param contextService The context service the filter was given.
     * @param replacer The span's {@link Replacer}.
     * @param token The span's text.
     * @return The replacement.
     * @throws Exception Thrown if the replacement cannot be made.
     */
    protected static Replacement initialReplacement(final ContextService contextService, final Replacer replacer,
                                                    final String token) throws Exception {
        return DetectionContextService.isDetecting(contextService) ? new Replacement(token) : replacer.replace(token);
    }

    /**
     * Marks a span pending when the filter call is detection only (see {@link #detect}).
     * @param span The span.
     * @param contextService The context service the filter was given.
     * @return The span.
     */
    protected static Span pend(final Span span, final ContextService contextService) {
        span.setPending(DetectionContextService.isDetecting(contextService));
        return span;
    }

    /**
     * Creates a new filter.
     *
     * @param filterConfiguration The {@link FilterConfiguration} for the filter.
     */
    public Filter(final FilterType filterType, final FilterConfiguration filterConfiguration) {

        this.filterType = filterType;

        this.strategies = filterConfiguration.getStrategies() != null ? filterConfiguration.getStrategies() : Collections.emptyList();
        this.ignoredPatterns = filterConfiguration.getIgnoredPatterns();
        this.ignored = filterConfiguration.getIgnored();
        this.crypto = filterConfiguration.getCrypto();
        this.fpe = filterConfiguration.getFPE();
        this.windowSize = filterConfiguration.getWindowSize();
        this.priority = filterConfiguration.getPriority();
        this.regexTimeoutMs = filterConfiguration.getRegexTimeoutMs();
        this.policyFiles = filterConfiguration.getPolicyFiles();
        this.id = filterConfiguration.getId();

        if(this.ignored == null) {
            this.ignored = new LinkedHashSet<>();
        }

        if(this.ignoredPatterns == null) {
            this.ignoredPatterns = new LinkedList<>();
        }

        warnAboutUnsupportedStrategies();

        // Add the terms from the ignored files if there are any.
        if(CollectionUtils.isNotEmpty(filterConfiguration.getIgnoredFiles())) {
            for (final String fileName : filterConfiguration.getIgnoredFiles()) {
                // Read through PolicyFiles, which refuses a file the policy may not read.
                try {
                    final List<String> words = policyFiles.readLines("the " + filterType.getType() + " filter's ignoredFiles", fileName);
                    if (words != null) {
                        ignored.addAll(words);
                    } else {
                        LOGGER.error("Filter {} has an ignore list file that does not exist: {}", describe(), fileName);
                    }
                } catch (IOException ex) {
                    LOGGER.error("Filter {} could not process its file of ignored terms: {}", describe(), fileName, ex);
                }
            }
        }

        if(CollectionUtils.isNotEmpty(this.ignored)) {
            // PHL-151: Lowercase all terms in the ignore list to not be case-sensitive.
            this.ignored = ignored.stream().map(t -> normalizeWhitespace(t).toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        }

        // Parse each strategy's condition now, once per policy, so a condition that cannot be parsed, or that
        // no strategy of this filter evaluates, refuses the policy before any document is filtered with it.
        for(int i = 0; i < strategies.size(); i++) {
            final String condition = strategies.get(i).getCondition();
            if(StringUtils.isNotEmpty(condition)) {
                final List<ParsedCondition> parsed;
                try {
                    parsed = ParserListener.getTerminals(condition);
                } catch (final InvalidConditionException ex) {
                    throw new InvalidPolicyConditionException(String.format(
                            "Strategy %d of the %s filter has a condition that is not valid: %s",
                            i + 1, filterType.getType(), ex.getMessage()), ex);
                }
                for (final ParsedCondition clause : parsed) {
                    final String reason = ConditionSupport.unsupported(clause, filterType);
                    if (reason != null) {
                        throw new InvalidPolicyConditionException(String.format(
                                "Strategy %d of the %s filter has a condition that is not supported: %s",
                                i + 1, filterType.getType(), reason), null);
                    }
                    testsClasses |= ConditionSupport.isClassTest(clause);
                }
            }
        }

        // Initialize the strategy-specific anonymization services.
        for(final AbstractFilterStrategy strategy : strategies) {

            final AnonymizationService strategyAnonymizationService = getAnonymizationService(
                    filterType,
                    filterConfiguration.getRandom(),
                    strategy.getAnonymizationCandidates(),
                    strategy.getAnonymizationMethod()
            );

            strategy.setAnonymizationService(strategyAnonymizationService);

            strategy.setHmac(filterConfiguration.getHmac());
            strategy.setHmacCaseInsensitive(filterConfiguration.isHmacCaseInsensitive());

            // MAP_REPLACE wiring: build the strategy's lookup table (merging any TSV mapping files with
            // the inline mappings) and resolve its generator reference against the policy's generators.
            if(Strings.CI.equals(AbstractFilterStrategy.MAP_REPLACE, strategy.getStrategy())) {

                strategy.initializeMappings(loadMappingFiles(strategy.getMappingFiles()));

                final String generatorName = strategy.getGenerator();
                if(StringUtils.isNotEmpty(generatorName)) {
                    final ReplacementGenerator generator = filterConfiguration.getGenerators().get(generatorName);
                    if(generator != null) {
                        strategy.setReplacementGenerator(generator);
                    } else {
                        LOGGER.warn("A {} strategy references generator '{}', which is not defined in the "
                                + "policy's generators block; the strategy will use its fallback strategy.",
                                filterType.getType(), generatorName);
                    }
                }

            }

        }

    }

    /**
     * Warns about any strategy in the policy that this filter does not implement. Such a strategy is
     * not rejected: the filter falls back to redaction, which fails closed. It is logged because the
     * fallback is otherwise silent, and a typo in a reversible strategy such as CRYPTO_REPLACE or
     * FPE_ENCRYPT_REPLACE yields irreversible redaction, with re-identification then failing against
     * data that can no longer be recovered. See issue #344.
     */
    /** The filter type, qualified by its id when set. */
    protected String describe() {
        return StringUtils.isBlank(id) ? filterType.getType() : filterType.getType() + " (id: " + id + ")";
    }

    private void warnAboutUnsupportedStrategies() {

        for(final AbstractFilterStrategy strategy : this.strategies) {

            final String name = strategy.getStrategy();

            // Strategy names are compared case-insensitively everywhere else, and some are declared
            // in lower case (ZipCodeFilterStrategy's TRUNCATE), so normalize both
            // sides rather than trusting the case a constant happens to carry.
            final Set<String> accepted = new TreeSet<>();
            for(final String acceptedStrategy : strategy.getAcceptedStrategies()) {
                accepted.add(acceptedStrategy.toUpperCase(Locale.ROOT));
            }

            // A policy that omits "strategy" leaves the default of REDACT, so only a value that was
            // actually given - including an empty one - can be unsupported.
            if(StringUtils.isBlank(name) || !accepted.contains(name.trim().toUpperCase(Locale.ROOT))) {

                LOGGER.warn("Filter {} was given the filter strategy \"{}\", which it does not support. "
                                + "Falling back to {}. The strategies this filter supports are {}.",
                        describe(), name, AbstractFilterStrategy.REDACT, accepted);

            }

        }

    }

    /**
     * Loads the MAP_REPLACE mapping files into a single lookup table. Each file is a TSV with one
     * tab-delimited key/value pair per row; when the same key appears more than once (within a file or
     * across files) the last occurrence wins. A missing or unreadable file is logged and skipped.
     * @param mappingFiles The list of TSV file paths, or {@code null}.
     * @return The merged key/value pairs. Empty if there are no files.
     */
    private Map<String, String> loadMappingFiles(final List<String> mappingFiles) {

        final Map<String, String> loaded = new HashMap<>();

        if(CollectionUtils.isEmpty(mappingFiles)) {
            return loaded;
        }

        for(final String fileName : mappingFiles) {

            try {
                // Read through PolicyFiles, which refuses a file the policy may not read.
                final List<String> lines = policyFiles.readLines("the " + filterType.getType() + " filter's mappingFiles", fileName);
                if(lines == null) {
                    LOGGER.error("Mapping file specified in policy does not exist: {}", fileName);
                    continue;
                }
                for(final String line : lines) {
                    if(line.isEmpty()) {
                        continue;
                    }
                    final int tab = line.indexOf('\t');
                    if(tab < 0) {
                        // A row without a tab has no value; skip it rather than mapping to an empty string.
                        continue;
                    }
                    loaded.put(line.substring(0, tab), line.substring(tab + 1));
                }
            } catch (final IOException ex) {
                LOGGER.error("Unable to read mapping file: {}", fileName, ex);
            }

        }

        return loaded;

    }

    private AnonymizationService getAnonymizationService(FilterType filterType, SecureRandom random, List<String> candidates, AnonymizationMethod anonymizationMethod) {

        final AbstractAnonymizationService anonymizationService = createAnonymizationService(filterType, random, candidates);
        anonymizationService.setAnonymizationMethod(resolveAnonymizationMethod(anonymizationMethod, candidates));

        return anonymizationService;

    }

    /**
     * The anonymization method a strategy's RANDOM_REPLACE uses.
     *
     * <p>{@code UUID} and {@code FROM_LIST} are used as given. {@code REALISTIC}, the default, produces a
     * value of the filter's type, except that a non-empty candidate list is still drawn from, so a policy
     * that sets {@code anonymizationCandidates} without an {@code anonymizationMethod} keeps working. A
     * {@code null} method, which is what an unrecognized value deserializes to, means {@code UUID}.</p>
     *
     * @param anonymizationMethod The strategy's anonymization method.
     * @param candidates The strategy's anonymization candidates.
     * @return The anonymization method to use.
     */
    public static AnonymizationMethod resolveAnonymizationMethod(final AnonymizationMethod anonymizationMethod, final List<String> candidates) {

        if(anonymizationMethod == null) {
            return AnonymizationMethod.UUID;
        } else if(anonymizationMethod == AnonymizationMethod.REALISTIC && CollectionUtils.isNotEmpty(candidates)) {
            return AnonymizationMethod.FROM_LIST;
        } else {
            return anonymizationMethod;
        }

    }

    private AbstractAnonymizationService createAnonymizationService(FilterType filterType, SecureRandom random, List<String> candidates) {

        if(filterType == FilterType.AGE) {
            return new AgeAnonymizationService(random, candidates);
        } else if(filterType == FilterType.BITCOIN_ADDRESS) {
            return new BitcoinAddressAnonymizationService(random, candidates);
        } else if(filterType == FilterType.CANADA_SIN) {
            return new CanadaSinAnonymizationService(random, candidates);
        } else if(filterType == FilterType.LOCATION_CITY) {
            return new CityAnonymizationService(random, candidates);
        } else if(filterType == FilterType.LOCATION_COUNTY) {
            return new CountyAnonymizationService(random, candidates);
        } else if(filterType == FilterType.CREDIT_CARD) {
            return new CreditCardAnonymizationService(random, candidates);
        } else if(filterType == FilterType.CURRENCY) {
            return new CurrencyAnonymizationService(random, candidates);
        } else if(filterType == FilterType.DATE) {
            return new DateAnonymizationService(random, candidates);
        } else if(filterType == FilterType.EMAIL_ADDRESS) {
            return new EmailAddressAnonymizationService(random, candidates);
        } else if(filterType == FilterType.FIRST_NAME) {
            return new FirstNameAnonymizationService(random, candidates);
        } else if(filterType == FilterType.HOSPITAL) {
            return new HospitalAnonymizationService(random, candidates);
        } else if(filterType == FilterType.IBAN_CODE) {
            return new IbanCodeAnonymizationService(random, candidates);
        } else if(filterType == FilterType.IP_ADDRESS) {
            return new IpAddressAnonymizationService(random, candidates);
        } else if(filterType == FilterType.ITIN) {
            return new ItinAnonymizationService(random, candidates);
        } else if(filterType == FilterType.NPI) {
            return new NpiAnonymizationService(random, candidates);
        } else if(filterType == FilterType.DEA_NUMBER) {
            return new DeaNumberAnonymizationService(random, candidates);
        } else if(filterType == FilterType.MBI) {
            return new MbiAnonymizationService(random, candidates);
        } else if(filterType == FilterType.MAC_ADDRESS) {
            return new MacAddressAnonymizationService(random, candidates);
        } else if(filterType == FilterType.PASSPORT_NUMBER) {
            return new PassportNumberAnonymizationService(random, candidates);
        } else if(filterType == FilterType.PHONE_NUMBER) {
            return new PhoneNumberAnonymizationService(random, candidates);
        } else if(filterType == FilterType.PERSON) {
            return new PersonsAnonymizationService(random, candidates);
        } else if(filterType == FilterType.LOCATION_STATE) {
            return new StateAnonymizationService(random, candidates);
        } else if(filterType == FilterType.STREET_ADDRESS) {
            return new StreetAddressAnonymizationService(random, candidates);
        } else if(filterType == FilterType.SURNAME) {
            return new SurnameAnonymizationService(random, candidates);
        } else if(filterType == FilterType.URL) {
            return new UrlAnonymizationService(random, candidates);
        } else if(filterType == FilterType.VIN) {
            return new VinAnonymizationService(random, candidates);
        } else if(filterType == FilterType.ZIP_CODE) {
            return new ZipCodeAnonymizationService(random, candidates);
        } else {
            return new AlphanumericAnonymizationService(random, candidates);
        }

    }

    /**
     * Get the window of tokens surrounding a token.
     * @param text The text containing the token.
     * @return The window of surrounding tokens, including the token itself.
     */
    public String[] getWindow(final String text, final int characterStart, final int characterEnd) {
        return window(text, characterStart, characterEnd, true);
    }

    /**
     * Get the window of tokens from a token on: the token itself and the tokens after it, without the
     * tokens before it.
     * @param text The text containing the token.
     * @return The token and the tokens after it.
     */
    public String[] getWindowFromToken(final String text, final int characterStart, final int characterEnd) {
        return window(text, characterStart, characterEnd, false);
    }

    private String[] window(final String text, int characterStart, int characterEnd, final boolean includeBefore) {

        if(characterStart < 0) {
            characterStart = 0;
        }

        if(characterEnd > text.length()) {
            characterEnd = text.length();
        }

        // X = windowSize
        // Start at characterStart and walk backwards until X spaces are seen.
        // Start at characterEnd and walk forward until X spaces are seen.
        // Take the string between the final start and end and tokenize it.
        // That's the window.

        int spacesSeen = 0;
        int finalStart;
        int finalEnd;

        // TODO: Make all of this null safe.

        for(finalStart = characterStart; includeBefore && finalStart != 0 && spacesSeen <= windowSize; finalStart--) {

            if(finalStart < text.length() && Character.isWhitespace(text.charAt(finalStart))) {

                // Count it.
                spacesSeen++;

            }

        }

        // The loop stops at 0 without examining it, so when it reached the start of the text the
        // window begins at 0 rather than after a whitespace. Otherwise the first character is lost.
        final int windowStart;
        if(!includeBefore) {
            windowStart = characterStart;
        } else {
            windowStart = spacesSeen <= windowSize ? 0 : finalStart + 1;
        }

        spacesSeen = 0;

        for(finalEnd = characterEnd; finalEnd != text.length() && spacesSeen <= windowSize; finalEnd++) {

            if(Character.isWhitespace(text.charAt(finalEnd))) {

                // Count it.
                spacesSeen++;

            }

        }

        final String[] rawTokens = WINDOW_WHITESPACE.split(text.substring(windowStart, finalEnd).trim());

        // Strip punctuation from each token and drop any that become empty (for example a token that
        // was only punctuation, or an empty entry produced by splitting). Empty tokens are not real
        // context words; keeping them would, for instance, make every all-punctuation window hash to
        // the same bucket and add correlated noise to the disambiguation vectors.
        // TODO: Should punctuation be preserved in the token itself?
        final List<String> tokens = new LinkedList<>();
        for(final String rawToken : rawTokens) {
            final String token = WINDOW_PUNCTUATION.matcher(rawToken).replaceAll("");
            if(!token.isEmpty()) {
                tokens.add(token);
            }
        }

        return tokens.toArray(new String[0]);

    }

    /** Tags the replacement with the applying strategy's redaction color, if it set one. */
    private static Replacement withColor(final AbstractFilterStrategy strategy, final Replacement replacement) {
        replacement.setColor(strategy.getColor());
        return replacement;
    }

    /** The strategy a filter chose for a span. */
    private record StrategySelection(AbstractFilterStrategy strategy) implements Selection {

        @Override
        public boolean isApplied() {
            return true;
        }

        @Override
        public String getColor() {
            return strategy == null ? null : strategy.getColor();
        }

    }

    /**
     * Chooses the strategy for a token: the first strategy without a condition, or whose condition the token
     * meets. A filter with no strategies redacts.
     * @param policy The policy that's being applied.
     * @param context The context.
     * @param token The token.
     * @param window The window surrounding the token.
     * @param confidence The confidence of the item.
     * @return The {@link Selection}, which is {@link Selection#NONE} if no strategy applies.
     */
    public Selection select(final Policy policy, final String context, final String token, final String[] window,
                            final double confidence) {
        return select(policy, context, token, window, confidence, null);
    }

    /**
     * Chooses the strategy for a token whose classes are known, as
     * {@link #select(Policy, String, String, String[], double)} does.
     * @param policy The policy that's being applied.
     * @param context The context.
     * @param token The token.
     * @param window The window surrounding the token.
     * @param confidence The confidence of the item.
     * @param classes The token's classes, or {@code null} if they were not decided.
     * @return The {@link Selection}, which is {@link Selection#NONE} if no strategy applies.
     */
    public Selection select(final Policy policy, final String context, final String token, final String[] window,
                            final double confidence, final Set<String> classes) {

        if(strategies == null || strategies.isEmpty()) {

            // PHL-68: When there are no strategies just redact.
            return new StrategySelection(null);

        }

        // Loop through the strategies. The first strategy without a condition or a satisfied condition will provide the replacement.
        for (final AbstractFilterStrategy strategy : strategies) {

            // Get the condition. (There might not be one.)
            final String condition = strategy.getCondition();

            if(StringUtils.isEmpty(condition) || strategy.evaluateCondition(policy, context, token, window, condition, confidence, classes)) {
                return new StrategySelection(strategy);
            }

        }

        // This token didn't meet any condition so don't do anything with it.
        return Selection.NONE;

    }

    /**
     * Makes the replacement for a token with a strategy chosen by {@link #select}.
     * @param selection The selection, which must apply.
     * @param contextService The context service.
     * @param context The context.
     * @param token The token to replace.
     * @param window The window surrounding the token.
     * @param classification The classification of the item.
     * @param filterPattern The pattern that found the token, or {@code null}.
     * @return The replacement.
     * @throws Exception Thrown if the replacement cannot be made.
     */
    public Replacement replace(final Selection selection, final ContextService contextService, final String context,
                               final String token, final String[] window, final String classification,
                               final FilterPattern filterPattern) throws Exception {

        final AbstractFilterStrategy strategy = ((StrategySelection) selection).strategy();

        if(strategy == null) {
            LOGGER.debug("No filter strategies found for filter {}. Defaulting to redaction.", describe());
            return new Replacement(AbstractFilterStrategy.DEFAULT_REDACTION.replace("%t",
                    defaultRedactionType(classification)))
                    .withStrategy(AbstractFilterStrategy.REDACT);
        }

        return withColor(strategy, strategy.getReplacement(contextService, classification, context, token, window,
                crypto, fpe, strategy.getAnonymizationService(), filterPattern));

    }

    /**
     * The type named in the placeholder when the filter has no strategies and redacts by default: the filter's
     * own type. A filter whose spans carry a more specific classification, as a PhEye filter's spans carry the
     * model's label, overrides this so the placeholder names that instead.
     * @param classification The classification of the item.
     * @return The type to print for {@code %t} in the default redaction.
     */
    protected String defaultRedactionType(final String classification) {
        return filterType.getType();
    }

    /**
     * A {@link Replacer} that chooses strategies and makes replacements as this filter does, for a span found
     * with these settings.
     * @param contextService The context service the filter was given; a detection-only marker is unwrapped.
     * @param policy The policy that's being applied.
     * @param context The context.
     * @param window The window surrounding the token, as the strategies see it.
     * @param confidence The confidence of the item.
     * @param classification The classification of the item.
     * @param filterPattern The pattern that found the token, or {@code null}.
     * @return The {@link Replacer}.
     */
    protected Replacer replacer(final ContextService contextService, final Policy policy, final String context,
                                final String[] window, final double confidence, final String classification,
                                final FilterPattern filterPattern) {
        return replacer(contextService, policy, context, window, confidence, classification, filterPattern, null);
    }

    /**
     * A {@link Replacer} for a span whose classes are known, as
     * {@link #replacer(ContextService, Policy, String, String[], double, String, FilterPattern)} makes it.
     * @param contextService The context service the filter was given; a detection-only marker is unwrapped.
     * @param policy The policy that's being applied.
     * @param context The context.
     * @param window The window surrounding the token, as the strategies see it.
     * @param confidence The confidence of the item.
     * @param classification The classification of the item.
     * @param filterPattern The pattern that found the token, or {@code null}.
     * @param classes The token's classes, or {@code null} if they were not decided.
     * @return The {@link Replacer}.
     */
    protected Replacer replacer(final ContextService contextService, final Policy policy, final String context,
                                final String[] window, final double confidence, final String classification,
                                final FilterPattern filterPattern, final Set<String> classes) {

        final ContextService unwrapped = DetectionContextService.unwrap(contextService);

        return new Replacer() {

            @Override
            public Selection select(final String token) {
                return Filter.this.select(policy, context, token, window, confidence, classes);
            }

            @Override
            public Replacement replace(final Selection selection, final String token) throws Exception {
                return Filter.this.replace(selection, unwrapped, context, token, window, classification, filterPattern);
            }

        };

    }

    /**
     * Gets the string to be used as a replacement.
     * @param policy The policy that's being applied.
     * @param context The context.
     * @param token The token to replace.
     * @param window The window surrounding the token.
     * @param confidence The confidence of the item.
     * @param classification The classification of the item.
     * @return The replacement string.
     */
    public Replacement getReplacement(final ContextService contextService, final Policy policy, final String context,
                                      final String token, final String[] window, double confidence,
                                      final String classification,
                                      final FilterPattern filterPattern) throws Exception {

        return replacer(contextService, policy, context, window, confidence, classification, filterPattern).replace(token);

    }

    /**
     * Determines if a token is ignored.
     * @param token The token.
     * @return Returns <code>true</code> if the token is ignored; <code>false</code> otherwise.
     */
    public boolean isIgnored(final String token) {

        // Is this term ignored? Whitespace is collapsed so "UCLA Medical Center" also ignores
        // the same words separated by a line break.
        boolean isIgnored = ignored.contains(normalizeWhitespace(token).toLowerCase(Locale.ROOT));

        // Is this term ignored by a pattern?
        // No reason to check if it is already ignored by an ignored term.
        if(!isIgnored) {
            // A custom identifier or dictionary is told apart by its classification, which output can show as %l.
            final String owner = "the " + filterType.getType() + " filter"
                    + (StringUtils.isBlank(classification) ? "" : " '" + classification + "'");
            int position = 0;
            for (final IgnoredPattern ignoredPattern : ignoredPatterns) {
                if (ignoredPattern.matches(token, regexTimeoutMs, ++position, owner)) {
                    isIgnored = true;
                    break;
                }
            }
        }

        return isIgnored;

    }

    /**
     * Trims the text and collapses each run of whitespace (as defined by
     * {@link Character#isWhitespace(char)}) to a single space.
     * @param text The text.
     * @return The normalized text.
     */
    public static String normalizeWhitespace(final String text) {

        final StringBuilder sb = new StringBuilder(text.length());
        boolean pendingSpace = false;

        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                pendingSpace = sb.length() > 0;
            } else {
                if (pendingSpace) {
                    sb.append(' ');
                    pendingSpace = false;
                }
                sb.append(c);
            }
        }

        return sb.toString();

    }

    public static List<? extends AbstractFilterStrategy> getIdentifierFilterStrategies(Policy policy, String name) {

        final List<Identifier> identifiers = policy.getIdentifiers().getIdentifiers();

        final Identifier identifier = identifiers.stream().
                filter(p -> p.getClassification().equalsIgnoreCase(name)).
                findFirst().
                orElseThrow(() -> new IllegalArgumentException("No identifier filter found with classification: " + name));

        return identifier.getIdentifierFilterStrategies();

    }

    public Map<Position, String> splitWithIndexes(String text, String delimiter) {

        final Map<Position, String> splitsWithIndexes = new HashMap<>();

        String[] tokens = text.split(delimiter);

        int index = 0;
        for (String token : tokens) {
            splitsWithIndexes.put(new Position(index, index + token.length()), token);
            index += token.length() + delimiter.length();
        }

        return splitsWithIndexes;

    }

    public FilterType getFilterType() {
        return filterType;
    }

    public List<? extends AbstractFilterStrategy> getStrategies() {
        return strategies;
    }

    public String getClassification() {
        return classification;
    }

    public Crypto getCrypto() {
        return crypto;
    }

    public List<IgnoredPattern> getIgnoredPatterns() {
        return ignoredPatterns;
    }

    public int getWindowSize() {
        return windowSize;
    }

    public String getId() {
        return id;
    }

    public int getPriority() {
        return priority;

    }

}