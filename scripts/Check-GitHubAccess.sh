#!/usr/bin/env bash

# Subshell keeps cleanup traps and secret-bearing shell variables local.
check_github_read_token() (
    set -euo pipefail
    umask 077
    local check_directory="$1" check_token="$2" check_config check_status
    check_config="$(mktemp "$check_directory/.github-check.XXXXXX")"
    trap 'rm -f -- "$check_config"' EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    # Only the protected filename enters curl's process arguments, never the token.
    printf 'header = "Authorization: Bearer %s"\nheader = "Accept: application/vnd.github+json"\nheader = "X-GitHub-Api-Version: 2022-11-28"\n' "$check_token" > "$check_config"
    if ! check_status="$(curl --config "$check_config" --proto '=https' --max-redirs 0 --connect-timeout 5 --max-time 20 \
        --silent --show-error --output /dev/null --write-out '%{http_code}' \
        'https://api.github.com/repos/Imigkos/pockethub/actions/runs?event=push&per_page=1')"; then
        printf 'GitHub access check could not connect. Existing updater settings were left unchanged.\n' >&2
        exit 1
    fi
    if [[ "$check_status" != 200 ]]; then
        printf 'GitHub Actions read check failed (HTTP %s). Check repository access, Actions read permission and token expiry. Existing updater settings were left unchanged.\n' "$check_status" >&2
        exit 1
    fi
    printf 'GitHub Actions read access verified.\n'
)
