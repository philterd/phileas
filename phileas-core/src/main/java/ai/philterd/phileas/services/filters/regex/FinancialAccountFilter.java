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
package ai.philterd.phileas.services.filters.regex;

import ai.philterd.phileas.filters.Filter;
import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DefaultContextService;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Detects bank, brokerage, and loan account numbers, which have no common format, when they follow a cue word such as
 * {@code Account}. By default a number is 6 to 17 digits, with at most one space or hyphen between two digits. The
 * digits after one cue word can be several numbers, such as a bank routing number and an account number, so the default
 * pattern matches the whole run of digits and {@link #parts} divides it. See issue #399.
 */
public class FinancialAccountFilter extends CueWordFilter {

    /** A run of digits with at most one space or hyphen between two digits, of any length. */
    public static final String DEFAULT_PATTERN = "(?<!\\w)\\d++(?:[ -]\\d++)*+";

    public static final List<String> DEFAULT_CUE_WORDS = List.of("account", "acct", "a/c", "loan no.", "loan number",
            "loan #");

    /** The validated types that are set apart from the other digits in a run, and that an account number gives way to. */
    public static final Set<FilterType> VALIDATED_TYPES = Set.of(FilterType.CREDIT_CARD, FilterType.IBAN_CODE,
            FilterType.BANK_ROUTING_NUMBER);

    /**
     * The types an account number also gives way to when it is written with their usual groups of digits, as the lengths
     * of the groups.
     */
    private static final Map<FilterType, Set<String>> USUAL_GROUPS = Map.of(
            FilterType.SSN, Set.of("3-2-4"),
            FilterType.ITIN, Set.of("3-2-4"),
            FilterType.EIN, Set.of("2-7"),
            FilterType.CANADA_SIN, Set.of("3-3-3"),
            // The area code may be in parentheses, before the number.
            FilterType.PHONE_NUMBER, Set.of("3-3-4", "1-3-3-4", "3-4"),
            FilterType.DATE, Set.of("4-2-2", "4-1-2", "4-2-1", "2-2-4", "1-2-4", "2-1-4", "1-1-4", "2-2-2"),
            FilterType.ZIP_CODE, Set.of("5-4"));

    /** The types that an account number outranks when it is not written with their usual groups. */
    private static final Set<FilterType> DIGIT_TYPES = EnumSet.copyOf(USUAL_GROUPS.keySet());

    static {
        DIGIT_TYPES.add(FilterType.NPI);
    }

    private static final int MIN_DIGITS = 6;
    private static final int MAX_DIGITS = 17;

    // An IBAN has letters, so it can begin before a run of digits and end after it. This is more than the 34 characters
    // of the longest IBAN and the spaces between its groups.
    private static final int IBAN_REACH = 48;

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private final FilterPattern defaultPattern;
    private final Policy policy;
    private final List<Filter> validatedFilters;

    /** A group of digits with no space or hyphen in it, or several of them in a row. */
    private record Digits(int start, int end, int count) {

        private Digits to(final Digits last) {
            return new Digits(start, last.end, count + last.count);
        }

    }

    public FinancialAccountFilter(final FilterConfiguration filterConfiguration) {
        this(filterConfiguration, null, null, true, null, List.of());
    }

    /**
     * @param policy The policy the validated filters belong to.
     * @param validatedFilters The policy's enabled credit card, IBAN, and bank routing number filters. A number one of
     *                         them finds is set apart from the digits next to it.
     */
    public FinancialAccountFilter(final FilterConfiguration filterConfiguration, final List<String> patterns,
                                  final List<String> cueWords, final boolean defaultCueWords,
                                  final Policy policy, final List<Filter> validatedFilters) {
        super(FilterType.FINANCIAL_ACCOUNT, filterConfiguration, DEFAULT_CUE_WORDS, cueWords, defaultCueWords);

        final List<FilterPattern> filterPatterns = valuePatterns(DEFAULT_PATTERN, patterns);

        this.defaultPattern = patterns == null || patterns.isEmpty() ? filterPatterns.get(0) : null;
        this.policy = policy;
        this.validatedFilters = List.copyOf(validatedFilters);
        this.contextualTerms = new HashSet<>();
        this.analyzer = new Analyzer(contextualTerms, filterPatterns);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        for(final Span span : spans) {
            foundByCueWord(input, span);
            final String lengths = groupLengths(span.getText());
            final Set<FilterType> yieldsTo = EnumSet.copyOf(VALIDATED_TYPES);
            final Set<FilterType> outranks = EnumSet.copyOf(DIGIT_TYPES);
            USUAL_GROUPS.forEach((type, usual) -> {
                if(usual.contains(lengths)) {
                    yieldsTo.add(type);
                    outranks.remove(type);
                }
            });
            span.setYieldsTo(yieldsTo);
            span.setOutranks(outranks);
        }

        // The policy's patterns may overlap one another. The numbers the default pattern finds do not, and they are all
        // digits, so two written with different spaces and hyphens are not different kinds of value.
        return new Filtered(context, defaultPattern == null ? resolveSpans(input, spans) : spans);

    }

    /** The lengths of a value's groups of digits, such as {@code 3-2-4}. */
    private static String groupLengths(final String value) {
        return DIGITS.matcher(value).results().map(group -> String.valueOf(group.end() - group.start()))
                .collect(Collectors.joining("-"));
    }

    @Override
    protected boolean accepts(final String input, final int characterStart, final int characterEnd,
                              final FilterPattern filterPattern) {
        return followsCueWord(input, characterStart);
    }

    /**
     * Divides a run of digits into the numbers in it. A credit card, IBAN, or bank routing number is set apart, then
     * the rest is divided into numbers of 6 to 17 digits. A policy's own patterns are not divided.
     */
    @Override
    protected List<int[]> parts(final String input, final int characterStart, final int characterEnd,
                                final FilterPattern filterPattern) {

        if(filterPattern != defaultPattern) {
            return super.parts(input, characterStart, characterEnd, filterPattern);
        }

        // Every number in the run is at least as far from the cue word as the run is.
        if(!followsCueWord(input, characterStart)) {
            return List.of();
        }

        final List<Digits> groups = groups(input, characterStart, characterEnd);
        final List<Digits> numbers = new ArrayList<>();
        int next = 0;

        for(final int[] validated : validatedGroups(input, groups)) {
            numbers.addAll(divide(groups.subList(next, validated[0])));
            numbers.add(join(groups.subList(validated[0], validated[1])));
            next = validated[1];
        }

        numbers.addAll(divide(groups.subList(next, groups.size())));

        return numbers.stream().filter(number -> number.count() >= MIN_DIGITS)
                .map(number -> new int[]{number.start(), number.end()}).toList();

    }

    /** The groups of digits in a run, without one at either end that belongs to the text next to the run. */
    private List<Digits> groups(final String input, final int start, final int end) {

        final List<Digits> groups = new ArrayList<>();
        final Matcher matcher = DIGITS.matcher(input).region(start, end);

        while(matcher.find()) {
            groups.add(new Digits(matcher.start(), matcher.end(), matcher.end() - matcher.start()));
        }

        if(!groups.isEmpty() && continuesBefore(input, groups.get(0))) {
            groups.remove(0);
        }

        if(!groups.isEmpty() && continuesAfter(input, groups.get(groups.size() - 1))) {
            groups.remove(groups.size() - 1);
        }

        return groups;

    }

    /**
     * Whether a run's first group is the end of something else: an amount of money, a value with letters in it, or, when
     * it is short, a date, time, or decimal, such as the {@code 2024} of {@code 01/02/2024 12345678}.
     */
    private boolean continuesBefore(final String input, final Digits group) {

        if(group.start() == 0) {
            return false;
        }

        final char before = input.charAt(group.start() - 1);
        final char beforeThat = group.start() == 1 ? ' ' : input.charAt(group.start() - 2);

        if(before == '-' && Character.isLetterOrDigit(beforeThat)) {
            // The value may be joined to the cue word, as in Acct-12345678.
            return cueWords.nearest(input, group.start(), 1) == null;
        }

        return Character.getType(before) == Character.CURRENCY_SYMBOL
                || (group.count() < MIN_DIGITS && isInsideNumber(before) && Character.isDigit(beforeThat));

    }

    /** The same for a run's last group, such as the {@code 12} of {@code 4111 1111 1111 1111 12/27}. */
    private static boolean continuesAfter(final String input, final Digits group) {

        if(group.end() == input.length()) {
            return false;
        }

        final char after = input.charAt(group.end());

        return Character.isLetter(after) || after == '_'
                || (group.count() < MIN_DIGITS && isInsideNumber(after) && group.end() + 1 < input.length()
                        && Character.isDigit(input.charAt(group.end() + 1)));

    }

    private static boolean isInsideNumber(final char c) {
        return c == '/' || c == '.' || c == ',' || c == ':';
    }

    /**
     * The credit card, IBAN, and bank routing numbers that take up whole groups, as {@code {first, last + 1}} indexes of
     * their groups. One that would leave 1 to 5 digits on a side of it is left out, so those digits are not left in the
     * text.
     */
    private List<int[]> validatedGroups(final String input, final List<Digits> groups) {

        if(validatedFilters.isEmpty() || groups.isEmpty()) {
            return List.of();
        }

        // The text the filters look in, widened to whole words so none of them sees a word boundary that is not there.
        final int from = wordStart(input, Math.max(0, groups.get(0).start() - IBAN_REACH));
        final int to = wordEnd(input, Math.min(input.length(), groups.get(groups.size() - 1).end() + IBAN_REACH));

        final List<int[]> found = new ArrayList<>();
        // The spans are in order and do not overlap, so each search starts where the last one ended.
        int next = 0;

        for(final Span span : validatedSpans(input.substring(from, to))) {
            final int[] range = groupsIn(groups, next, span.getCharacterStart() + from, span.getCharacterEnd() + from);
            if(range[1] > range[0]) {
                found.add(range);
            }
            next = range[1];
        }

        return withoutShortRemainders(groups, found);

    }

    private static int wordStart(final String input, final int position) {
        int start = position;
        while(start > 0 && Character.isLetterOrDigit(input.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    private static int wordEnd(final String input, final int position) {
        int end = position;
        while(end < input.length() && Character.isLetterOrDigit(input.charAt(end))) {
            end++;
        }
        return end;
    }

    /**
     * The groups from an index on that lie between two positions in the text, as {@code {first, last + 1}} indexes. The
     * two are the same when there are none, or when a position is inside a group.
     */
    private static int[] groupsIn(final List<Digits> groups, final int from, final int start, final int end) {

        int first = from;
        while(first < groups.size() && groups.get(first).start() < start) {
            first++;
        }

        int last = first;
        while(last < groups.size() && groups.get(last).end() <= end) {
            last++;
        }

        final boolean cutAtStart = first > 0 && groups.get(first - 1).end() > start;
        final boolean cutAtEnd = last < groups.size() && groups.get(last).start() < end;

        return cutAtStart || cutAtEnd ? new int[]{first, first} : new int[]{first, last};

    }

    /** The ranges of groups without each one that leaves 1 to 5 digits before or after it. */
    private static List<int[]> withoutShortRemainders(final List<Digits> groups, final List<int[]> ranges) {

        // Leaving one out only makes the parts next to it longer, so one pass is enough.
        final List<int[]> kept = new ArrayList<>();
        int previous = 0;

        for(int i = 0; i < ranges.size(); i++) {
            final int[] range = ranges.get(i);
            final int following = i == ranges.size() - 1 ? groups.size() : ranges.get(i + 1)[0];
            if(!isTooShort(groups.subList(previous, range[0])) && !isTooShort(groups.subList(range[1], following))) {
                kept.add(range);
                previous = range[1];
            }
        }

        return kept;

    }

    private List<Span> validatedSpans(final String text) {

        final List<Span> spans = new ArrayList<>();

        for(final Filter filter : validatedFilters) {
            try {
                // Only where the spans are matters, and detecting makes no replacement, so the context is not used.
                spans.addAll(filter.detect(new DefaultContextService(), policy, "", 0, text).getSpans());
            } catch (final RuntimeException e) {
                throw e;
            } catch (final Exception e) {
                throw new IllegalStateException("The digits after a financial account cue word could not be divided.", e);
            }
        }

        return Span.dropOverlappingSpans(spans);

    }

    private static boolean isTooShort(final List<Digits> groups) {
        final int count = count(groups);
        return count > 0 && count < MIN_DIGITS;
    }

    /**
     * Divides groups into numbers of 6 to 17 digits, each the most whole groups that fit. Fewer than 6 digits left over
     * are added to the number before them, or, when there is none, to the group after them, even past 17 digits. A group
     * of more than 17 digits is not an account number.
     */
    private static List<Digits> divide(final List<Digits> groups) {

        final List<Digits> numbers = new ArrayList<>();
        // Whether the last number found is right before the current one, with no longer group between them.
        boolean adjacent = false;
        Digits current = null;

        for(final Digits group : groups) {
            if(group.count() > MAX_DIGITS) {
                add(numbers, current, adjacent);
                adjacent = false;
                current = null;
            } else if(current == null) {
                current = group;
            } else if(current.count() + group.count() <= MAX_DIGITS || current.count() < MIN_DIGITS) {
                current = current.to(group);
            } else {
                adjacent = add(numbers, current, adjacent);
                current = group;
            }
        }

        add(numbers, current, adjacent);

        return numbers;

    }

    // Adds a number, or joins one that is too short to the number before it.
    private static boolean add(final List<Digits> numbers, final Digits number, final boolean adjacent) {

        if(number == null) {
            return adjacent;
        }

        if(number.count() >= MIN_DIGITS) {
            numbers.add(number);
            return true;
        }

        if(adjacent) {
            numbers.add(numbers.remove(numbers.size() - 1).to(number));
        }

        return adjacent;

    }

    private static Digits join(final List<Digits> groups) {
        return new Digits(groups.get(0).start(), groups.get(groups.size() - 1).end(), count(groups));
    }

    private static int count(final List<Digits> groups) {
        return groups.stream().mapToInt(Digits::count).sum();
    }

}
