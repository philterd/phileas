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

import ai.philterd.phileas.filters.rules.dictionary.SetDictionaryFilter;
import ai.philterd.phileas.model.conditions.ConditionSupport;
import ai.philterd.phileas.model.conditions.ParserListener;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Ignored;
import ai.philterd.phileas.services.filters.postfilters.IgnoredTermsFilter;
import ai.philterd.phileas.services.strategies.custom.CustomDictionaryFilterStrategy;
import ai.philterd.phileas.services.strategies.rules.DateFilterStrategy;
import ai.philterd.phileas.services.strategies.dynamic.FirstNameFilterStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * https://github.com/philterd/phileas/issues/650: in a Turkish or Azerbaijani default locale, "I" lowercases to a
 * dotless "ı", so matching that lowercased with the default locale missed values written in capitals.
 */
public class TurkishDefaultLocaleTest extends AbstractFilterTest {

    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");

    private Locale defaultLocale;

    @BeforeEach
    public void setTurkishLocale() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(TURKISH);
    }

    @AfterEach
    public void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    @Test
    public void customDictionaryTermMatchesCapitals() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new CustomDictionaryFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SetDictionaryFilter filter = new SetDictionaryFilter(FilterType.CUSTOM_DICTIONARY, filterConfiguration, Set.of("isaac"), "none");
        final Filtered filtered = filter.filter(contextService, getPolicy(), "context", PIECE, "He met ISAAC in Izmir.");

        Assertions.assertEquals(1, filtered.getSpans().size());
        Assertions.assertTrue(checkSpan(filtered.getSpans().get(0), 7, 12, FilterType.CUSTOM_DICTIONARY));

    }

    @Test
    public void firstNameMatchesCapitals() throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new FirstNameFilterStrategy()))
                .withWindowSize(windowSize)
                .build();

        final SetDictionaryFilter filter = new SetDictionaryFilter(FilterType.FIRST_NAME, filterConfiguration);
        final List<Span> spans = Span.dropOverlappingSpans(filter.filter(contextService, getPolicy(), "context", PIECE, "ISAAC").getSpans());

        Assertions.assertEquals(1, spans.size());
        Assertions.assertEquals("ISAAC", spans.get(0).getText());

    }

    @Test
    public void ignoredTermIgnoresCapitals() throws Exception {

        final Ignored ignored = new Ignored();
        ignored.setTerms(List.of("isaac"));

        final List<Span> spans = new LinkedList<>();
        spans.add(Span.make(7, 12, FilterType.FIRST_NAME, "context", 0.80, "ISAAC", "*****", "", false, true, new String[0], 0));

        final List<Span> filteredSpans = new IgnoredTermsFilter(ignored).filter("He met ISAAC.", spans);

        Assertions.assertEquals(0, filteredSpans.size());

    }

    @Test
    public void conditionsBehaveAsUnderEnglish() throws Exception {

        final String[] window = new String[]{"DATE", "OF", "BIRTH"};
        final String condition = "token is \"birthdate\"";

        Assertions.assertNull(ConditionSupport.unsupported(ParserListener.getTerminals("token is \"BIRTHDATE\"").get(0), FilterType.DATE));
        final boolean turkish = new DateFilterStrategy().evaluateCondition(getPolicy(), "context", "01/02/1990", window, condition, 1.0);

        Locale.setDefault(Locale.US);
        Assertions.assertNull(ConditionSupport.unsupported(ParserListener.getTerminals("token is \"BIRTHDATE\"").get(0), FilterType.DATE));
        final boolean english = new DateFilterStrategy().evaluateCondition(getPolicy(), "context", "01/02/1990", window, condition, 1.0);

        Assertions.assertTrue(english);
        Assertions.assertEquals(english, turkish);

    }

}
