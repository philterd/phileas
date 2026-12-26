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

import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.regex.UrlFilter;
import ai.philterd.phileas.services.strategies.rules.UrlFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * URLs with internationalized hosts, credentials, other schemes, and long top-level domains.
 */
public class UrlSchemesAndHostsTest extends AbstractFilterTest {

    // With a scheme, each URL is detected whether or not a prefix is required.
    @ParameterizedTest(name = "requireHttpWwwPrefix={1} {0}")
    @CsvSource(delimiter = '|', value = {
            "https://bücher.example/katalog           | true",
            "https://bücher.example/katalog           | false",
            "https://user:pass@example.com/x          | true",
            "https://user:pass@example.com/x          | false",
            "https://user@example.com/x               | true",
            "ftp://user:p%40ss@files.example.com/a    | true",
            "ftp://user:pass@192.0.2.1/a              | true",
            "ftp://user:pass@192.0.2.1/a              | false",
            "wss://chat.example.com/socket            | true",
            "wss://chat.example.com/socket            | false",
            "ws://chat.example.com/socket             | true",
            "sftp://files.example.com/upload          | true",
            "sftp://files.example.com/upload          | false",
            "ftps://files.example.com/upload          | true",
            "ftp://files.example.com/upload           | true",
            "https://www.example.com/path?q=1         | true",
            "https://www.example.com/path?q=1         | false",
            "HTTPS://USER:PASS@EXAMPLE.COM/X          | true",
            "www.example.community                    | true",
            "https://shop.example.online:8443/cart    | true",
    })
    void urlWithASchemeIsDetectedWhole(final String url, final boolean requireHttpWwwPrefix) throws Exception {

        final String input = "visit " + url + " today";

        assertSpans(List.of(url), input, requireHttpWwwPrefix);

    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "shop.example.online",
            "example.photography",
            "example.co.uk",
            "bücher.example",
            "example.com",
    })
    void bareDomainIsDetectedWhole(final String domain) throws Exception {

        assertSpans(List.of(domain), "visit " + domain + " today", false);

    }

    @ParameterizedTest(name = "requireHttpWwwPrefix={0}")
    @ValueSource(booleans = {true, false})
    void abbreviationIsNotAUrl(final boolean requireHttpWwwPrefix) throws Exception {

        assertSpans(List.of(), "see e.g. the list", requireHttpWwwPrefix);

    }

    // A match never ends inside a word, so no part of a longer top-level domain is left.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "visit example.abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyzabcdefghijkl today",
            "visit example.c today",
    })
    void topLevelDomainOutsideTwoToSixtyThreeLettersIsNotMatched(final String input) throws Exception {

        assertSpans(List.of(), input, false);

    }

    // The password is never left in the output.
    @ParameterizedTest(name = "requireHttpWwwPrefix={0}")
    @ValueSource(booleans = {true, false})
    void passwordIsRedactedWithTheUrl(final boolean requireHttpWwwPrefix) throws Exception {

        final String input = "login at https://admin:s3cr3t!@db.example.com:5432/app now";

        final List<Span> spans = filter(input, requireHttpWwwPrefix);

        Assertions.assertFalse(spans.isEmpty());
        final int start = input.indexOf("https");
        final int end = input.indexOf(" now");
        Assertions.assertTrue(spans.stream().anyMatch(s -> s.getCharacterStart() == start && s.getCharacterEnd() == end),
                spans.toString());

    }

    // A host of many labels is matched without overflowing the stack.
    @ParameterizedTest(name = "requireHttpWwwPrefix={0}")
    @ValueSource(booleans = {true, false})
    void hostOfManyLabelsIsDetected(final boolean requireHttpWwwPrefix) throws Exception {

        final String url = "https://" + "a.".repeat(10000) + "com";

        assertSpans(List.of(url), "visit " + url + " today", requireHttpWwwPrefix);

    }

    private void assertSpans(final List<String> expected, final String input, final boolean requireHttpWwwPrefix)
            throws Exception {

        final List<String> texts = filter(input, requireHttpWwwPrefix).stream().map(Span::getText).toList();

        Assertions.assertEquals(expected, texts);

    }

    private List<Span> filter(final String input, final boolean requireHttpWwwPrefix) throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new UrlFilterStrategy()))
                .withWindowSize(5)
                .build();

        final UrlFilter filter = new UrlFilter(filterConfiguration, requireHttpWwwPrefix);

        return filter.filter(contextService, getPolicy(), "context", PIECE, input).getSpans();

    }

}
