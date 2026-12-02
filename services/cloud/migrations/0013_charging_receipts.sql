CREATE TABLE charging_receipts (
  device_id TEXT NOT NULL,
  charging_id TEXT NOT NULL,
  revision INTEGER NOT NULL,
  paid_cents INTEGER NOT NULL CHECK(paid_cents >= 0),
  receipt TEXT NOT NULL,
  PRIMARY KEY(device_id, charging_id),
  FOREIGN KEY(device_id, charging_id) REFERENCES charging_sessions(device_id, charging_id)
);
