#!/usr/bin/env bash
# Runs instrumentation tests on the connected emulator. Tests that fail are retried once, alone;
# anything that only passes on retry is flagged in the job summary so real flakiness stays visible.
# Usage: Run-ConsoleTests.sh <comma-separated classes/methods> <expected count, 0 = any> <seconds per attempt> [numShards shardIndex]
set -euo pipefail
tests=$1 expected=$2 limit=$3 shards=${4:-1} index=${5:-0}
log="$RUNNER_TEMP/console-tests.log"
: > "$log"
summary=${GITHUB_STEP_SUMMARY:-/dev/null}

attempt() { # $1 = classes, $2.. = extra runner args; output appended to the shared log
  local classes=$1; shift
  local out="$RUNNER_TEMP/attempt.log"
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard
  adb logcat -c || true
  timeout "${limit}s" adb shell am instrument -w -r -e class "$classes" "$@" ${TEST_PACKAGE:-com.pockethub.stream.test}/androidx.test.runner.AndroidJUnitRunner \
    | stdbuf -oL tr -d '\r' | tee "$out" || true
  if ! grep -q '^INSTRUMENTATION_CODE' "$out"; then
    # Timed out: show where the app's main thread is stuck, and its last log lines.
    local pid; pid=$(adb shell pidof com.pockethub.stream | tr -d '\r' || true)
    echo '--- main thread at timeout'
    if [ -n "$pid" ]; then
      # The emulator image allows root, which can ask ART for every thread's stack.
      adb root > /dev/null 2>&1 || true; adb wait-for-device; sleep 2
      adb shell kill -3 "$pid" || true; sleep 4
      latest=$(adb shell 'ls -t /data/anr 2>/dev/null | head -1' | tr -d '\r' || true)
      if [ -n "$latest" ]; then adb shell cat "/data/anr/$latest" | tr -d '\r' | grep -A50 '^"main"' | head -70 || true; fi
      adb logcat -d | tr -d '\r' | grep -A50 '"main" prio' | head -60 || true
    fi
    echo '--- last app log lines'
    adb logcat -d | tr -d '\r' | grep -E "pockethub|AndroidRuntime|TestRunner|Compose|Espresso" | tail -40 || true
  fi
  cat "$out" >> "$log"
}
passed_count() { sed -n 's/^OK (\([0-9]*\) tests\?)$/\1/p' "$RUNNER_TEMP/attempt.log" | tail -1; }
failed_tests() { # class#method of every failed or errored test in the last attempt
  python3 - "$RUNNER_TEMP/attempt.log" <<'PY'
import sys
cls = test = None; failed = []
for line in open(sys.argv[1], errors='replace'):
    line = line.rstrip('\n')
    if line.startswith('INSTRUMENTATION_STATUS: class='): cls = line.split('=', 1)[1]
    elif line.startswith('INSTRUMENTATION_STATUS: test='): test = line.split('=', 1)[1]
    elif line.startswith('INSTRUMENTATION_STATUS_CODE: ') and line.split(': ', 1)[1] in ('-1', '-2', '-4') and cls and test:
        name = f'{cls}#{test}'
        if name not in failed: failed.append(name)
print(','.join(failed))
PY
}
total_run() { sed -n 's/^Tests run: \([0-9]*\),.*/\1/p' "$RUNNER_TEMP/attempt.log" | tail -1; }

shard_args=()
if [ "$shards" -gt 1 ]; then shard_args=(-e numShards "$shards" -e shardIndex "$index"); fi
attempt "$tests" "${shard_args[@]}"
ok=$(passed_count)
if [ -n "$ok" ] && [ "$ok" -gt 0 ]; then
  if [ "$expected" -gt 0 ] && [ "$ok" -ne "$expected" ]; then echo "Expected $expected tests but $ok ran" >&2; exit 1; fi
  echo "All $ok UI tests passed first time." >> "$summary"; exit 0
fi

ran=$(total_run); failed=$(failed_tests)
if [ -n "$ran" ] && [ "$expected" -gt 0 ] && [ "$ran" -ne "$expected" ]; then echo "Expected $expected tests but $ran ran" >&2; exit 1; fi
if [ -n "$failed" ] && [ -n "$ran" ]; then
  echo "::warning::Retrying failed UI tests once: $failed"
  retry=$failed want=$(awk -F, '{print NF}' <<< "$failed") retry_args=()
else
  # The run crashed or timed out before reporting; retry the whole set once.
  echo '::warning::UI test run did not complete; retrying the whole set once'
  retry=$tests want=$expected retry_args=("${shard_args[@]}")
fi
echo '===== RETRY =====' >> "$log"
attempt "$retry" "${retry_args[@]}"
ok=$(passed_count)
if [ -n "$ok" ] && [ "$ok" -gt 0 ] && { [ "$want" -eq 0 ] || [ "$ok" -eq "$want" ]; }; then
  printf '### ⚠️ Flaky UI tests\nThese failed, then passed when retried alone: `%s`\n' "$retry" >> "$summary"
  echo "::warning::Passed only on retry: $retry"
  exit 0
fi
echo "UI tests failed twice: ${failed:-whole run}" >&2
exit 1
