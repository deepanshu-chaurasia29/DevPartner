# Phase 1 — Run DevPartner locally with Docker

Use Windows PowerShell and Docker Desktop in Linux container mode. You run these commands yourself. This guide assumes the two local images and the database container from our earlier steps. It does not pull application images from Docker Hub, deploy to EC2 or change the publlic domain 

```text
Browser at http://127.0.0.1:5173
         │
         ▼
  web (Nginx, port 80) ── serves the React files
         │
         ├─ /api/, /oauth2/, /login/oauth2/ and /ws/chat
         ▼
  api (Spring Boot, port 8090)
         │
         ▼
  devpartner-db:5432 → devpartner database → devpartner-pgdata volume
```

The [Compose file](../../docker-compose.yml) starts `api` and `web`. Both join the [existing network](https://docs.docker.com/compose/how-tos/networking/) called `devpartner-network`. You started PostgreSQL separately, so Compose leaves it alone. Its volume stores the Docker database independently of your Windows PostgreSQL installation. The [Nginx configuration](../../frontend/nginx.conf) handles OAuth, API requests and [WebSocket upgrades](https://nginx.org/en/docs/http/websocket.html). The only published port in this Compose file is 5173 on your laptop.

## 1. Open the project and check the prerequisites

Open Docker Desktop. If the old Vite server is still running on port 5173, stop that Vite process with Ctrl+C in its terminal. You do not need to stop Windows PostgreSQL or run Maven or Vite separately.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
docker image ls --filter "reference=devpartner-*:1.0"
docker ps -a --filter "name=devpartner-db"
```

Expect `devpartner-backend:1.0` and `devpartner-frontend:1.0`. If the existing database container says `Exited`, run `docker start devpartner-db`. If it is missing, stop here and check the earlier container setup. Do not create a replacement volume.

```powershell
docker exec devpartner-db pg_isready -U postgres -d postgres
docker exec devpartner-db ls /schema/init.sql /schema/migrations/V10__network.sql
```

Expect `accepting connections` and both filenames. Stop on errors. The schema files are available through the read-only mount of `backend\db` you supplied to `docker run`.

## 2. Finish the administrator password change

Skip this if you already completed the password change. Otherwise run the following and enter a new, unique password twice at the hidden prompts. Do not paste it into a command or chat.

```powershell
docker exec -it devpartner-db psql -U postgres -d postgres -c '\password postgres'
```

The existing administrator is `postgres`. The next step creates a separate application user. Each has a different password.

## 3. Prepare the Docker database once

First look for existing roles and databases. These commands list names without printing passwords.

```powershell
docker exec devpartner-db psql -U postgres -d postgres -P pager=off -c '\du' -c '\l'
```

**Only if the role is missing**, create `devpartner_app`. Choose a new password, enter it twice, and save it privately. You will use it as `DB_PASSWORD` in step 5.

```powershell
docker exec -it devpartner-db createuser -U postgres --pwprompt devpartner_app
```

If the role already exists but you forgot its password, use `docker exec -it devpartner-db psql -U postgres -d postgres -c '\password devpartner_app'` to change it. Do not change a password shared with other running apps.

**Only if the database is missing**, create `devpartner` with the new role as owner.

```powershell
docker exec devpartner-db createdb -U postgres --owner=devpartner_app devpartner
```

List the tables.

```powershell
docker exec devpartner-db psql -U devpartner_app -d devpartner -P pager=off -c '\dt'
```

**Only for a new, empty database** run [init.sql](../../backend/db/init.sql) once. It applies the schema through V10. It is normal for the previous command to report that it found no relations on a fresh database.

```powershell
docker exec devpartner-db psql -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f /schema/init.sql
docker exec devpartner-db psql -U devpartner_app -d devpartner -P pager=off -c '\dt'
```

Expect tables including `profiles`, `connection_requests` and `chat_messages`. If tables were already present, skip initialization. If the schema is incomplete, stop and identify the missing migration before proceeding. Do not drop existing tables or rerun the whole script.

## 4. Configure the two local logins

Use the same address everywhere, `http://127.0.0.1:5173`. Keep production client settings separate. If the existing local OAuth apps already have these exact callbacks and their credentials are private, reuse them. Replace secrets previously exposed in screenshots or chat.

| Provider | Setting | Local value |
| --- | --- | --- |
| [Google Auth Platform](https://console.cloud.google.com/auth/clients) | Web application → Authorized redirect URIs | `http://127.0.0.1:5173/login/oauth2/code/google` |
| [GitHub developer settings](https://github.com/settings/developers) | OAuth App → Homepage URL | `http://127.0.0.1:5173` |
| GitHub | Authorization callback URL | `http://127.0.0.1:5173/login/oauth2/code/github` |

If the GitHub app already points to your public domain, create a separate local OAuth App. Each developer signs in with their own account using the same application credentials. See the [Google web client guide](https://developers.google.com/identity/protocols/oauth2/web-server) and [GitHub OAuth App guide](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/creating-an-oauth-app).

## 5. Create the private settings file

Run the remaining commands from the DevPartner root. It contains [docker-compose.yml](../../docker-compose.yml) and [.env.example](../../.env.example). The frontend owns [nginx.conf](../../frontend/nginx.conf). The copy command leaves an existing `.env` untouched.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
if (-not (Test-Path -LiteralPath .\.env)) {
    Copy-Item -LiteralPath .\.env.example -Destination .\.env
}
notepad.exe .\.env
```

Fill in all five values between the single quotes and save. Use the password of `devpartner_app` for `DB_PASSWORD`. The other four values come from the local OAuth clients. If a value contains a single quote, escape it as `\'`. Keep `.env.example` empty of real credentials.

Do not edit `backend\.env`. The local Compose file sets the database URL to `jdbc:postgresql://devpartner-db:5432/devpartner`. Inside the API container, `localhost` would point back to the API. The browser receives no database or OAuth secrets.

## 6. Start the frontend and backend

```powershell
docker compose config --quiet
docker compose up -d --no-build
docker compose ps
docker compose logs --tail 50 api
```

Run each command separately. Stop on the first error. The first command validates the Compose file without printing secrets. The second uses the local images already built. The app services should be running, and the API should finish starting. Only `api` and `web` appear in `docker compose ps`. Use `docker ps` to see the separate database too.

```powershell
curl.exe -fsS http://127.0.0.1:5173/api/session
Start-Process 'http://127.0.0.1:5173'
```

The session endpoint should return JSON and show both providers enabled. An HTML page at this endpoint means the request did not reach Spring. A brief 502 can occur while Spring is starting. If it persists, see troubleshooting below.

## 7. Confirm the application works

1. Sign in with Google in one browser profile and GitHub in a separate browser profile or private window. Use two distinct DevPartner accounts. A new Docker database has no previous Windows accounts.
2. Set up both profiles with Java, SpringBoot, React, Git and PostgreSQL and compatible collaboration goals. Save, refresh and check that edits persist.
3. Discover the other profile, send a request, check that it appears without refreshing, then accept it. Verify both connections lists and that Discover no longer suggests that person.
4. Exchange messages in both directions. Refresh the conversation and confirm the messages remain. In the browser's Network panel, the `/ws/chat` request should show a WebSocket upgrade after login.
5. Allow microphone access, then try call, accept, mute, unmute, hang up and decline. Use headphones on the same laptop. For the local loopback test, no TURN credentials are configured. A successful local call does not establish that two different networks can relay audio.
6. Restart the containers using step 8. Sign in again and confirm your profiles, connection and chat history survived. The local setup is complete once these checks pass.

## 8. Stop, restart and rebuild

Use this PowerShell directory each time.

```powershell
Set-Location C:\Programming\PROJECTS\DevPartner
```

Stop the two app services, then the separately managed database.

```powershell
docker compose stop
docker stop devpartner-db
```

To start again, start PostgreSQL first. Wait for `accepting connections` before the last command.

```powershell
docker start devpartner-db
docker exec devpartner-db pg_isready -U postgres -d postgres
docker compose up -d --no-build
```

After changing frontend or backend source, rebuild and run both local images using the projects' Dockerfiles.

```powershell
docker compose up -d --build
```

After changing only `.env`, recreate the API to reload credentials.

```powershell
docker compose up -d --no-build --no-deps --force-recreate api
```

Do not remove `devpartner-pgdata`. It contains the local PostgreSQL data. The database is managed outside this Compose project.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| Port 5173 is occupied | Stop the old Vite process in its terminal or identify the process with `Get-NetTCPConnection -State Listen -LocalPort 5173`. |
| `/schema/init.sql` missing | Check the read-only mount using `docker inspect devpartner-db --format '{{range .Mounts}}{{println .Source .Destination}}{{end}}'`. The source must be the project's `backend\db`. |
| Database hostname cannot be resolved | Confirm `devpartner-db` is running and attached to `devpartner-network` with `docker network inspect devpartner-network --format '{{range .Containers}}{{println .Name}}{{end}}'`. |
| Database login or schema error | Check `DB_PASSWORD` against the application role, verify the schema, then recreate the API after a configuration change. |
| Redirect error or missing sign-in button | Use the exact local callbacks and confirm the local OAuth credentials in `.env`. Keep logs and secrets private. |
| App returns 502 | Check `docker compose logs --tail 60 api web` and wait for the API to finish starting. |
| Chat does not connect | Run `docker compose exec web nginx -t` and check the `/ws/chat` connection after login. |

Phase 2 will cover publishing the images and deploying to EC2. Phase 3 will cover GitHub Actions. Neither is required for this local test.
