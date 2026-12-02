CREATE TABLE ota_admin_sessions (
  token_hash TEXT PRIMARY KEY,
  expires_ms INTEGER NOT NULL
);
CREATE INDEX ota_admin_sessions_expiry ON ota_admin_sessions(expires_ms);
ALTER TABLE ota_releases ADD COLUMN rejection_reason TEXT;
