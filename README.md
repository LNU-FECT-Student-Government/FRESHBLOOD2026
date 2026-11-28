# Campus Reservation

Campus Reservation backend: Spring Boot REST API and PostgreSQL. The existing frontend is run separately.

## Run the backend and database with Docker

Requirements: Docker Desktop (or another Docker Engine) with Docker Compose.

1. From the repository root, create the backend environment file if you have not already:

   ```sh
   cp backend/.env.example backend/.env
   ```

   Keep your existing `backend/.env` if it already contains your local credentials.
2. Start the backend and database:

   ```sh
   docker compose --env-file backend/.env up --build
   ```

- Backend API: <http://localhost:8080>
- Health check: <http://localhost:8080/health>
- Swagger UI: <http://localhost:8080/swagger-ui/index.html>
- PostgreSQL: `localhost:5433` by default (change `POSTGRES_PORT` in `backend/.env` if needed)

The database is initialized by the Spring Boot Flyway migrations. PostgreSQL data is kept in the `postgres_data` Docker volume when containers are stopped or rebuilt.

Stop the services with `docker compose --env-file backend/.env down`. To also erase the saved database, use `docker compose --env-file backend/.env down -v`.

The frontend is not part of this Docker setup. Use Swagger to exercise the backend endpoints.
