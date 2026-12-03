# Library Management System

[![CI](https://github.com/fjonna/library-management-system/actions/workflows/ci.yml/badge.svg)](https://github.com/fjonna/library-management-system/actions/workflows/ci.yml)

A full-stack app for tracking the books you own and read. Users manage their own books; admins see every book and every user. A rule-based "Ask the library" agent answers questions about your books in English or Albanian, and the app also generates book recommendations and reading insights. Built with Spring Boot, React, Keycloak and PostgreSQL, deployed with Docker Compose.

Live demo: [fjonna-library.duckdns.org](https://fjonna-library.duckdns.org)

## Requirements coverage

| Requirement | Where it's implemented |
|---|---|
| User (name, email, password) | `users` table / `User` entity: id, username, email, first name, last name. The password is never stored here - it lives only in Keycloak. `UserService.syncFromJwt` mirrors the profile fields from the ID token into `users` on every login, so the local row is a profile mirror, not an account store. |
| Book (title, author, genre, reading status, user id) | `books` table / `Book` entity: `title`, `author`, `genre`, `status` (`TO_READ` / `READING` / `COMPLETED`), `user_id`, plus `price`, `pages`, `isbn`. |
| One-to-many (user to books) | `books.user_id` references `users.id` with `ON DELETE CASCADE` (`V1__create_users_and_books.sql`); `Book.user` is a JPA `@ManyToOne`. |
| Registration / login | Entirely through Keycloak, Authorization Code flow with PKCE: `keycloak.register()` / `keycloak.login()` in `frontend/src/pages/LandingPage.tsx`. The backend only ever sees a signed JWT (`SecurityConfig`), never a password. |
| Listing books, by logged-in user or admin | `GET /api/books` scopes to the caller's own `user_id` (`BookController`). `GET /api/admin/books` (admin only) returns every book with its owner (`AdminController`). |
| Create / edit / delete | `POST`/`PUT`/`DELETE /api/books` for your own books; `PUT`/`DELETE /api/admin/books/{id}` for an admin on any book. |
| Admin dashboard (books + users) | `GET /api/admin/books`, `GET /api/admin/users`, `DELETE /api/admin/users/{id}` (`AdminController`), rendered by `AdminPage.tsx`. |
| Bonus: tests | 311 backend tests as of this writing, unit and Testcontainers integration - `./mvnw test`. |
| Bonus: deployment | Live on an AWS EC2 instance over HTTPS - see "Deployment". |
| Bonus: Docker / Compose | Four services (`db`, `keycloak`, `backend`, `nginx`) across four layered Compose files - see "Architecture" and "Deployment". |
| AI: Query Agent (the three example questions) | `AgentService` / `AgentController`, `POST /api/agent/query`. `GET /api/agent/examples` ships more than three ready-made example questions as clickable chips - 6 for a user, 8 for an admin, picked at random each time - see "AI Query Agent". |
| AI: Recommendations | `RecommendationService` / `RecommendationController`, `GET /api/recommendations`. |
| AI: Insights | `InsightService` / `InsightController`, `GET /api/insights`, `POST /api/insights/summary`. |

## Architecture

```mermaid
flowchart LR
    Browser["Browser"]

    subgraph edge[" "]
        Nginx["nginx<br/>:80 / :443<br/>only public entry"]
    end

    subgraph internal["Docker network: internal"]
        React["React app<br/>(static files)"]
        Backend["Spring Boot<br/>/api/*"]
        Keycloak["Keycloak<br/>/auth/*"]
        Postgres["PostgreSQL<br/>library_db + keycloak_db"]
    end

    Browser -->|HTTPS| Nginx
    Nginx --> React
    Nginx -->|/api/*| Backend
    Nginx -->|/auth/*| Keycloak
    Backend --> Postgres
    Keycloak --> Postgres
```

- **nginx**: the only service reachable from the internet. Terminates TLS (in production), serves the built React files, and reverse-proxies `/api/` to the backend and `/auth/` to Keycloak. Because the UI, the API and the login pages all sit under one domain, the browser never makes a cross-origin request.
- **React**: a Vite single-page app. `npm run build` produces static files, built inside the nginx image (`nginx/Dockerfile`) and served directly by nginx.
- **Spring Boot**: the REST API. Holds the business logic (books, admin, the query agent, recommendations, insights) and talks to PostgreSQL. It validates the bearer JWT against Keycloak's public keys on every request; it never receives a password.
- **Keycloak**: handles registration, login, sessions, tokens and roles (`USER`, `ADMIN`). Used instead of hand-rolled auth because password storage, session handling and brute-force protection are easy to get wrong and Keycloak already implements them.
- **PostgreSQL**: one instance, two databases (`library_db`, `keycloak_db`, see "Database"). Flyway owns the `library_db` schema with versioned migrations; Hibernate's `ddl-auto` is `validate`, so the application itself can never change the schema it runs against.

## Database

```mermaid
erDiagram
    USERS {
        uuid id PK
        string username
        string email
        string first_name
        string last_name
        datetime created_at
    }
    BOOKS {
        bigint id PK
        uuid user_id FK
        string title
        string author
        string genre
        string status
        decimal price
        int pages
        string isbn
        datetime created_at
        datetime updated_at
    }
    USERS ||--o{ BOOKS : owns
```

`users.id` is not generated by the app: it is the Keycloak subject (`sub`) claim from the token, written on first login (`UserService.syncFromJwt`). `books.user_id` is a foreign key to `users.id` with `ON DELETE CASCADE`.

### Columns (`V1__create_users_and_books.sql`)

**users**

| Column | Type | Constraints |
|---|---|---|
| id | UUID | PRIMARY KEY |
| username | VARCHAR(100) | NOT NULL |
| email | VARCHAR(255) | |
| first_name | VARCHAR(100) | |
| last_name | VARCHAR(100) | |
| created_at | TIMESTAMP | NOT NULL, DEFAULT now() |

**books**

| Column | Type | Constraints |
|---|---|---|
| id | BIGSERIAL | PRIMARY KEY |
| user_id | UUID | NOT NULL, REFERENCES users(id) ON DELETE CASCADE |
| title | VARCHAR(255) | NOT NULL |
| author | VARCHAR(255) | NOT NULL |
| genre | VARCHAR(100) | |
| status | VARCHAR(20) | NOT NULL, DEFAULT 'TO_READ', CHECK (status IN ('TO_READ', 'READING', 'COMPLETED')) |
| price | NUMERIC(10,2) | |
| pages | INTEGER | |
| isbn | VARCHAR(20) | |
| created_at | TIMESTAMP | NOT NULL, DEFAULT now() |
| updated_at | TIMESTAMP | NOT NULL, DEFAULT now() |

### Indexes (`V2__add_indexes.sql`)

| Index | Why |
|---|---|
| `idx_books_user_id` | Every per-user listing filters on `user_id` alone. |
| `idx_books_user_id_genre` | Agent and recommendation queries filter `user_id` + `genre` together. |
| `idx_books_user_id_status` | Filtering a user's books by reading status (e.g. "books I'm reading"). |
| `idx_books_user_id_created_at` | The default "newest first" ordering of a user's books. |
| `idx_books_genre_lower`, `idx_books_author_lower`, `idx_books_title_lower` | The agent and recommendation queries always match on `lower(genre)` / `lower(author)` / `lower(title)` for case-insensitive lookups; a plain-column index can't serve those. |
| `idx_books_title_author_lower` | Recommendations match the same book across different owners by `lower(title)` + `lower(author)` together (the "similar readers" join and de-duplication). |

### Migrations

Schema changes are versioned Flyway migrations under `backend/src/main/resources/db/migration` (currently `V1` and `V2`). Flyway runs automatically on backend startup, applies any migration not yet recorded, and tracks what has been applied in a `flyway_schema_history` table. Hibernate's `ddl-auto` is `validate`, so the application never generates or alters schema on its own.

### Two databases, one Postgres instance

`db/init-databases.sh` runs once, the first time the Postgres container starts, and creates two databases with their own roles: `library_db` (owner `library`) for the application, and `keycloak_db` (owner `keycloak`) for Keycloak. Passwords and roles are stored only in Keycloak and in the Postgres roles themselves - never as data inside `library_db`.

### Deleting a user

`DELETE /api/admin/users/{id}` (`AdminController`) deletes in order: first the Keycloak login account, through the Keycloak Admin REST API, then the local `users` row. If the Keycloak call fails, nothing local is touched - the request fails with a 502 and the account stays intact in both places. Deleting the local row cascades to that user's books through the `ON DELETE CASCADE` foreign key.

### Demo data

`scripts/seed-demo-data.sql` inserts fake users and books so the agent, insights, recommendations and the admin page have something to show (see "Demo data" below for the exact command). These users have no Keycloak account and cannot log in - they only exist as rows in the local `users` table.

## AI Query Agent

Rule-based, not an LLM: predictable answers, nothing leaves the server, no API cost, and every behavior is unit-tested.

**Pipeline** (`backend/src/main/java/com/fjonna/library/agent`):

1. **Normalizer** - lowercases the question and folds Albanian diacritics (`ë`→`e`, `ç`→`c`), so `nën` and `nen` match the same way.
2. **Vocabulary** - English and Albanian keyword lists for intents, fields and statuses. Matching skips filler words, accepts stem/prefix matches ("author"/"authors", "rekomando"/"rekomand"), and tolerates small typos through a length-scaled edit-distance check (`EditDistance`).
3. **SpecParser** / **QueryParser** - turn the normalized question into a `QuerySpec` (aggregate, field, filters, grouping, order, limit) and map recognizable shapes onto a fixed `Intent`.
4. **SqlBuilder** - turns a `QuerySpec` into one parameterized SQL statement. Column and table expressions only ever come from a fixed whitelist (the `Field` / `GroupBy` enums); every value the user typed (genre, author, title, price/page thresholds) is bound as a named parameter, never concatenated into the SQL string.
5. **AgentRepository** - runs the statement with Spring's `JdbcClient`.
6. **SummaryFormatter** - turns the result into a short sentence (English or Albanian) plus a table.

A recommendation request ("recommend me a book", "çfarë të lexoj") is recognized as its own intent and answered by calling `RecommendationService` for the asking user directly, bypassing the SQL pipeline.

**Scoping and edge cases**

- A regular user's query is always filtered to their own `user_id`, in SQL - not just hidden in the UI.
- An admin asking a personal question ("how many books do I have") is also scoped to just their own books; an admin asking a cross-user question ("who owns the most books?") gets the whole library, and a regular user asking the same question gets a polite "not available" instead of an error or a guess.
- Ties are named, not dropped: "Frank Herbert and George Orwell are tied with 3 books each" rather than arbitrarily picking one winner.
- If nothing matches, the agent offers a "did you mean: X or Y?" when a question is close to two known examples, or a few example questions otherwise - it never auto-executes an unverified guess.

**Supported intents**

| Intent | English example | Albanian example |
|---|---|---|
| `LIST_BOOKS` | Show books I am currently reading | Trego librat që jam duke lexuar |
| `COUNT_BOOKS` | How many books have I completed? | Sa libra kam? |
| `TOP_EXPENSIVE` | Show the five most expensive books | Cilat janë librat më të shtrenjtë? |
| `CHEAPEST` | Show my cheapest 3 books | Cilat janë librat më të lirë? |
| `LONGEST` | Show my longest books | Cili është libri më i gjatë? |
| `RECENT_BOOKS` | Show my most recent books | Librat më të fundit |
| `BOOKS_UNDER_PRICE` | Show books under $20 | Libra nën 15 euro |
| `SEARCH_TITLE` | Find the book titled Dune | Kërko librin me titullin Dune |
| `GENRE_BREAKDOWN` | How many books per genre? | Sa libra kam sipas gjinisë? |
| `TOTAL_VALUE` | What is the total value of my books? | Sa kam shpenzuar për librat? |
| `AVERAGE_PRICE` | What is the average price of my books? | Sa është çmimi mesatar i librave? |
| `TOP_AUTHOR` | Which author has the most books? | Cili autor ka më shumë libra? |
| `MOST_POPULAR_BOOK` | Which is the most popular book? | Cili është libri më popullor? |
| `RECOMMEND` | Recommend me a book | Çfarë të lexoj tani? |
| `MOST_BOOKS_OWNER` (admin only) | Who owns the most books? | Kush ka më shumë libra? |

Why rules instead of an LLM: cost (no API calls per question), determinism (the same question always gets the same answer), privacy (book data never leaves the server), and testability (every intent and edge case has a unit test). The trade-off is a fixed set of supported questions.

**Recommendations** and **Insights** are separate features, reachable from the agent for recommendation requests and otherwise through their own pages. Recommendations (`RecommendationService`) score books by shared genre/author with what you already own and by what similar readers (people who share at least 2 books with you) also have, falling back to the most-owned books library-wide if you have none yet. Insights (`InsightService`) turn SQL aggregates (totals, status breakdown, average price/pages, top genre) into readable sentences, with a "Summarize my reading habits" endpoint that builds a short paragraph from the same numbers.

## API

All endpoints except `/actuator/health` need a Keycloak token.

| Method | Path | Role | What it does |
|---|---|---|---|
| GET | `/actuator/health` | Public | Health check |
| GET | `/api/me` | USER, ADMIN | Current user (id, username, roles) |
| GET, POST | `/api/books` | USER, ADMIN | List or create your books |
| PUT, DELETE | `/api/books/{id}` | USER, ADMIN | Update or delete one of your own books |
| GET | `/api/recommendations` | USER, ADMIN | Recommendations |
| GET | `/api/insights` | USER, ADMIN | Reading insights |
| POST | `/api/insights/summary` | USER, ADMIN | Written reading summary |
| POST | `/api/agent/query` | USER, ADMIN | Ask the query agent |
| GET | `/api/agent/examples` | USER, ADMIN | Example questions for your role |
| GET | `/api/admin/books` | ADMIN | Every book, with its owner |
| PUT, DELETE | `/api/admin/books/{id}` | ADMIN | Update or delete any book |
| GET | `/api/admin/users` | ADMIN | Every user |
| DELETE | `/api/admin/users/{id}` | ADMIN | Permanently delete a user: Keycloak login account, profile and books (not yourself) |
| GET | `/api/admin/insights/{userId}` | ADMIN | Insights for any user |
| POST | `/api/admin/insights/{userId}/summary` | ADMIN | Summary for any user |

## Security

- **Roles in the JWT**: Keycloak puts `USER`/`ADMIN` in the token's `realm_access.roles` claim; `SecurityConfig` maps that to Spring Security authorities (`ROLE_USER`, `ROLE_ADMIN`) and requires `ROLE_ADMIN` for every `/api/admin/**` endpoint. New accounts only ever get `USER`; admin is assigned by hand in the Keycloak console.
- **SQL whitelist + parameters**: the query agent only ever builds SQL from a fixed set of whitelisted column/table expressions (`SqlBuilder`); every value coming from user text is bound as a named parameter, never concatenated into the SQL string.
- **Rate limit**: `POST /api/agent/query` is limited to 30 requests per user per minute (token-bucket, `AgentQueryRateLimitInterceptor`); going over returns `429` with a `Retry-After` header.
- **nginx security headers**: in production, every response carries `Strict-Transport-Security`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN` and `Referrer-Policy: strict-origin-when-cross-origin` (`nginx/nginx.prod.conf.template`).
- **Keycloak brute-force protection**: enabled on the realm (`bruteForceProtected: true`, `MULTIPLE` strategy), with an increasing wait after repeated failed logins.
- **Permanent user deletion**: deleting a user removes their Keycloak login account first, so they can never log in again, then their local profile and books - see "Deleting a user" above.

## Deployment

The live site runs on a single AWS EC2 instance (`t3.small`, 2 GB RAM), using the same Docker Compose files as local plus a production overlay.

**Compose files, layered:**

| File | Adds |
|---|---|
| `docker-compose.yml` | Postgres and Keycloak, on an internal Docker network |
| `docker-compose.app.yml` | The backend and nginx (with the built React app inside) |
| `docker-compose.prod.yml` | Production overrides: Keycloak in production mode (`start`, not `start-dev`), only ports 80/443 published |
| `docker-compose.override.yml` | Local-only: publishes Postgres/Keycloak on `127.0.0.1` for development; not used on the server |

**HTTPS**: `scripts/get-cert.sh <domain> <email>` requests a Let's Encrypt certificate with certbot in standalone mode, stored under `certbot/conf` (gitignored). nginx's production config (`nginx/nginx.prod.conf.template`) terminates TLS with that certificate and redirects plain HTTP to HTTPS.

**Deploying** is one script, run on the server:

```bash
git pull
bash scripts/deploy.sh <domain>
```

`scripts/deploy.sh`:
1. Writes `DOMAIN` and `PUBLIC_URL` into `.env` (the backend uses the public URL as the expected token issuer).
2. Generates `nginx/nginx.prod.conf` for that domain from the template.
3. Generates a production Keycloak realm from the dev realm export, with test users removed.
4. Builds the backend image, then the nginx image, one at a time (the server's 2 GB of RAM is tight for building both at once alongside Postgres/Keycloak/the JVM).
5. Runs `docker compose ... up -d` with the three compose files above.

Secrets live only in `.env` on the server and are never committed; only `.env.example` (placeholder values) is in the repo.

### Manual production settings

A few things are set by hand in the Keycloak admin console on the live `library` realm instead of the realm export, because realm import only creates a realm (it never updates one that already exists), and local dev has no mail server to test against:

- **Verify email**: Realm settings -> Login -> Verify email = ON.
- **SMTP**: Realm settings -> Email (host, credentials). Not stored in the repo.

## Testing and CI

```bash
cd backend && ./mvnw test
```

311 backend tests as of this writing, all passing: unit tests for the agent's parsing/formatting logic and for isolated services (Mockito), plus integration tests that run real queries against PostgreSQL through Testcontainers (Docker needs to be running). GitHub Actions (`.github/workflows/ci.yml`) runs the backend test suite and a frontend production build (`npm run build`) on every push and pull request to `main`.

## Running locally

Requires Docker.

```bash
cp .env.example .env     # then fill in the passwords
docker compose -f docker-compose.yml -f docker-compose.app.yml up -d --build
```

- App: http://localhost
- Keycloak admin console: http://localhost:8081/auth (local only)

| Variable | What it's for |
|---|---|
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | Postgres superuser |
| `KEYCLOAK_DB_PASSWORD` | Keycloak's database role |
| `LIBRARY_DB_PASSWORD` | The backend's database role |
| `KEYCLOAK_VERSION` | Keycloak image tag |
| `KEYCLOAK_ADMIN`, `KEYCLOAK_ADMIN_PASSWORD` | Keycloak admin console login |
| `KEYCLOAK_ADMIN_CLIENT_SECRET` | Secret for the `library-backend` service account the backend uses to delete Keycloak accounts (fixed dev value already set in `docker-compose.override.yml`) |

**Making someone an admin**: create an account in the app, then in the Keycloak console go to realm `library` -> Users -> the user -> Role mapping -> assign the realm role `ADMIN`.

**Stop it**: `docker compose -f docker-compose.yml -f docker-compose.app.yml down` (add `-v` to also wipe the database).

### Dev mode

Faster for working on the code without rebuilding images:

```bash
docker compose up -d db keycloak          # Postgres + Keycloak
cd backend && ./mvnw spring-boot:run      # API on :8080
cd frontend && npm install && npm run dev # UI on :5173, proxies /api to :8080
```

## Demo data

`scripts/seed-demo-data.sql` inserts 12 fake users (`@example.com` emails) with a realistic, varied spread of books, so the agent, insights, recommendations and the admin page have something to show. These users have no Keycloak account and cannot log in - they only exist as rows in this app's own `users` table, the same way a real user's row is created by `/api/me` on first login, just inserted directly instead of through a login. Safe to run more than once.

```bash
docker compose exec -T db psql -U library -d library_db < scripts/seed-demo-data.sql
```

Remove it again the same way with `scripts/remove-demo-data.sql` (books go with it via `ON DELETE CASCADE`).

## Limitations and roadmap

- No frontend tests yet - CI only checks that the frontend builds.
- The query agent only understands questions its rules recognize. An optional LLM fallback could handle the rest: off by default, and scoped to produce a validated `QuerySpec` for the existing `SqlBuilder` to run - never raw SQL - so it could slot in where `UNKNOWN` is returned today without changing how matched questions work or introducing an injection risk.
- No date-range filters (e.g. "books added this year") - only genre, author, status, title, price and page-count filters are supported.
- Certificate renewal is manual: `scripts/get-cert.sh` has to be re-run before the 90-day Let's Encrypt certificate expires.

## Project layout

```
backend/      Spring Boot API (agent, book, user, insight, recommendation, security, ratelimit, keycloakadmin)
frontend/     React + TypeScript app (pages, components, Keycloak client)
nginx/        Reverse proxy config and Dockerfile
keycloak/     Realm export and custom login theme
db/           Postgres bootstrap: creates library_db and keycloak_db (db/init-databases.sh)
scripts/      Deploy, certificate and demo-data scripts
docker-compose*.yml   Base, app, production and local override stacks
```

---

Built by [Fjona Hasani](https://github.com/fjonna)
