#!/bin/bash
# Confirm that the newly built frontend and a working API are reachable together.
set -euo pipefail

verify_live() {
    local build=$1 site=https://mydevpartner.online
    local deadline=$((SECONDS + 600))
    local -a opts=(-fs --max-time 8)
    while (( SECONDS < deadline )); do
        if curl "${opts[@]}" "$site/devpartner-version.txt?build=$build" | grep -Fxq "$build" &&
            curl "${opts[@]}" "$site/" | grep -F 'id="root"' >/dev/null &&
            curl "${opts[@]}" "$site/api/session" |
                jq -e '.providers.google == true and .providers.github == true and .user == null' >/dev/null; then
            echo "Confirmed build $build on $site."
            return 0
        fi
        sleep 10
    done
    echo "::error::Could not confirm build $build. Check HTTPS and sudo journalctl -u devpartner-update on EC2."
    return 1
}

if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
    verify_live "$1"
fi
