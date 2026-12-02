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
    private static long cachedAt;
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
        if(NatHistoryScreen.moving())return;
        new AlertDialog.Builder(a).setTitle("ค้นหาสถานี Mfinity ใกล้รถ • 50 กม.")
            .setItems(new String[]{"ทุกประเภท","AC","DC","Cloud Sync"},(d,i)->{
                if(NatHistoryScreen.moving())return;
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

    private static void search(Activity a,Location origin,String type,Results callback){
        HttpsURLConnection connection=null;
        try{
            String token=NatCloudSync.token(a,"ev_token");
            String endpoint=WORKER;
            if(token.isEmpty()){
                token=NatCloudSync.token(a,"sync_token");
                endpoint=NatCloudSync.API+"/v1/stations";
            }
            if(token.isEmpty())throw new IllegalStateException("เชื่อมต่อรถผ่าน Smart EV → Cloud Sync");
            URL url=new URL(endpoint+"?lat="+origin.getLatitude()+"&lon="+origin.getLongitude()+"&radius=50&type="+type);
            byte[] authorization=MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            long now=SystemClock.elapsedRealtime();
            boolean hit=cached!=null&&url.toString().equals(cachedUrl)
                    &&MessageDigest.isEqual(authorization,cachedAuthorization)&&now-cachedAt<CACHE_MS;
            JSONArray rows=cached;
            if(!hit){
                connection=(HttpsURLConnection)url.openConnection();
                connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(6000);connection.setReadTimeout(10000);
                connection.setRequestProperty("Authorization","Bearer "+token);
                int code=connection.getResponseCode();
                if(code==429)throw new IllegalStateException("ค้นหาถี่เกินไป กรุณาลองอีกครั้งภายหลัง");
                if(code!=200)throw new IllegalStateException("EV Worker HTTP "+code);
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                try(InputStream in=connection.getInputStream()){
                    byte[] buffer=new byte[8192];int n;
                    while((n=in.read(buffer))!=-1){
                        if(bytes.size()+n>4194304)throw new IllegalStateException("ข้อมูลเกินขนาดที่รองรับ");
                        bytes.write(buffer,0,n);
                    }
                }
                rows=new JSONObject(bytes.toString("UTF-8")).getJSONArray("stations");
                cached=bytes.size()<=1048576?rows:null;
                cachedUrl=url.toString();cachedAuthorization=authorization;cachedAt=SystemClock.elapsedRealtime();
            }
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
            stations.sort(Comparator.comparingDouble(s->s.meters));
            a.runOnUiThread(() -> callback.accept(stations, null, fetchedAt));
        }catch(Exception error){
            String message=error instanceof IllegalStateException?error.getMessage():"ติดต่อบริการสถานีไม่ได้";
            a.runOnUiThread(() -> callback.accept(Collections.emptyList(), message, 0));
        }finally{if(connection!=null)connection.disconnect();}
    }
    private static boolean usable(Activity a){return !a.isFinishing()&&!a.isDestroyed()&&!NatHistoryScreen.moving();}
    static final class Station{
        final JSONObject data;final double lat,lon;final float meters;final String name;
        Station(JSONObject r,double lat,double lon,float meters){
            data=r;this.lat=lat;this.lon=lon;this.meters=meters;
            String label=r.isNull("name")?null:NatFavoriteRules.name(r.optString("name"));
            name=label==null?"สถานี "+r.optString("stationId"):label;
        }
        public String toString(){return String.format(Locale.US,"%s  ·  %.1f กม.",name,meters/1000);}
    }
    private static void list(Activity a,List<Station> rows,String type,long ageMs){
        if(rows.isEmpty()){Toast.makeText(a,"ไม่พบสถานีในพื้นที่ที่ค้นหา",Toast.LENGTH_LONG).show();return;}
        ArrayAdapter<Station> items=new ArrayAdapter<>(a,android.R.layout.simple_list_item_1,rows);
        new AlertDialog.Builder(a).setTitle("สถานีใกล้รถ • "+type+" • "+rows.size()+" แห่ง"+(ageMs>=1000?" · โหลดเมื่อ "+ageMs/1000+" วินาทีก่อน":"")).setAdapter(items,(d,i)->{
            if(!usable(a))return;
            Station s=rows.get(i);JSONObject kw=s.data.optJSONObject("maxPowerKwByType");
            StringBuilder info=new StringBuilder(s.toString()).append("\n");
            if(kw!=null)for(String kind:new String[]{"AC","DC"}){double v=kw.optDouble(kind);if(Double.isFinite(v)&&v>0)info.append(kind).append("  ").append(v).append(" kW\n");}
            info.append("กำลังสูงสุดตามข้อมูลของ API\n")
                .append("ผู้ให้บริการ / หัวต่อ / สถานะ / เวลาเปิด / ราคา: N/A\n")
                .append("เปิดพิกัดเพื่อดูสถานี · เพิ่มจุดแวะได้จาก Google Maps เมื่อรองรับ");
            String coord=s.lat+","+s.lon;
            new AlertDialog.Builder(a).setTitle(s.name).setMessage(info).setNegativeButton("ปิด",null)
                .setNeutralButton("บันทึกสถานีโปรด",(dlg,w)->{
                    if(usable(a))NatFavorites.saveStation(a,s.name,coord);
                })
                .setPositiveButton("ดูพิกัดบนแผนที่",(dlg,w)->{
                    if(!usable(a))return;
                    Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse("geo:"+coord+"?q="+Uri.encode(coord+"("+s.name+")")));
                    intent.setPackage(a.getPackageName());
                    if(intent.resolveActivity(a.getPackageManager())!=null)a.startActivity(intent);
                    else Toast.makeText(a,"Maps รุ่นนี้ไม่รองรับการเปิดพิกัด",Toast.LENGTH_LONG).show();
                }).show();
        }).setNegativeButton("ปิด",null).show();
    }
}
