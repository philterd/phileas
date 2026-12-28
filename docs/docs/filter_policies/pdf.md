# PDF Redaction Configuration

PDF redaction can be configured through the `config.pdf` path of a policy.

The available options are:

| Key                        | Type      | Default     | Description                                                                                                                       |
|----------------------------|-----------|-------------|-----------------------------------------------------------------------------------------------------------------------------------|
| `redactionColor`           | `string`  | `black`     | The color of the redaction boxes drawn over the PII. A named color (`black`, `white`, `red`, `orange`, `yellow`, `green`, `blue`, `gray`) or a 6-digit hex value such as `#ff8800`. A [filter strategy](#per-strategy-redaction-color) can override it |
| `showReplacement`          | `boolean` | `false`     | If `true` then the output of the filter's strategy will be output on the redaction box in the PDF. On a box over text turned by its text matrix, such as a label running up the side of a page, it runs the way that text does |
| `replacementFont`          | `string`  | `helvetica` | The font to use for the replacement output. Available options are `helvetica`, `times`, and `courier`                             |
| `replacementMaxFontSize`   | `float`   | `12`        | The maximum font size for the replacement text. Best efforts will be made to fit the replacement text within the redaction box    |
| `replacementFontColor`     | `string`  | `white`     | The font color for the replacement. Takes the same values as `redactionColor`                                                     |
| `dpi`                      | `int`     | `150`       | The resolution, in dots per inch, of the image a redacted page is rendered to. It sets the image's detail and the output's file size, not the page size: a redacted page has the same size as the input page (its CropBox, turned by any page rotation). Must be greater than zero. A page that would render to more pixels than the `pdf.max.pixels.per.page` [setting](../settings.md#advanced-settings) allows is refused |
| `compressionQuality`       | `float`   | `1`         | Sets the compression quality to a value between 0 and 1. See javax.imageio.ImageWriteParam for more details                       |
| `preserveUnredactedPages`  | `boolean` | `false`     | If `true`, a page with nothing redacted on it (no redacted value and no bounding box) is copied to the output with its text and annotations. Every other page is rasterized. See [annotations and form fields](#annotations-and-form-fields) for what a copied page keeps |
| `scale`                    | `float`   | `0.25`      | Deprecated and ignored. A policy that sets it still loads. Before version 4.5.0 it multiplied a redacted page's size, so the default of `0.25` produced pages a quarter of the input's width and height |

### An Example PDF Configuration Policy

The following is an example policy setting the PDF redaction options.

```
{
   "identifiers": {
      "emailAddress": {
         "emailAddressFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   },
   "config": {
     "pdf": {
        "redactionColor": "red",
        "showReplacement": true,
        "replacementFontColor": "yellow"
     }
   }
}
```

### Per-Strategy Redaction Color

A filter strategy can set its own `color`, which applies to the boxes drawn over the spans that strategy redacts and
overrides `config.pdf.redactionColor` for them. It takes the same values as `redactionColor`, and has no effect on text
redaction.

```
{
   "identifiers": {
      "ssn": {
         "ssnFilterStrategies": [
            {
               "strategy": "REDACT",
               "color": "red"
            }
         ]
      },
      "date": {
         "dateFilterStrategies": [
            {
               "strategy": "REDACT",
               "color": "#ff8800"
            }
         ]
      }
   },
   "config": {
      "pdf": {
         "redactionColor": "gray"
      }
   }
}
```

Here SSN boxes are red, date boxes are orange, and every other filter uses the policy-wide gray. The color for a box is
the strategy's `color` when it sets one, then `config.pdf.redactionColor`, then black. A value that is neither a known
name nor a 6-digit hex string renders black.

## How a PDF's Text Is Read

Phileas reads each page's text one line at a time, and the filters look at each line on its own. Words a PDF places
separately on one line, as many PDF writers do instead of writing space characters, are joined with a space, so a value
that contains spaces, such as `123 45 6789` or `March 15, 2026`, is detected and redacted across all of its words.
Text more than 1.5 em apart on one line, as in separate columns or table cells, is read as separate lines.

A value printed over a blank line of underscores, or over space characters, as on a filled-in form that has been printed
or flattened, is read without them. The underscores on either side of the value are read as spaces. Underscores and
spaces that are part of the value, as in `jane_roe@example.com`, are kept. Blank lines made of other characters, such as
periods, are not taken out, and a value printed over one may not be detected.

Each line is also filtered together with the line below it in the same column, so a value that wraps onto the next
line, such as a date, a name, or an SSN broken after a hyphen, is detected and redacted on both lines. A line is not
joined to a line beside it in another column, to a blank line, or to a line more than two ems below it, as across a
paragraph break. A value that runs over more than two lines is not detected whole. The street address filter matches
an address on one line only, so a street address that wraps onto the next line is not detected. Because most lines are
filtered twice, a `pheyes` filter makes about twice as many requests for a PDF as for the same text on its own.

A value's class, which conditions such as `token is "organizational"` and `token is "birthdate"` test, is decided from
the words around it in its column on its page, by the same rules and within the same window as in plain text, whichever
line they are on. The column continues across blank lines and paragraph breaks, which are read as a blank line, but not
into another column or onto another page. A cue word on the line above an address or a date counts, a zip code takes the
class of a street address on the line above it, and a
[decision model](filters/common_filters/street-address.md#asking-a-decision-model) is sent the text around an address
across those lines and paragraphs and asked about it once. Values are still found line by line, so this changes neither
the values found nor the requests a `pheyes` filter makes.

## Annotations and Form Fields

What a page's annotations and form fields draw, such as the value in a filled-in field or a text box added to the page,
is read as part of the page's text and redacted like the rest of it. A value split over several fields on one line, such
as an SSN with a field for each group of digits, is detected when the fields are close enough to be read as one line.

What they store is also filtered, whether or not it is drawn:

* A form field's value, including a value a field hides or has not drawn yet.
* An annotation's contents, rich text, subject, and author, such as a sticky note's text.

When a value is found only in what an annotation or a field stores, the redaction box covers all of it, since where the
value is drawn is not known. The span has the page's number, and is reported once when the value is found both where it is
drawn and where it is stored. A value in a form field that is on no page is reported on the first page, and no page is
then copied by `preserveUnredactedPages`.

These are not filtered: the address a link goes to, a field's name, tooltip, and default value, and attached files. A
rasterized page has none of them. A page copied by `preserveUnredactedPages` keeps those its annotations have, so leave
that option off for documents where they can hold sensitive information.

Links from a copied page to another page of the document go to the same page of the output. A copied page's form fields
keep their appearance and can no longer be filled in.

## Different Policies for Different Pages

A PDF that bundles different documents, such as a cover letter followed by medical records, can be redacted with a
policy per page set in one call. Pass a `PdfPagePolicies` to `PdfFilterService.filter`. The policy passed to `filter` is
the default: it applies to every page not assigned a policy, so every page is redacted under some policy.

```java
final Policy defaultPolicy = Policy.fromJson(defaultPolicyJson);
final Policy recordsPolicy = Policy.fromJson(recordsPolicyJson);
final Policy exhibitsPolicy = Policy.fromJson(exhibitsPolicyJson);

final PdfPagePolicies pagePolicies = new PdfPagePolicies()
        .assign("2-5,8", recordsPolicy, "records")
        .assign("12-", exhibitsPolicy, "exhibits");

final BinaryDocumentFilterResult result = pdfFilterService.filter(defaultPolicy, context, body,
        MimeType.APPLICATION_PDF, pagePolicies);
```

Page sets number pages from 1 and accept single pages (`3`), ranges (`2-5`), lists (`1,2,5`), mixes (`2-5,8`), and
open-ended ranges (`12-`, page 12 to the end). `assign(pages, policy)` without a label uses the page set as the label.

* **Filters.** Each page's text is filtered with the filters, strategies, and post-filters of its policy.
* **Bounding boxes.** A policy's `graphical.boundingBoxes` are drawn only on pages assigned to that policy. The
  default policy's boxes are drawn only on unassigned pages.
* **Context.** One context and one context service are used for the whole document. Where two policies both use a
  `CONTEXT` replacement scope, a value gets the same replacement on pages under either policy.
* **Rendering.** `config.pdf` settings (`dpi`, `compressionQuality`, `preserveUnredactedPages`, `redactionColor`, and
  the replacement text settings) come from the default policy, so the output is rendered one way. A strategy's own
  `color` still applies.
* **Spans.** Each span's `pageAssignment` is the label of the assignment whose policy found it, or `default` for an
  unassigned page. Spans' page numbers refer to the original document. Without `PdfPagePolicies`, `pageAssignment` is
  `null`.
* **Validation.** A malformed page set, a page set that overlaps one already assigned, and a label that is blank,
  already used, or `default` are rejected by `assign` with an `IllegalArgumentException`. An assigned page beyond the
  document's last page is rejected by `filter`, before anything is redacted, with an `IllegalArgumentException`
  naming the pages.

`PdfFilterService.apply(policy, input, spans, outputMimeType, pagePolicies)` applies reviewed spans and draws each
policy's bounding boxes on its pages in the same way.

## Redacted Text Output

`PdfFilterService` can return a PDF's redacted plain text in place of the redacted PDF, for pipelines that need text,
such as preparing documents for AI training or a search index. Ask for it with `FilterOptions`:

```java
final FilterOptions options = FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT);

final BinaryDocumentFilterResult result = pdfFilterService.filter(policy, contextService, vectorService, context,
        body, MimeType.APPLICATION_PDF, options);

for (final TextSegment segment : result.getText().getSegments()) {
    System.out.println(segment.getLabel() + ": " + segment.getText());
}
```

A call returns either the text or the document, not both. With text output, `getDocument()` returns `null`, the
output `MimeType` is ignored, and no page is rendered, so the call skips the cost of rendering pages to images. The
redacted document stays the default. Like the document, the text is not included when the result is serialized to
JSON.

The text includes what annotations and form fields draw on the page, but not text they only store, such as a sticky
note's. It comes from the same lines and the same detection the document redaction uses, so it is the text Phileas
checked. A redacted page's text cannot be read back from a redacted PDF, since the page is rendered to an image.

`getText()` returns a `RedactedText` holding one `TextSegment` per page, in page order, labeled `page 1`, `page 2`, and
so on. A page's lines are joined with a line break (`\n`); words a PDF places separately on one line are joined with a
space. Each detected value is replaced with its strategy's replacement, as in text redaction (`{{{REDACTED-ssn}}}`
with the default `REDACT` strategy). `config.pdf` settings such as `showReplacement` apply only to the document.
`RedactedText.join(separator)` joins the segments that have text.

Each segment has a status (`getStatus()`):

* `TEXT`: the page's redacted text.
* `NO_TEXT`: the page has no extractable text, such as a scanned page. Its text is empty, and its label is listed by
  `RedactedText.getSegmentsWithoutText()`, so it can be treated as unprocessed. OCR is not performed.
* `NOT_SCANNED`: the page's policy has no filters, such as a [page policy](#different-policies-for-different-pages)
  with only bounding boxes. Its text is left out rather than returned unredacted.

Text under a policy's `graphical.boundingBoxes` is left out of its page's text. A character counts as covered when its
glyph touches a box, measured in the page's user space whatever its crop box and however the text is turned, and when a line's characters are not its
glyphs' characters in order, as for right-to-left text or a ligature, the whole line is left out if any glyph is covered. A replacement that overlaps a box is kept, since it holds nothing from the document. A
page whose text is all under boxes has status `TEXT` with empty text, since it had text to read.

### Metadata

The document information dictionary's text entries (such as `Author`, `Title`, `Subject`, `Keywords`, `Creator`,
`Producer`, `CreationDate`, `ModDate`, and custom entries) are left out of the text by default. `withTextMetadata(true)` adds them as a last segment labeled `metadata`,
one `key: value` line per entry, redacted with the policy passed to `filter`. Its status is `NO_TEXT` when the
document has none, and `NOT_SCANNED` when that policy has no filters. XMP metadata is not included. The metadata's
spans are not in the result's explanation, since they are not on a page.

```java
final FilterOptions options = FilterOptions.defaults()
        .withOutput(FilterOptions.Output.TEXT)
        .withTextMetadata(true);
```

### Leftover Check

With text output, the policy's [leftover check](filter_policies.md#leftover-check) scans the returned text rather than
a redacted document: each page's text whole, with the check built from that page's policy, and the metadata segment
with the policy passed to `filter`. Values the redaction inserted are not reported. Each finding's `segment` is the
label of the segment it is in, and its offsets are into that segment's text; `pageNumber` (from 0) and `lineNumber`
are set for a page. Text output with no text in any segment is reported as not performed (`unreadableOutput`).

Text output is also supported for [Word and Excel](../word_and_excel.md#redacted-text-output),
[RTF](../rtf.md#redacted-text-output), [email](../email.md#redacted-text-output), and
[CSV](../csv.md#redacted-text-output) documents.
