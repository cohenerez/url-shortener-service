# URL shortener

Turns long URLs into short links, redirects visitors, reports clicks, and stops harmful links.
Built with Java 21, Spring Boot 3, Spring Data JPA, Redis, PostgreSQL and React.

![The gateway serves the React site under /app. It sends changes to the write service and reads to the read service. Both use Redis and PostgreSQL. The write service can check websites with Google Safe Browsing.](docs/architecture.svg)

| Module | Port | Purpose |
| --- | --- | --- |
| `api-gateway` | 8090 | The only public entry point. Sends each request to the right service. |
| `write-service` | 8092 | Creates, changes and deletes links. Handles sign-up, login, accounts, reports and suspensions. Creates the database tables and deletes expired links. |
| `read-service` | 8094 | Redirects visitors, counts clicks, and shows owners their links and statistics. Shows administrators the reports. |
| `frontend` | 8096 | The React site: login, creating links and QR codes, statistics, the account page, and pages to report and check links. |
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
| `GET /{code}` | read | Redirect (302). Unknown: 404. Expired: 410. Suspended or blocked: 403. No key needed. |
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
| `POST /api/v1/reports` | write | Report a link with its `code`, a `reason` (`PHISHING`, `MALWARE`, `SPAM` or `OTHER`) and optional `details`. No key needed. |

These are for administrators. Others get 403.

| Request | Service | Purpose |
| --- | --- | --- |
| `GET /api/v1/admin/reports` | read | Reported links, most reported first |
| `DELETE /api/v1/admin/urls/{code}/reports` | write | Dismiss the reports of a link |
| `GET /api/v1/admin/suspended-urls` | read | Suspended links |
| `PUT /api/v1/admin/urls/{code}/suspension` | write | Suspend a link. `DELETE` checks the website again and restores the link. Blocked or dangerous: 400. |
| `GET /api/v1/admin/blocked-domains` | read | Blocked websites |
| `PUT /api/v1/admin/blocked-domains/{domain}` | write | Block a website and its subdomains. `DELETE` unblocks it. |

Aliases have 3 to 32 letters, digits, `-` or `_`, and cannot start with `0`.
Errors use the standard `application/problem+json` format. If a service is down, the gateway answers 503.
If it does not answer within 5 seconds: 504.
Too many requests: 429, with the seconds to wait in the `Retry-After` header.

## Harmful links

| Protection | How it works |
| --- | --- |
| Website check | New, changed and restored links are checked with Google Safe Browsing, and dangerous websites are refused. This needs a key, see below. |
| Blocked websites | Administrators can block a website and its subdomains. New links to it are refused. Existing ones stop within 5 seconds and work again when it is unblocked. |
| Reports | Anyone can report a link at `/app/report`, without logging in. A report alone never disables a link. Otherwise anyone could switch off other people's links. |
| Suspension | Administrators can suspend a link. It stops at once, and its owner cannot change or delete it until it is restored. |

Every visit follows the moderation status of the link. Only visits that are let through count as clicks.

| Status | Meaning | Visitors |
| --- | --- | --- |
| `ACTIVE` | No problem is known | Redirected |
| `PENDING` | Google did not answer. It is asked again every minute, and then the link becomes active or suspended. | Redirected |
| `SUSPENDED` | Stopped by an administrator, or because Google later called the website dangerous | 403 |
| `BLOCKED` | The website is blocked. This is not saved with the link. It follows from the list of blocked websites, so it applies to all links at once. | 403 |

**Administrators** use the Admin page of the site. To appoint one, let them create an account, run this
command with their email, and let them reload the site:

```sh
docker compose exec postgres psql -U shortener -c "update users set admin = true where email = 'you@example.com'"
```

**To turn on the website check**, get a free API key from Google:

1. [Create a project](https://console.cloud.google.com/projectcreate). Skip Google's free trial, which asks for
   a credit card.
2. Enable the [Safe Browsing API](https://console.cloud.google.com/apis/library/safebrowsing.googleapis.com).
3. [Create an API key](https://console.cloud.google.com/apis/credentials).

Put the key in a file named `.env` next to `docker-compose.yml`, and start the system again. Git ignores this file.

```sh
SAFE_BROWSING_API_KEY=your-key
```

- Google then receives the long URL of every new, changed or restored link.
- It is free for non-commercial use only. A business must use Google's Web Risk API instead.
- Google's list is not complete and can contain mistakes. If Google does not answer within 2 seconds, the
  link works anyway and is checked later.

## The code

Each Java module is divided into layers, all under the package `com.erez.shortener`. A request enters at a
controller, and only repositories talk to PostgreSQL.

| Package | What belongs there | Examples |
| --- | --- | --- |
| `controller` | HTTP requests and responses | `UrlWriteController`, `RedirectController` |
| `service` | Business rules | `UrlWriteService`, `WebsiteCheck`, `ModerationService`, `ClickRecorder` |
| `repository` | Database access with Spring Data JPA | `UrlWriteRepository`, `ClickStatsRepository` |
| `model` | JPA entities and other core types | `ShortUrl`, `ModerationStatus`, `User`, `RedirectTarget` |
| `dto` | Data shown to API clients | `UrlResponse`, `DayClicks` |
| `cache` | The Redis cache of redirect targets | `RedirectCache` |
| `security` | API keys, sessions and administrators | `AuthenticationInterceptor`, `CurrentUserResolver` |
| `scheduler` | Jobs that run on a timer | `PendingUrlCheck`, `ExpiredUrlCleanup` |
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
    S->>S: check the website (WebsiteCheck)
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
    C->>C: refuse if suspended, expired or blocked
    C->>A: record the click in memory
    C-->>C: answer 302
    Note over A: every 5 seconds, saves the totals<br>through ClickStatsRepository
```

### Login and permissions

For every API request, `AuthenticationInterceptor` finds the user by the `X-API-Key` header or the `session`
cookie. It stores them in Spring Security's `SecurityContext`, administrators with the role `ADMIN`. The
database is asked each time, so somebody who is no longer an administrator is refused at once.

- A controller method that has a `User` parameter requires a login. Without one, the answer is 401.
- The administrator controllers have `@PreAuthorize("hasRole('ADMIN')")`. Everyone else gets 401 or 403, no matter
  what the site shows. A test finds all endpoints under `/api/v1/admin` and checks this.

Nothing else of Spring Security is used, and `common.yml` switches its login page off.

The database stores only hashes of keys, session tokens and passwords (BCrypt).

A session lasts 30 days. Page scripts cannot read its cookie, and browsers do not send it with requests
from other sites. The site and the API share one address, so no CORS settings are needed.

### Database

| Table | Entity | Contents |
| --- | --- | --- |
| `users` | `User` | Name, either an API key hash or an email and password hash, and whether they are an administrator |
| `sessions` | `LoginSession` | Who is logged in on the site, and until when |
| `urls` | `ShortUrl` | Code, long URL, owner, expiration, moderation status, and version |
| `click_stats` | `ClickStats` | Clicks per link, day and referrer |
| `abuse_reports` | `AbuseReport` | Reports that no administrator has handled yet |
| `blocked_domains` | `BlockedDomain` | Websites that links may not lead to |

Flyway creates the tables from `common/src/main/resources/db/migration`; Hibernate never changes them. To
change a table, add a new file such as `V6__add_something.sql` and update the entity. Do not edit a
migration that has already run, not even its comments: Flyway notices, and the services do not start.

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

**Blocked websites.** Each service keeps the list in memory, so checking it does not slow down redirects. Because
it is checked on every visit, blocking also stops existing links. The list is read again every 2 seconds, on a timer
that other work such as saving clicks cannot delay, and the query may take 3 seconds. So a blocked website stops
within 5 seconds, which `BlockingSpeedTest` checks. While PostgreSQL does not answer, the last list stays in use.

**Slow and broken services.** Nobody should wait long for something that is broken, so calls have a time limit.
The first two in this table also have a circuit breaker from
[Resilience4j](https://resilience4j.readme.io/docs/circuitbreaker). If almost all calls of the last seconds
failed, it stops calling for a moment, and requests get an answer at once. Then a few calls test whether it
works again.

| Call | Time limit | If it fails | Circuit breaker |
| --- | --- | --- | --- |
| Gateway to a service | 2 s to connect, 5 s to answer | 503 or 504 | 503 at once, for 5 s |
| `write-service` to Google | 2 s | The link works, and Google is asked again every minute | Google is not asked for 10 s |
| `read-service` to PostgreSQL | 3 s | 503, but links in the cache keep working | |
| Services to Redis | 50 ms | Redirects use PostgreSQL instead | |

For the gateway, only calls without an answer count as failures. A service that answers with an error such as
500 may still do other things well. The settings are under `resilience4j` in the `application.yml` of
`api-gateway` and `write-service`.

**Rate limits.** The gateway counts the requests of each client address in Redis, so all gateway instances
share the counts. An allowance refills steadily, and unused requests are kept for up to a minute.

| Requests | Per minute | Setting |
| --- | --- | --- |
| Login, sign-up, registering, and changing the account | 10 | `LOGINS_PER_MINUTE` |
| Reports of harmful links | 10 | `REPORTS_PER_MINUTE` |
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
- **Watch the circuit breakers.** The `resilience4j_circuitbreaker_state` metric shows which ones are open. The
  gateway also logs every change.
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
- The website check happens when a link is created, changed or restored. If a website turns dangerous later, only a
  report brings it to light. A link can also lead to a harmless page that forwards visitors to a harmful one.
- If `read-service` starts while PostgreSQL is down, it does not know the blocked websites until PostgreSQL is
  back. Suspended links in the cache are still refused.
- Database queries of `write-service` have no time limit, because the hourly cleanup and changes to tables can
  take long. If PostgreSQL hangs, the gateway still answers after 5 seconds.
- If the hourly cleanup fails between deleting links and deleting their statistics, those statistics stay
  in the database. They are never shown.
- Codes look random but can be worked out from this source code. Do not rely on them to keep a URL secret.
- Host names with underscores or non-ASCII letters are rejected. Use the `xn--` form for the latter.
- While Redis is down, there are no rate limits, so password guessing is not slowed down either.
- Rate limits are per address. They do not stop someone who guesses passwords from many addresses, and people
  behind one shared address share an allowance.
- Emails are not verified, and a forgotten password cannot be reset: the system does not send email.
- Clicks include bots and link previews, except for `HEAD` requests.
