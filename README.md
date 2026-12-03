# ClanArena

A multi-tenant web app where eFootball clans run tournaments, manage subteams and track rankings. Each clan
gets a themed page at `/{clan-slug}`. "ClanArena" and the domain are placeholders: set `BRAND_NAME`,
`PUBLIC_URL` (API) and `VITE_BRAND_NAME` / `VITE_SITE_HOST` (web) when the final name is picked.

| Part | Stack | Folder |
|---|---|---|
| Web | React 18, TypeScript, Vite, React Router, TanStack Query, React Hook Form, Tailwind | `web/` |
| API | Spring Boot 3.4 on Java 21 (modular monolith), Spring Security, Spring Data MongoDB | `api/` |
| Data | MongoDB 7 (replica set for transactions; Atlas in production), S3-compatible storage for logos and avatars (MinIO locally, Cloudflare R2 in production) | `docker-compose.yml` |
| Edge | nginx: static app, `/api` proxy, Open Graph pages for chat crawlers | `web/nginx.conf` |

The API contract lives in one place: [web/src/api/types.ts](web/src/api/types.ts). The backend DTOs in
[api/src/main/java/com/clanarena/common/Dto.java](api/src/main/java/com/clanarena/common/Dto.java) mirror it.

## Running it

Docker builds use the public npm and Maven registries by default. Override `NPM_REGISTRY_URL` or
`MAVEN_REGISTRY_URL` in your shell if you need to use a different registry.
For local development, Compose uses Bitnami's archived MinIO image, published on `127.0.0.1:9000`; the browser
loads images straight from it. Production uses Cloudflare R2 instead (see "Production on Railway").

1. Generate the secret files once:

   ```powershell
   .\scripts\init-secrets.ps1
   ```

   On Linux/macOS, run `./scripts/init-secrets.sh`. The script generates a random initial super admin
   password; read it from `secrets/super_admin_password` after startup. Do not delete the secret files
   between restarts. Copy `.env.example` to `.env` to customize Compose settings; `.env` is ignored by git.
   To use Atlas, replace `MONGO_URI` there with your Atlas `mongodb+srv://` connection string.
2. Start the stack and open `http://localhost`:

   ```powershell
   docker compose up --build
   ```

   The defaults are for local HTTP development (`admin` username, `COOKIES_SECURE=false`). Set
   environment variables or a Compose env file to customize the brand, domain, admin username/email,
   registry URLs, `MINIO_IMAGE`, or production settings. Use HTTPS and set `COOKIES_SECURE=true` for production.

Super admin bootstrap: no endpoint can grant `SUPER_ADMIN`. Sign-up, Google sign-in and username changes all refuse
`SUPER_ADMIN_USERNAME`, so nobody can claim it first. On start, if no account has that username and
`secrets/super_admin_password` is set, the API creates it and marks it as the super admin account. On every start
the role goes to that marked account only and is removed from anyone else. An account that already held the
username before this rule (not created by the bootstrap) is never promoted; the API logs an error instead.

JWT key rotation: copy the current `secrets/jwt_secret` into `secrets/jwt_previous_secrets` (comma separated if
several), write a new random `jwt_secret`, restart the API. Old access tokens keep working until they expire
(15 minutes); then empty `jwt_previous_secrets`. Refresh tokens are database records, so nobody is logged out.

Monitoring: `docker compose --profile monitoring up -d` starts Prometheus on `127.0.0.1:9090`, scraping
`api:8080/actuator/prometheus` (reachable only inside the Docker network) with the alert rules in
`ops/prometheus/alerts.yml` (API down, email queue backed up or failing, 5xx rate, p95 latency, heap, results
waiting for approval). Wire `alerting:` in `ops/prometheus/prometheus.yml` to your Alertmanager to receive them.
For uptime, point an external monitor at `https://<domain>/api/v1/health`.

Demo data (`SEED_DEMO_DATA=true`): demo players share the password in `SEED_PASSWORD` (default `demo1234`);
the Tuskers owner is `sanju_tu`. Never enable this outside local development.

Registering a clan from a script: log in with a cookie jar (`GET /api/v1/auth/csrf`, then `POST /api/v1/auth/login`
with the `X-CSRF-Token` header), then `POST /api/v1/admin/clans`. Requests with `Authorization: Bearer <access token>`
skip CSRF.

### Production on Railway (MongoDB Atlas + Cloudflare R2)

Deploy two Railway services from this repo: **api** (root `api/`, its Dockerfile) and **web** (root `web/`, its
Dockerfile, public domain attached, target port 80). Railway doesn't use `docker-compose.yml`, `secrets/`, MongoDB
or MinIO containers; everything is a service variable (mark passwords as sealed).

1. **MongoDB Atlas:** create a cluster (M0 works to start), a database user, and allow Railway's outbound
   access. M0 has no automatic backups: schedule `mongodump` yourself.
2. **Cloudflare R2:** create a bucket (e.g. `clanarena-media`), connect a custom domain such as
   `media.yourdomain.com` under the bucket's settings (this makes it publicly readable), and create an R2 API
   token with Object Read & Write on that bucket only.
3. **api service variables:**

   | Variable | Value |
   |---|---|
   | `MONGO_URI` | Atlas connection string (`mongodb+srv://...`) |
   | `JWT_SECRET` | 48+ random characters |
   | `PUBLIC_URL` | `https://yourdomain.com` |
   | `COOKIES_SECURE` | `true` |
   | `SUPER_ADMIN_USERNAME`, `SUPER_ADMIN_EMAIL`, `SUPER_ADMIN_PASSWORD` | the super admin (password only needed for the first start) |
   | `MINIO_ENDPOINT` | `https://<account-id>.r2.cloudflarestorage.com` |
   | `STORAGE_REGION` | `auto` |
   | `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD` | the R2 token's access key ID and secret |
   | `MINIO_BUCKET` | `clanarena-media` |
   | `STORAGE_PUBLIC_PREFIX` | `https://media.yourdomain.com` |
   | `BRAND_NAME`, SMTP and Google variables | as in the local table above (secrets as `SMTP_PASSWORD`, `GOOGLE_CLIENT_SECRET`) |

   With `STORAGE_REGION` set, the API skips creating the bucket and setting its policy: R2 is configured in
   Cloudflare's dashboard.
4. **web service variables:** `API_UPSTREAM=<api service private hostname>:8080` (for example
   `api.railway.internal:8080`) and `MEDIA_ORIGIN=https://media.yourdomain.com` (allowed in the CSP `img-src`).
   Build arguments `VITE_BRAND_NAME` and `VITE_SITE_HOST` set the brand in the bundle.

Images are stored in R2 and loaded by browsers straight from `media.yourdomain.com`, so containers can crash or
redeploy without losing them, and image traffic never goes through Railway. For protection against deletes or
bugs, copy the bucket to a second location on a schedule (for example `rclone sync` to Backblaze B2).

### Local development without Docker

- No Maven install needed: `api/mvnw` (Linux/macOS) and `api/mvnw.ps1` (Windows) download the Maven version in
  `api/.mvn/wrapper/maven-wrapper.properties` from `$MAVEN_REGISTRY_URL` and cache it. A JDK 21 is still required.
  These are small project scripts, not the Apache Maven Wrapper.
- API: `cd api && ./mvnw spring-boot:run` with `MONGO_URI`, `JWT_SECRET`, `SUPER_ADMIN_USERNAME`, `COOKIES_SECURE=false`
  and `MINIO_*` pointing at local services. `MONGO_TRANSACTIONS=false` allows a standalone mongod.
- Web: `cd web && npm run dev` (Vite proxies `/api` to `:8080` and `/media` to MinIO on `:9000`; leave
  `STORAGE_PUBLIC_PREFIX` unset so image URLs use `/media`).

### CI

`.github/workflows/ci.yml` builds both Docker images on every push (Maven compile through the internal registry,
`npm ci` + type-check + bundle) and fails if `web/package-lock.json` is missing. Set the repository secrets
`NPM_REGISTRY_URL` and `MAVEN_REGISTRY_URL` (plus `MAVEN_REGISTRY_USER`/`MAVEN_REGISTRY_PASSWORD` and
`NPM_USER_NPMRC` if the registries need auth). There are no automated tests in this project by decision.

## How it is organised

API modules (`api/src/main/java/com/clanarena/`): `auth`, `user`, `clan`, `membership`, `subteam`, `tournament`,
`fixtures`, `results`, `ratings`, `leaderboard`, `notification`, `export`, `preview`, `admin`, `media`.
Recording a result publishes `MatchResultRecorded`; bracket advancement, standings, Elo, tournament progress
(groups to knockout, completion and titles), leaderboard cache and notifications all listen to it.

Web: `app/` (router, auth, guards), `api/` (typed client and hooks), `layouts/` (Site, Clan with theme
variables, Admin), `pages/` (one folder per route in the design doc), `components/`, `theme/`.

## Decisions taken while building

- **Result approval (open question).** Hosts and either side's captains or admins can record a result. It advances
  the bracket immediately so knockouts keep moving, but is `PENDING`: standings, Elo, leaderboards, player records,
  the groups-to-knockout draw and tournament completion count only results the super admin has `APPROVED`
  (Admin > Results, oldest first). A result the super admin records counts at once. The other side can dispute a
  result once (`DISPUTED`); the tournament host settles it by keeping it (`POST /matches/{id}/settle`) or correcting
  the scores, which puts it back to `PENDING`. Editing an approved result un-counts it until it is approved again.
  No screenshot evidence.
- **Void and retire.** The host or super admin can void a match with a reason (`POST /matches/{id}/void`); a voided
  knockout tie voids both legs and the host picks who advances. `POST /tournaments/{id}/entries/{entryId}/retire`
  voids a withdrawing entry's open matches; results already played stand.
- **Scheduling.** Either side's captains or admins, or the host, can set an agreed kick-off time
  (`PUT /matches/{id}/schedule`); the other side is notified and both get a reminder about an hour before.
- **Elo replays** run on a single background worker so requests never wait for them; queued replays merge to the
  earliest affected time. `POST /admin/ratings/recompute` returns 202.
- **Primary clan (open question).** Players choose which clan shows on the global leaderboard in Settings; the
  default is the clan they joined first.
- **Registration is free and there is no prize or fee tracking**, per the open questions; eFootball IDs are not verified.
- **Legs.** For leagues and group stages, 2 legs means a double round robin. Knockout ties can be two-legged;
  the final is always one match.
- **Lock** moves a tournament straight to Ongoing (as in the doc's sample response); pending entries are rejected
  at that point. Groups-then-knockout draws the knockout automatically once every group match has a result.
- **Elo replay** after an approval, edit or void deletes rating events from that match's time onward and replays
  every approved rated game in order. `POST /api/v1/admin/ratings/recompute` does a full recompute (the exit check
  for phase 2).
- **Uploads** are decoded, downscaled to 512 px and re-encoded as **PNG**, not WebP: the JDK has no WebP encoder
  and adding one needs a license-approved dependency.
- **Rate limits, the membership cache, the leaderboard cache and live-notification streams** are in memory, which
  is correct for the single API instance the doc plans for. Running two API instances needs these moved to a
  shared store first.
- **Security headers** come from `web/security-headers.conf`: a same-origin Content-Security-Policy (inline style
  attributes allowed for clan theme variables, no inline scripts), Permissions-Policy, and HSTS only on HTTPS
  requests. Any new third-party script, font or image host must be added to the CSP.
- **Live notifications** use Server-Sent Events (`GET /api/v1/me/notifications/stream`); the bell falls back to
  polling every 45 seconds after repeated stream failures.
- **Directory search** (`/api/v1/directory/players|clans|subteams`) lets hosts invite players and subteams from any
  clan; it returns public fields only.
- **Automatic cleanup** keeps the free tiers usable for longer: notifications are deleted 90 days after they are
  created, sent and permanently failed emails 30 days after they finish (TTL indexes), and a replaced logo or avatar
  (or a deleted account's avatar) is removed from storage. Match, rating and audit history is kept forever.

## Known gaps

- Docker builds have not yet been verified on every supported platform.
- There are no automated tests (removed by decision).
- Tournament settings are editable only while the tournament is a draft or in registration.
- Not done yet: shared caches for multiple API instances, player stats and head-to-head, Telegram bot, PWA, custom
  domains, nightly encrypted `mongodump` backups, WebP images.
