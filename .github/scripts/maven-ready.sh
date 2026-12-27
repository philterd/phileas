#!/usr/bin/env bash
#
# Defines maven_ready, for the scripts in this folder that run Maven through its wrapper. The wrapper downloads Maven
# the first time it runs, and a failed download would otherwise look like a failed build.

# Runs Maven once so that it is downloaded, trying up to three times. When it never runs, reports a setup problem and
# returns 1. The wait between tries is MAVEN_RETRY_SECONDS, 10 by default.
maven_ready() {
    local try
    for try in 1 2 3; do
        if "$MVN" --version; then
            return 0
        fi
        if [ "$try" -lt 3 ]; then
            echo "::warning::Maven could not be started (try $try of 3). Trying again."
            sleep "${MAVEN_RETRY_SECONDS:-10}"
        fi
    done
    echo "Maven could not be started, usually because it could not be downloaded, so no test ran. This says nothing about the pull request: run the job again." >> "$SUMMARY"
    echo "::error::Maven could not be started, usually because it could not be downloaded, so no test ran. This says nothing about the pull request: run the job again."
    return 1
}
