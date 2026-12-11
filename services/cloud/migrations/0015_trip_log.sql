CREATE TABLE trip_log (
  device_id TEXT NOT NULL REFERENCES devices(device_id),
  started_ms INTEGER NOT NULL CHECK(started_ms > 0),
  place TEXT NOT NULL,
  km REAL NOT NULL CHECK(km BETWEEN 0 AND 6000),
  minutes INTEGER NOT NULL CHECK(minutes BETWEEN 0 AND 10000),
  battery_used INTEGER NOT NULL CHECK(battery_used BETWEEN -1 AND 100),
  PRIMARY KEY(device_id, started_ms)
);
