# Person's Names (NER)

## Filter

This filter identifies Person's names based on natural language processing (NLP) and named-entity recognition (NER) in
text.

### Required Parameters

This filter requires the connection properties for the ph-eye service in a `phEyeConfiguration` object:

| Parameter  | Description                                                       | Default Value             |
|------------|-------------------------------------------------------------------|---------------------------|
| `endpoint` | The ph-eye service endpoint.                                      | The `PHEYE_ENDPOINT` environment variable, or `http://philter-ph-eye-1:5000/` when it is not set. |
| `timeout`  | The ph-eye service connection timeout in seconds.                 | `600`                     |
| `labels`   | A comma-separated list of labels supported by the ph-eye service. The default `ph-eye-pii-en-*` models are trained on the `name` label; both `name` and `Person` are recognized as person names. | `name`                  |

### Optional Parameters

| Parameter               | Description                                                                                                                                                                                                  | Default Value                                            |
|-------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|
| `removePunctuation`     | When set to true, punctuation will be removed prior to analysis.                                                                                                                                             | `false`                                                  |
| `phEyeFilterStrategies` | A list of filter strategies.                                                                                                                                                                                 | None                                                     |
| `bearerToken`           | A bearer token for the Ph-Eye service, sent to `endpoint` in an `Authorization` header. When not set, the `PHEYE_BEARER_TOKEN` environment variable is used, but only when `endpoint` is left out or is the same as `PHEYE_ENDPOINT` (or its default when not set), ignoring a trailing slash. A policy that names a different endpoint sends no token unless it sets `bearerToken`. | None                                                     |
| `modelPath`             | Path to a local GLiNER model directory for on-device inference. When set, detection runs locally instead of calling the remote `endpoint`. See [Local inference](#local-inference) below.                     | None                                                     |
| `threshold`             | For local inference, the confidence a detection of a label without its own value in `thresholds` must score above. Ignored by the remote service. See [Thresholds](#thresholds) below.                 | `0.5`                                                    |
| `thresholds`            | The confidence a detection must score above, per label, such as `{"name": 0.3}`. Labels match regardless of case. A label's value applies whether it is above or below `threshold`. See [Thresholds](#thresholds) below. | None                                                     |
| `enabled`               | When set to false, the filter will be disabled and not applied                                                                                                                                               | `true`                                                   |
| `ignored`               | A list of terms to be ignored by the filter.                                                                                                                                                                 | None                                                     |
| `windowSize`            | Sets the size of the window (in terms) surrounding a span to look for contextual terms. If set, this value overrides the value of `span.window.size` in the configuration.                                   | The value of `span.window.size` which is by default `5`. |
| `priority`              | The priority (integer) of this filter. Valid values are any positive integer, where a higher value indicates a higher priority. Priority is used for tie-breaking when two spans may be otherwise identical. | `0`                                                      |

### Filter Strategies

The filter may have zero or more filter strategies. When no filter strategy is given the default strategy of `REDACT` is
used. When multiple filter strategies are given the filter strategies will be applied in as they are listed.
See [Filter Strategies](#filter-strategies) for details.

| Strategy              | Description                                               |
|-----------------------|-----------------------------------------------------------|
| `REDACT`              | Replace the sensitive text with a placeholder.            |
| `MASK`                | Replace each character of the sensitive text with a mask character (`*` by default).                                |
| `TRUNCATE`            | Replace all but a few characters of the sensitive text with a truncation character (`*` by default).                |
| `ABBREVIATE`          | Replace a person's name with its initials (for example, `George Washington` becomes `GW`).                          |
| `RANDOM_REPLACE`      | Replace the sensitive text with a similar, random value.  |
| `STATIC_REPLACE`      | Replace the sensitive text with a given value.            |
| `CRYPTO_REPLACE`      | Replace the sensitive text with its encrypted value.      |
| `HASH_SHA256_REPLACE` | Replace the sensitive text with its SHA256 hash value.    |
| `HMAC_SHA256_REPLACE` | Replace the sensitive text with its keyed HMAC-SHA256 hash. See [HMAC_SHA256_REPLACE](../../filter_strategies.md#hmac). |
| `FPE_ENCRYPT_REPLACE` | Replace the sensitive text with a value generated by [format-preserving encryption](../../filter_strategies.md#fpe) (FPE) |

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
      "pheyes": [
        {
          "phEyeConfiguration": {
              "endpoint": "http://localhost:18080"
          },
          "phEyeFilterStrategies": [
             {
                "strategy": "REDACT",
                "redactionFormat": "{{{REDACTED-%t}}}"
             }
          ]
        }
      ]
   }
}
```

## Spans

A span the filter reports has the filter type `person` when the model's label is `name` or `Person`,
ignoring case, and `other` for any other label. A span's classification is the model's label, as the
model returned it, for spans from the PhEye service and from a local model alike. A span from a model
run with `"labels": ["hospital"]` therefore has the type `other` and the classification `hospital`, so
a caller can tell what the model found. In a `REDACT` strategy's `redactionFormat`, `%t` prints the
label in lower case. A filter with no strategies redacts with the label in the same way, so a `name` span
becomes `{{{REDACTED-name}}}` whether or not the policy lists a `REDACT` strategy.

## Different strategies for different labels

`pheyes` is a list, and each entry has its own `labels` and strategies. To treat labels differently, give each
label its own entry. This policy writes `[NAME]` for person names and replaces locations with `<location>`:

```
{
   "identifiers": {
      "pheyes": [
         {
            "phEyeConfiguration": {
               "labels": ["name"]
            },
            "phEyeFilterStrategies": [
               {
                  "strategy": "REDACT",
                  "redactionFormat": "[NAME]"
               }
            ]
         },
         {
            "phEyeConfiguration": {
               "labels": ["location"]
            },
            "phEyeFilterStrategies": [
               {
                  "strategy": "STATIC_REPLACE",
                  "staticReplacement": "<location>"
               }
            ]
         }
      ]
   }
}
```

Each entry runs the model over the text on its own, so two entries take about twice as long as one entry with both
labels.

## Using your own model

A `pheyes` entry can use a model other than the published ph-eye models in two ways:

* **A GLiNER model, run locally.** Point `modelPath` at the model's directory. Any GLiNER model in the layout
  described in [Local inference](#local-inference), such as one fine-tuned for a domain, can be used.
* **Any model behind an HTTP service.** Point `endpoint` at a service that implements the ph-eye API:
  `POST /find`, which takes the text, the labels, and a threshold and returns each entity's offsets, label, and
  score. `GET /model` gives the most words the model examines in one call and the most words one entity can cover;
  without it, Phileas sends windows of 256 words, as described in [Long text](#long-text). The API is described in
  the [ph-eye documentation](https://philterd.github.io/ph-eye/usage/). The service can be written in any language
  or framework.

Entries for your models run alongside the policy's other filters. Where spans overlap, the one with the higher
confidence is kept, and `priority` decides between spans that are otherwise equal.

## Thresholds

A detection is kept only when its score is above its label's threshold. A label's value in `thresholds`
(on the filter, not in `phEyeConfiguration`) applies to that label, matched regardless of case, whether
it is above or below `threshold`.

With local inference, a label without its own value uses `phEyeConfiguration`'s `threshold` (`0.5` by
default). The model is given the lowest threshold of the requested labels, so it does not drop a
detection that a label's threshold would keep.

With the remote service, `threshold` is not used. Phileas sends the lowest value in `thresholds` for the
requested labels with each request, so the service returns detections down to that value, and then
applies each label's value to them. A label without its own value keeps the model's own cutoff, as does
every label when `thresholds` is not set.

The remote service applies one threshold to every label in a request. When a policy requests labels
with different values, or some labels without one, every label is detected down to the lowest value
sent. Phileas applies each label's own value afterwards, but a label without one keeps detections down
to that lowest value instead of the model's cutoff. To keep the model's cutoff for such a label, detect
it with a separate `pheyes` filter, or give it its own value.

This policy keeps name detections scoring above 0.3 from a local model, and other labels above 0.5:

```
{
   "identifiers": {
      "pheyes": [
        {
          "phEyeConfiguration": {
              "modelPath": "/models/ph-eye-pii-en-small"
          },
          "thresholds": {
              "name": 0.3
          },
          "phEyeFilterStrategies": [
             {
                "strategy": "REDACT"
             }
          ]
        }
      ]
   }
}
```

## Local inference

By default the filter calls a remote Ph-Eye service over HTTP at its `endpoint`. It can instead run a
GLiNER model on-device by setting `modelPath` on the `phEyeConfiguration` to a local model directory
(the ONNX model, the tokenizer, and `gliner_config.json`). When `modelPath` is set, detection runs
locally and the `endpoint` is not used. See [Thresholds](#thresholds) for the confidence a detection
must score.

Local inference is provided by the optional
[`phileas-pheye-onnx`](../../../local_inference/index.md) module (ONNX Runtime), which
is not a dependency of `ai.philterd:phileas`. Add it to your build to enable local inference. If `modelPath`
is set but that module is not on the classpath, Phileas fails fast while the policy's filters are
built (for example when you call `prepare(policy)`, or on the first `filter()` call for the policy),
rather than silently falling back to the remote service or failing part-way through a document. The
failure is a `MissingPhEyeProviderException` with a logged error naming the missing
`phileas-pheye-onnx` dependency, so loading the policy up front surfaces the problem before any text
is processed.

```
{
   "identifiers": {
      "pheyes": [
        {
          "phEyeConfiguration": {
              "modelPath": "/models/ph-eye-pii-en-small"
          },
          "phEyeFilterStrategies": [
             {
                "strategy": "REDACT",
                "redactionFormat": "{{{REDACTED-%t}}}"
             }
          ]
        }
      ]
   }
}
```

## Long text

A PhEye model examines at most a fixed number of words in one call, its `max_len` (512 for the
`ph-eye-pii-en-*` models), and ignores the rest. The filter divides longer text into overlapping
windows that each fit, detects in each, and reports every span once with offsets into the whole text,
so a name anywhere in the text is examined. Words are counted as the model counts them, so each
punctuation mark is a word. Text that fits is sent in one call, as it is.

The window size comes from the model. A local model's `max_len` is read from its `gliner_config.json`.
The remote PhEye service's limit is read from its `/model` endpoint when the filter is first used, and
kept for as long as the filter. The service also windows the text it receives by its own limit, so a
limit that changes afterwards does not cause text to go unexamined. A service without a usable
`/model`, such as one before ph-eye 1.4.0, is sent windows of 256 words, below the smallest limit of the
published ph-eye models; when the request fails or the service answers with a server error, 256 words
are used and `/model` is asked again a minute later. Windows overlap by at least 64 words, and by
at least twice the longest span the model reports, so a name at a window's edge is found whole by one
window. No policy setting is needed. A policy's [text splitting](../../filter_policies.md#splitting-large-documents) is separate
and still applies: a PhEye filter divides each piece it receives the same way.

When the PhEye service cannot be reached, or answers with an error status, filtering throws
`PhEyeUnavailableException`. Its `getEndpoint()` names the service; its message does not, so it can be
shown to a caller.
