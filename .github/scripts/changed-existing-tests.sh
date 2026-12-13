#!/usr/bin/env bash
#
# Lists the existing test files and test resources a pull request modifies, deletes, or renames, and fails unless
# the pull request carries the changes-existing-tests label. A change to an existing test can hide a change in what
# Phileas detects or how it redacts, so it has to be declared and explained in the pull request.
#
# Usage: changed-existing-tests.sh [base]   (base defaults to HEAD^1, the base side of the pull request's merge commit)
# Environment: HAS_LABEL=true when the pull request has the label.

set -euo pipefail

BASE="${1:-$(git rev-parse HEAD^1)}"
SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/stdout}"
LABEL="changes-existing-tests"

CHANGED="$(git diff --name-status --diff-filter=MDR "$BASE" HEAD -- 'src/test/*' '*/src/test/*')"

if [ -z "$CHANGED" ]; then
    echo "No existing test or test resource is changed." >> "$SUMMARY"
    exit 0
fi

{
    echo "### Existing tests changed by this pull request"
    echo
    echo '```'
    echo "$CHANGED"
    echo '```'
} >> "$SUMMARY"

if [ "${HAS_LABEL:-false}" != "true" ]; then
    echo "::error::This pull request changes existing tests. Explain each change under 'Behavior changes' in the description; a maintainer then adds the $LABEL label."
    exit 1
fi

echo "The $LABEL label is present: review each change under 'Behavior changes' in the description." >> "$SUMMARY"
