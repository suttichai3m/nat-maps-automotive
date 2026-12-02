CREATE TABLE devices (
  device_id TEXT PRIMARY KEY NOT NULL,
  label TEXT NOT NULL
);
CREATE TABLE device_credentials (
  token_hash TEXT PRIMARY KEY NOT NULL CHECK(length(token_hash) = 64),
  device_id TEXT NOT NULL REFERENCES devices(device_id),
  scope TEXT NOT NULL CHECK(scope IN ('sync','view')),
  revoked INTEGER NOT NULL DEFAULT 0 CHECK(revoked IN (0,1))
);
CREATE TABLE ev_stations (
  station_id TEXT PRIMARY KEY NOT NULL,
  provider TEXT, station_name TEXT,
  latitude REAL NOT NULL CHECK(latitude BETWEEN -90 AND 90),
  longitude REAL NOT NULL CHECK(longitude BETWEEN -180 AND 180),
  address TEXT, charging_type TEXT, charging_power_kw REAL,
  connector_types TEXT, availability TEXT, source_updated_at TEXT,
  last_synced_at TEXT NOT NULL
);
CREATE INDEX ev_viewport ON ev_stations(latitude, longitude);
CREATE TABLE daily_driving (
  id INTEGER PRIMARY KEY,
  device_id TEXT NOT NULL REFERENCES devices(device_id),
  driving_date TEXT NOT NULL,
  timezone TEXT NOT NULL DEFAULT 'Asia/Bangkok',
  start_odometer_km REAL, end_odometer_km REAL, total_distance_km REAL,
  battery_start_percent REAL, battery_end_percent REAL,
  energy_consumed_kwh REAL, energy_regenerated_kwh REAL, net_energy_kwh REAL,
  average_consumption_kwh_100km REAL, electricity_price_per_kwh REAL,
  estimated_energy_cost_thb REAL, charging_cost_thb REAL,
  driving_duration_seconds INTEGER, trip_count INTEGER, data_quality TEXT NOT NULL,
  revision INTEGER NOT NULL CHECK(revision > 0),
  created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE(device_id, driving_date)
);
CREATE TABLE driving_sessions (
  device_id TEXT NOT NULL REFERENCES devices(device_id), session_id TEXT NOT NULL,
  start_time TEXT NOT NULL, end_time TEXT, start_odometer REAL, end_odometer REAL,
  distance_km REAL, energy_consumed_kwh REAL, energy_regenerated_kwh REAL, net_energy_kwh REAL,
  start_battery REAL, end_battery REAL, estimated_cost_thb REAL, data_quality TEXT, sync_status TEXT,
  PRIMARY KEY(device_id,session_id)
);
CREATE INDEX sessions_by_time ON driving_sessions(device_id,start_time);
CREATE TABLE charging_sessions (
  device_id TEXT NOT NULL REFERENCES devices(device_id), charging_id TEXT NOT NULL,
  start_time TEXT NOT NULL, end_time TEXT, station_name TEXT, charging_provider TEXT,
  battery_start REAL,battery_end REAL,energy_added_kwh REAL,electricity_price REAL,total_cost_thb REAL,
  data_source TEXT NOT NULL, PRIMARY KEY(device_id,charging_id)
);
CREATE INDEX charges_by_time ON charging_sessions(device_id,start_time);
CREATE TABLE user_settings (
  device_id TEXT PRIMARY KEY NOT NULL REFERENCES devices(device_id),
  electricity_price_per_kwh REAL NOT NULL DEFAULT 7 CHECK(electricity_price_per_kwh > 0),
  currency TEXT NOT NULL DEFAULT 'THB', timezone TEXT NOT NULL DEFAULT 'Asia/Bangkok',
  sync_enabled INTEGER NOT NULL DEFAULT 0, updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE sync_logs (
  sync_id INTEGER PRIMARY KEY, device_id TEXT NOT NULL REFERENCES devices(device_id), sync_type TEXT,
  record_count INTEGER, sync_status TEXT, error_message TEXT, created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX sync_by_device ON sync_logs(device_id,created_at);
