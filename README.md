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

Open [http://127.0.0.1:5173/](http://127.0.0.1:5173/). Keep this exact hostname for login. Vite forwards `/api`, `/oauth2` and `/login/oauth2` to Spring Boot. Use Ctrl+C in each terminal to stop the servers.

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

For another installation, keep the database credentials in the backend environment. Run Spring Boot from the backend directory. Use the [one-time V2 migration](backend/db/migrations/V2__profile_skills_array.sql) with the database owner and the target schema selected in pgAdmin.

- **Upgrading from the old `profile_skills` table** — Stop the backend and make a PostgreSQL backup. Keep `JPA_DDL_AUTO=validate`. Run the migration before starting the new backend. It verifies the copied values and their positions before removing the old table. If verification fails, roll back the transaction and inspect the original rows.
- **New installation** — Create the `devpartner` database and its application owner. Copy [backend/.env.example](backend/.env.example) to `backend/.env` if absent and configure `DB_URL`, `DB_USER` and `DB_PASSWORD`. Set `JPA_DDL_AUTO=update` for the first startup only so Hibernate creates the [profile mapping](backend/src/main/java/dev/devpartner/model/Profile.java). Stop the API and run the migration once to add PostgreSQL constraints. Switch back to `validate` and restart.

## Sharing with classmates

Register DevPartner once per provider. Keep both client secrets on the server. Each person signs in using their own account. Google's [audience rules](https://support.google.com/cloud/answer/15549945?hl=en) exempt basic sign-in (`openid` and `profile`) from the test-user list requirement for External apps. Personal mode limits access to the creator.

To test on one computer, sign in normally, then open a private window and sign in as a second user. Save different skills in each window and refresh both profiles.

The local address `127.0.0.1` always means the device opening the link. To share one database across devices, host the built frontend and API behind a shared HTTPS URL. Route `/api`, `/oauth2` and `/login/oauth2` to Spring Boot and keep PostgreSQL private. Set the backend environment variable `APP_ORIGIN` to that URL without a trailing slash. Register that origin plus the appropriate callback path from the table above at each provider. Share just the site link.

## How the flow works

1. Spring Security handles the provider redirect and callback. The backend saves the account ID, provider, display name, username when supplied, and avatar URL in `profiles`. The browser receives an HTTP-only session cookie.
2. React reads `GET /api/session` and opens the editor when there are no saved skills. Type Java and press Enter, then type JavaScript and press Enter. Commas, pasted lists, the plus button and suggested skills also work.
3. **View my profile** sends the list to `PUT /api/me/skills`. React and Spring accept names such as `SpringBoot`, `HTML5`, `C++`, `C#`, `.NET`, `Node.js` and `CI/CD`. They reject internal spaces, brackets, braces and symbol-only entries. They trim surrounding whitespace and keep the first spelling of duplicate tags. The limit is 30 tags of up to 40 characters each. If any name is invalid, the whole edit is rejected. The backend saves the ordered array in `profiles.skills` for the signed-in user in one transaction.
4. **Edit skills** replaces the list. **Sign out** ends the session via `POST /api/logout`. Both write requests include the session's CSRF token.

## Checks

Run `mvn test` from `backend` with PostgreSQL running. Tests use simulated identities and a local OAuth test server. Persistence tests use the configured database with temporary profiles to check ordering, rollback and restart behavior. Run `npm test` and `npm run build` from `frontend` for tag handling and the production build.

[Sign-in artwork and generation notes](frontend/ARTWORK.md)
