CREATE TABLE device_pairing (
  code TEXT PRIMARY KEY NOT NULL,
  proof_hash TEXT UNIQUE NOT NULL,
  expires_ms INTEGER NOT NULL,
  device_id TEXT REFERENCES devices(device_id),
  claimed INTEGER NOT NULL DEFAULT 0 CHECK(claimed IN (0,1))
);
CREATE INDEX device_pairing_expiry ON device_pairing(expires_ms);
CREATE TRIGGER activate_paired_device AFTER UPDATE OF claimed ON device_pairing
WHEN OLD.claimed=0 AND NEW.claimed=1
BEGIN
  INSERT INTO device_credentials(token_hash, device_id, scope, revoked)
  VALUES(NEW.proof_hash, NEW.device_id, 'sync', 0);
END;
