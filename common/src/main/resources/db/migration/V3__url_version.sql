-- Grows with every change to a URL. The cache uses it to ignore changes that arrive late.
ALTER TABLE urls ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
