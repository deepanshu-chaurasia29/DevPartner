# DevPartner backend design

## Scope and invariants

Keep the React app and Spring Boot API independent. A provider and its stable account identifier own exactly one profile. Signing in again refreshes provider metadata without losing skills. A first save and later edits preserve the order of unique skill tags. Every change succeeds or rolls back as a unit.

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
- The Discover page calls `GET /api/me/matches` with the signed-in session. `SkillPolicy` lowercases names and removes legacy spacing so `Spring Boot`, `SpringBoot` and `springboot` match. Each valid skill counts once. Require at least five shared skills and exclude the current account and accepted connections in both directions before ranking. Return the username when available, display name, public UUID, shared skill count and outgoing request state. Order by count descending and then public UUID.
- Search uses a read-only transaction and selects the names, public UUIDs and skill arrays it needs. The candidate query excludes accepted invitations in either direction. Pending invitations can still appear with their existing request status. Verify a new match remains visible after an accepted partner has been removed from both developers' results.
- Signed-in navigation separates Profile, Discover, Requests and Connections into browser routes. A chat has its own URL within Connections. Keep the connection and inbox refresh running while navigating and remove a newly accepted connection from previously loaded results. Serve the React page for these routes when accessed directly.
- `POST /api/me/connection-requests` takes a recipient public UUID. It uses the signed-in account as sender, requires a CSRF token, and checks that the recipient is another developer with at least five shared skills. Keep one invitation per sender and recipient. Repeat sends use the existing invitation or connection. A rejected invitation stays closed in that direction.
- `GET /api/me/connection-requests` lists the signed-in account's pending invitations. The recipient can accept or reject with `POST /api/me/connection-requests/{senderKey}/accept` or `/reject` and a CSRF token. The first decision is final. Repeating that decision is safe. Lock both profiles in account ID order for sends and decisions. An acceptance also resolves a pending invitation in the opposite direction.
- `GET /api/me/connections` lists each accepted partner once for either participant, using usernames, display names and public UUIDs. The database stores invitations as pending, accepted or rejected. Accepted invitations are the source of the mutual connection. Dashboards refresh both lists every 15 seconds and refresh immediately after a decision.
- V3 adds a public UUID to each profile and creates the connection request table. V4 adds the invitation state and retains earlier invitations as pending. Verify recipient-only decisions, accepted and rejected outcomes, mutual visibility, exclusion of unrelated accounts and duplicate prevention.
- Chat opens from the Connections list. The HTTP history endpoint and the STOMP send handler look up an accepted invitation for the two profiles in either direction. They derive the sender from the current session and reject self-chat, pending or rejected invites, and unrelated accounts.
- V5 adds an append-only `chat_messages` table with profile foreign keys and a sender-scoped client message UUID. Store the message before delivering it. Repeating the same send UUID returns the saved message without creating another row. The dashboard reads the latest 50 messages and can load earlier pages. PostgreSQL is the history source after reload or reconnect.
- The WebSocket endpoint `/ws/chat` uses the signed-in HTTP session, the configured frontend origin and Spring Security's CSRF check on STOMP CONNECT. Use provider-qualified names for private delivery. Clients may send only to `/app/chat.send` and subscribe only to their private chat queues and the readiness reply. Close sockets when the HTTP session ends. Route WebSocket upgrades through the frontend proxy and use HTTPS/WSS on deployed sites.
- Verify history and send authorization, one committed row per message UUID, two-way private delivery, browser reconnect and session cleanup. The built-in STOMP broker delivers live events within one backend instance.
- Voice calling uses the same authenticated STOMP endpoint. Signed-in browser tabs subscribe to `/user/queue/voice` while DevPartner is open. They send call actions and WebRTC offers, answers and ICE candidates to `/app/voice.signal`. Use the HTTP session identity and an accepted connection to authorize invitations. Route signaling to the two participating sockets. Once one tab accepts, close the invitation on the recipient's other tabs.
- Track one ringing or accepted voice call per account in backend memory. Either participant can hang up, only the recipient can accept or decline, and ringing expires after 30 seconds. A socket disconnect ends its call. Audio stays in WebRTC and can travel directly or through TURN. Mute switches off the browser's local audio track.
- After acceptance, an authenticated participant can read `GET /api/me/voice/{callId}/ice` to obtain STUN URLs and short-lived coturn credentials. Keep the shared TURN secret on the backend and relay host. A public deployment requires HTTPS, WSS and configured TURN. Loopback development can try direct ICE. Verify signaling authorization, multi-tab handling, call cleanup and media in an isolated browser. A public relay test uses two networks and the optional relay-only ICE policy.
- Leave previously saved names untouched until their owner edits the profile. Identify incompatible tags in the editor so the owner can remove or replace them. Check both layers with the same valid and invalid examples, including a mixed list that must leave the original profile unchanged.
- `POST /api/logout` ends the authenticated session.
- Test isolation across accounts and providers, sign-in, edits, reordering, rollback and a backend restart. Check provider redirects locally without exposing secrets or approving an account on the user's behalf.
