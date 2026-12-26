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
package ai.philterd.phileas.services;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Properties;

/** Each applied span reports the strategy that made its replacement, including one that fell back to redaction. */
public class SpanStrategyTest {

    private static final String KEYS = "\"crypto\": { \"key\": \"9EE7A356FDFE43F069500B0086758346E66D8583E0CE1CFCA04E50F67ECCE5D1\", "
            + "\"iv\": \"B674D3B8F1C025AEFF8F6D5FA1AEAD3A\" }, "
            + "\"fpe\": { \"key\": \"EF4359D8D580AA4F7F036D6F04FC6A94\", \"tweak\": \"D8E7920AFA330A73\" }";

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', value = {
            // The strategy as the policy names it, in any case, and the strategy the span reports.
            "ssn                  | CRYPTO_REPLACE      | SSN 123-45-6789 here.          | CRYPTO_REPLACE",
            "ssn                  | crypto_replace      | SSN 123-45-6789 here.          | CRYPTO_REPLACE",
            "ssn                  | FPE_ENCRYPT_REPLACE | SSN 123-45-6789 here.          | FPE_ENCRYPT_REPLACE",
            "ssn                  | REDACT              | SSN 123-45-6789 here.          | REDACT",
            "ssn                  | RANDOM_REPLACE      | SSN 123-45-6789 here.          | RANDOM_REPLACE",
            // FF3 cannot encrypt a value this short, so it is redacted, and the span says so.
            "phoneNumberExtension | FPE_ENCRYPT_REPLACE | Call 412-555-0187 x100 now.    | REDACT",
            // The date filter does not implement FPE_ENCRYPT_REPLACE and redacts by default.
            "date                 | FPE_ENCRYPT_REPLACE | Seen on 01/05/2020 at noon.    | REDACT",
            "date                 | CRYPTO_REPLACE      | Seen on 01/05/2020 at noon.    | CRYPTO_REPLACE",
            "zipCode              | CRYPTO_REPLACE      | Zip 90210 here.                | CRYPTO_REPLACE"
    })
    public void appliedSpansReportTheirStrategy(final String key, final String strategy, final String text,
                                                final String expected) throws Exception {

        final String strategiesKey = key + "FilterStrategies";
        final Policy policy = new Gson().fromJson("{ " + KEYS + ", \"identifiers\": { \"" + key + "\": { \""
                + strategiesKey + "\": [ { \"strategy\": \"" + strategy + "\" } ] } } }", Policy.class);

        final PlainTextFilterService service = new PlainTextFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null);

        final List<Span> applied = service.filter(policy, "context", text).getExplanation().appliedSpans();

        Assertions.assertFalse(applied.isEmpty(), text);
        for (final Span span : applied) {
            Assertions.assertEquals(expected, span.getStrategy(), span.getText());
        }

    }

}
