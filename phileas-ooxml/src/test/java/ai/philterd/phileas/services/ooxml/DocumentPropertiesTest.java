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
package ai.philterd.phileas.services.ooxml;

import ai.philterd.phileas.PhileasConfiguration;
import ai.philterd.phileas.model.filtering.MimeType;
import ai.philterd.phileas.model.filtering.TextSegment;
import ai.philterd.phileas.policy.Policy;
import ai.philterd.phileas.services.context.DefaultContextService;
import ai.philterd.phileas.services.disambiguation.vector.InMemoryVectorService;
import ai.philterd.phileas.services.filters.filtering.FilterOptions;
import ai.philterd.phileas.services.filters.filtering.OoxmlFilterService;
import com.google.gson.Gson;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * {@code removeDocumentProperties} clears every text property in docProps/core.xml and docProps/app.xml that can
 * identify a person, an organization, or a location, and keeps the program's name and version, its counts and flags,
 * and a language tag. See https://github.com/philterd/phileas/issues/560.
 */
public class DocumentPropertiesTest {

    static final String CORE_NS = "http://schemas.openxmlformats.org/package/2006/metadata/core-properties";
    static final String DC = "http://purl.org/dc/elements/1.1/";
    static final String DCTERMS = "http://purl.org/dc/terms/";
    static final String APP_NS = "http://schemas.openxmlformats.org/officeDocument/2006/extended-properties";
    static final String VT = "http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes";

    // Each value names a person, an organization, or a place, so none may survive clearing.
    private static final List<String> IDENTIFYING = List.of("Quarterly notes for Jordan Example", "Patient Jordan Example",
            "jordan budget", "Oncology", "Draft for Jordan", "MRN-4471", "Final for Casey Sample", "v3 Jordan", "Jordan rev 7",
            "Jordan_Example_Letter.dotx", "https://intranet.example.com/jordan/", "Jordan Example Summary", "Jordan Sheet",
            "mailto:jordan.example@example.com", "Example Holdings", "Morgan Placeholder", "Casey Sample", "Example Client");

    private static final OoxmlFilterService SERVICE = new OoxmlFilterService(new PhileasConfiguration(new Properties()),
            new DefaultContextService(), new InMemoryVectorService(), null);

    // Every property of docProps/core.xml and docProps/app.xml that Word and Excel write, and a custom property.
    static void addEveryProperty(final TestPackage pkg, final String titleOfPart) {
        pkg.rel("/", "http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties", "/docProps/core.xml");
        pkg.part("/docProps/core.xml", "application/vnd.openxmlformats-package.core-properties+xml",
                "<cp:coreProperties xmlns:cp=\"" + CORE_NS + "\" xmlns:dc=\"" + DC + "\" xmlns:dcterms=\"" + DCTERMS + "\""
                        + " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
                        + "<dc:title>Quarterly notes for Jordan Example</dc:title><dc:subject>Patient Jordan Example</dc:subject>"
                        + "<dc:creator>Casey Sample</dc:creator><cp:keywords>jordan budget</cp:keywords>"
                        + "<dc:description>Draft for Jordan</dc:description><cp:lastModifiedBy>Casey Sample</cp:lastModifiedBy>"
                        + "<cp:revision>Jordan rev 7</cp:revision><cp:lastPrinted>2026-03-04T05:06:00Z</cp:lastPrinted>"
                        + "<dcterms:created xsi:type=\"dcterms:W3CDTF\">2026-01-02T03:04:00Z</dcterms:created>"
                        + "<dcterms:modified xsi:type=\"dcterms:W3CDTF\">2026-02-03T04:05:00Z</dcterms:modified>"
                        + "<cp:category>Oncology</cp:category><dc:identifier>MRN-4471</dc:identifier>"
                        + "<dc:language>en-US</dc:language><cp:contentStatus>Final for Casey Sample</cp:contentStatus>"
                        + "<cp:version>v3 Jordan</cp:version></cp:coreProperties>");
        pkg.rel("/", TestPackage.REL + "extended-properties", "/docProps/app.xml");
        pkg.part("/docProps/app.xml", "application/vnd.openxmlformats-officedocument.extended-properties+xml",
                "<Properties xmlns=\"" + APP_NS + "\" xmlns:vt=\"" + VT + "\">"
                        + "<Template>Jordan_Example_Letter.dotx</Template><TotalTime>42</TotalTime><Pages>1</Pages>"
                        + "<Words>12</Words><Characters>70</Characters><Application>Microsoft Office Word</Application>"
                        + "<DocSecurity>0</DocSecurity><Lines>1</Lines><Paragraphs>1</Paragraphs><ScaleCrop>false</ScaleCrop>"
                        + "<HeadingPairs><vt:vector size=\"2\" baseType=\"variant\"><vt:variant><vt:lpstr>Title</vt:lpstr></vt:variant>"
                        + "<vt:variant><vt:i4>1</vt:i4></vt:variant></vt:vector></HeadingPairs>"
                        + "<TitlesOfParts><vt:vector size=\"1\" baseType=\"lpstr\"><vt:lpstr>" + titleOfPart + "</vt:lpstr></vt:vector></TitlesOfParts>"
                        + "<Manager>Morgan Placeholder</Manager><Company>Example Holdings</Company>"
                        + "<LinksUpToDate>false</LinksUpToDate><CharactersWithSpaces>81</CharactersWithSpaces><SharedDoc>false</SharedDoc>"
                        + "<HyperlinkBase>https://intranet.example.com/jordan/</HyperlinkBase>"
                        + "<HLinks><vt:vector size=\"6\" baseType=\"variant\"><vt:variant><vt:i4>1</vt:i4></vt:variant>"
                        + "<vt:variant><vt:i4>0</vt:i4></vt:variant><vt:variant><vt:i4>0</vt:i4></vt:variant>"
                        + "<vt:variant><vt:i4>5</vt:i4></vt:variant><vt:variant><vt:lpwstr>mailto:jordan.example@example.com</vt:lpwstr></vt:variant>"
                        + "<vt:variant><vt:lpwstr></vt:lpwstr></vt:variant></vt:vector></HLinks>"
                        + "<HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0000</AppVersion></Properties>");
        pkg.rel("/", TestPackage.REL + "custom-properties", "/docProps/custom.xml");
        pkg.part("/docProps/custom.xml", "application/vnd.openxmlformats-officedocument.custom-properties+xml",
                "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/custom-properties\" xmlns:vt=\"" + VT + "\">"
                        + "<property fmtid=\"{D5CDD505-2E9C-101B-9397-08002B2CF9AE}\" pid=\"2\" name=\"Client\">"
                        + "<vt:lpwstr>Example Client</vt:lpwstr></property></Properties>");
    }

    static byte[] word() {
        final TestPackage pkg = WordDocs.docx(WordDocs.paras("Body."));
        addEveryProperty(pkg, "Jordan Example Summary");
        return pkg.toBytes();
    }

    static byte[] workbook() {
        final SpreadsheetDocs.Workbook wb = new SpreadsheetDocs.Workbook(List.<String[]>of(new String[]{"Name"}), "Sheet1");
        addEveryProperty(wb.pkg, "Jordan Sheet");
        return wb.toBytes();
    }

    private static Policy policy(final String config) {
        return new Gson().fromJson("{\"identifiers\":{\"emailAddress\":{}},\"config\":" + config + "}", Policy.class);
    }

    private static byte[] filter(final String config, final byte[] input, final MimeType type) throws Exception {
        return SERVICE.filter(policy(config), "ctx", input, type).getDocument();
    }

    private static String properties(final byte[] output) {
        final Map<String, byte[]> entries = TestPackage.entries(output);
        return new String(entries.get("docProps/core.xml"), StandardCharsets.UTF_8)
                + new String(entries.get("docProps/app.xml"), StandardCharsets.UTF_8)
                + new String(entries.getOrDefault("docProps/custom.xml", new byte[0]), StandardCharsets.UTF_8);
    }

    private static List<String> texts(final byte[] output, final String entry, final String ns, final String local) {
        return TestPackage.texts(output, entry, ns, local);
    }

    private static void assertCleared(final byte[] output) {

        final String all = properties(output);
        for (final String value : IDENTIFYING) {
            Assertions.assertFalse(all.contains(value), value + " in " + all);
        }

        // Text properties are emptied, keeping the element.
        for (final String local : List.of("title", "subject", "description", "identifier")) {
            Assertions.assertEquals(List.of(""), texts(output, "docProps/core.xml", DC, local), local);
        }
        for (final String local : List.of("keywords", "category", "contentStatus", "version", "revision")) {
            Assertions.assertEquals(List.of(""), texts(output, "docProps/core.xml", CORE_NS, local), local);
        }
        Assertions.assertEquals(List.of(""), texts(output, "docProps/app.xml", APP_NS, "Template"));
        Assertions.assertEquals(List.of(""), texts(output, "docProps/app.xml", APP_NS, "HyperlinkBase"));

        // Dates are removed, as are the vectors, TitlesOfParts and HeadingPairs together.
        Assertions.assertTrue(TestPackage.elements(output, "docProps/core.xml", DCTERMS, "created").isEmpty());
        Assertions.assertTrue(TestPackage.elements(output, "docProps/core.xml", DCTERMS, "modified").isEmpty());
        Assertions.assertTrue(TestPackage.elements(output, "docProps/core.xml", CORE_NS, "lastPrinted").isEmpty());
        for (final String local : List.of("TitlesOfParts", "HeadingPairs", "HLinks")) {
            Assertions.assertTrue(TestPackage.elements(output, "docProps/app.xml", APP_NS, local).isEmpty(), local);
        }

        // Kept: a language tag, the program, and its counts and flags.
        Assertions.assertEquals(List.of("en-US"), texts(output, "docProps/core.xml", DC, "language"));
        Assertions.assertEquals(List.of("Microsoft Office Word"), texts(output, "docProps/app.xml", APP_NS, "Application"));
        Assertions.assertEquals(List.of("16.0000"), texts(output, "docProps/app.xml", APP_NS, "AppVersion"));
        Assertions.assertEquals(List.of("12"), texts(output, "docProps/app.xml", APP_NS, "Words"));
        Assertions.assertEquals(List.of("42"), texts(output, "docProps/app.xml", APP_NS, "TotalTime"));
        Assertions.assertEquals(List.of("false"), texts(output, "docProps/app.xml", APP_NS, "ScaleCrop"));

    }

    private static void assertKept(final byte[] output) {

        // Everything but authorship is kept as it is.
        final String all = properties(output);
        for (final String value : IDENTIFYING) {
            // Authorship, and the title of the other fixture's part.
            if (!List.of("Example Holdings", "Morgan Placeholder", "Casey Sample", "Jordan Example Summary", "Jordan Sheet").contains(value)) {
                Assertions.assertTrue(all.contains(value), value + " not in " + all);
            }
        }
        Assertions.assertEquals(List.of("2026-01-02T03:04:00Z"), texts(output, "docProps/core.xml", DCTERMS, "created"));
        Assertions.assertEquals(1, TestPackage.elements(output, "docProps/app.xml", APP_NS, "HeadingPairs").size());
        Assertions.assertEquals(1, TestPackage.elements(output, "docProps/app.xml", APP_NS, "TitlesOfParts").size());

        // Authorship is cleared either way.
        Assertions.assertEquals(List.of(""), texts(output, "docProps/core.xml", DC, "creator"));
        Assertions.assertEquals(List.of(""), texts(output, "docProps/core.xml", CORE_NS, "lastModifiedBy"));
        Assertions.assertEquals(List.of(""), texts(output, "docProps/app.xml", APP_NS, "Company"));
        Assertions.assertEquals(List.of(""), texts(output, "docProps/app.xml", APP_NS, "Manager"));

    }

    @Test
    public void wordPropertiesAreClearedOrKept() throws Exception {
        assertCleared(filter("{}", word(), MimeType.APPLICATION_DOCX));
        assertCleared(filter("{\"word\":{\"removeDocumentProperties\":true}}", word(), MimeType.APPLICATION_DOCX));
        assertKept(filter("{\"word\":{\"removeDocumentProperties\":false}}", word(), MimeType.APPLICATION_DOCX));
    }

    @Test
    public void excelPropertiesAreClearedOrKept() throws Exception {
        assertCleared(filter("{}", workbook(), MimeType.APPLICATION_XLSX));
        assertKept(filter("{\"excel\":{\"removeDocumentProperties\":false}}", workbook(), MimeType.APPLICATION_XLSX));
    }

    @Test
    public void embeddedDocumentsFollowTheirSetting() throws Exception {

        final byte[] docx = filter("{}", OoxmlTestFixtures.docxWithEmbeddedXlsx("Body.", workbook()), MimeType.APPLICATION_DOCX);
        final byte[] embeddedWorkbook = TestPackage.entries(docx).entrySet().stream()
                .filter(e -> e.getKey().endsWith(".xlsx")).map(Map.Entry::getValue).findFirst().orElseThrow();
        assertCleared(embeddedWorkbook);

        final byte[] xlsx = filter("{}", SpreadsheetDocs.createXlsxWithEmbeddedPackage(List.<String[]>of(new String[]{"Name"}),
                word(), TestPackage.CT_DOCX), MimeType.APPLICATION_XLSX);
        assertCleared(TestPackage.entries(xlsx).get("xl/embeddings/package1.docx"));

    }

    @Test
    public void aLanguageTagOrANumberIsKeptAndAnyOtherValueCleared() throws Exception {

        final TestPackage pkg = WordDocs.docx(WordDocs.paras("Body."));
        pkg.rel("/", "http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties", "/docProps/core.xml");
        pkg.part("/docProps/core.xml", "application/vnd.openxmlformats-package.core-properties+xml",
                "<cp:coreProperties xmlns:cp=\"" + CORE_NS + "\" xmlns:dc=\"" + DC + "\">"
                        + "<dc:language>Jordan's language</dc:language><cp:revision>12</cp:revision><cp:version>1.0</cp:version>"
                        + "</cp:coreProperties>");
        pkg.rel("/", TestPackage.REL + "extended-properties", "/docProps/app.xml");
        pkg.part("/docProps/app.xml", "application/vnd.openxmlformats-officedocument.extended-properties+xml",
                "<Properties xmlns=\"" + APP_NS + "\"><Words>Jordan</Words><Pages>2</Pages></Properties>");

        final byte[] output = filter("{}", pkg.toBytes(), MimeType.APPLICATION_DOCX);

        Assertions.assertEquals(List.of(""), texts(output, "docProps/core.xml", DC, "language"));
        // A number in revision or version is kept.
        Assertions.assertEquals(List.of("12"), texts(output, "docProps/core.xml", CORE_NS, "revision"));
        Assertions.assertEquals(List.of("1.0"), texts(output, "docProps/core.xml", CORE_NS, "version"));
        Assertions.assertEquals(List.of(""), texts(output, "docProps/app.xml", APP_NS, "Words"));
        Assertions.assertEquals(List.of("2"), texts(output, "docProps/app.xml", APP_NS, "Pages"));

    }

    @Test
    public void onlyARealLanguageTagIsKept() throws Exception {

        for (final String kept : List.of("en-US", "en", "fr-CA", "zh-Hans-CN", "es-419", "deu")) {
            Assertions.assertEquals(List.of(kept), texts(filter("{}", withLanguage(kept), MimeType.APPLICATION_DOCX),
                    "docProps/core.xml", DC, "language"), kept);
        }
        // A name can have the shape of a tag.
        for (final String cleared : List.of("Jordan", "Casey", "Smith-Jones", "Kim-Lee", "xx-YY")) {
            Assertions.assertEquals(List.of(""), texts(filter("{}", withLanguage(cleared), MimeType.APPLICATION_DOCX),
                    "docProps/core.xml", DC, "language"), cleared);
        }

    }

    @Test
    public void onlyAShortNumberIsKeptAsARevisionOrVersion() throws Exception {

        for (final String kept : List.of("2", "12345", "1.0", "16.0.1")) {
            Assertions.assertEquals(List.of(kept), texts(filter("{}", withCore("<cp:revision>" + kept + "</cp:revision>"),
                    MimeType.APPLICATION_DOCX), "docProps/core.xml", CORE_NS, "revision"), kept);
        }
        // A long run of digits can be an identifier, such as an SSN or a record number.
        for (final String cleared : List.of("123456789", "4471882", "1.123456", "v2")) {
            Assertions.assertEquals(List.of(""), texts(filter("{}", withCore("<cp:version>" + cleared + "</cp:version>"),
                    MimeType.APPLICATION_DOCX), "docProps/core.xml", CORE_NS, "version"), cleared);
        }

    }

    private static byte[] withLanguage(final String language) {
        return withCore("<dc:language>" + language + "</dc:language>");
    }

    private static byte[] withCore(final String properties) {
        final TestPackage pkg = WordDocs.docx(WordDocs.paras("Body."));
        pkg.rel("/", "http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties", "/docProps/core.xml");
        pkg.part("/docProps/core.xml", "application/vnd.openxmlformats-package.core-properties+xml",
                "<cp:coreProperties xmlns:cp=\"" + CORE_NS + "\" xmlns:dc=\"" + DC + "\">" + properties + "</cp:coreProperties>");
        return pkg.toBytes();
    }

    @Test
    public void theMetadataSegmentFollowsTheSameList() throws Exception {

        final FilterOptions text = FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT).withTextMetadata(true);

        // Cleared by default, so not scanned.
        final TextSegment cleared = SERVICE.filter(policy("{}"), new DefaultContextService(), new InMemoryVectorService(), "ctx",
                word(), MimeType.APPLICATION_DOCX, text).getText().getSegments().stream()
                .filter(s -> s.getLabel().equals("metadata")).findFirst().orElseThrow();
        Assertions.assertEquals(TextSegment.Status.NOT_SCANNED, cleared.getStatus());

        // Kept: every property clearing would clear, redacted, and none that it keeps or that is authorship.
        final String kept = SERVICE.filter(policy("{\"word\":{\"removeDocumentProperties\":false}}"), new DefaultContextService(),
                new InMemoryVectorService(), "ctx", word(), MimeType.APPLICATION_DOCX, text).getText().getSegments().stream()
                .filter(s -> s.getLabel().equals("metadata")).findFirst().orElseThrow().getText();
        Assertions.assertEquals(String.join("\n",
                "title: Quarterly notes for Jordan Example",
                "subject: Patient Jordan Example",
                "keywords: jordan budget",
                "category: Oncology",
                "description: Draft for Jordan",
                "revision: Jordan rev 7",
                "lastPrinted: 2026-03-04T05:06:00Z",
                "created: 2026-01-02T03:04:00Z",
                "modified: 2026-02-03T04:05:00Z",
                "identifier: MRN-4471",
                "contentStatus: Final for Casey Sample",
                "version: v3 Jordan",
                "Template: Jordan_Example_Letter.dotx",
                "HeadingPairs: Title",
                "TitlesOfParts: Jordan Example Summary",
                "HyperlinkBase: https://intranet.example.com/jordan/",
                "HLinks: mailto:{{{REDACTED-email-address}}}",
                "Client: Example Client"), kept);

        // The same for a workbook, whose TitlesOfParts holds its sheet names.
        final String workbook = SERVICE.filter(policy("{\"excel\":{\"removeDocumentProperties\":false}}"), new DefaultContextService(),
                new InMemoryVectorService(), "ctx", workbook(), MimeType.APPLICATION_XLSX, text).getText().getSegments().stream()
                .filter(s -> s.getLabel().equals("metadata")).findFirst().orElseThrow().getText();
        Assertions.assertTrue(workbook.contains("\nTitlesOfParts: Jordan Sheet\n"), workbook);
        Assertions.assertTrue(workbook.contains("\nidentifier: MRN-4471\n"), workbook);
        for (final String authorship : List.of("creator:", "lastModifiedBy:", "Company:", "Manager:")) {
            Assertions.assertFalse(workbook.contains(authorship), workbook);
        }

    }

}
