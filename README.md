# UgaInsurance

A mobile platform that lets clients understand an insurance policy before they sign, then apply,
pay and claim from their phones. Design: [docs/](docs/) (SRS 1.3, SDD 1.3, UML).
Plan: [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md). Schema and entities: [docs/SCHEMA_GUIDE.md](docs/SCHEMA_GUIDE.md).

## Layout
| Folder | What |
|---|---|
| `api/` | Spring Boot 4.2, Java 21, Maven — one module per package (`ug.ugainsurance.<module>`) |
| `mobile/` | Client app: Expo (React Native, TypeScript) — Android, and a browser for demos |
| `dashboard/` | Staff dashboard: React + Vite + TypeScript |
| `infra/` | docker-compose for local services |
| `docs/` | Requirements, design, diagrams, schema guide |

## Run locally
Needs Java 21, Node 24 and Docker.

```bash
cp infra/.env.example infra/.env
docker compose -f infra/docker-compose.yml up -d
```

API (port 8080; the `dev` profile seeds a `demo` insurer):
```bash
cd api && ./mvnw spring-boot:run
```

Staff dashboard (port 5173):
```bash
cd dashboard && npm install && npm run dev
```

Client app in a browser (port 8081), or press `a` for the Android emulator:
```bash
cd mobile && npm install && npx expo start --web
```

| Address | What |
|---|---|
| <http://localhost:8080/swagger-ui.html> | API documentation |
| <http://localhost:8080/actuator/health> | Health check |
| `localhost:5434` | Database `ugainsurance`, user `ugainsurance`, password `ugainsurance_dev` (dev only) |

## Tests
```bash
./api/mvnw -f pom.xml verify
```
Needs the database running. GitHub Actions runs the same on every push.

## API conventions
- Every `/v1` request belongs to an insurer: send `X-Insurer: <code>` (dev default: `demo`).
- Errors share one shape: `{ "code": "...", "message": "...", "field": "..." }` (plus RFC 9457 fields).
- POST requests that create claims, applications or payments send an `Idempotency-Key`; a retry
  returns the first response with `Idempotency-Replayed: true`.
