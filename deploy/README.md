# Put DevPartner online and test a voice call

*First pilot · 29 December 2026 · The public deployment and two-network call still need testing.*

**Using Amazon EC2?** Start with [AWS costs, account setup, firewall and release upload](aws-ec2.md), then return here at [step 4](#4-install-the-server-software). Steps 1–3 below cover Oracle and Lightsail.

The goal is a call from a laptop on Wi-Fi in Delhi to a phone on mobile data in Patna. Both people open the same HTTPS link and sign in. We can start with one Ubuntu server, one public IPv4 address and one hostname. The website and TURN can share a hostname because they listen on different ports.

**Visitors need only a browser and a microphone for calls.** Here, self-hosted PostgreSQL means we administer the database on the rented cloud server. Only Spring Boot connects to it. The address `127.0.0.1` in the database configuration points to that server. Once deployed, the app runs with the developer's laptop switched off. The build and SSH steps below are for the person deploying DevPartner.

```text
Delhi browser  ─── HTTPS + WSS ───┐
                                  ├── Nginx ── React files
Patna browser  ─── HTTPS + WSS ───┘        └── Spring Boot ── PostgreSQL

Delhi browser  ═══════ WebRTC audio, direct if possible ═══════ Patna browser
               ╚════════════ via coturn when needed ══════════╝
```

STOMP delivers the ring, answer and connection details. [VoiceCallService](../backend/src/main/java/dev/devpartner/service/VoiceCallService.java) checks the friendship and keeps active calls in memory. Run **one Spring Boot instance** for now. Once a call is accepted, [VoiceIceService](../backend/src/main/java/dev/devpartner/service/VoiceIceService.java) creates temporary credentials. The [browser](../frontend/src/features/calls/useVoiceCall.js) fetches them from `/api/me/voice/{callId}/ice`. STUN helps discover possible routes. [TURN](https://webrtc.org/getting-started/turn-server) relays audio when a direct route fails.

## 1. Choose a server and a name

| Option | What to choose | Cost to plan for |
| --- | --- | --- |
| Try free first | [Oracle Cloud Always Free](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm), Ubuntu 24.04 LTS, Ampere A1 Flex, 1 OCPU, 6 GB RAM, 50 GB boot disk | $0 if eligible and within your account allowances. Oracle lists 10 TB outbound per month. Capacity can run out and idle VMs can be reclaimed. [Sign-up](https://www.oracle.com/cloud/free/faq/) includes card verification. |
| Paid alternative | [AWS Lightsail](https://aws.amazon.com/lightsail/pricing/), Mumbai, Linux with public IPv4, 2 GB RAM, 2 vCPUs, 60 GB SSD | $12/month before taxes. Mumbai gets half the listed 3 TB transfer, or 1.5 TB. Watch usage and overage charges. The 4 GB plan costs $24/month if you need more memory. |

[coturn](https://github.com/coturn/coturn) is open source. You can use the server's included transfer for calls without buying a calling API. Budget separately for domain registration, extra backups and excess traffic. Set a billing alert. Back up PostgreSQL off the VM before relying on it.

For a public pilot, use **Lightsail in Mumbai** if you want a predictable budget and an always-running server. [Lightsail charges per hour](https://docs.aws.amazon.com/lightsail/latest/userguide/amazon-lightsail-frequently-asked-questions-faq-billing-and-account-management.html) up to the instance plan's monthly price. It charges while the instance exists, even when stopped or idle. Keeping Spring Boot and PostgreSQL running avoids making the first visitor wait for them to start. Oracle's free VM can also stay running while available.

1. In [Oracle Compute](https://docs.oracle.com/en-us/iaas/Content/Compute/Tasks/launchinginstance.htm), open **Instances → Create instance** in your home region. Choose the free shape above and check the estimated cost. Use a [public subnet with an internet gateway](https://docs.oracle.com/en-us/iaas/Content/Network/Tasks/scenarioa.htm), assign a public IPv4 and save the SSH key privately. Choose an Indian home region if available when signing up. If A1 is unavailable, retry later or use the paid path.
2. For the paid path instead, open **Lightsail → Create instance → Mumbai → Linux/Unix → OS only → Ubuntu 24.04**, pick the IPv4 plan and save your key. Under **Networking**, [attach a static IP](https://docs.aws.amazon.com/lightsail/latest/userguide/understanding-static-ip-addresses-in-amazon-lightsail.html). AWS charges for unattached static addresses.
3. In your DNS dashboard point an **A record** such as `app.example.com` at the public IPv4. Use DNS-only mode so TURN traffic reaches the server directly. Omit an AAAA record for this IPv4-only setup. Use a domain you control for [Google production verification](https://developers.google.com/identity/protocols/oauth2/production-readiness/policy-compliance). A [free Duck DNS hostname](https://www.duckdns.org/about.jsp) can help with initial testing, but Google may require domain ownership verification that a shared domain cannot provide.
4. **Replace `app.example.com` everywhere below.** Check `Resolve-DnsName app.example.com -Type A` in PowerShell. It must show the VM's public IPv4. Log in using `ssh -i "C:\keys\devpartner.pem" ubuntu@app.example.com` with your own key path. Verify the SSH host fingerprint with the provider.

## 2. Allow the required ports

Set inbound rules in the Oracle subnet security list or network security group, or the [Lightsail firewall](https://docs.aws.amazon.com/lightsail/latest/userguide/amazon-lightsail-editing-firewall-rules.html). Also check the VM firewall. Allow normal outbound internet access including UDP for the relay.

| Destination port | Transport | Allowed source and purpose |
| --- | --- | --- |
| 22 | TCP | Your admin IP only, for SSH |
| 80, 443 | TCP | Internet, for certificate checks, HTTPS and secure WebSockets |
| 3478 | UDP and TCP | Internet, for STUN and TURN |
| 5349 | TCP | Internet, for TURN over TLS |
| 49152–49251 | UDP | Internet, for the exact relay range in [our template](turn/turnserver.conf.example) |

Keep `5432` (PostgreSQL), `8090` (Spring Boot) and `5173` (Vite development server) private. Never expose all ports to fix a call.

On **Oracle's Ubuntu image**, preserve the platform rules. [Oracle warns against enabling UFW](https://docs.oracle.com/en-us/iaas/Content/Compute/known-issues.htm). On a fresh instance, before installing Docker, inspect `sudo iptables -L INPUT -n --line-numbers`. If the default input rules reject the ports, add these allows once and [save the rules](https://docs.oracle.com/en-us/iaas/Content/developer/apache-on-ubuntu/01oci-ubuntu-apache-summary.htm).

```bash
sudo iptables -I INPUT 1 -p tcp -m multiport --dports 80,443,3478,5349 -j ACCEPT
sudo iptables -I INPUT 1 -p udp --dport 3478 -j ACCEPT
sudo iptables -I INPUT 1 -p udp --dport 49152:49251 -j ACCEPT
sudo netfilter-persistent save
```

## 3. Build locally and upload the release

Use **PowerShell on your PC** in the DevPartner folder, with Java 21, Maven 3.9, Node 24 and a local test PostgreSQL database configured for the backend tests. Stop if any command fails. Stop the local development servers first, as `npm ci` replaces installed packages and Maven rebuilds the JAR.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
Push-Location frontend
npm ci
npm test
npm run build
Pop-Location
Push-Location backend
mvn clean package
Pop-Location

$key = "C:\keys\devpartner.pem"
$target = "ubuntu@app.example.com"
scp -i $key -r frontend/dist backend/db "${target}:~/"
scp -i $key backend/target/devpartner-api-0.1.0.jar deploy/turn/compose.yaml deploy/turn/turnserver.conf.example "${target}:~/"
ssh -i $key $target
```

Keep your local `.env`, SSH key and database backups off the web root and out of Git. The upload contains only the release, migrations and public configuration templates.

## 4. Install the server software

From here, commands are for the **Ubuntu SSH terminal** unless marked otherwise. This assumes a new VM. Use the [PostgreSQL Ubuntu repository](https://www.postgresql.org/download/linux/ubuntu/) for version 18, matching the local database.

```bash
sudo apt update
sudo apt install -y openjdk-21-jre-headless nginx certbot python3-certbot-nginx docker.io docker-compose-v2 postgresql-common openssl
sudo /usr/share/postgresql-common/pgdg/apt.postgresql.org.sh
sudo apt update
sudo apt install -y postgresql-18
sudo systemctl enable --now nginx docker postgresql
sudo docker compose version
pg_lsclusters
sudo useradd --system --home-dir /opt/devpartner --shell /usr/sbin/nologin devpartner
sudo install -d -m 755 /opt/devpartner /var/www/devpartner
sudo install -m 644 ~/devpartner-api-0.1.0.jar /opt/devpartner/app.jar
sudo cp -R ~/dist/. /var/www/devpartner/
sudo chmod -R a+rX /var/www/devpartner
sudo -u postgres createuser --pwprompt devpartner_app
sudo -u postgres createdb --owner=devpartner_app devpartner
```

Use a new database password. Confirm the version 18 cluster runs on port 5432. The [database owner](https://www.postgresql.org/docs/18/app-createdb.html) is `devpartner_app`. Step 8 covers fresh tables and migration of existing data.

## 5. Put Nginx in front of React and Spring Boot

Use `sudoedit /etc/nginx/sites-available/devpartner`. Paste this with your hostname. Nginx serves the React build and forwards the same routes as [Vite did locally](../frontend/vite.config.js). The [WebSocket upgrade headers](https://nginx.org/en/docs/http/websocket.html) let STOMP reach Spring. Access logging is off here to keep OAuth callback codes out of the standard request log.

```nginx
map $http_upgrade $devpartner_connection {
    default upgrade;
    ''      close;
}

server {
    listen 80;
    server_name app.example.com;
    root /var/www/devpartner;
    access_log off;

    location ~ ^/(api|oauth2|login/oauth2|ws)/ {
        # Match Spring's maximum request size for profile files.
        client_max_body_size 6m;
        proxy_pass http://127.0.0.1:8090;
        proxy_http_version 1.1;
        proxy_set_header Host $server_name;
        proxy_set_header Forwarded "";
        proxy_set_header X-Forwarded-Host $server_name;
        proxy_set_header X-Forwarded-Port $server_port;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header X-Forwarded-Prefix "";
        proxy_set_header X-Forwarded-Ssl "";
        proxy_set_header X-Forwarded-For $remote_addr;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection $devpartner_connection;
        proxy_read_timeout 3600s;
    }

    # Vite includes a content hash in the filenames of bundled assets.
    location = /robots.txt {
        default_type text/plain;
        try_files $uri =404;
    }

    location /assets/ {
        try_files $uri =404;
        gzip on;
        gzip_vary on;
        gzip_types text/css application/javascript text/javascript image/svg+xml;
        add_header Cache-Control "public, max-age=31536000, immutable";
    }

    location / {
        add_header Cache-Control "no-cache";
        try_files $uri $uri/ /index.html;
    }
}
```

Enable the site and request a [Let's Encrypt certificate](https://letsencrypt.org/getting-started/) through [Certbot](https://eff-certbot.readthedocs.io/en/stable/using.html#nginx). Port 80 must be reachable for validation. The browser requires a [secure page for the microphone](https://developer.mozilla.org/en-US/docs/Web/API/MediaDevices/getUserMedia).

```bash
sudo ln -s /etc/nginx/sites-available/devpartner /etc/nginx/sites-enabled/devpartner
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx --redirect --cert-name devpartner -d app.example.com
curl --resolve app.example.com:443:127.0.0.1 -I https://app.example.com/
```

Expect HTTP 200 for the homepage. The `--resolve` option checks Nginx and the certificate from within the VM. Also open the site from your PC to verify public access. The API will be unavailable until Step 8. Restrict inbound 443 to your own IP until the schema is ready. Keep 80 reachable for certificate issuance and renewal.

## 6. Give Google and GitHub the public callback URLs

Use separate production clients so local development can continue. Revoke and replace any secrets previously shared in chat or screenshots. Choose new production passwords and keep them in a password manager. For public Google sign-in, review [Google's audience settings](https://support.google.com/cloud/answer/15549945?hl=en) and complete applicable branding, domain and privacy requirements.

| Provider | Where to configure | Exact URL after replacing the hostname |
| --- | --- | --- |
| [Google](https://developers.google.com/identity/protocols/oauth2/web-server) | Google Auth Platform → Clients → Web application → Authorized redirect URIs | `https://app.example.com/login/oauth2/code/google` |
| [GitHub](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/creating-an-oauth-app) | Settings → Developer settings → OAuth Apps → Authorization callback URL | `https://app.example.com/login/oauth2/code/github` |

Use `https://app.example.com` as the homepage and as `APP_ORIGIN` without a trailing slash. [SecurityConfig](../backend/src/main/java/dev/devpartner/config/SecurityConfig.java) builds both callbacks from this value. Only the server needs the provider secrets. Each visitor uses their own Google or GitHub account.

## 7. Run coturn on the same machine

Check `ip -4 address show scope global`. Find the address of the VM's main network interface, ignoring the Docker bridge. Compare it with the public IPv4 from the cloud dashboard.

```bash
sudo install -d -m 700 /opt/devpartner/turn
sudo install -m 600 ~/compose.yaml /opt/devpartner/turn/compose.yaml
sudo install -m 600 ~/turnserver.conf.example /opt/devpartner/turn/turnserver.conf
sudo docker pull coturn/coturn:4.19.2-r0
openssl rand -hex 32
```

Generate that random value **once in a private terminal**. Save it securely. Edit `sudoedit /opt/devpartner/turn/turnserver.conf`. Change the following entries in place, keeping the template's `use-auth-secret`, relay range, quotas, certificate paths and denied peer ranges. Example addresses below are for illustration only.

```ini
listening-ip=10.0.0.15
relay-ip=10.0.0.15
external-ip=203.0.113.10/10.0.0.15
realm=app.example.com
static-auth-secret=REPLACE_WITH_GENERATED_HEX
```

Here the interface has `10.0.0.15` and the provider maps public `203.0.113.10` to it. With one-to-one NAT, [map public IP to interface IP](https://github.com/coturn/coturn/blob/4.19.2/examples/etc/turnserver.conf) and preserve the relay port numbers. If the interface itself has the public IP, use it in both fields and leave `external-ip` commented out.

The [pinned image](https://github.com/coturn/coturn/blob/4.19.2/docker/coturn/debian/Dockerfile) normally detects the external IP automatically. Use a [Compose override](https://docs.docker.com/compose/how-tos/multiple-compose-files/merge/) on the VM so the explicit mapping above takes precedence. Create `/opt/devpartner/turn/compose.override.yaml` with `sudoedit`.

```yaml
services:
  coturn:
    command: ["-c", "/etc/coturn/turnserver.conf", "--log-file=stdout"]
```

### Give TURN the certificate and refresh it at renewal

The [project Compose file](turn/compose.yaml) mounts the configuration and TLS directory read-only. Create `/etc/letsencrypt/renewal-hooks/deploy/devpartner-turn` with `sudoedit`. This [Certbot deploy hook](https://eff-certbot.readthedocs.io/en/stable/using.html#renewing-certificates) copies the renewed certificate and key with restricted permissions. Restarting the relay can interrupt active relayed calls.

```sh
#!/bin/sh
set -eu
cert=/etc/letsencrypt/live/devpartner
[ "$RENEWED_LINEAGE" = "$cert" ] || exit 0
cd /opt/devpartner/turn
gid=$(docker run --rm --entrypoint id coturn/coturn:4.19.2-r0 -g)
chown root:"$gid" turnserver.conf
chmod 640 turnserver.conf
install -d -m 750 -g "$gid" tls
install -m 640 -g "$gid" "$cert/fullchain.pem" tls/fullchain.pem
install -m 640 -g "$gid" "$cert/privkey.pem" tls/privkey.pem
docker compose up -d --force-recreate coturn
```

Run it once to start coturn. Keep the outer relay directory accessible only to root.

```bash
sudo chmod 700 /etc/letsencrypt/renewal-hooks/deploy/devpartner-turn
sudo env RENEWED_LINEAGE=/etc/letsencrypt/live/devpartner /etc/letsencrypt/renewal-hooks/deploy/devpartner-turn
sudo docker compose -f /opt/devpartner/turn/compose.yaml -f /opt/devpartner/turn/compose.override.yaml ps
sudo systemctl enable --now certbot.timer
sudo certbot renew --dry-run
```

The dry run checks renewal. It does not prove that calls work. The phone test in Step 9 does that.

## 8. Configure Spring Boot and choose a database path

Create the environment file once on the new machine and restrict access **before** entering secrets.

```bash
sudo touch /etc/devpartner.env
sudo chmod 600 /etc/devpartner.env
sudoedit /etc/devpartner.env
```

Paste these settings and replace every placeholder. Use the **same generated hex value** you put in `static-auth-secret`. Keep all credentials out of React and Git. The temporary test policy forces audio through TURN.

```properties
APP_ORIGIN=https://app.example.com
DB_URL=jdbc:postgresql://127.0.0.1:5432/devpartner
DB_USER=devpartner_app
DB_PASSWORD=REPLACE_WITH_NEW_DATABASE_PASSWORD
JPA_DDL_AUTO=validate
GOOGLE_CLIENT_ID=REPLACE_WITH_GOOGLE_ID
GOOGLE_CLIENT_SECRET=REPLACE_WITH_GOOGLE_SECRET
GITHUB_CLIENT_ID=REPLACE_WITH_GITHUB_ID
GITHUB_CLIENT_SECRET=REPLACE_WITH_GITHUB_SECRET
SERVER_SERVLET_SESSION_COOKIE_SECURE=true
STUN_URLS=stun:app.example.com:3478
TURN_URLS=turn:app.example.com:3478?transport=udp,turn:app.example.com:3478?transport=tcp,turns:app.example.com:5349?transport=tcp
TURN_SHARED_SECRET=REPLACE_WITH_GENERATED_HEX
TURN_TTL_SECONDS=7200
VOICE_RELAY_ONLY=true
```

Use `sudoedit /etc/systemd/system/devpartner.service` for the service. The [Spring Boot 4.1 proxy setting](https://docs.spring.io/spring-boot/4.1/how-to/webserver.html) lets the backend recognize HTTPS behind Nginx. Retain the project's `127.0.0.1:8090` binding so the public can only reach it through Nginx.

```ini
[Unit]
Description=DevPartner Spring Boot API
After=network.target postgresql.service

[Service]
User=devpartner
WorkingDirectory=/opt/devpartner
EnvironmentFile=/etc/devpartner.env
ExecStart=/usr/bin/java -Xmx640m -jar /opt/devpartner/app.jar --server.forward-headers-strategy=framework
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
```

Run `sudo systemctl daemon-reload`. **Choose exactly one database path before starting the public app.**

### A. Start empty for a new pilot

Upload the complete `backend/db` directory as shown in Step 3. Leave `JPA_DDL_AUTO=validate`. With the API stopped, use the database owner's account to initialize the **empty** database once.

```bash
sudo systemctl stop devpartner
psql -h 127.0.0.1 -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f ~/db/init.sql
```

Confirm the final [V10 transaction](../backend/db/migrations/V10__network.sql) committed. Both test users will need profiles and an accepted connection on the new database.

### B. Preserve the existing accounts, connections and chat history

Use this only for a trusted, fully migrated local PostgreSQL 18 database that you are authorized to transfer. Keep it backed up. Pause writes for the final copy. In PowerShell, use the PostgreSQL 18 [pg_dump](https://www.postgresql.org/docs/18/app-pgdump.html) utility, entering your local password when prompted. Reuse the `$key` and `$target` settings from Step 3. Keep this sensitive backup private.

```powershell
$dump = Join-Path $env:TEMP "devpartner-transfer.dump"
& "C:\Program Files\PostgreSQL\18\bin\pg_dump.exe" -h 127.0.0.1 -U postgres -Fc -f $dump devpartner
ssh -i $key $target "install -d -m 700 ~/db-transfer"
scp -i $key $dump "${target}:~/db-transfer/"
```

On Ubuntu, [restore](https://www.postgresql.org/docs/18/app-pgrestore.html) into the **empty** database from Step 4. Skip the fresh-schema path. Do not rerun already-applied migrations.

```bash
pg_restore -h 127.0.0.1 -U devpartner_app --no-owner --no-privileges --exit-on-error --single-transaction -d devpartner ~/db-transfer/devpartner-transfer.dump
```

Leave `JPA_DDL_AUTO=validate`. Verify expected profiles and chats after startup. Remove the temporary transfer copies after verifying the restore and securing a backup.

### Start the app after either path

Run the last command after the logs report that Spring has started.

```bash
sudo systemctl enable --now devpartner
sudo journalctl -u devpartner -n 40 --no-pager
curl --resolve app.example.com:443:127.0.0.1 -i https://app.example.com/api/session
```

Expect HTTP 200 and a JSON session response with your configured providers enabled. Allow port 443 publicly now. Sign in from both devices. [Realtime.jsx](../frontend/src/shared/api/Realtime.jsx) automatically uses `wss://app.example.com/ws/chat` once signed in.

### Check startup speed after deployment

Open the public link in a new browser profile after an idle period. Test mobile data and Wi-Fi separately. In the [Chrome Network panel](https://developer.chrome.com/docs/devtools/network/reference/), disable the browser cache and reload. Check that `/api/session` returns JSON, sign-in links work and the browser fetches one WebP illustration. Time a returning user's dashboard as well. Exclude the time someone spends entering credentials at Google or GitHub.

Aim for a usable page in under 10 seconds in both cases. A retry message or a failed request counts as a failed load. Repeat with the cache enabled to check that versioned assets are reused. Keep the [compression](https://nginx.org/en/docs/http/ngx_http_gzip_module.html) and [long cache lifetime](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/Caching) above limited to static files. Never cache personal API responses in a shared proxy.

## 9. Prove the relay works

1. Connect a laptop to Wi-Fi and a second device to mobile data with Wi-Fi turned off. Use two accounts with DevPartner open. Allow microphone access.
2. If starting empty, give both profiles five matching skills such as Java, SpringBoot, React, Git and PostgreSQL. Use **Discover → Connect** and have the other person accept in **Requests**.
3. Send a chat message first. If it arrives instantly, the shared WebSocket connection is working. Open the conversation, choose **Call**, then **Accept** on the other device. Ringing alone proves only that signaling reached the other person.
4. With `VOICE_RELAY_ONLY=true`, have each person speak a different sentence and ask the other to repeat it. Try **Mute**, unmute, then **Hang up**. Test **Decline** on another call. [Relay-only mode](https://developer.mozilla.org/en-US/docs/Web/API/RTCPeerConnection/RTCPeerConnection#icetransportpolicy) makes successful two-way audio evidence that TURN carried the call.
5. Change `VOICE_RELAY_ONLY=false` in `/etc/devpartner.env` and run `sudo systemctl restart devpartner` after the test call ends. Sign in again if needed and make a fresh call. Now WebRTC can use direct audio when possible and TURN when needed. Leave the TURN URLs and secret configured.

### If something fails

| Symptom | Check first |
| --- | --- |
| HTTPS certificate fails | DNS A record, stale AAAA record, inbound TCP 80 and `sudo nginx -t`. |
| Google or GitHub returns a login error | Match scheme, hostname and callback path exactly. Check `APP_ORIGIN`, new credentials and the provider's audience settings. |
| Page loads but the API returns 502 | Run `sudo systemctl status devpartner` and `sudo journalctl -u devpartner -n 60`. Check database credentials, migrations and port 8090. |
| Chat fails or the call never rings | Both accounts must be signed in, connected and online. Check the browser Network panel for a `101` upgrade on `/ws/chat`. |
| Call rings but audio fails | Check microphone access, the ICE request, coturn logs, matching secret, certificate name, external IP mapping and both firewalls. Use `sudo docker compose -f /opt/devpartner/turn/compose.yaml logs --tail 50 coturn`. Keep logs and credentials private. |
| Only a restrictive office network fails | A network that allows only TCP 443 can block these TURN ports. A dedicated TURN IP offering TLS on 443 is a later option. Nginx already uses 443 on this VM. |

This is a setup plan. A two-device call on separate networks still needs to be verified on your deployment.
