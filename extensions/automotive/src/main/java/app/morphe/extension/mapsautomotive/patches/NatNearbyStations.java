package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.SystemClock;
import android.widget.*;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

// A selected result opens in the host map through its supported geo intent.
final class NatNearbyStations {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final AtomicBoolean SEARCHING=new AtomicBoolean();
    private static final long CACHE_MS=90_000;
    // Accessed only on IO. One bounded response, keyed by endpoint, authorization and exact search.
    private static JSONArray cached;
    private static byte[] cachedAuthorization;
    private static String cachedUrl;
    private static long cachedAt,retryAfter;
    private static final String WORKER="https://nat-ev-stations-v32.mahcomsci50.workers.dev/stations";
    static Location location(Activity a) {
        LocationManager lm=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);
        if(lm==null)return null;
        Location best=null;
        for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){
            try {
                Location l=lm.getLastKnownLocation(provider);
                if(l==null)continue;
                long age=SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos();
                if(age>=0 && age<=120000000000L && (best==null||l.getElapsedRealtimeNanos()>best.getElapsedRealtimeNanos()))best=l;
            }catch(SecurityException | IllegalArgumentException ignored){}
        }
        return best;
    }
    static void show(Activity a){
        NatCockpitStyle.dialog(a).setTitle("ค้นหาสถานี Mfinity ใกล้รถ • 50 กม.")
            .setItems(new String[]{"ทุกประเภท","AC","DC","Cloud Sync"},(d,i)->{
                        if(i==3){NatCloudCenter.show(a);return;}
                Location loc=location(a);
                if(loc==null){Toast.makeText(a,"ยังไม่มีตำแหน่ง GPS ล่าสุด หรือไม่ได้รับสิทธิ์ตำแหน่ง",Toast.LENGTH_LONG).show();return;}
                String type=new String[]{"ALL","AC","DC"}[i];
                if(!SEARCHING.compareAndSet(false,true)){
                    Toast.makeText(a,"กำลังค้นหาสถานี",Toast.LENGTH_SHORT).show();return;
                }
                IO.execute(()->{try{search(a,loc,type);}finally{SEARCHING.set(false);}});
            }).setNegativeButton("ปิด",null).show();
    }
    interface Results {
        void accept(List<Station> stations, String error, long ageMs);
    }

    static void recommendations(Activity a, Location origin, Results callback) {
        IO.execute(() -> search(a, origin, "ALL", callback));
    }

    private static void search(Activity a, Location origin, String type) {
        search(a, origin, type, (stations, error, age) -> {
            if (!usable(a)) return;
            if (error == null) list(a, stations, type, age);
            else Toast.makeText(a, error, Toast.LENGTH_LONG).show();
        });
    }

    static final String PAIR_REQUIRED="ยังไม่มีสิทธิ์ค้นหาสถานี · จับคู่โทรศัพท์";
    static final String AUTH_REJECTED="สิทธิ์ค้นหาสถานีหมดอายุหรือถูกปฏิเสธ · จับคู่โทรศัพท์อีกครั้ง";

    private static String readableToken(Activity a,String name) {
        try { return NatCloudSync.token(a,name); }
        catch(Exception unavailable) { return ""; }
    }

    private static final class StationHttp extends java.io.IOException {
        final int code;
        StationHttp(int code){this.code=code;}
    }

    private static JSONArray request(String endpoint,String token,Location origin,String type) throws Exception {
        URL url=new URL(endpoint+"?lat="+origin.getLatitude()+"&lon="+origin.getLongitude()+"&radius=50&type="+type);
        byte[] authorization=MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        long now=SystemClock.elapsedRealtime();
        if(cached!=null&&url.toString().equals(cachedUrl)
                &&MessageDigest.isEqual(authorization,cachedAuthorization)&&now-cachedAt<CACHE_MS) return cached;
        HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("Authorization","Bearer "+token);
            int code=connection.getResponseCode();
            if(code!=200)throw new StationHttp(code);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream in=connection.getInputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){
                    if(bytes.size()+n>4194304)throw new IllegalStateException("ข้อมูลสถานีเกินขนาดที่รองรับ");
                    bytes.write(buffer,0,n);
                }
            }
            JSONArray rows=new JSONObject(bytes.toString("UTF-8")).getJSONArray("stations");
            cached=bytes.size()<=1048576?rows:null;
            cachedUrl=url.toString();cachedAuthorization=authorization;cachedAt=SystemClock.elapsedRealtime();
            return rows;
        } finally { connection.disconnect(); }
    }

    private static JSONArray fetch(Activity a,Location origin,String type) throws Exception {
        // A paired device credential belongs to the NAT cloud, never the dedicated EV Worker.
        String sync=readableToken(a,"sync_token"), ev=readableToken(a,"ev_token");
        StationHttp rejection=null;
        if(!sync.isEmpty()){
            try { return request(NatCloudSync.API+"/v1/stations",sync,origin,type); }
            catch(StationHttp error){
                if(ev.isEmpty()||!NatChargingRescueRules.canTryStationFallback(error.code))throw error;
                rejection=error;
            }
        }
        if(!ev.isEmpty()){
            try { return request(WORKER,ev,origin,type); }
            catch(StationHttp error){
                if(rejection!=null&&rejection.code>=500&&(error.code==401||error.code==403))throw rejection;
                throw error;
            }
        }
        throw new IllegalStateException(PAIR_REQUIRED);
    }

    static void offlineNearby(Activity a,Location origin,String type,Results callback){
        IO.execute(()->{
            try{
                List<Station> rows=NatOfflineStations.nearby(a.getApplicationContext(),origin,type);
                a.runOnUiThread(()->callback.accept(rows,null,0));
            }catch(Exception failure){a.runOnUiThread(()->callback.accept(Collections.emptyList(),"ฐานข้อมูล EV ไม่พร้อม",0));}
        });
    }

    private static void search(Activity a,Location origin,String type,Results callback){
        List<Station> offline;
        try {offline=NatOfflineStations.nearby(a.getApplicationContext(),origin,type);}
        catch(Exception unavailable){offline=Collections.emptyList();}
        final List<Station> baseline=offline;
        try {
            if(SystemClock.elapsedRealtime()<retryAfter&&!baseline.isEmpty()){
                a.runOnUiThread(()->callback.accept(baseline,null,0));return;
            }
            JSONArray rows=fetch(a,origin,type);
            final long fetchedAt=SystemClock.elapsedRealtime()-cachedAt;
            List<Station> stations=new ArrayList<>();
            Set<String> ids=new HashSet<>();Set<String> points=new HashSet<>();
            float[] meters=new float[1];
            for(int i=0;i<rows.length();i++){
                JSONObject r=rows.optJSONObject(i);
                if(r==null||r.isNull("stationId"))continue;
                String id=r.optString("stationId","").trim();
                double lat=r.optDouble("lat"),lon=r.optDouble("lon");
                if(id.isEmpty()||!Double.isFinite(lat)||Math.abs(lat)>90||!Double.isFinite(lon)||Math.abs(lon)>180)continue;
                String point=(lat==0?0:lat)+","+(lon==0?0:lon);
                if(ids.contains(id)||points.contains(point))continue;
                ids.add(id);points.add(point);
                Location.distanceBetween(origin.getLatitude(),origin.getLongitude(),lat,lon,meters);
                stations.add(new Station(r,lat,lon,meters[0]));
            }
            for(Station station:baseline){
                if(ids.add(station.data.optString("stationId"))&&points.add(station.lat+","+station.lon))stations.add(station);
            }
            stations.sort(Comparator.comparingDouble(s->s.meters));
            a.runOnUiThread(() -> callback.accept(stations, null, fetchedAt));
        }catch(Exception error){
            int code=error instanceof StationHttp?((StationHttp)error).code:0;
            if(code==429||code==503)retryAfter=SystemClock.elapsedRealtime()+120000;
            if(!baseline.isEmpty()){
                a.runOnUiThread(()->callback.accept(baseline,null,0));
                return;
            }
            String message=code==401||code==403?AUTH_REJECTED:
                code==429?"บริการจำกัดจำนวนคำขอ · ลองอีกครั้งภายหลัง":
                code==503?"บริการสถานีไม่พร้อม (HTTP 503)":
                code!=0?"บริการสถานีตอบ HTTP "+code:
                error instanceof org.json.JSONException?"บริการส่งข้อมูลสถานีผิดรูปแบบ":
                error instanceof IllegalStateException?error.getMessage():"ติดต่อบริการสถานีไม่ได้";
            a.runOnUiThread(() -> callback.accept(Collections.emptyList(), message, 0));
        }
    }
    private static boolean usable(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    static final class Station{
        final JSONObject data;final double lat,lon;final float meters;final String name;
        Station(JSONObject r,double lat,double lon,float meters){
            data=r;this.lat=lat;this.lon=lon;this.meters=meters;
            String label=r.isNull("name")?null:NatFavoriteRules.name(r.optString("name"));
            name=label==null?"Unknown · "+r.optString("stationId"):label;
        }
        public String toString(){return String.format(Locale.US,"%s  ·  %.1f กม.",name,meters/1000);}
    }
    private static void list(Activity a,List<Station> rows,String type,long ageMs){
        if(rows.isEmpty()){Toast.makeText(a,"ไม่พบสถานีในพื้นที่ที่ค้นหา",Toast.LENGTH_LONG).show();return;}
        ArrayAdapter<Station> items=new ArrayAdapter<>(a,android.R.layout.simple_list_item_1,rows);
        NatCockpitStyle.dialog(a).setTitle("สถานีใกล้รถ • "+type+" • "+rows.size()+" แห่ง"+(ageMs>=1000?" · โหลดเมื่อ "+ageMs/1000+" วินาทีก่อน":"")).setAdapter(items,(d,i)->{
            if(!usable(a))return;
            Station s=rows.get(i);JSONObject kw=s.data.optJSONObject("maxPowerKwByType");
            StringBuilder info=new StringBuilder(s.toString()).append("\n");
            if(kw!=null)for(String kind:new String[]{"AC","DC"}){double v=kw.optDouble(kind);if(Double.isFinite(v)&&v>0)info.append(kind).append("  ").append(v).append(" kW\n");}
            info.append("แหล่งข้อมูล: ").append(s.data.optString("dataSource","EV Worker")).append(" · กำลังสูงสุดที่บันทึกไว้\n")
                .append("ผู้ให้บริการ / หัวต่อ / สถานะ / เวลาเปิด / ราคา: N/A\n")
                .append("เปิดพิกัดเพื่อดูสถานี · เพิ่มจุดแวะได้จาก Google Maps เมื่อรองรับ");
            String coord=s.lat+","+s.lon;
            NatCockpitStyle.dialog(a).setTitle(s.name).setMessage(info).setNegativeButton("ปิด",null)
                .setNeutralButton("บันทึกสถานีโปรด",(dlg,w)->{
                    if(usable(a))NatUiInteraction.whenEditable(a,()->NatFavorites.saveStation(a,s.name,coord));
                })
                .setPositiveButton("ดูพิกัดบนแผนที่",(dlg,w)->{
                    if(!usable(a)||!NatUiInteraction.canEdit(a))return;
                    Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse("geo:"+coord+"?q="+Uri.encode(coord+"("+s.name+")")));
                    intent.setPackage(a.getPackageName());
                    if(intent.resolveActivity(a.getPackageManager())!=null)a.startActivity(intent);
                    else Toast.makeText(a,"Maps รุ่นนี้ไม่รองรับการเปิดพิกัด",Toast.LENGTH_LONG).show();
                }).show();
        }).setNegativeButton("ปิด",null).show();
    }
}
