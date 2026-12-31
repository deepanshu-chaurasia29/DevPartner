# Phase 2 • Deploy DevPartner manually to EC2

Use this guide for **mydevpartner.online**, an Ubuntu 24.04 Arm64 EC2 instance and a private Docker Hub repository called `devpartner`. You run each command. Nothing here creates an EC2 instance or a GitHub Actions workflow.

**Start with the checklist.** Run the numbered sections in order. Stop at any failed command. This is a first installation in `/opt/devpartner-live`. If the server already hosts a site, DevPartner containers, a database or a certificate for this domain, review those resources before proceeding. Do not overwrite them or run the older JAR installer with this setup.

## What to have ready

| Where | What you need |
| --- | --- |
| Laptop | Windows PowerShell, Docker Desktop running in Linux mode, Buildx, both Dockerfiles, working local app, a private SSH key and the prepared `devpartner-phase2.tar.gz` |
| [Docker Hub](https://hub.docker.com/) | Your Docker ID, private `devpartner` repository, permission to push from Windows, separate read-only token for EC2 |
| [AWS EC2](https://console.aws.amazon.com/ec2/home?region=ap-south-1#Instances:) | Running Ubuntu server, current public and private IPv4 addresses, SSH access, space on disk and normal outbound internet access |
| Domain | DNS access for `mydevpartner.online` and an email address for Let's Encrypt |
| [Google](https://console.cloud.google.com/auth/clients) and [GitHub](https://github.com/settings/developers) | Production OAuth app IDs and new secrets. Keep your local clients for local testing |
| Password manager | Three different random values for the PostgreSQL administrator, the application database user and TURN. Use 64 hexadecimal characters each |
| Database decision | Start empty or restore an authorized, tested backup. Choose **one** in step 10 |

Use the following names consistently.

| Name | Value |
| --- | --- |
| Domain | `mydevpartner.online` without `www` |
| Website | `https://mydevpartner.online` |
| Database / application user | `devpartner` / `devpartner_app` |
| Docker Hub images | `YOUR_DOCKER_ID/devpartner:backend-1.0` and `YOUR_DOCKER_ID/devpartner:frontend-1.0` |
| API address inside Compose | `http://api:8090` |
| PostgreSQL address inside Compose | `db:5432` |
| Production project / volume | `devpartner-live` / `devpartner-live_pgdata` |

```text
Windows PC ── Buildx → private Docker Hub ── pull → EC2
           └─ SCP → configuration templates + database schema → EC2

Browser → HTTPS/WSS → web (Nginx + React) → api (Spring Boot) → db (PostgreSQL)
Browser ↔ WebRTC audio directly, or through coturn on the EC2 host network
```

The [Compose file](../../docker-compose.prod.yml) uses your two application images. It has no source build instructions or mounts for a local JAR or React build. PostgreSQL and coturn use their published images. Keep one API replica for the current in-memory signaling state.

**What to upload.** Use the prepared `deploy\ec2-manual\devpartner-phase2.tar.gz`. It includes the server files below and the required database scripts. No manual copying of individual configuration files is required.

| Source file | Where it goes on EC2 under `/opt/devpartner-live` |
| --- | --- |
| [docker-compose.prod.yml](../../docker-compose.prod.yml) | `compose.yaml` defines the four services |
| [images.env.example](images.env.example) | `.env` sets the Docker Hub namespace and version |
| [db.env.example](db.env.example) | `db.env` holds the new PostgreSQL administrator password |
| [api.env.example](api.env.example) | `api.env` holds the application password, OAuth secrets and TURN settings |
| [turnserver.conf.example](turnserver.conf.example) | `turnserver.conf` maps EC2 addresses and restricts relay access |
| [nginx-http.conf](nginx-http.conf) | First version of `site/default.conf` for certificate issuance |
| [nginx-https.conf](nginx-https.conf) | Final version of `site/default.conf` for the website, API and WebSocket |
| [renew-devpartner.sh](renew-devpartner.sh) | A Certbot hook updates TLS files after certificate renewal |
| [Database schema](../../backend/db/init.sql) and migrations | `schema/init.sql` and `schema/migrations/` in the bundle |

## 1. Check the local release • Windows PowerShell

The last local screenshot showed a session error. Confirm it is resolved before publishing these images. If you already completed the two-account tests, go to step 2.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
docker ps -a --filter "name=devpartner-db"
docker compose ps -a
curl.exe -fsS http://127.0.0.1:5173/api/session
```

Expect JSON with both providers enabled. If you stopped the local stack, follow the [local startup steps](../local/README.md#8-stop-restart-and-rebuild). If the page still shows a connection error, inspect `docker compose logs --tail 60 api web` and `docker exec devpartner-db pg_isready -U postgres`. A 502 usually means Nginx cannot reach the API. A session URL returning the React page suggests an incorrect proxy configuration. Resolve any failure and test both logins and chat. Keep logs private.

## 2. Prepare your AWS instance and DNS • Browser

1. In **EC2 → Instances**, select the running instance. Record its **current public IPv4**, **private IPv4** and **instance type**. Earlier the server reported `aarch64`. The build below targets that CPU. A [fixed Elastic IP](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/elastic-ip-addresses-eip.html) avoids updating DNS and TURN after a stop/start. Check the IPv4 charge before allocating one.
2. In your domain provider, set **A → @ → current EC2 public IPv4**. Use one DNS-only record. Remove a conflicting parked entry or stale AAAA record only if it belongs to this site and is incorrect. The setup uses only the root hostname.
3. In **EC2 → Instances → Security → security group → Edit inbound rules**, use the [AWS inbound rule settings](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/security-group-rules-reference.html) below. Save. Check other attached groups for overly broad access.

| Protocol | Port | Source | Purpose |
| --- | --- | --- | --- |
| TCP | 22 | Your current public IPv4 /32 | SSH and SCP |
| TCP | 80 | 0.0.0.0/0 | Certificate validation and renewal |
| TCP | 443 | Your IP initially, then 0.0.0.0/0 in step 13 | Website, OAuth, secure chat |
| TCP | 3478 | 0.0.0.0/0 | TURN |
| UDP | 3478 | 0.0.0.0/0 | STUN and TURN |
| TCP | 5349 | 0.0.0.0/0 | TURN over TLS |
| UDP | 49152–49251 | 0.0.0.0/0 | TURN relay range |

Leave PostgreSQL 5432, API 8090 and Vite 5173 closed. Keep the security group and any host firewall consistent. The EC2 public subnet needs an [internet gateway](https://docs.aws.amazon.com/vpc/latest/userguide/VPC_Internet_Gateway.html) and outbound connectivity, including UDP. Docker can publish ports directly through the host firewall, so keep AWS rules restrictive.

## 3. Register the public sign-in URLs • Browser

- **Google Auth Platform → Clients → Create client → Web application.** Under **Authorized redirect URIs**, save `https://mydevpartner.online/login/oauth2/code/google`. Check the audience, publishing status and any domain verification requested by Google. See [Google web OAuth](https://developers.google.com/identity/protocols/oauth2/web-server).
- **GitHub → Settings → Developer settings → OAuth Apps → New OAuth App.** Enter a name, homepage `https://mydevpartner.online` and authorization callback `https://mydevpartner.online/login/oauth2/code/github`. Register the app and generate a client secret. See [GitHub OAuth Apps](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/creating-an-oauth-app).

Save both pairs in a password manager. Revoke any previously shared secrets. No private credentials belong in Dockerfiles, React, the archive, Docker Hub tags, screenshots or Git.

## 4. Create a read-only EC2 token • Docker Hub

Open Docker Home → avatar → **Account settings → Personal access tokens → Generate new token**. Name it `devpartner-ec2-pull`, choose an expiration and **Repo Read-only**. The default public-only scope cannot pull private images. Cloud Sandboxes access is unnecessary. Copy the token into your password manager. A personal token can read other repositories that the account can read. We sign out of EC2 after pulling.

See [Docker's token instructions](https://docs.docker.com/security/access-tokens/personal-access-tokens) and [permissions](https://docs.docker.com/security/access-tokens/reference/). For Windows, use your normal browser login with push permission. If a token is required on Windows, use a separate token with Repo Read & Write.

## 5. Set your deployment values • Windows PowerShell

Use the same PowerShell window through step 7. Replace the Docker ID and public IP. Update the key path if needed. The repository and tags are lowercase.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
$Hub = 'YOUR_DOCKER_ID'
$Version = '1.0'
$Repo = "$Hub/devpartner"
$Ip = 'YOUR_CURRENT_EC2_PUBLIC_IPV4'
$Key = 'C:\keys\devpartner.pem'
$Server = "ubuntu@$Ip"
$Bundle = '.\deploy\ec2-manual\devpartner-phase2.tar.gz'
Resolve-DnsName mydevpartner.online -Type A
Test-NetConnection $Ip -Port 22
ssh -i $Key $Server 'uname -m'
```

Confirm DNS matches the EC2 public IP, TCP succeeds and SSH reports `aarch64`. If your actual server is `x86_64`, use `linux/amd64` in the next commands. For SSH timeouts compare `curl.exe -4 https://checkip.amazonaws.com` with the TCP 22 source. If asked to trust a host key, verify its fingerprint using the EC2 system log. Never bypass a host-key warning.

## 6. Build, tag and push the release • Windows PowerShell

Open Docker Desktop. Check that `devpartner` exists under your own namespace and is private. Authorize [Docker login](https://docs.docker.com/reference/cli/docker/login/) with that account.

```powershell
docker login
docker buildx inspect --bootstrap
```

The builder should list `linux/arm64`. Existing local x64 images cannot be converted by changing the tag. The [Buildx platform setting](https://docs.docker.com/build/building/multi-platform/) produces binaries for the server. The following release tags do not replace your local Phase 1 tags.

```powershell
docker buildx build --platform linux/arm64 --load -t "${Repo}:backend-$Version" .\backend
docker buildx build --platform linux/arm64 --load -t "${Repo}:frontend-$Version" .\frontend
docker image inspect "${Repo}:backend-$Version" "${Repo}:frontend-$Version" --format '{{.Os}}/{{.Architecture}}'
```

Expect two `linux/arm64` lines. Stop if either build failed. If you have published these tags before, choose a new version and rebuild both tags. Never put credentials into the images.

```powershell
docker push "${Repo}:backend-$Version"
docker push "${Repo}:frontend-$Version"
```

Open **Docker Hub → My Hub → Repositories → devpartner → Tags**. Confirm both tags and keep the push digests for your release record.

## 7. Upload the configuration bundle • Windows PowerShell

```powershell
Get-FileHash -Algorithm SHA256 $Bundle
scp -i $Key $Bundle "${Server}:devpartner-phase2.tar.gz"
ssh -i $Key $Server
```

The archive has the production Compose file, Nginx configurations, blank environment templates, a TURN template, a certificate renewal hook and the SQL schema through V10. It carries no application images, local database dump, SSH key or private settings. The old `devpartner-ec2.tar.gz` and `setup.sh` are for a different deployment method. Leave them alone.

## 8. Install the tools and unpack • Ubuntu SSH terminal

All remaining commands run on EC2 unless marked **Windows**. First compare the SHA-256 below with the Windows result, ignoring letter case. Confirm disk space, ports and whether a previous installation exists.

```bash
sha256sum ~/devpartner-phase2.tar.gz
df -h /
free -h
sudo ss -lntu
ls -ld /opt/devpartner* /etc/letsencrypt/live/mydevpartner.online 2>/dev/null || true
```

If existing resources or occupied web and TURN ports belong to another installation, stop and plan an upgrade. No command below should replace a running deployment. If Docker Engine and Compose v2 are already installed, keep that installation and install only missing tools such as Certbot. On a fresh Ubuntu 24.04 server, use the following [Ubuntu packages](https://docs.docker.com/engine/install/ubuntu/).

```bash
sudo apt update
sudo apt install -y docker.io docker-compose-v2 certbot openssl curl nano
sudo systemctl enable --now docker
sudo docker compose version
sudo docker ps -a
sudo docker volume ls
```

Stop if a previous `devpartner-live` project or `devpartner-live_pgdata` volume exists. Prepare the new directory once. If `mkdir` says it already exists, do not overwrite its files.

```bash
sudo mkdir -m 755 /opt/devpartner-live
cd /opt/devpartner-live
sudo tar --no-same-owner -xzf "$HOME/devpartner-phase2.tar.gz" -C /opt/devpartner-live
sudo install -d -m 755 site acme
sudo install -d -m 700 tls
sudo install -m 644 nginx-http.conf site/default.conf
sudo install -m 600 images.env.example .env
sudo install -m 600 db.env.example db.env
sudo install -m 600 api.env.example api.env
sudo install -m 600 turnserver.conf.example turnserver.conf
```

**Do not repeat the template copy commands once you have entered real values.** In any later SSH session, use `cd /opt/devpartner-live` first.

## 9. Fill in four files • Ubuntu

Run `openssl rand -hex 32` three times in a private terminal or use a password manager to generate three separate random 64-character hex values. Label them **admin**, **app** and **TURN**. Save them securely. Do not share this output. Open one file at a time. In nano use **Ctrl+O → Enter → Ctrl+X** to save and exit.

| Command | What to enter |
| --- | --- |
| `sudo nano .env` | Set `HUB_USER` to the same Docker ID or namespace as `$Hub`, without `/devpartner`. Set `VERSION=1.0` or the version you pushed. No Docker token goes here. |
| `sudo nano db.env` | Set `POSTGRES_PASSWORD` to the **admin** value. PostgreSQL uses this when first creating its volume. |
| `sudo nano api.env` | Set `DB_PASSWORD` to **app**, fill both production OAuth ID and secret pairs and set `TURN_SHARED_SECRET` to **TURN**. Leave `VOICE_RELAY_ONLY=true` for the first call. |
| `sudo nano turnserver.conf` | Replace all `PRIVATE_IPV4` values with this instance's private IPv4, `PUBLIC_IPV4` with its public IPv4 and `REPLACE_WITH_TURN_SECRET` with exactly the same **TURN** value. |

Use one line per setting. Replace only the blanks and placeholders. Do not include quotes around TURN's hex secret. Compare `ip -4 address show scope global` with the EC2 console. For example, if the *illustrative* public and private IPs are `203.0.113.10` and `10.0.0.15`, the three address lines are:

```ini
listening-ip=10.0.0.15
relay-ip=10.0.0.15
external-ip=203.0.113.10/10.0.0.15
```

The [coturn configuration](https://github.com/coturn/coturn/blob/4.19.2/examples/etc/turnserver.conf) uses the private address on Ubuntu and advertises the public one. The realm and HTTPS hostname are already set to `mydevpartner.online`. Keep the shared secret on the server. The API gives temporary relay credentials to accepted call participants.

Check for blanks without printing secrets. If the first command lists any files, fill the missing values before continuing. Use `--quiet` when validating Compose.

```bash
sudo grep -El '=$|PRIVATE_IPV4|PUBLIC_IPV4|REPLACE_WITH_' .env db.env api.env turnserver.conf
sudo docker compose config --quiet
```

## 10. Pull images and set up PostgreSQL • Ubuntu

Use the same account as on Windows unless another authorized account has access to the private repository. Enter the **read-only Docker Hub token** at the password prompt. Keep Docker commands under the same Linux user. Here we use `sudo -H` for both login and pull.

```bash
cd /opt/devpartner-live
sudo -H docker login --username YOUR_DOCKER_ID
sudo -H docker compose pull
sudo docker image ls
```

Look for your two release tags and `postgres:18` and `coturn/coturn:4.19.2-r0` in `docker image ls`. If all pulls succeeded, sign out of the registry on this new server. Images stay available locally.

```bash
sudo -H docker logout
sudo docker compose up -d --pull never --wait db
sudo docker compose ps
```

Expect `db` to become healthy. The database volume is mounted at `/var/lib/postgresql` for [PostgreSQL 18](https://github.com/docker-library/docs/blob/master/postgres/README.md#pgdata). For a **new database only**, create its role and database. At the two password prompts enter the **app** value that matches `DB_PASSWORD`.

```bash
sudo docker compose exec db createuser -U postgres --pwprompt devpartner_app
sudo docker compose exec db createdb -U postgres --owner=devpartner_app devpartner
```

Choose **A or B**. Never run both against the same database. If the role, database or tables already exist, check their state before proceeding. Never delete the volume to resolve an initialization error.

### A. Start with a new empty cloud database

Only for the empty database created above, run [the schema](../../backend/db/init.sql) once.

```bash
sudo docker compose exec db psql -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f /schema/init.sql
```

Expect the migration through V10 to commit. This creates no demo accounts. Local profiles and chats remain on your PC. Continue at **Check the database**.

### B. Bring over your existing local Docker profiles and chats

Only transfer a trusted, tested backup that you have permission to move. Verify that the local Docker database uses the same V10 schema. Pause writes for the final copy. Never put the backup in the repository, web root or Docker Hub.

**Windows PowerShell, in a second window.** Set `$Ip` and `$Key` again. This uses the container's [pg_dump](https://www.postgresql.org/docs/18/app-pgdump.html) to avoid binary redirection issues in Windows PowerShell.

```powershell
$Ip = 'YOUR_CURRENT_EC2_PUBLIC_IPV4'
$Key = 'C:\keys\devpartner.pem'
$Dump = Join-Path $env:TEMP 'devpartner-transfer.dump'
docker exec --user postgres devpartner-db pg_dump -U devpartner_app -Fc -f /tmp/devpartner-transfer.dump devpartner
docker cp devpartner-db:/tmp/devpartner-transfer.dump $Dump
ssh -i $Key "ubuntu@$Ip" 'install -d -m 700 ~/private-transfer'
scp -i $Key $Dump "ubuntu@$($Ip):private-transfer/devpartner-transfer.dump"
```

**Back in Ubuntu**, restore the backup into the new empty database. Skip the schema command from path A.

```bash
cd /opt/devpartner-live
sudo docker compose exec -T db pg_restore -U devpartner_app -d devpartner \
    --no-owner --no-privileges --exit-on-error --single-transaction \
    < "$HOME/private-transfer/devpartner-transfer.dump"
```

Compare expected accounts and chats before switching users over. Securely remove temporary transfer copies after validating the restore and retaining a separate encrypted backup.

### Check the database

```bash
sudo docker compose exec db psql -U devpartner_app -d devpartner -P pager=off -c '\dt'
```

Expect `profiles`, `connection_requests`, `chat_messages` and the other application tables. Keep Hibernate in validate mode.

## 11. Get the HTTPS certificate • Ubuntu

The first Nginx configuration serves only the certificate challenge on port 80. It returns 503 for the homepage until step 12. Recheck that DNS resolves only to the instance public IPv4.

```bash
cd /opt/devpartner-live
getent ahostsv4 mydevpartner.online
sudo docker compose up -d --pull never web
sudo docker compose exec web nginx -t
sudo certbot certonly --webroot -w /opt/devpartner-live/acme --cert-name mydevpartner.online -d mydevpartner.online
```

Follow Certbot's email and terms prompts. The [HTTP-01 check](https://letsencrypt.org/docs/challenge-types/) requires public TCP 80. If verification fails, correct DNS, the firewall or the web server before continuing. Leave port 80 open for subsequent renewals.

Install the [certificate renewal hook](renew-devpartner.sh) and run it once. It gives Nginx and coturn read-only access to a restricted copy of the certificate and private key. Future renewals reload Nginx and restart the relay, which can interrupt relayed calls.

```bash
sudo install -D -m 700 renew-devpartner.sh /etc/letsencrypt/renewal-hooks/deploy/devpartner-live
sudo env RENEWED_LINEAGE=/etc/letsencrypt/live/mydevpartner.online /etc/letsencrypt/renewal-hooks/deploy/devpartner-live
sudo systemctl enable --now certbot.timer
```

## 12. Start the API, TURN and the HTTPS site • Ubuntu

```bash
cd /opt/devpartner-live
sudo docker compose up -d --pull never api coturn
sudo docker compose ps -a
sudo docker compose logs --tail 50 api
sudo docker compose logs --tail 25 coturn
```

Wait for Spring Boot to finish starting. Check the session API directly from inside the frontend container.

```bash
sudo docker compose exec -T web wget -qO- http://api:8090/api/session
```

Expect JSON with both providers enabled. If it fails, check the troubleshooting table before activating HTTPS. Keep private output out of messages.

Replace the bootstrap configuration inside the mounted directory. Nginx forwards [WebSocket upgrades](https://nginx.org/en/docs/http/websocket.html) on `/ws/chat` to the same API.

```bash
sudo install -m 644 nginx-https.conf site/default.conf
sudo docker compose exec -T web nginx -t && sudo docker compose exec -T web nginx -s reload
curl --resolve mydevpartner.online:443:127.0.0.1 -fsS https://mydevpartner.online/api/session
sudo certbot renew --dry-run
sudo docker compose ps
```

Expect valid JSON again and four running services, with `db` healthy. This confirms the internal route and TLS from EC2. It does not establish that a user can sign in or hear a call.

## 13. Test from outside EC2 • Browser and Windows

1. From your allowed IP, open [the website](https://mydevpartner.online) and [the session API](https://mydevpartner.online/api/session). Verify the correct certificate, JSON, Google and GitHub sign-in and logout. Keep the site restricted if any check fails.
2. In the EC2 security group, allow TCP 443 from both test networks or open it to `0.0.0.0/0` when ready for public access. Keep TCP 22 limited to your admin IP. Keep 5432, 8090 and 5173 closed.
3. Use a laptop on Wi-Fi and a phone on mobile data with Wi-Fi off. Open DevPartner on both devices. Sign in with two different accounts. Save matching skills and compatible goals, connect and accept. Test chat both ways and refresh to verify persistence.
4. With `VOICE_RELAY_ONLY=true`, allow microphone access and make a call. Each person should speak and hear a different sentence. Test mute, unmute, hang up and decline. Ringing alone verifies signaling. Two-way audio under the forced policy is the relay test.
5. After the call ends, **Ubuntu** → edit only `VOICE_RELAY_ONLY=false` in `api.env`. Save the file. Recreate the API so the new environment is loaded. Current sessions and calls may end. Sign in again and retest.

```bash
cd /opt/devpartner-live
sudo nano api.env
sudo docker compose up -d --pull never --no-deps --force-recreate api
sudo docker compose ps
```

Leave the TURN URLs and secret in place. Now WebRTC can use direct audio when possible and TURN when required. An office network that only permits TCP 443 can still block this TURN setup.

## 14. Operate the site and publish the next version

**Backups.** Do this before keeping real user data or applying migrations. Use a private directory and copy backups to encrypted storage outside the instance. Test a restore to a separate database. A volume is not an off-server backup.

```bash
cd /opt/devpartner-live
umask 077
mkdir -p "$HOME/devpartner-backups"
sudo docker compose exec -T db pg_dump -U devpartner_app -Fc devpartner \
    > "$HOME/devpartner-backups/devpartner-$(date +%Y%m%d-%H%M%S).dump"
```

Check the exit status and verify the backup. Set up recurring backups with retention before relying on this server. Keep a secure copy of server secrets. Monitor disk, memory, CPU credits and network use.

**Next application release.** Test locally, then repeat steps 5–6 on Windows with a new version such as `1.1`. Never overwrite a working release tag. Save a backup and review database migrations. Changing tags does not migrate a database. On Ubuntu update only `VERSION` in `.env`, sign in again and replace just the application containers.

```bash
cd /opt/devpartner-live
sudo nano .env
sudo -H docker login --username YOUR_DOCKER_ID
sudo -H docker compose pull api web
sudo -H docker logout
sudo docker compose up -d --no-deps --pull never api web
sudo docker compose ps
curl -fsS --resolve mydevpartner.online:443:127.0.0.1 https://mydevpartner.online/api/session
```

If necessary, wait for the API to start and retry the session check. To roll back a schema-compatible release, restore the prior version in `.env` and repeat the pull and recreate commands. For other database changes, use the matching backup and migration plan. Do not use `docker compose down -v` or prune database volumes.

## Troubleshooting

| Problem | First action |
| --- | --- |
| SSH timeout | Compare your current public IPv4 with the security group's SSH source. Check the instance public IPv4 and status checks. |
| Image pull denied | Confirm the private repository name, tag, Docker ID, token's Repo Read-only scope and use of the same `sudo -H` context for login and pull. |
| Exec format error | Compare `uname -m` to the image architecture. Build with `--platform linux/arm64` for `aarch64`. |
| 503 homepage | The HTTP-only bootstrap file is still active. Finish steps 11–12. |
| 502 or unavailable API | Check `sudo docker compose ps -a` and `sudo docker compose logs --tail 60 api web`. Recheck SQL migrations, app password, and the internal session request. |
| Password authentication failed | `DB_PASSWORD` must match the PostgreSQL role `devpartner_app`. Editing a template or changing `POSTGRES_PASSWORD` does not change an existing role's password. |
| OAuth redirect error | Compare exact domain, HTTPS, callback path and client IDs. Recreate the API after editing `api.env`. |
| Chat unavailable | Check the browser Network panel for a 101 upgrade at `/ws/chat` after login. |
| Call rings without audio | Check microphone access, the TURN secret on both sides, port range, EC2 address mapping and `sudo docker compose logs --tail 50 coturn`. After editing the mounted relay file, recreate coturn and ensure it can read the file. |
| Server runs out of memory | Check `free -h`, `df -h /` and `sudo docker stats --no-stream`. A 2 GiB instance is a pilot configuration, with no guaranteed capacity. |

This is a manual deployment kit. A live deployment, fresh certificate, provider logins, restore and cross-network audio still require your own verification. GitHub Actions is a separate phase.
