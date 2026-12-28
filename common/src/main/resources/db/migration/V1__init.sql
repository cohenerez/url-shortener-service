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

    counter_value BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    expires_at    TIMESTAMPTZ
);

CREATE INDEX urls_user_idx ON urls (user_id, id DESC);
CREATE INDEX urls_expires_idx ON urls (expires_at) WHERE expires_at IS NOT NULL;
CREATE INDEX urls_counter_idx ON urls (counter_value) WHERE counter_value IS NOT NULL;


CREATE TABLE click_stats (
    url_id   BIGINT       NOT NULL,
    day      DATE         NOT NULL,
    referrer VARCHAR(255) NOT NULL,
    clicks   BIGINT       NOT NULL,
    PRIMARY KEY (url_id, day, referrer)
);
