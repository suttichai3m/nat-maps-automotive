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
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

// A selected result opens in the host map through its supported geo intent.
final class NatNearbyStations {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final String WORKER="https://nat-ev-stations-v32.mahcomsci50.workers.dev/stations";
    private static Location location(Activity a) {
        LocationManager lm=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);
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
        new AlertDialog.Builder(a).setTitle("สถานี Mfinity ใกล้รถ • 50 กม.")
            .setItems(new String[]{"ทุกประเภท","AC","DC","ตั้งค่าโทเคนสถานี"},(d,i)->{
                if(NatHistoryScreen.moving())return;
                if(i==3){NatHistoryScreen.credentials(a,"ev_token","โทเคนของ EV Worker");return;}
                Location loc=location(a);
                if(loc==null){Toast.makeText(a,"ยังไม่มีตำแหน่ง GPS ล่าสุด หรือไม่ได้รับสิทธิ์ตำแหน่ง",Toast.LENGTH_LONG).show();return;}
                String type=new String[]{"ALL","AC","DC"}[i];
                IO.execute(()->search(a,loc,type));
            }).setNegativeButton("ปิด",null).show();
    }
    private static void search(Activity a,Location origin,String type){
        HttpsURLConnection connection=null;
        try{
            String token=NatCloudSync.token(a,"ev_token");
            String endpoint=WORKER;
            if(token.isEmpty()){
                token=NatCloudSync.token(a,"sync_token");
                endpoint=NatCloudSync.API+"/v1/stations";
            }
            if(token.isEmpty())throw new IllegalStateException("กรุณาตั้งค่าโทเคนรถใน Daily History");
            URL url=new URL(endpoint+"?lat="+origin.getLatitude()+"&lon="+origin.getLongitude()+"&radius=50&type="+type);
            connection=(HttpsURLConnection)url.openConnection();
            connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(6000);connection.setReadTimeout(10000);
            connection.setRequestProperty("Authorization","Bearer "+token);
            int code=connection.getResponseCode();if(code!=200)throw new IllegalStateException("EV Worker HTTP "+code);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(InputStream in=connection.getInputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){
                    if(bytes.size()+n>4194304)throw new IllegalStateException("ข้อมูลเกินขนาดที่รองรับ");
                    bytes.write(buf,0,n);
                }
            }
            JSONArray rows=new JSONObject(bytes.toString("UTF-8")).getJSONArray("stations");
            List<Station> stations=new ArrayList<>();
            Set<String> ids=new HashSet<>();Set<String> points=new HashSet<>();
            for(int i=0;i<rows.length();i++){
                JSONObject r=rows.optJSONObject(i);
                if(r==null||r.isNull("stationId"))continue;
                String id=r.optString("stationId","").trim();
                double lat=r.optDouble("lat"),lon=r.optDouble("lon");
                if(id.isEmpty()||!Double.isFinite(lat)||Math.abs(lat)>90||!Double.isFinite(lon)||Math.abs(lon)>180)continue;
                String point=lat+","+lon;
                if(ids.contains(id)||points.contains(point))continue;
                ids.add(id);points.add(point);
                float[] meters=new float[1];Location.distanceBetween(origin.getLatitude(),origin.getLongitude(),lat,lon,meters);
                stations.add(new Station(r,lat,lon,meters[0]));
            }
            stations.sort(Comparator.comparingDouble(s->s.meters));
            a.runOnUiThread(()->{if(usable(a))list(a,stations);});
        }catch(Exception error){
            String message=error instanceof IllegalStateException?error.getMessage():"ติดต่อบริการสถานีไม่ได้";
            a.runOnUiThread(()->{if(usable(a))Toast.makeText(a,message,Toast.LENGTH_LONG).show();});
        }finally{if(connection!=null)connection.disconnect();}
    }
    private static boolean usable(Activity a){return !a.isFinishing()&&!a.isDestroyed()&&!NatHistoryScreen.moving();}
    private static final class Station{
        final JSONObject data;final double lat,lon;final float meters;final String name;
        Station(JSONObject r,double lat,double lon,float meters){
            data=r;this.lat=lat;this.lon=lon;this.meters=meters;
            name=r.isNull("name")?"สถานี "+r.optString("stationId"):r.optString("name");
        }
        public String toString(){return String.format(Locale.US,"%s  ·  %.1f กม.",name,meters/1000);}
    }
    private static void list(Activity a,List<Station> rows){
        if(rows.isEmpty()){Toast.makeText(a,"ไม่พบสถานีในพื้นที่ที่ค้นหา",Toast.LENGTH_LONG).show();return;}
        ArrayAdapter<Station> items=new ArrayAdapter<>(a,android.R.layout.simple_list_item_1,rows);
        new AlertDialog.Builder(a).setTitle("สถานีใกล้รถ • "+rows.size()).setAdapter(items,(d,i)->{
            if(!usable(a))return;
            Station s=rows.get(i);JSONObject kw=s.data.optJSONObject("maxPowerKwByType");
            StringBuilder info=new StringBuilder(s.toString()).append("\n");
            if(kw!=null)for(String kind:new String[]{"AC","DC"}){double v=kw.optDouble(kind);if(Double.isFinite(v)&&v>0)info.append(kind).append("  ").append(v).append(" kW\n");}
            info.append("สถานะหัวชาร์จและเวลาเปิดบริการ  N/A");
            new AlertDialog.Builder(a).setTitle(s.name).setMessage(info).setNegativeButton("ปิด",null)
                .setPositiveButton("เปิดจุดนี้บนแผนที่",(dlg,w)->{
                    if(!usable(a))return;
                    String coord=s.lat+","+s.lon;
                    Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse("geo:"+coord+"?q="+Uri.encode(coord+"("+s.name+")")));
                    intent.setPackage(a.getPackageName());
                    if(intent.resolveActivity(a.getPackageManager())!=null)a.startActivity(intent);
                    else Toast.makeText(a,"Maps รุ่นนี้ไม่รองรับการเปิดพิกัด",Toast.LENGTH_LONG).show();
                }).show();
        }).setNegativeButton("ปิด",null).show();
    }
}
