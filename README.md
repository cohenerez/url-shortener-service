# URL shortener

Turns long URLs into short links, redirects visitors, and reports clicks.
Built with Java 21, Spring Boot 3, Spring Data JPA, Redis, PostgreSQL and React.

![The gateway serves the React site under /app. It sends changes to the write service and reads to the read service. Both use Redis and PostgreSQL.](docs/architecture.svg)

| Module | Port | Purpose |
| --- | --- | --- |
| `api-gateway` | 8090 | The only public entry point. Sends each request to the right service. |
| `write-service` | 8092 | Creates, changes and deletes links, and handles sign-up, login and accounts. Creates the database tables and deletes expired links. |
| `read-service` | 8094 | Redirects visitors, counts clicks, and shows owners their links and statistics. |
| `frontend` | 8096 | The React site: login, creating links and QR codes, statistics, and the account page. |
| `common` | | Code both services share: the cache format, API key check, error format and database schema. |

The services run and scale independently. If one is down, the other keeps working.

## Run it

You need Docker. Run these commands from this folder. To run everything in containers:

```sh
docker compose --profile app up --build
```

Then open http://localhost:8090 and create an account.

To work on the site, keep that running and start the development server, which needs Node.js 22 or later.
It shows changes at once at http://localhost:5173/app/.

```sh
cd frontend
npm install
npm run dev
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

The API is at http://localhost:8090. The site is not part of this; use the development server above. Run the tests with `mvn -T 3 test`; they start their own databases.

## API

Everything under `/api/v1/urls` and `/api/v1/account` needs a login, and shows only your own data. Scripts
send an `X-API-Key` header. The site uses a session cookie, which it gets by signing up or logging in.
These are separate kinds of users: API users have no password, and site users have no API key.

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
| `GET /api/v1/account` | read | Your name and email |
| `PUT /api/v1/account` | write | Change `name` and `email`. A new email also needs `currentPassword`. |
| `POST /api/v1/auth/signup` | write | Create a site account from `name`, `email` and `password`, and log in. Email already in use: 409. |
| `POST /api/v1/auth/login` | write | Log in with `email` and `password` |
| `POST /api/v1/auth/logout` | write | End the session |
| `POST /api/v1/users` | write | Register and get an API key |
| `POST /api/v1/urls` | write | Create a short URL. Alias already in use: 409. |
| `PUT /api/v1/urls/{code}` | write | Replace `longUrl` and `expiresAt`. Leaving out `expiresAt` removes the expiration. |
| `DELETE /api/v1/urls/{code}` | write | Delete |

Aliases have 3 to 32 letters, digits, `-` or `_`, and cannot start with `0`.
Errors use the standard `application/problem+json` format. If a service is down, the gateway answers 503.
Too many requests: 429, with the seconds to wait in the `Retry-After` header.

## The code

Each Java module is divided into layers, all under the package `com.erez.shortener`. A request enters at a
controller, and only repositories talk to PostgreSQL.

| Package | What belongs there | Examples |
| --- | --- | --- |
| `controller` | HTTP requests and responses | `UrlWriteController`, `RedirectController` |
| `service` | Business rules | `UrlWriteService`, `CounterService`, `ClickRecorder` |
| `repository` | Database access with Spring Data JPA | `UrlWriteRepository`, `ClickStatsRepository` |
| `model` | JPA entities and other core types | `ShortUrl`, `User`, `ClickStats`, `RedirectTarget` |
| `dto` | Data shown to API clients | `UrlResponse`, `DayClicks` |
| `cache` | The Redis cache of redirect targets | `RedirectCache` |
| `security` | API keys and sessions | `CurrentUserResolver`, `SecretTokens` |
| `scheduler` | Jobs that run on a timer | `ExpiredUrlCleanup`, `ExpiredSessionCleanup` |
| `exception` | Errors and how they are answered | `ApiException`, `ApiExceptionHandler` |
| `config` | Settings and Spring setup | `ShortenerProperties`, `JpaConfig` |

A module has only the packages it needs. Read requests have little logic, so their controllers call the
repositories directly. The gateway has no controllers: its routes are in its `application.yml`.

The site is in `frontend/src`: `main.tsx` lists the pages, `api.ts` has every call to the API,
`session.tsx` knows who is logged in, and `pages` has one file per page.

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

### Login

A controller method that has a `User` parameter requires a login. `CurrentUserResolver` finds the user by
the `X-API-Key` header or the `session` cookie, or answers 401. The database stores only hashes of keys,
session tokens and passwords (BCrypt).

A session lasts 30 days. Page scripts cannot read its cookie, and browsers do not send it with requests
from other sites. The site and the API share one address, so no CORS settings are needed.

### Database

| Table | Entity | Contents |
| --- | --- | --- |
| `users` | `User` | Name, and either an API key hash or an email and password hash |
| `sessions` | `LoginSession` | Who is logged in on the site, and until when |
| `urls` | `ShortUrl` | Code, long URL, owner, expiration, and version |
| `click_stats` | `ClickStats` | Clicks per link, day and referrer |

Flyway creates the tables from `common/src/main/resources/db/migration`; Hibernate never changes them. To
change a table, add a new file such as `V4__add_something.sql` and update the entity. Do not edit a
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

**Simultaneous changes.** Two changes to the same link can reach Redis in the wrong order. To keep the
older one from winning, every link has a version number that grows with each change. Cached entries
include it, and a small Redis script refuses to replace an entry with an older one. Deleting a link leaves
a marker in the cache for an hour, so that a late change cannot bring the link back.

**Clicks.** Each `read-service` instance counts in memory and saves the totals every 5 seconds, so
visitors never wait for analytics. If an instance crashes, up to 5 seconds of its clicks are lost. Only
the referrer's host name is stored, and nothing about the visitor.

**Rate limits.** The gateway counts the requests of each client address in Redis, so all gateway instances
share the counts. An allowance refills steadily, and unused requests are kept for up to a minute.

| Requests | Per minute | Setting |
| --- | --- | --- |
| Login, sign-up, registering, and changing the account | 10 | `LOGINS_PER_MINUTE` |
| Other changes | 120 | `WRITES_PER_MINUTE` |
| Reads and redirects | 1,200 | `READS_PER_MINUTE` |

The files of the site are not limited. If Redis is down or takes longer than 50 ms, requests are let
through, so that links keep working.

**Expiration.** Expired links answer 410 for 30 days. An hourly job then deletes them along with their
statistics, and the alias can be used again.

## Running in production

- **`BASE_URL`** must be the public address, for example `https://sho.rt`. Set it for both services. With
  `https`, the login cookie is sent only over HTTPS.
- **Database and Redis** are set for both services with `DB_URL`, `DB_USER`, `DB_PASSWORD`, `REDIS_HOST`
  and `REDIS_PORT`. The passwords in `docker-compose.yml` are for local use only.
- **The gateway** finds the services through `WRITE_SERVICE_URL`, `READ_SERVICE_URL` and
  `FRONTEND_URL`. To run several
  instances of a service, point its address at a load balancer.
- **Redis** should use the `volatile-lru` eviction policy and `appendonly yes`, as in
  `docker-compose.yml`, so that the counter is neither evicted nor lost.
- **Health checks** should use `/actuator/health/readiness` on ports 8091 (gateway), 8093 (write) and 8095
  (read). The plain `/actuator/health` reports DOWN when Redis is down, although the services still
  work. Metrics are at `/actuator/prometheus` on the same ports.
- **Make only port 8090 public.** The gateway limits requests there. Refused requests are counted in the
  `shortener_requests_limited_total` metric.
- **`TRUSTED_PROXIES`** must be the number of proxies or load balancers in front of the gateway. If it is too
  low, all visitors share one allowance. If it is too high, clients can avoid the limits by forging the
  `X-Forwarded-For` header.
- **When updating**, deploy `write-service` first, because it applies database changes.
- **After restoring PostgreSQL from a backup**, delete the `shortener:url:*` keys from Redis. They can be newer
  than the backup, and changes to those links would then be ignored for up to an hour.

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
- If Redis or `write-service` fails at the moment a link is created, changed or deleted, visitors can get the
  old answer for up to an hour.
- If the hourly cleanup fails between deleting links and deleting their statistics, those statistics stay
  in the database. They are never shown.
- Codes look random but can be worked out from this source code. Do not rely on them to keep a URL secret.
- Host names with underscores or non-ASCII letters are rejected. Use the `xn--` form for the latter.
- While Redis is down, there are no rate limits, so password guessing is not slowed down either.
- Rate limits are per address. They do not stop someone who guesses passwords from many addresses, and people
  behind one shared address share an allowance.
- Emails are not verified, and a forgotten password cannot be reset: the system does not send email.
- Clicks include bots and link previews, except for `HEAD` requests.
