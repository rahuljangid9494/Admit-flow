# AdmitFlow

Admissions management for Ascent Academy. Applicants can submit documents and track each decision. Staff can download files, verify them or reject them with a reason.

## Run locally

Install JDK 21 (set JAVA_HOME), Node.js 22.12+ with npm, Git and Docker with
Compose. Start Docker Desktop in Linux container mode on Windows.

### 1. Clone and start the services

```sh
git clone https://github.com/rahuljangid9494/Admit-flow.git
cd Admit-flow
```

Until the Week 2 PR merges, run `git switch task/week2-institutions` after cloning.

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
Application routes are described below.

### 3. Open the React application

In a second terminal at the repository root:

```sh
cd frontend
npm ci
npm run dev
```

Open the URL printed by Vite. Vite proxies /api and health requests to port 8080. If unavailable, verify the API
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

## Week 2 walkthrough

Use invented data for local testing. From the repository root, after the API
has started, create a local staff login with PowerShell:

```powershell
Get-Content local-reviewer.sql | docker compose exec -T postgres psql -U admitflow -d admitflow -v ON_ERROR_STOP=1
```

Each run creates a separate local reviewer. Save the printed credentials privately.
Only a bcrypt password hash is stored. Keep real documents and credentials out of Git.

1. Choose Apply. Enter the student and course details. Select two small PDFs or images
   together and submit. Both filenames should show Pending.
2. Copy the entire tracking code somewhere private. It gives read access to this
   submission. It cannot be recovered from the database. Use Clear on a shared device.
3. Open Staff review in a separate browser. Sign in, choose the applicant and download
   each file. Verify one. Try rejecting the other without a reason, then enter a reason
   and reject it. Sign out.
4. In Track application, paste the code or press Refresh status. Check both decisions
   and the rejection reason. Document verification is separate from admission.

### API

Get a CSRF token from GET /api/v1/auth/csrf. Keep the session cookie and send
the token as X-CSRF-TOKEN on each POST. Use HTTPS outside local development.

| Route under /api/v1 | Input and access |
|---|---|
| GET /health | Database readiness |
| POST /applications | Multipart form with an application/json part named form and repeated documents parts. Returns id and private key. |
| GET /applications/{id} | X-Application-Key header or a staff session for the same institution |
| POST /auth/login | JSON username and password for a reviewer |
| GET /applications | Staff queue for the signed-in institution |
| GET /applications/{id}/documents/{docId} | Staff-only file download |
| POST /applications/{id}/documents/{docId}/verify | Staff JSON with status VERIFIED or REJECTED and reason (required for rejection) |
| POST /auth/logout | Invalidate session |

### Decisions and integration notes

- The public intake is for Ascent. Staff scope comes from the reviewer record.
  Flyway V3 links reviewers to roles and applications to courses by institution.
- The BRD does not name mandatory upload categories. This version accepts
  1–5 PDF, JPEG or PNG files up to 5 MB each. The server checks signatures and
  extensions. Files are stored as PostgreSQL bytea and downloaded as attachments.
  Add malware scanning before using real applicant documents.
- The applicant suggests a centre by name and selects a fee preference. Staff
  enter scores separately. The UUID identifies a submission, not a student.
  Student identity and duplicate checking belong to the separate team task.
- Tracking codes combine the application UUID and a random key. Only the key
  hash is stored. There is no password or access key in a URL.

## Week 2 institution isolation

Start the API as above. Flyway applies V3 after the existing schema and uploads
migrations. It keeps existing applications, courses and reviewer accounts.
Each course belongs to one institution. Staff roles are identified by institution
and role code together. The local reviewer script uses the REVIEWER role.

After staff sign-in, GET /api/v1/courses lists the signed-in institution’s courses.
GET /api/v1/courses/{id} returns 404 for a course at another institution.
The server checks the current role on each request using the signed-in account.
Passing a different institution in a header or query parameter cannot change it.

To reproduce the isolation check from the repository root with Docker running:

```powershell
Set-Location backend
.\mvnw.cmd "-Dtest=ApplicationReviewTest" test
```

The test creates another institution in a temporary PostgreSQL container. Both
institutions offer JEE Repeater. The second institution’s reviewer sees just
their own course, gets 200 for its ID and 404 for Ascent’s ID. Revoking review
access also blocks the existing session. The document test verifies that the
other institution cannot list, read, download or review Ascent submissions.

## Week 3 merit list and allotment

Flyway V4 adds `asat_score` on `admissions.application`, `can_approve` on
`admissions.staff_role` (seeding an `APPROVER` role per institution while
keeping `REVIEWER` at `can_approve = false`), and the `allotment_round` and
`allotment` tables.

Sort order used by `AllotmentOrder` (BRD R10, R13 and Rule 3):
1. Scored applicants before unscored/absent applicants
2. Higher ASAT score first (0–240)
3. Earlier `submitted_at` timestamp wins ties
4. Application UUID ascending as the final deterministic tie-breaker

Batch assignment fills up to 60 scored students into `STAR` and then opens
regular batches (`REG-1`, `REG-2`, …) of 120 students each. Unscored applicants
are placed in the lowest regular batch (`LOWEST-PENDING-ASAT` if none exists).

| Route under /api/v1 | Input and access |
|---|---|
| POST /applications/{id}/score | Staff (`can_review`) records ASAT score (0–240 or null) |
| POST /rounds | Staff (`can_review`) creates a draft round for a course and centre |
| POST /rounds/{id}/run | Staff (`can_review`) runs deterministic allotment for a draft round |
| POST /rounds/{id}/approve | Staff (`can_approve`) approves a round, recording username and timestamp |
| GET /rounds/{id}/allotments | Staff (`can_review`) views round metadata and ranked allotments |
| POST /allotments/{id}/accept | Applicant (`X-Application-Key`) accepts a seat once the round is approved |

Unapproved results stay hidden on `GET /api/v1/applications/{id}` and
`POST /api/v1/allotments/{id}/accept` returns 404 until an `APPROVER` approves
the round. Run `.\mvnw.cmd verify` in `backend` with Docker running to execute
both `AllotmentOrderTest` and `AllotmentRoundTest`.
