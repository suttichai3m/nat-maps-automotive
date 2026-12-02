CREATE TABLE device_tariff (
  device_id TEXT PRIMARY KEY REFERENCES devices(device_id),
  revision INTEGER NOT NULL CHECK(revision > 0),
  cents INTEGER NOT NULL CHECK(cents BETWEEN 0 AND 10000),
  receipt_rate INTEGER NOT NULL CHECK(receipt_rate IN (0, 1))
);
