-- Administrators are appointed by hand, see the README.
ALTER TABLE users ADD COLUMN admin BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE urls ADD COLUMN suspended_at TIMESTAMPTZ;
CREATE INDEX urls_suspended_idx ON urls (suspended_at) WHERE suspended_at IS NOT NULL;

-- Blocking a domain includes its subdomains.
CREATE TABLE blocked_domains (
    domain     VARCHAR(253) PRIMARY KEY,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE abuse_reports (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    url_id     BIGINT       NOT NULL REFERENCES urls (id) ON DELETE CASCADE,
    reason     VARCHAR(20)  NOT NULL,
    details    VARCHAR(500),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX abuse_reports_url_idx ON abuse_reports (url_id);
