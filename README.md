# URL shortener

Turns long URLs into short links, redirects visitors, and reports clicks.
Built with Java 21, Spring Boot 3, Spring Data JPA, Redis and PostgreSQL.

```mermaid
flowchart LR
    Client <--> Gateway[API Gateway]
    Gateway -- "POST, PUT, DELETE" --> Write[Write Service]
    Gateway -- "GET" --> Read[Read Service]
    Write <-- "next numbers" --> Counter[(Redis<br>global counter)]
    Write -- "save" --> DB[(PostgreSQL)]
    Write -- "keep up to date" --> Cache[(Redis<br>cache)]
    Read <--> Cache
    Read <--> DB
```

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
- Codes look random but can be worked out from this source code. Do not rely on them to keep a URL secret.
- Host names with underscores or non-ASCII letters are rejected. Use the `xn--` form for the latter.
- Clicks include bots and link previews, except for `HEAD` requests.
