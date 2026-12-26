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
package ai.philterd.phileas.services.strategies.rules;

import ai.philterd.phileas.model.filtering.Replacement;
import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import ai.philterd.phileas.services.anonymization.AbstractAnonymizationService;
import ai.philterd.phileas.services.anonymization.AnonymizationService;
import ai.philterd.phileas.services.anonymization.IbanCodeAnonymizationService;
import ai.philterd.phileas.services.context.ContextService;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategy;
import ai.philterd.phileas.services.strategies.AbstractFilterStrategyTest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class IbanCodeFilterStrategyTest extends AbstractFilterStrategyTest {

    public AbstractFilterStrategy getFilterStrategy() {
        return new IbanCodeFilterStrategy();
    }

    public AbstractAnonymizationService getAnonymizationService() {
        return new IbanCodeAnonymizationService();
    }

    @Test
    public void lastFour1() throws Exception {

        final AnonymizationService anonymizationService = getAnonymizationService();
        final ContextService contextService = new DefaultContextService();

        final AbstractFilterStrategy strategy = new IbanCodeFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.LAST_4);

        final Replacement replacement = strategy.getReplacement(contextService, "name", "context",  "4111111111111111", WINDOW, new Crypto(), new FPE(), anonymizationService, null);

        Assertions.assertEquals("1111", replacement.getReplacement());

    }

    // Issue #673: separators are not counted, so a grouped value gives the same last four as the
    // same value written without separators.
    @Test
    public void lastFourDoesNotCountSeparators() throws Exception {

        final AbstractFilterStrategy strategy = new IbanCodeFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.LAST_4);

        for (final String[] pair : new String[][]{
                {"GB82 WEST 1234 5698 7654 32", "5432"},
                {"GB82WEST12345698765432", "5432"},
                {"DE89 3704 0044 0532 0130 00", "3000"},
                {"DE89370400440532013000", "3000"},
                // SSN, EIN, ITIN, and card results are unchanged: their last group has four digits.
                {"123-45-6789", "6789"},
                {"12-3456789", "6789"},
                {"912-70-1234", "1234"},
                {"4111 1111 1111 1111", "1111"},
                {"046-454-286", "4286"}}) {
            final Replacement replacement = strategy.getReplacement(new DefaultContextService(), "name", "context",
                    pair[0], WINDOW, new Crypto(), new FPE(), getAnonymizationService(), null);
            Assertions.assertEquals(pair[1], replacement.getReplacement(), pair[0]);
        }

    }

    @Test
    public void lastFourRedactsAValueWithFourOrFewerLettersOrDigits() throws Exception {

        final AbstractFilterStrategy strategy = new IbanCodeFilterStrategy();
        strategy.setStrategy(AbstractFilterStrategy.LAST_4);

        // Keeping the last four would reveal the whole value, separators or not, so it is redacted.
        for (final String token : new String[]{"1234", "1-2-3-4", "CAD", "12 34"}) {
            final Replacement replacement = strategy.getReplacement(new DefaultContextService(), "name", "context",
                    token, WINDOW, new Crypto(), new FPE(), getAnonymizationService(), null);
            Assertions.assertEquals("{{{REDACTED-iban-code}}}", replacement.getReplacement(), token);
        }

    }

}
