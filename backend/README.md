# Campus Reservation API

Spring Boot REST API for the Campus Reservation module. It uses PostgreSQL, Flyway migrations, Spring Security bearer tokens, and a PostgreSQL exclusion constraint to prevent two active reservations from overlapping in the same room.

## Start locally

Requirements: Java 21, Maven, and a running PostgreSQL instance. Create the `campus` database and user, then copy `.env.example` to `.env`, set `DATABASE_PASSWORD` and `JWT_SECRET`, and export the values before starting Spring Boot:

```sh
cp .env.example .env
set -a && source .env && set +a
mvn spring-boot:run
```

## Run the backend and database with Docker

From the repository root, copy `.env.example` to `backend/.env` if the local environment file does not exist, then run:

```sh
docker compose --env-file backend/.env up --build
```

Compose starts PostgreSQL, waits for its health check, then starts the API. The database is available on port `5433` by default and the API on `8080`. The named `postgres_data` volume preserves database contents. Stop the stack with `docker compose --env-file backend/.env down`; append `-v` only if you want to delete the database data too. The frontend is not included.

The API listens on `http://localhost:8080`. Configuration is read from environment variables; `.env` is local-only and must not be committed.

Interactive API documentation is available at `http://localhost:8080/swagger-ui/index.html`; the OpenAPI JSON is at `/v3/api-docs`. Register or log in in Swagger, copy the returned `accessToken`, click **Authorize**, and paste the token. The reservation endpoints are marked as requiring bearer authentication.

## API

- `POST /api/auth/register` — `{ "email", "password", "displayName" }`; password must be 10–72 characters.
- `POST /api/auth/login` — `{ "email", "password" }`; returns a bearer access token.
- `GET /api/rooms` — public room catalog. Optional filters: `building`, `minCapacity`, `projector`, `outlets`, `board`.
- `GET /api/rooms/{id}` and `GET /api/rooms/{id}/calendar?from={ISO-8601}&to={ISO-8601}` — room details and timetable/reservations.
- `GET /api/source-status` — last timetable sync status and successful refresh timestamp.
- `GET /api/reservations` — current user's reservations. Requires `Authorization: Bearer <token>`.
- `POST /api/reservations` — create `{ "roomId", "startsAt", "endsAt", "purpose" }`.
- `PUT /api/reservations/{id}` — edit an owned reservation.
- `DELETE /api/reservations/{id}` — cancel an owned active or conflicted reservation.

Dates use ISO-8601 instants, for example `2026-12-01T08:00:00Z`. A database exclusion constraint is the final guard against concurrent overlaps. Class conflicts are checked when creating and editing, and a reservation hit by a later timetable sync is retained with status `CONFLICTED` and a reason.

## Email notifications

Set `EMAIL_NOTIFICATIONS_ENABLED=true` and configure `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`, and `EMAIL_FROM`. The job sends a reminder within `EMAIL_REMINDER_WINDOW` (15 minutes by default) and sends one notice when timetable sync marks a reservation conflicted. Failed sends are retried on the next polling cycle.

## Timetable parser extension point

`src/main/java/ua/lnu/campus/reservation/parser/ScheduleSourceParser.java` defines the adapter contract. Implement it as a Spring bean to fetch and normalize the dean's office timetable, then set `SCHEDULE_SYNC_ENABLED=true`. The scheduled import runs according to `SCHEDULE_SYNC_CRON` (15 minutes by default), keeps user-edited room capacity/equipment/notes, upserts source records, deactivates removed rooms, removes stale meetings, and stores status for the UI. No parser implementation or real timetable data is bundled yet; until one is added, the API reports `NOT_CONFIGURED` and continues serving saved data.

## Database

Flyway applies migrations from `src/main/resources/db/migration`. Hibernate validates the mapped schema and does not create or alter tables. Tables: `app_user`, `room`, `class_meeting`, `reservation`, and `source_sync_state`.

## Notes and current scope

- Auth uses stateless signed JWTs and BCrypt password hashes. The default role is `STUDENT`; there is no public admin-registration route.
- The room catalog is read-only in this initial backend. Room fields meant for later local editing are already in the schema and parser upserts leave them untouched.
- Frontend wiring remains to be connected to these endpoints.

## Tests

Unit tests cover reservation time bounds and numerator/denominator week calculation without a database. Integration tests use a separate local PostgreSQL database so they never clear or alter the `campus` database. Create `campus_test` owned by the configured test user, set `TEST_DATABASE_URL` and `TEST_DATABASE_USER` in `.env`, then run:

```sh
set -a && source .env && set +a
mvn test
```

The integration suite exercises authentication, validation, room filtering/calendar privacy, ownership, class conflicts, partial and concurrent booking overlaps, interval boundaries, and idempotent timetable imports. Do not point `TEST_DATABASE_URL` at the normal `campus` database: the suite clears its test tables before each test.
