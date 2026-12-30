ALTER TABLE urls ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
UPDATE urls SET status = 'SUSPENDED' WHERE suspended_at IS NOT NULL;
ALTER TABLE urls ADD CONSTRAINT urls_suspended_check CHECK ((status = 'SUSPENDED') = (suspended_at IS NOT NULL));

CREATE INDEX urls_pending_idx ON urls (id) WHERE status = 'PENDING';
