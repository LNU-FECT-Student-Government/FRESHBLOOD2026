# Campus Reservation API

Spring Boot REST API for the Campus Reservation module. It uses PostgreSQL, Flyway migrations, Spring Security bearer tokens, and a PostgreSQL exclusion constraint to prevent two active reservations from overlapping in the same room.

## Start locally

Requirements: Java 21, Maven, and a running PostgreSQL instance. Create the `campus` database and user, then copy `.env.example` to `.env`, set `DATABASE_PASSWORD` and `JWT_SECRET`, and export the values before starting Spring Boot:

```sh
cp .env.example .env
set -a && source .env && set +a
mvn spring-boot:run
```

## Run the stack with Docker

From the repository root, copy `.env.example` to `.env` if the environment file does not exist, then run:

```sh
docker compose up --build
```

Compose starts PostgreSQL, waits for its health check, then starts the API and frontend. The database is available on port `5433` by default, the API on `8080`, and the frontend on `3000`. The named `postgres_data` volume preserves database contents. Stop the stack with `docker compose down`; append `-v` only if you want to delete the database data too.

The API listens on `http://localhost:8080`. Configuration is read from environment variables; `.env` is local-only and must not be committed.

Interactive API documentation is available at `http://localhost:8080/swagger-ui/index.html`; the OpenAPI JSON is at `/v3/api-docs`. Register or log in in Swagger, copy the returned `accessToken`, click **Authorize**, and paste the token. The reservation endpoints are marked as requiring bearer authentication.

## API

- `POST /api/auth/register` — `{ "email", "password", "displayName" }`; password must be 10–72 characters.
- `POST /api/auth/login` — `{ "email", "password" }`; returns a bearer access token.
- `GET /api/rooms` — public room catalog. Optional filters: `building`, `minCapacity`, `projector`, `outlets`, `board`.
- `GET /api/rooms/{id}` and `GET /api/rooms/{id}/calendar?from={ISO-8601}&to={ISO-8601}` — room details and timetable/reservations.
- `GET /api/source-status` — last timetable sync status and successful refresh timestamp.
- `POST /api/schedule/import` — parser webhook; requires the configured `X-Parser-Token` header.
- `GET /api/reservations` — current user's reservations. Requires `Authorization: Bearer <token>`.
- `POST /api/reservations` — create `{ "roomId", "startsAt", "endsAt", "purpose" }`.
- `PUT /api/reservations/{id}` — edit an owned reservation.
- `DELETE /api/reservations/{id}` — cancel an owned active or conflicted reservation.

Dates use ISO-8601 instants, for example `2026-12-01T08:00:00Z`. A database exclusion constraint is the final guard against concurrent overlaps. Class conflicts are checked when creating and editing, and a reservation hit by a later timetable sync is retained with status `CONFLICTED` and a reason.

## Email notifications

Set `EMAIL_NOTIFICATIONS_ENABLED=true` and configure `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`, and `EMAIL_FROM`. The job sends a reminder within `EMAIL_REMINDER_WINDOW` (15 minutes by default) and sends one notice when timetable sync marks a reservation conflicted. Failed sends are retried on the next polling cycle.

## Timetable parser integration

The parser posts its normalized `{"rooms": [...], "meetings": [...]}` result to `POST /api/schedule/import`. Set the same `PARSER_WEBHOOK_SECRET` in the backend and parser environment; the parser sends it as `X-Parser-Token`. Use a random secret of at least 32 characters. The import validates stable room/meeting keys, times, week types, and room references before changing saved data. It upserts source records, keeps user-edited room capacity/equipment/notes, deactivates removed rooms, removes stale meetings, marks conflicting reservations, and updates `GET /api/source-status` for the frontend. Start a parser run with `POST http://localhost:8001/run`; the parser sends results automatically when it finishes.

## Database

Flyway applies migrations from `src/main/resources/db/migration`. Hibernate validates the mapped schema and does not create or alter tables. Tables: `app_user`, `room`, `class_meeting`, `reservation`, and `source_sync_state`.

## Notes and current scope

- Auth uses stateless signed JWTs and BCrypt password hashes. The default role is `STUDENT`; there is no public admin-registration route.
- The room catalog is read-only in this initial backend. Room fields meant for later local editing are already in the schema and parser upserts leave them untouched.
- The frontend uses the API endpoints listed above; the parser status card reads `GET /api/source-status`.

## Tests

Unit tests cover reservation time bounds and numerator/denominator week calculation without a database. Integration tests use a separate local PostgreSQL database so they never clear or alter the `campus` database. Create `campus_test` owned by the configured test user, set `TEST_DATABASE_URL` and `TEST_DATABASE_USER` in `.env`, then run:

```sh
set -a && source .env && set +a
mvn test
```

The integration suite exercises authentication, validation, room filtering/calendar privacy, ownership, class conflicts, partial and concurrent booking overlaps, interval boundaries, and idempotent timetable imports. Do not point `TEST_DATABASE_URL` at the normal `campus` database: the suite clears its test tables before each test.
