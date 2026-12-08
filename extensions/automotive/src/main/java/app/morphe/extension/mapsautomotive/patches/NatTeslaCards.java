package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * V5.5.6: Tesla-style navigation cards drawn over the map: the next turn with the one after it (and the lane to take when
 * Maps names one), and a trip card with arrival time, duration, distance and the battery on arrival. Display only: it reads
 * what NatNativeGuidance and the native ETA card already gave and never touches a control.
 *
 * Lane text, when present, is "L,S*,R": one token per lane from the left, L/S/R for the arrows it allows, a trailing "*" on
 * the lane(s) to take. Today the native reader supplies no lane text, so the strip stays hidden until it does.
 */
final class NatTeslaCards {
    private static final String TAG = "nat_tesla_cards";
    private NatTeslaCards() {}

    private static final class Layer extends FrameLayout {
        final LinearLayout turn, eta;
        final ImageView arrow, arrow2;
        final TextView dist, street, dist2, street2, laneLabel, etaTime, etaMeta, etaPlace, etaBattery;
        final LaneStrip lanes;
        Layer(Context c) {
            super(c);
            setTag(TAG);
            setClickable(false);
            setFocusable(false);
            turn = new LinearLayout(c);
            turn.setOrientation(LinearLayout.VERTICAL);
            LinearLayout row1 = new LinearLayout(c);
            row1.setGravity(Gravity.CENTER_VERTICAL);
            arrow = new ImageView(c);
            row1.addView(arrow, new LinearLayout.LayoutParams(dp(c, 46), dp(c, 52)));
            LinearLayout text = new LinearLayout(c);
            text.setOrientation(LinearLayout.VERTICAL);
            text.setPadding(dp(c, 14), 0, 0, 0);
            dist = text(c, 30, false);
            street = text(c, 15, false);
            text.addView(dist);
            text.addView(street);
            row1.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            turn.addView(row1);
            lanes = new LaneStrip(c);
            laneLabel = text(c, 13, false);
            turn.addView(lanes, new LinearLayout.LayoutParams(-1, dp(c, 34)));
            turn.addView(laneLabel);
            LinearLayout row2 = new LinearLayout(c);
            row2.setGravity(Gravity.CENTER_VERTICAL);
            row2.setTag("then");
            arrow2 = new ImageView(c);
            row2.addView(arrow2, new LinearLayout.LayoutParams(dp(c, 26), dp(c, 28)));
            street2 = text(c, 14, false);
            street2.setPadding(dp(c, 12), 0, 0, 0);
            row2.addView(street2, new LinearLayout.LayoutParams(0, -2, 1));
            dist2 = text(c, 14, false);
            row2.addView(dist2);
            turn.addView(row2);

            eta = new LinearLayout(c);
            eta.setOrientation(LinearLayout.VERTICAL);
            LinearLayout r1 = new LinearLayout(c);
            r1.setGravity(Gravity.CENTER_VERTICAL);
            etaTime = text(c, 19, true);
            r1.addView(etaTime, new LinearLayout.LayoutParams(0, -2, 1));
            etaMeta = text(c, 15, false);
            r1.addView(etaMeta);
            eta.addView(r1);
            LinearLayout r2 = new LinearLayout(c);
            r2.setGravity(Gravity.CENTER_VERTICAL);
            r2.setPadding(0, dp(c, 4), 0, 0);
            etaPlace = text(c, 14, false);
            r2.addView(etaPlace, new LinearLayout.LayoutParams(0, -2, 1));
            etaBattery = text(c, 15, true);
            r2.addView(etaBattery);
            eta.addView(r2);
            addView(turn, new LayoutParams(dp(c, 310), -2, Gravity.TOP | Gravity.START));
            addView(eta, new LayoutParams(dp(c, 330), -2, Gravity.BOTTOM | Gravity.START));
        }
    }

    private static TextView text(Context c, int sp, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif-light", Typeface.NORMAL));
        return t;
    }

    private static int dp(Context c, int v) { return NatCockpitStyle.dp(c, v); }

    /** Called from the navigation update on the main thread. */
    static void update(Activity a, NatNativeGuidance.Maneuver current, NatNativeGuidance.Maneuver then,
                       NatNavigationCard.RouteRead route) {
        try {
            ViewGroup content = a.findViewById(android.R.id.content);
            if (content == null) return;
            View found = content.findViewWithTag(TAG);
            boolean on = NatNavigationDisplay.read(a).tesla && (current != null || route != null);
            if (!on) {
                if (found != null) found.setVisibility(View.GONE);
                return;
            }
            Layer layer = found instanceof Layer ? (Layer) found : null;
            if (layer == null) {
                layer = new Layer(a);
                content.addView(layer, new FrameLayout.LayoutParams(-1, -1));
            }
            layer.setVisibility(View.VISIBLE);
            boolean dark = ColorScheme.nightColors(a);
            style(layer, dark);
            bindTurn(a, layer, current, then, dark);
            bindTrip(a, layer, route, dark);
            FrameLayout.LayoutParams t = (FrameLayout.LayoutParams) layer.turn.getLayoutParams();
            t.setMargins(dp(a, 16), dp(a, 70), 0, 0);
            FrameLayout.LayoutParams e = (FrameLayout.LayoutParams) layer.eta.getLayoutParams();
            e.setMargins(dp(a, 16), 0, 0, dp(a, 92));
            layer.setElevation(dp(a, 6));
        } catch (RuntimeException display) {
            ReportLog.i("NatTeslaCards", "not drawn: " + display);
        }
    }

    private static void style(Layer l, boolean dark) {
        Context c = l.getContext();
        int bg = dark ? 0xf2141c24 : 0xf7ffffff, edge = dark ? 0x33ffffff : 0x18000000;
        int ink = dark ? 0xffedf4fa : 0xff16222d, sub = dark ? 0xffa9b8c5 : 0xff5a6b78;
        for (LinearLayout card : new LinearLayout[]{l.turn, l.eta}) {
            card.setBackground(NatCockpitStyle.rounded(c, bg, edge, 18));
            card.setPadding(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
            card.setElevation(dp(c, 8));
        }
        l.dist.setTextColor(ink);
        l.street.setTextColor(sub);
        l.laneLabel.setTextColor(sub);
        l.street2.setTextColor(sub);
        l.dist2.setTextColor(sub);
        l.etaTime.setTextColor(ink);
        l.etaMeta.setTextColor(ink);
        l.etaPlace.setTextColor(sub);
        l.lanes.dark = dark;
    }

    private static void bindTurn(Activity a, Layer l, NatNativeGuidance.Maneuver cur, NatNativeGuidance.Maneuver then,
                                 boolean dark) {
        l.turn.setVisibility(cur == null ? View.GONE : View.VISIBLE);
        if (cur == null) return;
        l.arrow.setImageDrawable(new NatNavigationArrow(cur, dark, true));
        l.dist.setText(cur.distance());
        l.street.setText(cur.road.isEmpty() ? cur.label() : cur.road);
        boolean hasLanes = l.lanes.set(cur.laneInformation);
        l.lanes.setVisibility(hasLanes ? View.VISIBLE : View.GONE);
        l.laneLabel.setVisibility(hasLanes ? View.VISIBLE : View.GONE);
        if (hasLanes) l.laneLabel.setText(l.lanes.description());
        View row2 = l.turn.findViewWithTag("then");
        if (row2 != null) row2.setVisibility(then == null ? View.GONE : View.VISIBLE);
        if (then != null) {
            l.arrow2.setImageDrawable(new NatNavigationArrow(then, dark, false));
            l.street2.setText(then.road.isEmpty() ? then.label() : then.road);
            l.dist2.setText(then.distance());
        }
    }

    private static void bindTrip(Activity a, Layer l, NatNavigationCard.RouteRead r, boolean dark) {
        boolean ok = r != null && !r.held;
        l.eta.setVisibility(ok ? View.VISIBLE : View.GONE);
        if (!ok) return;
        l.etaTime.setText(r.eta == null ? "—" : r.eta);
        String km = Double.isFinite(r.km) ? String.format(Locale.ROOT, "%.0f กม.", r.km) : "";
        String dur = r.duration == null ? "" : r.duration;
        l.etaMeta.setText((dur + (dur.isEmpty() || km.isEmpty() ? "" : " · ") + km).trim());
        l.etaPlace.setText("แบตเตอรี่เมื่อถึง");
        l.etaBattery.setText(r.soc >= 0 ? r.soc + "%" : "—");
        l.etaBattery.setTextColor(NatBatteryColor.resolve(r.soc < 0 ? null : r.soc, dark, dark ? 0xffa9b8c5 : 0xff5a6b78));
    }

    /** Lanes from the left; the lanes to take are filled, the others dimmed. */
    private static final class LaneStrip extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        String[] lanes = new String[0];
        boolean dark;
        LaneStrip(Context c) { super(c); }

        boolean set(String text) {
            if (text == null || text.trim().isEmpty()) { lanes = new String[0]; return false; }
            String[] parts = text.split(",");
            lanes = parts.length > 8 ? java.util.Arrays.copyOf(parts, 8) : parts;
            invalidate();
            return lanes.length > 1;
        }

        String description() {
            int count = lanes.length;
            StringBuilder take = new StringBuilder();
            for (int i = 0; i < count; i++) if (lanes[i].endsWith("*")) take.append(take.length() == 0 ? "" : ", ").append(i + 1);
            return take.length() == 0 ? count + " ช่องทาง" : "ใช้ช่องทางที่ " + take + " จาก " + count + " (นับจากซ้าย)";
        }

        @Override protected void onDraw(Canvas canvas) {
            int n = lanes.length;
            if (n == 0) return;
            float w = getWidth() / (float) n, h = getHeight();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(h * .09f);
            for (int i = 0; i < n; i++) {
                boolean take = lanes[i].endsWith("*");
                String kinds = lanes[i].replace("*", "");
                int on = dark ? 0xffedf4fa : 0xff16222d, off = dark ? 0x55a9b8c5 : 0x4d5a6b78;
                paint.setColor(take ? on : off);
                float cx = w * i + w / 2f;
                path.reset();
                path.moveTo(cx, h * .92f);
                path.lineTo(cx, h * .22f);
                canvas.drawPath(path, paint);
                if (kinds.contains("L")) arm(canvas, cx, h, -1);
                if (kinds.contains("R")) arm(canvas, cx, h, 1);
                if (kinds.contains("S") || kinds.isEmpty()) head(canvas, cx, h);
                if (i > 0) {
                    paint.setColor(dark ? 0x33ffffff : 0x22000000);
                    canvas.drawLine(w * i, h * .1f, w * i, h * .95f, paint);
                }
            }
        }

        private void arm(Canvas canvas, float cx, float h, int side) {
            path.reset();
            path.moveTo(cx, h * .55f);
            path.lineTo(cx + side * h * .30f, h * .30f);
            canvas.drawPath(path, paint);
        }

        private void head(Canvas canvas, float cx, float h) {
            path.reset();
            path.moveTo(cx - h * .16f, h * .38f);
            path.lineTo(cx, h * .20f);
            path.lineTo(cx + h * .16f, h * .38f);
            canvas.drawPath(path, paint);
        }
    }
}
