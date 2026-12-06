package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.location.Location;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.json.JSONObject;

/** Versioned, read-only station catalog. Never overwrite its source with an HTTP response. */
final class NatOfflineStations {
    private static final String ASSET="nat_ev_stations.sqlite";
    private static SQLiteDatabase database;
    private NatOfflineStations(){}

    private static synchronized SQLiteDatabase get(Context context)throws IOException{
        if(database!=null&&database.isOpen())return database;
        File target=new File(context.getFilesDir(),"nat_ev_catalog_1.sqlite");
        if(!target.isFile()){
            File pending=File.createTempFile("nat_ev_catalog_",".tmp",target.getParentFile());
            try(InputStream in=context.getAssets().open(ASSET)){
                Files.copy(in,pending.toPath(),StandardCopyOption.REPLACE_EXISTING);
                try(SQLiteDatabase check=SQLiteDatabase.openDatabase(pending.getPath(),null,SQLiteDatabase.OPEN_READONLY);
                    Cursor cursor=check.rawQuery("SELECT count(*) FROM station",null)){
                    if(check.getVersion()!=1||!cursor.moveToFirst()||cursor.getInt(0)!=1387)throw new IOException("Invalid EV catalog");
                }
                Files.move(pending.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);
            }finally{Files.deleteIfExists(pending.toPath());}
        }
        database=SQLiteDatabase.openDatabase(target.getPath(),null,SQLiteDatabase.OPEN_READONLY);
        return database;
    }

    static final class Entry{
        final String id,name,source,updated;
        final double lat,lon,avgAc,avgDc,maxAc,maxDc;
        final int kind,count;
        Entry(Cursor c){
            id=c.getString(0);name=c.getString(1);lat=c.getDouble(2);lon=c.getDouble(3);kind=c.getInt(4);
            avgAc=number(c,5);avgDc=number(c,6);maxAc=number(c,7);maxDc=number(c,8);
            count=c.getInt(9);source=c.getString(10);updated=c.getString(11);
        }
        String label(){return name==null||name.isEmpty()?"Unknown · "+id.substring(0,Math.min(8,id.length())):name;}
        String type(){return kind==3?"AC + DC":kind==1?"AC":"DC";}
        double maximum(int filter){return filter==1?maxAc:filter==2?maxDc:maxAc>maxDc?maxAc:maxDc;}
        private static double number(Cursor cursor,int field){return cursor.isNull(field)?0:cursor.getDouble(field);}
        private static JSONObject power(double ac,double dc)throws org.json.JSONException{
            JSONObject value=new JSONObject();
            if(ac>0)value.put("AC",ac);
            if(dc>0)value.put("DC",dc);
            return value;
        }
        JSONObject json()throws org.json.JSONException{
            return new JSONObject().put("stationId",id).put("name",name==null?JSONObject.NULL:name)
                .put("lat",lat).put("lon",lon).put("type",type()).put("chargerType",type())
                .put("avgPowerKwByType",power(avgAc,avgDc)).put("maxPowerKwByType",power(maxAc,maxDc))
                .put("sessionCount",count).put("dataSource",source).put("updatedAt",updated==null?JSONObject.NULL:updated);
        }
    }

    static List<Entry> catalog(Context context)throws IOException{
        return query(context,-90,90,-180,180,0);
    }

    private static List<Entry> query(Context context,double south,double north,double west,double east,int filter)throws IOException{
        List<Entry> entries=new ArrayList<>();
        try(Cursor row=get(context).rawQuery(
                "SELECT id,name,lat,lon,kind,avg_ac,avg_dc,max_ac,max_dc,sample_count,source,updated FROM station "+
                    "WHERE lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? AND (CAST(? AS INTEGER)=0 OR (kind & ?)<>0)",
                new String[]{Double.toString(south),Double.toString(north),Double.toString(west),Double.toString(east),
                             Integer.toString(filter),Integer.toString(filter)})){
            while(row.moveToNext())entries.add(new Entry(row));
        }
        return entries;
    }

    static List<NatNearbyStations.Station> nearby(Context context,Location origin,String type)throws Exception{
        int filter="AC".equals(type)?1:"DC".equals(type)?2:0;
        double lat=origin.getLatitude(),lon=origin.getLongitude();
        double width=.46/Math.max(.1,Math.cos(Math.toRadians(lat)));
        List<NatNearbyStations.Station> result=new ArrayList<>();
        float[] distance=new float[1];
        for(Entry entry:query(context,lat-.46,lat+.46,lon-width,lon+width,filter)){
            Location.distanceBetween(lat,lon,entry.lat,entry.lon,distance);
            if(distance[0]<=50_000)result.add(new NatNearbyStations.Station(entry.json(),entry.lat,entry.lon,distance[0]));
        }
        result.sort(Comparator.comparingDouble(s->s.meters));
        return result;
    }
}
