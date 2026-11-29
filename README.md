# GridPulse SOA

GridPulse monitors smart-meter readings, summarizes energy use, and records threshold alerts and anomalies. This repository contains the Spring Boot service layer and Docker Compose deployment. The Next.js frontend lives in the companion [gridpulse-frontend](https://github.com/Taraknath31454/gridpulse-frontend) repository.

## Technology

- Next.js 16, React 19, TypeScript
- Java 17, Spring Boot 4, Spring Cloud Gateway and Eureka
- PostgreSQL 17, one database per Meter, Usage, and Alert service
- Docker Compose

## Architecture

~~~mermaid
flowchart LR
  Browser --> Next["Next.js frontend :3000"]
  Next --> Gateway["API Gateway :8080"]
  Gateway --> Auth["Auth :8082"]
  Gateway --> Meter["Meter :8081"]
  Gateway --> Usage["Usage :8083"]
  Gateway --> Alert["Alert and Anomaly :8084"]
  Gateway -. service discovery .-> Eureka["Eureka :8761"]
  Usage --> Meter
  Usage --> Alert
  Alert --> Usage
  Meter --> MeterDB[("gridpulse_meter")]
  Usage --> UsageDB[("gridpulse_usage")]
  Alert --> AlertDB[("gridpulse_alert")]
  MeterDB --> Postgres[("PostgreSQL 17 :5433")]
  UsageDB --> Postgres
  AlertDB --> Postgres
~~~

The browser calls same-origin Next.js /api/* handlers. Those handlers forward requests to Gateway. Gateway validates JWTs and routes service calls through Eureka. Auth issues signed JWTs; services validate the same signature and enforce role permissions. The frontend never connects directly to a service or database.

## Run the complete Docker deployment

Clone both repositories into sibling folders. Compose uses ../gridpulse-frontend as its frontend build context.

~~~powershell
New-Item -ItemType Directory GridPulse-SOA
Set-Location GridPulse-SOA
git clone https://github.com/Taraknath31454/gridpulse-backend.git
git clone https://github.com/Taraknath31454/gridpulse-frontend.git
Set-Location gridpulse-backend
Copy-Item .env.docker.example .env
~~~

Edit gridpulse-backend/.env locally. Set unique strong passwords for PostgreSQL and both demo accounts, and set GRIDPULSE_JWT_SECRET to at least 32 UTF-8 bytes. Keep .env private; it is ignored by Git. The checked-in .env.docker.example contains placeholders only.

Start the deployment from the backend folder:

~~~powershell
docker compose up --build -d
docker compose ps
~~~

Compose builds the frontend from the sibling folder, then starts PostgreSQL, Eureka, Auth, Meter, Usage, Alert, Gateway, and the frontend. PostgreSQL publishes host port 5433 by default to avoid a local PostgreSQL on 5432. The CSV files under migration-export/ are the meter, reading, alert, and anomaly demo seed set; they contain no credentials or contact fields.

Open the frontend at http://localhost:3000. Gateway is at http://localhost:8080; Eureka is at http://localhost:8761/eureka.

### Service ports

| Service | Host port |
| --- | ---: |
| Frontend | 3000 |
| API Gateway | 8080 |
| Meter | 8081 |
| Auth | 8082 |
| Usage | 8083 |
| Alert and Anomaly | 8084 |
| Eureka | 8761 |
| PostgreSQL | 5433 |

Compose supports host-port overrides through the variables listed in .env.docker.example.

## API

Use Gateway URLs. Exact service routes are in api-gateway/src/main/resources/application.properties.

| Method and path | Access | Purpose |
| --- | --- | --- |
| POST /api/auth/login | Public | Authenticate; returns a signed JWT and role |
| GET /api/meters, GET /api/meters/{id} | USER, ADMIN | Read meters |
| POST /api/meters, PUT /api/meters/{id}, DELETE /api/meters/{id} | ADMIN | Manage meters |
| GET /api/usage, GET /api/usage/{id} | USER, ADMIN | Read usage |
| GET /api/usage/meter/{id}/report and /summary | USER, ADMIN | Read usage reports |
| POST /api/usage | ADMIN | Validate and store a reading, then evaluate alerts |
| POST /api/usage/{id}/evaluate | ADMIN | Retry pending alert evaluation |
| GET /api/alerts, /api/anomalies | USER, ADMIN | Read alerts and anomalies |
| GET /api/alerts/{id}/evidence | USER, ADMIN | Read alert and source-usage evidence |
| POST /api/alerts/{id}/investigate, /acknowledge, /resolve | ADMIN | Change alert state |
| POST /api/anomalies/{id}/investigate, /resolve | ADMIN | Change anomaly state |

Send a bearer token in the `Authorization` header for protected requests. USER has read access. ADMIN has write access. Missing or invalid JWT returns 401; USER write attempts return 403.

## Development and tests

Start the backend services with Docker Compose as above. Run the frontend separately with Node.js 20.9 or newer:

~~~powershell
Set-Location ..\gridpulse-frontend
Copy-Item .env.example .env.local
npm ci
npm run dev
~~~

Run frontend checks:

~~~powershell
npm test
npm run lint
npm run build
~~~

Each backend module has its own Maven wrapper. From its folder, run:

~~~powershell
.\mvnw.cmd -B verify
~~~

TEST_REPORT.md records the latest checks: 203 passing JUnit tests, 80 passing end-to-end HTTP assertions against isolated PostgreSQL, and 17 passing frontend tests. Frontend lint and production build also passed. Tests used disposable databases, not the production Docker database. Live production writes and PostgreSQL restart checks remain intentionally untested. The earlier isolated 405 report omitted its request host; the current Gateway-to-Usage path passes.

## Screenshots

![Admin dashboard](docs/screenshots/admin-dashboard.png)

![User dashboard](docs/screenshots/user-dashboard.png)

![Mobile dashboard](docs/screenshots/user-mobile.png)

## Data and credentials

Never commit .env, .env.local, passwords, JWT signing keys, database files, logs, or backups. Use the example environment files as templates. The seed CSVs contain meter identifiers, facility labels, and telemetry; they contain no personal contact fields or account credentials.
