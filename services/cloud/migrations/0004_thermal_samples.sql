CREATE TABLE thermal_samples (
  device_id TEXT NOT NULL REFERENCES devices(device_id),
  sampled_ms INTEGER NOT NULL,
  day TEXT NOT NULL,
  average_c INTEGER CHECK(average_c BETWEEN -30 AND 70),
  highest_c INTEGER CHECK(highest_c BETWEEN -30 AND 70),
  lowest_c INTEGER CHECK(lowest_c BETWEEN -30 AND 70),
  PRIMARY KEY(device_id,sampled_ms),
  CHECK(average_c IS NOT NULL OR highest_c IS NOT NULL OR lowest_c IS NOT NULL),
  CHECK(highest_c >= lowest_c),
  CHECK(average_c <= highest_c),
  CHECK(average_c >= lowest_c)
);
CREATE INDEX thermal_days ON thermal_samples(device_id,day,sampled_ms);
