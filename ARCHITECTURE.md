# DevPartner backend design

## Scope and invariants

Keep the React app and Spring Boot API independent. A provider and its stable account identifier own exactly one profile. Signing in again refreshes provider metadata without losing skills. A first save and later edits preserve the order of unique skill tags. Every change succeeds or rolls back as a unit.

## Project layout

The frontend entry point mounts the app. The app loads sign-in first and the workspace only after a session is available. Feature folders own the screens and their logic. Shared components, the HTTP client and the realtime provider serve multiple features. The backend keeps its existing Java layers and versioned SQL under `backend/db` so the database container and CI can use the same scripts.

The local and production Compose files live at the repository root. The production file is delivered to EC2 as `compose.yaml` beside its server settings. Deployment scripts and templates live in `deploy/`. Configuration, tests and releases must work on a clean checkout without private learning notes.

## Public startup

For the first cloud deployment, keep Spring Boot and PostgreSQL running on the VM between visits. A visitor needs only a browser. Nginx can compress and cache versioned static files. Session responses stay private and uncached. The browser waits for the real session before enabling sign-in or opening an authenticated socket.

Target a usable first page within 10 seconds. Measure interactive sign-in and completion of the illustration and fonts separately on a cold browser cache. Generate responsive WebP files at build time from the original PNG. Keep image processing off the request path. A stalled session check should offer a retry while the original request can still finish.

## Request paths

```text
OAuth callback → security.OAuthLoginSuccessHandler → service.ProfileService
React → controller.ProfileController → service.ProfileService
                                          ↓
                                    dao.ProfileDao
                                          ↓
                                    repo.ProfileRepository
                                          ↓
                              Hibernate → PostgreSQL
```

| Package | Responsibility |
| --- | --- |
| config | Configure Spring Security, client registrations and HTTP boundaries. |
| security | Convert the authenticated principal to an account identity and handle successful login. |
| controller | Bind requests and return DTOs. |
| dto | Define the JSON contract. Keep persistent entities out of responses. |
| service | Own use cases, skill normalization and transaction boundaries. |
| dao | Lock the signed-in profile for edits and replace its skills in one operation. |
| repo | Declare Spring Data JPA access methods. |
| model | Represent the authenticated account and map the profile with its ordered skills. |
| aop | Measure service durations without recording arguments, results, names or credentials. |
| exception | Translate invalid input into HTTP 400 responses. |

## Data and configuration

Each row of `profiles` owns one ordered `skills` array of PostgreSQL type `varchar(40)[]`. The primary key remains `account_id`. An empty array represents a new profile. Hibernate maps this one column directly. The entity makes defensive copies and the API still exchanges JSON lists. An edit replaces the array under the existing row lock and transaction. Refreshing OAuth metadata leaves the array alone.

The former child rows represented the relationship in normalized form. An array deliberately denormalizes this small list to keep the account ID in one row and make profile reads and replacements simple. We still allow different people to share a skill. The service removes duplicates within a profile, retains first spelling and order, and limits edits to 30 tags. If matching later requires shared skill metadata or foreign keys per skill, revisit a skill catalog and join table.

Read database and OAuth credentials from backend configuration. Hibernate validates the existing schema at startup. Never drop existing tables during startup or tests.

### Migration and verification

Keep schema migration separate from application code. Rehearse the change in an isolated schema, covering users with no tags and tags in a different order from insertion. Stop the old writer and back up the database before applying the one-time migration. Lock both tables, copy by `skill_index`, compare every source value and position and reconcile counts before retiring the old child table. The transaction must roll back on a mismatch. Check the saved profiles against the source, then verify sign-in, edits, reorder, rollback and restart through JPA. No React or authentication contract changes are needed.

## Contract and checks

- `GET /api/session` returns enabled providers, the current user's profile and a CSRF token. Anonymous visitors receive no private details.
- Vite forwards the browser's hostname on OAuth routes. For local OAuth, send sign-in starts on the alternate loopback hostname to the configured frontend origin before Spring Security creates the OAuth session. The browser sets the session cookie on the same host that receives the provider callback. Keep Spring Security's state, PKCE and ID token validation. Report an expired session or cancelled sign-in in the UI and log only an allowlisted callback error code.
- `PUT /api/me/skills` requires an authenticated session and CSRF token. React checks skill names when adding tags, pasting lists and submitting edits. `SkillPolicy` checks every submitted name before the DAO can write anything. Require letters or digits and allow common technology naming patterns such as `C++`, `C#`, `.NET`, `Node.js` and `CI/CD`. Use `SpringBoot` for a multiword skill. Reject the whole edit for internal spaces, brackets, braces or symbol-only tags. Keep the first spelling of each distinct skill.
- Discover sends a session-authenticated, CSRF-protected `POST /api/me/discovery`. The original `GET /api/me/matches` reuses the Similar Skills search and page order. One common canonical skill is sufficient for this mode. Use case-insensitive aliases and remove legacy spaces before matching. Explicit skill targets have their own eligibility checks.
- Return `sharedSkillCount`, `searchedSkillCount`, `matchPercentage` (symmetric Dice) and `confidence` on matches and authorised visits. Compare full precision before rounding. Suppress percentages in the interface when fewer than three skills match. Check invitation eligibility separately using sender coverage.
- Use a read-only transaction and the indexed PostgreSQL shortlist. Exclude self, inactive, restricted and blocked accounts and accepted connections. Pending invitations show their status. Compare the sorted skill IDs and rank eligible people before paging. Use a stable public UUID for the final tie-break.
- Signed-in navigation separates Profile, Discover, Requests and Connections into browser routes. A chat has its own URL within Connections. Keep the connection and inbox refresh running while navigating and remove a newly accepted connection from previously loaded results. Serve the React page for these routes when accessed directly.
- `POST /api/me/connection-requests` takes a recipient public UUID. It uses the signed-in account as sender, requires a CSRF token, and checks that the recipient matches at least 60% of the sender's current skills. Use the same rule when offering Connect on a profile. Keep at most one pending invitation across both directions. A reverse send during this time returns HTTP 409. Repeat sends use the existing invitation or connection. A rejected invitation stays closed in that direction.
- `GET /api/me/connection-requests` lists the signed-in account's pending invitations. The recipient can accept or reject with `POST /api/me/connection-requests/{senderKey}/accept` or `/reject` and a CSRF token. The first decision is final. Repeating that decision is safe. Lock both profiles in account ID order for sends and decisions. Either decision also resolves a legacy pending invitation in the opposite direction.
- `GET /api/me/connections` lists each accepted partner once for either participant, using usernames, display names and public UUIDs. The database stores invitations as pending, accepted or rejected. Accepted invitations are the source of the mutual connection.
- The existing HTTP commands save invitations and decisions. Each new state change publishes private notifications after the transaction commits. Both accounts receive the status, whether they received the invitation, and the other developer's display name and public key on `/user/queue/connections`. Repeat commands and failed transactions produce no new notification. PostgreSQL remains the source of truth.
- A signed-in tab shares one STOMP client across notifications, voice and active chat. Subscribe to the private connection queue before requesting `/app/connections.ready`. Refresh the inbox, connections and any open search on change or successful reconnect. An initial HTTP read covers offline invitations. Cancel stale reads when a newer notification arrives. Verify recipient-only alerts, decisions, retries, disconnected users and sign-out with authenticated sessions and an unrelated observer.
- V3 adds a public UUID to each profile and creates the connection request table. V4 adds the invitation state and retains earlier invitations as pending. Verify recipient-only decisions, accepted and rejected outcomes, mutual visibility, exclusion of unrelated accounts and duplicate prevention.
- Chat opens from the Connections list. The HTTP history endpoint and the STOMP send handler look up an accepted invitation for the two profiles in either direction. They derive the sender from the current session and reject self-chat, pending or rejected invites, and unrelated accounts.
- V5 adds an append-only `chat_messages` table with profile foreign keys and a sender-scoped client message UUID. Store the message before delivering it. Repeating the same send UUID returns the saved message without creating another row. The dashboard reads the latest 50 messages and can load earlier pages. PostgreSQL is the history source after reload or reconnect.
- The WebSocket endpoint `/ws/chat` uses the signed-in HTTP session, the configured frontend origin and Spring Security's CSRF check on STOMP CONNECT. Use provider-qualified names for private delivery. Allow client sends only to `/app/chat.send` and `/app/voice.signal`. Limit subscriptions to private chat, voice and connection queues and their readiness replies. Close sockets when the HTTP session ends. Route WebSocket upgrades through the frontend proxy and use HTTPS/WSS on deployed sites.
- Verify history and send authorization, one committed row per message UUID, two-way private delivery, browser reconnect and session cleanup. The built-in STOMP broker delivers live events within one backend instance.
- Voice calling uses the same authenticated STOMP endpoint. Signed-in browser tabs subscribe to `/user/queue/voice` while DevPartner is open. They send call actions and WebRTC offers, answers and ICE candidates to `/app/voice.signal`. Use the HTTP session identity and an accepted connection to authorize invitations. Route signaling to the two participating sockets. Once one tab accepts, close the invitation on the recipient's other tabs.
- Track one ringing or accepted voice call per account in backend memory. Either participant can hang up, only the recipient can accept or decline, and ringing expires after 30 seconds. A socket disconnect ends its call. Audio stays in WebRTC and can travel directly or through TURN. Mute switches off the browser's local audio track.
- After acceptance, an authenticated participant can read `GET /api/me/voice/{callId}/ice` to obtain STUN URLs and short-lived coturn credentials. Keep the shared TURN secret on the backend and relay host. A public deployment requires HTTPS, WSS and configured TURN. Loopback development can try direct ICE. Verify signaling authorization, multi-tab handling, call cleanup and media in an isolated browser. A public relay test uses two networks and the optional relay-only ICE policy.
- Leave previously saved names untouched until their owner edits the profile. Identify incompatible tags in the editor so the owner can remove or replace them. Check both layers with the same valid and invalid examples, including a mixed list that must leave the original profile unchanged.
- `POST /api/logout` ends the authenticated session.
- Test isolation across accounts and providers, sign-in, edits, reordering, rollback and a backend restart. Check provider redirects locally without exposing secrets or approving an account on the user's behalf.

## Audit fixes and verification

- Reserve a separate row for calls while the signed-in workspace scrolls. Put invitation notices in the normal layout and dismiss a resolved notice by its developer key. Check tap targets on narrow screens during ringing and live audio.
- Under the existing ordered pair of profile locks, allow one pending invitation in either direction. Search exposes an incoming invitation for review. Only its recipient can decide it. Resolve both rows together for older crossed requests. Test simultaneous sends, stale decisions and rejection.
- Submit the ordered list originally read as `originalSkills` with skill edits. Compare it under the profile write lock. A stale update gets HTTP 409 and the signed-in user's current profile for comparison. Keep the draft until the user reviews it. No new table or migration is required.
- Keep unsent drafts per partner in the signed-in React tree. Retry history independently of the socket, enforce the message limit without truncating drafts and include the visible identity in the chat link. Exercise failures, navigation, logout and real-time delivery.
- Discover uses zero-based pages of 20, ordered by shared skill count and public key. Keep the response array and report more results with `X-Has-Next`. Filter and count distinct skills in PostgreSQL through Hibernate. Verify the threshold, exclusion rules, stale results and page boundaries with small and large fixtures.
- Serve a public page description and robots file ahead of the SPA fallback. Access to personal data still requires authentication.
- Multi-tab delivery uses the server's authenticated STOMP registry. Send a separate message with fresh headers to each subscribed socket for invitations and chat. This keeps the broker's ordered delivery enabled. Voice still targets only the selected call sockets. Verify both tabs receive the same committed update once, unrelated sessions receive nothing and a disconnect does not reroute an event.

## Frontend design

The React app uses a warm ivory background, forest green controls and orange highlights. The public page explains matching and offers the configured sign-in methods. Keep the demo development-only. Put the four authenticated routes in one navigation bar and place the relevant action beside each profile or conversation. The inbox, request count and connections come from the existing session and API. No new personal data, storage, endpoints or authorization changes are needed. Keep calls in their own row and allow the conversation to scroll independently.

Verify the sign-in and demo paths, profile editing, empty and populated lists, request actions, chat and call controls with synthetic profiles. Check keyboard focus, narrow screens, long content, automated accessibility scans and the production image budget.

## Skill suggestions and profile editing

Use the same local skill catalogue in onboarding, editing, discovery and saved tags. Build names and aliases from Devicon, selected Simple Icons and common engineering topics. Serve only the requested SVGs. Preserve the existing tag format, custom names and skill conflict checks.

Keep the authenticated provider and account keys read-only. PUT /api/me/profile accepts a display name, optional headline, location, bio and learning goal, an optional photo change and the version the editor opened. Validate on both sides, lock the owner row and reject stale edits. OAuth refreshes should preserve edits. The session includes saved details. Other developers get the display name and a local uploaded photo reference, without personal notes or provider photo URLs.

Migration V6 adds nullable profile fields and a separate photo table so searches do not load image bytes. The browser crops a selected photo to a square. Spring checks size, format and dimensions, then decodes and re-encodes a JPEG before saving it in the same transaction. Only signed-in users can load it. Calculate completion from saved fields and five distinct skills in React. Completion is a guide and never blocks existing features.

Verify aliases, invalid input, photo upload and removal, cancellation, stale edits, CSRF, account isolation, returning sign-ins, schema upgrades and responsive layouts with an isolated PostgreSQL database and test accounts.

## Student profiles, identity and privacy

Keep existing profile keys and their chat, photo and connection references. V7 backfills a separate login table from provider IDs once, reserves case-insensitive student usernames and marks existing users as returning. Never identify an account by email. Ordinary OAuth resolves the stable internal owner before any HTTP or STOMP use. Linking starts only with a signed-in CSRF-protected POST. Verify the current login again, then the new provider, using separate Spring OAuth requests with state and PKCE. Check owner, provider, expiry and uniqueness, and leave the source session intact on conflicts. Disconnect requires confirmation and a second login method. Revoke sessions using the disconnected login.

Keep login and the four workspace routes. A new account can save or skip onboarding once. The owner can edit independent sections, technical skills, cover, photo, résumé, privacy and logins. Keep small structured section data together via a typed JPA converter. Store media separately. Check file type and size on the server. Calculate progress from saved fields without requiring sensitive data.

Use authenticated /api/me endpoints for owner writes, with row locking and revision checks. Only return permitted fields through /api/profiles/{publicId} and media reads. Filter discovery and enforce connection, messaging and call preferences before sending. Use the socket registry for presence. Test upgrades, sign-in and link conflicts, access from a second account, persistence, mobile layouts and chat/call regressions against isolated fixtures. Keep the work on localhost.

## Visiting a connection

Give each accepted connection separate chat and profile links. Use the stable public key for navigation and read the current name, handle and uploaded photo from the saved profile. Reuse the existing visitor endpoint and media checks in both directions. Respect Only me for the whole profile and separate audiences for contact information, grades, résumé and presence. Keep email out of the directory.

After a profile change commits, send accepted partners a refresh signal on their private connections queue. Send no profile values. Reuse authenticated reads to update the list, chat header and open profile, including when someone withdraws access. No schema change or duplicate friend data is needed. Verify reciprocal visits, restricted fields, a third account, live edits and chat navigation on desktop and mobile.

## Personalised discovery

Use the signed-in OAuth owner on all reads and feedback writes. Keep the original similar-skills endpoint and inclusive 60% connection rule. Add a separate compatibility ranking for Discover, explicit searches and a diverse recommendation feed. Use the existing student record for wanted skills, availability, levels and optional measurement consent. Learning goals never establish possession. Keep private details, account IDs and other people's feedback out of responses.

V8 adds indexed canonical skill IDs, a public search document, account status and one private feedback record per ordered pair. Rebuild derived data in bounded batches for older profiles. Reuse the local skill catalogue. Exact keys and aliases count toward requirements. Limit fuzzy corrections to unambiguous query terms. PostgreSQL filters visibility, status, blocks, connections, mandatory skills, keywords and structured requirements before returning a bounded shortlist. JPA loads one page of candidate data at a time without per-result lookups. Use stable public keys to break ties.

Score independent signals against the searcher's active requirements. Configure default and per-mode weights externally. Use the four configured criteria for profile comparisons and targeted searches. Give missing candidate evidence no credit. Use declared technical interests independently of saved skills. Keep skill overlap distinct from complementary contributions. Explanations cite actual evidence. Respect optional tracking, keep individual feedback private and never use popularity. Test with isolated PostgreSQL, synthetic OAuth accounts, labelled scenarios, ranking metrics, query plans, privacy boundaries, responsive UI and regressions. Run only on localhost.

## Symmetric similarity and confidence

Supersedes the earlier discovery cutoff and directional display. Keep the original display order of saved tags. Sort canonical, unique IDs when indexing a profile, and prepare older arrays once on read. Compare two prepared lists by advancing two pointers. One shared ID is sufficient for Similar Skills. Keep the 60% sender-coverage check solely for invitation actions. The signed-in legacy matches endpoint and Discover should use the same eligibility, ranking, blocks and connection states.

Use Dice similarity for profile comparisons. Keep explicit skill coverage separate and retain specialised teammate and study priorities. Return symmetric similarity, common count and a confidence band on search results and authorised profile visits. Below three shared skills show only count and low confidence in place of percentages. Check symmetry, thresholds, aliases, empty profiles, Java searches, page stability, privacy and invitation enforcement with isolated PostgreSQL and browser tests.

## Four factors for compatibility

Every mode uses the same four keys in the existing criteria and weights maps. The default weights are 50 for skills, 20 for collaboration, 15 for project experience and 15 for technical interests. The shared count only controls confidence and eligibility. Optional filters can narrow results when selected, without contributing points. Keep the profile, consent, privacy and connection contracts unchanged.

Use the interests the student enters. A known skill and a topic the student wants to learn can both be interests. An interest alone never satisfies a required skill. Keep display hints such as complementary skills separate from the score breakdown. Test that the four values and the displayed points agree, that other fields and previous visits cannot alter scores, and that alias matching and the existing invitation rule still work.

## Local discovery examples

Use an opt-in tool outside the application build to add fictional students to the local devpartner database. Give each sample a reserved account key, a demo handle and a common college filter. Do not create logins, requests or messages. Use the existing student and skill validators, Hibernate indexing and DiscoveryService to check the sample set. Preview in a transaction that rolls back. Repeated adds keep the same records and a hide action makes only those samples private. No application endpoint, startup seeding or schema change is required.

## Two-factor matching and relational profiles (V9)

This decision supersedes the four-factor design. All modes share one 80/20 configuration. Compare saved skills with Dice, or use coverage when the search explicitly names skills. Compare the requested collaboration goals with the candidate's Open to choices. Missing evidence contributes zero and a search with nothing to compare remains unscored. The compatibility response and React breakdown contain only skills and collaboration. Keep explicit search filters, confidence, visibility, blocks and invitation rules independent.

The authenticated profile stays the owner of each section. Keep the student API and validation intact. Map education and preferences to one row each, and skills, skill levels, collaboration goals, links, projects and experience to child rows with foreign keys. Preserve display order. Rebuild derived skill keys with the existing Java alias catalogue. Discovery selects eligible account keys inside the backend and loads the corresponding profiles in bulk. The client still receives public identifiers only.

Back up PostgreSQL, rehearse V9 on a restored copy and compare the reconstructed data before removing old columns. Verify edits, filters, authorization, messaging and ranking through database tests and the web build. Upgrade with the API stopped so the previous version cannot write to the new schema.

## Audit and maintenance, 30 December 2026

Keep V9 and the existing HTTP and STOMP contracts. Restrict visitor proficiency to currently listed skills. Recheck account status for sign-in and communication. Keep profile locks for competing writes and avoid loading unrelated files or portfolio data on read paths. Update last seen with a narrow repository write.

Use indexed skill and goal rows to order the bounded shortlist with the configured point budgets before truncating it. Keep the Java comparison for the final score, confidence and explanations. Preserve the minimum of one shared skill for personalised Similar Skills, explicit skill coverage and the separate invitation threshold. Compare selection and execution time against a 10,000-profile fixture.

Keep OAuth ownership and all privacy decisions server-side. In React validate search filters before dispatch and keep request state tied to the current view. Preserve unsent drafts and ordered chat history. Use generated constructors only for simple required dependencies. Verify with clean builds, isolated PostgreSQL, local OAuth fixtures, multiple browser sessions and phone layouts.

## Simpler discovery cards, 30 December 2026

Show the developer, skills both accounts have saved and a short explanation. The existing matching list can describe a typed search, so provide sharedSkills from the existing profile comparison on the result page. Keep ranking, visibility checks, invitation rules and stored data unchanged. Show available feedback actions as a row of named icon buttons with labels on hover and keyboard focus. Test different search terms, skill aliases, zero overlap, feedback and mobile layout.

## Audit remediation · 30 December 2026

Keep the normal peer rule of 60% sender coverage. An independent, clearly named introduction requires the recipient's matching Open to goal and an actual skill they offer. Ask the sender to confirm the role. Recheck everything under the existing ordered pair lock. A request always requires acceptance before messages or audio. Rank by declared role fit within the project, hackathon and mentor modes, keep the 80/20 score intact and apply eligibility before the 600-result bound.

Keep one relationship record per direction. Withdrawal and disconnect close contact without deleting history. Blocking closes pending and accepted relationships atomically. Notify both participants after commit and terminate any call for that pair. Unblock never reconnects automatically. Track unread messages per recipient in PostgreSQL, acknowledge only through a displayed incoming message and signal changes on private STOMP queues. Load badge counts separately from bounded directory pages and direct partner lookups.

Keep React responsible for focus, stale-result protection, retry and private tab state. Batch optional impressions separately from relationship writes. Verify with PostgreSQL integration tests, labelled ranking cases, concurrent requests, browser sessions, simulated media and mobile layouts. Apply additive versioned storage changes after testing on isolated databases.

## Interface refresh · 31 December 2026

Help a student move from sign-in to a conversation with fewer repeated instructions. Keep one navigation bar with clear active states, show the invitation rules once in Discover and keep each card focused on the person, shared skills and next action. Keep the green and orange identity, local illustration and fonts. Use native disclosures and labelled controls that work with a keyboard or touch. In chat, keep the transcript and composer visible while the user manages a connection.

This is a React and CSS change. The server still decides which profile fields and actions are available. Preserve session handling, existing links, matching, database schema, API contracts and STOMP subscriptions. Verify the production build on isolated accounts, including narrow screens, validation errors, keyboard focus, connection decisions, messages and calls.

## Docker pilot on one Ubuntu EC2 instance · 31 December 2026

Serve the prebuilt React site through Nginx and run one Java 21 API, PostgreSQL 18 and coturn in Compose. Keep the database on an internal network with a named volume. Only Nginx publishes web ports. Coturn uses host networking for the relay range and the EC2 address mapping. Certbot runs on Ubuntu and renews the shared certificate. Keep credentials on the server and preserve all existing OAuth, API, WebSocket and database contracts.

The guided setup is for a fresh host and an empty cloud database. It must stop when it finds an existing installation or data volume. Test the session endpoint, both sign-ins, persisted messages and a forced relay call on two networks before wider use. Keep off-instance backups. Existing data transfers follow the separate manual restore instructions.

## Local Docker development · Phase 1

The [local Compose project](docker-compose.yml) runs the existing React and Spring Boot images with an external Docker network. Keep the manually created PostgreSQL 18 container and its volume independent so starting and stopping Compose does not replace the local database. No API or schema changes are needed.

Bind Nginx to the laptop's loopback interface on port 5173 and route REST, OAuth callbacks and STOMP through that one origin. Keep the API and database ports unpublished. The API gets local credentials at runtime. Verify both sign-ins, the connection workflow, chat across restarts and local call controls before moving to a separate EC2 deployment.

## Phase 2 · Manual private registry deployment

The [manual deployment kit](deploy/ec2-manual/README.md) is separate from the local Compose project and the older prebuilt archive installer. The Windows developer publishes two Arm64 tags to one private repository. The EC2 host pulls a matching pair using read-only credentials. The [deployment manifest](docker-compose.prod.yml) starts an isolated PostgreSQL 18 volume, one Spring API replica, a web container serving React and a coturn relay on host networking. Database setup uses either the versioned schema or a verified backup.

Nginx initially serves the certificate challenge only. Once Certbot obtains the certificate and the internal session request succeeds, the operator activates HTTPS and WebSocket forwarding. The renewal hook copies a restricted certificate pair to the read-only container mounts. Keep provider secrets, database credentials and the TURN secret out of the release images. Verify a two-network call in relay-only mode before switching to normal routing.

## Phase 3 · GitHub Actions releases

Run the Java tests against a disposable PostgreSQL 18 schema and check the React tests and production build for pull requests and main. Pull requests only run tests. Each push to main releases after both test jobs succeed. Setting `AUTO_DEPLOY=false` pauses push releases. An operator can still request a release on main.

Check the required GitHub settings before building either image. Build both images on an Arm64 runner with the existing Dockerfiles and publish one version per run attempt to the private Docker Hub repository. The deployment lock and branch head check prevent an older run from replacing a newer release.

GitHub publishes both images and the verified Compose file before moving the Docker Hub tag `deploy-main`. EC2 checks the tag once a minute with a systemd timer. The host needs read access to the private repository. GitHub needs write access to Docker Hub and receives no AWS credentials or SSH key. Restrict registry writers and protect main, since the registry supplies the application code. Keep SSH restricted to the operator. The old AWS role template is unused.

Use the root `docker-compose.prod.yml` as the single source for all four services. The TLS, Nginx and TURN bind mounts prevent direct publication through Docker Compose. Publish the YAML as a single Docker Hub artifact with ORAS after publishing both images. Substitute only the registry namespace and image version. EC2 compares the downloaded bytes with its approved `compose.yaml` template before giving the file to Docker. This allows new application images while keeping host permissions under operator control.

Serialize updates. Pin the downloaded Compose file to the digest found by the timer. Retry transient failures before the switch. Record each attempted switch to prevent a broken version from restarting the site every minute. Pull both images before changing containers, check the local HTTPS homepage and anonymous session, then save the version. Try to restore the previous images on a failed switch. GitHub checks a public build marker and the anonymous session before recording success. Deploy only api and web. Review schema changes, database backups and TURN updates separately. See the [setup and recovery instructions](deploy/github-actions/README.md).

### EC2 image retention

After the local HTTPS checks pass and the release is saved, keep the current and previous working application versions by their exact tags. Build dates can be misleading when an image is reused or a deployment fails. Under the deployment lock, remove only older DevPartner CI image tags from this host. Skip tags referenced by containers, including stopped ones. Leave manual tags, PostgreSQL, coturn, volumes and other repositories alone. Cleanup failures produce a warning and leave the healthy release running. Verify this behavior with a simulated Docker inventory and failed releases.

### Docker Hub release retention

After public verification, mark the Compose artifact with a timestamped success tag in the serialized deploy job. Keep the five most recent distinct successful versions, including the current release. Only remove individual backend, frontend, Compose and success tags for older marked versions. Leave unmarked or manual uploads alone. A partially removed release keeps its marker for retry. Require a separate cleanup token on GitHub and never pass it to EC2. Test ordering, incomplete listings, protected tags and partial failure with a simulated registry.
