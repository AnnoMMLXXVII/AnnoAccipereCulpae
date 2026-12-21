# AnnoAccipereCulpae
Finance of All things. A Spring Boot API that stores expenses and keeps chart-ready totals and a full audit trail. It's the backend for the Angular + AG Grid tracker UI.

## Highlights

- **Sheets-style CRUD for the grid:** list, view, add, edit, delete, and bulk import up to 5,000 rows per request.
- **Safe CSV import:** rows already stored are skipped. Re-importing the same file adds nothing, and a longer file fills in only the gaps. One bad row rejects the whole file, with every error listed by row and field.
- **Correct totals for charts:** spending by category, description, month and source, kept in step on every add, edit and delete.
- **Checkable audit trail:** every change writes signed, timestamped entries. Replaying them rebuilds the totals exactly.
- **Fast at grid scale:** importing 1,000 rows takes about 0.25 s, a single add, edit or delete about 10 ms, and a 5,000-row grid load about 109 KB with gzip ([perf/RESULTS.md](perf/RESULTS.md)).
- **Accounts with private data:** sign-up with email verification, and sign-in with a password or a passkey. Every row belongs to one user, and nobody can see or change anyone else's data, enforced twice (in every query, and by PostgreSQL row-level security).
- **Security first:** Argon2id password hashing, server-side sessions with CSRF protection, rate-limited sign-in, no secrets in code, locked-down CORS, strict input validation, and no internal details in errors.
- **Tested:** 61 automated tests, including cross-user isolation and passkey tests with a software authenticator. They need no database.

## Data model

| Column | Rule |
| --- | --- |
| Date | `MM/dd/yyyy`, and it must be a real date (`02/30/2026` is rejected) |
| Description | Required, at most 250 characters |
| Quantity | Whole number of at least 1. Defaults to 1 if left out |
| Unit Price (`price`) | Required, 0 or more, at most 2 decimals |
| Source | Required free text, for example Cash, Chase or Discover (at most 100 characters) |
| Category | Required free text that users can extend (at most 100 characters) |
| Amount | Always Unit Price × Quantity, computed by the server. Clients can't set it |

Text is matched case-insensitively for totals, so "Grocery" and "grocery" are one category.

## API

Every endpoint below needs a signed-in session (see [Accounts and sign-in](#accounts-and-sign-in)), and every write also needs the CSRF header. All data is the signed-in user's own: another user's ids return 404, exactly like ids that don't exist.

| Method and path | What it does |
| --- | --- |
| `GET /expense/` | All rows in id order (for the grid) |
| `GET /expense/{id}` | One row. Returns 404 if it doesn't exist |
| `POST /expense/` | Add one row. Returns 201 with a one-item list holding the saved row |
| `PUT /expense/{id}` | Edit a row. Totals and audit are updated |
| `DELETE /expense/{id}` | Delete a row. Its totals are reversed. Returns 204 |
| `PATCH /expense/` | Bulk import (CSV rows as a JSON array, up to 5,000). Returns 201 with the new rows, or 204 if all were already stored. The `X-Skipped-Duplicates` header gives the skipped count |
| `GET /breakdowns/categories`, `/source`, `/monthly`, `/description` | Total, count and average per key, for the charts tab |
| `GET /breakdowns/` | All breakdown rows |
| `GET /breakdowns/audits/` | The full audit trail, oldest first |
| `GET /breakdowns/audits/transactions/{id}` | One transaction's history |

Request body (Amount is never sent):

```json
{ "date": "12/20/2026", "description": "WF Water", "quantity": 3, "price": 4.99, "source": "Chase", "category": "Grocery" }
```

Errors always have one shape, and `row` is set for bulk imports:

```json
{ "error": "Validation failed", "details": [ { "row": 1, "field": "date", "message": "date must be a real date in MM/dd/yyyy format" } ] }
```

## Audit trail

Each write records one entry per breakdown it touches (category, description, month and source):

- **ADD:** +quantity and +amount
- **DELETE:** −quantity and −amount
- **UPDATE:** an edit writes the old values as − and the new values as +

Every entry has a `changeId` (shared by all entries from one API call) and a `createdAt` timestamp. Adding up all entries per key gives exactly the current totals, and a test checks this.

## Accounts and sign-in

| Method and path | What it does |
| --- | --- |
| `GET /auth/csrf` | Sets the CSRF cookie. Call once before the first POST |
| `POST /auth/signup` | `{email, password}`. Always 202 "check your email", whether or not the address is registered |
| `POST /auth/verify` | `{token}` from the emailed link. Verifies the address and activates the password chosen at sign-up |
| `POST /auth/login` | `{email, password}`. 200 with `{email}` and a session cookie; 401 for any wrong detail; 429 after too many tries |
| `GET /auth/me` | The signed-in email, or 401 |
| `POST /auth/logout` | Signs out this session |
| `POST /auth/logout-all` | Signs out every session of this account, on every device |
| `POST /auth/passkeys/register/options` | Signed in, within 15 minutes of signing in: options for `navigator.credentials.create()` |
| `POST /auth/passkeys/register` | `{credential, label}`: the browser's answer. 201 `{id, label, createdAt, lastUsedAt}` |
| `GET /auth/passkeys` | Your passkeys |
| `DELETE /auth/passkeys/{id}` | Removes one of your passkeys. 404 if it isn't yours |
| `POST /auth/passkeys/login/options` | Anyone: options for `navigator.credentials.get()` |
| `POST /auth/passkeys/login` | `{credential}`. Same answer and session as `/auth/login`; 401 on any failure |

How it works:

- **Passwords** follow NIST SP 800-63B-4: at least 15 characters (up to 128, spaces and any characters allowed), no "must contain a symbol" rules, but common passwords (a 5,500-entry list) and passwords containing your email name are refused. Stored only as Argon2id hashes (19 MiB, 2 passes).
- **Verification links** are random 256-bit tokens, single use, valid 24 hours, stored only as SHA-256 hashes. The password chosen at sign-up waits on the link, so someone who signs up with your address can't plant their own password.
- **No account enumeration:** sign-up answers the same for new and existing addresses (the real owner gets a notice instead), and sign-in gives one message for every failure and spends the same hashing time either way.
- **Sessions** live on the server. The browser gets only an `HttpOnly`, `Secure`, `SameSite=Lax` cookie named `__Host-sid` and a new session id at every sign-in. Sessions end after 1 hour idle or 24 hours in total.
- **CSRF:** every POST, PUT, PATCH and DELETE (sign-in included) must echo the `__Host-XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header. Angular does this when told the cookie name: `provideHttpClient(withXsrfConfiguration({ cookieName: '__Host-XSRF-TOKEN', headerName: 'X-XSRF-TOKEN' }))`.
- **Passkeys** (WebAuthn, via webauthn4j): sign in with Face ID, Touch ID, Windows Hello, a phone or a security key, no password typed. Passkeys are discoverable (no email needed to sign in) and need user verification. Each ceremony has a fresh, single-use challenge held in the server session for 5 minutes. Only the configured site (`WEBAUTHN_RP_ID`, default `localhost`) and page origins (`WEBAUTHN_ORIGINS`, default `http://localhost:4200`) are accepted, so a look-alike site can't use them. The user handle given to devices is random, not the email or account id. Signature counters must not go backwards. Adding a passkey needs a sign-in in the last 15 minutes, and the owner is emailed. Only public keys are stored.
- **Rate limits** per 15 minutes: 10 failed sign-ins per email, 50 per IP, 10 sign-ups per IP.
- **Email:** no provider is set up yet. `MAIL_MODE=log` writes the links to the server log for local use. Without a mail sender the app won't start.

### How data is tied to users

- `transaction`, `breakdowns` and `breakdowns_audit` each have a `user_id`. Breakdown totals are keyed by `(user_id, key, type)`, so two users can both have a "Rent" category.
- The user id only ever comes from the session. A `userId` or `transactionId` in a request body is ignored, and owner ids are never sent back.
- The repositories have no unscoped methods (no `findAll`, no `findById`), so code can't load another user's rows by mistake.
- Writes take a lock on the user's own row, so one person's import never blocks another person's edit.
- **Second lock, PostgreSQL row-level security:** each connection is tagged with the signed-in user's id, and database policies hide and refuse every other user's rows, even for a query that forgot its filter. With nobody signed in, no rows are visible.

### Database users

Row-level security doesn't apply to superusers or to a table's owner, so the app uses two database roles:

- **Owner** (`DB_OWNER_USERNAME`, default `postgres`): runs the Flyway migrations at startup.
- **App** (`DB_USERNAME`, default `accipere_app`): what the API uses for everything else. It can't bypass the policies, owns no tables, and can't delete accounts.

Create the app role once (choose your own password):

```bash
psql -U postgres -d expenses -v app_password='a-long-random-password' -f acceipere-culpae-api/db/create-app-role.sql
```

The app refuses to start if its database user could bypass row-level security. `RLS_REQUIRED=false` turns that into a warning, which isn't recommended.

### Upgrading an existing database

The schema is now managed by Flyway (`src/main/resources/db/migration`), and Hibernate only checks it (`ddl-auto=validate`).

1. **Back up if you want a copy:** `pg_dump -U postgres expenses > expenses-backup.sql`
2. Create the app role (above).
3. Start the API. The first start **deletes every existing transaction, breakdown total and audit entry**, because rows saved before accounts existed have no owner. Then sign up and start fresh (for example by re-importing your CSV).

## Security

- The database URLs, users and passwords come from environment variables. `DB_PASSWORD` and `DB_OWNER_PASSWORD` have no default, so the app won't start without them
- Data survives restarts. Schema changes happen only through reviewed Flyway migrations
- Request bodies over 4 MB are refused with 413 (`MAX_BODY_BYTES`)
- Responses carry `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer` and a `default-src 'none'` Content-Security-Policy
- CORS allows exact origins only (`CORS_ALLOWED_ORIGINS`, default `http://localhost:4200`). Wildcards are rejected, no cookies are sent cross-origin, and `/breakdowns` is read-only. The UI calls the API through its same-origin `/api` proxy, so it doesn't need CORS
- Every field is validated server-side. `1.5` for quantity is rejected, not rounded
- Errors never include stack traces or internal messages. SQL logging is off and health details are hidden
- Test-only and sandbox-only tools (H2 database, Swagger) are not in the production build

## Run

Requires **Java 21**.

```bash
cd acceipere-culpae-api
export DB_OWNER_PASSWORD=...      # required: owner role, runs migrations
export DB_PASSWORD=...            # required: accipere_app role (see Database users)
export MAIL_MODE=log              # local only: verification links go to the log
# optional: DB_URL, DB_USERNAME, DB_OWNER_USERNAME, CORS_ALLOWED_ORIGINS
./mvnw -DbuildVersion=dev spring-boot:run
```

Over plain `http://` on something other than `localhost` (some browsers, such as Safari, also refuse Secure cookies on `http://localhost`), set `SESSION_COOKIE_SECURE=false SESSION_COOKIE_NAME=sid CSRF_COOKIE_NAME=XSRF-TOKEN`. Never do that on a server reachable by others: use HTTPS there.

If you set `DB_URL` yourself, keep `?reWriteBatchedInserts=true` on it for fast imports.

## Docker (production)

`acceipere-culpae-api/Dockerfile` builds the API from source (Java 21) and runs it as a non-root user with a health check. All settings come from the environment variables above. The full production stack (web server, API, Postgres, Cloudflare Tunnel, encrypted backups) lives in the UI repo's `deploy/` folder.

Behind a reverse proxy, also set `FORWARD_HEADERS_STRATEGY=native` so sign-in rate limits see each visitor's real IP instead of the proxy's. Only do that when the API can't be reached except through the proxy.

## Local API sandbox

Try the API with no Postgres or Docker. This uses an in-memory database with the bundled sample data and a Swagger UI for sending JSON. It listens on 127.0.0.1 only.

```bash
cd acceipere-culpae-api
./mvnw -Psandbox -DbuildVersion=dev spring-boot:run -Dspring-boot.run.profiles=sandbox
```

- **Sandbox account:** `sandbox@example.test` with password `sandbox only password 2026` (`SANDBOX_PASSWORD` to change it). It owns the sample data. New sign-ups also work: their verification links appear in the log.
- **Bruno:** open the `bruno/` folder as a collection and pick the **Sandbox** environment. Run **00a Get CSRF token** and **00b Sign in** first, then the 11 ready-made requests.
- **Swagger UI:** open http://localhost:8080/swagger-ui.html. The page itself needs no sign-in, but the calls do, so sign in from Bruno or the browser first.
- **Start empty:** `SANDBOX_SEED=false ./mvnw ...` starts without the sample data.
- **Throwaway data:** everything is wiped when the app stops.

## Tests and performance

```bash
./mvnw -DbuildVersion=dev test     # 61 tests, in-memory H2, no setup
python3 ../perf/bench.py           # latency benchmark (written before sign-in; needs updating to sign in first)
```

## Not yet done

- Monthly totals don't separate years, so January 2025 and January 2026 are combined
- No email provider yet, so sign-up only works locally (`MAIL_MODE=log`)
- TOTP two-factor and recovery codes (next step), and password reset
- Rate limits are per server instance and reset on restart
