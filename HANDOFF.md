# IncidentIQ: handoff for a new AI-assistant session

Purpose of this file: let a fresh assistant session (any account, no chat history) pick the project up immediately. Read this file first, then `README.md`. It contains no secrets and no real data.

## 1. The project in one paragraph

IncidentIQ is an AI-assisted incident triage platform. Services send alert events with an API key. A Kafka queue buffers them, a consumer stores them idempotently and groups ERROR/CRITICAL events into incidents (one open incident per tenant + service + signature). Engineers (JWT login) browse and resolve incidents. Resolved-incident notes and runbooks are embedded into pgvector; for an incident the system retrieves the closest items, builds a prompt from them, and an LLM returns a suggested cause and fix with numbered citations. Users rate suggestions Helpful/Wrong. Multi-tenant throughout. Planned: Angular dashboard, real embeddings, real LLM.

## 2. About the owner and how to help (important)

- Junior Java/Spring Boot developer building this as a resume project over several months; wants full-stack roles and to learn AI engineering.
- Teaching style that works: explain every concept from scratch with an analogy and a concrete example BEFORE any code; give small pieces she types herself; give exact commands with expected output; keep answers short.
- She runs a Q&A on each topic. Answers are saved in the private `notes/NN-*.md` files (not in Git). Pending: she owes answers to a 14-question Q&A (see section 10).
- She often works in short late sessions and updates a private `Progress.md` at the end of each one.

## 3. Hard constraints (keep in force)

- Synthetic or public data only. No employer or client data anywhere.
- Never paste real secrets, API keys or tokens into chat or code. `.env` and `tools/simulator/simulator.properties` are gitignored; run `git status` before every commit.
- The repo is public. `Context.md`, `Progress.md`, `SPEC.md`, `BUILD_PLAN.md` and `notes/` are gitignored private working files.
- Tenant isolation is the top security rule: the tenant always comes from the JWT (`tenantId` claim) or the API key, never from the request body; every query filters by tenant; other tenants' ids return 404 (not 403).

## 4. Tech stack

Java 21, Spring Boot 4.0.x, Maven, Spring Security 7 (two filter chains: JWT resource server and API-key filter), Spring Data JPA/Hibernate 7 (`ddl-auto=validate`), Flyway, PostgreSQL 16 with pgvector (Docker Compose), Spring for Apache Kafka, JdbcTemplate for vector and jsonb SQL, Jackson 3 (`tools.jackson.*` packages), JUnit 5 and Mockito. Backend port: **8081** (8080 is often occupied locally).

## 5. Repository layout

```
backend/src/main/java/com/incidentiq/backend/
  controller/   REST controllers
  service/      business logic (EventStorageService, IncidentService, IncidentQueryService,
                KnowledgeService, SuggestionService, FeedbackService, SignUpService, ...)
  repository/   JPA repos + JdbcTemplate repos (KnowledgeRepository, SuggestionRepository, FeedbackRepository)
  entity/ dto/ exception/ security/ config/ messaging/ (Kafka producer/consumer, EventMessage)
  grouping/     SignatureUtils (normalize + SHA-256 signature)
  ai/           EmbeddingClient, FakeEmbeddingClient, LlmClient, FakeLlmClient, RunBook, RunBookCatalog, RunbookSeeder
backend/src/main/resources/db/migration/   V1 to V9
tools/simulator/Simulator.java             single-file traffic generator (setup | run | storm)
docker-compose.yml, .env.example
```

## 6. Database (Flyway V1 to V9)

tenants, users, api_keys, events (V3 to V5), incidents (V6: partial unique index `uq_incidents_open` on (tenant_id, service, signature) WHERE status='OPEN'), knowledge_items (V7: `embedding vector(64)`, partial unique index on (tenant_id, source_type, source_id) WHERE source_id IS NOT NULL), suggestions and suggestion_feedback (V8: jsonb `sources`, unique (suggestion_id, user_id), rating CHECK HELPFUL/WRONG), V9 (rating VARCHAR(20)). Never edit an applied migration (checksum mismatch); add a new `V<next>` file.

## 7. API (all under /api/v1)

| Method and path | Auth | Purpose |
|---|---|---|
| POST /auth/signup, /auth/login | none | create tenant + admin (also seeds runbooks), get JWT (30 min) |
| POST /events | API key header `X-API-Key` | ingest event, returns 202, publishes to Kafka |
| POST /api-keys, POST /api-keys/{id}/revoke | JWT | manage keys (key shown once, stored as SHA-256) |
| GET /incidents?status=&page=&size= | JWT | list (size clamped 1 to 100, sorted last_seen desc, id desc) |
| GET /incidents/{id}, /{id}/events | JWT | detail, events of the incident |
| POST /incidents/{id}/resolve | JWT | resolve with note; indexes the note into the knowledge base (same transaction) |
| GET /incidents/{id}/similar?limit= | JWT | nearest knowledge items (resolved incidents + runbooks) |
| POST /incidents/{id}/suggestion?refresh=false | JWT | returns the latest stored suggestion, or generates, stores and returns a new one; `refresh=true` forces a new one |
| POST /suggestions/{id}/feedback | JWT | upsert rating HELPFUL/WRONG + optional comment, returns 204 |
| GET /feedback/summary | JWT | counts and helpful percent for the tenant |

## 8. Key design decisions and gotchas

- **Ingestion:** idempotent producer (`acks=all`); consumer stores with event id as primary key and a unique index on (tenant, service, external id); `existsById` guard for redelivery.
- **Grouping transaction:** `TransactionTemplate` inside a try/catch (so commit-time unique violations are catchable), retry loop MAX_ATTEMPTS=2 for the incident-creation race, `saveAndFlush` for the incident, atomic `recordEvent` UPDATE (count + 1, last_seen forward only).
- **Signature:** lowercase, replace UUIDs/IPs/numbers, collapse spaces, SHA-256. Known weakness: 503 and 504 merge (idea: keep status codes).
- **Incidents:** only ERROR/CRITICAL create incidents; explicit resolve only; a recurrence after resolution opens a new incident.
- **Embeddings:** `FakeEmbeddingClient` = word-hash buckets (64 dims), scaled to length 1 so dot product = cosine; it only matches shared words (hash collisions add noise). Search uses `embedding <=> ?::vector` with the tenant filter always present.
- **Suggestions:** `SuggestionService.suggest` calls `get()` first (404 before any LLM cost), reuses the latest stored suggestion unless `refresh`, builds the prompt (`buildPrompt`, one source per line `[n] content`, newlines flattened), calls `LlmClient.complete`, stores the answer and sources JSON. Prompt format and `FakeLlmClient` parser must agree (a test guards it).
- **Hibernate vs JdbcTemplate:** Hibernate holds writes until flush; JdbcTemplate writes immediately. Use `saveAndFlush` before raw SQL that references a just-saved row (this caused an FK error in signup).
- **Spring wiring:** every implementation needs `@Component`; unit tests built with `new` do not catch a missing one (it only fails at startup).
- **Ops:** JWT expires in 30 minutes (all 401s usually mean an expired token); shell variables exist only in the tab where set; if Postgres refuses connections, run `docker compose up -d`.

## 9. Current state

- **Done and tested:** Phases 1 to 4 (auth, API keys, ingestion, grouping, incident APIs, resolve); Phase 5 (embeddings, knowledge base, runbook seeding at startup and at signup, `/similar`); suggestions with `FakeLlmClient` (store, reuse, refresh); feedback upsert; feedback summary. Unit tests: signature utils, fake embedder, fake LLM, `SuggestionService` prompt and reuse (Mockito), tenant and user services.
- **Possibly uncommitted when this file was written:** FeedbackController, FeedbackSummary, SuggestionServiceReuseTest, feedback repository/service changes. Run `git status` and commit.
- **Not done:** real LLM client, real embeddings, Angular dashboard, unit tests for EventStorageService / IncidentService / KnowledgeService, Testcontainers, rate limiting, CI.

## 10. Next steps, in order

1. **Real LLM client.** The interface already exists, so `SuggestionService` does not change.
   - Add `llm.provider=fake|real` in `application.properties` (default fake), plus `llm.api-key=${LLM_API_KEY:}`, `llm.model`, `llm.max-tokens=600`, `llm.timeout-seconds=20`. Put `@ConditionalOnProperty(name="llm.provider", havingValue="fake", matchIfMissing=true)` on `FakeLlmClient` and `havingValue="real"` on the new `RealLlmClient`. Add `LLM_API_KEY=` to `.env.example`.
   - `RealLlmClient.complete(prompt)`: HTTP POST of the prompt to a hosted LLM API (Anthropic Messages API is the planned provider; check current docs for URL, headers, model names and prices), timeout, cap `max_tokens`, read `stop_reason` (warn or mark the answer if truncated), log token usage, never log the key or full prompts, handle provider errors without crashing.
   - Keep tests on the fake. Rough cost per suggestion is a fraction of a cent on a small model; set a spend limit on the account.
2. Angular dashboard (incident list, detail, suggestion with clickable citations, Helpful/Wrong buttons, quality card from `/feedback/summary`).
3. Real embedding model: needs a new migration changing `vector(64)` and re-embedding stored rows (text is stored, so it is possible).
4. Unit and integration tests, then rate limiting, CI, observability (backlog items below).

**Backlog ideas:** incident severity should rise to the highest seen; keep HTTP status codes in the signature; move knowledge indexing after commit when embeddings become a network call; WARN-burst escalation; auto-resolve from "resolved" alerts; k6 load tests; Prometheus/Grafana; Dockerfiles; key rotation policy; invite flow.

**Pending learner Q&A (14 questions asked, unanswered):** why `saveAndFlush` at signup; the left-join runbook count query; how an LLM generates text; why "use ONLY the sources"; why fake clients exist; why `suggest()` calls `get()` first; why newlines are flattened and the missing-space prompt bug; normal vs `refresh=true`; `TypeReference` and generics; Flyway checksum mismatch; `ON CONFLICT DO UPDATE` and row counts; rows in `suggestions` vs `suggestion_feedback` for 5 raters; why unit tests missed a missing `@Component`; why 404 (not 403) and 400 for validation.

## 11. Run locally

```bash
cp .env.example .env            # edit values; never commit
docker compose up -d
docker exec incidentiq-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --topic raw-events --partitions 3 --replication-factor 1   # once
cd backend && set -a; source ../.env; set +a; mvn spring-boot:run     # port 8081
cd tools/simulator && java Simulator.java setup    # demo tenants + keys (BASE_URL must be http://localhost:8081)
```

Health check: `curl -s localhost:8081/actuator/health`. Tests: `./mvnw test` from `backend/`.
