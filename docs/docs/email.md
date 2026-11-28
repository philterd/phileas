# Email Redaction

The `phileas-email` module redacts email messages with a policy: MIME messages (`.eml`, `message/rfc822`) and Outlook messages (`.msg`, `application/vnd.ms-outlook`). Both are written out as `.eml`. An Outlook message cannot be written back in its own format, so it is converted.

Detection is the same as for text, using the policy's filters, strategies, and context. Like all detection, it is probabilistic and depends on the policy; validate the output against your own messages.

## Adding the module

`phileas-email` is not included in `phileas`. Add it alongside `phileas` or `phileas-core`, with the same version:

```xml
<dependency>
    <groupId>ai.philterd</groupId>
    <artifactId>phileas-email</artifactId>
    <version>4.6.0</version>
</dependency>
```

It brings in `phileas-pdf`, `phileas-ooxml`, and `phileas-rtf`, which redact attachments, Jakarta Mail (Eclipse Angus) for MIME, and Apache POI's HSMF for Outlook messages.

## Redacting a message

`EmailFilterService` takes the message's bytes and returns the redacted `.eml`:

```java
final PhileasConfiguration configuration = new PhileasConfiguration(new Properties());
final EmailFilterService service = new EmailFilterService(configuration,
        new DefaultContextService(), new InMemoryVectorService(), null);

final Policy policy = new Gson().fromJson("{\"identifiers\":{\"emailAddress\":{},\"ssn\":{}}}", Policy.class);

final byte[] input = Files.readAllBytes(Path.of("message.msg"));
final BinaryDocumentFilterResult result = service.filter(policy, "my-context", input, MimeType.MESSAGE_RFC822);

Files.write(Path.of("redacted.eml"), result.getDocument());
```

The input format is read from the message itself: an Outlook message is recognized by its file signature, and anything else is read as MIME. The output MIME type may be `null` or `MimeType.MESSAGE_RFC822`. Input that is not an email message, because it has no standard message header (such as `From`, `Subject`, `Date`, or `Content-Type`) or has a line in its header block that is not a header, is rejected with an `IllegalArgumentException`, as is a message whose parts and nested messages are more than 100 levels deep.

As with the other services, `EmailFilterService` can be created without context and vector services and given them on each call, with `filter(policy, contextService, vectorService, context, input, outputMimeType)`.

### What is redacted

The policy's identifiers always redact:

* the `Subject`, `From`, `To`, `Cc`, `Thread-Topic` (Outlook's copy of the subject), `Keywords`, and `Comments` headers, and
* every text body part. Plain text is redacted as text. HTML is redacted as markup, so values in attributes such as `mailto:` links are covered, and also by its visible text, so a value split by tags or written with character references (`pat&#64;example.com`) is found. A value inside a `cid:` reference is left alone, since it names a part of the message.

Delivery status notifications (`message/delivery-status` and similar parts) are redacted as text. A message nested in another (`message/rfc822`), such as a forwarded message, is processed the same way, recursively, with the same settings.

Other headers are kept as they are unless the policy's `config.email` removes them. A header value encoded as an RFC 2047 encoded word is decoded before it is redacted.

### Outlook messages

From an Outlook message, the subject, sender, recipients (To, Cc, and Bcc), sent date, bodies, and attachments are carried over, and an attached Outlook message becomes a nested message. A message whose only body is RTF has its visible text read with [`RtfTextExtractor`](rtf.md#reading-text), so it is redacted, as plain text, rather than dropped; an RTF body that is malformed is refused with an `RtfFormatException`. An Outlook message's stored transport headers (`Received` and the like) are not carried over.

### Signed and encrypted messages

A signed message (S/MIME or PGP, `multipart/signed`) is redacted and its signature part is dropped, since redacting the message invalidates the signature. The dropped signature is reported.

An encrypted message (`application/pkcs7-mime`, `multipart/encrypted`, or a body holding a PGP message) cannot be read, so it is refused with an `EncryptedEmailException` and nothing is written. This applies to a nested message too. An opaque S/MIME signed message (`application/pkcs7-mime` with `smime-type=signed-data`) is refused the same way, since its content is inside the signature.

### Spans

A span's `characterStart` and `characterEnd` are offsets within its field, and `paragraphNumber` is the field's number. Fields are numbered in this order: each message's `Subject`, `From`, `To`, `Cc`, `Thread-Topic`, `Keywords`, and `Comments` headers (each only if present), then its text body parts and the filenames of the parts it removes or redacts, in document order, with a nested message's fields where the message is. Offsets in an HTML body are into its markup.

Spans in redacted attachments are not part of the message's explanation.

### Applying spans

`apply(policy, input, spans, outputMimeType)` applies a list of spans, for example ones a reviewer accepted or added, by their field number and offsets. Headers, attachments, and inline images are handled by the policy's `config.email`, and the attachments `attachments: redact` redacts are redacted with the policy.

## Email settings in the policy

The policy's `config.email` decides what happens beyond the text. These are the defaults, so a policy without `config.email` removes attachments and inline images:

```json
{
   "config": {
      "email": {
         "headers": {
            "removeTechnical": true,
            "removeIdentity": true,
            "removeDate": false,
            "removeSubject": false
         },
         "attachments": "remove",
         "inlineImages": "remove"
      }
   }
}
```

| Setting | Default | Effect |
|---|---|---|
| `headers.removeTechnical` | `true` | Removes `Received`, `Return-Path`, `Message-ID`, `User-Agent`, `X-Mailer`, `X-MimeOLE`, `DKIM-Signature`, `Authentication-Results`, `Received-SPF`, `Autocrypt`, and every header beginning `X-` or `ARC-`. |
| `headers.removeIdentity` | `true` | Removes `Bcc`, `Reply-To`, `Sender`, `Delivered-To`, `Disposition-Notification-To`, `Return-Receipt-To`, and every header beginning `Resent-`. |
| `headers.removeDate` | `false` | Removes the `Date` header, whatever its format, without relying on a date identifier. |
| `headers.removeSubject` | `false` | Removes the `Subject` and `Thread-Topic` headers instead of redacting them. |
| `attachments` | `remove` | `remove` deletes attachments, including their filenames, and reports them. `keep` leaves them as they are, uninspected and unredacted, and reports them. `redact` redacts each PDF, Word (`.docx`), Excel (`.xlsx`), RTF, CSV, and plain-text attachment with the same policy, and removes and reports any other attachment and any that cannot be redacted. |
| `inlineImages` | `remove` | `remove` deletes images embedded in the body, points each `cid:` reference to them at `about:blank`, and reports them. `keep` leaves them as they are, uninspected, and reports them. Independent of `attachments`. |

Header names match without regard to case. A removed header is removed entirely, in the message and in every nested message, and is not scanned. A message without a `Date` or `Message-ID` is written without one; none is generated.

Under `attachments: remove`, a forwarded message attached as a file is removed too. Under `keep` and `redact`, it is redacted as a nested message, and its filename is redacted. An attachment's type is recognized by its media type or filename extension, or, for `application/octet-stream` without an extension, by its content:

| Type | Recognized by | Redacted as |
|---|---|---|
| PDF | `application/pdf`, `.pdf`, or content starting with `%PDF-` | By `PdfFilterService`, with the policy's `config.pdf`, so a page with a redaction is flattened to an image. |
| Word, Excel | Their media types, `.docx` or `.xlsx`, or their content | By `OoxmlFilterService`, with `config.word` and `config.excel` and the policy's column rules. |
| RTF | `application/rtf` or `text/rtf`, `.rtf`, or content starting with `{\rtf` | By `RtfFilterService`, with `config.word`. |
| CSV | `text/csv` or `.csv` | By `CsvFilterService`, field by field, with `config.csv` (`delimiter`, `quote`) and the policy's column rules. |
| Plain text | `text/plain` on an attachment (a part with an attachment disposition or a filename), or `application/octet-stream` with a `.txt` filename | By `PlainTextFilterService`. A plain-text body part is redacted as body text, as before. |

A CSV attachment is read and written in the `charset` its part declares, or, without one, in `config.csv`'s `encoding`. A plain-text attachment is read and written in its declared `charset`, or UTF-8. A redacted attachment keeps its media type and its filename, redacted. A CSV or plain-text part that declared no `charset` is labeled with the one it was written in, and a `text/rtf` part with `ISO-8859-1`, since RTF is written a byte per character; otherwise mail would label it UTF-8. An attachment its service refuses, such as a malformed RTF document, a CSV document over a [limit](csv.md#limits), or text not valid in its character set, is removed and reported as `redactionFailed`, never kept unredacted. Older binary formats such as `.doc` and `.xls`, images, and archives are removed and reported as `unsupportedType`. A redacted Excel or CSV attachment's [column rule warnings](word_and_excel.md#unmatched-column-rules), such as a rule whose header matches no column, are returned by the message's `getWarnings()`, marked as embedded.

A `config.email` that is not an object, has an unknown key, has a header setting that is not `true` or `false`, or has an `attachments` or `inlineImages` value outside its list is refused when the policy is loaded. Values are case-sensitive. In PhiSQL:

```
CONFIGURE EMAIL (
  headers = (removeTechnical = TRUE, removeIdentity = TRUE, removeDate = TRUE, removeSubject = TRUE),
  attachments = 'redact',
  inlineImages = 'remove'
);
```

## The email report

`BinaryDocumentFilterResult.getEmail()` returns an `EmailReport` for an email message (and `null` for other documents), so a caller can warn about content that was not checked:

* `getUninspectedAttachments()`: attachments kept under `attachments: keep`.
* `getUninspectedInlineImages()`: inline images kept under `inlineImages: keep`.
* `getRemovedAttachments()`: attachments removed, each with a reason: `policy` for every attachment under `attachments: remove`, including a forwarded message attached as a file; under `attachments: redact`, `unsupportedType`, or `redactionFailed` for a supported type that could not be read, such as a damaged file.
* `getRemovedInlineImages()`: inline images removed under `inlineImages: remove`.
* `getDroppedSignatures()`: signature parts dropped from signed messages.

Each entry has the part's `fileName` (or `null`), redacted with the policy for a part that was removed or redacted, and as it is for one kept uninspected, `contentType`, and `messageNumber`: 0 for the message itself, otherwise the nested message's number, counting from 1 in document order. When serialized to JSON, the report is `email`.

## Leftover check

The policy's [leftover check](filter_policies/filter_policies.md#leftover-check) covers the redacted fields and the redacted attachments, as part of the message's own result:

* A finding in a field has the field's number as `paragraphNumber` and offsets into the redacted field.
* A finding in a redacted attachment has the attachment's redacted filename as `attachment` (`getAttachment()`), with its position as for a document of its type.
* A redacted attachment whose output has no readable text, such as a PDF whose pages were all flattened to images, or whose check failed, is listed in `uncheckedAttachments` (`getUncheckedAttachments()`). Nothing in it was checked.

Attachments and inline images that were kept are not checked; the email report lists them.

## Redacted text output

`EmailFilterService` can return the message's redacted plain text in place of the redacted message. Ask for it with
`FilterOptions.defaults().withOutput(FilterOptions.Output.TEXT)`; `getText()` then returns the text as labeled
segments and `getDocument()` returns `null`. A call returns either the text or the document, not both, and the output
`MimeType` is not checked. The text comes from the same walk and the same detection the document redaction uses, so
each value has the replacement the document would have, and it is not included when the result is serialized to JSON.
The segments and their statuses (`TEXT`, `NO_TEXT`, `NOT_SCANNED`) are described under
[PDF redacted text output](filter_policies/pdf.md#redacted-text-output). The policy's
[leftover check](filter_policies/filter_policies.md#leftover-check) scans each segment's text, leaving out values the
redaction inserted, and each finding's `segment` is the label of its segment, with offsets into that segment's text.

| Label | Content |
|---|---|
| `headers` | The headers that are redacted and kept (`Subject`, `From`, `To`, `Cc`, `Thread-Topic`, `Keywords`, and `Comments`), one `Name: value` line each. A header the policy removes is not included, and other headers, which are not scanned, are not included either. Always present. |
| `body` | The text bodies. An HTML body that is one choice of a `multipart/alternative` with a plain text body is not included, since the two hold the same content; any other HTML body is its visible text, with a line break at each block element and without scripts and styles. Always present. |
| `attached message N / headers`, `attached message N / body` | The same, for the Nth message attached to the message. |
| `attachment: <name> / <segment>` | Each attachment `attachments: redact` redacts, as its service returns its text, such as `attachment: report.pdf / page 1` or `attachment: people.csv / rows`. A plain-text attachment is one segment, `attachment: <name> / text`. |

Attachments that are kept are not scanned and are not included, and an attachment that is removed is not included;
`getEmail()` reports both as for the document. Each redacted attachment is redacted once, to text. The leftover check
scans the message's own segments and takes each attachment's check of its own text, with `attachment` set on its
findings; an attachment whose check was not performed is listed in `uncheckedAttachments`. `withTextMetadata(true)` is passed to the attachments; a message has no metadata segment of its own.
