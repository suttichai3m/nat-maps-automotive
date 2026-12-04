package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.location.Location;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

final class NatChargingRescue {
    private static final long REFRESH_MS = 90_000;
    private static final long MAX_AGE_MS = 180_000;

    final View view;
    private final ScrollView details;
    private final Button inline, stationCard;
    private AlertDialog sheet;
    private final Activity activity;
    private final LinearLayout cards;
    private final TextView warning;
    private final int foreground, muted;
    private final boolean dark;
    private NatChargingRescueRules.Mode mode = NatChargingRescueRules.Mode.NORMAL_EV_DASHBOARD;
    private List<NatNearbyStations.Station> stations = Collections.emptyList();
    private boolean loading;
    private long routeSession = -1, actionGeneration;
    private Integer lastUnsafe;
    private String inlineStation;
    private boolean nativeStopVisible;
    private Location loadedOrigin;
    private int lastReserve = -1;
    private long requestedAt = -REFRESH_MS, loadedAt = -MAX_AGE_MS;
    private String error, rendered = "";
    private long refreshedAt = -1, warningAt = -1;

    boolean hasNearbyCandidate(long now) {
        return inlineStation!=null&&NatSplitMath.fresh(now,loadedAt,MAX_AGE_MS)
                && mode==NatChargingRescueRules.Mode.CHARGING_RECOMMENDATION_MODE;
    }

    NatChargingRescue(Activity activity, int foreground, int muted, boolean dark, boolean inNavigation) {
        this.activity = activity;
        this.foreground = foreground;
        this.dark = dark;
        this.muted = muted;
        details = new ScrollView(activity);
        LinearLayout body = column();
        body.setPadding(dp(12), dp(8), dp(12), dp(8));
        details.addView(body);
        warning = label(17, foreground);
        warning.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(warning);
        cards = column();
        body.addView(cards);
        if (inNavigation) {
            inline = new Button(activity);
            inline.setAllCaps(false);
            inline.setTextSize(13);
            inline.setMaxLines(3);
            inline.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            inline.setPadding(dp(8), 0, dp(8), 0);
            inline.setTextColor(NatCockpitStyle.red(dark));
            inline.setFontFeatureSettings("tnum");
            NatSplitScreen.Icon charging = new NatSplitScreen.Icon(0, inline.getCurrentTextColor());
            charging.setBounds(0, 0, dp(19), dp(19));
            inline.setCompoundDrawablesRelative(charging, null, null, null);
            inline.setCompoundDrawablePadding(dp(5));
            android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
            background.setColor(NatCockpitStyle.warningSurface(dark));
            background.setCornerRadius(dp(12));
            inline.setBackground(background);
            inline.setOnClickListener(v -> showDetails());
            LinearLayout inlinePanel=column();
            inlinePanel.addView(inline,new LinearLayout.LayoutParams(-1,dp(43)));
            stationCard=new Button(activity);
            stationCard.setAllCaps(false);
            stationCard.setTextSize(13);
            stationCard.setGravity(android.view.Gravity.START|android.view.Gravity.CENTER_VERTICAL);
            stationCard.setPadding(dp(9),0,dp(9),0);
            NatCockpitStyle.action(stationCard,dark,false);
            stationCard.setMaxLines(2);
            stationCard.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            stationCard.setOnClickListener(v->showDetails());
            stationCard.setVisibility(View.GONE);
            inlinePanel.addView(stationCard,new LinearLayout.LayoutParams(-1,dp(49)));
            view = inlinePanel;
        } else {
            inline = null;
            stationCard = null;
            view = details;
        }
        view.setVisibility(View.GONE);
    }

    private void showDetails() {
        if (!unsafe() || view.getVisibility()!=View.VISIBLE || sheet != null || !activity.hasWindowFocus() || NatHistoryScreen.moving()) {
            android.widget.Toast.makeText(activity, "หยุดรถเพื่อเปิดรายละเอียดสถานี", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        sheet = NatCockpitStyle.dialog(activity).setTitle("สถานีชาร์จใกล้เส้นทาง")
                .setView(details).setPositiveButton("กลับไปยังแผนที่", null).create();
        sheet.setOnDismissListener(dialog -> {
            if (details.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) details.getParent()).removeView(details);
            sheet = null;
        });
        sheet.show();
        details.postDelayed(new Runnable() {
            @Override public void run() {
                if (sheet == null || !sheet.isShowing()) return;
                NatV33Telemetry.request();
                if (NatHistoryScreen.moving()
                        || !view.isAttachedToWindow() || NatNativeGuidance.rerouting()) closeDetails();
                else details.postDelayed(this, 500);
            }
        },500);
    }

    boolean showingDetails() {
        return sheet != null && sheet.isShowing();
    }

    void closeDetails() {
        if (sheet != null) sheet.dismiss();
    }

    boolean unsafe() {
        return mode != NatChargingRescueRules.Mode.NORMAL_EV_DASHBOARD;
    }

    void update(Integer arrival, double reserve, Integer current, NatPrediction.Snapshot forecast,
                boolean recalculating, long session, boolean suggest) {
        boolean sameRoute = session >= 0 && session == routeSession && lastReserve == Math.round(reserve);
        if (!sameRoute && session != routeSession) {
            actionGeneration++;
            routeSession = session;
            inlineStation = null;
            refreshedAt = -1;
            rendered = "";
            cards.removeAllViews();
        }
        lastReserve = (int) Math.round(reserve);
        boolean routeExpected = arrival != null || NatNativeGuidance.fresh() != null
                || (lastUnsafe != null && !NatNativeGuidance.verifiedIdle());
        boolean waiting = recalculating || (arrival == null && lastUnsafe != null && routeExpected);
        NatChargingRescueRules.Mode next = NatChargingRescueRules.mode(arrival, reserve, suggest,
                waiting, routeExpected, sameRoute, mode);
        if (next == NatChargingRescueRules.Mode.CHARGING_RECOMMENDATION_MODE
                && mode == NatChargingRescueRules.Mode.EMERGENCY_CHARGING_CANDIDATES && sameRoute) next = mode;
        if (next != mode) actionGeneration++;
        mode = next;
        int visibility = unsafe() && (inline == null || arrival != null || lastUnsafe != null) ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
        if (!unsafe()) {
            closeDetails();
            lastUnsafe = null;
            inlineStation = null;
            if (!rendered.isEmpty()) {
                rendered = "";
                refreshedAt = -1;
                cards.removeAllViews();
            }
            return;
        }
        if (mode == NatChargingRescueRules.Mode.RECALCULATING_ROUTE
                || mode == NatChargingRescueRules.Mode.INSUFFICIENT_DATA) {
            refreshedAt = -1;
            set(warning, "กำลังประเมินเส้นทางใหม่" +
                    (lastUnsafe == null ? "" : "\nคำเตือนล่าสุด: " + lastUnsafe + "%"));
            if(inline!=null)set(inline,"กำลังประเมินเส้นทางใหม่  ›");
            updateStationCard();
            status("รอข้อมูลแบตเตอรี่ของเส้นทางปัจจุบัน");
            return;
        }
        lastUnsafe = arrival;
        refreshInlineWarning();
        warningAt = SystemClock.elapsedRealtime();
        set(warning, "แบตเตอรี่ไม่เพียงพอถึงปลายทาง\n" + arrival + "%  ·  สำรอง " + Math.round(reserve) + "%");
        long now = warningAt;
        if (refreshedAt >= 0 && now - refreshedAt < 1000) return;
        refreshedAt = now;
        Location origin = NatNearbyStations.location(activity);
        if (origin == null) {
            status("ยังไม่มีตำแหน่งล่าสุดสำหรับค้นหาสถานี",true,false);
            return;
        }
        boolean moved = loadedOrigin != null && origin.distanceTo(loadedOrigin) > 5000;
        if (!loading && now - requestedAt >= (moved ? 30_000 : REFRESH_MS)) {
            requestedAt = now;
            loading = true;
            NatNearbyStations.recommendations(activity, origin, (rows, failure, age) -> {
                loading = false;
                if (activity.isFinishing() || activity.isDestroyed() || !view.isAttachedToWindow()) return;
                error = failure;
                loadedOrigin = new Location(origin);
                stations = rows;
                loadedAt = SystemClock.elapsedRealtime() - age;
            });
        }
        if (moved || now - loadedAt >= MAX_AGE_MS || stations.isEmpty()) {
            status(loading ? "กำลังค้นหาสถานีชาร์จ…" :
                    error != null ? error : "ยังไม่พบสถานีจากบริการในรัศมีที่ค้นหา",
                    !loading, !loading && (NatNearbyStations.PAIR_REQUIRED.equals(error)
                        || NatNearbyStations.AUTH_REJECTED.equals(error)));
            return;
        }
        NatV36Daily.Energy energy=NatV36Daily.energy();
        double capacity = forecast == null ? energy==null?Double.NaN:
                NatChargingRescueRules.measuredCapacity(energy.kwh,energy.soc) : forecast.capacity;
        if(current==null && energy!=null)current=NatSplitMath.current(energy.soc);
        double rate = forecast == null || forecast.charges != 0 || forecast.km < 1
                ? Double.NaN : forecast.remainingKwh / forecast.km;
        if (!Double.isFinite(rate) || rate <= 0) {
            NatRealRange.Snapshot learned = NatRealRange.fresh();
            if (learned != null) rate = learned.estimate.consumption / 100;
        }
        if (!Double.isFinite(rate) || rate <= 0 || !Double.isFinite(capacity) || current == null) {
            status("มีข้อมูลสถานี แต่ยังประเมินแบตเตอรี่ถึงสถานีไม่ได้");
            return;
        }
        List<Candidate> candidates = new ArrayList<>();
        List<Candidate> emergency = new ArrayList<>();
        float[] meters = new float[1];
        for (NatNearbyStations.Station station : stations) {
            Location.distanceBetween(origin.getLatitude(), origin.getLongitude(), station.lat, station.lon, meters);
            double km = meters[0] / 1000.0;
            double estimate = NatChargingRescueRules.stationSoc(current, km, rate, capacity);
            if (!Double.isFinite(estimate) || estimate <= 0) continue;
            Candidate candidate = new Candidate(station, km, estimate, reserve);
            if (estimate >= reserve) candidates.add(candidate);
            else emergency.add(candidate);
        }
        if (candidates.isEmpty() && !emergency.isEmpty()) {
            mode = NatChargingRescueRules.Mode.EMERGENCY_CHARGING_CANDIDATES;
            candidates = emergency;
            set(warning, "สถานีทางเลือกฉุกเฉิน • แบตสำรองต่ำ\nแบตปลายทาง " + arrival + "%");
        }
        candidates.sort(Comparator.comparing((Candidate c) -> !c.dc)
                .thenComparing(Comparator.comparingInt((Candidate c) -> c.band).reversed())
                .thenComparing(Comparator.comparingDouble((Candidate c) -> c.power).reversed())
                .thenComparingDouble(c -> c.km));
        if (candidates.isEmpty()) {
            status("ไม่พบสถานีที่ผ่านการคัดกรองตามแบตสำรอง");
            return;
        }
        Candidate first=candidates.get(0);
        inlineStation=first.station.name+"  ·  "+String.format(Locale.US,"%.1f กม.",first.km)
                +(first.dc?"\nDC":first.ac?"\nAC":"")
                +(first.power>0?String.format(Locale.US," %.0f kW",first.power):"");
        refreshInlineWarning();
        render(candidates.subList(0, Math.min(4, candidates.size())), NatUiInteraction.canEdit(activity));
    }

    private void refreshInlineWarning() {
        if(inline==null||lastUnsafe==null||mode==NatChargingRescueRules.Mode.RECALCULATING_ROUTE
                ||mode==NatChargingRescueRules.Mode.INSUFFICIENT_DATA)return;
        set(inline,(lastUnsafe<=0?"แนะนำให้ชาร์จ":"ต่ำกว่าแบตสำรอง")+"  ("+lastUnsafe+"%)  ›");
        updateStationCard();
    }

    void nativeStopVisible(boolean visible) {
        if(nativeStopVisible==visible)return;
        nativeStopVisible=visible;
        updateStationCard();
    }

    private void updateStationCard() {
        if(stationCard==null)return;
        boolean show=!nativeStopVisible&&inlineStation!=null
                &&(mode==NatChargingRescueRules.Mode.CHARGING_RECOMMENDATION_MODE
                   ||mode==NatChargingRescueRules.Mode.EMERGENCY_CHARGING_CANDIDATES);
        stationCard.setVisibility(show?View.VISIBLE:View.GONE);
        if(show)set(stationCard,inlineStation+"  ›");
    }

    private void render(List<Candidate> candidates, boolean parked) {
        StringBuilder key = new StringBuilder(Boolean.toString(parked));
        for (Candidate c : candidates) key.append('|').append(c.station.lat).append(',').append(c.station.lon).append(c.details());
        if (key.toString().equals(rendered)) return;
        rendered = key.toString();
        cards.removeAllViews();
        TextView note = label(13, muted);
        note.setText("Preliminary Candidate · ตรวจระยะขับจริงและแบตถึงสถานีใน Maps ก่อนยืนยัน");
        cards.addView(note);
        for (Candidate candidate : candidates) {
            TextView title = label(17, foreground);
            title.setPadding(0, dp(10), 0, 0);
            title.setText(candidate.station.name);
            cards.addView(title);
            TextView info = label(13, muted);
            info.setText(candidate.details());
            cards.addView(info);
            addAction("นำทาง", candidate.station, false, parked);
            addAction("เพิ่มเป็นจุดแวะ", candidate.station, true, parked);
        }
    }

    private void addAction(String text, NatNearbyStations.Station station, boolean preferStop, boolean parked) {
        Button button = new Button(activity);
        button.setText(text);
        NatCockpitStyle.action(button,dark,false);
        button.setEnabled(parked);
        button.setOnClickListener(v -> choose(station, preferStop));
        cards.addView(button);
    }

    private boolean canAct() {
        return view.isAttachedToWindow() && (mode == NatChargingRescueRules.Mode.CHARGING_RECOMMENDATION_MODE
                || mode == NatChargingRescueRules.Mode.EMERGENCY_CHARGING_CANDIDATES) && !activity.isFinishing()
                && !activity.isDestroyed() && NatUiInteraction.canEdit(activity)
                && !NatNativeGuidance.rerouting()
                && NatSplitMath.fresh(SystemClock.elapsedRealtime(), warningAt, 5 * 60_000);
    }

    private void choose(NatNearbyStations.Station station, boolean preferStop) {
        if (!canAct() || (sheet == null && !activity.hasWindowFocus())) return;
        closeDetails();
        String coord = station.lat + "," + station.lon;
        String destination = "https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=" + coord;
        long generation = actionGeneration;
        // Missing native state is ambiguous, so ask before replacing a route.
        String replace = "ดูเส้นทางไปสถานี", add = "ตรวจเส้นทางแบบจุดแวะ";
        String[] choices = preferStop ? new String[]{add, replace, "ยกเลิก"}
                : new String[]{replace, add, "ยกเลิก"};
        NatCockpitStyle.dialog(activity).setTitle(station.name).setItems(choices, (dialog, index) -> {
            if (!canAct() || index == 2 || generation != actionGeneration) return;
            if (add.equals(choices[index])) {
                NatSendToCarRoute.createStopReview(activity, destination, url -> generation == actionGeneration && openMaps(url)).show();
            } else {
                openMaps(destination);
            }
        }).show();
    }

    private boolean openMaps(String url) {
        if (!canAct()) return false;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(activity.getPackageName());
        try {
            if (intent.resolveActivity(activity.getPackageManager()) != null) {
                activity.startActivity(intent);
                NatNativeGuidance.invalidate();
                return true;
            }
        } catch (RuntimeException ignored) { }
        android.widget.Toast.makeText(activity, "Maps เปิดเส้นทางนี้ไม่ได้", android.widget.Toast.LENGTH_SHORT).show();
        return false;
    }

    private void status(String message) { status(message,false,false); }

    private void retry() {
        // Keep a short floor even when the button is tapped repeatedly.
        if(SystemClock.elapsedRealtime()-requestedAt<5000 || loading)return;
        requestedAt=-REFRESH_MS;
        refreshedAt=-1;
    }

    private void status(String message,boolean retry,boolean pair) {
        inlineStation=null;
        refreshInlineWarning();
        boolean parked=NatCloudPairing.parked();
        String key=message+"|"+retry+"|"+pair+"|"+parked;
        if (key.equals(rendered)) return;
        rendered = key;
        cards.removeAllViews();
        TextView text = label(14, muted);
        text.setText(message);
        cards.addView(text);
        if(retry){
            Button again=new Button(activity);
            again.setText("ค้นหาอีกครั้ง");
            again.setOnClickListener(v->retry());
            cards.addView(again);
        }
        if(pair){
            Button phone=new Button(activity);
            phone.setText("จับคู่โทรศัพท์");
            phone.setEnabled(parked);
            phone.setOnClickListener(v->{
                if(NatCloudPairing.parked())NatCloudPairing.show(activity,()->{
                    requestedAt=-REFRESH_MS;
                    refreshedAt=-1;
                    error=null;
                });
            });
            cards.addView(phone);
        }
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView label(int sp, int color) {
        TextView label = new TextView(activity);
        label.setTextSize(sp);
        label.setTextColor(color);
        return label;
    }

    private static void set(TextView label, String text) {
        if (!text.contentEquals(label.getText())) label.setText(text);
    }

    private static final class Candidate {
        final NatNearbyStations.Station station;
        final double km, arrival, power;
        final boolean dc, ac;
        final int band;

        Candidate(NatNearbyStations.Station station, double km, double arrival, double reserve) {
            this.station = station;
            this.km = km;
            this.arrival = arrival;
            band = NatChargingRescueRules.rankBand(arrival, reserve);
            JSONObject powers = station.data.optJSONObject("maxPowerKwByType");
            double acKw = power(powers, "AC"), dcKw = power(powers, "DC");
            ac = acKw > 0 || hasType(station.data, "AC");
            dc = dcKw > 0 || hasType(station.data, "DC");
            power = Math.max(acKw, dcKw);
        }

        private static boolean hasType(JSONObject data, String type) {
            org.json.JSONArray types = data.optJSONArray("chargeTypes");
            if (types != null) {
                for (int i = 0; i < types.length(); i++) {
                    if (type.equalsIgnoreCase(types.optString(i))) return true;
                }
            }
            return type.equalsIgnoreCase(data.optString("chargeType"));
        }

        private static double power(JSONObject data, String kind) {
            double kw = data == null ? Double.NaN : data.optDouble(kind);
            return Double.isFinite(kw) && kw > 0 ? kw : 0;
        }

        String details() {
            String type = dc && ac ? "AC / DC" : dc ? "DC" : ac ? "AC" : "ประเภท N/A";
            String network=station.data.optString("network","");
            if(network.isEmpty()||"null".equals(network))network=station.data.optString("operator","");
            if("null".equals(network)||network.length()>120)network="";
            return (network.isEmpty()?"":network+"\n")+String.format(Locale.US, "%s · %s\nเส้นตรง %.1f กม. · แบตประเมินด้วยระยะเส้นตรง ~%d%%\nระยะ/เวลาอ้อม: N/A · ถึงปลายทางหลังชาร์จ: รอ Maps",
                    type, power > 0 ? String.format(Locale.US, "%.1f kW", power) : "กำลัง N/A",
                    km, (int) Math.floor(arrival));
        }
    }
}
