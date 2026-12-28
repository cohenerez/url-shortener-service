# URL shortener

Turns long URLs into short links, redirects visitors, and reports clicks.
Built with Java 21, Spring Boot 3, Spring Data JPA, Redis and PostgreSQL.

![The gateway sends changes to the write service and reads to the read service. Both use Redis and PostgreSQL.](docs/architecture.svg)

| Module | Port | Purpose |
| --- | --- | --- |
| `api-gateway` | 8090 | The only public entry point. Sends each request to the right service. |
| `write-service` | 8092 | Creates, changes and deletes links, and registers users. Creates the database tables and deletes expired links. |
| `read-service` | 8094 | Redirects visitors, counts clicks, and shows owners their links and statistics. |
| `common` | | Code both services share: the cache format, API key check, error format and database schema. |

The services run and scale independently. If one is down, the other keeps working.

## Run it

You need Docker. Run these commands from this folder. To run everything in containers:

```sh
docker compose --profile app up --build
```

To run the applications from source instead (needs Java 21 and Maven), start each one in its own
terminal. Start `write-service` first, because it creates the tables.

```sh
docker compose up -d
mvn package -DskipTests
java -jar write-service/target/write-service.jar
java -jar read-service/target/read-service.jar
java -jar api-gateway/target/api-gateway.jar
```

The API is at http://localhost:8090. Run the tests with `mvn -T 3 test`; they start their own databases.

## API

Everything under `/api/v1/urls` needs an `X-API-Key` header, and shows only your own links.

```sh
# Register. The key is shown only once.
curl -X POST localhost:8090/api/v1/users -H 'Content-Type: application/json' -d '{"name": "Erez"}'

# Shorten. customAlias and expiresAt are optional.
curl -X POST localhost:8090/api/v1/urls -H "X-API-Key: $KEY" -H 'Content-Type: application/json' \
  -d '{"longUrl": "https://example.com/a/long/path", "customAlias": "my-link", "expiresAt": "2030-01-01T00:00:00Z"}'
```

| Request | Service | Purpose |
| --- | --- | --- |
| `GET /{code}` | read | Redirect (302). Unknown: 404. Expired: 410. No key needed. |
| `GET /api/v1/urls?limit=50&before=` | read | List, newest first. Pass `nextBefore` as `before` for the next page. |
| `GET /api/v1/urls/{code}` | read | Show one |
| `GET /api/v1/urls/{code}/analytics?from=&to=` | read | Clicks per day (UTC) and top referrers. Default: the last 30 days. |
| `POST /api/v1/users` | write | Register and get an API key |
| `POST /api/v1/urls` | write | Create a short URL. Alias already in use: 409. |
| `PUT /api/v1/urls/{code}` | write | Replace `longUrl` and `expiresAt`. Leaving out `expiresAt` removes the expiration. |
| `DELETE /api/v1/urls/{code}` | write | Delete |

Aliases have 3 to 32 letters, digits, `-` or `_`, and cannot start with `0`.
Errors use the standard `application/problem+json` format. If a service is down, the gateway answers 503.

## The code

Each module is divided into layers, all under the package `com.erez.shortener`. A request enters at a
controller, and only repositories talk to PostgreSQL.

| Package | What belongs there | Examples |
| --- | --- | --- |
| `controller` | HTTP requests and responses | `UrlWriteController`, `RedirectController` |
| `service` | Business rules | `UrlWriteService`, `CounterService`, `ClickRecorder` |
| `repository` | Database access with Spring Data JPA | `UrlWriteRepository`, `ClickStatsRepository` |
| `model` | JPA entities and other core types | `ShortUrl`, `User`, `ClickStats`, `RedirectTarget` |
| `dto` | Data shown to API clients | `UrlResponse`, `DayClicks` |
| `cache` | The Redis cache of redirect targets | `RedirectCache` |
| `security` | API keys | `CurrentUserResolver`, `ApiKeys` |
| `scheduler` | Jobs that run on a timer | `ExpiredUrlCleanup`, `RedisCheck` |
| `exception` | Errors and how they are answered | `ApiException`, `ApiExceptionHandler` |
| `config` | Settings and Spring setup | `ShortenerProperties`, `JpaConfig` |

A module has only the packages it needs. Read requests have little logic, so their controllers call the
repositories directly. The gateway has no controllers: its routes are in its `application.yml`.

### Creating a link

```mermaid
sequenceDiagram
    participant C as UrlWriteController
    participant S as UrlWriteService
    participant N as CounterService
    participant R as UrlWriteRepository
    participant K as RedirectCache
    C->>S: create
    S->>S: check the URL (LongUrlValidator)
    S->>N: next number (skipped for an alias)
    S->>S: number to code (ShortCodes)
    S->>R: insert
    S->>K: put
    S-->>C: ShortUrl
```

### Visiting a link

```mermaid
sequenceDiagram
    participant C as RedirectController
    participant K as RedirectCache
    participant R as UrlReadRepository
    participant A as ClickRecorder
    C->>K: get
    opt not cached, or Redis is down
        K->>R: findByCode
    end
    C->>A: record the click in memory
    C-->>C: answer 302
    Note over A: every 5 seconds, saves the totals<br>through ClickStatsRepository
```

### API keys

A controller method that has a `User` parameter requires a valid `X-API-Key` header.
`CurrentUserResolver` looks up the user, or answers 401. The database stores only a hash of each key.

### Database

| Table | Entity | Contents |
| --- | --- | --- |
| `users` | `User` | Name and API key hash |
| `urls` | `ShortUrl` | Code, long URL, owner, and expiration |
| `click_stats` | `ClickStats` | Clicks per link, day and referrer |

Flyway creates the tables from `common/src/main/resources/db/migration`; Hibernate never changes them. To
change a table, add a new file such as `V2__add_something.sql` and update the entity. Do not edit a
migration that has already run.

Saving clicks is the one native SQL query. It inserts a row or adds to it in a single step, which JPA
cannot do, and which keeps the totals right when several instances save at once.

### Settings and tests

Settings are in each service's `application.yml`. Those that both services share are in
`common/src/main/resources/common.yml`.

Most tests start the real service with temporary PostgreSQL and Redis containers, so Docker must be
running. `IntegrationTest` in each service has the shared setup.

## How it works

**Unique codes.** An atomic Redis counter gives every URL its own number. Each `write-service` instance
reserves 1,000 numbers at a time, so creating a URL rarely needs Redis. The number is scrambled
one-to-one and written in base62, giving seven characters that always start with `0`. Aliases cannot
start with `0`, so the two never collide. A unique index in PostgreSQL is the final guarantee: if Redis
ever loses its counter, the service notices and moves the counter past the highest number in the
database.

**Redirects.** `read-service` takes the target from the cache, or from PostgreSQL if it is not cached. If
Redis is down, redirects keep working from PostgreSQL. The answer is a 302 that browsers do not store,
so every visit is counted. `write-service` updates the cache whenever a link changes, so edits and
deletes apply at once.

**Clicks.** Each `read-service` instance counts in memory and saves the totals every 5 seconds, so
visitors never wait for analytics. If an instance crashes, up to 5 seconds of its clicks are lost. Only
the referrer's host name is stored, and nothing about the visitor.

**Expiration.** Expired links answer 410 for 30 days. An hourly job then deletes them along with their
statistics, and the alias can be used again.

## Running in production

- **`BASE_URL`** must be the public address, for example `https://sho.rt`. Set it for both services.
- **Database and Redis** are set for both services with `DB_URL`, `DB_USER`, `DB_PASSWORD`, `REDIS_HOST`
  and `REDIS_PORT`. The passwords in `docker-compose.yml` are for local use only.
- **The gateway** finds the services through `WRITE_SERVICE_URL` and `READ_SERVICE_URL`. To run several
  instances of a service, point its address at a load balancer.
- **Redis** should use the `volatile-lru` eviction policy and `appendonly yes`, as in
  `docker-compose.yml`, so that the counter is neither evicted nor lost.
- **Health checks** should use `/actuator/health/readiness` on ports 8091 (gateway), 8093 (write) and 8095
  (read). The plain `/actuator/health` reports DOWN when Redis is down, although the services still
  work. Metrics are at `/actuator/prometheus` on the same ports.
- **Make only port 8090 public**, and add rate limiting there. There is none yet, and anyone can register.
- **When updating**, deploy `write-service` first, because it applies database changes.

### Scale

The target is 1 billion URLs and 100 million daily users.

- **Codes:** there is room for 56.8 billion.
- **Traffic:** at 5 redirects per user per day, that is about 5,800 per second on average, nearly all of
  it for `read-service`. No service keeps shared state, so add instances of whichever is busy. Ramp up
  traffic to new instances gradually, because Java is slow in its first seconds under load.
- **Storage:** about 300 bytes per URL including indexes, measured with 1 million rows, so roughly 300 GB.
- **Availability:** 99.99% depends on the deployment: several instances of each application across zones,
  Redis with a replica and automatic failover, and PostgreSQL with a standby.
- **CDN:** redirects are marked `no-store`, so a CDN will not cache them. Caching them at the edge would
  be faster for distant visitors, but edits would be delayed, and clicks would have to come from CDN logs.

## Known limits

- Generated codes need Redis. While it is down, each `write-service` instance uses up the numbers it has
  already reserved and then answers 503. Redirects, aliases and edits keep working.
- If Redis fails at the moment a link is changed or deleted, the old target can stay cached for up to an hour.
- If two changes to the same link overlap, the cache can keep the wrong one. For example, a deleted link can
  keep redirecting for up to an hour.
- If the hourly cleanup fails between deleting links and deleting their statistics, those statistics stay
  in the database. They are never shown.
- Codes look random but can be worked out from this source code. Do not rely on them to keep a URL secret.
- Host names with underscores or non-ASCII letters are rejected. Use the `xn--` form for the latter.
- Clicks include bots and link previews, except for `HEAD` requests.
