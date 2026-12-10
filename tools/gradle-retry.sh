#!/usr/bin/env bash
# Runs one Gradle task, retrying when the failure is a repository rate limit.
# Anything else (a compile error, a failing test) stops immediately, so a real
# problem is never hidden behind a retry.
set -uo pipefail

task="$1"
attempt=1
max=8

while [ "$attempt" -le "$max" ]; do
	echo "::group::./gradlew $task (attempt $attempt)"
	./gradlew "$task" --stacktrace --max-workers=2 2>&1 | tee -a build.log
	status=${PIPESTATUS[0]}
	echo "::endgroup::"

	if [ "$status" -eq 0 ]; then
		exit 0
	fi

	if grep -qE "status code 429|Too Many Requests|Could not GET|Read timed out|Connection reset" build.log; then
		echo "Repository hiccup on attempt $attempt; retrying in $((attempt * 15))s."
		sleep $((attempt * 20))
		attempt=$((attempt + 1))
		continue
	fi

	echo "Task $task failed for a reason retrying will not fix."
	exit "$status"
done

echo "Task $task still failing after $max attempts."
exit 1
