CREATE TABLE latest_vehicle (
    device_id TEXT PRIMARY KEY REFERENCES devices(device_id),
    sampled_ms INTEGER NOT NULL,
    soc REAL NOT NULL CHECK(soc BETWEEN 0 AND 100),
    speed_kmh REAL CHECK(speed_kmh BETWEEN 0 AND 250)
);
