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
import ai.philterd.phileas.services.filters.regex.EmailAddressFilter;
import ai.philterd.phileas.services.strategies.rules.EmailAddressFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** The strict email pattern identifies an address whose domain is an RFC 5321 address literal. The relaxed one does not. See issue #667. */
class EmailAddressLiteralTest extends AbstractFilterTest {

    // Ten times the default budget, for slow CI runners. A quadratic pattern takes far longer on these inputs.
    private static final long REGEX_TIMEOUT_MS = 10_000;

    private List<String> emails(final boolean onlyStrictMatches, final boolean onlyValidTLDs, final String text) throws Exception {
        final FilterConfiguration configuration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new EmailAddressFilterStrategy()))
                .withWindowSize(windowSize)
                .withRegexTimeoutMs(REGEX_TIMEOUT_MS)
                .build();
        return new EmailAddressFilter(configuration, onlyStrictMatches, onlyValidTLDs)
                .filter(contextService, getPolicy(), "context", PIECE, text).getSpans().stream().map(Span::getText).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "x@[192.168.0.1]",
            "x@[IPv6:2001:db8::1]",
            "x@[IPv6:::1]",
            "x@[ipv6:2001:DB8::1]",
            "x@[IPv6:::ffff:192.0.2.1]",
            "jane.doe@[IPv6:2001:db8::1]",
            "x@[tag:content]",
            "x@[my-tag:!Z^~]"
    })
    void anAddressLiteralIsIdentifiedInFull(final String address) throws Exception {
        Assertions.assertEquals(List.of(address), emails(true, false, "mail " + address + " ok"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"x@[192.168.0.1]", "x@[IPv6:2001:db8::1]", "x@[1.2.3.IPv6:abc]"})
    void theRelaxedPatternHasNoAddressLiteral(final String address) throws Exception {
        Assertions.assertEquals(List.of(), emails(false, false, "mail " + address + " ok"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "x@[1.2.3.IPv6:abc]",
            "x@[2001:db8::1",
            "x@[256.1.1.1]",
            "x@[1.2.3]",
            "x@[tag-:content]",
            "x@[:content]",
            "x@[tag:]",
            "x@[tag:a[b]",
            "x@[tag:a\\b]",
            "x@[tag:a b]",
            "x@[content]"
    })
    void textThatIsNotAnAddressLiteralIsNotIdentified(final String text) throws Exception {
        for(final boolean onlyStrictMatches : new boolean[]{true, false}) {
            Assertions.assertEquals(List.of(), emails(onlyStrictMatches, false, "mail " + text + " ok"),
                    "strict: " + onlyStrictMatches);
        }
    }

    @Test
    void theLiteralEndsAtItsFirstClosingBracket() throws Exception {
        Assertions.assertEquals(List.of("x@[IPv6:::1]", "y@[IPv6:::2]", "z@example.com"),
                emails(true, false, "(x@[IPv6:::1]), <y@[IPv6:::2]>]; z@example.com."));
    }

    @Test
    void anAddressLiteralHasNoTopLevelDomain() throws Exception {
        Assertions.assertEquals(List.of("z@example.com"),
                emails(true, true, "x@[192.168.0.1] x@[IPv6:::1] z@example.com"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aLongLiteralDoesNotStopTheFilter(final boolean onlyStrictMatches) throws Exception {

        final String literal = "x@[IPv6:" + "ab:".repeat(200_000) + "1]";

        // A 1 MB stack, the default for a thread on most JVMs, whatever the test runner's own.
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                Assertions.assertEquals(onlyStrictMatches ? List.of(literal) : List.of(), emails(onlyStrictMatches, false, "mail " + literal + " ok"));
                // Unclosed, a long tag with no colon, and many starts.
                for(final String text : List.of(literal.substring(0, literal.length() - 1), "x@[" + "a-".repeat(300_000),
                        "x@[" + "a".repeat(600_000) + "]", "x@[a:".repeat(100_000), "a.".repeat(31) + "a@[a:" + "b@".repeat(300_000))) {
                    Assertions.assertTrue(emails(onlyStrictMatches, false, text).isEmpty());
                }
            } catch (final Throwable t) {
                failure.set(t);
            }
        }, "email-long-literal", 1L << 20);
        thread.start();
        thread.join();

        if(failure.get() != null) {
            throw new AssertionError(failure.get());
        }

    }

}
