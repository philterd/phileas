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
package ai.philterd.phileas.services.pdf;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.BinaryDocumentFilterResult;
import ai.philterd.phileas.model.filtering.ClassDecision;
import ai.philterd.phileas.model.filtering.FilterType;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.PdfFilterService;
import ai.philterd.phileas.services.filters.filtering.PlainTextFilterService;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * In a PDF, the class of a date, street address, or ZIP code is decided from the lines around it in its column, as it
 * is in plain text, while values are still found line by line (philterd/phileas#634).
 */
public class PdfSurroundingLinesClassesTest {

    private static final float FONT_SIZE = 12;
    private static final float LEADING = 14;

    private static final String[] LETTERHEAD = {"Law Offices of Dana Cole", "200 Oak Avenue", "Salem, OR 97301"};

    @Test
    public void aLetterheadAddressAndItsZipCodeAreOrganizational() throws Exception {

        final Map<String, String> replaced = replacements(filter(policy(""), column(LETTERHEAD)));

        Assertions.assertEquals("<organizational>", replaced.get("200 Oak Avenue"));
        // The ZIP code's street address is on the line above it, and that address's cue on the line above that.
        Assertions.assertEquals("<organizational>", replaced.get("97301"));

    }

    @Test
    public void thePdfGivesTheClassesThePlainTextDoes() throws Exception {

        final Policy policy = policy("");
        final Map<String, String> pdf = replacements(filter(policy, column(LETTERHEAD)));
        final Map<String, String> text = plainText(policy, String.join("\n", LETTERHEAD));

        Assertions.assertEquals(text, pdf);

    }

    @Test
    public void aResidentialCueOnTheLineAboveWins() throws Exception {

        final Map<String, String> replaced = replacements(filter(policy(""),
                column("Law Offices of Dana Cole", "for Pat Avery, who lives at", "12 Elm Street")));

        Assertions.assertEquals("<residential>", replaced.get("12 Elm Street"));

    }

    @Test
    public void aResidentialCueWinsOverAnOrganizationalCueOnTheLineAbove() throws Exception {

        // "LLP" is right before the address, and "lives at" is within the window before it.
        final Map<String, String> replaced = replacements(filter(policy(""),
                column("Pat Avery lives at Cole LLP", "12 Elm Street")));

        Assertions.assertEquals("<residential>", replaced.get("12 Elm Street"));

    }

    @Test
    public void anOrganizationalCueOnTheLineAboveCountsWithoutAResidentialOne() throws Exception {

        // The same lines without "lives at", so the test above turns on the residential cue.
        final Map<String, String> replaced = replacements(filter(policy(""),
                column("Pat Avery works at Cole LLP", "12 Elm Street")));

        Assertions.assertEquals("<organizational>", replaced.get("12 Elm Street"));

    }

    @Test
    public void aBirthDateCueOnTheLineAboveOrBelowCounts() throws Exception {

        Assertions.assertEquals("<birthdate>",
                replacements(filter(policy(""), column("The applicant was born on", "March 3, 1961"))).get("March 3, 1961"));
        Assertions.assertEquals("<birthdate>",
                replacements(filter(policy(""), column("March 3, 1961", "was her date of birth"))).get("March 3, 1961"));

    }

    @Test
    public void aCueBeyondTheWindowOnAnotherLineDoesNotCount() throws Exception {

        // Six words from the date, past the window of five.
        Assertions.assertEquals("<date>", replacements(filter(policy(""),
                column("born", "in a town by the river,", "March 3, 1961"))).get("March 3, 1961"));

    }

    @Test
    public void aPolicysCueWordsCountAcrossLines() throws Exception {

        final String classCues = "\"classCues\": {\"birthdate\": {\"cueWords\": [\"arrived\"], \"defaultCueWords\": false}}, ";

        Assertions.assertEquals("<birthdate>", replacements(filter(policy(classCues),
                column("The child arrived on", "March 3, 2019"))).get("March 3, 2019"));

    }

    @Test
    public void aCueInTheNextColumnDoesNotCount() throws Exception {

        // The cue is beside the address, in the left column, not above it.
        final byte[] input = document(new Object[][]{
                {72f, 700f, "Law Offices of Dana Cole"}, {320f, 700f, "Notes"},
                {72f, 700 - LEADING, "Filed in March"}, {320f, 700 - LEADING, "200 Oak Avenue"}});

        Assertions.assertEquals("<role-unknown>", replacements(filter(policy(""), input)).get("200 Oak Avenue"));

    }

    @Test
    public void aCueAcrossAParagraphBreakCountsAsInPlainText() throws Exception {

        // Two and a half ems apart, as between paragraphs, and read as plain text with a blank line between.
        final byte[] input = document(new Object[][]{{72f, 700f, "Law Offices of Dana Cole"},
                {72f, 700 - 2.5f * FONT_SIZE, "200 Oak Avenue"}});

        final Map<String, String> replaced = replacements(filter(policy(""), input));
        Assertions.assertEquals("<organizational>", replaced.get("200 Oak Avenue"));
        Assertions.assertEquals(plainText(policy(""), "Law Offices of Dana Cole\n\n200 Oak Avenue"), replaced);

    }

    @Test
    public void aLineStaysWithTheLineRightAboveIt() throws Exception {

        // "Notes", in the right column and first in reading order, has the wide address line under it too, a paragraph
        // below. The address stays with the firm's name right above it.
        final byte[] input = document(new Object[][]{
                {320f, 700f, "Notes"},
                {72f, 700 - 2 * LEADING, "Law Offices of Dana Cole"},
                {72f, 700 - 3 * LEADING, "200 Oak Avenue, Suite 5, in the building by the river"}});

        Assertions.assertEquals("<organizational>",
                replacements(filter(policy(""), input)).get("200 Oak Avenue, Suite 5"));

    }

    @Test
    public void aBirthDateCueAcrossABlankLineCounts() throws Exception {

        Assertions.assertEquals("<birthdate>", replacements(filter(policy(""),
                column("The applicant was born on", "", "March 3, 1961"))).get("March 3, 1961"));

    }

    @Test
    public void aCueOnThePageBeforeDoesNotCount() throws Exception {

        // The firm's name ends page 1 and the address starts page 2, which has a policy of its own, where a line below
        // the name would be.
        final byte[] input;
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final String[][] pages = {{"Law Offices of Dana Cole"}, {"200 Oak Avenue"}};
            final float[] y = {700f, 700 - LEADING};
            for (int i = 0; i < pages.length; i++) {
                final PDPage page = new PDPage();
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), FONT_SIZE);
                    content.newLineAtOffset(72f, y[i]);
                    content.showText(pages[i][0]);
                    content.endText();
                }
            }
            document.save(out);
            input = out.toByteArray();
        }

        final BinaryDocumentFilterResult result = new PdfFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null)
                .filter(policy(""), "context", input, MimeType.APPLICATION_PDF,
                        new PdfPagePolicies().assign("2", policy(""), "exhibit"));

        Assertions.assertEquals("<role-unknown>", replacements(result).get("200 Oak Avenue"));

    }

    @Test
    public void theValuesFoundAndTheirPositionsDoNotChange() throws Exception {

        // The same values at the same places as a policy that tests no class, so classes are only decided.
        final byte[] input = column("Law Offices of Dana Cole", "200 Oak Avenue", "Salem, OR 97301",
                "The applicant was born on", "March 3, 1961");

        Assertions.assertEquals(positions(filter(redactAll(), input)), positions(filter(policy(""), input)));

    }

    @Test
    public void theTextOutputHasTheSameClasses() throws Exception {

        final BinaryDocumentFilterResult result = new PdfFilterService(new PhileasConfiguration(new Properties()),
                new DefaultContextService(), new InMemoryVectorService(), null).filter(policy(""),
                new DefaultContextService(), new InMemoryVectorService(), "context", column(LETTERHEAD),
                MimeType.APPLICATION_PDF, FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT));

        Assertions.assertEquals("Law Offices of Dana Cole\n<organizational>\nSalem, OR <organizational>",
                result.getText().join("\n"));

    }

    @Test
    public void aPhEyeFilterIsSentEachLineAndPairAsBefore() throws Exception {

        final List<String> sent = new CopyOnWriteArrayList<>();
        final String policy = "{\"identifiers\": {\"streetAddress\": {\"streetAddressFilterStrategies\": "
                + strategies("residential", "organizational", "role-unknown") + "}, "
                + "\"pheyes\": [{\"phEyeConfiguration\": {\"endpoint\": \"http://localhost:18080\", \"labels\": [\"Person\"]}}]}}";

        new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), phEyeRecording(sent))
                .filter(new Gson().fromJson(policy, Policy.class), "context", column(LETTERHEAD), MimeType.APPLICATION_PDF);

        // Three lines and the two pairs of lines; none is sent the column.
        Assertions.assertEquals(List.of(LETTERHEAD[0], LETTERHEAD[1], LETTERHEAD[2],
                LETTERHEAD[0] + "\n" + LETTERHEAD[1], LETTERHEAD[1] + "\n" + LETTERHEAD[2]), sent);

    }

    @Test
    public void aDecisionModelSeesTheLinesAroundAnAddressAndIsAskedOnce() throws Exception {

        final List<JsonObject> requests = new CopyOnWriteArrayList<>();

        // No cue word: the firm's name has none, so the model decides.
        final BinaryDocumentFilterResult result = filterWithStubDecider(
                column("Cole and Reyes Consulting", "200 Oak Avenue", "Salem, OR 97301"), requests);

        final Span address = result.getExplanation().appliedSpans().stream()
                .filter(span -> span.getFilterType() == FilterType.STREET_ADDRESS).findFirst().orElseThrow();
        Assertions.assertEquals("<organizational>", address.getReplacement());
        Assertions.assertEquals(new ClassDecision("organizational", 0.97, "decider", "stub-decider"),
                address.getClassDecision());

        // Asked once, not again for each pair of lines the address is in, about the column.
        Assertions.assertEquals(1, requests.size());
        Assertions.assertEquals("Cole and Reyes Consulting\n[[200 Oak Avenue]]\nSalem, OR 97301",
                requests.get(0).get("state").getAsString());

    }

    @Test
    public void aDecisionModelSeesTheParagraphsAboveAndBelowAnAddressBlock() throws Exception {

        final List<JsonObject> requests = new CopyOnWriteArrayList<>();

        // A pay stub's name and address block, a paragraph apart from the lines that say whose it is.
        filterWithStubDecider(column("EARNINGS STATEMENT", "Employee: Pat Avery    Employee ID: E01234", "",
                "PAT AVERY", "12 Elm Street, Springfield, IL 62704", "", "Earnings: Regular 40.00 hrs"), requests);

        Assertions.assertEquals(1, requests.size());
        Assertions.assertEquals("EARNINGS STATEMENT\nEmployee: Pat Avery    Employee ID: E01234\n\nPAT AVERY\n"
                + "[[12 Elm Street]], Springfield, IL 62704\n\nEarnings: Regular 40.00 hrs",
                requests.get(0).get("state").getAsString());

    }

    // Filters with a policy whose street addresses a stub decision model, which answers "a business or office" at 0.97,
    // decides, adding each request it gets to requests.
    private static BinaryDocumentFilterResult filterWithStubDecider(final byte[] input, final List<JsonObject> requests)
            throws Exception {

        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/systemone", exchange -> {
            requests.add(JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject());
            final byte[] body = ("{\"model\":\"stub-decider\",\"answers\":{\"role\":{\"type\":\"choice\","
                    + "\"choice\":\"a business or office\",\"probabilities\":{},\"confidence\":0.97}},\"usage\":{}}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            final String policy = "{\"classifiers\": {\"decider\": {\"type\": \"decision-model\", \"endpoint\": "
                    + "\"http://127.0.0.1:" + server.getAddress().getPort() + "\", \"model\": \"stub-decider\", "
                    + "\"timeoutMs\": 2000}}, \"identifiers\": {\"streetAddress\": {\"classifications\": [{"
                    + "\"classifier\": \"decider\", \"question\": \"Whose address is in double brackets?\", "
                    + "\"answers\": {\"residential\": \"a person's home\", \"organizational\": \"a business or office\", "
                    + "\"role-unknown\": \"cannot tell\"}}], \"streetAddressFilterStrategies\": "
                    + strategies("residential", "organizational", "role-unknown") + "}}}";
            return filter(new Gson().fromJson(policy, Policy.class), input);
        } finally {
            server.stop(0);
        }

    }

    // A policy that replaces each address, ZIP code, and date with its class.
    private static Policy policy(final String dateClassCues) {
        final String address = strategies("residential", "organizational", "role-unknown");
        return new Gson().fromJson("{\"identifiers\": {"
                + "\"streetAddress\": {\"streetAddressFilterStrategies\": " + address + "}, "
                + "\"zipCode\": {\"zipCodeFilterStrategies\": " + address + "}, "
                + "\"date\": {" + dateClassCues + "\"dateFilterStrategies\": " + strategies("birthdate")
                .replace("<none>", "<date>") + "}}}", Policy.class);
    }

    // The same filters with an unconditional strategy, which decides no class.
    private static Policy redactAll() {
        return new Gson().fromJson("{\"identifiers\": {\"streetAddress\": {}, \"zipCode\": {}, \"date\": {}}}",
                Policy.class);
    }

    // A strategy that replaces a value with each class, then one for a value of none.
    private static String strategies(final String... classes) {
        final StringBuilder json = new StringBuilder("[");
        for (final String name : classes) {
            json.append("{\"condition\": \"token is \\\"").append(name).append("\\\"\", \"strategy\": \"STATIC_REPLACE\", ")
                    .append("\"staticReplacement\": \"<").append(name).append(">\"}, ");
        }
        return json.append("{\"strategy\": \"STATIC_REPLACE\", \"staticReplacement\": \"<none>\"}]").toString();
    }

    private static BinaryDocumentFilterResult filter(final Policy policy, final byte[] input) throws Exception {
        return new PdfFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", input, MimeType.APPLICATION_PDF);
    }

    // Each value's replacement when the text is filtered as plain text.
    private static Map<String, String> plainText(final Policy policy, final String text) throws Exception {
        return new PlainTextFilterService(new PhileasConfiguration(new Properties()), new DefaultContextService(),
                new InMemoryVectorService(), null).filter(policy, "context", text).getExplanation().appliedSpans()
                .stream().collect(Collectors.toMap(Span::getText, Span::getReplacement));
    }

    private static Map<String, String> replacements(final BinaryDocumentFilterResult result) {
        return result.getExplanation().appliedSpans().stream()
                .collect(Collectors.toMap(Span::getText, Span::getReplacement));
    }

    private static List<String> positions(final BinaryDocumentFilterResult result) {
        return result.getExplanation().appliedSpans().stream()
                .map(span -> span.getFilterType() + " " + span.getCharacterStart() + "-" + span.getCharacterEnd()
                        + " " + span.getText())
                .sorted().toList();
    }

    // Lines one under another, at the leading of a paragraph.
    private static byte[] column(final String... lines) throws Exception {
        final Object[][] placed = new Object[lines.length][];
        for (int i = 0; i < lines.length; i++) {
            placed[i] = new Object[]{72f, 700 - i * LEADING, lines[i]};
        }
        return document(placed);
    }

    private static byte[] document(final Object[][] lines) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            final PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (final Object[] line : lines) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), FONT_SIZE);
                    content.newLineAtOffset((float) line[0], (float) line[1]);
                    content.showText((String) line[2]);
                    content.endText();
                }
            }
            document.save(out);
        }
        return out.toByteArray();
    }

    // A PhEye service that finds nothing and records each text it is sent.
    private static HttpClient phEyeRecording(final List<String> sent) throws Exception {
        final HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.execute(any(), ArgumentMatchers.<HttpClientResponseHandler<String>>any())).thenAnswer(invocation -> {
            if (invocation.getArgument(0) instanceof HttpPost post) {
                sent.add(JsonParser.parseString(EntityUtils.toString(post.getEntity())).getAsJsonObject()
                        .get("text").getAsString());
            }
            final HttpClientResponseHandler<String> handler = invocation.getArgument(1);
            final ClassicHttpResponse response = mock(ClassicHttpResponse.class);
            when(response.getCode()).thenReturn(200);
            when(response.getEntity()).thenReturn(new StringEntity("[]"));
            return handler.handleResponse(response);
        });
        return httpClient;
    }

}
