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
import ai.philterd.phileas.model.filtering.FilterPattern;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.Filtered;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.Analyzer;
import ai.philterd.phileas.services.context.ContextService;

import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

public class UrlFilter extends RegexFilter {

    // Sentence punctuation and closing delimiters, which prose puts after a URL rather than in one.
    private static final String PATH_PUNCTUATION = "[.,;:!?\"')\\]}>]";

    // Any other non-whitespace character. A URL may end on one of these.
    private static final String PATH_CHARACTER = "[^\\s.,;:!?\"')\\]}>]";

    // Each chunk may open with punctuation but must end on a character that can end a URL, so
    // punctuation inside a path is kept ("/a/b.html", "?q=1,2") and a trailing run of it is left
    // out ("page." and "path..."). Atomic because a non-atomic repeated group compiles to a
    // recursive call per iteration and overflows the stack on a long path.
    private static final String PATH = "(\\/(?>" + PATH_PUNCTUATION + "*" + PATH_CHARACTER + ")*)?";

    private static final String SCHEME = "(?:https?|ftps?|sftp|wss?):\\/\\/";

    // A user name, or a user name and password, before the host. Matched with the URL so the password
    // is redacted with it.
    private static final String USER_INFO = "(?:(?>[^\\s\\/?#@:]+)(?::(?>[^\\s\\/?#@]*))?@)?";

    // A scheme with optional credentials and "www.". The bare domain pattern also accepts "www." alone.
    private static final String PREFIX = SCHEME + USER_INFO + "(?:www\\.)?";

    // Letters in any script, so an internationalized domain name is matched.
    private static final String LABEL = "[\\p{L}\\p{M}\\d]+";

    // A top-level domain of 2 to 63 letters. The match never ends inside a word. Each label after the first
    // is atomic, as in PATH, so a host of many labels does not overflow the stack.
    private static final String DOMAIN = LABEL + "(?>[\\-\\.]" + LABEL + ")*\\.[\\p{L}\\p{M}]{2,63}(?![\\p{L}\\p{M}\\d])";

    public UrlFilter(FilterConfiguration filterConfiguration, boolean requireHttpWwwPrefix) {
        super(FilterType.URL, filterConfiguration);

        // https://www.regexpal.com/93652: This regex will find things like test.link where it might just be two sentences without a space between them.
        // These two patterns do NOT consider IP addresses instead of domain names.
        // This pattern's alternation-heavy structure predates this fix; splitting it into smaller
        // composable patterns would be a separate, larger restructuring of this class.
        @SuppressWarnings({"java:S5843", "java:S5998"})
        final Pattern urlWithOptionalProtocolPattern = Pattern.compile("(" + PREFIX + ")?" + DOMAIN + "(:[\\d]{1,5})?" + PATH, Pattern.CASE_INSENSITIVE);
        final FilterPattern url1 = new FilterPattern.FilterPatternBuilder(urlWithOptionalProtocolPattern, 0.10).build();

        // Same pre-existing alternation-heavy structure as urlWithOptionalProtocolPattern above.
        @SuppressWarnings({"java:S5843", "java:S5998"})
        final Pattern urlWithProtocolPattern = Pattern.compile("(www\\.|" + PREFIX + ")" + DOMAIN + "(:[\\d]{1,5})?" + PATH, Pattern.CASE_INSENSITIVE);
        final FilterPattern url2 = new FilterPattern.FilterPatternBuilder(urlWithProtocolPattern, 0.80).build();

        // These two patterns only consider IP addresses.
        // Same pre-existing alternation-heavy structure as urlWithOptionalProtocolPattern above.
        @SuppressWarnings({"java:S5843", "java:S5998"})
        final Pattern urlIpv4AddressPattern = Pattern.compile("(" + PREFIX + ")?(?:[\\d]{1,3}\\.){3}[\\d]{1,3}(:[\\d]{1,5})?" + PATH, Pattern.CASE_INSENSITIVE);
        final FilterPattern url3 = new FilterPattern.FilterPatternBuilder(urlIpv4AddressPattern, 0.80).build();

        // Ported wholesale from the Dynatrace source cited above; splitting it into a Pattern per
        // compression form or replacing it with a non-regex validator would be a separate, much
        // larger effort than this fix.
        @SuppressWarnings({"java:S5843", "java:S5998"})
        final String ipv6Alternatives = "(([\\da-f]{1,4}:){7}[\\da-f]{1,4}|([\\da-f]{1,4}:){1,7}:|([\\da-f]{1,4}:){1,6}:[\\da-f]{1,4}|([\\da-f]{1,4}:){1,5}(:[\\da-f]{1,4}){1,2}|([\\da-f]{1,4}:){1,4}(:[\\da-f]{1,4}){1,3}|([\\da-f]{1,4}:){1,3}(:[\\da-f]{1,4}){1,4}|([\\da-f]{1,4}:){1,2}(:[\\da-f]{1,4}){1,5}|[\\da-f]{1,4}:((:[\\da-f]{1,4}){1,6})|:((:[\\da-f]{1,4}){1,7}|:)|fe80:(:[\\da-f]{0,4}){0,4}%[\\da-z]+|::(ffff(:0{1,4})?:)?((25[0-5]|(2[0-4]|1?[\\d])?[\\d])\\.){3}(25[0-5]|(2[0-4]|1?[\\d])?[\\d])|([\\da-f]{1,4}:){1,4}:((25[0-5]|(2[0-4]|1?[\\d])?[\\d])\\.){3}(25[0-5]|(2[0-4]|1?[\\d])?[\\d]))";

        // The alternation above is ordered and java.util.regex takes the first alternative that
        // matches, not the longest, so a compressed address was matched only as far as its "::" and
        // the rest of it stayed in the document. See issue #351. This boundary rejects a match that
        // stopped inside an address, which makes the engine backtrack into an alternative that
        // consumes all of it:
        //   (?![\da-f])   not a bare hex digit,     e.g. "FE80::" out of "FE80::1"
        //   (?!:[\da-f])  not a further hextet,     e.g. "2001:db8:85a3::" out of "...::8a2e:370:7334"
        //   (?!\.\d)      not a further IPv4 octet, e.g. "::ffff:192" out of "::ffff:192.0.2.128"
        // A period that is not followed by a digit still ends the match, so the trailing period of
        // "the host is fe80::1." is left out of the address rather than blocking the match.
        final String ipv6Boundary = "(?![\\da-f])(?!:[\\da-f])(?!\\.\\d)";

        // An optional zone identifier, e.g. "fe80::1%eth0", or "%25eth0" percent-encoded for a URI.
        // Without this an address carrying a zone matched nothing at all, because the boundary above
        // rejects every alternative that stops at the "%".
        final String ipv6Zone = "(?:%[\\da-z]+)?";

        final String ipv6Address = ipv6Alternatives + ipv6Zone + ipv6Boundary;

        // Only a bracketed host can carry a port: an unbracketed trailing ":8080" cannot be told
        // apart from another hextet, and is treated as part of the address.
        @SuppressWarnings({"java:S5843", "java:S5998"})
        final Pattern urlIpv6AddressPattern = Pattern.compile("(" + PREFIX + ")?(?:\\[" + ipv6Address + "\\](:[\\d]{1,5})?|" + ipv6Address + ")" + PATH, Pattern.CASE_INSENSITIVE);
        final FilterPattern url4 = new FilterPattern.FilterPatternBuilder(urlIpv6AddressPattern, 0.80).build();

        this.contextualTerms = new HashSet<>();
        this.contextualTerms.add("web");
        this.contextualTerms.add("webpage");
        this.contextualTerms.add("website");
        this.contextualTerms.add("url");
        this.contextualTerms.add("uri");
        this.contextualTerms.add("address");

        if(requireHttpWwwPrefix) {
            this.analyzer = new Analyzer(contextualTerms, url2, url3, url4);
        } else {
            // The first pattern to match a range wins, so a URL with a prefix keeps the higher confidence.
            this.analyzer = new Analyzer(contextualTerms, url2, url1, url3, url4);
        }

    }

    @Override
    public Filtered filter(ContextService contextService, Policy policy, String context, int piece, String input) throws Exception {

        final List<Span> spans = findSpans(contextService, policy, analyzer, input, context);

        return new Filtered(context, spans);

    }

}
