package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import app.morphe.extension.shared.Utils;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class NatCloudSync {
    static final String API = "https://nat-maps-cloud-api.mahcomsci50.workers.dev";
    private static final String ALIAS = "nat-history-device-v1";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final ExecutorService LIVE_IO = Executors.newSingleThreadExecutor();
    private static final java.util.Set<HttpsURLConnection> backgroundConnections =
            new java.util.HashSet<>();

    static final String TRIPS_API = "https://fancy-sound-f28f.mahcomsci50.workers.dev";

    private static HttpsURLConnection openBackground(String endpoint) throws java.io.IOException {
        return openBackground(API,endpoint);
    }

    private static synchronized HttpsURLConnection openBackground(String base,String endpoint) throws java.io.IOException {
        if(NatBatteryGuardian.optionalPaused())throw new java.io.IOException("Battery Guardian paused");
        HttpsURLConnection connection=(HttpsURLConnection)new URL(base+endpoint).openConnection();
        backgroundConnections.add(connection);
        return connection;
    }

    private static void closeBackground(HttpsURLConnection connection) {
        if(connection==null)return;
        synchronized(NatCloudSync.class){backgroundConnections.remove(connection);}
        connection.disconnect();
    }

    static void pauseBackground(){
        java.util.ArrayList<HttpsURLConnection> active;
        synchronized(NatCloudSync.class){active=new java.util.ArrayList<>(backgroundConnections);backgroundConnections.clear();}
        for(HttpsURLConnection connection:active)try{connection.disconnect();}catch(RuntimeException ignored){}
    }
    private static boolean running;
    private static long next, retry=30000;
    private static volatile String status="ยังไม่ได้ซิงก์";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("nat_cloud",0);}
    static String status(Context c){return prefs(c).contains("sync_token")?status:"ปิดการซิงก์";}

    private static synchronized SecretKey key() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key=(SecretKey)store.getKey(ALIAS,null);
        if(key!=null)return key;
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }

    static synchronized void configure(Context c,String name,String value) throws Exception {
        if(!name.equals("sync_token")&&!name.equals("ev_token")) throw new IllegalArgumentException();
        if(value.isEmpty()) {
            if(!prefs(c).edit().remove(name).commit())throw new java.io.IOException();
        } else {
            if(value.length()<16 || value.length()>512 || !value.matches("[!-~]+")) throw new IllegalArgumentException();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key());
            cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            String iv=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP);
            String enc=Base64.encodeToString(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
            if(!prefs(c).edit().putString(name,iv+"."+enc).commit())throw new java.io.IOException();
        }
        next=0; retry=30000; nextThermal=0; thermalDelay=30000; nextLive=0; liveDelay=30000;
        if(name.equals("sync_token"))nextIdentity=0;
        if(name.equals("sync_token"))prefs(c).edit().remove("device_id").remove("device_label")
            .remove("auth_http").remove("attempt_at").remove("ack_at").remove("last_http").remove("error").apply();
    }
    static String token(Context c,String name) throws Exception {
        String stored=prefs(c).getString(name,"");
        if(stored.isEmpty())return "";
        int split=stored.indexOf('.');
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(stored.substring(0,split),Base64.DEFAULT)));
        cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        return new String(cipher.doFinal(Base64.decode(stored.substring(split+1),Base64.DEFAULT)),StandardCharsets.UTF_8);
    }

    static void restore(android.app.Activity activity){
        if(NatHistoryScreen.moving())return;
        Context app=activity.getApplicationContext();
        IO.execute(()->{
            String message;
            try{
                String token=token(app,"sync_token");
                if(token.isEmpty())throw new IllegalStateException("ต้องใส่รหัสของรถก่อน");
                NatHistoryStore store=NatHistoryStore.get(app);
                String after="0001-01-01";int restored=0;
                while(after!=null){
                    HttpsURLConnection con=(HttpsURLConnection)new URL(API+"/v1/backup?after="+after).openConnection();
                    try{
                        con.setInstanceFollowRedirects(false);con.setConnectTimeout(6000);con.setReadTimeout(8000);
                        con.setRequestProperty("Authorization","Bearer "+token);
                        if(con.getResponseCode()!=200)throw new java.io.IOException();
                        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                        try(InputStream in=con.getInputStream()){
                            byte[] buf=new byte[4096];int count;
                            while((count=in.read(buf))!=-1){
                                if(bytes.size()+count>524288)throw new java.io.IOException();
                                bytes.write(buf,0,count);
                            }
                        }
                        JSONObject result=new JSONObject(bytes.toString("UTF-8"));
                        org.json.JSONArray days=result.getJSONArray("days");
                        for(int i=0;i<days.length();i++)if(store.restoreMissing(days.getJSONObject(i)))restored++;
                        String cursor=result.isNull("next")?null:java.time.LocalDate.parse(result.getString("next")).toString();
                        if(cursor!=null&&cursor.compareTo(after)<=0)throw new java.io.IOException();
                        after=cursor;
                    }finally{closeBackground(con);}
                }
                int thermal=restoreThermal(store,token);
                int charging=restoreCharging(store,token);
                boolean tariffRestored=false;
                try {
                    JSONObject tariff=tariffRequest(token,null);
                    tariffRestored=tariff!=null&&NatV33Telemetry.restoreTariff(app,tariff);
                } catch(Exception unavailable) { }
                message="กู้คืนประวัติ "+restored+" วัน · อุณหภูมิ "+thermal+" รายการ · ชาร์จ "+charging+" รอบ"+(tariffRestored?" · ราคาค่าไฟ": "");
            }catch(Exception e){message="กู้คืนไม่ได้ กรุณาตรวจโทเคนและการเชื่อมต่อ";}
            final String display=message;
            activity.runOnUiThread(()->{if(!activity.isDestroyed())android.widget.Toast.makeText(activity,display,android.widget.Toast.LENGTH_LONG).show();});
        });
    }

    /** V5.9.1: one finished trip to the owner's own Cloudflare Worker (/v1/trips). Silent when no car code is set. */
    static void sendTrip(Context c,JSONObject trip){
        Context app=c.getApplicationContext();
        IO.execute(()->{
            try{
                String token=token(app,"sync_token");
                if(token.isEmpty())return;
                HttpsURLConnection con=openBackground(TRIPS_API,"/v1/trips");
                try{
                    con.setInstanceFollowRedirects(false);con.setConnectTimeout(6000);con.setReadTimeout(8000);
                    con.setRequestMethod("PUT");con.setDoOutput(true);
                    con.setRequestProperty("Authorization","Bearer "+token);
                    con.setRequestProperty("Content-Type","application/json");
                    try(OutputStream out=con.getOutputStream()){out.write(trip.toString().getBytes(StandardCharsets.UTF_8));}
                    con.getResponseCode();
                }finally{closeBackground(con);}
            }catch(Exception ignored){}
        });
    }

    private static JSONObject tariffRequest(String token,JSONObject row) throws Exception {
        HttpsURLConnection connection=openBackground("/v1/tariff");
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("Authorization","Bearer "+token);
            if(row!=null){
                connection.setRequestMethod("PUT");connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=connection.getOutputStream()){
                    out.write(row.toString().getBytes(StandardCharsets.UTF_8));
                }
                if(connection.getResponseCode()!=204||
                        !Long.toString(row.getLong("revision")).equals(connection.getHeaderField("X-NAT-Tariff-Revision")))
                    throw new java.io.IOException("Tariff backup not acknowledged");
                return null;
            }
            if(connection.getResponseCode()==204)return null;
            if(connection.getResponseCode()!=200)throw new java.io.IOException("Tariff backup unavailable");
            try(InputStream in=connection.getInputStream()){
                java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
                byte[] buf=new byte[1024];int count;
                while((count=in.read(buf))!=-1){
                    if(out.size()+count>4096)throw new java.io.IOException("Tariff response too large");
                    out.write(buf,0,count);
                }
                return new JSONObject(out.toString("UTF-8"));
            }
        } finally { closeBackground(connection); }
    }

    private static int restoreThermal(NatHistoryStore store,String token) throws Exception {
        long cursor=-1;
        int restored=0;
        while(true){
            HttpsURLConnection con=(HttpsURLConnection)new URL(API+"/v1/thermal/backup?after="+cursor).openConnection();
            try{
                con.setInstanceFollowRedirects(false);con.setConnectTimeout(6000);con.setReadTimeout(8000);
                con.setRequestProperty("Authorization","Bearer "+token);
                if(con.getResponseCode()!=200)throw new java.io.IOException("Thermal backup unavailable");
                JSONObject page;
                try(InputStream in=con.getInputStream()){
                    java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
                    byte[] buffer=new byte[4096];int count;
                    while((count=in.read(buffer))!=-1){
                        if(bytes.size()+count>65536)throw new java.io.IOException("Thermal backup too large");
                        bytes.write(buffer,0,count);
                    }
                    page=new JSONObject(bytes.toString("UTF-8"));
                }
                org.json.JSONArray samples=page.getJSONArray("samples");
                if(samples.length()>100)throw new java.io.IOException("Invalid thermal page");
                restored+=store.restoreThermal(samples);
                if(page.isNull("next"))return restored;
                long next=page.getLong("next");
                if(next<=cursor)throw new java.io.IOException("Invalid thermal cursor");
                cursor=next;
            }finally{closeBackground(con);}
        }
    }

    private static JSONObject chargeRequest(String token,String after,JSONObject record) throws Exception {
        HttpsURLConnection con=openBackground("/v1/charging"+(after==null?"":"?after="+after));
        try{
            con.setInstanceFollowRedirects(false);con.setConnectTimeout(6000);con.setReadTimeout(8000);
            con.setRequestProperty("Authorization","Bearer "+token);
            if(record!=null){
                con.setRequestMethod("PUT");con.setDoOutput(true);con.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=con.getOutputStream()){out.write(record.toString().getBytes(StandardCharsets.UTF_8));}
                if(con.getResponseCode()!=204)throw new java.io.IOException("Charging sync HTTP "+con.getResponseCode());
                JSONObject receipt=record.optJSONObject("receipt");
                if(receipt!=null&&!Long.toString(receipt.getLong("revision")).equals(con.getHeaderField("X-NAT-Receipt-Revision")))
                    throw new java.io.IOException("Charging receipt not acknowledged");
                return null;
            }
            if(con.getResponseCode()!=200)throw new java.io.IOException("Charging backup HTTP "+con.getResponseCode());
            try(InputStream stream=con.getInputStream()){
                java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
                byte[] buffer=new byte[4096];int n;
                while((n=stream.read(buffer))!=-1){
                    if(out.size()+n>65536)throw new java.io.IOException("Charging backup too large");
                    out.write(buffer,0,n);
                }
                return new JSONObject(out.toString("UTF-8"));
            }
        }finally{closeBackground(con);}
    }

    private static int restoreCharging(NatHistoryStore store,String token) throws Exception {
        String after="";
        int restored=0;
        do{
            JSONObject page=chargeRequest(token,after,null);
            org.json.JSONArray rows=page.getJSONArray("sessions");
            if(rows.length()>100)throw new java.io.IOException("Invalid charging page");
            for(int i=0;i<rows.length();i++)if(store.saveCharging(rows.getJSONObject(i),true))restored++;
            String cursor=page.isNull("next")?null:page.getString("next");
            if(cursor!=null&&(!cursor.matches("[a-f0-9-]{36}")||cursor.compareTo(after)<=0))
                throw new java.io.IOException("Invalid charging cursor");
            after=cursor;
        }while(after!=null);
        return restored;
    }

    static String connectionInfo(Context c){
        SharedPreferences p=prefs(c);
        int auth=p.getInt("auth_http",0);
        String mode=!p.contains("sync_token")?"PAIRING REQUIRED":auth==200?"CONNECTED (authenticated)":
            auth==401||auth==403?"AUTHENTICATION FAILED · Pair with Phone":checkingIdentity?"CONNECTING":"OFFLINE / authentication not verified";
        return mode+"\nDevice: "+p.getString("device_label","N/A")+"\nDevice ID: "+p.getString("device_id","N/A")
            +"\nToken configured: "+p.contains("sync_token")+"\nLast attempt: "+time(p.getLong("attempt_at",0))
            +"\nLast server ACK: "+time(p.getLong("ack_at",0))+"\nLast HTTP: "+(p.getInt("last_http",0)==0?"N/A":p.getInt("last_http",0))
            +"\nLast error: "+p.getString("error","N/A")+"\n"+status(c)+"\n"+thermalStatus(c);
    }

    private static String time(long at){return at==0?"N/A":new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss z",java.util.Locale.ROOT).format(new java.util.Date(at));}
    private static void note(Context app,int code,String error,boolean acknowledged){
        SharedPreferences.Editor e=prefs(app).edit().putLong("attempt_at",System.currentTimeMillis())
            .putInt("last_http",code).putString("error",error);
        if(acknowledged)e.putLong("ack_at",System.currentTimeMillis());
        e.apply();
    }

    private static long nextIdentity;
    private static long identityDelay=15000;
    private static final java.util.ArrayList<Runnable> identityCallbacks=new java.util.ArrayList<>();
    private static volatile boolean checkingIdentity;

    static synchronized void checkOnStartup(Context context){
        if(NatBatteryGuardian.optionalPaused())return;
        if(SystemClock.elapsedRealtime()>=nextIdentity&&prefs(context).contains("sync_token"))
            testConnection(context,null);
    }

    static void connect(Context context,Runnable finished){
        Context app=context.getApplicationContext();
        testConnection(app,()->{
            if(prefs(app).getInt("auth_http",0)==200)syncNow(app);
            finished.run();
        });
    }

    static void disconnect(Context context,Runnable finished){
        Context app=context.getApplicationContext();
        IO.execute(()->{
            try{
                String access=token(app,"sync_token");
                if(!access.isEmpty()){
                    HttpsURLConnection con=(HttpsURLConnection)new URL(UpdateCheck.NAT_OTA+"/pair/revoke").openConnection();
                    try{
                        con.setRequestMethod("POST");
                        con.setInstanceFollowRedirects(false);
                        con.setConnectTimeout(6000);
                        con.setReadTimeout(8000);
                        con.setRequestProperty("Authorization","Bearer "+access);
                        int code=con.getResponseCode();
                        if(code!=200&&code!=401)throw new java.io.IOException("Revoke HTTP "+code);
                    }finally{closeBackground(con);}
                }
                configure(app,"sync_token","");
            }catch(Exception error){
                note(app,0,"Disconnect: "+error.getClass().getSimpleName(),false);
            }
            Utils.runOnMainThread(finished);
        });
    }

    static synchronized void testConnection(Context context,Runnable finished){
        if(finished!=null)identityCallbacks.add(finished);
        if(checkingIdentity)return;
        checkingIdentity=true;
        Context app=context.getApplicationContext();
        IO.execute(()->{
            HttpsURLConnection con=null;
            int code=0;
            try{
                String access=token(app,"sync_token");
                if(access.isEmpty()){note(app,0,"Pairing required",false);return;}
                con=(HttpsURLConnection)new URL(API+"/v1/device").openConnection();
                con.setInstanceFollowRedirects(false);con.setConnectTimeout(6000);con.setReadTimeout(8000);
                con.setRequestProperty("Authorization","Bearer "+access);
                code=con.getResponseCode();
                if(code==200){
                    java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
                    try(InputStream input=con.getInputStream()){
                        byte[] buf=new byte[1024];int n;
                        while((n=input.read(buf))!=-1){if(out.size()+n>8192)throw new java.io.IOException("Unexpected identity response");out.write(buf,0,n);}
                    }
                    JSONObject device=new JSONObject(out.toString("UTF-8")).getJSONObject("device");
                    prefs(app).edit().putString("device_id",device.getString("device_id")).putString("device_label",device.getString("label")).apply();
                }
                prefs(app).edit().putInt("auth_http",code).apply();
                note(app,code,code==200?"N/A":"Authentication HTTP "+code,false);
            }catch(Exception e){
                prefs(app).edit().putInt("auth_http",0).apply();
                note(app,code,e.getClass().getSimpleName(),false);
            }finally{
                closeBackground(con);
                java.util.List<Runnable> callbacks;
                synchronized(NatCloudSync.class){
                    int auth=prefs(app).getInt("auth_http",0);
                    identityDelay=auth==200?15000:Math.min(identityDelay*2,1800000);
                    nextIdentity=SystemClock.elapsedRealtime()+(auth==200?900000:identityDelay);
                    checkingIdentity=false;
                    callbacks=new java.util.ArrayList<>(identityCallbacks);
                    identityCallbacks.clear();
                }
                Utils.runOnMainThread(()->callbacks.forEach(Runnable::run));
            }
        });
    }

    static synchronized void syncNow(Context c){
        next=nextLive=nextThermal=0;
        schedule(c);scheduleThermal(c);
        BydEnergyReader.Sample sample=latestLiveSample;
        if(sample!=null)offerLive(c,sample);
    }

    private static final class ArrivalReading {
        final Integer percent;
        final long at;
        ArrivalReading(Integer percent,long at){this.percent=percent;this.at=at;}
    }
    private static volatile ArrivalReading arrival;
    private static volatile BydEnergyReader.Sample latestLiveSample;
    static void observeArrival(Integer percent) {
        if(!NatSplitMath.validSoc(percent)){arrival=null;return;}
        arrival=new ArrivalReading(percent,SystemClock.elapsedRealtime());
    }

    private static long nextLive;
    private static boolean sendingLive;
    private static long liveDelay = 30000;

    static synchronized void offerLive(Context c, BydEnergyReader.Sample sample) {
        if(NatBatteryGuardian.optionalPaused())return;
        latestLiveSample=sample;
        final long now = SystemClock.elapsedRealtime();
        if (sendingLive || now < nextLive || now < sample.elapsed || now-sample.elapsed > 15000
                || !Double.isFinite(sample.soc) || sample.soc < 0 || sample.soc > 100
                || !prefs(c).contains("sync_token")) return;
        Context app = c.getApplicationContext();
        final long sampled = sample.wall, elapsed = sample.elapsed;
        final double soc = sample.soc, speed = sample.speedKmh;
        final int odometer=sample.mileage;
        final double range=NatFieldTelemetry.range();
        final NatRealRange.Snapshot measured=NatRealRange.fresh();
        ArrivalReading route=arrival;
        final Integer arrivalSoc=route!=null&&NatSplitMath.fresh(now,route.at,2500)?route.percent:null;
        sendingLive = true;
        LIVE_IO.execute(() -> {
            HttpsURLConnection con = null;
            boolean success = false;
            try {
                if (SystemClock.elapsedRealtime()-elapsed > 15000) return;
                String access = token(app,"sync_token");
                if (access.isEmpty()) return;
                JSONObject row = new JSONObject().put("sampled_ms",sampled).put("soc",soc)
                        .put("speed_kmh",Double.isFinite(speed) && speed>=0 && speed<=250 ? speed : JSONObject.NULL)
                        .put("odometer_km",odometer>=0?odometer/10.0:JSONObject.NULL)
                        .put("nat_release",NatBuildInfo.release()).put("version_code",UpdateCheck.installedCode(app))
                        .put("sdk_range_km",Double.isFinite(range)&&range>=0&&range<=1500?range:JSONObject.NULL)
                        .put("nat_range_km",measured!=null&&Double.isFinite(measured.estimate.range)
                                &&measured.estimate.range<=1500?measured.estimate.range:JSONObject.NULL)
                        .put("learned_consumption",measured!=null&&Double.isFinite(measured.estimate.consumption)
                                ?measured.estimate.consumption:JSONObject.NULL)
                        .put("range_confidence",measured==null?"insufficient_data":measured.estimate.confidence)
                        .put("arrival_soc",arrivalSoc==null?JSONObject.NULL:arrivalSoc);
                con = openBackground("/v1/live");
                con.setInstanceFollowRedirects(false);
                con.setConnectTimeout(6000); con.setReadTimeout(8000);
                con.setRequestMethod("PUT"); con.setDoOutput(true);
                con.setRequestProperty("Authorization","Bearer "+access);
                con.setRequestProperty("Content-Type","application/json");
                try(OutputStream stream=con.getOutputStream()){stream.write(row.toString().getBytes(StandardCharsets.UTF_8));}
                int code=con.getResponseCode();
                success=code==204;
                note(app,code,success?"N/A":"Live HTTP "+code,success);
            } catch(Exception unavailable) {
                note(app,0,unavailable.getClass().getSimpleName(),false);
            } finally {
                closeBackground(con);
                synchronized(NatCloudSync.class){
                    sendingLive=false;
                    liveDelay=success?30000:Math.min(liveDelay*2,1800000);
                    nextLive=SystemClock.elapsedRealtime()+liveDelay;
                }
            }
        });
    }

    private static long nextThermal, thermalDelay=30000;
    private static boolean sendingThermal;
    private static volatile String thermalStatus="Waiting for sync";
    static String thermalStatus(Context c){return prefs(c).contains("sync_token")?thermalStatus:"Cloud sync disabled";}

    // Same bounded network executor as history; durable rows are acknowledged only after HTTP 204.
    static synchronized void scheduleThermal(Context c){
        if(NatBatteryGuardian.optionalPaused())return;
        Context app=c.getApplicationContext();
        if(sendingThermal || SystemClock.elapsedRealtime()<nextThermal || !prefs(app).contains("sync_token"))return;
        sendingThermal=true;
        IO.execute(()->{
            boolean success=false, more=false;
            try{
                String access=token(app,"sync_token");
                if(access.isEmpty())return;
                NatHistoryStore store=NatHistoryStore.get(app);
                org.json.JSONArray rows=store.pendingThermal();
                if(rows.length()==0){success=true;thermalStatus="No pending thermal samples";return;}
                HttpsURLConnection con=openBackground("/v1/thermal");
                try{
                    con.setInstanceFollowRedirects(false);con.setConnectTimeout(6000);con.setReadTimeout(8000);
                    con.setRequestMethod("PUT");con.setDoOutput(true);
                    con.setRequestProperty("Authorization","Bearer "+access);
                    con.setRequestProperty("Content-Type","application/json");
                    byte[] data=new JSONObject().put("samples",rows).toString().getBytes(StandardCharsets.UTF_8);
                    try(OutputStream out=con.getOutputStream()){out.write(data);}
                    int code=con.getResponseCode();
                    if(code!=204){thermalStatus="Pending • HTTP "+code;return;}
                    store.acknowledgeThermal(rows);
                    more=rows.length()==32;
                    success=true;thermalStatus="Thermal samples synced";
                }finally{closeBackground(con);}
            }catch(Exception e){thermalStatus="Pending • "+e.getClass().getSimpleName();}
            finally{
                synchronized(NatCloudSync.class){
                    sendingThermal=false;
                    nextThermal=SystemClock.elapsedRealtime()+(success?(more?30000:300000):thermalDelay);
                    thermalDelay=success?30000:Math.min(thermalDelay*2,1800000);
                }
            }
        });
    }

    static synchronized void schedule(Context context) {
        if(NatBatteryGuardian.optionalPaused())return;
        Context app=context.getApplicationContext();
        if(running || SystemClock.elapsedRealtime()<next || !prefs(app).contains("sync_token"))return;
        running=true;
        IO.execute(()->{
            boolean success=false;
            try{
                NatHistoryStore db=NatHistoryStore.get(app);
                String token=token(app,"sync_token");
                for(int n=0;n<7;n++){
                    JSONObject row=db.record(null,true);
                    if(row==null)break;
                    HttpsURLConnection con=openBackground("/v1/day");
                    try{
                        con.setInstanceFollowRedirects(false);
                        con.setConnectTimeout(6000);con.setReadTimeout(8000);
                        con.setRequestMethod("PUT");con.setDoOutput(true);
                        con.setRequestProperty("Authorization","Bearer "+token);
                        con.setRequestProperty("Content-Type","application/json");
                        try(OutputStream out=con.getOutputStream()){out.write(row.toString().getBytes(StandardCharsets.UTF_8));}
                        int code=con.getResponseCode();
                        note(app,code,code==204?"N/A":"Daily HTTP "+code,code==204);
                        if(code!=204){status="HTTP "+code;return;}
                        db.acknowledge(row.getString("day"),row.getLong("revision"));
                    }finally{closeBackground(con);}
                }
                JSONObject tariff=NatV33Telemetry.pendingTariff(app);
                boolean tariffPending=tariff!=null;
                if(tariff!=null){
                    try {
                        tariffRequest(token,tariff);
                        NatV33Telemetry.acknowledgeTariff(app,tariff.getLong("revision"));
                        tariffPending=false;
                    } catch(Exception unavailable) { }
                }
                org.json.JSONArray charges=db.charging(true);
                for(int i=0;i<charges.length();i++){
                    JSONObject row=charges.getJSONObject(i);
                    chargeRequest(token,null,row);
                    db.acknowledgeCharging(row);
                }
                status=tariffPending?"รอสำรองราคาค่าไฟ":"ตรวจคิวแล้ว";success=true;
            }catch(Exception e){status="รอซิงก์ • "+e.getClass().getSimpleName();}
            finally{
                synchronized(NatCloudSync.class){
                    running=false;
                    next=SystemClock.elapsedRealtime()+(success?300000:retry);
                    retry=success?30000:Math.min(retry*2,1800000);
                }
            }
        });
    }
}
