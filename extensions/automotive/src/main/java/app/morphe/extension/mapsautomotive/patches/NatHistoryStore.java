package app.morphe.extension.mapsautomotive.patches;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.time.Instant;
import java.time.ZoneId;
import org.json.JSONObject;

/** Durable summaries of observed intervals. No positions or raw samples enter this database. */
final class NatHistoryStore extends SQLiteOpenHelper {
    static final ZoneId BANGKOK = ZoneId.of("Asia/Bangkok");
    private static NatHistoryStore instance;
    private BydEnergyReader.Sample previous;
    private long lastMovement = -1;
    private String session;

    static synchronized NatHistoryStore get(Context context) {
        if (instance == null) instance = new NatHistoryStore(context.getApplicationContext());
        return instance;
    }

    private NatHistoryStore(Context context) {
        super(context, "nat-history.db", null, 1);
        setWriteAheadLoggingEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE days(day TEXT PRIMARY KEY,revision INTEGER NOT NULL,synced INTEGER NOT NULL DEFAULT 0,"
                + "start_odo REAL,end_odo REAL,start_soc REAL,end_soc REAL,km REAL NOT NULL DEFAULT 0,"
                + "net REAL NOT NULL DEFAULT 0,cost REAL NOT NULL DEFAULT 0,energy_pairs INTEGER NOT NULL DEFAULT 0,"
                + "moving_ms INTEGER NOT NULL DEFAULT 0,trips INTEGER NOT NULL DEFAULT 0,rate REAL NOT NULL)");
        db.execSQL("CREATE INDEX pending_days ON days(synced,day)");
        db.execSQL("CREATE TABLE trips(id TEXT PRIMARY KEY,day TEXT NOT NULL,start_ms INTEGER NOT NULL,"
                + "end_ms INTEGER NOT NULL,start_odo REAL NOT NULL,end_odo REAL NOT NULL,km REAL NOT NULL DEFAULT 0)");
    }

    @Override public void onUpgrade(SQLiteDatabase db,int from,int to) {
        throw new IllegalStateException("Unsupported history schema");
    }

    static String day(long wall) {
        return Instant.ofEpochMilli(wall).atZone(BANGKOK).toLocalDate().toString();
    }

    synchronized void observe(BydEnergyReader.Sample s,double rate) {
        if (s.mileage <= 0 || !Double.isFinite(s.soc) || s.soc < 0 || s.soc > 100
                || !NatDailyMath.validRate(rate)) return;
        String date = day(s.wall);
        if (previous != null && previous.elapsed == s.elapsed) return;
        long dt = previous == null ? 0 : s.elapsed - previous.elapsed;
        boolean contiguous = previous != null && dt > 0 && dt <= 30000
                && Math.abs((s.wall-previous.wall)-dt) < 2000 && date.equals(day(previous.wall));
        double km = contiguous ? NatDailyMath.distance(previous.mileage,s.mileage) : Double.NaN;
        if (!Double.isFinite(km) || km > 250 * dt / 3600000.0 + 0.2) contiguous = false;
        boolean moving = contiguous && (km > 0 || (NatDailyMath.moving(previous.speedKmh) && NatDailyMath.moving(s.speedKmh)));
        double energy = Double.NaN;
        if (moving && previous.energy > 0 && previous.energy < 150 && s.energy > 0 && s.energy < 150) {
            energy = NatDailyMath.net(dt,(int)Math.round(previous.energy*1000),(int)Math.round(s.energy*1000),
                    previous.speedKmh,s.speedKmh,km);
        }
        boolean start = moving && (session == null || s.elapsed-lastMovement > 180000);
        String current = start ? java.util.UUID.randomUUID().toString() : session;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("INSERT OR IGNORE INTO days(day,revision,start_odo,start_soc,rate) VALUES(?,0,?,?,?)",
                    new Object[]{date,s.mileage/10.0,s.soc,rate});
            boolean measured = Double.isFinite(energy);
            db.execSQL("UPDATE days SET revision=revision+1,end_odo=?,end_soc=?,rate=?,km=km+?,"
                    +"net=net+?,cost=cost+?,energy_pairs=energy_pairs+?,moving_ms=moving_ms+?,trips=trips+? WHERE day=?",
                    new Object[]{s.mileage/10.0,s.soc,rate,moving?km:0,measured?energy:0,
                        measured?energy*rate:0,measured?1:0,moving?dt:0,start?1:0,date});
            if (start) db.execSQL("INSERT INTO trips(id,day,start_ms,end_ms,start_odo,end_odo) VALUES(?,?,?,?,?,?)",
                    new Object[]{current,date,previous.wall,s.wall,previous.mileage/10.0,s.mileage/10.0});
            if (moving) db.execSQL("UPDATE trips SET end_ms=?,end_odo=?,km=km+? WHERE id=?",
                    new Object[]{s.wall,s.mileage/10.0,km,current});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        previous=s;
        session=contiguous ? current : null;
        if (moving) lastMovement=s.elapsed;
    }

    JSONObject record(String date, boolean pending) throws Exception {
        String selection=pending?"revision>synced":"day=?";
        try(Cursor c=getReadableDatabase().query("days",null,selection,pending?null:new String[]{date},null,null,"day","1")) {
            if (!c.moveToFirst()) return null;
            JSONObject o=new JSONObject();
            String[] names={"day","revision","start_odo","end_odo","start_soc","end_soc","km","net","cost","energy_pairs","moving_ms","trips","rate"};
            for (String key:names) {
                int col=c.getColumnIndexOrThrow(key);
                if (c.isNull(col)) continue;
                if (key.equals("day")) o.put(key,c.getString(col));
                else if(c.getType(col)==Cursor.FIELD_TYPE_INTEGER) o.put(key,c.getLong(col));
                else o.put(key,c.getDouble(col));
            }
            o.put("synced",c.getLong(c.getColumnIndexOrThrow("synced"))==o.getLong("revision"));
            return o;
        }
    }
    synchronized boolean restoreMissing(JSONObject row) throws Exception {
        String day=java.time.LocalDate.parse(row.getString("day")).toString();
        ContentValues values=new ContentValues();
        values.put("day",day);
        long revision=row.getLong("revision");
        values.put("revision",revision);
        values.put("synced",revision);
        for(String key:new String[]{"start_odo","end_odo","start_soc","end_soc","km","net","cost","rate"})
            values.put(key,row.getDouble(key));
        for(String key:new String[]{"energy_pairs","moving_ms","trips"})values.put(key,row.getLong(key));
        return getWritableDatabase().insertWithOnConflict("days",null,values,SQLiteDatabase.CONFLICT_IGNORE)!=-1;
    }
    void acknowledge(String date,long revision) {
        getWritableDatabase().execSQL("UPDATE days SET synced=max(synced,?) WHERE day=? AND revision>=?",
                new Object[]{revision,date,revision});
    }
}
