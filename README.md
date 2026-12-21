# AnnoAccipereCulpae
Finance of All things. A Spring Boot API that stores expenses and keeps chart-ready totals and a full audit trail. It's the backend for the Angular + AG Grid tracker UI.

## Highlights

- **Sheets-style CRUD for the grid:** list, view, add, edit, delete, and bulk import up to 5,000 rows per request.
- **Safe CSV import:** rows already stored are skipped. Re-importing the same file adds nothing, and a longer file fills in only the gaps. One bad row rejects the whole file, with every error listed by row and field.
- **Correct totals for charts:** spending by category, description, month and source, kept in step on every add, edit and delete.
- **Checkable audit trail:** every change writes signed, timestamped entries. Replaying them rebuilds the totals exactly.
- **Fast at grid scale:** importing 1,000 rows takes about 0.25 s, a single add, edit or delete about 10 ms, and a 5,000-row grid load about 109 KB with gzip ([perf/RESULTS.md](perf/RESULTS.md)).
- **Security first:** no secrets in code, locked-down CORS, strict input validation, and no internal details in errors.
- **Tested:** 29 automated tests with 85% line coverage. They need no database.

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

| Method and path | What it does |
| --- | --- |
| `GET /expense/` | All rows in id order (for the grid) |
| `GET /expense/{id}` | One row. Returns 404 if it doesn't exist |
| `POST /expense/` | Add one row. Returns 201 with the saved row |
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

## Security

- The database URL, user and password come from environment variables. `DB_PASSWORD` has no default, so the app won't start without it
- Data survives restarts (`ddl-auto=update`)
- CORS allows exact origins only (`CORS_ALLOWED_ORIGINS`, default `http://localhost:4200`). Wildcards are rejected, no cookies are sent, and `/breakdowns` is read-only
- Every field is validated server-side. `1.5` for quantity is rejected, not rounded
- Errors never include stack traces or internal messages. SQL logging is off and health details are hidden
- Test-only and sandbox-only tools (H2 database, Swagger) are not in the production build

## Run

Requires **Java 21**.

```bash
cd acceipere-culpae-api
export DB_PASSWORD=...            # required
# optional: DB_URL, DB_USERNAME, CORS_ALLOWED_ORIGINS
./mvnw -DbuildVersion=dev spring-boot:run
```

If you set `DB_URL` yourself, keep `?reWriteBatchedInserts=true` on it for fast imports.

## Local API sandbox

Try the API with no Postgres or Docker. This uses an in-memory database with the bundled sample data and a Swagger UI for sending JSON. It listens on 127.0.0.1 only.

```bash
cd acceipere-culpae-api
./mvnw -Psandbox -DbuildVersion=dev spring-boot:run -Dspring-boot.run.profiles=sandbox
```

- **Swagger UI:** open http://localhost:8080/swagger-ui.html, pick an endpoint, click **Try it out**, edit the JSON and click **Execute**.
- **Bruno:** open the `bruno/` folder as a collection and pick the **Sandbox** environment. It has 11 ready-made requests.
- **Start empty:** `SANDBOX_SEED=false ./mvnw ...` starts without the sample data.
- **Throwaway data:** everything is wiped when the app stops.

## Tests and performance

```bash
./mvnw -DbuildVersion=dev test     # 29 tests, in-memory H2, no setup
python3 ../perf/bench.py           # latency benchmark against a running API on an empty database
```

## Not yet done

- Monthly totals don't separate years, so January 2025 and January 2026 are combined
- There's no login yet. Keep the API on localhost
- The Dockerfile needs updating to Java 21
