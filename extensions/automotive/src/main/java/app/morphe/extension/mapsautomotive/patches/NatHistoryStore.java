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
    private volatile double dashboardTrip=Double.NaN,dashboardMonth=Double.NaN;
    private long dashboardReadAt=-1;

    double tripDistance(){return dashboardTrip;}
    double monthlyDrivingCost(){return dashboardMonth;}
    synchronized void sampleDashboard(long elapsed){
        if(dashboardReadAt>=0&&elapsed-dashboardReadAt<15000)return;
        dashboardReadAt=elapsed;
        String start=java.time.LocalDate.now(BANGKOK).withDayOfMonth(1).toString();
        String end=java.time.LocalDate.parse(start).plusMonths(1).toString();
        SQLiteDatabase db=getReadableDatabase();
        dashboardTrip=number(db,"SELECT km FROM trips WHERE id=?",new String[]{session==null?"":session});
        dashboardMonth=number(db,"SELECT SUM(cost) FROM days WHERE day>=? AND day<? AND energy_pairs>0",new String[]{start,end});
    }
    private static double number(SQLiteDatabase db,String query,String[] args){
        try(Cursor values=db.rawQuery(query,args)){
            return values.moveToFirst()&&!values.isNull(0)?values.getDouble(0):Double.NaN;
        }
    }

    static synchronized NatHistoryStore get(Context context) {
        if (instance == null) instance = new NatHistoryStore(context.getApplicationContext());
        return instance;
    }

    private NatHistoryStore(Context context) {
        super(context, "nat-history.db", null, 6);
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
        createSamples(db);
        createThermal(db);
        createCharging(db);
        createVoltageStatus(db);
    }

    private static void createSamples(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE samples(wall INTEGER NOT NULL, elapsed INTEGER NOT NULL, odo INTEGER NOT NULL, soc REAL NOT NULL, battery REAL, speed REAL, trip TEXT, last_move INTEGER, km REAL, net REAL, PRIMARY KEY(wall,elapsed))");
        db.execSQL("CREATE INDEX samples_trip ON samples(trip,wall)");
    }

    private static void createThermal(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS thermal_samples(wall INTEGER PRIMARY KEY,day TEXT NOT NULL,average_c INTEGER,highest_c INTEGER,lowest_c INTEGER,synced INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX IF NOT EXISTS thermal_day ON thermal_samples(day,wall)");
        db.execSQL("CREATE INDEX IF NOT EXISTS thermal_pending ON thermal_samples(synced,wall)");
    }

    private static void createCharging(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE manual_charging(id TEXT PRIMARY KEY, end_ms INTEGER NOT NULL, snapshot TEXT NOT NULL, synced INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX manual_charging_pending ON manual_charging(synced,end_ms)");
    }

    String pendingCounts(){
        String query="SELECT (SELECT COUNT(*) FROM days WHERE revision>synced),"
                +"(SELECT COUNT(*) FROM manual_charging WHERE synced=0),"
                +"(SELECT COUNT(*) FROM thermal_samples WHERE synced=0)";
        try(Cursor c=getReadableDatabase().rawQuery(query,null)){
            if(c.moveToFirst())return "Pending daily / charging / thermal: "+c.getLong(0)+" / "+c.getLong(1)+" / "+c.getLong(2);
        }
        return "Pending records: N/A";
    }

    synchronized boolean saveCharging(JSONObject row, boolean synced) throws org.json.JSONException {
        ContentValues values=new ContentValues();
        values.put("id",row.getString("id"));
        values.put("end_ms",row.getLong("end_ms"));
        values.put("snapshot",row.toString());
        values.put("synced",synced?1:0);
        boolean inserted=getWritableDatabase().insertWithOnConflict("manual_charging",null,values,SQLiteDatabase.CONFLICT_IGNORE)>=0;
        JSONObject receipt=row.optJSONObject("receipt");
        if(inserted){receiptRateAt=0;paidDay=null;return true;}
        if(!synced||receipt==null)return false;
        JSONObject existing=chargingById(row.getString("id"));
        if(existing==null)return false;
        JSONObject current=existing.optJSONObject("receipt");
        if(current!=null&&current.optLong("revision")>=receipt.optLong("revision"))return false;
        existing.put("receipt",receipt);
        return updateReceipt(existing,true);
    }

    org.json.JSONArray charging(boolean pending) throws org.json.JSONException {
        org.json.JSONArray result=new org.json.JSONArray();
        String where=pending?" WHERE synced=0 ORDER BY end_ms,id LIMIT 12":" ORDER BY end_ms DESC,id DESC LIMIT 30";
        try(Cursor c=getReadableDatabase().rawQuery("SELECT snapshot FROM manual_charging"+where,null)){
            while(c.moveToNext())result.put(new JSONObject(c.getString(0)));
        }
        return result;
    }

    synchronized boolean saveReceipt(String id,JSONObject receipt) throws org.json.JSONException {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            JSONObject session=chargingById(id);
            if(session==null)return false;
            JSONObject previous=session.optJSONObject("receipt");
            long revision=previous==null?0:previous.optLong("revision");
            receipt.put("revision",Math.max(System.currentTimeMillis(),revision+1));
            if(!updateReceipt(session.put("receipt",receipt),false))return false;
            JSONObject stored=chargingById(id);
            if(stored==null||!receipt.toString().equals(stored.optString("receipt")))return false;
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        receiptRateAt=0;
        return true;
    }

    private JSONObject chargingById(String id) throws org.json.JSONException {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT snapshot FROM manual_charging WHERE id=?",new String[]{id})){
            return c.moveToFirst()?new JSONObject(c.getString(0)):null;
        }
    }

    private boolean updateReceipt(JSONObject row,boolean synced) throws org.json.JSONException {
        ContentValues values=new ContentValues();
        values.put("snapshot",row.toString());
        values.put("synced",synced?1:0);
        boolean updated=getWritableDatabase().update("manual_charging",values,"id=?",new String[]{row.getString("id")})==1;
        receiptRateAt=0;paidDay=null;
        return updated;
    }

    void acknowledgeCharging(JSONObject row) throws org.json.JSONException {
        ContentValues values=new ContentValues();values.put("synced",1);
        getWritableDatabase().update("manual_charging",values,"id=? AND snapshot=?",
                new String[]{row.getString("id"),row.toString()});
    }

    private long receiptRateAt;
    private double cachedReceiptRate=Double.NaN;

    synchronized double receiptRate() {
        long now=android.os.SystemClock.elapsedRealtime();
        if(receiptRateAt==0||now-receiptRateAt>=30000){
            cachedReceiptRate=chargingTotals(0).weighted();
            receiptRateAt=now;
        }
        return cachedReceiptRate;
    }

    private static final java.time.ZoneId CHARGING_ZONE=java.time.ZoneId.of("Asia/Bangkok");
    private java.time.LocalDate paidDay;
    private Long paidCents;
    synchronized Long todayActualChargingCents(){
        java.time.LocalDate day=java.time.LocalDate.now(CHARGING_ZONE);
        if(!day.equals(paidDay)){
            ChargingTotals totals=chargingTotals(day.atStartOfDay(CHARGING_ZONE).toInstant().toEpochMilli());
            paidCents=totals.receipts==0?null:totals.cents;
            paidDay=day;
        }
        return paidCents;
    }

    static final class ChargingTotals {
        long cents, matchedCents;
        int receipts;
        double billed, matched, bms, estimated;
        final java.util.Map<String,Long> stations=new java.util.TreeMap<>();
        double weighted(){return matched>0?matchedCents/100.0/matched:Double.NaN;}
    }

    ChargingTotals chargingTotals(long since) {
        ChargingTotals result=new ChargingTotals();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT snapshot FROM manual_charging WHERE end_ms>=?",
                new String[]{Long.toString(since)})){
            while(c.moveToNext()){
                JSONObject row=new JSONObject(c.getString(0));
                double bms=row.optDouble("energy_kwh",0),rate=row.optDouble("rate",0);
                result.bms+=bms;result.estimated+=bms*rate;
                JSONObject receipt=row.optJSONObject("receipt");
                if(receipt==null||!receipt.has("paid_cents"))continue;
                long paid=receipt.getLong("paid_cents");
                result.receipts++;result.cents+=paid;
                String station=receipt.optString("station");
                result.stations.merge(station.isEmpty()?"ไม่ระบุสถานี":station,paid,Long::sum);
                double billed=receipt.optDouble("billed");
                if(Double.isFinite(billed)&&billed>0){
                    result.billed+=billed;result.matched+=billed;result.matchedCents+=paid;
                }
            }
        }catch(org.json.JSONException malformed){throw new IllegalStateException("Invalid charging history",malformed);}
        return result;
    }

    @Override public void onUpgrade(SQLiteDatabase db,int from,int to) {
        if (from < 1 || from > 5 || to < 2 || to > 6 || from >= to)
            throw new IllegalStateException("Unsupported history schema");
        if (from < 2) createSamples(db);
        if (from < 3 && to >= 3) createThermal(db);
        if (from == 3 && to >= 4) {
            db.execSQL("ALTER TABLE thermal_samples ADD COLUMN synced INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE INDEX IF NOT EXISTS thermal_pending ON thermal_samples(synced,wall)");
        }
        if (from < 5 && to >= 5) createCharging(db);
        if (from < 6 && to >= 6) createVoltageStatus(db);
    }

    private static void createVoltageStatus(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE voltage_status_12v(wall INTEGER PRIMARY KEY, status TEXT NOT NULL CHECK(status IN ('Normal','Low')))");
    }

    synchronized void recordVoltageStatus(long wall,String status) {
        if(!"Normal".equals(status)&&!"Low".equals(status))return;
        SQLiteDatabase db=getWritableDatabase();
        try(Cursor c=db.rawQuery("SELECT wall,status FROM voltage_status_12v ORDER BY wall DESC LIMIT 1",null)){
            if(c.moveToFirst() && (wall<=c.getLong(0) ||
                    (status.equals(c.getString(1))&&wall-c.getLong(0)<180000)))return;
        }
        ContentValues values=new ContentValues();
        values.put("wall",wall);values.put("status",status);
        db.insertOrThrow("voltage_status_12v",null,values);
    }

    String voltageStatusHistory(long from) {
        java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("dd MMM HH:mm",java.util.Locale.getDefault());
        format.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Bangkok"));
        try(Cursor c=getReadableDatabase().rawQuery(
                "SELECT wall,status FROM voltage_status_12v WHERE wall>=? ORDER BY wall",
                new String[]{Long.toString(from)})){
            int count=0, low=0;long lastWall=0;
            String previous=null, first=null, last=null;
            java.util.ArrayDeque<String> events=new java.util.ArrayDeque<>();
            while(c.moveToNext()){
                String status=c.getString(1);
                long wall=c.getLong(0);
                if(first==null)first=format.format(new java.util.Date(wall))+" · "+status;
                last=status;lastWall=wall;count++;
                if(!status.equals(previous)){
                    if("Low".equals(status))low++;
                    if(events.size()==12)events.removeFirst();
                    events.addLast(format.format(new java.util.Date(wall))+" · "+status);
                }
                previous=status;
            }
            if(count==0)return "ยังไม่มีข้อมูลระดับ 12V ในช่วงนี้";
            return "ตัวอย่าง "+count+" · เข้าสถานะ Low "+low+" ครั้ง\nครั้งแรก "+first
                    +"\nล่าสุด "+format.format(new java.util.Date(lastWall))+" · "+last+"\n\n"+String.join("\n",events);
        }
    }

    int[] voltageStatusBuckets(long from,long now) {
        int[] buckets=new int[24];
        long step=Math.max(1,(now-from)/buckets.length+1);
        try(Cursor cursor=getReadableDatabase().rawQuery(
                "SELECT (wall-?)/? AS bucket,MAX(CASE status WHEN 'Low' THEN 2 ELSE 1 END)"
                +" FROM voltage_status_12v WHERE wall BETWEEN ? AND ? GROUP BY bucket",
                new String[]{Long.toString(from),Long.toString(step),Long.toString(from),Long.toString(now)})){
            while(cursor.moveToNext()){
                int bucket=cursor.getInt(0);
                if(bucket>=0&&bucket<buckets.length)buckets[bucket]=cursor.getInt(1);
            }
        }
        return buckets;
    }

    // Worker only; append a real sample once. Existing history/sync rows are untouched.
    synchronized String recordThermal(long wall,int avg,int high,int low) {
        String date=day(wall);
        ContentValues v=new ContentValues();
        v.put("wall",wall);v.put("day",date);
        if(avg!=BydBatteryHealth.UNAVAILABLE)v.put("average_c",avg);
        if(high!=BydBatteryHealth.UNAVAILABLE)v.put("highest_c",high);
        if(low!=BydBatteryHealth.UNAVAILABLE)v.put("lowest_c",low);
        SQLiteDatabase db=getWritableDatabase();
        db.insertWithOnConflict("thermal_samples",null,v,SQLiteDatabase.CONFLICT_IGNORE);
        try(Cursor c=db.rawQuery("SELECT COUNT(*),AVG(average_c),MAX(highest_c),MIN(lowest_c) FROM thermal_samples WHERE day=?",new String[]{date})){
            if(!c.moveToFirst())return "No data";
            String mean=c.isNull(1)?"—":String.format(java.util.Locale.US,"%.1f°C",c.getDouble(1));
            String max=c.isNull(2)?"—":c.getInt(2)+"°C";
            String min=c.isNull(3)?"—":c.getInt(3)+"°C";
            return c.getLong(0)+" samples • avg "+mean+" • max "+max+" • min "+min;
        }
    }

    synchronized org.json.JSONArray pendingThermal() throws org.json.JSONException {
        org.json.JSONArray rows=new org.json.JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT wall,day,average_c,highest_c,lowest_c FROM thermal_samples WHERE synced=0 ORDER BY wall LIMIT 32",null)){
            while(c.moveToNext()){
                JSONObject row=new JSONObject().put("sampled_ms",c.getLong(0)).put("day",c.getString(1));
                String[] keys={"average_c","highest_c","lowest_c"};
                for(int i=0;i<keys.length;i++)row.put(keys[i],c.isNull(i+2)?JSONObject.NULL:c.getInt(i+2));
                rows.put(row);
            }
        }
        return rows;
    }

    synchronized int restoreThermal(org.json.JSONArray rows) throws org.json.JSONException {
        SQLiteDatabase db=getWritableDatabase();
        int restored=0;
        db.beginTransaction();
        try {
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                long wall=row.getLong("sampled_ms");
                String date=row.getString("day");
                if(wall<0 || wall>System.currentTimeMillis()+300000 || !day(wall).equals(date))
                    throw new org.json.JSONException("Invalid sample time");
                ContentValues v=new ContentValues();
                v.put("wall",wall);v.put("day",date);v.put("synced",1);
                for(String key:new String[]{"average_c","highest_c","lowest_c"}){
                    if(row.isNull(key)){v.putNull(key);continue;}
                    Object reading=row.get(key);
                    if(!(reading instanceof Integer)||((Integer)reading)<-30||((Integer)reading)>70)
                        throw new org.json.JSONException("Invalid temperature");
                    v.put(key,(Integer)reading);
                }
                Integer a=v.getAsInteger("average_c"),h=v.getAsInteger("highest_c"),l=v.getAsInteger("lowest_c");
                if((a==null&&h==null&&l==null)||(l!=null&&h!=null&&l>h)
                        ||(a!=null&&((h!=null&&a>h)||(l!=null&&a<l))))
                    throw new org.json.JSONException("Invalid temperature range");
                if(db.insertWithOnConflict("thermal_samples",null,v,SQLiteDatabase.CONFLICT_IGNORE)>=0)restored++;
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        return restored;
    }

    synchronized void acknowledgeThermal(org.json.JSONArray rows) throws org.json.JSONException {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            for(int i=0;i<rows.length();i++){
                ContentValues v=new ContentValues();v.put("synced",1);
                db.update("thermal_samples",v,"wall=?",new String[]{Long.toString(rows.getJSONObject(i).getLong("sampled_ms"))});
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }

    private void recover(BydEnergyReader.Sample next) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT wall,elapsed,odo,soc,battery,speed,trip,last_move FROM samples ORDER BY wall DESC,elapsed DESC LIMIT 1",null)){
            if(!c.moveToFirst())return;
            long dt=next.elapsed-c.getLong(1);
            if(dt<0 || dt>30000 || Math.abs(next.wall-c.getLong(0)-dt)>=2000)return;
            previous=new BydEnergyReader.Sample();
            previous.wall=c.getLong(0);previous.elapsed=c.getLong(1);previous.mileage=c.getInt(2);
            previous.soc=c.getDouble(3);previous.energy=c.isNull(4)?Double.NaN:c.getDouble(4);
            previous.speedKmh=c.isNull(5)?Double.NaN:c.getDouble(5);session=c.getString(6);lastMovement=c.getLong(7);
        }
    }

    String measuredRange() {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT wall,battery,km,net FROM samples ORDER BY wall DESC,elapsed DESC LIMIT 20000",null)){
            if(!c.moveToFirst() || Math.abs(System.currentTimeMillis()-c.getLong(0))>30000 || c.isNull(1))return "NO SIGNAL";
            double battery=c.getDouble(1),km=0,energy=0;
            do{
                if(c.isNull(2)||c.isNull(3))continue;
                km+=c.getDouble(2);energy+=c.getDouble(3);
            }while(km<30 && c.moveToNext());
            if(km<10||energy<=0)return "CALCULATING";
            return String.format(java.util.Locale.US,"%.0f กม. · %.1f kWh/100 กม. · LOW CONFIDENCE",battery*km/energy,100*energy/km);
        }
    }

    static String day(long wall) {
        return Instant.ofEpochMilli(wall).atZone(BANGKOK).toLocalDate().toString();
    }

    synchronized void observe(BydEnergyReader.Sample s,double rate) {
        if (s.mileage <= 0 || !Double.isFinite(s.soc) || s.soc < 0 || s.soc > 100
                || !NatDailyMath.validRate(rate)) return;
        String date = day(s.wall);
        if(previous==null)recover(s);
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
            ContentValues sample=new ContentValues();
            sample.put("wall",s.wall);sample.put("elapsed",s.elapsed);sample.put("odo",s.mileage);sample.put("soc",s.soc);
            if(s.energy>0&&s.energy<150)sample.put("battery",s.energy);
            if(Double.isFinite(s.speedKmh)&&s.speedKmh>=0&&s.speedKmh<=250)sample.put("speed",s.speedKmh);
            sample.put("trip",contiguous?current:null);sample.put("last_move",moving?s.elapsed:lastMovement);
            if(Double.isFinite(energy)){sample.put("km",km);sample.put("net",energy);}
            if(db.insertWithOnConflict("samples",null,sample,SQLiteDatabase.CONFLICT_IGNORE)<0)return;
            if(previous==null || !date.equals(day(previous.wall)))db.delete("samples","wall<?",new String[]{Long.toString(s.wall-30L*86400000)});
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
