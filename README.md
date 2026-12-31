# DevPartner

Sign in with GitHub or Google, add skills as individual tags, then open your profile. Returning users with saved skills go straight to their profile. Each provider has a separate account, even if the email addresses match.

Before changing the application, read the [project guidelines](AGENTS.md) and [backend architecture](ARCHITECTURE.md).

Start with [local Docker Compose](deploy/local/README.md). For a public server, see the [AWS EC2 deployment guide with PostgreSQL, TURN and a monthly cost estimate](deploy/aws-ec2.md).

For Docker Hub releases, start with the [manual EC2 deployment](deploy/ec2-manual/README.md). Follow the [one-time GitHub Actions setup](deploy/github-actions/README.md). The initial push without an AWS role shows the GitHub identity for AWS. After setup, each push to `main` automatically tests, publishes and deploys both application images. Pull requests run tests only. Set the repository variable `AUTO_DEPLOY=false` to pause automatic releases.

## Project layout

| Location | What belongs here |
| --- | --- |
| [backend/](backend/) | Spring Boot, Maven, Java tests and PostgreSQL scripts in `db/` |
| [frontend/src/app/](frontend/src/app/) | The React app, dashboard and signed-in workspace |
| [frontend/src/features/](frontend/src/features/) | Sign-in, profile, skills, discovery, connections, chat and calls |
| [frontend/src/shared/](frontend/src/shared/) and [styles/](frontend/src/styles/) | Shared UI components, API clients, realtime updates and styles |
| [docker-compose.yml](docker-compose.yml) | Local app containers with [frontend/nginx.conf](frontend/nginx.conf) and a private root `.env` copied from [.env.example](.env.example) |
| [docker-compose.prod.yml](docker-compose.prod.yml) | EC2 template packaged as `compose.yaml` alongside the server's own settings |
| [deploy/](deploy/) | Setup guides, server templates, TURN and release scripts |
| [.github/workflows/ci-cd.yml](.github/workflows/ci-cd.yml) | GitHub Actions tests and deployment |

Run local Docker Compose commands from the project root. The separate `backend/.env` is used when starting Spring Boot directly from `backend/`.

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

Refresh **Schemas → public → Tables** in pgAdmin. `profiles` holds the account, display and privacy settings. Open `profile_skills` or `profile_collaboration_goals` and filter by `account_id` to see one student's choices in `position` order. Education, preferences, skill levels, projects, links and experience also have separate tables.

Use the application owner and keep `JPA_DDL_AUTO=validate`. Run these commands from the project directory with the API stopped.

- **A new installation** needs an empty PostgreSQL database. Configure [backend/.env](backend/.env.example) locally, then run `psql -h localhost -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f backend/db/init.sql`. This script includes the migrations. Do not apply them a second time.
- **An existing V9 installation** needs [V10](backend/db/migrations/V10__network.sql). Back up the database and stop the API. From this directory run `psql -h localhost -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f backend/db/migrations/V10__network.sql` and restart the updated API. V10 preserves existing conversations and treats pre-upgrade messages as read.
- **An existing V8 installation** needs a backup first. Test a restore in a separate database. Run `psql -h localhost -U devpartner_app -d devpartner -v ON_ERROR_STOP=1 -f backend/db/migrations/V9__normalize_profiles.sql` once. V9 compares every original section with the new rows before dropping the old JSON and arrays. Apply V10 next, then start the updated API. If a rollback is needed after commit, restore the backup and corresponding API together.
- **Older installations** must apply only the missing migrations through [V8](backend/db/migrations/V8__discovery.sql) before V9. Never run V2 on a V9 database. The current `profile_skills` table uses `label` and `skill_key`.

See [developer matching](backend/src/main/java/dev/devpartner/service/DiscoveryService.java) and its [evaluation tests](backend/src/test/java/dev/devpartner/service/DiscoveryEvaluationTest.java) for scoring and verification.

## Profiles and skill icons

First sign-in opens a short student form. Save a unique username, academic details, interests and skills or choose **Skip for Now**. Both options persist. Existing users open the dashboard. Under **Overview**, edit personal details, education, technical skills, interests, collaboration badges and coding links. **Portfolio** holds projects, experience, achievements and a PDF résumé. The API checks image format, file size and profile permissions. Images and PDF résumés can be up to 5 MB. Spring validates the PDF with Apache PDFBox and returns it as a download. A profile photo or cover can be cropped from JPG, PNG or WebP.

**Settings → Privacy** controls member, connection or private access. For old profiles with previously private details V7 defaults visibility to **Only me**. Choose **All members** to appear in Discover. A visitor must pass both profile and field visibility checks, including for direct media requests. Messages and calls still require an accepted connection. A student can pause either independently. Contacts, CGPA, résumés, online status and last seen start private.

**Settings → Connected accounts** begins a separate OAuth verification for the current sign-in method and then the new one. The same callback URLs and login configuration work. No email match causes linking. If another DevPartner account already uses that provider ID, the attempt is rejected. Disconnecting a login ends its active sessions on this server. One verified login must remain. Adding a public GitHub URL does not connect a login. We read email only when supplied by the provider. A separate contact address is optional and cannot be used for sign-in.

Completion counts the username and name, introduction, education, five skills, interests or goals, Open to choices and one portfolio item or link. Each counts once. Neither contact details, photos, CGPA nor a résumé are required. You can use Discover as soon as you save one skill.

The Vite plugin in [skillAssets.js](frontend/skillAssets.js) prepares and serves local [Devicon](https://github.com/devicons/devicon) and [Simple Icons](https://github.com/simple-icons/simple-icons) SVGs. Keep [Devicon's MIT license](frontend/public/devicon-LICENSE.txt) and the `skill-icons` folder when deploying the frontend build. Brand names and marks belong to their owners. Add extra aliases and general topics in that plugin. Custom tags work without a supplied logo.

## Sharing with classmates

Register DevPartner once per provider. Keep both client secrets on the server. Each person signs in using their own account. Google's [audience rules](https://support.google.com/cloud/answer/15549945?hl=en) exempt basic sign-in (`openid` and `profile`) from the test-user list requirement for External apps. Personal mode limits access to the creator.

To test on one computer, sign in normally, then open a private window and sign in as a second user. Save different skills in each window and refresh both profiles.

Once connected, select **Connections → View profile** or the profile link in the chat header. To share a profile only with friends, choose **Profile → Settings → Edit privacy** and set **Profile visibility** to **Connections**. Email is private by default. Set **Email address** to **Connections** separately to share it. The whole profile stays hidden when its visibility is **Only me**. Friends with DevPartner open see saved changes automatically.

The local address `127.0.0.1` always means the device opening the link. To share one database across devices, host the built frontend and API behind a shared HTTPS URL. Route `/api`, `/oauth2`, `/login/oauth2` and WebSocket upgrades on `/ws/chat` to Spring Boot. Keep PostgreSQL private. Set the backend environment variable `APP_ORIGIN` to that URL without a trailing slash. Register that origin plus the appropriate callback path from the table above at each provider. Share just the site link.

## How the flow works

1. Spring Security handles the provider callback. The verified provider ID in `login_identities` selects a stable profile key. HTTP and STOMP use that same key. The browser receives an HTTP-only session cookie.
2. React reads `GET /api/session` and uses the saved onboarding status. New students see the setup form, and returning students can open **Edit technical skills**. Type Java and press Enter, then type JavaScript and press Enter. Commas, pasted lists, the plus button and suggested skills also work.
3. After onboarding, **Save changes** sends the skill list to `PUT /api/me/skills`. React and Spring accept names such as `SpringBoot`, `HTML5`, `C++`, `C#`, `.NET`, `Node.js` and `CI/CD`. They reject internal spaces, brackets, braces and symbol-only entries. They trim surrounding whitespace and keep the first spelling of duplicate tags. The limit is 30 tags of up to 40 characters each. If any name is invalid, the whole edit is rejected. The backend saves the signed-in user's ordered tags in `profile_skills` in one transaction.
4. **Edit technical skills** sends the new list in `skills` and the starting list in `originalSkills`. If another tab saved a change first, the server returns HTTP 409 and the editor lets you compare, combine or choose a list before saving again. **Sign out** ends the session via `POST /api/logout`. Both write requests include the session's CSRF token.
5. **Discover** opens a personalised feed. Use **Find people** to choose one of eight modes, enter keywords and filter by skills, school, proficiency or availability. Select **Why this match?** to see skill similarity out of 80 points and collaboration goals out of 20. Under **Profile → Skills & interests → Edit**, list technical interests separated by commas. These can include skills you know or want to learn. Refine the feed with Save, Relevant, Not interested or Hide. Use Hidden to undo a choice.
   **Similar Skills** and the original `GET /api/me/matches?page=0` include people with at least one shared skill. Discover compares both skill lists using Sørensen–Dice similarity. With fewer than three shared skills it shows the common count and low confidence. Explicit skill searches can find a student with no saved skills in common. Ordinary peer invitations require coverage of at least 60% of the sender’s saved skills. If someone offers the skill you need and is open to a project, hackathon or mentoring, you can review and send a specific introduction instead. Existing connections stay out of recommendations.
6. **Connect** saves one pending request per pair. If the other person has already invited you, **Review request** takes you to your inbox. The recipient can **Accept** or **Reject** it on the Requests page. Acceptance adds each developer to the other's **Connections** page. Rejection closes the invitation. Use **Requests → Sent** to withdraw a pending invitation. You can also disconnect or block a contact. Both actions end any call and remove access to the conversation for both people. Earlier messages remain stored and reappear only if the two reconnect by mutual agreement. Signed-in tabs receive private STOMP notifications and refresh the lists when a request changes. Signing in or reconnecting loads missed updates from PostgreSQL.
7. Select an accepted connection to open its chat. Both developers see new messages live while the conversation is open. Unread counts are private and survive a reload. Reading older messages keeps new arrivals unread until you scroll down. Chat loads saved messages when you open or reconnect to the conversation, with **Load earlier messages** when more history is available. **Retry** reloads failed history. Drafts stay in memory per conversation until you send, sign out or reload the tab. Messages over 2,000 characters stay editable and must be shortened before sending.
8. Select **Call** in an accepted connection's chat to start a voice call. The recipient can **Accept** or **Decline** while DevPartner is open. Use **Mute** or **Hang up** in the separate call controls below the workspace. For calls across networks, follow the [TURN deployment guide](deploy/turn/README.md).

## Checks

Run `mvn test` from `backend` with PostgreSQL running. Tests use simulated identities and a local OAuth test server. Persistence tests use the configured database with temporary profiles to check ordering, rollback and restart behavior. Run `npm test` and `npm run build` from `frontend` for tag handling and the production build.

[Sign-in artwork and generation notes](frontend/ARTWORK.md)
