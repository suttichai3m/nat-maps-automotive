package app.morphe.extension.mapsautomotive.patches;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Looper;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Foreground location observations for NAT's dashboard only. */
final class NatHybridLocationEngine implements LocationListener {
    private static final String GPS = LocationManager.GPS_PROVIDER;
    private static final String NETWORK = LocationManager.NETWORK_PROVIDER;
    private static final String PASSIVE = LocationManager.PASSIVE_PROVIDER;
    private static final String FUSED = "fused";
    private static final long LIVE_MS = 8000;
    private static final long CACHED_MS = 120000;
    private static final long SEARCH_MS = 45000;
    private final Map<String,Location> live = new HashMap<>();
    private final Map<String,Location> cached = new HashMap<>();
    private final Consumer<Location> heading;
    private LocationManager manager;
    private long attemptAt, nextAttempt, firstFixAt = -1, lastGpsAt = -1;
    private int attempts,registeredProviders;
    private boolean permitted, listening, providersChanged, gpsRegistered;
    private String providers = "—";

    NatHybridLocationEngine(Consumer<Location> heading) {
        this.heading = heading;
    }

    void update(Context context, long now) {
        if(NatBatteryGuardian.telemetryPaused()){stop();return;}
        boolean access = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!access) {
            if (permitted) stop();
            permitted = false;
            return;
        }
        if (!permitted) nextAttempt = 0;
        permitted = true;
        boolean recovered = gpsRegistered ? valid(live.get(GPS),now,LIVE_MS)
                : best(live,now,LIVE_MS)!=null;
        if (recovered) attempts = 0;
        if ((!providersChanged && now < nextAttempt) || (listening && !providersChanged
                && (recovered || now - Math.max(attemptAt,lastGpsAt) < SEARCH_MS))) return;
        unregister();
        attemptAt = now;
        attempts++;
        nextAttempt = now + Math.min(120000, 5000L << Math.min(attempts - 1, 5));
        providersChanged = false;
        gpsRegistered = false;
        manager = context.getSystemService(LocationManager.class);
        if (manager == null) return;
        StringBuilder registered = new StringBuilder();
        for (String provider : new String[]{GPS, FUSED, NETWORK, PASSIVE}) {
            try {
                if (!manager.getAllProviders().contains(provider) || !manager.isProviderEnabled(provider)) continue;
                Location previous = manager.getLastKnownLocation(provider);
                if (valid(previous, now, CACHED_MS)) cached.put(provider,new Location(previous));
                manager.requestLocationUpdates(provider, GPS.equals(provider) ? 1000 : 3000,0,this,Looper.getMainLooper());
                registeredProviders++;
                if (GPS.equals(provider)) gpsRegistered = true;
                if (registered.length() > 0) registered.append(", ");
                registered.append(provider);
            } catch (IllegalArgumentException | SecurityException unavailable) { }
        }
        providers = registered.length() == 0 ? "—" : registered.toString();
        listening = registered.length() > 0;
    }

    private void unregister() {
        if (manager != null) {
            try { manager.removeUpdates(this); } catch (RuntimeException ignored) { }
        }
        listening = false;
        registeredProviders=0;
        manager = null;
        live.clear();
    }

    void stop() {
        unregister();
        cached.clear();
        lastGpsAt = firstFixAt = -1;
        nextAttempt = 0;
        attempts = 0;
        providers = "—";
    }

    @Override public void onLocationChanged(Location location) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!listening || !valid(location,now,LIVE_MS)) return;
        String source = location.getProvider();
        Location prior = live.get(source);
        if (prior != null) {
            long delta = at(location)-at(prior);
            if(delta<=0) return;
            if(valid(prior,now,LIVE_MS) && location.distanceTo(prior) >
                    100 + 90 * delta/1000.0 + prior.getAccuracy() + location.getAccuracy()) return;
        }
        cached.put(source,new Location(location));
        if (!GPS.equals(source) && !FUSED.equals(source) && !NETWORK.equals(source)) return;
        live.put(source,new Location(location));
        if (GPS.equals(source) && location.getAccuracy() <= 30) heading.accept(location);
        if (GPS.equals(source)) lastGpsAt = Math.max(lastGpsAt,at(location));
        if (firstFixAt < 0) firstFixAt = Math.max(0,now-attemptAt);
    }

    @Override public void onProviderEnabled(String provider) { providersChanged = true; }

    @Override public void onProviderDisabled(String provider) {
        live.remove(provider);
        providersChanged = true;
    }

    @SuppressWarnings("deprecation")
    @Override public void onStatusChanged(String provider,int status,android.os.Bundle details) {}

    String status(long now) {
        Location location = best(live,now,LIVE_MS);
        if (!permitted) return "NO_LOCATION • permission";
        if (location != null) {
            switch (location.getProvider()) {
                case GPS: return "GNSS_FIX";
                case FUSED: return "FUSED_FIX";
                default: return "NETWORK_APPROXIMATE";
            }
        }
        if (best(cached,now,CACHED_MS) != null) return "LAST_KNOWN_LOCATION";
        return listening ? "RECOVERING" : "NO_LOCATION";
    }

    String accuracy(long now) {
        Location location=best(live,now,LIVE_MS);
        return location==null?"N/A":"±"+Math.round(location.getAccuracy())+" m";
    }

    String diagnostic(long now) {
        Location location = best(live,now,LIVE_MS);
        if (location == null) location = best(cached,now,CACHED_MS);
        return status(now) + " · providers: " + providers
                + (location == null ? "" : " · " + location.getProvider() + " · ±"
                    + Math.round(location.getAccuracy()) + " m · age " + ((now-at(location))/1000) + " s")
                + " · registered providers " + registeredProviders + " · recovery attempt " + attempts
                + (firstFixAt < 0 ? "" : " · first callback " + firstFixAt + " ms");
    }

    private static Location best(Map<String,Location> candidates,long now,long limit) {
        Location chosen = null;
        double score = Double.POSITIVE_INFINITY;
        for (Location fix : candidates.values()) {
            if (!valid(fix,now,limit)) continue;
            double candidateScore = fix.getAccuracy() + (now-at(fix))/500.0
                    + (GPS.equals(fix.getProvider()) ? 0 : FUSED.equals(fix.getProvider()) ? 5 : 25);
            if (candidateScore < score) { score = candidateScore; chosen = fix; }
        }
        return chosen;
    }

    private static long at(Location fix) { return fix.getElapsedRealtimeNanos()/1000000; }
    private static boolean valid(Location fix,long now,long limit) {
        return fix != null && !fix.isFromMockProvider() && fix.hasAccuracy()
                && Float.isFinite(fix.getAccuracy()) && fix.getAccuracy()>0 && fix.getAccuracy()<=5000
                && Double.isFinite(fix.getLatitude()) && Math.abs(fix.getLatitude())<=90
                && Double.isFinite(fix.getLongitude()) && Math.abs(fix.getLongitude())<=180
                && NatSplitMath.fresh(now,at(fix),limit);
    }
}
