package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.location.Location;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Separate geographic EV display for data that cannot be added to the Google Maps renderer. */
final class NatEvOfflineMap {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final String PREF="nat_ev_offline_v1";
    private NatEvOfflineMap(){}

    static void show(Activity activity){
        if(!usable(activity))return;
        IO.execute(()->{
            try{
                List<NatOfflineStations.Entry> entries=NatOfflineStations.catalog(activity.getApplicationContext());
                activity.runOnUiThread(()->{if(usable(activity))open(activity,entries);});
            }catch(Exception failure){
                activity.runOnUiThread(()->{if(usable(activity))android.widget.Toast.makeText(activity,
                    "ฐานข้อมูล EV ออฟไลน์ไม่พร้อม",android.widget.Toast.LENGTH_LONG).show();});
            }
        });
    }

    private static boolean usable(Activity activity){
        return activity!=null&&!activity.isFinishing()&&!activity.isDestroyed()&&activity.hasWindowFocus();
    }

    private static void open(Activity activity,List<NatOfflineStations.Entry> entries){
        LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
        SharedPreferences prefs=activity.getSharedPreferences(PREF,0);
        TextView caption=new TextView(activity);body.addView(caption);
        MapView map=new MapView(activity,entries,caption,Math.max(0,Math.min(2,prefs.getInt("type",0))),
                prefs.getInt("kw",0),prefs.getBoolean("visible",true));
        body.addView(map,new LinearLayout.LayoutParams(-1,Math.round(activity.getResources().getDisplayMetrics().heightPixels*.51f)));
        LinearLayout controls=new LinearLayout(activity);body.addView(controls);
        for(int i=0;i<3;i++){
            final int type=i;
            button(controls,new String[]{"ALL","AC","DC"}[i],()->save(activity,prefs,"type",type,()->{map.filter=type;map.invalidate();}));
        }
        button(controls,"kW",()->NatCockpitStyle.dialog(activity).setTitle("กำลังสูงสุดที่บันทึกไว้")
            .setItems(new String[]{"ทุกระดับ","≥ 22 kW","≥ 50 kW","≥ 120 kW"},(dialog,i)->{
                int kw=new int[]{0,22,50,120}[i];
                save(activity,prefs,"kw",kw,()->{map.minKw=kw;map.invalidate();});
            }).show());
        button(controls,"−",()->map.zoom(.72f));button(controls,"+",()->map.zoom(1.4f));
        button(controls,"หมุด",()->{
            boolean next=!map.layer;
            if(prefs.edit().putBoolean("visible",next).commit()&&prefs.getBoolean("visible",!next)==next){
                map.layer=next;map.invalidate();
            }else notifyFailure(activity);
        });
        AlertDialog mapDialog=NatCockpitStyle.dialog(activity).setTitle("EV Map · Offline geographic view").setView(body)
            .setNegativeButton("ปิด",null).create();
        current=mapDialog;
        mapDialog.show();
    }

    /** V5.5.6: the tapped station opens straight in Google Maps (pin and place card), not in a second dialog here. */
    private static AlertDialog current;

    private static void showOnMaps(Activity a,NatOfflineStations.Entry station){
        AlertDialog open=current;current=null;
        if(open!=null&&open.isShowing())open.dismiss();
        String query=station.lat+","+station.lon;
        String url="https://www.google.com/maps/search/?api=1&query="+Uri.encode(query);
        a.getWindow().getDecorView().postDelayed(()->{
            if(!launch(a,url))details(a,station);
        },120);
    }

    private static void save(Activity a,SharedPreferences prefs,String key,int value,Runnable applied){
        if(prefs.edit().putInt(key,value).commit()&&prefs.getInt(key,-1)==value)applied.run();else notifyFailure(a);
    }
    private static void notifyFailure(Activity a){
        android.widget.Toast.makeText(a,"บันทึกตัวกรองไม่ได้",android.widget.Toast.LENGTH_SHORT).show();
    }
    private static void button(LinearLayout row,String label,Runnable action){
        Button button=new Button(row.getContext());button.setText(label);
        row.addView(button,new LinearLayout.LayoutParams(0,-2,1));button.setOnClickListener(v->action.run());
    }

    private static final class Dot{
        double lat,lon;
        float x,y;
        int count;
        NatOfflineStations.Entry station;
        void add(NatOfflineStations.Entry e,float px,float py){
            station=e;lat+=e.lat;lon+=e.lon;x+=px;y+=py;count++;
        }
    }

    private static final class MapView extends View{
        final Activity activity;
        final List<NatOfflineStations.Entry> entries;
        final TextView caption;
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        final ScaleGestureDetector pinch;
        final List<Dot> dots=new ArrayList<>();
        final Map<Long,Dot> clusters=new LinkedHashMap<>();
        final boolean dark;
        final float unit;
        float scale,x,y,touchX,touchY;
        double lat=13.5,lon=101;
        int filter,minKw;
        boolean layer,dragged;
        MapView(Activity a,List<NatOfflineStations.Entry> rows,TextView caption,int filter,int minKw,boolean layer){
            super(a);activity=a;entries=rows;this.caption=caption;this.filter=filter;this.minKw=minKw;this.layer=layer;
            dark=ColorScheme.nightColors(a);
            unit=getResources().getDisplayMetrics().density;scale=unit*16;
            setContentDescription("Offline EV stations geographic view");
            pinch=new ScaleGestureDetector(a,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector detector){dragged=true;zoom(detector.getScaleFactor());return true;}
            });
        }
        void zoom(float factor){scale=Math.max(unit*11,Math.min(scale*factor,unit*9000));invalidate();}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            canvas.drawColor(dark?0xff101b25:0xffe5edf0);
            ink.setColor(dark?0xff2a4653:0xffbfced4);
            int step=Math.max(32,Math.round(unit*50));
            for(int i=step;i<getWidth();i+=step)canvas.drawLine(i,0,i,getHeight(),ink);
            for(int i=step;i<getHeight();i+=step)canvas.drawLine(0,i,getWidth(),i,ink);
            int count=0;clusters.clear();dots.clear();
            float bucket=unit*43;
            if(layer)for(NatOfflineStations.Entry e:entries){
                if(filter!=0&&(e.kind&filter)==0||minKw>0&&e.maximum(filter)<minKw)continue;
                float px=getWidth()/2f+(float)(e.lon-lon)*scale;
                float py=getHeight()/2f-(float)(e.lat-lat)*scale;
                if(px<0||py<0||px>=getWidth()||py>=getHeight())continue;
                long key=(long)(px/bucket)<<32|(int)(py/bucket)&0xffffffffL;
                clusters.computeIfAbsent(key,k->new Dot()).add(e,px,py);count++;
            }
            for(Dot dot:clusters.values()){
                dots.add(dot);
                float px=dot.x/dot.count,py=dot.y/dot.count;
                ink.setColor(dot.count>1?0xff33485c:dot.station.kind==3?0xff774eb0:dot.station.kind==1?0xff1565be:0xff14834d);
                canvas.drawCircle(px,py,unit*(dot.count>1?16:12),ink);
                ink.setColor(0xffffffff);ink.setTextSize(unit*(dot.count>1?13:16));ink.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(dot.count>1?Integer.toString(dot.count):"ϟ",px,py+unit*5,ink);
            }
            String line=count+" / "+entries.size()+" สถานีในกรอบ · "+(filter==0?"ALL":filter==1?"AC":"DC")
                +(minKw==0?"":" · ≥ "+minKw+" kW")+(layer?"":" · ปิดหมุด");
            if(!line.contentEquals(caption.getText()))caption.setText(line);
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            pinch.onTouchEvent(event);
            float px=event.getX(),py=event.getY();
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN: x=touchX=px;y=touchY=py;dragged=false;return true;
                case MotionEvent.ACTION_MOVE:
                    if(Math.hypot(px-touchX,py-touchY)>unit*7)dragged=true;
                    if(dragged&&!pinch.isInProgress()){lon-=(px-x)/scale;lat+=(py-y)/scale;invalidate();}
                    x=px;y=py;return true;
                case MotionEvent.ACTION_UP:
                    if(!dragged){
                        performClick();
                        for(Dot dot:dots){
                            if(Math.hypot(dot.x/dot.count-px,dot.y/dot.count-py)>unit*20)continue;
                            if(dot.count==1)showOnMaps(activity,dot.station);
                            else{lat=dot.lat/dot.count;lon=dot.lon/dot.count;zoom(2);}
                            break;
                        }
                    }
                    return true;
                default:return true;
            }
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }

    private static String kw(double power){return power>0?String.format(Locale.ROOT,"%.1f kW",power):"Unknown";}
    private static void details(Activity a,NatOfflineStations.Entry station){
        String coordinates=station.lat+","+station.lon;
        Location origin=NatNearbyStations.location(a);
        float[] meters=new float[1];
        if(origin!=null)Location.distanceBetween(origin.getLatitude(),origin.getLongitude(),station.lat,station.lon,meters);
        String distance=origin==null?"Unknown":String.format(Locale.ROOT,"%.1f km · เส้นตรง",meters[0]/1000);
        String data=coordinates+"\n"+station.type()+" · "+distance
            +((station.kind&1)!=0?"\nAC เฉลี่ย "+kw(station.avgAc)+" · สูงสุด "+kw(station.maxAc):"")
            +((station.kind&2)!=0?"\nDC เฉลี่ย "+kw(station.avgDc)+" · สูงสุด "+kw(station.maxDc):"")
            +"\nจำนวนตัวอย่าง "+station.count+"\nที่มา "+station.source
            +"\nปรับปรุง "+(station.updated==null?"Unknown":station.updated)
            +"\nสถานะสด Unknown · กำลังไฟจากข้อมูลย้อนหลัง";
        LinearLayout body=new LinearLayout(a);body.setOrientation(LinearLayout.VERTICAL);
        TextView text=new TextView(a);text.setText(data);body.addView(text);
        LinearLayout actions=new LinearLayout(a);body.addView(actions);
        AlertDialog details=NatCockpitStyle.dialog(a).setTitle(station.label())
            .setView(body).setNegativeButton("ปิด",null).create();
        button(actions,"สถานีโปรด",()->NatUiInteraction.whenEditable(a,()->NatFavorites.saveStation(a,station.label(),coordinates)));
        button(actions,"นำทาง",()->routeChoice(a,details,coordinates,false));
        button(actions,"จุดแวะ",()->routeChoice(a,details,coordinates,true));
        details.show();
    }

    private static void routeChoice(Activity a,AlertDialog details,String coordinates,boolean stop){
        details.dismiss();
        a.getWindow().getDecorView().postDelayed(()->NatUiInteraction.whenEditable(a,()->{
            String preview=NatSendToCarRoute.destinationPreview(coordinates);
            if(stop){
                AlertDialog review=NatSendToCarRoute.createStopReview(a,preview,url->launch(a,url));
                review.show();
                View form=review.findViewById(android.R.id.content);
                if(form!=null)NatUiInteraction.protectEditor(a,review,form);
            }else NatCockpitStyle.dialog(a).setTitle("เปิดเส้นทางไปที่สถานี?")
                .setMessage("ตรวจเส้นทางใน Maps ก่อนเริ่มนำทาง").setNegativeButton("ยกเลิก",null)
                .setPositiveButton("ดูเส้นทาง",(d,w)->launch(a,preview)).show();
        }),220);
    }

    private static boolean launch(Activity a,String url){
        if(!NatUiInteraction.canEdit(a))return false;
        try{
            Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(url));
            intent.setClassName(a.getPackageName(),"com.google.android.maps.MapsActivity");
            a.startActivity(intent);return true;
        }catch(RuntimeException unavailable){return false;}
    }
}
