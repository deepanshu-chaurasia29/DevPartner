#!/bin/bash
# The EC2 timer checks Docker Hub for a complete, versioned release.
set -euo pipefail
umask 077
ci_version_pattern='^[a-f0-9]{40}-[0-9]{1,20}-[0-9]{1,10}$'

fail() {
    echo "$*" >&2
    exit 1
}

# CI publishes only the public template with concrete image names. EC2 independently
# renders the approved template to detect unexpected changes to ports, mounts or commands.
render_compose() {
    [[ "$1" =~ ^[a-z0-9][a-z0-9_-]*$ && "$2" =~ ^[A-Za-z0-9._-]+$ ]] || fail "Invalid image reference."
    sed -e 's/\r$//' \
        -e 's|${HUB_USER:?Set HUB_USER in .env}|'"$1"'|g' \
        -e 's|${VERSION:?Set VERSION in .env}|'"$2"'|g'
}

compose() {
    local file=$1
    shift
    docker compose --project-directory "$PWD" --env-file .env -f "$file" "$@"
}

start_pair() {
    compose "$1" up -d --no-deps --pull never api web
}

site_ready() {
    local site=https://mydevpartner.online
    local -a opts=(-fs --max-time 4 --resolve mydevpartner.online:443:127.0.0.1)
    curl "${opts[@]}" "$site/" | grep -F 'id="root"' >/dev/null &&
        curl "${opts[@]}" "$site/api/session" |
        jq -e '.providers.google == true and .providers.github == true and .user == null' >/dev/null
}

wait_until_ready() {
    local deadline=$((SECONDS + 120))
    while (( SECONDS < deadline )); do
        if site_ready; then return 0; fi
        sleep 3
    done
    return 1
}

# Keep both sides of the last working pair even if a newer build failed.
clean_ec2_images() {
    local repository=$1 current=$2 rollback=$3 images containers ref tag version
    images=$(docker image ls --format '{{.Repository}}:{{.Tag}}' "$repository") || return 1
    containers=$(docker container ls --all --format '{{.Image}}') || return 1
    while IFS= read -r ref; do
        [[ "$ref" == "$repository:backend-"* || "$ref" == "$repository:frontend-"* ]] || continue
        tag=${ref#*:}
        version=${tag#*-}
        [[ "$version" =~ $ci_version_pattern ]] || continue
        [[ "$version" != "$current" && "$version" != "$rollback" ]] || continue
        if grep -Fxq -e "$ref" -e "docker.io/$ref" <<< "$containers"; then continue; fi

        # Remove just this tag. Never force removal or prune other Docker resources.
        if ! docker image rm --no-prune "$ref" >/dev/null; then
            echo "Warning: could not remove $ref. Will retry after a later deployment." >&2
        fi
    done <<< "$images"
    return 0
}

finish_release() {
    local status=$?
    trap - EXIT
    if [[ -e "$scratch/next.env" ]]; then
        # The final rename commits the version. Until then .env still names the old pair.
        if [[ "$switching" == yes ]]; then
            echo "Restoring $previous." >&2
            if start_pair compose.yaml && wait_until_ready; then
                echo "Previous version restored." >&2
            else
                echo "Rollback failed. Inspect api and web on EC2 immediately." >&2
            fi
            status=1
        fi
    fi
    rm -f -- "$scratch/next.env" "$scratch/bundle/compose.yaml"
    rmdir "$scratch/bundle" "$scratch" || echo "Review unexpected files in $scratch." >&2
    exit "$status"
}

release() {
    local next=${1:-} digest='' source_ref
    [[ "$next" == --check || "$next" =~ $ci_version_pattern ]] || fail "Invalid release version."
    exec 9>.release.lock
    flock -n 9 || fail "Another deployment is running."
    [[ -f .env && -f compose.yaml ]] || fail "Phase 2 configuration is missing."

    previous=$(sed -n 's/^VERSION=//p' .env)
    local hub
    hub=$(sed -n 's/^HUB_USER=//p' .env)
    [[ "$previous" =~ ^[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}$ ]] || fail "Check VERSION in .env."
    [[ "$hub" =~ ^[a-z0-9][a-z0-9_-]*$ ]] || fail "Check HUB_USER in .env."
    local repo="docker.io/$hub/devpartner"
    if [[ "$next" == --check ]]; then
        # Check only the tag on an idle tick. Pin the download to the digest we saw.
        if ! digest=$(oras resolve "$repo:deploy-main" 2>&1); then
            if [[ ! -e .deploy-attempt && "$digest" == *"not found"* ]]; then
                echo "Waiting for the first GitHub release."
                return 0
            fi
            fail "Cannot read deploy-main. Check the Docker Hub login and repository."
        fi
        [[ "$digest" =~ ^sha256:[a-f0-9]{64}$ ]] || fail "Invalid release digest."
        if [[ -f .deploy-attempt && "$(<.deploy-attempt)" == "$digest" ]]; then
            return 0
        fi
        source_ref="$repo@$digest"
        next=$(oras manifest fetch "$source_ref" |
            jq -er '.annotations["org.opencontainers.image.version"]')
        [[ "$next" =~ $ci_version_pattern ]] || fail "Invalid published version."
    else
        source_ref="$repo:compose-$next"
    fi
    site_ready || fail "Current HTTPS site or session is unhealthy. Repair Phase 2 first."
    if [[ "$next" == "$previous" ]]; then
        if [[ -n "$digest" ]]; then printf '%s\n' "$digest" > .deploy-attempt; fi
        echo "Already serving $next."
        return 0
    fi

    # Keep the rollback independent of registry connectivity.
    docker image inspect "$hub/devpartner:backend-$previous" "$hub/devpartner:frontend-$previous" >/dev/null
    echo "Preparing $next. Current version is $previous."
    switching=no
    scratch=$(mktemp -d "$PWD/.release.XXXXXXXX")
    trap finish_release EXIT
    trap 'exit 1' INT TERM HUP
    mkdir "$scratch/bundle"
    oras pull --max-unpack-size 64KiB --output "$scratch/bundle" "$source_ref"
    local file="$scratch/bundle/compose.yaml"
    [[ -f "$file" && ! -L "$file" ]] || fail "Expected one compose.yaml file."
    render_compose "$hub" "$next" < compose.yaml | cmp -s - "$file" ||
        fail "Compose differs from the approved EC2 template. Review the change manually."
    compose "$file" config --quiet
    compose "$file" pull api web
    sed "s/^VERSION=.*/VERSION=$next/" .env > "$scratch/next.env"
    # Network errors before this point can retry. A broken startup gets one attempt.
    if [[ -n "$digest" ]]; then printf '%s\n' "$digest" > .deploy-attempt; fi
    switching=yes
    start_pair "$file"
    wait_until_ready || fail "New site or session did not become healthy."
    printf '%s\n' "$previous" > .previous-version
    mv -f -- "$scratch/next.env" .env
    echo "Serving $next."
    clean_ec2_images "$hub/devpartner" "$next" "$previous" ||
        echo "Warning: unable to list Docker resources. Skipped EC2 image cleanup." >&2
}

if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
    export HOME=/root DOCKER_CONFIG=/root/.docker PATH=/usr/local/bin:/usr/bin:/bin
    unset VERSION HUB_USER
    cd /opt/devpartner-live
    release "$@"
fi
