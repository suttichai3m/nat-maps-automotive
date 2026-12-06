from pathlib import Path
import sqlite3

file=Path("patches/src/main/resources/nat-ev/stations.sqlite")
with sqlite3.connect(f"file:{file}?mode=ro",uri=True) as db:
    assert db.execute("PRAGMA integrity_check").fetchone()==("ok",)
    count=db.execute("SELECT COUNT(*),COUNT(DISTINCT id),COUNT(DISTINCT lat||','||lon) FROM station").fetchone()
    assert count==(1387,1387,1387),count
    assert dict(db.execute("SELECT kind,COUNT(*) FROM station GROUP BY kind"))=={1:6,2:1378,3:3}
    assert not db.execute("SELECT id FROM station WHERE abs(lat)>90 OR abs(lon)>180 OR max_ac<=0 OR max_dc<=0").fetchall()
    params=("13","15","100","101")
    needle="SELECT count(*) FROM station WHERE lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? AND (CAST(? AS INTEGER)=0 OR (kind & ?)<>0)"
    rows=[db.execute(needle,params+(k,k)).fetchone()[0] for k in ("0","1","2")]
    assert rows[0]>0 and rows[2]>0 and rows[1]<=rows[0],rows
print("PASS 1,387 offline SQLite records, unique IDs/coordinates, power semantics and filtered spatial queries")
