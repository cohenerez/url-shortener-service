CREATE TABLE users (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(100) NOT NULL,
    api_key_hash CHAR(64)     NOT NULL UNIQUE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE urls (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- The final guarantee that a short code maps to exactly one long URL.
    code          VARCHAR(32)   NOT NULL UNIQUE,
    long_url      VARCHAR(2048) NOT NULL,
    user_id       BIGINT        NOT NULL REFERENCES users (id),
    -- Counter value behind a generated code; NULL for custom aliases.
    -- Used to restore the Redis counter if it is ever lost.
    counter_value BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    expires_at    TIMESTAMPTZ
);

CREATE INDEX urls_user_idx ON urls (user_id, id DESC);
CREATE INDEX urls_expires_idx ON urls (expires_at) WHERE expires_at IS NOT NULL;
CREATE INDEX urls_counter_idx ON urls (counter_value) WHERE counter_value IS NOT NULL;

-- Keyed by url id, not code, so a reused alias never inherits old statistics.
-- Deliberately without a foreign key: checking it locks the URL's row, so saving clicks would also
-- write to urls for every link clicked. write-service deletes the statistics of deleted URLs instead.
CREATE TABLE click_stats (
    url_id   BIGINT       NOT NULL,
    day      DATE         NOT NULL,
    referrer VARCHAR(255) NOT NULL,
    clicks   BIGINT       NOT NULL,
    PRIMARY KEY (url_id, day, referrer)
);
