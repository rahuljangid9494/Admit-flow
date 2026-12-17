# AdmitFlow

Admissions management for Ascent Academy. Week 1 provides the Spring Boot API,
a React connection check and a local database. Application forms and admissions
rules are planned for later milestones.

## Run locally

Install JDK 21 (set JAVA_HOME), Node.js 22.12+ with npm, Git and Docker with
Compose. Start Docker Desktop in Linux container mode on Windows.

### 1. Clone and start the services

```sh
git clone https://github.com/rahuljangid9494/Admit-flow.git
cd Admit-flow
```

While the setup PR is open, run `git switch task/week1-setup` after cloning.
After merge, use main.

Create a local .env once in the repository root. In PowerShell run:

```powershell
(Get-Content .env.example) -replace '^DB_PASSWORD=$', ('DB_PASSWORD=' + [guid]::NewGuid().ToString('N')) | Set-Content .env -Encoding ascii
```

On macOS/Linux use `sed "s/^DB_PASSWORD=$/DB_PASSWORD=$(openssl rand -hex 24)/" .env.example > .env`.
Keep this file private. PostgreSQL stores its initial password in the persistent
volume, so reuse the same .env when restarting.

```sh
docker compose up -d --wait
docker compose ps
```

Both postgres (5432) and redis (6379) should report healthy. Both host ports
are bound to loopback. If a port is busy, check for another local service first.

### 2. Start the API

From the repository root in PowerShell:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

On macOS/Linux use `./mvnw spring-boot:run` inside backend. Run from that
directory so Spring can read ../.env. Flyway creates the admissions schema.
Open http://localhost:8080/actuator/health and expect `{"status":"UP"}`.
Health checks include PostgreSQL. Redis is reserved for future caching.
All other API routes are denied until role-based access is implemented.

### 3. Open the React status page

In a second terminal at the repository root:

```sh
cd frontend
npm ci
npm run dev
```

Open http://127.0.0.1:5173/ and press **Check again**. Expect **Online**.
Vite proxies the health request to port 8080. If unavailable, verify the API
first and check `docker compose logs postgres` from the root.

Stop each server with Ctrl+C. Run `docker compose down` from the root to stop
the services and retain the database.

## Verify and contribute

- In backend run `.\mvnw.cmd verify` (Windows) or `./mvnw verify` (Unix).
  JUnit and Testcontainers launch an isolated PostgreSQL instance to verify
  migration, health and restricted access. Docker must be running.
- In frontend run `npm ci` then `npm run build` for TypeScript and Vite.
- GitHub Actions runs both checks on pushes and pull requests.
- Use your own GitHub account. Branch from updated main with
  `git switch -c task/short-description`. Open a pull request and get a
  teammate review before merging. Never commit passwords, applicant files,
  screenshots containing personal data or client documents.
