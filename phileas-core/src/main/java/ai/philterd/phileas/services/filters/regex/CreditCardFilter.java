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
package ai.philterd.phileas.services.filters.regex;

import ai.philterd.phileas.filters.FilterConfiguration;
import ai.philterd.phileas.filters.rules.regex.RegexFilter;
import ai.philterd.phileas.model.filtering.ConfidenceModifier;
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.utils.LuhnCheck;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;

public class CreditCardFilter extends RegexFilter {

    private final boolean onlyValidCreditCardNumbers;
    private final boolean ignoreWhenInUnixTimestamp;
    protected static final Logger LOGGER = LogManager.getLogger(CreditCardFilter.class);

    // A timestamp, with any separate digits that were matched after it. No card number begins this way.
    private final String UNIX_TIMESTAMP_REGEX = "1[5-8][0-9]{11}(?:[ -].*)?";

    // Each network's leading digits and lengths. Sources:
    // Discover, Diners Club, and JCB: the IIN range table in Discover Global Network's compliance update,
    // https://web.archive.org/web/20170822221741/https://www.discovernetwork.com/downloads/IPP_VAR_Compliance.pdf
    // Maestro 6390 and 67: https://developer.mastercard.com/bin-lookup/documentation/support/
    // The others: https://en.wikipedia.org/wiki/Payment_card_number
    final Pattern detailedSearch = Pattern.compile("""
                (
                    4[0-9]{12}(?:[0-9]{3}){0,2}         # Visa, 13, 16, or 19 digits
                    |  (?:5[1-5][0-9]{2}                # MasterCard, 16 digits
                        | 222[1-9]|22[3-9][0-9]|2[3-6][0-9]{2}|27[01][0-9]|2720)[0-9]{12}
                    |  3[47][0-9]{13}                   # American Express, 15 digits
                    |  3(?:0[0-5][0-9]|095              # Diners Club, 14 to 19 digits
                        | [689][0-9]{2})[0-9]{10,15}
                    |  6(?:011|4[4-9][0-9]|5[0-9]{2})[0-9]{12,15}     # Discover, 16 to 19 digits
                    |  (?:2131|1800)[0-9]{11}           # JCB, 15 digits
                    |  35[0-9]{14,17}                   # JCB, 16 to 19 digits
                    |  62[0-9]{14,17}                   # UnionPay, 16 to 19 digits
                    |  220[0-4][0-9]{12,15}             # Mir, 16 to 19 digits
                    |  (?:5018|5020|5038|5893|6304|6390 # Maestro, 12 to 19 digits
                        | 67[0-9]{2})[0-9]{8,15}
                    |  (?:508|60[0-9]|65[0-9]           # RuPay, 16 digits
                        | 8[12][0-9])[0-9]{13}
                )
            """, Pattern.CASE_INSENSITIVE | Pattern.COMMENTS);

    // A number of 13 to 16 digits with any spaces or hyphens. It ends at the first word boundary from the 13th digit
    // on, so an expiration date or a security code after a card is not taken with it.
    private static final String SEPARATED_CARD = "(?:\\d[ -]*?){13,16}";

    // A number of 12 to 19 digits with no separators. Whatever digits are near it, it is one number.
    private static final String UNSEPARATED_CARD = "\\b\\d{12,19}\\b";

    // As many digits as there are up to 19, for a longer card with separators. It neither starts nor ends at a hyphen
    // between digits, so it is not cut out of two phone numbers next to each other.
    private static final String LONGEST_SEPARATED_CARD = "(?<!\\d-)\\b\\d(?:[ -]*+\\d){11,18}\\b(?!-\\d)";

    public CreditCardFilter(FilterConfiguration filterConfiguration, boolean onlyValidCreditCardNumbers,
                            boolean ignoreWhenInUnixTimestamp, boolean onlyWordBoundaries) {
        super(FilterType.CREDIT_CARD, filterConfiguration);

        this.onlyValidCreditCardNumbers = onlyValidCreditCardNumbers;
        this.ignoreWhenInUnixTimestamp = ignoreWhenInUnixTimestamp;

        // Modify the confidence based on the characters around the span.
        final List<ConfidenceModifier> confidenceModifiers = new ArrayList<>(List.of(
                new ConfidenceModifier(0.6, ConfidenceModifier.ConfidenceCondition.CHARACTER_SEQUENCE_BEFORE, "-"),
                new ConfidenceModifier(0.6, ConfidenceModifier.ConfidenceCondition.CHARACTER_SEQUENCE_AFTER, "-"),
                new ConfidenceModifier(0.5, ConfidenceModifier.ConfidenceCondition.CHARACTER_SEQUENCE_SURROUNDING, "-")));

        final double initialConfidence;
        final FilterPattern separatedCard;

        if (onlyWordBoundaries) {
            initialConfidence = 0.9;
            separatedCard = new FilterPattern.FilterPatternBuilder(Pattern.compile("\\b" + SEPARATED_CARD + "\\b"), initialConfidence)
                    .withConfidenceModifiers(confidenceModifiers).build();
        } else {
            initialConfidence = 0.7;
            confidenceModifiers.add(
                    new ConfidenceModifier(
                            ConfidenceModifier.ConfidenceCondition.CHARACTER_REGEX_SURROUNDING,
                            0.2, Pattern.compile("[\\s\\-]"))
            );
            // Only this pattern looks inside a longer run of digits. With 12 to 19 digits from every position, too many
            // numbers pass the checks by chance, and a longer one that overlaps the card hides it.
            separatedCard = new FilterPattern.FilterPatternBuilder(Pattern.compile("(?=(" + SEPARATED_CARD + "))"), initialConfidence)
                    .withConfidenceModifiers(confidenceModifiers).withGroupNumber(1).build();
        }

        final FilterPattern unseparatedCard = new FilterPattern.FilterPatternBuilder(Pattern.compile(UNSEPARATED_CARD), initialConfidence)
                .withConfidenceModifiers(confidenceModifiers).build();
        final FilterPattern longestSeparatedCard = new FilterPattern.FilterPatternBuilder(Pattern.compile(LONGEST_SEPARATED_CARD), initialConfidence)
                .withConfidenceModifiers(confidenceModifiers).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("credit");
        this.contextualTerms.add("card");
        this.contextualTerms.add("american express");
        this.contextualTerms.add("amex");
        this.contextualTerms.add("discover");
        this.contextualTerms.add("jcb");
        this.contextualTerms.add("diners");

        this.analyzer = new Analyzer(contextualTerms, separatedCard, unseparatedCard, longestSeparatedCard);

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        LOGGER.debug("Found {} spans", spans.size());
        for (final Iterator<Span> iterator = spans.iterator(); iterator.hasNext(); ) {

            final Span span = iterator.next();

            if (ignoreWhenInUnixTimestamp && span.getText().matches(UNIX_TIMESTAMP_REGEX)) {
                LOGGER.debug("Ignoring unix timestamp");
                iterator.remove();
                continue;
            }

            if (onlyValidCreditCardNumbers) {
                final String creditCardNumber = input.substring(span.getCharacterStart(), span.getCharacterEnd())
                        .replaceAll(" ", "")
                        .replaceAll("-", "");

                if (!detailedSearch.matcher(creditCardNumber).matches() || !LuhnCheck.isValid(creditCardNumber)) {
                    LOGGER.debug("Ignoring a number that doesn't quite fit the credit card number patterns or LUHN");
                    iterator.remove();
                }

            }

        }

        // The patterns can find the same card with and without the digits after it.
        return new Filtered(context, Span.dropOverlappingSpans(spans));

    }

}