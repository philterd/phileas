# Email Addresses

## Filter

This filter identifies email addresses such as `john.fake.address@hotmail.com` in text.

The filter recognizes common forms of email address. It does not implement the full address grammar of RFC 5321, so some
forms the standard allows are not identified: a quoted local part that contains a space or follows a space, such as
`"john doe"@example.com`; and a domain with no dot, such as `user@localhost`. With `onlyStrictMatches` set to `false`, a local part is matched only after its
last character other than a letter, digit, underscore, dot, or hyphen, so the `jo+` of `jo+tag@example.com` is not
redacted. Addresses with non-ASCII characters are not identified in full either.

### Address Literals

An address can have an address literal in brackets in place of a domain. With `onlyStrictMatches` set to
`true`, the default, the filter identifies these:

| Literal | Example |
|---------|---------|
| An IPv4 address | `x@[192.168.0.1]` |
| An IPv6 address, after `IPv6:` | `x@[IPv6:2001:db8::1]` |
| A general literal: a tag of letters, digits, and hyphens, a colon, and content | `x@[tag:content]` |

The content after the colon can be any printable ASCII characters except a space, `[`, `\`, and `]`. It is not checked to
be a valid IPv6 address. An IPv6 address without the `IPv6:` tag, such as `x@[::1]`, is not an address literal in RFC
5321, but one that starts with a group, such as `x@[2001:db8::1]`, is identified as a general literal.

With `onlyStrictMatches` set to `false`, no address literal is identified, so an address such as `x@[192.168.0.1]` is left
in the output.

An address literal has no top-level domain, so with `onlyValidTLDs` set to `true` these addresses are not identified.

### Address Length Limits

RFC 5321, the standard for sending email, limits the local part of an address (the part before the `@`) to 64
characters (section 4.5.3.1.1). This filter follows that limit: a match must start within the 64 characters before the
`@`.

The limit is there for speed. Without it, every position in a long run of dot-separated parts, such as
`ab.ab.ab...` repeated many thousands of times, starts a match attempt that scans to the end of the run. The time grows
with the square of the run's length, and on a long enough run, matching exceeds the regex time budget and the whole
document is refused, including any address elsewhere in it. With the limit, each attempt stops within 64 characters,
and such a document is filtered.

An address whose local part is within the limit is matched as before. An address with a longer local part, which RFC
5321 does not allow, is matched differently:

| Text | Matched |
|------|---------|
| 64 letters followed by `@example.com` | The whole address. |
| 70 letters followed by `@example.com` | Nothing. A match can start only at a word boundary, and there is none in the last 64 characters before the `@`. |
| `ab.ab.ab...ab@example.com`, with a local part longer than 64 characters | The address from the first word boundary within its last 64 characters, such as the start of a dot-separated part. The beginning of the local part is not redacted. |

With `onlyStrictMatches` set to `false`, a domain is also matched only up to 127 labels (the parts between dots), the
most a domain name can have under its 255-character limit. A domain with more labels is matched through its 127th
label.

These limits change only what is matched for addresses longer than the standard allows. If your documents can contain
such text, validate the filter's output against your own data.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter                      | Description                                                                                                                                                                                                  | Default Value                                            |
|--------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `emailAddressFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `enabled`                      | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`                      | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `onlyStrictMatches`            | When set to false, the pattern for identifying email addresses will be relaxed. Filtered email addresses will have a lower confidence, but filter performance will increase.                                 | `true`                                                   |
| `onlyValidTLDs`                | When set to true, only email addresses that end in a registered top-level domain are filtered. The top-level domain is compared without regard to case, as domain names are not case-sensitive, so `PAT@EXAMPLE.COM` and `pat@Example.Com` are filtered. | `false`                                                  |
| `windowSize`                   | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`                     | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given, the filter strategies will be applied in order as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                              |
|-----------------------|----------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.           |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `TRUNCATE`            | Replace all but a few characters of the sensitive text with a truncation character (`*` by default).                |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value. |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.           |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.     |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.   |
| `HMAC_SHA256_REPLACE` | Replace the sensitive text with its keyed HMAC-SHA256 hash. See [HMAC_SHA256_REPLACE](../../filter_strategies.md#hmac). |
| `FPE_ENCRYPT_REPLACE` | Replace the sensitive text with a value generated by [format-preserving encryption](../../filter_strategies.md#fpe) (FPE) |
| `LAST_4`              | Replace the sensitive text with just the last four letters or digits of the text.                                   |

### Conditions

Each filter strategy may have one condition. See [Conditions](#conditions) for details.

| Conditional  | Description                                                              | Operators                          |
|--------------|--------------------------------------------------------------------------|------------------------------------|
| `TOKEN`      | Compares the value of the sensitive text.                                | `==`, `!=`, `startswith`           |
| `CONTEXT`    | Compares the filtering context.                                          | `==` , `!=`                        |
| `CONFIDENCE` | Compares the confidence in the sensitive text against a threshold value. | `<` , `<=`, `>` , `>=`, `==`, `!=` |

## Example Policy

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
   }
}
```
