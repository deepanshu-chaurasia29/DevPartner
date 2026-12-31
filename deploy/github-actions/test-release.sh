#!/bin/bash
# Exercise the host script in a temporary directory, without EC2, Docker or the network.
set -euo pipefail

script_dir=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -f -- "$work"/{compose.yaml,original,simulate.sh,.env,serving,events,cleanup,log,.previous-version,.release.lock,.deploy-attempt}; rmdir "$work"' EXIT
cd "$work"
cp "$script_dir/../../docker-compose.prod.yml" compose.yaml
next=0123456789abcdef0123456789abcdef01234567-1234-1
export published=$next
export marker=sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef
export prior=0123456789abcdef0123456789abcdef01234567-1233-1
export obsolete=0123456789abcdef0123456789abcdef01234567-1230-2
export in_use=0123456789abcdef0123456789abcdef01234567-1231-1
printf 'HUB_USER=example\nVERSION=%s\nKEEP=this\n' "$prior" > original

# The separate shell keeps the release script's exit trap and errexit behavior intact.
cat > simulate.sh <<'SH'
source "$1"
flock() { [[ "$scenario" != busy ]]; }
sleep() { SECONDS=$((SECONDS + 130)); }

oras() {
    local ref="docker.io/example/devpartner"
    case "$1" in
        resolve)
            [[ "$*" == "resolve $ref:deploy-main" ]] || exit 23
            case "$scenario" in
                waiting) echo 'not found' >&2; return 1 ;;
                denied) echo 'access denied' >&2; return 1 ;;
                invalid_digest) echo 'bad digest'; return 0 ;;
            esac
            echo "$marker"
            return 0 ;;
        manifest)
            [[ "$*" == "manifest fetch $ref@$marker" && "$scenario" != idle ]] || exit 24
            local version=$published
            if [[ "$scenario" == invalid_version ]]; then version='bad tag'; fi
            printf '{"annotations":{"org.opencontainers.image.version":"%s"}}\n' "$version"
            return 0 ;;
    esac
    if [[ -n "$digest" ]]; then ref="$ref@$marker"; else ref="$ref:compose-$next"; fi
    [[ "$*" == "pull --max-unpack-size 64KiB --output $scratch/bundle $ref" ]] || exit 14
    [[ "$scenario" != unavailable ]] || return 1
    local output="$scratch/bundle/compose.yaml"
    render_compose example "$next" < compose.yaml > "$output"
    grep -Fq "image: \"example/devpartner:backend-$next\"" "$output"
    grep -Fq "image: \"example/devpartner:frontend-$next\"" "$output"
    if [[ "$scenario" == tampered ]]; then echo 'additional: unexpected' >> "$output"; fi
}

docker() {
    if [[ "$1 $2" == "image ls" ]]; then
        [[ "$*" == 'image ls --format {{.Repository}}:{{.Tag}} example/devpartner' ]] || exit 16
        grep -Fxq "VERSION=$next" .env || exit 17
        echo listed >> cleanup
        [[ "$scenario" != inventory ]] || return 1
        local part
        for part in backend frontend; do
            printf "example/devpartner:$part-%s\n" "$obsolete" "$next" "$in_use" "$prior" 1.0 latest
        done
        echo "other/devpartner:backend-$obsolete"
        echo "example/devpartner:compose-$obsolete"
        return 0
    fi
    if [[ "$1 $2" == "container ls" ]]; then
        [[ "$*" == 'container ls --all --format {{.Image}}' ]] || exit 18
        [[ "$scenario" != containers ]] || return 1
        echo "example/devpartner:backend-$in_use"
        echo "docker.io/example/devpartner:frontend-$in_use"
        return 0
    fi
    if [[ "$1 $2" == "image rm" ]]; then
        [[ $# -eq 4 && "$3" == --no-prune ]] || exit 19
        echo "$4" >> cleanup
        [[ "$scenario" != retained || "$4" != *:backend-* ]]
        return
    fi
    if [[ "$1 $2" == "image inspect" ]]; then
        [[ "$scenario" != missing ]]
        return
    fi
    [[ "$*" == "compose --project-directory $PWD --env-file .env -f "* ]] || exit 11
    local tag
    case "$7" in
        compose.yaml) tag=$previous ;;
        "$scratch/bundle/compose.yaml") tag=$next ;;
        *) exit 15 ;;
    esac
    shift 7
    if [[ "$*" == 'config --quiet' ]]; then return 0; fi
    echo "$tag $*" >> events
    case "$*" in
        'pull api web') [[ "$scenario" != pull ]] ;;
        'up -d --no-deps --pull never api web')
            echo "$tag" > serving
            [[ "$scenario" != start || "$tag" == "$prior" ]]
            ;;
        *) exit 12 ;;
    esac
}

curl() {
    if [[ "$scenario" == offline ]]; then return 22; fi
    case "${!#}" in
        https://mydevpartner.online/devpartner-version.txt?build=1234-1)
            if [[ "$scenario" == old_site ]]; then echo '1233-1'; else echo '1234-1'; fi ;;
        https://mydevpartner.online/) echo '<div id="root"></div>' ;;
        https://mydevpartner.online/api/session)
            if [[ "$scenario" == unhealthy && $(cat serving) != "$prior" ]]; then
                echo '{"providers":{"google":false,"github":true}}'
            else
                echo '{"providers":{"google":true,"github":true}}'
            fi ;;
        *) exit 13 ;;
    esac
}

# The GitHub Ubuntu runner uses jq. Git Bash on Windows may lack it.
if ! command -v jq >/dev/null; then
    jq() {
        if [[ "$1" == -er ]]; then
            node -pe 'JSON.parse(require("fs").readFileSync(0, "utf8")).annotations["org.opencontainers.image.version"]'
        else
            grep -F '"google":true,"github":true'
        fi
    }
fi
if [[ "$2" == verify ]]; then
    source "$(dirname "$1")/verify-live.sh"
    verify_live 1234-1
    exit
fi
release "$2"
SH

run_case() {
    local scenario=$1 version=$2 expected=$3 result=failed
    cp original .env
    echo "$prior" > serving
    echo "$obsolete" > .previous-version
    if [[ "$scenario" == current ]]; then
        sed "s/VERSION=$prior/VERSION=$version/" original > .env
        echo "$version" > serving
    fi
    : > events
    : > cleanup
    if scenario="$scenario" bash simulate.sh "$script_dir/release.sh" "$version" > log 2>&1; then
        result=ok
    fi
    if [[ "$result" != "$expected" ]]; then
        cat log
        echo "$scenario returned $result, expected $expected" >&2
        exit 1
    fi
    if [[ "$result" == failed ]]; then
        cmp original .env
        [[ $(cat serving) == "$prior" ]]
    fi
    if [[ "$result" == failed || "$scenario" == current ]]; then
        [[ ! -s cleanup && $(cat .previous-version) == "$obsolete" ]]
    fi
    if compgen -G '.release.????????' >/dev/null; then exit 1; fi
    case "$scenario" in
        success|inventory|containers|retained)
            sed "s/VERSION=$prior/VERSION=$next/" original | cmp - .env
            [[ $(cat serving) == "$next" && $(cat .previous-version) == "$prior" ]]
            [[ $(wc -l < events) -eq 2 ]]
            if [[ "$scenario" == inventory || "$scenario" == containers ]]; then
                [[ $(cat cleanup) == listed ]]
                grep -Fq 'Skipped EC2 image cleanup' log
            else
                printf 'listed\nexample/devpartner:backend-%s\nexample/devpartner:frontend-%s\n' \
                    "$obsolete" "$obsolete" | cmp - cleanup
                if [[ "$scenario" == retained ]]; then grep -Fq 'could not remove' log; fi
            fi ;;
        pull) [[ $(cat events) == "$next pull api web" ]] ;;
        start|unhealthy)
            [[ $(wc -l < events) -eq 3 ]]
            grep -Fxq 'Previous version restored.' log ;;
        *) [[ ! -s events ]] ;;
    esac
    echo "PASS $scenario"
}

run_case invalid '1.0;exit' failed
run_case busy "$next" failed
run_case offline "$next" failed
run_case missing "$next" failed
run_case current "$next" ok
run_case unavailable "$next" failed
run_case tampered "$next" failed
run_case pull "$next" failed
run_case start "$next" failed
run_case unhealthy "$next" failed
run_case inventory "$next" ok
run_case containers "$next" ok
run_case retained "$next" ok
run_case success "$next" ok

# Repeated timer ticks use the same files, exactly as the EC2 service does.
tick() {
    local scenario=$1 expected=$2 action=${3:---check} result=failed
    if scenario="$scenario" bash simulate.sh "$script_dir/release.sh" "$action" >log 2>&1; then
        result=ok
    fi
    if [[ "$result" != "$expected" ]]; then cat log; exit 1; fi
    echo "PASS $scenario ($action)"
}
for scenario in denied invalid_digest invalid_version; do tick "$scenario" failed; done
tick waiting ok
[[ ! -e .deploy-attempt ]]
cp original .env
echo "$prior" > serving
: > events
tick pull failed
[[ ! -e .deploy-attempt && $(cat serving) == "$prior" ]]
tick unhealthy failed
grep -Fq 'Previous version restored.' log
[[ $(cat serving) == "$prior" && $(cat .deploy-attempt) == "$marker" ]]
count=$(wc -l < events)
tick idle ok
[[ $(wc -l < events) == "$count" ]]
marker=sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
tick new_release ok
[[ $(cat serving) == "$next" && $(cat .deploy-attempt) == "$marker" ]]
count=$(wc -l < events)
tick idle ok
[[ $(wc -l < events) == "$count" ]]
tick old_site failed verify
tick live_site ok verify
