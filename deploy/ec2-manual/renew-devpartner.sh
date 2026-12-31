#!/bin/sh
# Copy the renewed certificate to the read-only mounts for Nginx and coturn.
set -eu
cert=/etc/letsencrypt/live/mydevpartner.online
[ "${RENEWED_LINEAGE:-}" = "$cert" ] || exit 0
cd /opt/devpartner-live
gid=$(docker run --rm --pull=never --entrypoint id coturn/coturn:4.19.2-r0 -g)
chown root:"$gid" turnserver.conf
chmod 640 turnserver.conf
install -d -m 750 -g "$gid" tls
install -m 640 -g "$gid" "$cert/fullchain.pem" tls/fullchain.pem
install -m 640 -g "$gid" "$cert/privkey.pem" tls/privkey.pem
if [ -n "$(docker compose ps -q web)" ]; then
    docker compose exec -T web nginx -t
    docker compose exec -T web nginx -s reload
fi
if [ -n "$(docker compose ps -q coturn)" ]; then
    docker compose restart coturn
fi
