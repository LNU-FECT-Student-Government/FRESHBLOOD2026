# Campus Reservation

Campus Reservation stack: a Next.js frontend, a Spring Boot REST API, and PostgreSQL.

## Run the full stack with Docker

Requirements: Docker Desktop (or another Docker Engine) with Docker Compose.

1. From the repository root, create the environment file if you have not already:

   ```sh
   cp .env.example .env
   ```

   Keep your existing `.env` if it already contains your local credentials.
2. Start the frontend, backend, parser, and database:

   ```sh
   docker compose up --build
   ```

- Frontend: <http://localhost:3000>
- Backend API: <http://localhost:8080>
- Health check: <http://localhost:8080/health>
- Swagger UI: <http://localhost:8080/swagger-ui/index.html>
- Parser: <http://localhost:8001>
- PostgreSQL: `localhost:5433` by default (change `POSTGRES_PORT` in `.env` if needed)

The backend waits for PostgreSQL to pass its health check, and the frontend waits for the backend. PostgreSQL data is kept in the `postgres_data` Docker volume when containers are stopped or rebuilt. The database is initialized by the Spring Boot Flyway migrations.

Stop the services with `docker compose down`. To also erase the saved database, use `docker compose down -v`.

## CI/CD

GitHub Actions workflows live in `.github/workflows`:

- `ci.yml` runs on every push to `main` and on pull requests. It runs the backend Maven test suite against a PostgreSQL 17 service container and verifies that all Docker images build.
- `deploy.yml` runs on pushes to `main`, tags matching `v*`, and manual dispatches. It builds and pushes the backend, frontend, and parser images to GitHub Container Registry, then deploys them over SSH by pulling the images and restarting the stack.

Images are published to `ghcr.io/<owner>/<repo>-backend`, `ghcr.io/<owner>/<repo>-frontend`, and `ghcr.io/<owner>/<repo>-parser` with a `sha-<commit>` tag and `latest` on the default branch.

### Deploy prerequisites

The deployment server needs Docker with the Compose plugin and a directory at the configured path containing a configured `.env` file (see `.env.example`). The deploy workflow copies the current `docker-compose.yml` and `docker-compose.prod.yml` to that directory before restarting the stack. The deploy user must be able to run `docker`.

Configure these repository **secrets** (Settings -> Secrets and variables -> Actions):

- `DEPLOY_HOST` — server hostname or IP.
- `DEPLOY_USER` — SSH user.
- `DEPLOY_SSH_KEY` — private SSH key for that user.
- `DEPLOY_PORT` — optional SSH port, defaults to `22`.
- `DEPLOY_KNOWN_HOSTS` — optional pinned `known_hosts` entry; when absent the workflow uses `ssh-keyscan`.
- `GHCR_USER` and `GHCR_TOKEN` — optional, only needed when the published packages are private. `GHCR_TOKEN` must be a token with `read:packages`.

Configure these repository **variables** (Settings -> Secrets and variables -> Actions -> Variables):

- `DEPLOY_PATH` — required; absolute path to the repository checkout on the server.
- `NEXT_PUBLIC_API_URL` — optional; public API URL baked into the frontend build (defaults to `http://localhost:8080`).

The `deploy` job uses the `production` GitHub Environment, so you can add required reviewers or environment-scoped secrets there if needed.
