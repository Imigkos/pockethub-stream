#!/usr/bin/env bash
set -euo pipefail
SOURCE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd -P)"
source "$SOURCE/Check-GitHubAccess.sh"
fixture="$(mktemp -d "${TMPDIR:-/tmp}/pockethub-github-check.XXXXXX")"
trap 'rm -rf -- "$fixture"' EXIT
mkdir "$fixture/bin"
test_token=github_pat_private_fixture_not_a_real_token
cat > "$fixture/bin/curl" <<'CURL'
#!/usr/bin/env bash
set -euo pipefail
config=''
while [[ $# -gt 0 ]]; do
    case "$1" in --config) config="$2"; shift 2 ;; *) shift ;; esac
done
[[ -f "$config" && "$(stat -c %a "$config")" == 600 ]]
grep -Fq 'Authorization: Bearer github_pat_private_fixture_not_a_real_token' "$config"
if [[ "${POCKET_TEST_NETWORK_ERROR:-false}" == true ]]; then exit 7; fi
printf '%s' "$POCKET_TEST_HTTP_STATUS"
CURL
chmod +x "$fixture/bin/curl"
export PATH="$fixture/bin:$PATH"
for status in 401 403 404 500; do
    export POCKET_TEST_HTTP_STATUS="$status"
    if check_github_read_token "$fixture" "$test_token" > "$fixture/output" 2>&1; then
        printf 'Rejected HTTP status was accepted: %s\n' "$status" >&2; exit 1
    fi
    grep -Fq "HTTP $status" "$fixture/output"
    ! grep -Fq "$test_token" "$fixture/output"
    [[ -z "$(find "$fixture" -maxdepth 1 -name '.github-check.*' -print -quit)" ]]
done
export POCKET_TEST_HTTP_STATUS=200
check_github_read_token "$fixture" "$test_token" > "$fixture/output" 2>&1
! grep -Fq "$test_token" "$fixture/output"
export POCKET_TEST_NETWORK_ERROR=true
if check_github_read_token "$fixture" "$test_token" > "$fixture/output" 2>&1; then exit 1; fi
grep -Fq 'could not connect' "$fixture/output"
[[ -z "$(find "$fixture" -maxdepth 1 -name '.github-check.*' -print -quit)" ]]
printf 'PASS: GitHub permission/connection rejection, protected curl configuration, cleanup and token redaction.\n'
