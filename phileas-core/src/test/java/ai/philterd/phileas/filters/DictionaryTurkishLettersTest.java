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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.filters.rules.dictionary.FuzzyDictionaryFilter;
import ai.philterd.phileas.filters.rules.dictionary.SetDictionaryFilter;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.SensitivityLevel;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Ignored;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.policy.Identifiers;
import ai.philterd.phileas.policy.filters.CustomDictionary;
import ai.philterd.phileas.policy.filters.FirstName;
import ai.philterd.phileas.services.filters.postfilters.IgnoredTermsFilter;
import ai.philterd.phileas.services.strategies.custom.CustomDictionaryFilterStrategy;
import ai.philterd.phileas.services.strategies.dynamic.FirstNameFilterStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The dictionary filters treat the Turkish İ and ı as I and i, whatever the JVM's default locale, so a Turkish name
 * is found however it is written. Ignored terms do not, since a broader match there would redact less.
 */
class DictionaryTurkishLettersTest extends AbstractFilterTest {

    private Locale defaultLocale;

    @BeforeEach
    void rememberLocale() {
        defaultLocale = Locale.getDefault();
    }

    @AfterEach
    void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    @ParameterizedTest(name = "[{index}] {0} {1} in {2}")
    @CsvSource({
            // term | word in the text | default locale
            "ibrahim, İbrahim, en-US", "ibrahim, İbrahim, tr-TR",
            "ali, ALİ, en-US", "ali, ALİ, tr-TR",
            "izmir, İZMİR, en-US", "izmir, İZMİR, tr-TR",
            "ısparta, ISPARTA, en-US", "ısparta, ISPARTA, tr-TR",
            "İzmir, IZMIR, en-US", "İzmir, IZMIR, tr-TR",
            "isaac, ISAAC, en-US", "isaac, ISAAC, tr-TR",
            // "İ" lowercased outside Turkish is "i" and a combining dot.
            "i\u0307zmir, İzmir, en-US", "i\u0307zmir, İzmir, tr-TR"
    })
    void aTermMatchesItsTurkishSpellings(final String term, final String word, final String locale) throws Exception {

        Locale.setDefault(Locale.forLanguageTag(locale));
        final String input = "We met (" + word + ") today.";

        assertOnlySpan(word, setFilter(term).filter(contextService, customPolicy(), "context", PIECE, input).getSpans());

        // "off" finds only exact matches, by pattern, which do not cover the decomposed form.
        for (final SensitivityLevel level : term.contains("\u0307")
                ? List.of(SensitivityLevel.HIGH, SensitivityLevel.MEDIUM, SensitivityLevel.LOW, SensitivityLevel.AUTO)
                : List.of(SensitivityLevel.OFF, SensitivityLevel.HIGH, SensitivityLevel.MEDIUM, SensitivityLevel.LOW, SensitivityLevel.AUTO)) {
            final List<Span> spans = fuzzyFilter(term, level).filter(contextService, customPolicy(), "context", PIECE, input).getSpans();
            assertOnlySpan(word, spans);
            if (!term.contains("\u0307")) {
                Assertions.assertEquals(1.0, spans.get(0).getConfidence(), level.getName());
            }
        }

    }

    @ParameterizedTest
    @ValueSource(strings = {"en-US", "tr-TR"})
    void bundledFirstNamesAreFound(final String locale) throws Exception {

        Locale.setDefault(Locale.forLanguageTag(locale));

        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new FirstNameFilterStrategy())).withWindowSize(windowSize).build();
        final Policy policy = new Policy();
        policy.setIdentifiers(new Identifiers());
        policy.getIdentifiers().setFirstName(new FirstName());

        for (final String name : List.of("İbrahim", "ALİ")) {
            assertOnlySpan(name, new SetDictionaryFilter(FilterType.FIRST_NAME, configuration)
                    .filter(contextService, policy, "context", PIECE, "(" + name + ")").getSpans());
        }

    }

    @ParameterizedTest
    @ValueSource(strings = {"en-US", "tr-TR"})
    void accentsStillCount(final String locale) throws Exception {

        Locale.setDefault(Locale.forLanguageTag(locale));
        final String input = "We met José today.";

        Assertions.assertEquals(List.of(), setFilter("jose").filter(contextService, customPolicy(), "context", PIECE, input).getSpans());
        Assertions.assertEquals(List.of(), fuzzyFilter("jose", SensitivityLevel.HIGH).filter(contextService, customPolicy(), "context", PIECE, input).getSpans());

    }

    @ParameterizedTest
    @ValueSource(strings = {"en-US", "tr-TR"})
    void anIgnoredTermDoesNotIgnoreTurkishSpellings(final String locale) throws Exception {

        Locale.setDefault(Locale.forLanguageTag(locale));

        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CustomDictionaryFilterStrategy())).withIgnored(Set.of("izmir")).withWindowSize(windowSize).build();
        final List<Span> spans = new SetDictionaryFilter(FilterType.CUSTOM_DICTIONARY, configuration, Set.of("izmir"), "none")
                .filter(contextService, customPolicy(), "context", PIECE, "İzmir").getSpans();

        assertOnlySpan("İzmir", spans);
        Assertions.assertFalse(spans.get(0).isIgnored());

        final Ignored ignored = new Ignored();
        ignored.setTerms(List.of("izmir"));
        Assertions.assertEquals(1, new IgnoredTermsFilter(ignored).filter("İzmir", spans).size());

    }

    private static void assertOnlySpan(final String text, final List<Span> spans) {
        Assertions.assertEquals(1, spans.size(), spans.toString());
        Assertions.assertEquals(text, spans.get(0).getText());
        Assertions.assertEquals(text.length(), spans.get(0).getCharacterEnd() - spans.get(0).getCharacterStart());
    }

    private FilterConfiguration configuration() {
        return new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CustomDictionaryFilterStrategy())).withWindowSize(windowSize).build();
    }

    private SetDictionaryFilter setFilter(final String term) {
        return new SetDictionaryFilter(FilterType.CUSTOM_DICTIONARY, configuration(), Set.of(term), "none");
    }

    private FuzzyDictionaryFilter fuzzyFilter(final String term, final SensitivityLevel level) {
        return new FuzzyDictionaryFilter(FilterType.CUSTOM_DICTIONARY, configuration(), level, Set.of(term), false);
    }

    private static Policy customPolicy() {
        final Policy policy = new Policy();
        policy.setIdentifiers(new Identifiers());
        policy.getIdentifiers().setCustomDictionaries(List.of(new CustomDictionary()));
        return policy;
    }

}
