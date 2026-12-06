package app.morphe.extension.mapsautomotive.patches;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java viewport clustering for EV station coordinates.
 * Does not access Maps internals, perform networking, or fabricate stations.
 * The map overlay adapter must supply verified upstream station coordinates.
 */
final class NatEvStationClusters {
    static final class Station {
        final String id;
        final double latitude;
        final double longitude;
        Station(String id, double latitude, double longitude) {
            if (id == null || id.trim().isEmpty() || !valid(latitude, longitude))
                throw new IllegalArgumentException("Invalid station");
            this.id = id;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    static final class Cluster {
        final double latitude;
        final double longitude;
        final List<Station> stations;
        Cluster(double latitude, double longitude, List<Station> stations) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.stations = Collections.unmodifiableList(new ArrayList<>(stations));
        }
        int count() { return stations.size(); }
    }

    private static boolean valid(double lat, double lon) {
        return Double.isFinite(lat) && Double.isFinite(lon)
                && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
    }

    /**
     * Groups by Web Mercator screen-space cells. cellPixels is normally 56-80.
     * At zoom >= 17, each station is shown separately.
     */
    static List<Cluster> group(List<Station> stations, double zoom, int cellPixels) {
        if (stations == null || !Double.isFinite(zoom) || zoom < 0 || zoom > 23
                || cellPixels < 16 || cellPixels > 256)
            throw new IllegalArgumentException("Invalid clustering arguments");
        Map<String, List<Station>> buckets = new LinkedHashMap<>();
        final double scale = 256.0 * Math.pow(2, zoom);
        int unique = 0;
        for (Station s : stations) {
            if (s == null || !valid(s.latitude, s.longitude)) continue;
            double lat = Math.max(-85.05112878, Math.min(85.05112878, s.latitude));
            double x = (s.longitude + 180.0) / 360.0 * scale;
            double sin = Math.sin(Math.toRadians(lat));
            double y = (0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * scale;
            String key = zoom >= 17
                    ? "station-" + (unique++)
                    : (long) Math.floor(x / cellPixels) + ":" + (long) Math.floor(y / cellPixels);
            buckets.computeIfAbsent(key, ignored -> new ArrayList<>()).add(s);
        }
        List<Cluster> result = new ArrayList<>();
        for (List<Station> bucket : buckets.values()) {
            double lat = 0, lon = 0;
            for (Station s : bucket) { lat += s.latitude; lon += s.longitude; }
            result.add(new Cluster(lat / bucket.size(), lon / bucket.size(), bucket));
        }
        return Collections.unmodifiableList(result);
    }

    private NatEvStationClusters() {}
}
