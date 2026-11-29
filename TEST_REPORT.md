# GridPulse full stack test report

**Run date:** 2026-11-29 (Asia/Calcutta)

**Verdict:** **ISOLATED POSTGRESQL END-TO-END PASS; PRODUCTION DEPLOYMENT UNCHANGED.**
**Production data:** Read-only verification. Counts unchanged: 6 meters, 17 readings, 6 alerts, 3 anomalies (32 total). No live container restarted.

## Results

| Area | Status | Actual result |
|---|---|---|
| Docker health | PASS | 8/8 containers healthy: frontend, Gateway, Eureka, auth, meter, usage, alert, PostgreSQL. |
| Docker network | PASS | All eight containers attached to `gridpulse-net`. |
| Eureka | PASS | Five registered applications: API Gateway, auth, meter, usage, alert. |
| Frontend ADMIN | PASS | Production ADMIN login, dashboard, meter management, energy usage, reports, alerts, anomalies, settings, sign out. No production writes. |
| Frontend USER | PASS | Production USER login, dashboard and charts, meter read-only view, settings role, reports, alerts, anomalies, sign out. |
| Responsive UI | PASS | 390 px viewport; navigation rendered. |
| Frontend automated checks | PASS | 17/17 unit tests; ESLint passed; Next.js production build passed on 2026-11-29. |
| Frontend meter CRUD actions | SKIPPED | No UI write attempted against production data. Isolated backend CRUD passed; full current-run browser CRUD was not run. |
| Live JWT login | PASS | ADMIN and USER login succeeded through production Gateway. |
| Live authorization | PASS | Anonymous and invalid JWT meter reads returned 401. USER meter create returned 403. |
| Live Gateway APIs | PASS | USER reads for meters, usage, alerts, anomalies returned 200. |
| Live usage report | PASS | USER report endpoint returned 200; `mtr-1001` report contained 5 readings. |
| Live alert evidence | PASS | USER alert evidence endpoint returned 200 across alert/usage/meter services. |
| Isolated meter CRUD | PASS | CREATE, READ, UPDATE, DELETE through Gateway on temporary PostgreSQL; duplicate 409; missing read 404. Updated meter survived isolated Meter restart. |
| Isolated alert actions | PASS | ADMIN investigate, acknowledge, resolve returned 200. USER alert write returned 403. |
| Isolated usage ingestion | PASS | ADMIN `POST /api/usage` through real Gateway, Eureka, Meter, Usage, and Alert with temporary PostgreSQL returned 201 and stored the reading. USER readback passed. Invalid input 400; duplicate replay 200; conflict 409; missing meter 404; USER 403; anonymous 401. |
| Gateway usage POST route | PASS | Real Gateway route reached Usage at `/usage`; temporary PostgreSQL persistence confirmed after Usage restart. |
| Deployed live usage POST | SKIPPED | No production write or redeploy. Earlier 405 report omitted request host. |
| Usage alert behavior | PASS | 120 kW overload created one alert for `MTR-1001`, current value 120, threshold 100. USER alert evidence linked stored usage. Alert state survived Alert restart; outage returned 202 and retry recovered. |
| Usage reports in isolated API suite | PASS | H2 tests and PostgreSQL full-stack workflow verify date window, rows, summary totals, and invalid ranges. |
| Anomaly write workflow | SKIPPED | No isolated investigate/resolve write run in this execution. Read API passed. |
| PostgreSQL seed counts | PASS | `meters=6`, `usage_readings=17`, `alerts=6`, `anomalies=3`; 32 total rows. |
| PostgreSQL integrity | PASS | No duplicate or null IDs. Every meter reference in usage, alerts, and anomalies matched an existing meter. |
| Isolated PostgreSQL persistence | PASS | Usage reading, meter update, and alert state survived restarting only their isolated services. |
| Production PostgreSQL restart persistence | SKIPPED | Live database and containers were not restarted. |
| Docker logs | PASS | No application ERROR/FATAL entries. PostgreSQL logged four errors from rejected read-only validation SQL; corrected read-only checks succeeded. |
| Full browser console/network audit | SKIPPED | This run used Playwright CLI smoke checks; no full trace or exhaustive console audit. |

## Failure detail

Earlier run observed HTTP 405. Usage exposes `POST /usage`; Gateway strips `/api` from `POST /api/usage`. The original test report omitted the request host, so the prior 405 cannot distinguish direct-service URL misuse from stale runtime. Current full-stack test sent `POST /api/usage` through real Gateway and passed on temporary PostgreSQL. Endpoint is present. No production redeploy or write occurred.

**Current verification (2026-11-29):** Auth 6 PASS, Eureka 1 PASS, Meter 59 PASS, Alert 45 PASS, Usage 65 PASS, Gateway 27 PASS: **203 JUnit tests, 0 failed, 0 skipped**. Full isolated PostgreSQL stack: **80 HTTP assertions passed**, 0 failed. Temporary PostgreSQL used unique container, network, volume, loopback port, and three empty databases; container resources removed after run. Existing eight production containers remained up.

The isolated harness cleaned up its JVMs. No test ports remained open. Production Docker containers stayed healthy and running.

## Screenshots

![Admin dashboard](docs/screenshots/admin-dashboard.png)

![User dashboard](docs/screenshots/user-dashboard.png)

![Mobile dashboard](docs/screenshots/user-mobile.png)

## Readiness

**Tests pass.** Remaining: production deployment was not changed, so the original deployed 405 is not rechecked; its exact request host was absent from the earlier report. Anomaly write workflow and production database restart persistence remain SKIPPED.
