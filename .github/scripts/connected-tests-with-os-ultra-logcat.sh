#!/usr/bin/env bash
set -uo pipefail

report_dir="app/build/reports/os-ultra-smoke"
log_file="$report_dir/ci-emulator.log"
mkdir -p "$report_dir"
: > "$log_file"

# Start logcat before instrumentation so the test's Log.i timing lines are
# streamed to the artifact while the emulator is still online.
adb logcat -c >/dev/null 2>&1 || true
adb logcat -v threadtime -s OuterSonicOsUltraSmoke:I > "$log_file" 2>&1 &
logcat_pid=$!

gradle --no-daemon --stacktrace :app:connectedDebugAndroidTest
test_status=$?

kill "$logcat_pid" >/dev/null 2>&1 || true
wait "$logcat_pid" >/dev/null 2>&1 || true

if ! grep -q 'scenario=' "$log_file"; then
    echo "::warning::OS ULTRA smoke timing lines were not found in emulator logcat."
fi

exit "$test_status"
