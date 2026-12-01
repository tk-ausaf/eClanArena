# ClanArena

A multi-tenant web app where eFootball clans run tournaments, manage subteams and track rankings. Each clan
gets a themed page at `/{clan-slug}`. "ClanArena" and the domain are placeholders: set `BRAND_NAME`,
`PUBLIC_URL` (API) and `VITE_BRAND_NAME` / `VITE_SITE_HOST` (web) when the final name is picked.

| Part | Stack | Folder |
|---|---|---|
| Web | React 18, TypeScript, Vite, React Router, TanStack Query, React Hook Form, Tailwind | `web/` |
| API | Spring Boot 3.4 on Java 21 (modular monolith), Spring Security, Spring Data MongoDB | `api/` |
| Data | MongoDB 7 as a single-node replica set (transactions), MinIO for logos and avatars | `docker-compose.yml` |
| Edge | nginx: static app, `/api` proxy, `/media` from MinIO, Open Graph pages for chat crawlers | `web/nginx.conf` |

The API contract lives in one place: [web/src/api/types.ts](web/src/api/types.ts). The backend DTOs in
[api/src/main/java/com/clanarena/common/Dto.java](api/src/main/java/com/clanarena/common/Dto.java) mirror it.

## Running it

Builds resolve dependencies **only through the internal artifact registry** (`web/.npmrc`,
`api/.mvn/settings.xml`); there are no public-mirror fallbacks.

1. Create the secrets (random JWT key and MinIO password, empty optional files):
   `./scripts/init-secrets.sh` or `scripts\init-secrets.ps1`
2. Create `.env` next to `docker-compose.yml` with at least:

   | Variable | Example / notes |
   |---|---|
   | `NPM_REGISTRY_URL` | internal npm registry URL (required to build `web`) |
   | `MAVEN_REGISTRY_URL` | internal Maven registry URL (required to build `api`) |
   | `SUPER_ADMIN_USERNAME` | the one super admin's username |
   | `SUPER_ADMIN_EMAIL` | optional; used if the account is created from `secrets/super_admin_password` |
   | `PUBLIC_URL` | `http://localhost` locally, `https://your.domain` in production |
   | `COOKIES_SECURE` | `false` for plain-http local runs, `true` behind HTTPS |
   | `BRAND_NAME`, `SITE_HOST` | placeholders until the brand is decided |
   | `GOOGLE_CLIENT_ID` | optional; secret goes in `secrets/google_client_secret` |
   | `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `MAIL_FROM` | optional; without `SMTP_HOST` emails are logged |
   | `SEED_DEMO_DATA` | `true` locally for 5 demo clans and a sample tournament (empty DB only) |

3. Generate `web/package-lock.json` once with `npm install` against the internal registry and commit it
   (the Dockerfile uses `npm ci`, which requires it).
4. `docker compose build` then `docker compose up -d`, and open `PUBLIC_URL`.

Super admin bootstrap: on every start the API gives `SUPER_ADMIN` to `SUPER_ADMIN_USERNAME` and removes it from
anyone else; no endpoint can grant it. If that account doesn't exist and `secrets/super_admin_password` is set,
it is created. Otherwise sign up with that username and restart the API.

Demo data (`SEED_DEMO_DATA=true`): demo players share the password in `SEED_PASSWORD` (default `demo1234`);
the Tuskers owner is `sanju_tu`. Never enable this outside local development.

Registering a clan from a script: log in with a cookie jar (`GET /api/v1/auth/csrf`, then `POST /api/v1/auth/login`
with the `X-CSRF-Token` header), then `POST /api/v1/admin/clans`. Requests with `Authorization: Bearer <access token>`
skip CSRF.

### Local development without Docker

- API: `cd api && mvn spring-boot:run` with `MONGO_URI`, `JWT_SECRET`, `SUPER_ADMIN_USERNAME`, `COOKIES_SECURE=false`
  and `MINIO_*` pointing at local services. `MONGO_TRANSACTIONS=false` allows a standalone mongod.
- Web: `cd web && npm run dev` (Vite proxies `/api` to `:8080` and `/media` to MinIO on `:9000`).

### Tests

- API: `cd api && mvn test` covers fixture generation (round robin, byes, bracket seeding, group separation),
  team result resolution (games won, goal aggregate, decider, host decision, two legs), standings tie-breaks,
  Elo maths, contrast and slug rules.
- Web: `cd web && npm test` covers colour/contrast helpers and the live aggregate shown on the record-result page.

## How it is organised

API modules (`api/src/main/java/com/clanarena/`): `auth`, `user`, `clan`, `membership`, `subteam`, `tournament`,
`fixtures`, `results`, `ratings`, `leaderboard`, `notification`, `export`, `preview`, `admin`, `media`.
Recording a result publishes `MatchResultRecorded`; bracket advancement, standings, Elo, tournament progress
(groups to knockout, completion and titles), leaderboard cache and notifications all listen to it.

Web: `app/` (router, auth, guards), `api/` (typed client and hooks), `layouts/` (Site, Clan with theme
variables, Admin), `pages/` (one folder per route in the design doc), `components/`, `theme/`.

## Decisions taken while building

- **Result approval (open question).** Hosts and either side's captains or admins can record a result. It counts
  for standings, brackets and Elo immediately so tournaments keep moving, and is marked `PENDING`. The other side
  can dispute it (`DISPUTED`); only the super admin marks it `APPROVED` (Admin > Results). Edits by hosts are
  audited and replay Elo.
- **Primary clan (open question).** Players choose which clan shows on the global leaderboard in Settings; the
  default is the clan they joined first.
- **Registration is free and there is no prize or fee tracking**, per the open questions; eFootball IDs are not verified.
- **Legs.** For leagues and group stages, 2 legs means a double round robin. Knockout ties can be two-legged;
  the final is always one match.
- **Lock** moves a tournament straight to Ongoing (as in the doc's sample response); pending entries are rejected
  at that point. Groups-then-knockout draws the knockout automatically once every group match has a result.
- **Elo replay** after an edit deletes rating events from that match's time onward and replays every rated game in
  order. `POST /api/v1/admin/ratings/recompute` does a full recompute (the exit check for phase 2).
- **Uploads** are decoded, downscaled to 512 px and re-encoded as **PNG**, not WebP: the JDK has no WebP encoder
  and adding one needs a license-approved dependency.
- **Rate limits** are in memory, which is correct for the single API instance the doc plans for.

## Known gaps

- Nothing here has been compiled or run yet: this machine has no JDK or Node, and installs must go through the
  internal registry. Expect a first round of build fixes.
- `web/package-lock.json` is not generated yet (see step 3).
- No Testcontainers integration tests yet, only unit tests.
- The web app has no page for editing a tournament's settings after creation (the API supports `PATCH /tournaments/{id}`).
- The invite picker in the create wizard lists only the host clan's own subteams.
- Nightly encrypted `mongodump` backups and log shipping are operational tasks not scripted here.
