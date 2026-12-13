## Summary

<!-- What this pull request changes, and the issue it addresses (Closes #...). -->

## Behavior changes

<!--
Required. Phileas is used to redact real documents, and users expect the same input and policy to give the same
output after an upgrade. List every change to what is detected or how it is redacted: spans found or no longer
found, span boundaries, types, classifications, confidences, and replacements. For each, give an input, the output
before and after, and why the change is right (link the issue that calls for it).

Write "None" if nothing changes. If you modified, deleted, or renamed an existing test, explain each one here and add
the changes-existing-tests label. See "Changing detection or redaction" in CONTRIBUTING.md.
-->

## Checklist

- [ ] New behavior has tests, and no existing test was changed (or each change is explained above and the pull request has the `changes-existing-tests` label).
- [ ] Each behavior change is in `RELEASE_NOTES.md`, as a change for existing policies with a before and after example.
- [ ] The documentation under `docs/docs/` is updated for any change in behavior or options.
- [ ] A change to a filter shared with phileas-python and phileas-dotnet has a phileas-conformance case or an issue for one.
