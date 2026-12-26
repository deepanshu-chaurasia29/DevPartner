# DevPartner backend design

## Scope and invariants

Keep the React app and Spring Boot API independent. Preserve the current three screens and the JSON field names. A provider and its stable account identifier own exactly one profile. Signing in again refreshes provider metadata without losing skills. A first save and later edits preserve the order of unique skill tags. Every change succeeds or rolls back as a unit.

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
- `PUT /api/me/skills` requires an authenticated session and CSRF token. React checks skill names when adding tags, pasting lists and submitting edits. `SkillPolicy` checks every submitted name before the DAO can write anything. Require letters or digits and allow common technology naming patterns such as `C++`, `C#`, `.NET`, `Node.js` and `CI/CD`. Use `SpringBoot` for a multiword skill. Reject the whole edit for internal spaces, brackets, braces or symbol-only tags. Keep the first spelling of each distinct skill.
- Leave previously saved names untouched until their owner edits the profile. Identify incompatible tags in the editor so the owner can remove or replace them. Check both layers with the same valid and invalid examples, including a mixed list that must leave the original profile unchanged.
- `POST /api/logout` ends the authenticated session.
- Test isolation across accounts and providers, sign-in, edits, reordering, rollback and a backend restart. Check provider redirects locally without exposing secrets or approving an account on the user's behalf.
