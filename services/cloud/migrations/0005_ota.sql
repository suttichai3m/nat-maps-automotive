CREATE TABLE ota_releases (
  id TEXT PRIMARY KEY,
  notes TEXT NOT NULL,
  created_ms INTEGER NOT NULL,
  size INTEGER NOT NULL,
  version TEXT,
  version_code INTEGER UNIQUE,
  sha256 TEXT,
  signer TEXT,
  min_sdk INTEGER,
  published INTEGER NOT NULL DEFAULT 0
);
