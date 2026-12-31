#!/usr/bin/env bash
# First installation on a fresh Ubuntu EC2 host. The release contains no passwords.
set -euo pipefail
umask 077
templates=$(cd "$(dirname "$0")" && pwd)
release=$(cd "$templates/../.." && pwd)
root=/opt/devpartner
cert=/etc/letsencrypt/live/devpartner
hook=/etc/letsencrypt/renewal-hooks/deploy/devpartner
fail() { printf 'Stopped. %s\n' "$*" >&2; exit 1; }
compose() { docker compose --project-directory "$root" -f "$root/compose.yaml" "$@"; }
read_key() {
    local value
    read -rsp "$1 (hidden): " value
    printf '\n'
    [[ $value =~ ^[A-Za-z0-9_.-]+$ ]] || fail "Missing or unexpected characters in $1. Check the provider's web client."
    printf -v "$2" '%s' "$value"
}

[[ $EUID == 0 ]] || fail 'Use sudo bash deploy/docker/setup.sh'
for tool in docker certbot openssl curl ip ss getent; do
    command -v "$tool" >/dev/null || fail "Missing $tool. Install the prerequisites in the guide."
done
docker compose version
docker info >/dev/null
[[ ! -e $root/.installed ]] || fail 'Already installed. Use sudo docker compose ps from /opt/devpartner.'
[[ ! -L $root ]] || fail 'The install path is a symbolic link.'
if [[ ! -f $root/.configured ]]; then
    [[ ! -e $root && ! -e $cert && ! -e $hook ]] || fail 'Existing files found. Use the manual deployment guide to protect existing data.'
    if docker volume inspect devpartner_pgdata >/dev/null 2>&1; then
        fail 'Existing database volume found. Back it up before proceeding.'
    fi
    [[ -z $(docker ps -aq --filter label=com.docker.compose.project=devpartner) ]] || fail 'DevPartner containers already exist.'
    if ss -H -lntu | awk '{print $5}' | grep -E ':(80|443|3478|5349|5432|8090)$' >/dev/null; then
        fail 'A web, TURN, PostgreSQL or API port is busy. Check existing services first.'
    fi
    [[ -s $release/frontend/dist/index.html && -s $release/backend/target/devpartner-api-0.1.0.jar && -s $release/backend/db/init.sql ]] || fail 'Incomplete release archive.'
    read -rp 'Website hostname only, e.g. app.yourdomain.com: ' domain
    domain=${domain,,}
    [[ $domain =~ ^([a-z0-9][a-z0-9-]*\.)+[a-z]{2,}$ && $domain != app.example.com ]] || fail 'Enter your real hostname without https:// or a path.'
    read -rp 'Public IPv4 from EC2 instance details: ' public
    read -rp 'Private IPv4 from EC2 instance details: ' private
    [[ $public =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ && $private =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]] || fail 'Enter IPv4 addresses only.'
    resolved=$(getent ahostsv4 "$domain" | awk '{print $1}' | sort -u) || fail 'DNS is not ready. Check your A record and try again.'
    [[ $resolved == "$public" ]] || fail "DNS gives $resolved. Use one DNS-only A record pointing to $public."
    ip -4 -o address show scope global | awk '{print $4}' | cut -d/ -f1 | grep -Fx "$private" >/dev/null || fail 'This server does not have that private IP.'
    printf 'OAuth redirects:\nhttps://%s/login/oauth2/code/google\nhttps://%s/login/oauth2/code/github\n' "$domain" "$domain"
    read_key 'Google client ID' google_id
    read_key 'Google client secret' google_secret
    read_key 'GitHub client ID' github_id
    read_key 'GitHub client secret' github_secret
    read -rp 'Type FRESH to create an EMPTY cloud database. Your local data stays on your PC: ' decision
    [[ $decision == FRESH ]] || fail 'For existing data use the manual restore guide.'
    admin_password=$(openssl rand -hex 32)
    app_password=$(openssl rand -hex 32)
    turn_key=$(openssl rand -hex 32)
    install -d -m 755 "$root" "$root/acme"
    cd "$root"
    install -m 644 "$templates/compose.yaml" compose.yaml
    install -m 644 "$release/backend/target/devpartner-api-0.1.0.jar" app.jar
    cp -R "$release/frontend/dist" "$release/backend/db" .
    chmod -R a+rX dist db
    sed "s/app\.example\.com/$domain/g" "$templates/nginx.conf.template" > nginx.conf
    printf 'POSTGRES_PASSWORD=%s\n' "$admin_password" > db.env
    while IFS= read -r line || [[ -n $line ]]; do
        line=${line//app.example.com/$domain}
        case "$line" in
            DB_PASSWORD=*) line="DB_PASSWORD=$app_password" ;;
            TURN_SHARED_SECRET=*) line="TURN_SHARED_SECRET=$turn_key" ;;
            GOOGLE_CLIENT_ID=*) line="GOOGLE_CLIENT_ID=$google_id" ;;
            GOOGLE_CLIENT_SECRET=*) line="GOOGLE_CLIENT_SECRET=$google_secret" ;;
            GITHUB_CLIENT_ID=*) line="GITHUB_CLIENT_ID=$github_id" ;;
            GITHUB_CLIENT_SECRET=*) line="GITHUB_CLIENT_SECRET=$github_secret" ;;
        esac
        printf '%s\n' "$line"
    done < "$templates/api.env.template" > api.env
    while IFS= read -r line || [[ -n $line ]]; do
        case "$line" in
            listening-ip=*) line="listening-ip=$private" ;;
            relay-ip=*) line="relay-ip=$private" ;;
            realm=*) line="realm=$domain" ;;
            static-auth-secret=*) line="static-auth-secret=$turn_key" ;;
        esac
        printf '%s\n' "$line"
    done < "$templates/../turn/turnserver.conf.example" > turnserver.conf
    printf 'external-ip=%s/%s\n' "$public" "$private" >> turnserver.conf
    printf '%s\n' "$domain" > .configured
else
    cd "$root"
    domain=$(cat .configured)
    printf 'Resuming the unfinished install for %s\n' "$domain"
fi

compose config --quiet
compose pull
if [[ ! -s $cert/fullchain.pem ]]; then
    # Briefly serve just the ACME challenge directory before Nginx has a certificate.
    challenge=$(docker run --rm -d -p 80:80 -v "$root/acme:/usr/share/nginx/html:ro" nginx:stable-alpine)
    trap 'docker stop "$challenge" >/dev/null || true' EXIT
    # The unprivileged Nginx workers must be able to read the challenge files.
    (umask 022; certbot certonly --webroot -w "$root/acme" --cert-name devpartner -d "$domain")
    docker stop "$challenge" >/dev/null
    trap - EXIT
fi
install -d -m 755 "$(dirname "$hook")"
install -m 700 "$templates/renew.sh" "$hook"
RENEWED_LINEAGE=$cert "$hook"
systemctl enable --now certbot.timer
compose run --rm --no-deps web nginx -t
compose up -d --wait db
if [[ ! -f .database-ready ]]; then
    app_password=$(sed -n 's/^DB_PASSWORD=//p' api.env)
    [[ $app_password =~ ^[a-f0-9]{64}$ ]] || fail 'Check the generated database configuration.'
    # CREATE fails on pre-existing roles or databases. Never drop or reset them.
    compose exec -T db psql -U postgres -d postgres -v ON_ERROR_STOP=1 <<SQL
CREATE ROLE devpartner_app LOGIN PASSWORD '$app_password';
CREATE DATABASE devpartner OWNER devpartner_app;
SQL
    compose exec -T db psql -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f /schema/init.sql
    touch .database-ready
fi
compose up -d
compose ps
for attempt in {1..60}; do
    if curl -fs --max-time 4 --resolve "$domain:443:127.0.0.1" "https://$domain/api/session" | grep -q '^{'; then
        touch .installed
        printf 'Session API ready. Open https://%s and test both sign-ins and a relay call.\n' "$domain"
        exit 0
    fi
    sleep 3
done
fail 'Session API not ready. Check sudo docker compose logs --tail 50 api web from /opt/devpartner.'
