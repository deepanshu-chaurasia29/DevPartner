#!/bin/bash
# Prepare an existing Phase 2 host. Keep the live database, TLS and site configuration.
set -euo pipefail
cd "$(dirname "$0")"
source ./release.sh
[[ $EUID -eq 0 ]] || fail "Run the installer with sudo -H."
[[ $(uname -m) == aarch64 ]] || fail "The workflow builds ARM64 images. Check the EC2 architecture."
live=/opt/devpartner-live
[[ -f "$live/.env" && -f "$live/compose.yaml" ]] || fail "Finish the Phase 2 deployment first."
hub=$(sed -n 's/^HUB_USER=//p' "$live/.env")
[[ "$hub" =~ ^[a-z0-9][a-z0-9_-]*$ ]] || fail "Check HUB_USER in the server .env file."
(cd "$live" && compose compose.yaml config --quiet)

if ! command -v jq >/dev/null || ! command -v curl >/dev/null || ! command -v flock >/dev/null; then
    apt-get update -qq
    apt-get install -y jq curl util-linux
fi
site_ready || fail "The existing HTTPS site or login providers are unhealthy. Fix Phase 2 before enabling releases."
bash install-oras.sh
export HOME=/root DOCKER_CONFIG=/root/.docker
repo="docker.io/$hub/devpartner"
if ! /usr/local/bin/oras repo tags "$repo" >/dev/null 2>&1; then
    echo "Enter the read-only Docker Hub token for $hub at the password prompt."
    docker login --username "$hub"
    /usr/local/bin/oras repo tags "$repo" >/dev/null
fi

install -o root -g root -m 0700 release.sh /usr/local/sbin/devpartner-release
cat > /etc/systemd/system/devpartner-update.service <<'UNIT'
[Unit]
Description=Check Docker Hub for a new DevPartner release
After=network-online.target docker.service
Wants=network-online.target

[Service]
Type=oneshot
ExecStart=/usr/local/sbin/devpartner-release --check
TimeoutStartSec=12min
UNIT

cat > /etc/systemd/system/devpartner-update.timer <<'UNIT'
[Unit]
Description=Check for DevPartner releases once a minute

[Timer]
OnActiveSec=10s
OnUnitInactiveSec=1min
AccuracySec=5s

[Install]
WantedBy=timers.target
UNIT

chmod 0644 /etc/systemd/system/devpartner-update.{service,timer}
systemctl daemon-reload
systemctl enable --now devpartner-update.timer
systemctl is-active devpartner-update.timer
echo "Watching $repo:deploy-main"
