from collections import Counter
from decimal import Decimal
from pathlib import Path
import hashlib
import json
import math
import re
import sqlite3
import sys

source,destination,audit=map(Path,sys.argv[1:])
raw=source.read_bytes()
source_rows=json.loads(raw,parse_float=Decimal)["stations"]
keys=set()
points=set()
types=Counter()
records=[]
names=0
approximate=[]
for row in source_rows:
    station_id=row["stationId"]
    lat,lon=Decimal(row["lat"]),Decimal(row["lon"])
    assert re.fullmatch("[a-z0-9_-]{1,128}",station_id) and station_id not in keys
    assert -90<=lat<=90 and -180<=lon<=180 and (lat,lon) not in points
    assert Decimal(str(float(lat)))==lat and Decimal(str(float(lon)))==lon
    avg=row["avgPowerKwByType"]
    maximum=row["maxPowerKwByType"]
    connectors=set(avg)|set(maximum)|set(row["recentSessions"])
    assert connectors and connectors<={"AC","DC"}
    mask=(1 if "AC" in connectors else 0)|(2 if "DC" in connectors else 0)
    name=row.get("name") or None
    names+=name is not None
    def power(values,kind):
        value=values.get(kind)
        return float(value) if value is not None and math.isfinite(value) and value>0 else None
    count=row["sessionCount"]
    assert type(count) is int and count>=0
    types[mask]+=1
    keys.add(station_id);points.add((lat,lon))
    if not (Decimal("5.5")<=lat<=Decimal("20.6") and Decimal("97.3")<=lon<=Decimal("105.8")):
        approximate.append(station_id)
    records.append((station_id,name,float(lat),float(lon),mask,power(avg,"AC"),power(avg,"DC"),
                    power(maximum,"AC"),power(maximum,"DC"),count,"evmap.json",None))
assert len(records)==1387 and types=={1:6,2:1378,3:3}
destination.parent.mkdir(parents=True,exist_ok=True)
partial=destination.with_suffix(".tmp")
partial.unlink(missing_ok=True)
with sqlite3.connect(partial) as db:
    db.executescript("""
    PRAGMA user_version=1;
    CREATE TABLE station(id TEXT PRIMARY KEY,name TEXT,lat REAL NOT NULL,lon REAL NOT NULL,
      kind INTEGER NOT NULL CHECK(kind IN (1,2,3)),avg_ac REAL,avg_dc REAL,max_ac REAL,max_dc REAL,
      sample_count INTEGER NOT NULL,source TEXT NOT NULL,updated TEXT);
    CREATE INDEX station_lat_lon ON station(lat,lon);
    CREATE UNIQUE INDEX unique_coordinates ON station(lon,lat);
    """)
    db.executemany("INSERT INTO station VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",records)
    assert db.execute("PRAGMA integrity_check").fetchone()==("ok",)
    query_count=db.execute("SELECT count(*) FROM station WHERE lat BETWEEN 13 AND 15 AND lon BETWEEN 100 AND 101").fetchone()[0]
    assert query_count>0
partial.replace(destination)
audit.parent.mkdir(parents=True,exist_ok=True)
audit.write_text(json.dumps({
   "source":source.name,"source_sha256":hashlib.sha256(raw).hexdigest(),
   "database_sha256":hashlib.sha256(destination.read_bytes()).hexdigest(),
   "records":len(records),"unique_station_ids":len(keys),"unique_exact_coordinates":len(points),
   "valid_coordinates":len(points),"station_names":names,"dc_only":types[2],"ac_only":types[1],"dc_ac":types[3],
   "coordinate_precision_verified":True,"record_updated_at":"not supplied",
   "individual_sessions_exported":False,"unknown_nonpositive_power_values":sum(v is None for r in records for v in r[5:9]),
   "geography":{"method":"Approximate bounding box only, not national borders","bounds":[5.5,97.3,20.6,105.8],
                "outside_count":len(approximate),"outside_station_ids":approximate,"outside_preserved":True},
   "sqlite_integrity":"ok","box_query_count":query_count
},ensure_ascii=False,indent=2)+"\n")
