-- People who sign up on the site have an email and a password; API users have an API key.
ALTER TABLE users
    ALTER COLUMN api_key_hash DROP NOT NULL,
    ADD COLUMN email         VARCHAR(254) UNIQUE,
    ADD COLUMN password_hash VARCHAR(100);

CREATE TABLE sessions (
    token_hash CHAR(64)    PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX sessions_user_idx ON sessions (user_id);
CREATE INDEX sessions_expires_idx ON sessions (expires_at);
