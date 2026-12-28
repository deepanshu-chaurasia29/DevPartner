# DevPartner

Sign in with GitHub or Google, add skills as individual tags, then open your profile. Returning users with saved skills go straight to their profile. Each provider has a separate account, even if the email addresses match.

Read the [backend architecture and request flows](ARCHITECTURE.md) before changing the application. The [project guidelines](AGENTS.md) describe the design-first workflow.

## Run locally

The two apps run separately. Use Java 21, Maven 3.9, Node.js 24 and PostgreSQL. Run each block in its own terminal from the DevPartner directory.

**Spring Boot API** · port 8090

```powershell
cd backend
mvn spring-boot:run
```

**React frontend** · port 5173

```powershell
cd frontend
npm ci
npm run dev
```

Open [http://127.0.0.1:5173/](http://127.0.0.1:5173/). Keep this exact hostname for login and chat. Vite forwards `/api`, `/oauth2`, `/login/oauth2` and WebSocket upgrades on `/ws/chat` to Spring Boot. Use Ctrl+C in each terminal to stop the servers.

In development, **Try a demo profile** uses a fictional identity and tab storage. It never signs you in, touches PostgreSQL or grants access to the API. Exiting clears the demo. Production builds omit the demo button.

## OAuth configuration

Spring Boot reads the PostgreSQL and OAuth settings from the ignored file `backend/.env` or from environment variables. The local database is `devpartner` and its application user is `devpartner_app`. When configuring a new OAuth client or rotating a secret, update the corresponding values below and keep the database settings intact. Never put secrets in the React project or commit them.

| Provider | Registration | Callback or authorized redirect URI | Variables |
| --- | --- | --- | --- |
| GitHub | [Register an OAuth app](https://github.com/settings/applications/new) with homepage `http://127.0.0.1:5173/` | `http://127.0.0.1:5173/login/oauth2/code/github` | `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` |
| Google | [Create a web application client](https://console.cloud.google.com/auth/clients) in Google Auth Platform. Choose **External** so others can sign in. | `http://127.0.0.1:5173/login/oauth2/code/google` | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` |

Restart Spring Boot after changing credentials. Reload the frontend. Each provider activates independently. See the [GitHub OAuth guide](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/authorizing-oauth-apps) and [Google web application guide](https://developers.google.com/identity/protocols/oauth2/web-server) for provider settings.

## PostgreSQL setup and upgrades

The current local database has already been migrated. In pgAdmin, refresh **Schemas → public → Tables** and open **profiles → View/Edit Data → All Rows**. Each account has one `skills` column of type `varchar(40)[]`. A new profile starts with an empty array.

For another installation, keep the database credentials in the backend environment. Run Spring Boot from the backend directory. Apply migrations with the database owner and the target schema selected in pgAdmin.

- **Upgrading an existing database** — Back up PostgreSQL. If the old `profile_skills` table is still present, stop the API and run [V2](backend/db/migrations/V2__profile_skills_array.sql) to move skills into the profile row. Apply [V3](backend/db/migrations/V3__connection_requests.sql) for connection requests, [V4](backend/db/migrations/V4__connection_request_decisions.sql) for decisions, then [V5](backend/db/migrations/V5__chat_messages.sql) for persistent chat. Keep `JPA_DDL_AUTO=validate` for normal startup.
- **New installation** — Create the `devpartner` database and its application owner. Copy [backend/.env.example](backend/.env.example) to `backend/.env` if absent and configure `DB_URL`, `DB_USER` and `DB_PASSWORD`. Set `JPA_DDL_AUTO=update` for the first startup only so Hibernate creates the tables. Stop the API, apply V2 through V5 to set the database constraints, then switch back to `validate` and restart.

## Sharing with classmates

Register DevPartner once per provider. Keep both client secrets on the server. Each person signs in using their own account. Google's [audience rules](https://support.google.com/cloud/answer/15549945?hl=en) exempt basic sign-in (`openid` and `profile`) from the test-user list requirement for External apps. Personal mode limits access to the creator.

To test on one computer, sign in normally, then open a private window and sign in as a second user. Save different skills in each window and refresh both profiles.

The local address `127.0.0.1` always means the device opening the link. To share one database across devices, host the built frontend and API behind a shared HTTPS URL. Route `/api`, `/oauth2`, `/login/oauth2` and WebSocket upgrades on `/ws/chat` to Spring Boot. Keep PostgreSQL private. Set the backend environment variable `APP_ORIGIN` to that URL without a trailing slash. Register that origin plus the appropriate callback path from the table above at each provider. Share just the site link.

## How the flow works

1. Spring Security handles the provider redirect and callback. The backend saves the account ID, provider, display name, username when supplied, and avatar URL in `profiles`. The browser receives an HTTP-only session cookie.
2. React reads `GET /api/session` and opens the editor when there are no saved skills. Type Java and press Enter, then type JavaScript and press Enter. Commas, pasted lists, the plus button and suggested skills also work.
3. **View my profile** sends the list to `PUT /api/me/skills`. React and Spring accept names such as `SpringBoot`, `HTML5`, `C++`, `C#`, `.NET`, `Node.js` and `CI/CD`. They reject internal spaces, brackets, braces and symbol-only entries. They trim surrounding whitespace and keep the first spelling of duplicate tags. The limit is 30 tags of up to 40 characters each. If any name is invalid, the whole edit is rejected. The backend saves the ordered array in `profiles.skills` for the signed-in user in one transaction.
4. **Edit skills** replaces the list. **Sign out** ends the session via `POST /api/logout`. Both write requests include the session's CSRF token.
5. **Search** on Discover lists other developers with at least five distinct skills in common and skips your existing connections. Search compares lowercase names, so `SpringBoot` and `springboot` match.
6. **Connect** saves a pending request. The recipient can **Accept** or **Reject** it on the Requests page. Acceptance adds each developer to the other's **Connections** page. Rejection closes the invitation. Both lists refresh every 15 seconds while the dashboard is open.
7. Select an accepted connection to open its chat. Both developers see new messages live while the conversation is open. Chat loads saved messages when you open or reconnect to the conversation, with **Load earlier messages** when more history is available.
8. Select **Call** in an accepted connection's chat to start a voice call. The recipient can **Accept** or **Decline** while DevPartner is open. Use **Mute** or **Hang up** during the call. For calls across networks, follow the [TURN deployment guide](deploy/turn/README.md).

## Checks

Run `mvn test` from `backend` with PostgreSQL running. Tests use simulated identities and a local OAuth test server. Persistence tests use the configured database with temporary profiles to check ordering, rollback and restart behavior. Run `npm test` and `npm run build` from `frontend` for tag handling and the production build.

[Sign-in artwork and generation notes](frontend/ARTWORK.md)
