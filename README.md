# UgaInsurance

A mobile platform that lets clients understand an insurance policy before they sign, then apply,
pay and claim from their phones. Design: [docs/](docs/) (SRS 1.3, SDD 1.3, UML).
Plan: [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md). Writing the tables: [docs/SCHEMA_GUIDE.md](docs/SCHEMA_GUIDE.md).

## Layout
| Folder | What |
|---|---|
| `api/` | Spring Boot 4.2, Java 21, Maven |
| `infra/` | docker-compose for local services |
| `docs/` | Requirements, design, diagrams, schema guide |

## Run locally
Needs Java 21 and Docker.

```bash
cp infra/.env.example infra/.env
docker compose -f infra/docker-compose.yml up -d
cd api && ./mvnw spring-boot:run
```

Health check: <http://localhost:8080/actuator/health>.
Database: `localhost:5434`, database `ugainsurance`, user `ugainsurance`, password `ugainsurance_dev` (dev only).
