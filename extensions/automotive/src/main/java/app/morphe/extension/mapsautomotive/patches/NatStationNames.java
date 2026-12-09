package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;

/**
 * V5.8.1 (Claude): real names for charging stations that NAT's data lists as "Unknown".
 * Looks them up online (OpenStreetMap, free, no key) near the car, matches by distance, and keeps the names on the
 * car, so each place is looked up once. Falls back to the street name, then to "สถานีชาร์จ".
 */
final class NatStationNames {
    private static final String PREFS = "nat_station_names";
    private static final String OVERPASS = "https://overpass-api.de/api/interpreter";
    private static final double MATCH_M = 120;

    private NatStationNames() {}

    private static String key(double lat, double lon) {
        return String.format(Locale.ROOT, "%.4f,%.4f", lat, lon);
    }

    /** Names for each station (same order); runs network work, call off the main thread. */
    static String[] resolve(Context c, android.location.Location here, List<NatNearbyStations.Station> list) {
        String[] out = new String[list.size()];
        SharedPreferences p = c.getSharedPreferences(PREFS, 0);
        boolean missing = false;
        double far = 0;
        for (int i = 0; i < out.length; i++) {
            NatNearbyStations.Station s = list.get(i);
            if (s.name != null && !s.name.startsWith("Unknown") && !s.name.trim().isEmpty()) { out[i] = s.name; continue; }
            out[i] = p.getString(key(s.lat, s.lon), null);
            if (out[i] == null) { missing = true; far = Math.max(far, s.meters); }
        }
        if (!missing) return clean(out);
        try {
            int radius = (int) Math.min(9000, far + 400);
            String q = "[out:json][timeout:12];nwr[\"amenity\"=\"charging_station\"](around:" + radius + ","
                    + here.getLatitude() + "," + here.getLongitude() + ");out tags center;";
            org.json.JSONArray els = new org.json.JSONObject(post(q)).optJSONArray("elements");
            SharedPreferences.Editor e = p.edit();
            for (int i = 0; i < out.length; i++) {
                if (out[i] != null) continue;
                NatNearbyStations.Station s = list.get(i);
                String best = null; double bestM = MATCH_M;
                for (int j = 0; els != null && j < els.length(); j++) {
                    org.json.JSONObject el = els.optJSONObject(j);
                    if (el == null) continue;
                    org.json.JSONObject center = el.optJSONObject("center");
                    double lat = el.has("lat") ? el.optDouble("lat") : center == null ? Double.NaN : center.optDouble("lat");
                    double lon = el.has("lon") ? el.optDouble("lon") : center == null ? Double.NaN : center.optDouble("lon");
                    if (!Double.isFinite(lat) || !Double.isFinite(lon)) continue;
                    float[] d = new float[1];
                    android.location.Location.distanceBetween(s.lat, s.lon, lat, lon, d);
                    String n = label(el.optJSONObject("tags"));
                    if (n != null && d[0] < bestM) { bestM = d[0]; best = n; }
                }
                if (best == null) best = street(c, s.lat, s.lon);
                if (best != null) { out[i] = best; e.putString(key(s.lat, s.lon), best); }
            }
            e.apply();
        } catch (Exception ex) {
            ReportLog.i("NatStationNames", "lookup skipped: " + ex);
            for (int i = 0; i < out.length; i++) if (out[i] == null) out[i] = street(c, list.get(i).lat, list.get(i).lon);
        }
        return clean(out);
    }

    private static String[] clean(String[] out) {
        for (int i = 0; i < out.length; i++) if (out[i] == null || out[i].trim().isEmpty()) out[i] = "สถานีชาร์จ";
        return out;
    }

    /** "EA Anywhere · Mint Tower" from brand / operator / name tags. */
    private static String label(org.json.JSONObject t) {
        if (t == null) return null;
        String brand = first(t, "brand", "operator", "network");
        String name = first(t, "name:th", "name", "name:en");
        if (name != null && brand != null && !name.toLowerCase(Locale.ROOT).contains(brand.toLowerCase(Locale.ROOT)))
            return brand + " · " + name;
        return name != null ? name : brand;
    }

    private static String first(org.json.JSONObject t, String... keys) {
        for (String k : keys) { String v = t.optString(k, "").trim(); if (!v.isEmpty()) return v; }
        return null;
    }

    private static String street(Context c, double lat, double lon) {
        try {
            if (!android.location.Geocoder.isPresent()) return null;
            List<android.location.Address> r = new android.location.Geocoder(c, new Locale("th", "TH")).getFromLocation(lat, lon, 1);
            if (r == null || r.isEmpty()) return null;
            android.location.Address a = r.get(0);
            String road = a.getThoroughfare() != null ? a.getThoroughfare() : a.getSubLocality() != null ? a.getSubLocality() : a.getLocality();
            return road == null ? null : "สถานีชาร์จ · " + road;
        } catch (Exception e) {
            return null;
        }
    }

    private static String post(String query) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(OVERPASS).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(15000);
        h.setDoOutput(true);
        h.setRequestMethod("POST");
        h.setRequestProperty("User-Agent", "NAT-Maps/5.8");
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(query, "UTF-8")).getBytes("UTF-8"));
        try (InputStream in = h.getInputStream()) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } finally {
            h.disconnect();
        }
    }
}
