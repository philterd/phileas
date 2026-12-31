# Phileas Release Notes

Notable changes to Phileas, most recent first.

Full changelogs for each release are available in the [GitHub releases](https://github.com/philterd/phileas/releases). Issues whose identifiers start with `PHL-` were previously tracked in Jira before the project's issues were managed in GitHub.

## Version 4.7.0 - Not yet released

### Breaking changes

* `token is "birthdate"`, `"deathdate"`, and `"birthdate or deathdate"`, and the same with `is not`, are refused when the policy is loaded on any filter other than `date`. Before, other filters accepted them. (issue #395)
* `config.analysis.identification` is removed, along with `Analysis.isIdentification()` and `Analysis.setIdentification()`. It never had an effect, so no output changes. Redaction policy schema `1.5.0` no longer has it, so `PolicySchema.validate` returns `false` for a policy that still sets it. Phileas itself ignores the key, so such a policy still loads. Earlier versions write `"identification": true` when a `Policy` object is converted to JSON, so a policy saved that way has the key even if you did not set it. Remove it from your policies. (issue #377)
* `Policy.fromPhiSQL(...)` checks the compiled policy against the redaction policy schema and throws a `PolicyCompilationException`, with each error's location, when it does not match. Before, a setting the schema does not define was dropped with no error, so the policy did not do what the PhiSQL said. The compiler does not check every name, so PhiSQL such as `REDACT SSN WITH MASK OPTIONS (bogus = 1);` and `CONFIGURE ANALYSIS (identification = FALSE);` loaded before and is now refused. Correct or remove the setting. A value only Phileas refuses, such as an unknown `csv` encoding, is now a `PolicyCompilationException` too, instead of Gson's `JsonParseException`. (issue #573)

### Changes to detection and output

These change the output of existing policies.

* **Changes detection for existing policies.** Without `fuzzy`, custom `dictionaries` and the `firstName`, `surname`, `city`, `county`, `state`, and `hospital` filters find a term that punctuation joins to other text with no space between, and redact only the term. Before, with the custom dictionary term `Redwood`, `codename:Redwood` was left in the output, and now it is `codename:{{{REDACTED-custom-dictionary}}}`. So are `Redwood/Lee`, `Redwood-Lee`, `Redwood,Lee`, and `memo.Redwood`, and a term in a web address, as in `example.com/redwood`. A policy's own `terms` on the name and location filters are treated the same way. The bundled lists match only beside a colon, comma, semicolon, or slash, as in `Name:John`, `Name:John's`, and `John,Smith,01/02/1980`, and not in a web address, file path, or date, so `Mary-John`, `example.com/john`, and `12/May/2026` are unchanged. A term inside a longer word, such as `Tom` in `Tomlinson` or `Tom_2`, is still not found. Results with `fuzzy` on are unchanged. (issue #715)
* The PDF filter redacts text in form fields and annotations. Before, it did not read them: a form field with the value `Patient SSN 123-45-6789` was left readable in the output and no span was reported, and so was the same text in a text box or, with `preserveUnredactedPages`, a sticky note. Now the value is reported with its page and covered, and its page is rasterized. Text output includes what fields and annotations draw, redacted. Bounding boxes and redaction boxes are drawn over annotations; before, an annotation was drawn over the box. A document with fields or annotations can have more spans than before. (issue #710)
* With `preserveUnredactedPages`, a copied page no longer brings other pages into the output file. Before, a copied page with an annotation, such as a link or a note, could add the original of a redacted page to the file, with its text. The text was on no page, but could be read from the file. If you used this option on documents with links, notes, or form fields, redact them again. A copied page's links go to the same pages of the output, and its form fields keep their appearance but can no longer be filled in. (issue #711)
* In a PDF, a value printed over a blank line of underscores, or over space characters, is read without them, so it can be detected and redacted. This is how many forms look once filled in and flattened or printed. Before, the two were mixed: `jane.roe@example.com` over a line of underscores was read as `_ja_n_e_._ro_e_@__e_x_a_m__p_le_._co_m__`, so it was not found and was left in the output. The underscores beside a value are read as spaces. Text output changes in the same way. Redact such PDFs again if you relied on the output. (issue #691)
* With `requireHttpWwwPrefix` set to `false`, the URL filter gives a URL with a scheme or `www.` a confidence of `0.8`, as it does with the option on. Before, it gave every domain-name URL `0.1`, so with the condition `confidence > 0.5`, `https://www.example.com/path` was left in the output, and now it is redacted. A condition for low confidences, such as `confidence < 0.5`, no longer matches these URLs. A bare name such as `example.com` stays at `0.1`. (philterd/phileas-conformance#7)
* The `ein` filter gives the hyphenated form a confidence of `0.95`, as it did through 4.4.0. Since 4.5.0 it was `0.90`, so with the condition `confidence > 0.9`, `12-3456789` was left in the output unless a term such as `EIN` was near it, and now it is redacted. With a term near it the confidence is `1.0`. A condition for lower confidences, such as `confidence < 0.95`, no longer matches it. Where a custom identifier, whose confidence is `0.90`, matches the same text, the text is now reported as `ein` even when the identifier has a higher `priority`, since confidence is compared first. (philterd/phileas-conformance#7)
* The `ein` filter detects an EIN written with a space (`EIN 82 1234567`) or no separator (`EIN 821234567`) when a cue word such as `EIN`, `FEIN`, `TIN`, `Employer Identification Number`, or `Tax ID` comes before it: within the window for the form with a space, and directly before the number, as its label, for the form with no separator. In a PDF, the cue word can be on a line before the number. Before, neither form was detected. When the `ssn` filter is also enabled, `EIN 821234567` was redacted as an SSN before and is an EIN now. So is an SSN labeled `TIN`, `Tax ID`, or `Taxpayer ID`. A number after an SSN label, or with no cue word, is still an SSN. The hyphenated and dotted forms still need no cue word. `taxpayer`, `TaxID`, and `Tax-ID` are now among the filter's contextual terms, so any EIN near one has a confidence higher by `0.05`. (issue #674)
* The email address filter no longer refuses a document containing a long run of dot-separated parts, such as `x@ab.ab.ab...com` with a few thousand parts. Its patterns overflowed the stack on such a run, so the whole document was refused with `RegexMatchFailedException`, including any address elsewhere in it. The part of an address before the `@` is now limited to 64 characters, the RFC 5321 limit: an address with a longer local part is matched only from a word boundary in its last 64 characters, and one with 65 or more letters in a row before the `@`, such as 70 `a` characters followed by `@example.com`, was redacted before and is not now. With `onlyStrictMatches` set to `false`, a domain is matched up to 127 labels, the most a domain name can have. Addresses followed by sentence punctuation, such as `x@a.b.com.`, are matched as before. (issue #630)
* With `onlyValidTLDs` set to `true`, the email address filter compares an address's top-level domain to the list without regard to case. Before, an address whose domain was not all lowercase was dropped and left unredacted: `PAT@EXAMPLE.COM` and `pat@Example.Com` were not redacted, and now are. An address with an unknown top-level domain, in any case, is still not redacted. (issue #654)
* The driver's license filter counts a contextual term joined to the number by a hyphen, as in `DL-1234567`, `DLN-1234567`, or `Lic-1234567`, as the contextual term a match needs. Before, such a number was identified only when another contextual term was in its window. This covers every match that needs a contextual term, so short numbers and a letter with a few digits are identified too: `Flight DL-1234 departs.` and `Part LIC-4520 in stock.` were not redacted before and are now. Each group of a license printed with hyphens after a joined term is identified, as in `DL-1234-5678-9012`. Only a hyphen continues the number, so in `Flight DL-1234 2024` the `2024` is not identified. `dl-1234567` in lowercase still does not count. (issue #664)
* The phone number filter no longer identifies a number written without its country code that has fewer than 7 digits in its national number, as libphonenumber reads it, unless it is a valid number of its region. With `region` set to `GB`, `DE`, `AU`, and other regions whose possible numbers include short ones, years such as `2024`, five-digit codes such as `90210`, decimals such as `3.14159`, and the digits in tokens such as `AB-1234` were redacted as phone numbers. A local GB number such as `7946 0958`, a number written with a `+` or an international dialing prefix (`+44 1234`, `011 44 1234`), and a valid short number of the region are still identified. A US number in national format is not affected. A real local number of four to six digits written without its area code is no longer identified unless valid: with `GB`, `567890` was redacted before and is not now. In a region with many valid short numbers, such as LU, DE, AT, or FI, a year or code that happens to be a valid number, such as `2024` with LU, is still identified. (issue #663)
* A phone number inside parentheses, as in `(555-123-4567)`, is redacted without the opening parenthesis. Before, the span took the opening parenthesis but not the closing one. Square brackets and full-width parentheses and brackets are treated the same way. A parenthesized area code, as in `(555) 123-4567`, still includes its parentheses. Such a number now has the confidence of the same number written without the parentheses, so its confidence can change: `(1-800-555-0199)` goes from 0.75 to 0.60 and `(+1 555 123 4567)` from 0.75 to 0.95. A policy with a `confidence` condition can give a different result for these numbers. (issue #661)
* The ZIP code filter no longer identifies the five digits after a decimal point, such as the `14159` of `3.14159`, as a ZIP code. A ZIP code after a period with no digit before it, as in `Ship to Apt. 90210`, is still identified. (issue #660)
* A street address span no longer includes the sentence's closing period after a full street type, so in `Please use 123 Main Street.` the span is `123 Main Street`. The period after an abbreviated street type, as in `4567 Oak Ave.`, is part of the abbreviation and is still included, also at the end of a sentence. After a full street type, a next sentence that starts with a unit word or a directional is no longer taken into the address, so `123 Main Street. Steve lives there` gives `123 Main Street` rather than `123 Main Street. Steve`. (issue #658)
* After a cue word, the medical record number, health plan member ID, and device identifier filters no longer detect a value in a different shape (the order of its runs of letters, its runs of digits, and its other characters, whatever their length) joined to the value before it by only spaces, `and`, `or`, `&`, a comma, or a semicolon. So in `MRN MR4471902 and AB-1234`, `AB-1234` is no longer redacted as a medical record number. A list in one shape, such as `MRN 00482913, 00482914`, and a value after a label of its own, such as `MRN 123456` in `Member ID ABC12345, MRN 123456`, are detected as before. The driver's license filter no longer detects a match that needs a contextual term when it follows a hyphen joined to a word with a letter in it, so the `1234` of `AB-1234` is not redacted as a license number near the word `license`. A contextual term (`DL-1234567`), a state or territory code (`TX-12345678`), or `ID`, `No`, `Nr`, or `Num` before the hyphen does not count as such a word, in any case. Neither does a number, so both ends of `1234567-1234569` are still detected, nor another license match, so each group of `S530-4567-8901` is still detected. A number after another prefix, as in `License: D-1234567`, is no longer detected. (issue #657)
* A ZIP+4 code whose extension follows a Unicode hyphen, such as U+2010 (`02116‐1234`), U+2011, U+2012, the minus sign, the soft hyphen, the small or fullwidth hyphen-minus, or an en dash (`02116–1234`), is one span. Before, only the five digits were redacted and the extension, which narrows the location to a block or a building, was left in the output. Four digits after a space, as in `02116 1234`, are still not part of the span, since they are more often another number such as a year or a count. A range such as `02116-02118` is still two spans, whatever hyphen joins it. (issue #613)
* Two or more SSNs written with nothing between them are reported as one span per SSN. Before, the run was one span, so `123-45-6789123-45-6789` became `{{{REDACTED-ssn}}}`, and a strategy that derives the replacement from the value, such as `HMAC_SHA256_REPLACE`, gave the two SSNs a single token. Now it becomes `{{{REDACTED-ssn}}}{{{REDACTED-ssn}}}`, and each SSN gets the token it gets on its own. No more or fewer digits are redacted. (issue #642)
* The tracking number filter detects numbers written in the groups carriers print, without `allowSpaces`: UPS as `1Z` followed by groups of 3, 3, 2, 4, and 4 (`1Z 999 AA1 01 2345 6784`), USPS as 20 digits in groups of four or 22 with a final group of two (`9400 1000 0000 0000 0000 00`), and FedEx as 12 digits in groups of four (`1234 5678 9012`). A printed UPS or FedEx form needs one of the filter's contextual terms, such as `tracking` or `shipment`, within its window. A printed USPS form, which starts with `92` to `95` and has an exact length, needs none. No printed form is detected inside a longer grouped number, and a 22-digit USPS number is redacted whole, where its last group of two was left. (issue #624)
* With `allowSpaces` on, the default, the IBAN filter detects the IBANs of every country in its registry, whatever their length, written without spaces or printed in groups of four. Only 22-character IBANs, such as German and British ones, were detected, and IBANs of other countries, such as `FR95 3000 6000 0100 0123 456X 789` or `CH0300700110000123456`, were left in the output. A printed IBAN ends at its country's IBAN length, so a word or a group of digits after it is not part of the span. With `onlyValidIBANCodes`, an IBAN written in lower case is detected too. A value must be at least 15 characters, the shortest any country's IBAN is, so with `onlyValidIBANCodes` off, shorter values such as `FY2024Q3` or `CA90210` are not detected. (issue #614)
* A date with a month name and no four-digit year, such as `January 15`, `March 3rd`, `15 Jan 90`, or `15-Jan-90`, no longer takes the space or other character after it into its span, so the replacement no longer runs into the next word, as in `on {{{REDACTED-date}}}ok`. (issue #607)
* With `onlyValidCreditCardNumbers`, the default, the credit card filter detects UnionPay, Maestro, and Mir numbers, all RuPay numbers instead of only those beginning with 65, Discover numbers beginning with 644 to 649, and Diners Club numbers beginning with 39 or 3095. Before, they were left in the output. (issue #597)
* The credit card filter detects numbers of 12 to 19 digits, such as a 19-digit Visa or UnionPay number. Before, it detected 13 to 16. With `onlyValidCreditCardNumbers` set to `false`, any number of 12 to 19 digits is redacted. (issue #598)
* The `ssn`, `itin`, `ein`, and `canadaSin` filters detect values with whitespace before a hyphen, such as `123 - 45 - 6789`, and values with dots between the groups, such as `123.45.6789`, `912.70.1234`, `12.3456789`, and `112.345.673`. Before, they were left in the output. Both separators must still be the same kind, and a dotted value inside a longer run of dotted numbers, such as an IP address or a version string, is not detected. A decimal with two digits before the point and seven after, such as the coordinate `40.7127753`, is now detected as an EIN, and a nine-digit number with dots between its thousands that passes the Luhn check as a SIN. A dotted value has a confidence of `0.7`, or `0.75` with a contextual term near it, instead of `0.9`, so a strategy with the condition `confidence >= 0.75` redacts a dotted value only when a term is near it. (issue #600)
* **Changes output for existing policies.** A PhEye filter with no strategies redacts with the model's label, as a `REDACT` strategy does. With the default `name` label, a `pheyes` entry writes `{{{REDACTED-name}}}` instead of `{{{REDACTED-pheye}}}`, and the `person` filter writes `{{{REDACTED-name}}}` instead of `{{{REDACTED-person}}}`. (issue #589)
* On a JVM whose default locale is Turkish or Azerbaijani, the `firstName`, `surname`, `city`, `county`, `state`, and `hospital` filters without `fuzzy`, and custom `dictionaries`, find terms that have a capital `I` in the text, such as `ISAAC` or `Isaac` for the term `isaac`, ignored terms ignore them, and conditions such as `token is "BIRTHDATE"` and cue words such as `DATE OF BIRTH` work as on other JVMs. Before, `I` was lowercased to a dotless `ı` there, so these values were left in the output and such a condition was refused when the policy loaded. Case is now converted the same way on every JVM. This does not change output on JVMs with other default locales. (issue #650)
* The `firstName`, `surname`, `city`, `county`, `state`, and `hospital` filters and custom `dictionaries`, with or without `fuzzy`, treat the Turkish `İ` and `ı` as `I` and `i` on every JVM, so the term `ibrahim` finds `İbrahim` and `izmir` finds `İZMİR`. Before, these values were left in the output unless the JVM's default locale was Turkish or Azerbaijani. Ignored terms do not do this: to ignore `İzmir`, list it as written. On a Turkish or Azerbaijani JVM, the ignored term `izmir` ignored `İzmir` before and no longer does. (issue #650)
* `LAST_4` keeps the last four letters or digits of a value and no longer counts the spaces, hyphens, and other characters between them. Before, it kept the last four characters, so `IBAN DE89 3704 0044 0532 0130 00` became `IBAN 0 00`, and now becomes `IBAN 3000`. A Canadian SIN written `046-454-286` gave `-286` and now gives `4286`. An SSN written one digit to a box, `5 1 2 4 8 7 3 2 9`, gave `2 9` and now gives `7329`. This applies to every filter that accepts `LAST_4`: `$1,234.56` gave `4.56` and now gives `3456`, and `jane.doe@example.com` gave `.com` and now gives `ecom`. A value with four or fewer digits is now redacted as with `REDACT`, since its last four could be all of it: `$5.00` was left unchanged, `USD 12.50` gave `2.50`, `ages 39-41` gave `9-41`, and the phone extension `x1234` gave `1234`. Letters are not counted when the value has a digit, so an identifier such as `ABCDEF12`, which gave `EF12`, is redacted too. A value with no digits is redacted when it has four or fewer letters. (issues #673 and #681)
* An SSN or ITIN written one digit to a box is detected when the form prints an en dash or another hyphen substitute between its groups of boxes, as Form W-7 does: `9 6 8 – 8 7 – 7 7 2 1`. Before, only an ASCII hyphen was accepted there, so the number was left in the output. (issue #687)
* SSNs and ITINs in side-by-side fields, one digit to a box, are each detected, as in the dependents table on Form 1040, whose text reads `5 1 2 4 8 7 3 2 9 2 1 7 4 5 6 8 0 3`. Before, none of them was detected when a return had two or more dependents. A run of 18, 27, or 36 single digits is split when every nine digits are a valid SSN or an ITIN. A row of that many single digits in a table can match too, so the confidence is 0.7. (issue #678)
* In a PDF, the medical record number, health plan member ID, device identifier, and financial account filters find a value whose cue word is on a line before it on the same page, within the window. Before, each line was read alone, so with `MRN` on one line and `00482913` on the next, the number was left in the output, and now it is redacted. A value in another shape on a later line, such as `12-3456` on the line after `MRN 00482913,`, is redacted too. (issue #695)
* **Changes detection for existing policies.** The `firstName` filter reports a bundled name that is also a common English word, such as `Will`, `May`, or `Any`, only when it is capitalized and used as a name. Before, `She may pay the bill.` became `She {{{REDACTED-first-name}}} pay the {{{REDACTED-first-name}}}.`, and now it is unchanged, as are `Will you sign the form?` and the `MI` of `Hx of CA, MI, PE and DVT.` `We met Grant yesterday.`, `Dr. Given called.`, and `WILL SMITH` are still redacted. A name that is one of these words and begins a sentence on its own, such as `Grant` in `Grant called.`, is no longer redacted, nor is one in lowercase. Names given in `terms` are not affected. (issue #587)
* **Changes detection for existing policies.** The `surname` filter reports a bundled surname that is also a common English word, such as `Brown`, `Long`, or `Price`, only when it is capitalized and used as a name. Before, `The price is long.` became `The {{{REDACTED-surname}}} is {{{REDACTED-surname}}}.`, and now it is unchanged, as is `Price is not a factor.` `Mr. Brown is here.`, `We met Robert Brown.`, `Brown, Robert`, and `Smith called.` are still redacted. A name that is one of these words and begins a sentence on its own, such as `Brown` in `Brown called.`, is no longer redacted, nor is one in lowercase. Names given in `terms` are not affected. (issue #698)
* **Changes detection for existing policies.** The `county` filter reports a bundled county name that is also a common English word, such as `Cook`, `Day`, or `Heard`, only when it is capitalized and in a location context. Before, `The judge heard it.` became `The judge {{{REDACTED-county}}} it.`, and now it is unchanged, as is `Lake levels are down.` `Cook County`, `County of Cook`, `She lives in Cook.`, and `Bay, Florida` are still redacted. A county that is one of these words is no longer redacted without such a context, such as `Cook` in `Cook has a new courthouse.`, nor in lowercase. Names given in `terms` are not affected. (issue #586)
* **Changes detection for existing policies.** With `fuzzy` on and `sensitivity` `auto`, the default, the filters that use a bundled list no longer take a common English word as a misspelling of a name. Before, `Please call.` became `{{{REDACTED-city}}} call.` with the `city` filter, because `Please` is one edit from `Pease`, and now it is unchanged. Misspellings that are not common words, such as `Austinn`, are still redacted, but one that is, such as `Brain` for `Brian`, no longer is. `sensitivity` `medium` and `low`, names given in `terms`, and custom dictionaries are not affected. (issue #699)
* **Changes tokens for existing policies.** `HMAC_SHA256_REPLACE` gives one token to the common ways of writing one value, by the rules of redaction policy schema 1.5.0. Before, `4111 1111 1111 1111` and `4111-1111-1111-1111` got different tokens, and so did `John Smith` and `JOHN SMITH`, so counts and joins on tokens were wrong. See [Normalized values](https://philterd.github.io/phileas/filter_policies/filter_strategies/#normalized-values). **Regenerate stored tokens made with Phileas 4.6.0** for the following, since they may not match tokens made with this version (issue #649):
    * Credit card numbers, EINs, ZIP+4 codes, IBANs, VINs, tracking numbers, MAC addresses, email addresses, names (including those a PhEye model labels `name` or `Person`), cities, counties, states, hospitals, and custom dictionary terms.
    * Cells of a `redact` column whose `filterType` is `bankRoutingNumber`, `npi`, or `deaNumber` that are written with separators, or a DEA number in lowercase. In text, these numbers keep their tokens.
    * Cells of a `redact` column whose `filterType` is `ssn`, `itin`, or `canadaSin` that hold something else as well. Before, `N/A` and `unknown` got one token, as did `XXX-XX-6789` and `6789`, and now each has its own.
    * Values of a case-insensitive custom identifier that end a word with the Greek letter sigma. A `shiftKey` that names such an identifier also shifts dates by a different number of days.
* A value on the policy's top-level `ignored` or `ignoredPatterns` no longer hides a value another filter found inside it or partly overlapping it. Before, with URLs matching `https://intranet\.example\.com/.*` ignored and the `url` and `ssn` filters enabled, `See https://intranet.example.com/?ssn=123-45-6789 today` was unchanged, and now it becomes `See https://intranet.example.com/?ssn={{{REDACTED-ssn}}} today`. The leftover check reports such a value too. An ignored value still hides a shorter value from its own filter. If you relied on an ignored value to keep a value inside it, ignore that value too. A policy with no top-level `ignored` or `ignoredPatterns` is not affected. (issue #693)
* The email address filter identifies an address with an IPv6 or general address literal in place of a domain, such as `x@[IPv6:2001:db8::1]` or `x@[tag:content]`. Before, `mail x@[IPv6:2001:db8::1] ok` was unchanged, and now it becomes `mail {{{REDACTED-email-address}}} ok`. Bracketed text that has the same form, such as `x@[1:3]`, is also identified. Text such as `x@[1.2.3.IPv6:abc]`, which is not an address literal, is no longer identified. With `onlyStrictMatches` set to `false`, or with `onlyValidTLDs` set to `true`, addresses with a literal are still not identified. (issue #667)
* **Changes detection for existing policies.** The `firstName`, `surname`, `city`, `county`, `state`, and `hospital` filters and custom `dictionaries`, without `fuzzy`, find a term followed by a possessive `'s` or `’s`. Before, `We met Robert's wife.` was unchanged, and now it becomes `We met {{{REDACTED-first-name}}}'s wife.` A term that itself ends in `'s`, such as `St. Mary's`, is still matched whole. A bundled name or place that is also a common word still has to be used as a name or place, so `She read the bill's terms.` is unchanged. Contractions have the same form, so a term such as `Smith` is also found in `Smith's here`. With `fuzzy`, possessives were already found, and nothing changes. (issue #92)

### New features

* `Policy.fromJson(...)` reads a JSON policy and refuses one that does not match the redaction policy schema, with an `InvalidPolicySchemaException` that lists each error's location. Reading a policy with Gson ignores a misspelled or unknown key, so `ssnn` for `ssn` left SSNs in the output with no error. Gson still works and is still not checked. A policy that sets a removed key, such as `config.analysis.identification`, is refused, as is one that Gson wrote from a `Policy` object with strategies, since it has internal fields the schema does not define. `PolicySchema.check(...)` returns the errors without reading the policy. No error quotes a value from the policy. (issue #590)
* `Policy.fromPhiSQLWithWarnings(...)` returns the PhiSQL compiler's warnings with the policy, such as for a `SHIFT` with no offset, which leaves dates unchanged. `Policy.fromPhiSQL(...)` logs them. Before, they were dropped. (issue #573)
* `config.ocr.textSource` says a policy's text came from OCR. With `ocr`, the `ssn` and `itin` filters also detect a number whose digits OCR spaced unevenly, when it has a label just before it on its line or, in a PDF, directly over it. With it, `SSN 51248732 9` becomes `SSN {{{REDACTED-ssn}}}`. These spans have a confidence of `0.65`, below the other forms. The default, `digital`, leaves detection unchanged. (issue #679)
* `cueWords` on a custom identifier keeps a match only when a cue word comes within `windowSize` tokens before it, for values that only a label identifies. With `"cueWords": ["Control number"]`, a six-digit pattern finds the second number in `Order 654321, control number 123456` and not the first. In a PDF, the cue word can be on an earlier line of the page. An empty list or a blank cue word is refused when the policy is loaded. Before, `cueWords` on an identifier was ignored and every match was redacted. (issue #695)
* New `financialAccount` filter for bank, brokerage, and loan account numbers: 6 to 17 digits, with single spaces or hyphens between them, after a cue word such as `Account`, `Acct`, or `Loan No.`. With `LAST_4`, `Account 8841-22107` becomes `Account 2107`. With the bank routing number filter in the policy, `Account 111000025 884122107` is a routing number and an account number. `financialAccount` is also a `filterType` for a `redact` column rule. The filter is off unless a policy has it, but the leftover check, when a policy turns it on, now looks for these numbers too. (issue #399)
* The `streetAddress` and `zipCode` filters support `token is` and `token is not` with `"residential"`, `"organizational"`, and `"role-unknown"`, decided by the words around the address. (issue #395)
* `classCues` on the `date` and `streetAddress` filters changes the cue words that decide a value's class. Before, it was ignored. (issue #395)
* `classifications` on the `streetAddress` filter asks a decision model, named in the policy's new `classifiers`, whose address an address is when the cue words do not settle it. Zip codes take their street address's answer. A low-confidence answer, a timeout, or an error gives `role-unknown`. A classifier's `bearerToken` must name an environment variable that `policy.env.allowed` lists. Explain output gives each classified span a `classDecision`. (issue #564)
* In a PDF, a date's, street address's, or zip code's class is decided from the words around it in its column on its page, across lines and paragraph breaks and within the same window as in plain text, so a firm's name on the line above its address makes the address `organizational`. Values are still found line by line. A decision model is sent the text across those lines and paragraphs and asked about each address once, not again for each pair of lines it is in. Conditions on a class can give different results for PDFs than before. (issues #634 and #637)
* `phileas-pheye-onnx` requires Java 17 instead of Java 25, like the other Phileas modules, so local PhEye inference runs in Java 17 and 21 runtimes. Detection does not change.

### Fixes

* A `population` condition with a number greater than 2147483647 refuses the policy when it is loaded. Before, the policy loaded and filtering a document with a zip code in it threw a `NumberFormatException`. (issue #632)
* Filtering a PDF no longer takes time that grows with the square of its number of lines, as it did from 4.6.0. A PDF with many lines, such as a long table, where each cell is read as a line, is filtered much faster. (issue #637)
* Local PhEye inference limits the tokens in each model call as well as the words, so base64 and other text with many tokens per word no longer runs the process out of memory. Where text is over the limit, words longer than 85 tokens are scored from their first 85. (issue #633)
* Local PhEye inference runs one model call of more than 1,024 tokens at a time, so several requests with such text at once no longer run the process out of memory. `PHEYE_ONNX_MAX_LARGE_CALLS` or `pheye.onnx.max.large.calls` allows more. If you lowered `PHEYE_ONNX_THREADS`, raise `PHEYE_ONNX_MAX_LARGE_CALLS` to keep throughput for text with many tokens per word, including some languages other than English. (issue #633)
* Local PhEye inference limits how many model calls of any size run at once, so many requests at once no longer run the process out of memory. The default is the available processors divided by the threads for each call, and at least 2; `PHEYE_ONNX_MAX_CALLS` or `pheye.onnx.max.calls` changes it. (issue #633)
* Memory use in local PhEye inference no longer grows with each different length of text. (issue #633)
* A policy with `onlyValidTLDs` on the email address filter works when Phileas runs from its jar. Before, building the filter failed with a `NoSuchFileException`. (issue #645)

## Version 4.6.0 - December 7, 2026

Using PhiSQL 1.8.0.

### Breaking changes

* The `stateAbbreviation` filter is removed, and Phileas targets redaction policy schema `1.4.0`. It redacted common words such as "or" and "in". A policy that sets `identifiers.stateAbbreviation` is refused when it is loaded; remove it, and use the `state` filter or a custom identifier instead. (issue #554)
* PhiSQL's `REDACT MEDICAL_CONDITION` no longer compiles. (issues #565 and #566)
* With splitting enabled, an unrecognized `config.splitting.method` is refused when the policy is prepared, and `PdfFilterService` now refuses it too. (issue #464)
* `phileas-pheye-onnx` is now a module of this repository, and its version follows Phileas, from `1.1.0` to `4.6.0`. Set it to the same version as `phileas`. (issue #424)
* Phileas uses Jackson 3 (`tools.jackson`). Jackson 2's `jackson-databind` and `jackson-core` are no longer dependencies. (issue #513)
* Removed APIs:
    * `Span.replaceTrimmedText()`; use `Span.select()` and `Span.replace()`. (issue #576)
    * `OoxmlRedactionOptions`'s highlight, header and footer, chart, embedded object, formula, and pivot cache setters and getters; the policy's `config.word` and `config.excel` set them. (issue #541)
    * `FilterType.HOSPITAL_ABBREVIATION` and `HospitalAbbreviationAnonymizationService`, which no filter used. (issue #535)
* The `filter` methods of `TextFilterService` and `BinaryFilterService` that take `FilterOptions` are abstract, so a subclass outside Phileas must implement them. (issue #539)

### Changes to detection and output

These change the output of existing policies.

Strategies and overlapping spans:

* `FPE_ENCRYPT_REPLACE` encrypts letters as well as digits, so values with letters get new, reversible replacements; values of only digits and separators are unchanged. To make values with letters encrypted before 4.6.0 reversible, re-process the original documents with the same key and tweak. (issue #577)
* The default `DOCUMENT` replacement scope reuses one replacement for a value repeated in a document, for `RANDOM_REPLACE` and `MAP_REPLACE`. Before, each occurrence got its own. (issue #557)
* With `shiftRandom`, the date filter's `SHIFT` moves every date in a replacement scope by the same number of days, so dates keep their order. (issues #90 and #557)
* With `shiftRandom`, `SHIFT` moves a date by at least 30 days.
* Strategies are chosen before overlapping spans are resolved, and replacements are made only for the spans that remain. Where two filters find the same text, the winning filter's strategy makes the replacement, and a random replacement can differ for the same input. (issue #576)
* When spans from different filters overlap in part, all the text they cover is replaced. Before, part of one span was left in the output. (issue #495)
* An ignored span, or one whose condition is not met, no longer hides a span from another filter inside it or overlapping it. (issue #502)
* A span trimmed where it overlaps another is replaced from its trimmed text. `LAST_4` returns a value shorter than four characters unchanged instead of throwing. (issues #503 and #576)
* A contextual term near a value raises its confidence by 0.05. Where two filters find the same text, the one whose term is nearby wins. (issue #575)
* `%l` in a `redactionFormat` is a custom identifier's `classification`, a tracking number's carrier, or a passport number's country, and is empty for other filters instead of a literal `%l`. (issue #476)
* PhEye `threshold` and per-label `thresholds` apply as configured, including values below 0.5 and lowercase label names. (issue #532)
* `RANDOM_REPLACE` with `REALISTIC` replaces a date with an abbreviated month and a period, such as `Sep. 5, 2020`, with a month-name date. (issue #501)

Detection:

* The URL filter detects the `ftp`, `ftps`, `sftp`, `ws`, and `wss` schemes, credentials before the host (redacted with the URL), host names in any script, and top-level domains of 2 to 63 letters. (issue #623)
* The MAC address filter detects EUI-64 identifiers whole, and the Cisco form (`001a.2b3c.4d5e`) and twelve hex digits without separators when `mac` or `network` is nearby. (issue #622)
* An SSN or ITIN written one digit to a box, as on Form 1040, is detected. (issue #544)
* The currency filter detects amounts followed by a currency name, such as `5,000 euros`, more ISO currency codes, and `k`, `M`, and `bn` suffixes. (issue #482)
* The currency filter no longer detects text that is not an amount, mostly in clinical notes, such as `History of CHF 2.5 years.` (issue #498)
* The driver's license filter no longer detects words without a digit, such as `CONFIDENTIAL`, and needs a contextual term for one letter and three to six digits, such as `B204`. (issue #561)
* The passport number filter detects next generation U.S. passport numbers (a letter and eight digits) after a passport cue word. (issue #558)
* The passport number filter needs a passport cue word for a value matching a two-digit prefix pattern, unless the value is the whole text, such as a CSV field. (issue #545)
* The age filter detects a run or range of ages after an age keyword, such as `aged 39 and 41` or `ages 18-65`, as one span, where before only the first age was found. (issue #530)
* The age filter detects `age of 39`, and ages in upper or title case, such as `93 YEARS OLD`. (issues #483 and #528)
* The age filter no longer detects a number above 125 before a unit, such as `a 1990 yr old car`, as an age. (issue #531)
* The phone number filter no longer joins a number that ends a sentence with one that starts the next. (issues #475 and #494)
* The zip code filter no longer detects five digits joined by a hyphen to what comes before, such as `00847` in `2026-00847`. (issue #485)
* The street address filter finds an address only within one line. (issues #474 and #491)

PDF, Word, Excel, and email:

* In a PDF, a value that wraps onto the next line is detected whole and redacted on both lines. (issue #484)
* In a PDF that places words by position, such as one from pdfTeX, a value with spaces, such as `123 45 6789`, is detected across its words. (issue #552)
* In a PDF, redaction boxes are drawn over text turned by its text matrix. (issue #570)
* In a PDF page whose crop box does not start at the page's origin, redaction boxes are drawn over their values, and span coordinates are in the page's user space. (issue #579)
* Each page of a PDF is read once. Before, later pages were also read a second time, giving extra spans with wrong page numbers. (issue #525)
* `MimeType.IMAGE_JPEG` output from `PdfFilterService` is a zip of JPEG images, not PNG images. (issue #95)
* `removeDocumentProperties` clears every Word and Excel document property that can identify a person, organization, or place, including in embedded documents. (issue #560)
* Word and Excel authorship is always cleared: comment and tracked-change authors, the creator, last modifier, company, manager, Excel note authors, and Word's attached template. (issues #522 and #526)
* Under `config.email.attachments: redact`, CSV, RTF, and plain-text attachments are redacted and kept, where they were removed. (issue #550)

### New features

Filters and strategies:

* New `medicalRecordNumber`, `npi`, `deaNumber`, `mbi`, `healthPlanMemberId`, and `deviceIdentifier` filters. (issues #456, #508, #515, and #538)
* A value the `medicalRecordNumber`, `healthPlanMemberId`, or `deviceIdentifier` filter finds after a cue word gives way to an MBI, SSN, NPI, phone number, or date only when that span covers the whole value, so no part of the value is left in the text. (issue #574)
* New `HMAC_SHA256_REPLACE` strategy, a keyed hash that gives a value the same token wherever the same key is used, without storing a mapping, with `hmacFormat` to shape the token. (issues #507 and #580)
* The date filter's `SHIFT` takes `shiftKey`, which shifts a subject's dates by an offset computed from an identifier such as an SSN, the same in every document. (issue #572)
* The zip code filter has a `SAFE_HARBOR` strategy, and the schema now declares `SAFE_HARBOR` and `ZERO_LEADING`. (issues #455, #565, and #566)
* An age strategy's condition can compare the age with a number, as in `token > 89`. (issue #454)
* New `aba`, `verhoeff`, and `damm` identifier validators. (issue #391)

Documents:

* New `phileas-ooxml` module redacts Word and Excel documents, with `config.word` and `config.excel` settings. (issues #520 and #541)
* New `phileas-rtf` module redacts RTF documents. (issue #542)
* New `phileas-email` module redacts `.eml` and Outlook `.msg` messages and their attachments, with `config.email` settings. (issues #540 and #559)
* `CsvFilterService` redacts CSV documents field by field. (issue #523)
* A policy's `tabular` section sets column rules for Excel and CSV documents. A `redact` rule's `filterType` gives a column the same `HMAC_SHA256_REPLACE` token as in text. (issues #546 and #584)
* Every document service can return the redacted plain text in place of the document, with `FilterOptions.withOutput`. (issue #551)
* `PdfFilterService` takes a `PdfPagePolicies` to apply different policies to different pages. (issue #525)
* `BinaryDocumentFilterResult.getWarnings()` reports column rules whose header matches no column. (issue #548)

Review:

* `config.review.leftoverCheck` runs a second detection pass over the redacted output and reports what is still detectable. (issue #539)
* `config.review.samplingRate` selects a share of requests for human review. (issue #536)

Modules:

* `ai.philterd:phileas` is split into `phileas-core`, for text redaction without PDFBox, and `phileas-pdf`. Depending on `phileas` resolves the same libraries as before. A build that does not resolve transitive dependencies has to add `ai.philterd:phileas-core` and `ai.philterd:phileas-pdf` itself, since the `phileas` jar holds no classes; [Modules](https://philterd.github.io/phileas/latest/modules/#builds-that-do-not-resolve-transitive-dependencies) shows how to list their runtime dependencies, and no BOM or shaded jar is published for this. (issue #425)

### Other changes

* A policy with an `fpe` section and `FPE_ENCRYPT_REPLACE` on the age, currency, date, phone number, phone number extension, street address, hospital, sections, or dictionary filter now loads. (issue #533)
* An ignored pattern is probed when the policy loads the way it is applied, so a pattern that is fast on a span no longer fails to load. (issue #480)
* Filtering time grows with the number of spans, not its square. (issue #496)
* With incremental redactions, memory grows with the text's length plus the number of spans, not their product. (issue #512)
* Warnings no longer quote a policy's patterns, which can list the values they exempt. (issues #581 and #585)
* A PhEye span's classification is the model's label. (issue #471)
* A PhEye `REDACT` strategy with `%v` no longer throws on text containing `$`, and keeps `\`.
* A PhEye filter no longer overflows the stack on a long hyphenated run, such as `ab-ab-ab-…`.
* `Span.getStrategy()` and `Replacement.getStrategy()` return the strategy that made a replacement.
* `AbstractFilterStrategy.getTruncateLeaveCharacters()` returns 4 when unset, instead of `null`. Output does not change.
* New APIs:
    * a strategy's document step, `AbstractFilterStrategy.getDocumentStep()`, which runs once per document before strategies are chosen (issue #576)
    * `ContextService.computeValueIfAbsent` (issue #517)
    * `Filter.getWindowFromToken` and `RulesFilter.getStrategyWindow` (issue #529)
    * `Span.getYieldsTo` and `setYieldsTo`, and `RulesFilter.accepts`

## Version 4.5.0 - October 23, 2026

Using PhiSQL 1.6.0.

### Breaking changes

* The `medicalCondition` filter is removed. It was never built, so it redacted nothing. A policy that sets it is refused when it is loaded; use a `pheyes` filter or a custom dictionary instead. (issues #409 and #376)
* A strategy condition that cannot be parsed, or that no strategy evaluates, such as any condition on `type`, is refused when the policy is loaded. Before, a malformed condition could hang Phileas, and one that was never evaluated could leave a value unredacted. (issues #408 and #438)
* A dictionary filter's `sensitivity` must be `off`, `high`, `medium`, `low`, or `auto`; any other value is refused when the policy is loaded. (issue #440)
* The SSN filter no longer detects the EIN form `NN-NNNNNNN`; enable the `ein` filter to keep detecting it. (issue #390)
* `RANDOM_REPLACE` honors `anonymizationMethod`, whose default, `REALISTIC`, replaces a value with one of the same type instead of a UUID. Set `anonymizationMethod` to `UUID` to keep UUIDs. (issue #432)
* A policy whose `phEyeConfiguration` names an endpoint other than the deployment's must set its own `bearerToken`; `PHEYE_BEARER_TOKEN` is sent only to the deployment's endpoint. (issue #444)
* With splitting enabled, an unrecognized `config.splitting.method` throws instead of splitting by `newline`. `character` is accepted as an alias for `characters`. (issue #392)
* A policy file that is not a regular file, such as a named pipe, is refused. (issue #445)
* json-schema-validator is updated to 2.x. An application that uses its 1.x API directly must move to 2.x.
* `IdentifierSeparators.SEPARATOR` is replaced by `IdentifierSeparators.join`. (issue #460)
* The `MedicalCondition` policy class, `MedicalConditionFilterStrategy`, and `FilterType.MEDICAL_CONDITION` are removed. (issues #409 and #376)

### Changes to detection and output

These change the output of existing policies.

Dates:

* `SHIFT`, `TRUNCATE_TO_YEAR`, and `RELATIVE` transform dates written with a month name, such as `March 27, 1965`, and day-first numeric dates, such as `25/12/1980`, which they redacted before. (issues #461 and #467)
* A two-digit year is read as the most recent year ending in those digits, so in 2026 `3/27/65` is 1965. (issue #469)
* The date filter detects more dates with their year: a year before 1970, a day-first date with a comma (`27 March, 1965`), and a year set further from the day (`March 27 - 1965`). It also accepts `Sept` for September. (issues #459, #462, #463, and #466)
* A four-digit number set three or more characters from a month-first date's day is read as its year only from 1800 to 2100 and when no unit such as `mg` follows. (issue #468)
* A numeric date with a one-digit month or day has a confidence of 0.75, like every other date, instead of 75. (issue #470)

Other filters:

* A city name that is also a common English word, such as `Oak` or `Phoenix`, is detected only after a word such as `in` or before a comma and a state. (issue #452)
* The driver's license filter needs a contextual term for a number with no letters, and several state patterns are corrected. (issue #453)
* The SSN, ITIN, and Canadian SIN filters need both separators to be the same, so a ZIP+4 code such as `52168-1208` is no longer an SSN. (issue #460)
* The SSN filter accepts Unicode hyphens and an SSN wrapped across a line break after a hyphen. (issue #385)
* The phone number filter finds numbers such as `1-112-997-5633`, and honors its own `ignoredPatterns`. (issues #415 and #458)
* The tracking number filter no longer detects 11-letter words starting with `t` or bare 9-digit numbers, and now applies `allowSpaces`. (issues #411 and #417)
* A PhEye filter examines all of a long text, not only as many words as the model reads at once.

Dictionary filters:

* With `fuzzy` on, the default `sensitivity` is `auto`, which allows more edits for longer words, instead of `medium`, which matched most words of a sentence. (issues #441 and #443)
* With `fuzzy` on, every exact occurrence and every misspelling of a term is reported, and a misspelling next to punctuation is found. (issues #439 and #442)
* Dictionary filters match terms next to line breaks and tabs, and multi-word terms split across lines. (issue #413)
* Dictionary filters honor their own `ignored` terms and `ignoredPatterns`. (issue #414)
* A custom dictionary with `fuzzy` on keeps its `classification`, and applied spans keep theirs. (issue #410)

Strategies and output:

* A `token != "..."` condition is supported. Before, it was never satisfied. (issue #433)
* `RANDOM_REPLACE` with `REALISTIC` gives valid values for credit card numbers, bitcoin addresses, VINs, and IBANs, and same-shaped values for other types. (issues #435 and #437)
* `RANDOM_REPLACE` no longer hangs when every candidate equals the value. (issue #434)
* `TRUNCATE` always replaces at least one character, and the zip code filter's `TRUNCATE` keeps 1 to 4 characters. (issues #407 and #418)
* A redacted PDF page has the same size as the input page. `config.pdf.scale` is deprecated and ignored. (issue #451)
* With `preserveUnredactedPages`, a PDF page whose only redaction is a bounding box is rasterized, so the text under the box cannot be copied. (issue #420)
* With splitting enabled, span offsets index into the input, and the input's whitespace is kept. (issue #386)

### New features

* New `itin` and `canadaSin` filters. (issues #403 and #416)
* `phEyeConfiguration.threshold` is read for local inference. (issue #412)
* Settings limit the files a policy can read (`policy.files.*`) and the environment variables it can name (`policy.env.allowed`). (issues #445 and #446)
* PDF redaction refuses a document over `pdf.max.pages`, `pdf.max.pixels.per.page`, or `pdf.max.stream.bytes`, with `PdfLimitExceededException`.

### Other changes

* Policy regular expressions are validated when the policy is loaded, and ignored patterns are bounded by `regex.timeout.ms`, which every filter now honors. (issues #356 and #358)
* A policy's cache key is a SHA-256 hash, 64 hexadecimal characters long. (issue #447)
* A strategy's `id` no longer defaults to a random UUID, so parsing the same policy gives the same cache key.
* An unreachable PhEye service throws `PhEyeUnavailableException`, an `IOException` that names the endpoint.
* `config.analysis.identification` is deprecated. It never had an effect. (issue #412)
* Corrected filter documentation that named policy keys and options the code does not read. (issue #436)
* Updated libphonenumber to 9.0.42, commons-lang3 to 3.21.0, and commons-codec to 1.23.0.

## Version 4.4.0 - September 3, 2026

Using PhiSQL 1.4.0.

### Breaking changes

* The physician name filter is removed, along with `PhysicianNameFilter`, `PhysicianNameFilterStrategy`, the `PhysicianName` policy class, `Identifiers.physicianName`, and `FilterType.PHYSICIAN_NAME`. Phileas ignores a leftover `physicianName` key, so such a policy loads and silently stops redacting physician names; use a PhEye filter instead. (issue #339)
* An identifier, section, or ignored pattern that times out or overflows the stack while matching fails the document with `RegexMatchFailedException`. Before, a timed-out pattern was skipped and the document returned as if fully filtered. (issues #352 and #357)

### Changes to detection and output

These change the output of existing policies.

* `ABBREVIATE` reduces a value to the uppercase initials of its words for every filter type, and works as a `MAP_REPLACE` fallback.
* The street address filter matches many more formats, including directionals, ordinal street names, house number ranges, a trailing unit, and PO boxes.
* The passport number filter detects a bare 9-digit US passport number, which wins over the driver's license filter for the same digits.
* The date filter detects day-first numeric dates, such as `25/12/1980`, and dates with a `.` delimiter. `SHIFT` and `TRUNCATE_TO_YEAR` redact a day-first date.
* The currency filter detects `€`, `£`, `¥`, `₹`, and common ISO codes before or after the amount, in both `1,234.50` and `1.234,50` formats. (issue #328)
* The IPv4 address filter no longer reports a partial address. (issues #335 and #336)
* The age filter detects `Age: 47` and similar forms with a separator after the keyword. (issue #332)
* A URL span no longer runs into the following sentence or includes trailing punctuation. (issues #342 and #349)
* SSNs written back to back are redacted as one span, and an SSN no longer matches partway through a longer run of digits. Two spans that abut are both kept. (issue #343)
* The bitcoin address filter detects bech32 addresses (`bc1...`). (issue #338)
* The zip code filter reads `zipCodeFilterStrategies`, the plural form other filters use. Before, a policy using it got no strategies. (issue #337)

### New features

* New `MAP_REPLACE` strategy, which replaces a value from a lookup table in the policy, with an optional local Ollama generator for values not in the table. (redaction policy schema 1.2.0)
* New `ein` filter for U.S. Employer Identification Numbers. (issue #325)
* The phone number filter takes a `region`, one or more countries for numbers without a `+` country code. (issue #308)
* The `firstName`, `surname`, `city`, `county`, `state`, and `hospital` filters take a `terms` list in place of their bundled lists. (issue #345)
* A filter strategy can set a `color` for its PDF redaction boxes, and more named and hex colors are accepted. (issue #324)
* `config.splitting.overlap` lets pieces of a split document overlap, so a value across a boundary is seen whole. (issue #310)
* `config.analysis.spanDisambiguation` lets a policy turn span disambiguation off. (issue #307)
* A filter can have an `id` that names it in logs, available as `Filter.getId()`. (issue #373)
* A policy can have a top-level `metadata` object, kept unchanged through load and save, with `Policy.getDescription()` and `setDescription()` for its `description`. (issue #375)

### Other changes

* A strategy a filter does not support is logged at `WARN` when the policy loads. The filter still falls back to `REDACT`. (issue #344)
* Phileas declares `log4j-core`, so a project depending only on Phileas no longer fails at startup with `NoSuchMethodError`. (issue #350)

## Version 4.3.0

Version 4.3.0 was not released. Its changes are in 4.4.0.

## Version 4.2.0 - June 24, 2026

Using PhiSQL 1.2.0.

* Phileas requires Java 17 instead of Java 25, so it runs in Java 17 and 21 runtimes such as OpenSearch plugins and Spark jobs. There are no API changes.
* One `PlainTextFilterService` or `PdfFilterService` can serve requests that each bring their own `ContextService` and `VectorService`, keeping its caches warm across requests. (issue #413)
* Random values for anonymization come from a `SecureRandom`, which the filter services can take in their constructors, for example from a FIPS provider. Output does not change.

## Version 4.1.0 - June 21, 2026

Using PhiSQL 1.1.0.

### Changes to detection and output

* The default PhEye label is `name` instead of `Person`, to match the `ph-eye-pii-en-*` models. Both map to `FilterType.PERSON`, and policies that set `labels` are unaffected.

### New features

* A custom `identifier` can name a built-in `validator` that each match must pass (redaction policy schema 1.1.0). The validators are `luhn`, `bic-structural`, `de-personalausweis`, `de-steuerid`, `mod11` (with `cpf` and `cnpj`), `mod97` (with `iban` and `nir`), `mod23-letter`, and `es-cif`. An unknown validator is a policy error.
* A PhEye filter can run a model locally by setting `modelPath`, with the optional `phileas-pheye-onnx` module. Without the module, such a policy fails with `MissingPhEyeProviderException`.
* `PlainTextFilterService.prepare(policy)` returns a `PreparedPolicy` that resolves a policy's filters once for repeated calls.

### Other changes

* `filter()` is safe to call concurrently on one shared service, and builds a policy's filters once.
* Bundled dictionaries are loaded once per process and shared, cutting memory when many services run on one host.
* Post-filters are cached per policy, like filters.
* A policy's cache key is computed once, on first use. Treat a `Policy` as immutable once it has been used to filter.

## Version 4.0.0 - June 10, 2026

Using PhiSQL 1.0.0.

### Breaking changes

* Phileas requires Java 25.
* `CRYPTO_REPLACE` uses AES-GCM with a random nonce per value, replacing AES-CBC with a static IV. The `iv` policy field is ignored. Values encrypted by 3.x cannot be decrypted by 4.0.0, so decrypt anything you need to recover with 3.x before upgrading.
* Encryption keys and FPE tweaks are referenced from environment variables with the `env:` prefix rather than stored in policies.
* `BloomFilterDictionaryFilter` and `SpanDisambiguationService.isEnabled()` are removed.

### Changes to detection and output

* The age filter detects spelled-out ages, such as `thirty-five years old` and `aged forty-two`.
* Exact dictionary filters match a term next to punctuation, such as `Boston` in `He visited Boston.`
* The fuzzy dictionary `sensitivity` levels are distinct: `HIGH` is exact, `MEDIUM` allows one edit, and `LOW` two. Before, `MEDIUM` and `LOW` were the same.
* `RANDOM_REPLACE` with a `CONTEXT` scope no longer leaves a token unredacted, as the text `null`, when it equals another token's replacement.
* The tracking number filter detects USPS numbers written in groups of four digits.
* `FPE_ENCRYPT_REPLACE` redacts a token it cannot encrypt, instead of failing the document.
* Span disambiguation learns only from unambiguous spans, scores correctly, and is safe under concurrency.

### New features

* A `Policy` can be created from a PhiSQL document with `Policy.fromPhiSQL(...)`. JSON policies load as before.
* The redaction policy JSON schema is published at [philterd.ai](https://philterd.ai/schemas/redaction-policy/1.0.0/schema.json) and authored in [philterd/phisql](https://github.com/philterd/phisql).
* A configurable regular expression timeout guards against catastrophic backtracking.
* `FileBasedVectorService` keeps span disambiguation's learning across restarts.

### Other changes

* Custom dictionary, identifier, and PhEye filters are cached per policy, so dictionary files are no longer re-read on each request.
* Dictionary filters use a set lookup instead of a bloom filter.
* The credit card filter no longer throws `IllegalStateException` on a number inside a Unix timestamp.

## Version 3.3.0 - April 2, 2026

* Added a UUID anonymization method ([#297](https://github.com/philterd/phileas/pull/297)) and optional custom anonymization lists for each filter ([#293](https://github.com/philterd/phileas/pull/293)).
* Moved the anonymization service to the filter strategy ([#298](https://github.com/philterd/phileas/pull/298)) and simplified how the anonymized token is retrieved ([#296](https://github.com/philterd/phileas/pull/296)).
* Allowed multiple ph-eye services in a policy ([#304](https://github.com/philterd/phileas/pull/304)) and added the filter type to the context service ([#295](https://github.com/philterd/phileas/pull/295)).
* Added the `mmmm dd yyyy` (no comma) date format ([#301](https://github.com/philterd/phileas/pull/301)).
* Replaced the faker library ([#299](https://github.com/philterd/phileas/pull/299)) and removed the hospital abbreviations filter ([#300](https://github.com/philterd/phileas/pull/300)) and the policy name ([#302](https://github.com/philterd/phileas/pull/302)).
* Fixed applying existing spans to text ([#292](https://github.com/philterd/phileas/pull/292)), fixed the `firstName.setCapitalized(true)` check only being applied to fuzzy matches ([#305](https://github.com/philterd/phileas/pull/305)), and adjusted the libphonenumber max tries ([#294](https://github.com/philterd/phileas/pull/294)).

## Version 3.2.0 - January 20, 2026

* Added support for the ph-eye medical conditions filter ([#287](https://github.com/philterd/phileas/pull/287), [#288](https://github.com/philterd/phileas/pull/288)).
* Anonymization services can now use a custom `Random` implementation ([#282](https://github.com/philterd/phileas/pull/282)), and the HTTP client can be passed in for more control ([#283](https://github.com/philterd/phileas/pull/283)).
* Fixed persons being detected as ages ([#290](https://github.com/philterd/phileas/pull/290)).
* Updated log4j to 2.25.3 ([#285](https://github.com/philterd/phileas/pull/285)).

## Version 3.1.0 - December 29, 2025

* Format-preserving encryption is now available on more filters ([#270](https://github.com/philterd/phileas/pull/270)).
* Added line and paragraph numbers to spans during PDF processing ([#273](https://github.com/philterd/phileas/pull/273), [#276](https://github.com/philterd/phileas/pull/276)) and the ability to redact previously identified spans in a PDF ([#275](https://github.com/philterd/phileas/pull/275)).
* Added a `fuzzy` option to dictionaries that enables a bloom filter ([#262](https://github.com/philterd/phileas/pull/262)).
* Switched random value generation to `SecureRandom` ([#278](https://github.com/philterd/phileas/pull/278), [#280](https://github.com/philterd/phileas/pull/280)).
* Internal refactoring: separated `PhileasFilterService` into subclasses ([#274](https://github.com/philterd/phileas/pull/274)), created an abstract filter result ([#266](https://github.com/philterd/phileas/pull/266)), removed `apply()` ([#272](https://github.com/philterd/phileas/pull/272)), and removed the alert on filter strategies ([#264](https://github.com/philterd/phileas/pull/264)).

## Version 3.0.0 - October 31, 2025

This version restructured the project for simplification — Phileas is now a single Maven module instead of multiple modules, and the `context` concept was reimagined ([#249](https://github.com/philterd/phileas/pull/249)).

* Simplified policy handling: policies are now passed as `Policy` objects and the `PolicyService` abstraction was removed ([#214](https://github.com/philterd/phileas/pull/214), [#216](https://github.com/philterd/phileas/pull/216), [#227](https://github.com/philterd/phileas/pull/227), [#236](https://github.com/philterd/phileas/pull/236)).
* Added "incremental redaction" that hashes the text after each span is applied, for both text and PDFs ([#238](https://github.com/philterd/phileas/pull/238), [#251](https://github.com/philterd/phileas/pull/251)).
* Added token counts to responses ([#244](https://github.com/philterd/phileas/pull/244)), a split service based on character count ([#241](https://github.com/philterd/phileas/pull/241)), a `skip` property on post filters ([#245](https://github.com/philterd/phileas/pull/245)), and the ability to apply previously identified spans to text ([#254](https://github.com/philterd/phileas/pull/254)).
* Changed the condition operator `=>` to the more common `>=` ([#248](https://github.com/philterd/phileas/pull/248)).
* Fixed invalid IBAN codes being returned ([#250](https://github.com/philterd/phileas/pull/250)) and a hardcoded ph-eye filter type ([#247](https://github.com/philterd/phileas/pull/247)).
* Removed the document ID ([#253](https://github.com/philterd/phileas/pull/253)), sentiment detection ([#231](https://github.com/philterd/phileas/pull/231)), built-in metrics ([#225](https://github.com/philterd/phileas/pull/225)), and various unused code and dependencies.
* Renamed the Response classes to Result and reorganized packages ([#257](https://github.com/philterd/phileas/pull/257)).

## Version 2.12.3 - May 29, 2025

* Fixed the HTTP connection to ph-eye being closed after each request ([#212](https://github.com/philterd/phileas/pull/212)).

## Version 2.12.2 - May 27, 2025

* Artifacts are now published to Maven Central ([#209](https://github.com/philterd/phileas/pull/209)).
* Consolidated the caches ([#202](https://github.com/philterd/phileas/pull/202)) and replaced retrofit with Apache HttpComponents ([#205](https://github.com/philterd/phileas/pull/205)).
* Removed the `domain` property from policies ([#207](https://github.com/philterd/phileas/pull/207)) and fixed the `SAME` value ([#201](https://github.com/philterd/phileas/pull/201)).

## Version 2.12.1 - March 24, 2025

* Fixed the duplicate span check for filter priority ([#195](https://github.com/philterd/phileas/pull/195)).

## Version 2.12.0 - March 20, 2025

* Added a filter `priority` ([#195](https://github.com/philterd/phileas/pull/195)) and a per-filter `windowSize` ([#194](https://github.com/philterd/phileas/pull/194)).
* Added an option to validate zip codes ([#193](https://github.com/philterd/phileas/pull/193)) and updated the zip code population data to the 2020 census ([#192](https://github.com/philterd/phileas/pull/192)).

## Version 2.11.0 - March 3, 2025

* PDF redaction improvements ([#186](https://github.com/philterd/phileas/pull/186)).
* Changed the behavior for zip codes that don't exist ([#189](https://github.com/philterd/phileas/pull/189)).
* Ignored words are now checked with a bloom filter ([#191](https://github.com/philterd/phileas/pull/191)).

## Version 2.10.0 - January 6, 2025

* Replaced the Lucene-based dictionary filter with a fuzzy dictionary filter ([#185](https://github.com/philterd/phileas/pull/185)).
* Added a truncation filter strategy for all filters ([#180](https://github.com/philterd/phileas/pull/180)) and the ability to output the replacement value on PDFs ([#179](https://github.com/philterd/phileas/pull/179)).
* Updated PDFBox to 3.0 ([#177](https://github.com/philterd/phileas/pull/177)) and fixed the policy service being hardcoded to "local" ([#178](https://github.com/philterd/phileas/pull/178)).
* Removed the guava ([#172](https://github.com/philterd/phileas/pull/172)) and commons-csv ([#174](https://github.com/philterd/phileas/pull/174)) dependencies, and `FilterResponse` is no longer a final record class ([#166](https://github.com/philterd/phileas/pull/166)).

## Version 2.9.1 - November 20, 2024

* Fixed `LineWidthSplitService` using a new line separator instead of a space ([#163](https://github.com/philterd/phileas/issues/163)).
* An empty list of spans from ph-eye no longer indicates failure ([#162](https://github.com/philterd/phileas/issues/162)).
* Added a default `PhEyeConfiguration` value so filters do not have to provide one ([#161](https://github.com/philterd/phileas/issues/161)).

## Version 2.9.0 - November 19, 2024

* More in-depth regex checking on credit cards based on BIN ([#152](https://github.com/philterd/phileas/pull/152)).
* Fixed concurrent modification issues ([#148](https://github.com/philterd/phileas/pull/148)) and failing tests on Windows ([#160](https://github.com/philterd/phileas/pull/160)).
* Upgraded ANTLR to 4.13.2 ([#150](https://github.com/philterd/phileas/pull/150)) and cleaned up dependencies ([#156](https://github.com/philterd/phileas/pull/156), [#158](https://github.com/philterd/phileas/pull/158)).

## Version 2.8.0 - September 25, 2024

* Incorporated ph-eye as a replacement for the PersonsV1 filter ([#144](https://github.com/philterd/phileas/issues/144)).
* Changed the default `ner.endpoint` value to `ph-eye:18080` ([#143](https://github.com/philterd/phileas/issues/143)).

## Version 2.7.1 - September 25, 2024

* Fixed span start positions not being adjusted based on previous replacements, a regression introduced in 2.7.0 ([#145](https://github.com/philterd/phileas/issues/145)).

## Version 2.7.0 - September 4, 2024

* Added the MASK filter strategy ([#105](https://github.com/philterd/phileas/pull/105)).
* Improved performance of email address detection ([#132](https://github.com/philterd/phileas/pull/132)) and added an optional check that email addresses have a valid TLD ([#135](https://github.com/philterd/phileas/pull/135)).
* Credit card improvements: a flag to ignore credit-card-like numbers in Unix timestamps ([#137](https://github.com/philterd/phileas/pull/137)) and reduced confidence when a credit card span is bordered by dashes ([#142](https://github.com/philterd/phileas/pull/142)).
* Spans are now placed into the applied and identified lists appropriately ([#127](https://github.com/philterd/phileas/pull/127)).
* Removed the metrics service implementation ([#133](https://github.com/philterd/phileas/pull/133)) and fixed the EOL handling in the ANTLR grammar for conditions ([#136](https://github.com/philterd/phileas/pull/136)).

## Version 2.6.0 - July 2, 2024

* PHL-313 - Remove OWNER project fork for managing application properties
* PHL-312 - Add death date detection similar to the birthdate detection
* PHL-312 - Add a new condition comparator for “IS NOT” so you can say date filter strategy "IS NOT birthdate" or "IS NOT deathdate"
* PHL-311 - Return the probabilities of sentiment and offensiveness in addition to the predicted categories
* [#101](https://github.com/philterd/phileas/issues/101) - Dependency version updates.

## Version 2.5.0 - November 19, 2023

* PHL-309 - Load OpenNLP models from the classpath by default
* PHL-308 - Add sentiment as a condition

## Version 2.4.0 - October 17, 2023

* PHL-306 - Rename "filter profile" to "policy"
* PHL-305 - Allow dates to be shifted by a random value
* PHL-304 - Skip onnx runtime tests on OSX

## Version 2.3.0 - September 17, 2023

* PHL-277 - Combine PDFs image into a new PDF
* PHL-264 - Bring back Flair as PersonsV1 filter

## Version 2.2.0 - August 14, 2023

* PHL-277 - Combine PDFs image into a new PDF - **05/Sep/23 12:27** - Today 1:37
* PHL-264 - Bring back Flair as PersonsV1 filter

## Version 2.1.0 - May 16, 2023

* PHL-261 - Incorporate a sentence detector into the NER
* PHL-260 - Switch to Apache OpenNLP 2.0 instead of using ONNX Runtime directly
* PHL-259 - Allow for reading encryption values from environment variables
* PHL-258 - Implement format-preserving encryption

## Version 2.0.0 - February 5, 2022

* PHL-254 - Remove splitting capability
* PHL-251 - Replace phileas-ner with Java ONNX service

## Version 1.12.2 - December 20, 2021

* PHL-249 - Upgrade log4j to 2.16.0

## Version 1.12.1 - December 14, 2021

* PHL-249 - Upgrade log4j to 2.16.0

## Version 1.12.0 - December 14, 2021

* PHL-248 - Upgrade log4j to 2.15.0
* PHL-246 - Remove store from FilterService
* PHL-245 - Add S3 key to S3FilterProfileService
* PHL-244 - Allow user to set bounding boxes for PDF redaction
* PHL-243 - Allow for combining filter profiles per request
* PHL-242 - A date filter test is failing due to mid-month
* PHL-239 - Support dates like Aug. 31, 2020
* PHL-238 - Support ages like: 61 y/o
* PHL-233 - Filter profiles reference environment variable values
* PHL-227 - Support currency such as $.50
* PHL-173 - 9 digit zip codes without a delimiter are not found - Improvement

## Version 1.11.0 - June 7, 2021

* PHL-226 - Add currency filter
* PHL-222 - Add bank routing number filter
* PHL-218 - Add document analysis prior to filtering
* PHL-211 - Encapsulate the constructor arguments to the filters

## Version 1.10.0 - March 23, 2021

* PHL-217 - Change redisson delete to delete by index
* PHL-216 - Update project dependencies
* PHL-208 - Redact multiple occurrences of same span in line in PDF - Bug
* PHL-207 - Improve date year validation
* PHL-204 - Date "July 3, 2012" is not being identified - Bug
* PHL-201 - Add domain property to filter profile
* PHL-200 - Add properties to the filter profile to enable/disable post filters
* PHL-198 - Add property to NER filter to set a confidence threshold
* PHL-197 - Add function to return Span as a CSV
* PHL-196 - Create spans from LAPPS JSON
* PHL-195 - Include JPEG processing libraries for PDF extraction
* PHL-187 - PostFilter classes with empty constructors should be singletons
* PHL-183 - Adjust phone number confidence based on pattern
* PHL-162 - Fix RELATIVE date filter strategy for "October 2009" date

## Version 1.9.0 - January 19, 2021

* PHL-188 - Add street address filter
* PHL-184 - Remove new line characters from spans
* PHL-179 - Lowercase names in first name index
* PHL-178 - Surname filter tests aren't finding anything
* PHL-177 - Identify physician names
* PHL-176 - IDENTIFIER filter is finding just capitalized words
* PHL-175 - Add support for age format "64-year-old"
* PHL-174 - Ages should not identify "10 years"
* PHL-171 - Add redaction color for PDF
* PHL-169 - Add PDF document processing
* PHL-166 - Add redaction method to leave the last four digits
* PHL-165 - Redact dates to just the 4 digit year
* PHL-163 - Handle dates like 09-2021
* PHL-161 - Fix logger class names in date filter and identifier filter
* PHL-160 - Add optional period in ages
* PHL-159 - Increase ner.timeout.sec to a large value
* PHL-158 - Set -1 to split threshold to set no limit
* PHL-157 - Resolve NPEs with dictionary filter
* PHL-4 - Shift dates by some time period

## Version 1.8.0 - November 1, 2020

* PHL-155 - Maintain metrics on individual filter performance times
* PHL-148 - Read list of filter ignored terms from a file

## Version 1.7.0 - September 21, 2020

* PHL-154 - Add Prometheus monitoring endpoint
* PHL-152 - Add detect() method to filters
* PHL-151 - Make filter ignore lists be not case-sensitive
* PHL-150 - BloomDictionaryFilter needs to support phrases and not just words
* PHL-149 - Fix IBAN code validation - Bug
* PHL-147 - Allow for ignoring based on patterns
* PHL-146 - Allow timeout between Philter and Philter NER to be customizable
* PHL-145 - Split large text into multiple pieces
* PHL-141 - Read list of globally ignored words from a file
* PHL-140 - Add classification condition to IdentifierFilterStrategy
* PHL-139 - Allow spaces in IBAN codes

## Version 1.6.0 - June 8, 2020

* PHL-143 - Fix spans not going to the store - Bug
* PHL-142 - Add PhileasSystemLoader to OWNER
* PHL-137 - Create filter for mailing tracking numbers
* PHL-136 - Replace DropWizard metrics with micrometer
* PHL-135 - Change date parsing to use year instead of year of era - Improvement
* PHL-134 - Fix filter type for Mac address - Bug
* PHL-133 - Fix case sensitivity check for ignored terms - Bug
* PHL-132 - Fix credit card validation - Bug
* PHL-131 - Upgrade to JUnit 5
* PHL-129 - Change "label" to "classification" - Improvement
* PHL-128 - Fix ignore check for LuceneDictionaryFilter - Bug
* PHL-127 - Add fuzzy property to custom dictionary filter to trigger a bloom filter
* PHL-126 - Allow custom dictionaries to read terms from a file
* PHL-125 - Add tests for all FilterStrategy classes
* PHL-124 - Add condition for checking classification of a span
* PHL-123 - Expand US passport regex to only include valid first two digits
* PHL-122 - Fix mac address filter strategy assignment
* PHL-121 - Add option to disable metrics printed to the console
* PHL-120 - Set contextual words for each regex filter
* PHL-118 - Wrap regular expression patterns into an object

## Version 1.5.0 - April 30, 2020

* PHL-98 - Make cache generic and use cache for filter profiles
* PHL-97 - Incorporate the S3FilterProfileService into Phileas
* PHL-69 - Create "Section" filter that removes between start and end tags

## Version 1.4.0 - April 9, 2020

* PHL-96 - Upgrade libphonenumber to 8.12.1
* PHL-95 - Add token condition to NerFilterStrategy
* PHL-93 - Presence of a confidence condition on a phone number filter strategy causes the text to not be redacted
* PHL-92 - The token condition specifies quotes twice
* PHL-89 - Add detection framework
* PHL-87 - Drop ignored spans before overlapping spans
* PHL-86 - Use "input" and "token" consistently
* PHL-85 - StateAbbreviationFilter is making a span with the input and not the state
* PHL-84 - Capture a span's window when creating a span

## Version 1.3.1 - February 23, 2020

* PHL-82 - Allow client to set document ID
* PHL-78 - Switch to Java 11
* PHL-76 - Support credit card numbers with dashes
* PHL-75 - Add support for TIN to SsnFilter
* PHL-74 - Add filter for MAC addresses
* PHL-73 - Add a redaction option for a crypto value
* PHL-71 - Add replacement template value for the token
* PHL-70 - Add filter condition based on context

## Version 1.3.0 - January 27, 2020

* PHL-68 - When there are no strategies just redact
* PHL-67 - Don't identify "may" as a date
* PHL-66 - Check filter profile delete status
* PHL-65 - Span text should not end with a period or a space
* PHL-64 - Add regex for URLs containing IP addresses instead of domain name
* PHL-62 - Add option to URL filter to require http(s) protocol or www
* PHL-59 - Improve performance by tuning PyTorch filter client
* PHL-58 - Generate document ID based on input hash
* PHL-56 - Don't throw NPE when Philter-NER throws an error

## Version 1.2.0 - January 16, 2020

* PHL-55 - Fix issue where NER conditions are not being applied to NER spans
* PHL-54 - Add filter profile option to remove punctuation
* PHL-53 - Release 1.2.0
* PHL-52 - Move Status class from Phileas to Philter
* PHL-50 - Offer encrypted connections to Redis
* PHL-47 - Add enabled property to filter types in filter profile
* PHL-46 - Add option to require dates to be valid dates
* PHL-42 - Add option to find invalid credit cards
* PHL-35 - Add ignore lists specific to individual filters
* PHL-33 - Test multiple identifiers in a filter profile

## Version 1.1.0 - December 14, 2019

* PHL-41 - Fix replacement checks in strategies
* PHL-39 - Allow for the filters to be reloaded at runtime
* PHL-38 - Don't use spring boot for dependency management
* PHL-36 - Integrate Philter Profile Registry into Phileas
* PHL-34 - Make store implementation for Elasticsearch
* PHL-32 - In IdentifierFilter fix the name/label assignment
* PHL-31 - Automatically set Lucene distance based on the string length
* PHL-30 - Add ignore lists to filter profile schema
* PHL-29 - Include item text in Span
* PHL-24 - Allow for custom dictionary lookup in filters
* PHL-23 - Get philter-ner endpoint from Philter
* PHL-21 - Add filter profile schema
* PHL-19 - Provide an enhanced response to describe how the spans were found/removed
* PHL-18 - Set default values for filter profile fields
* PHL-16 - Report metrics per individual filter type
* PHL-15 - Add metrics prefix property
* PHL-13 - Do not require filter profile name for StaticFilterProfileService
* PHL-3 - Apply sensitivity level to NER entities

## Version 1.0.1 - October 17, 2019

* PHL-11 - Fix issue where spans aren't getting applied - Bug
* PHL-10 - Remove unneeded guava dependency
* PHL-9 - Add license information to poms

## Version 1.0.0 - October 06, 2019

Initial release.

* PHL-7 - RedisAnonymizationCacheService needs containsValue implemented
* PHL-5 - Allow Identifier filters to specify regex
