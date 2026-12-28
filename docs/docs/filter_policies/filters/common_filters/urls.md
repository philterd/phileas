# URLs

## Filter

This filter identifies URLs such as `myhomepage.com`, `http://myhomepage.com/folder/page.html`, and
`www.myhomepage.com/folder/page.html` in text.

### What Is Matched

| Part        | Accepted                                                                                                                       |
|-------------|--------------------------------------------------------------------------------------------------------------------------------|
| Scheme      | `http`, `https`, `ftp`, `ftps`, `sftp`, `ws`, and `wss`, followed by `://`, in any case.                                       |
| Credentials | `user@` or `user:password@` after the scheme, such as `https://user:pass@example.com/x`. They are part of the match, so the password is replaced with the rest of the URL. |
| Host        | A domain name whose labels are letters in any script or digits, separated by `.` or `-`, such as `bücher.example`, ending in a top-level domain of 2 to 63 letters, such as `example.co.uk` or `example.photography`; an IPv4 address; or an IPv6 address, bracketed when it has a port. |
| Port        | `:` followed by 1 to 5 digits.                                                                                                 |
| Path        | `/` followed by a path, query, and fragment, as described below.                                                               |

A domain name is never matched in part: a top-level domain followed by a letter or digit is not matched, so a word such as
`example.c` or a domain with a top-level domain longer than 63 letters is not detected.

Credentials are recognized only after a scheme. Without one, `user@example.com` is an email address, not a URL.

### Confidence

A URL with a scheme or `www.`, or whose host is an IP address, has a confidence of `0.8`. A bare domain name, detected only
when `requireHttpWwwPrefix` is `false`, has a confidence of `0.1`, since text such as `end.Then` has the same form. A
[contextual term](../../filters.md) near the URL, such as `website`, raises either by `0.05`.

### Where a URL Ends

A URL ends at whitespace, at the end of the input, or at a run of trailing punctuation. Sentence
punctuation and closing delimiters (`.` `,` `;` `:` `!` `?` `"` `'` `)` `]` `}` `>`) are not part of
a URL when they are the last characters before whitespace or the end of the input, so
`See http://example.com/page.` matches `http://example.com/page`. The same characters within a path,
query, or fragment are kept, so `http://example.com/a/b.html`, `http://example.com/s?q=1,2`, and
`http://example.com/p#frag.x` each match in full. Because a URL also ends at whitespace, a match
never runs into the following sentence.

A regular expression cannot balance delimiters, so a closing delimiter always ends the match. A URL
whose path legitimately contains one, such as `https://en.wikipedia.org/wiki/Foo_(bar)`, is matched
up to but not including it.

### Required Parameters

This filter has no required parameters.

### Optional Parameters

| Parameter              | Description                                                                                                                                                                                                  | Default Value                                            |
|------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `urlFilterStrategies`  | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `enabled`              | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`              | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `requireHttpWwwPrefix` | When set to true, only URLs that begin with a scheme, such as `https://`, or with `www.` will be filtered. When false, a bare domain name such as `example.com` is also filtered.| `true`                                                   |
| `windowSize`           | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`             | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in order as they are listed.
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
      "url": {
         "requireHttpWwwPrefix": true,
         "urlFilterStrategies": [
            {
               "strategy": "REDACT",
               "redactionFormat": "{{{REDACTED-%t}}}"
            }
         ]
      }
   }
}
```
