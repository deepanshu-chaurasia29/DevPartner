# Run DevPartner on EC2 with Docker Compose

*31 December 2026 · Optional deployment guide for a fresh Ubuntu EC2 instance*

**Already created a fresh EC2 instance?** [Use the short guide and the prepared release](docker/README.md) to automate the setup below. Use this longer procedure if you prefer a manual installation or need to restore existing data. Choose one procedure.

Today the project has a [Compose file for coturn](turn/compose.yaml). The [original deployment](README.md) runs Java, PostgreSQL and Nginx on Ubuntu directly. This guide shows how to put **all four services** in Docker. It is a worked example. No running installation has been migrated.

```text
Internet → HTTPS / WSS → web (Nginx serves the React build)
                           └─→ api:8090 (Spring Boot) → db:5432 (PostgreSQL 18)
                                                        └─→ persistent Docker volume

Browser A ←─ direct WebRTC audio, or via coturn on the EC2 host network ─→ Browser B
```

React still runs in the visitor's browser. Your users need no Docker installation. The containers share one EC2 bill. Keep one API instance because DevPartner stores active calls and signaling state in memory. The 2 GiB pilot has limited headroom. Build the JAR and website on your PC.

## 1. Prepare the server and upload the build

Follow [AWS steps 1–3](aws-ec2.md#1-create-the-aws-account-and-launch-a-server), including the DNS, firewall, Windows build and upload commands. **After uploading, stay on this page.** Skip the native Ubuntu installation in the other guide. This recipe assumes a fresh server, free ports and an empty database volume. If you already have a live deployment, first test on a separate server with a restored backup.

- Use one Ubuntu 24.04 LTS instance in Mumbai. Pair `t4g.small` with the Arm64 image. Use your own hostname in place of `app.example.com` throughout.
- Allow TCP 22 only from your IP, TCP 80 for certificate checks and TCP 443 for HTTPS and secure WebSockets. Restrict 443 to your IP until ready. For voice allow UDP and TCP 3478, TCP 5349 and UDP 49152–49251. Keep 5432, 8090 and 5173 private.
- Use the [production Google and GitHub callbacks](README.md#6-give-google-and-github-the-public-callback-urls). Replace any credentials previously shared in chat or screenshots.

Run the remaining commands **in Ubuntu over SSH**. Install Docker Engine and Compose from Ubuntu's packages and Certbot on the host. Keep Docker access restricted. Refer to [Docker's Ubuntu instructions](https://docs.docker.com/engine/install/ubuntu/) if you prefer Docker's own package repository. Choose one package source.

```bash
sudo apt update
sudo apt install -y docker.io docker-compose-v2 certbot openssl
sudo systemctl enable --now docker
sudo docker compose version
sudo install -d -m 755 /opt/devpartner /opt/devpartner/acme
cd /opt/devpartner
sudo install -m 644 ~/devpartner-api-0.1.0.jar app.jar
sudo cp -R ~/dist ~/db .
sudo chmod -R a+rX dist db
sudo install -m 600 ~/turnserver.conf.example turnserver.conf
sudo touch api.env db.env
sudo chmod 600 api.env db.env
```

Run these setup commands once on the fresh server. The prebuilt JAR and React files are mounted read-only into standard runtime images. This approach needs no custom Dockerfiles, local Docker Desktop or image registry account for your code.

## 2. Set private configuration

Run `openssl rand -hex 32` separately three times in a private terminal. Save the different values in a password manager for the database administrator, the application database user and TURN. Never put them in React, Git or chat. Use `sudoedit /opt/devpartner/db.env` and enter only the administrator password.

```properties
POSTGRES_PASSWORD=REPLACE_WITH_ADMIN_PASSWORD
```

Use `sudoedit /opt/devpartner/api.env` and replace every placeholder. Use the second generated value for `DB_PASSWORD` and the third for `TURN_SHARED_SECRET`.

```properties
SERVER_ADDRESS=0.0.0.0
SERVER_FORWARD_HEADERS_STRATEGY=framework
SERVER_SERVLET_SESSION_COOKIE_SECURE=true
APP_ORIGIN=https://app.example.com
DB_URL=jdbc:postgresql://db:5432/devpartner
DB_USER=devpartner_app
DB_PASSWORD=REPLACE_WITH_APP_PASSWORD
JPA_DDL_AUTO=validate
GOOGLE_CLIENT_ID=REPLACE_WITH_GOOGLE_ID
GOOGLE_CLIENT_SECRET=REPLACE_WITH_GOOGLE_SECRET
GITHUB_CLIENT_ID=REPLACE_WITH_GITHUB_ID
GITHUB_CLIENT_SECRET=REPLACE_WITH_GITHUB_SECRET
STUN_URLS=stun:app.example.com:3478
TURN_URLS=turn:app.example.com:3478?transport=udp,turn:app.example.com:3478?transport=tcp,turns:app.example.com:5349?transport=tcp
TURN_SHARED_SECRET=REPLACE_WITH_TURN_SECRET
TURN_TTL_SECONDS=7200
VOICE_RELAY_ONLY=true
```

**Why these addresses change.** Inside the API container, `127.0.0.1` refers to that container. [Compose networking](https://docs.docker.com/compose/how-tos/networking/) lets Spring reach PostgreSQL as `db` and Nginx reach Spring as `api`. The [backend's loopback binding](../backend/src/main/resources/application.properties) is overridden for this container only. There is no public port mapping for the API or database.

Use `sudoedit /opt/devpartner/turnserver.conf`. Edit the existing entries below and add one active `external-ip` line. Keep the template's authentication, TLS paths, relay port range, peer restrictions and quotas. Replace the two example IPs with your instance details. EC2 maps the public IP to its private network interface.

```ini
listening-ip=10.0.0.15
relay-ip=10.0.0.15
external-ip=203.0.113.10/10.0.0.15
realm=app.example.com
static-auth-secret=REPLACE_WITH_TURN_SECRET
```

## 3. Define the four services

Create `/opt/devpartner/compose.yaml` with `sudoedit`. This single file incorporates the relay settings from our [existing TURN template](turn/compose.yaml). Do not start a second relay. Its [host network](https://docs.docker.com/engine/network/drivers/host/) uses the EC2 interface and firewall directly.

```yaml
name: devpartner
services:
  db:
    image: postgres:18
    restart: unless-stopped
    env_file: ./db.env
    volumes:
      - pgdata:/var/lib/postgresql
      - ./db:/schema:ro
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -h 127.0.0.1 -U postgres -d postgres"]
      interval: 5s
      timeout: 4s
      retries: 20
    networks: [data]

  api:
    image: eclipse-temurin:21-jre-noble
    user: "10001:10001"
    restart: unless-stopped
    env_file: ./api.env
    working_dir: /app
    volumes:
      - ./app.jar:/app/app.jar:ro
    command: ["java", "-Xmx640m", "-jar", "/app/app.jar"]
    depends_on:
      db:
        condition: service_healthy
    networks: [web, data]

  web:
    image: nginx:stable-alpine
    restart: unless-stopped
    ports:
      - "80:80"
      - "443:443"
    volumes:
      - ./dist:/usr/share/nginx/html:ro
      - ./nginx.conf:/etc/nginx/conf.d/default.conf:ro
      - ./acme:/var/www/acme:ro
      - ./tls:/etc/nginx/tls:ro
    depends_on: [api]
    networks: [web]

  coturn:
    image: coturn/coturn:4.19.2-r0
    network_mode: host
    restart: unless-stopped
    command: ["-c", "/etc/coturn/turnserver.conf", "--log-file=stdout"]
    volumes:
      - ./turnserver.conf:/etc/coturn/turnserver.conf:ro
      - ./tls:/etc/coturn/tls:ro

networks:
  web: {}
  data:
    internal: true

volumes:
  pgdata: {}
```

The [PostgreSQL 18 image](https://github.com/docker-library/docs/blob/master/postgres/README.md#pgdata) uses `/var/lib/postgresql` as the volume mount. This keeps data across container replacement. The volume lives on EC2, so also keep encrypted backups off that instance. The [database health check](https://docs.docker.com/compose/how-tos/startup-order/) waits for PostgreSQL to accept connections. You still need to create the application tables.

## 4. Initialize PostgreSQL once

From `/opt/devpartner` run the following. Use the **application password** from `api.env` when `createuser` prompts. The role owns just the application database and has no administrator privileges.

```bash
sudo docker compose config --quiet
sudo docker compose pull
sudo docker compose up -d --wait db
sudo docker compose exec db createuser -U postgres --pwprompt devpartner_app
sudo docker compose exec db createdb -U postgres --owner=devpartner_app devpartner
```

**Choose one path.** For a new empty pilot, run the [schema](../backend/db/init.sql) through V10.

```bash
sudo docker compose exec db psql -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f /schema/init.sql
```

**For existing accounts and chats**, skip the schema command. Use only the Windows dump and upload instructions in [the transfer guide](README.md#b-preserve-the-existing-accounts-connections-and-chat-history) for an authorized, fully migrated PostgreSQL 18 backup. Restore it into the empty container database with this command. Keep the original database and tested backup until you verify the result.

```bash
sudo docker compose exec -T db pg_restore -U devpartner_app -d devpartner \
    --no-owner --no-privileges --exit-on-error --single-transaction \
    < ~/db-transfer/devpartner-transfer.dump
```

## 5. Start HTTPS and configure Nginx

Confirm DNS points to EC2 and port 80 is reachable publicly. Start a temporary web server to let [Certbot verify the domain](https://eff-certbot.readthedocs.io/en/stable/using.html#webroot). Stop it before starting the main Nginx container. If certificate issuance fails, resolve DNS or firewall errors before continuing.

```bash
cd /opt/devpartner
sudo docker run --rm -d --name devpartner-acme -p 80:80 \
    -v /opt/devpartner/acme:/usr/share/nginx/html:ro nginx:stable-alpine
sudo certbot certonly --webroot -w /opt/devpartner/acme \
    --cert-name devpartner -d app.example.com
sudo docker stop devpartner-acme
```

Create `/opt/devpartner/nginx.conf` with `sudoedit`. Replace both hostnames. The [WebSocket upgrade](https://nginx.org/en/docs/http/websocket.html) lets STOMP reach `/ws/chat`. Nginx uses Docker's resolver to find the API again after a container replacement.

```nginx
map $http_upgrade $devpartner_connection {
    default upgrade;
    '' close;
}

server {
    listen 80;
    server_name app.example.com;
    location ^~ /.well-known/acme-challenge/ { root /var/www/acme; }
    location / { return 301 https://$server_name$request_uri; }
}

server {
    listen 443 ssl;
    server_name app.example.com;
    ssl_certificate /etc/nginx/tls/fullchain.pem;
    ssl_certificate_key /etc/nginx/tls/privkey.pem;
    root /usr/share/nginx/html;
    access_log off;

    location ~ ^/(api|oauth2|login/oauth2|ws)/ {
        resolver 127.0.0.11 valid=10s ipv6=off;
        set $backend http://api:8090;
        proxy_pass $backend;
        proxy_http_version 1.1;
        client_max_body_size 6m;
        proxy_set_header Host $server_name;
        proxy_set_header Forwarded "";
        proxy_set_header X-Forwarded-Host $server_name;
        proxy_set_header X-Forwarded-Proto https;
        proxy_set_header X-Forwarded-Port 443;
        proxy_set_header X-Forwarded-For $remote_addr;
        proxy_set_header X-Forwarded-Prefix "";
        proxy_set_header X-Forwarded-Ssl "";
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection $devpartner_connection;
        proxy_read_timeout 3600s;
    }

    location /assets/ {
        try_files $uri =404;
        add_header Cache-Control "public, max-age=31536000, immutable";
    }
    location / {
        add_header Cache-Control "no-cache";
        try_files $uri $uri/ /index.html;
    }
}
```

### Give the two containers a renewed certificate

Create `/etc/letsencrypt/renewal-hooks/deploy/devpartner` using `sudoedit`. This hook copies just the certificate and key required by the two services. On renewal it reloads Nginx and restarts coturn, which can interrupt relayed calls. The initial run only prepares the files.

```sh
#!/bin/sh
set -eu
cert=/etc/letsencrypt/live/devpartner
[ "$RENEWED_LINEAGE" = "$cert" ] || exit 0
cd /opt/devpartner
gid=$(docker run --rm --entrypoint id coturn/coturn:4.19.2-r0 -g)
chown root:"$gid" turnserver.conf
chmod 640 turnserver.conf
install -d -m 750 -g "$gid" tls
install -m 640 -g "$gid" "$cert/fullchain.pem" tls/fullchain.pem
install -m 640 -g "$gid" "$cert/privkey.pem" tls/privkey.pem
if [ -n "$(docker compose ps -q web)" ]; then
    docker compose exec -T web nginx -s reload
fi
if [ -n "$(docker compose ps -q coturn)" ]; then
    docker compose restart coturn
fi
```

## 6. Start and verify DevPartner

```bash
cd /opt/devpartner
sudo chmod 700 /etc/letsencrypt/renewal-hooks/deploy/devpartner
sudo env RENEWED_LINEAGE=/etc/letsencrypt/live/devpartner /etc/letsencrypt/renewal-hooks/deploy/devpartner
sudo docker compose run --rm --no-deps web nginx -t
sudo docker compose up -d
sudo docker compose ps
sudo docker compose logs --tail 40 api
sudo systemctl enable --now certbot.timer
sudo certbot renew --dry-run
```

Check all four containers. Wait for Spring Boot to finish starting, then run `curl -fsS https://app.example.com/api/session` from your allowed computer. Expect a JSON session response. Confirm both login providers are enabled. Make TCP 443 public in the EC2 security group and try both sign-ins. Keep database and API ports private.

Use [the two-device call test](README.md#9-prove-the-relay-works) with accepted connections on Wi-Fi and mobile data. For this Docker deployment, change `VOICE_RELAY_ONLY=false` in `/opt/devpartner/api.env` after a successful two-way relay call. Keep the TURN secret and URLs. Apply the change outside active sessions.

```bash
cd /opt/devpartner
sudo docker compose up -d --no-deps --force-recreate api
```

Sign in again and make a fresh call. A plain restart does not reload changed environment variables. For call failures check `sudo docker compose logs --tail 50 coturn` locally and keep logs private.

## 7. Updates and data safety

- Run Compose commands from `/opt/devpartner`. `sudo docker compose ps` shows service status. Use `sudo docker compose stop` and `sudo docker compose start` to pause and resume these same containers.
- For a code update, test locally, keep the previous release, take a verified off-server backup and review database migrations. Install the new JAR and React build at the same paths during a maintenance window. Recreate the affected containers with `sudo docker compose up -d --no-deps --force-recreate api web`. API replacement interrupts sessions and calls. Review new image versions before pulling them.
- Keep the Compose project name stable. **Avoid `docker compose down -v`** because the `-v` option can delete PostgreSQL's volume. Schedule encrypted off-instance backups and test a restore. A Docker volume does not protect you if the EC2 disk is lost.
- Example one-off local backup in a private directory, to be copied to secure off-instance storage before changes. Verify that `pg_dump` exits successfully.

```bash
cd /opt/devpartner
umask 077
mkdir -p "$HOME/private-backups"
sudo docker compose exec -T db pg_dump -U devpartner_app -Fc devpartner \
    > "$HOME/private-backups/devpartner-$(date +%Y%m%d-%H%M%S).dump"
```

**What has been verified.** The example follows DevPartner's existing API paths, database migrations, OAuth callbacks and TURN server settings. It is documentation for an optional deployment. Docker Compose, certificate issuance, OAuth and a two-network voice call still need a live test on the target machine.
