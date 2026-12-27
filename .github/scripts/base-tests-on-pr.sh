#!/usr/bin/env bash
#
# Runs the base branch's version of every existing test class a pull request modifies or deletes against the pull
# request's code. A failure is a change in behavior that the pull request's edit to the test would otherwise hide.
#
# With APPROVED=true (the pull request has the behavior-change-approved label, which only maintainers can set), the
# failures are still listed in the summary, but the script passes: a maintainer has read them and accepts each one.
#
# Usage: base-tests-on-pr.sh [base]   (base defaults to HEAD^1, the base side of the pull request's merge commit)
# Run from the repository root, on the pull request's merge commit. It changes the working tree.

set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
BASE="${1:-$(git rev-parse HEAD^1)}"
SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/stdout}"
MVN="${MVN:-./mvnw}"

. "$HERE/maven-ready.sh"

FILES="$(git diff --name-only --diff-filter=MD "$BASE" HEAD -- 'src/test/java/*.java' '*/src/test/java/*.java')"

if [ -z "$FILES" ]; then
    echo "No existing test class is changed." >> "$SUMMARY"
    exit 0
fi

# Restore the base version of those test classes, and of any test resource the pull request changes, so the
# restored tests read what they were written against.
echo "$FILES" | xargs git checkout "$BASE" --
git diff --name-only --diff-filter=MD "$BASE" HEAD -- 'src/test/resources/*' '*/src/test/resources/*' \
    | xargs -r git checkout "$BASE" --

TESTS="$(echo "$FILES" | xargs -n1 basename | sed 's/\.java$//' | sort -u | paste -sd, -)"

{
    echo "### Base versions of changed tests, run against this pull request's code"
    echo
    echo "Restored from \`$(git rev-parse --short "$BASE")\`:"
    echo
    echo "$FILES" | sed 's/^/- `/; s/$/`/'
    echo
} >> "$SUMMARY"

maven_ready

find . -path '*/target/surefire-reports' -type d -prune -exec rm -rf {} +

STATUS=0
"$MVN" --batch-mode test -Dtest="$TESTS" -Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true || STATUS=$?

python3 "$HERE/report-test-failures.py" base-on-pr >> "$SUMMARY"

if [ "$STATUS" -ne 0 ] && ! find . -path '*/target/surefire-reports/TEST-*.xml' | grep -q .; then
    echo "The build failed before any test ran. Usually a restored test no longer compiles, because this pull request changed an API it uses: that is a change for callers too. See the job log." >> "$SUMMARY"
fi

if [ "$STATUS" -ne 0 ] && [ "${APPROVED:-false}" = "true" ]; then
    echo "**Approved:** the pull request has the behavior-change-approved label, so the changes listed above are accepted as intended." >> "$SUMMARY"
    echo "::warning::The base version of a changed test fails against this pull request; the behavior-change-approved label accepts it. Each failure is listed in the job summary."
    exit 0
fi

if [ "$STATUS" -ne 0 ]; then
    echo "::error::The base version of a changed test fails, or does not compile, against this pull request. Each failure is a behavior change: justify it under 'Behavior changes' in the description. A maintainer who accepts every failure listed in the job summary adds the behavior-change-approved label."
fi
exit "$STATUS"
