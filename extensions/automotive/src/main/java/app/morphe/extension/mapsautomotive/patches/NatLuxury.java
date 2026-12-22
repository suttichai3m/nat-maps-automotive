package app.morphe.extension.mapsautomotive.patches;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V5.8.0 (Claude): Minimal Luxury cards — draggable cards, speed limit sign, traffic colour, arrival summary,
 * right-hand Tesla column, and start/add choice on Maps' "search along route" rows.
 */
final class NatLuxury {
    static final String PREFS = "nat_tesla_cards";
    static final String ARRIVAL = "nat_arrival";

    // palette
    static final int GOLD = 0xff3e6ae1, GOLD_LIGHT = 0xff8fb0ff, GOLD_DAY = 0xff3e6ae1;   // V5.9.0: Tesla blue (names kept)
    static final int GREEN = 0xff7fd6a8, AMBER = 0xfff0b93a, RED = 0xffff5f5f;
    static final int TRAFFIC_GREEN = 0xff3ccf8e, TRAFFIC_ORANGE = 0xfff0b93a, TRAFFIC_RED = 0xffff5f5f;

    private NatLuxury() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, 0); }
    static boolean column(Context c) { return prefs(c).getBoolean("column_v582", false); }
    static boolean locked(Context c) { return prefs(c).getBoolean("lock", false); }
    static void toggle(Context c, String key, boolean def) { prefs(c).edit().putBoolean(key, !prefs(c).getBoolean(key, def)).apply(); }

    static void resetPositions(Context c) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (String k : prefs(c).getAll().keySet()) if (k.startsWith("pos_")) e.remove(k);
        e.apply();
    }

    static int dp(Context c, int v) { return NatCockpitStyle.dp(c, v); }

    // ---------------------------------------------------------------- draggable card
    /** A card that moves after a 0.45 s press and remembers where it was put, per screen layout. */
    static class DragCard extends LinearLayout {
        final String id;
        String mode = "m1";
        int topLimit;
        int minLeft = 0, maxRight = -1;   // V5.8.2: horizontal bounds (clear of the left rail / panels)
        private float downX, downY, startX, startY;
        private boolean armed;
        private final int slop;
        private final Runnable arm = new Runnable() {
            @Override public void run() {
                if (locked(getContext())) return;
                armed = true;
                setPressed(false);
                cancelLongPress();
                animate().scaleX(1.06f).scaleY(1.06f).setDuration(120).start();
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
        };

        DragCard(Context c, String id) {
            super(c);
            this.id = id;
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            setClickable(true);
        }

        boolean dragging() { return armed; }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) { track(e); return armed; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            track(e);
            if (armed) return true;
            return super.onTouchEvent(e);
        }

        private void track(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX(); downY = e.getRawY();
                    startX = getTranslationX(); startY = getTranslationY();
                    armed = false;
                    removeCallbacks(arm);
                    postDelayed(arm, 450);
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!armed) {
                        if (Math.hypot(dx, dy) > slop * 1.5f) { removeCallbacks(arm); if (!locked(getContext())) { armed = true; setPressed(false); cancelLongPress(); animate().scaleX(1.04f).scaleY(1.04f).setDuration(100).start(); } }
                        if (armed) { setTranslationX(startX + dx); setTranslationY(startY + dy); clamp(); }
                    }
                    else { setTranslationX(startX + dx); setTranslationY(startY + dy); clamp(); }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(arm);
                    if (armed) { snap(); save(); animate().scaleX(1f).scaleY(1f).setDuration(120).start(); }
                    armed = false;
                    break;
                default:
            }
        }

        void clamp() {
            if (!(getParent() instanceof View)) return;
            View p = (View) getParent();
            float minX = minLeft - getLeft(), maxX = (maxRight > 0 ? maxRight : p.getWidth()) - getRight();
            float minY = topLimit - getTop(), maxY = p.getHeight() - getBottom();
            setTranslationX(Math.max(minX, Math.min(maxX, getTranslationX())));
            setTranslationY(Math.max(Math.min(minY, maxY), Math.min(maxY, getTranslationY())));
        }

        private void snap() {
            if (!(getParent() instanceof View)) return;
            View p = (View) getParent();
            int edge = dp(getContext(), 14), near = dp(getContext(), 70);
            float left = getLeft() + getTranslationX(), right = left + getWidth();
            int rb = maxRight > 0 ? maxRight : p.getWidth();
            if (left - minLeft < near) setTranslationX(minLeft + edge - getLeft());
            else if (rb - right < near) setTranslationX(rb - edge - getRight());
            clamp();
        }

        private void save() {
            prefs(getContext()).edit().putFloat("pos_" + mode + "_" + id + "_x", getTranslationX())
                    .putFloat("pos_" + mode + "_" + id + "_y", getTranslationY()).apply();
        }

        private long clampLogAt;

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (!armed) clamp();   // same frame as the layout, before it is drawn
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ReportLog.i("NatLuxury", "attach " + id + " " + System.identityHashCode(this)); }
        @Override protected void onDetachedFromWindow() { ReportLog.i("NatLuxury", "detach " + id + " " + System.identityHashCode(this)); super.onDetachedFromWindow(); }

        /** Put the card where the owner left it for this layout. */
        void place(String mode, int topLimit, int minLeft, int maxRight) {
            this.topLimit = topLimit; this.minLeft = minLeft; this.maxRight = maxRight;
            if (armed) return;
            this.mode = mode;
            SharedPreferences p = prefs(getContext());
            setTranslationX(p.getFloat("pos_" + mode + "_" + id + "_x", 0f));
            setTranslationY(p.getFloat("pos_" + mode + "_" + id + "_y", 0f));
            // V5.9.34: the caller has usually just requested a layout, which holds back posted messages until AFTER
            // the next frame - so a posted clamp let one frame be drawn at the raw saved position. Clamp now and again in onLayout.
            float rawX = getTranslationX(), rawY = getTranslationY();
            if (isLaidOut()) clamp();
            if ((rawX != getTranslationX() || rawY != getTranslationY()) && System.currentTimeMillis() - clampLogAt > 30000) {
                clampLogAt = System.currentTimeMillis();
                ReportLog.i("NatLuxury", "place " + id + " mode=" + mode + " saved=" + rawX + "," + rawY + " clamped=" + getTranslationX() + "," + getTranslationY()
                        + " view=" + System.identityHashCode(this) + " parent=" + System.identityHashCode(getParent()) + " size=" + getWidth() + "x" + getHeight());
            }
        }
    }

    /** V5.8.2: lets any plain view (search box...) be dragged by moving the finger; a plain tap still clicks. */
    static class Mover implements View.OnTouchListener {
        final String id; String mode = "m1"; int topLimit, minLeft, maxRight = -1;
        private float downX, downY, startX, startY; private boolean drag;
        Mover(String id) { this.id = id; }
        void place(View v, String mode, int topLimit, int minLeft, int maxRight) {
            this.topLimit = topLimit; this.minLeft = minLeft; this.maxRight = maxRight;
            if (drag) return;
            this.mode = mode;
            SharedPreferences p = prefs(v.getContext());
            v.setTranslationX(p.getFloat("pos_" + mode + "_" + id + "_x", 0f));
            v.setTranslationY(p.getFloat("pos_" + mode + "_" + id + "_y", 0f));
            if (v.isLaidOut()) clamp(v);
            v.post(() -> clamp(v));
        }
        void clamp(View v) {
            if (!(v.getParent() instanceof View)) return;
            View p = (View) v.getParent();
            float minX = minLeft - v.getLeft(), maxX = (maxRight > 0 ? maxRight : p.getWidth()) - v.getRight();
            float minY = topLimit - v.getTop(), maxY = p.getHeight() - v.getBottom();
            v.setTranslationX(Math.max(Math.min(minX, maxX), Math.min(maxX, v.getTranslationX())));
            v.setTranslationY(Math.max(Math.min(minY, maxY), Math.min(maxY, v.getTranslationY())));
        }
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX(); downY = e.getRawY(); startX = v.getTranslationX(); startY = v.getTranslationY(); drag = false;
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (!drag && !locked(v.getContext()) && Math.hypot(dx, dy) > ViewConfiguration.get(v.getContext()).getScaledTouchSlop() * 1.5f) {
                        drag = true; v.setPressed(false);
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (drag) { v.setTranslationX(startX + dx); v.setTranslationY(startY + dy); clamp(v); return true; }
                    return false;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (drag) {
                        drag = false;
                        prefs(v.getContext()).edit().putFloat("pos_" + mode + "_" + id + "_x", v.getTranslationX())
                                .putFloat("pos_" + mode + "_" + id + "_y", v.getTranslationY()).apply();
                        return true;
                    }
                    return false;
                default: return false;
            }
        }
    }

    // ---------------------------------------------------------------- card look
    /** V5.9.30: day cards are light frosted glass (cool white fading to pale blue, hairline edge), as in the owner's reference. */
    static final int DAY_CARD = 0xf2eef2f8;

    static android.graphics.drawable.GradientDrawable card(Context c, boolean dark, int radiusDp) {
        android.graphics.drawable.GradientDrawable g;
        if (dark) {
            g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xf2101114);
        } else {
            g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xf7f8fafd, 0xf2e2e9f6});
            g.setStroke(Math.max(1, dp(c, 1)), 0x2a1b2a40);
        }
        g.setCornerRadius(dp(c, dark ? Math.min(radiusDp, 12) : Math.min(radiusDp, 16)));
        return g;
    }

    // ---------------------------------------------------------------- trip maths
    private static final Pattern NUM_UNIT = Pattern.compile("(\\d+)\\s*(ชม|ชั่วโมง|h|hr|hour|นาที|น\\.|min)", Pattern.CASE_INSENSITIVE);

    /** "1 ชม. 5 นาที" -> 65, "49 นาที" -> 49, unknown -> -1. */
    static int minutes(String text) {
        if (text == null) return -1;
        Matcher m = NUM_UNIT.matcher(text);
        int total = 0; boolean any = false;
        while (m.find()) {
            any = true;
            int v = Integer.parseInt(m.group(1));
            String u = m.group(2).toLowerCase(Locale.ROOT);
            total += u.startsWith("ช") || u.startsWith("h") ? v * 60 : v;
        }
        return any ? total : -1;
    }

    /** Colour Maps gives its own ETA / duration text (green, orange or red for traffic), 0 when plain. */
    static int traffic(View panel, String... texts) {
        if (panel == null) return 0;
        java.util.List<TextView> all = new java.util.ArrayList<>();
        collect(panel, all, 0);
        for (TextView t : all) {
            CharSequence s = t.getText();
            if (s == null) continue;
            String v = s.toString();
            boolean match = false;
            for (String x : texts) if (x != null && !x.isEmpty() && (v.contains(x) || x.contains(v.trim()) && v.trim().length() > 2)) match = true;
            if (!match) continue;
            int k = classify(t.getCurrentTextColor());
            if (k != 0) return k;
        }
        return 0;
    }

    static int classify(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        if (hsv[1] < .35f || hsv[2] < .3f) return 0;
        float h = hsv[0];
        if (h < 20 || h > 335) return TRAFFIC_RED;
        if (h < 60) return TRAFFIC_ORANGE;
        if (h >= 75 && h <= 175) return TRAFFIC_GREEN;
        return 0;
    }

    static void collect(View v, java.util.List<TextView> out, int depth) {
        if (depth > 25 || v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) { out.add((TextView) v); return; }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out, depth + 1);
        }
    }

    // ---------------------------------------------------------------- speed
    /** km/h from the newest GPS fix, -1 when none in the last 6 s. */
    static int speedKmh(Context c) {
        try {
            android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return -1;
            android.location.Location best = null;
            for (String p : new String[]{android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.FUSED_PROVIDER}) {
                try {
                    android.location.Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (IllegalArgumentException ignored) { }
            }
            if (best == null || !best.hasSpeed() || System.currentTimeMillis() - best.getTime() > 6000) return -1;
            return Math.round(best.getSpeed() * 3.6f);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static final Pattern DIGITS = Pattern.compile("(\\d{2,3})");

    /** Maps' own speed-limit value (from its speed limit view), -1 when Maps shows none. */
    static int speedLimit(Activity a) {
        View root = a.getWindow().peekDecorView();
        View v = root == null ? null : findLimit(root, 0);
        if (v == null) return -1;
        StringBuilder sb = new StringBuilder();
        if (v.getContentDescription() != null) sb.append(v.getContentDescription()).append(' ');
        java.util.List<TextView> t = new java.util.ArrayList<>();
        collect(v, t, 0);
        for (TextView x : t) sb.append(x.getText()).append(' ');
        Matcher m = DIGITS.matcher(sb);
        int best = -1;
        while (m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (n >= 20 && n <= 160 && n % 5 == 0) { best = n; break; }
        }
        return best;
    }

    private static boolean loggedLimit;
    private static View findLimit(View v, int depth) {
        if (depth > 40 || !v.isShown() || NatMinimalEv.owned(v)) return null;
        String cls = v.getClass().getName().toLowerCase(Locale.ROOT);
        CharSequence cd = v.getContentDescription();
        String d = cd == null ? "" : cd.toString().toLowerCase(Locale.ROOT);
        if (cls.contains("speedlimit") || d.contains("speed limit") || d.contains("จำกัดความเร็ว")) {
            if (!loggedLimit) { loggedLimit = true; ReportLog.i("NatLuxury", "speed limit view: " + v.getClass().getName() + " cd=" + cd); }
            return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = findLimit(g.getChildAt(i), depth + 1);
                if (f != null) return f;
            }
        }
        return null;
    }

    /** Round white sign with a red ring, like the road sign; pulses when over the limit. */
    /** V5.9.31: round speed sign. Day: white disc, red ring, dark ink. Night: black disc, white ring, white ink. Shows the car's speed; a small badge shows Maps' limit. */
    static final class Sign extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int limit = -1, kmh = -1;
        boolean over, dark;
        Sign(Context c) { super(c); setLayerType(LAYER_TYPE_SOFTWARE, null); }
        void set(int limit, boolean over, int kmh, boolean dark) {
            if (this.limit == limit && this.over == over && this.kmh == kmh && this.dark == dark) return;
            this.limit = limit; this.over = over; this.kmh = kmh; this.dark = dark; invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            if (limit <= 0 && kmh < 0) return;
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f - dp(getContext(), 6), cx = w / 2f, cy = h / 2f;
            float pulse = over ? (float) (0.5 + 0.5 * Math.sin(android.os.SystemClock.uptimeMillis() / 220.0)) : 0f;
            int red = 0xffe5484d, disc = dark ? 0xff0b0c0e : 0xffffffff, ink = dark ? 0xffffffff : 0xff111111;
            int ring = dark && !over ? 0xffffffff : red;
            p.setStyle(Paint.Style.FILL);
            p.setColor(disc);
            p.setShadowLayer(over ? r * (.3f + .5f * pulse) : dp(getContext(), 4), 0, over ? 0 : dp(getContext(), 1), over ? red : 0x55000000);
            c.drawCircle(cx, cy, r, p);
            p.clearShadowLayer();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * .16f);
            p.setColor(ring);
            c.drawCircle(cx, cy, r - r * .08f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(over ? red : ink);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            String big = kmh >= 0 ? String.valueOf(kmh) : String.valueOf(limit);
            p.setTextSize(r * (big.length() >= 3 ? .78f : .98f));
            c.drawText(big, cx, cy - (p.descent() + p.ascent()) / 2 - r * .1f, p);
            p.setTypeface(Typeface.DEFAULT);
            p.setTextSize(r * .27f);
            p.setColor(over ? red : (dark ? 0xffc9ced6 : 0xff4a5560));
            c.drawText("กม/ชม", cx, cy + r * .62f, p);
            if (limit > 0 && kmh >= 0) {   // the limit as a small badge, top-right
                float br = r * .34f, bx = cx + r * .78f, by = cy - r * .78f;
                p.setStyle(Paint.Style.FILL); p.setColor(0xffffffff); c.drawCircle(bx, by, br, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(br * .26f); p.setColor(red); c.drawCircle(bx, by, br - br * .13f, p);
                p.setStyle(Paint.Style.FILL); p.setColor(0xff111111); p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(br * (limit >= 100 ? .9f : 1.15f));
                c.drawText(String.valueOf(limit), bx, by - (p.descent() + p.ascent()) / 2, p);
            }
            if (over && isShown()) postInvalidateDelayed(50);
        }
    }

    /** V5.9.31: our own line icons for the left tool rail (route, layers, locate, sound, +, -). */
    static final class RailGlyph extends android.graphics.drawable.Drawable {
        static final int ROUTE = 1, LAYERS = 2, LOCATE = 3, SOUND = 4, PLUS = 5, MINUS = 6, STAR = 7, SUN = 8, MOON = 9;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;
        RailGlyph(int kind, int ink) {
            this.kind = kind;
            p.setColor(ink); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float s = Math.min(b.width(), b.height()), u = s / 24f, x0 = b.centerX() - s / 2f, y0 = b.centerY() - s / 2f;
            p.setStrokeWidth(u * 1.9f);
            android.graphics.Path q = new android.graphics.Path();
            switch (kind) {
                case ROUTE:
                    p.setStyle(Paint.Style.STROKE);
                    c.drawCircle(x0 + 6 * u, y0 + 5.5f * u, 2.3f * u, p);
                    q.moveTo(x0 + 8.3f * u, y0 + 5.5f * u); q.cubicTo(x0 + 20 * u, y0 + 5.5f * u, x0 + 18 * u, y0 + 12 * u, x0 + 12 * u, y0 + 12 * u);
                    q.cubicTo(x0 + 6 * u, y0 + 12 * u, x0 + 4 * u, y0 + 18.5f * u, x0 + 15.7f * u, y0 + 18.5f * u);
                    c.drawPath(q, p);
                    p.setStyle(Paint.Style.FILL); c.drawCircle(x0 + 18 * u, y0 + 18.5f * u, 2.3f * u, p);
                    break;
                case LAYERS:
                    for (int i = 0; i < 3; i++) {
                        float dy = (i - 1) * 4.2f * u + 12 * u;
                        q.reset(); q.moveTo(x0 + 12 * u, dy - 5 * u); q.lineTo(x0 + 21 * u, dy); q.lineTo(x0 + 12 * u, dy + 5 * u); q.lineTo(x0 + 3 * u, dy); q.close();
                        p.setStyle(Paint.Style.STROKE); c.drawPath(q, p);
                    }
                    break;
                case LOCATE:
                    q.moveTo(x0 + 12 * u, y0 + 3 * u); q.lineTo(x0 + 19 * u, y0 + 20 * u); q.lineTo(x0 + 12 * u, y0 + 15.5f * u); q.lineTo(x0 + 5 * u, y0 + 20 * u); q.close();
                    p.setStyle(Paint.Style.STROKE); c.drawPath(q, p);
                    break;
                case SOUND:
                    q.moveTo(x0 + 4 * u, y0 + 9 * u); q.lineTo(x0 + 8 * u, y0 + 9 * u); q.lineTo(x0 + 13 * u, y0 + 5 * u); q.lineTo(x0 + 13 * u, y0 + 19 * u); q.lineTo(x0 + 8 * u, y0 + 15 * u); q.lineTo(x0 + 4 * u, y0 + 15 * u); q.close();
                    p.setStyle(Paint.Style.STROKE); c.drawPath(q, p);
                    c.drawArc(x0 + 12 * u, y0 + 8 * u, x0 + 19 * u, y0 + 16 * u, -50, 100, false, p);
                    break;
                case PLUS:
                    p.setStyle(Paint.Style.STROKE);
                    c.drawLine(x0 + 12 * u, y0 + 5 * u, x0 + 12 * u, y0 + 19 * u, p); c.drawLine(x0 + 5 * u, y0 + 12 * u, x0 + 19 * u, y0 + 12 * u, p);
                    break;
                case MINUS:
                    p.setStyle(Paint.Style.STROKE); c.drawLine(x0 + 5 * u, y0 + 12 * u, x0 + 19 * u, y0 + 12 * u, p);
                    break;
                case SUN:
                    p.setStyle(Paint.Style.STROKE);
                    c.drawCircle(x0 + 12 * u, y0 + 12 * u, 4.2f * u, p);
                    for (int i = 0; i < 8; i++) {
                        double ang = i * Math.PI / 4;
                        c.drawLine(x0 + 12 * u + (float) Math.cos(ang) * 7.4f * u, y0 + 12 * u + (float) Math.sin(ang) * 7.4f * u,
                                x0 + 12 * u + (float) Math.cos(ang) * 10 * u, y0 + 12 * u + (float) Math.sin(ang) * 10 * u, p);
                    }
                    break;
                case MOON:
                    q.moveTo(x0 + 17.5f * u, y0 + 15.5f * u);
                    q.cubicTo(x0 + 10 * u, y0 + 17.5f * u, x0 + 5.5f * u, y0 + 11 * u, x0 + 8.5f * u, y0 + 4.5f * u);
                    q.cubicTo(x0 + 3 * u, y0 + 6 * u, x0 + 2.5f * u, y0 + 15 * u, x0 + 9.5f * u, y0 + 19.5f * u);
                    q.cubicTo(x0 + 13 * u, y0 + 21.5f * u, x0 + 17 * u, y0 + 19.5f * u, x0 + 18.5f * u, y0 + 16.5f * u);
                    p.setStyle(Paint.Style.STROKE); c.drawPath(q, p);
                    p.setStyle(Paint.Style.FILL); c.drawCircle(x0 + 18 * u, y0 + 6 * u, 1.3f * u, p);
                    break;
                default:
                    for (int i = 0; i < 10; i++) {
                        double ang = -Math.PI / 2 + i * Math.PI / 5; float rr = (i % 2 == 0 ? 9f : 4f) * u;
                        float px = x0 + 12 * u + (float) Math.cos(ang) * rr, py = y0 + 12.5f * u + (float) Math.sin(ang) * rr;
                        if (i == 0) q.moveTo(px, py); else q.lineTo(px, py);
                    }
                    q.close(); p.setStyle(Paint.Style.STROKE); c.drawPath(q, p);
            }
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    // ---------------------------------------------------------------- arrival summary
    static void arrival(Activity a, String place, long tookMs, double km, int used, int soc, boolean dark) {
        try {
            ViewGroup content = a.findViewById(android.R.id.content);
            if (content == null) return;
            View old = content.findViewWithTag(ARRIVAL);
            if (old != null) content.removeView(old);
            LinearLayout box = new LinearLayout(a);
            box.setTag(ARRIVAL);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            box.setBackground(card(a, dark, 24));
            box.setPadding(dp(a, 28), dp(a, 20), dp(a, 28), dp(a, 20));
            box.setElevation(dp(a, 12));
            box.setTranslationZ(10002);
            int ink = dark ? 0xffeef1f4 : 0xff1c1f24, sub = dark ? 0xff8b95a1 : 0xff7a6f5c;
            TextView title = new TextView(a);
            title.setText("✓  " + (place == null || place.isEmpty() ? "ถึงปลายทางแล้ว" : place));
            title.setTextColor(dark ? GOLD_LIGHT : GOLD_DAY);
            title.setTextSize(22);
            title.setSingleLine(true);
            box.addView(title);
            LinearLayout row = new LinearLayout(a);
            row.setPadding(0, dp(a, 14), 0, 0);
            long min = Math.max(1, Math.round(tookMs / 60000.0));
            stat(a, row, "เวลา", min + " นาที", ink, sub);
            if (km > 0) stat(a, row, "ระยะ", String.format(Locale.ROOT, km < 10 ? "%.1f กม." : "%.0f กม.", km), ink, sub);
            if (used >= 0) stat(a, row, "ใช้แบต", used + "%", ink, sub);
            if (soc >= 0) stat(a, row, "แบตเหลือ", soc + "%", soc < 20 ? AMBER : GREEN, sub);
            box.addView(row);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER);
            content.addView(box, lp);
            box.setAlpha(0f);
            box.animate().alpha(1f).setDuration(250).start();
            box.setOnClickListener(v -> content.removeView(box));
            box.postDelayed(() -> box.animate().alpha(0f).setDuration(300).withEndAction(() -> content.removeView(box)).start(), 5000);
        } catch (RuntimeException e) {
            ReportLog.i("NatLuxury", "arrival card skipped: " + e);
        }
    }

    private static void stat(Context c, LinearLayout row, String label, String value, int ink, int sub) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        TextView l = new TextView(c);
        l.setText(label); l.setTextColor(sub); l.setTextSize(12); l.setLetterSpacing(.1f);
        TextView v = new TextView(c);
        v.setText(value); v.setTextColor(ink); v.setTextSize(22);
        v.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        col.addView(l); col.addView(v);
        row.addView(col);
    }

    // ---------------------------------------------------------------- Maps' "search along route" rows
    private static final java.util.WeakHashMap<View, Boolean> ROWS = new java.util.WeakHashMap<>();
    private static long lastRowAsk;

    private static boolean detourText(CharSequence c) {
        if (c == null) return false;
        String t = c.toString().toLowerCase(Locale.ROOT);
        return t.contains("อ้อมไป") || t.contains("detour") || t.contains("min out of the way");
    }

    private static void findRows(View v, java.util.List<View> out, int depth) {
        if (depth > 40 || !v.isShown() || NatMinimalEv.owned(v) || NatTeslaCards.mine(v)) return;
        if (v instanceof TextView && detourText(((TextView) v).getText())) {
            View row = v;
            for (int i = 0; i < 8 && !row.isClickable() && row.getParent() instanceof View; i++) row = (View) row.getParent();
            if (row.isClickable() && !out.contains(row)) out.add(row);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) findRows(g.getChildAt(i), out, depth + 1);
        }
    }

    /** Tapping a place in Maps' along-route list (chargers, coffee…) asks: start a new trip, or add as a stop. */
    static void guardRouteRows(Activity a) {
        try {
            View root = a.getWindow().peekDecorView();
            if (root == null) return;
            java.util.List<View> rows = new java.util.ArrayList<>();
            findRows(root, rows, 0);
            // V5.8.1 (Claude): gold "➤ ไป" pill drawn on each row (overlay: Maps' own row layout is untouched)
            for (java.util.Map.Entry<View, GoPill> en : PILLS.entrySet()) {
                View r = en.getKey();
                if (r != null && !rows.contains(r)) { r.getOverlay().remove(en.getValue()); }
            }
            for (View row : rows) {
                GoPill pill = PILLS.get(row);
                if (pill == null) { pill = new GoPill(a); PILLS.put(row, pill); }
                row.getOverlay().remove(pill);
                row.getOverlay().add(pill);
                int pw = dp(a, 78), ph = dp(a, 36), right = row.getWidth() - dp(a, 14), cy = row.getHeight() / 2;
                pill.setBounds(right - pw, cy - ph / 2, right, cy + ph / 2);
                if (ROWS.containsKey(row)) continue;
                ROWS.put(row, Boolean.TRUE);
                final float[] down = new float[2];
                final boolean[] moved = new boolean[1];
                final int slop = ViewConfiguration.get(a).getScaledTouchSlop();
                row.setOnTouchListener((view, e) -> {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN: down[0] = e.getRawX(); down[1] = e.getRawY(); moved[0] = false; break;
                        case MotionEvent.ACTION_MOVE:
                            if (Math.hypot(e.getRawX() - down[0], e.getRawY() - down[1]) > slop) moved[0] = true; break;
                        case MotionEvent.ACTION_UP:
                            long now = android.os.SystemClock.elapsedRealtime();
                            if (!moved[0] && now - lastRowAsk > 800) { lastRowAsk = now; askRow(a, view); }
                            break;
                        default:
                    }
                    return true;
                });
            }
        } catch (RuntimeException e) {
            ReportLog.w("NatLuxury", "guardRouteRows", e);
        }
    }

    private static final java.util.WeakHashMap<View, GoPill> PILLS = new java.util.WeakHashMap<>();

    static final class GoPill extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float r, text;
        GoPill(Context c) { r = dp(c, 18); text = dp(c, 15); }
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            p.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, GOLD, GOLD_LIGHT, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(b.left, b.top, b.right, b.bottom, r, r, p);
            p.setShader(null);
            p.setColor(0xff1a1408);
            p.setTextSize(text);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText("\u27A4 ไป", b.exactCenterX(), b.exactCenterY() - (p.descent() + p.ascent()) / 2, p);
        }
        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static void askRow(Activity a, View row) {
        if (a.isFinishing() || a.isDestroyed()) return;
        java.util.List<TextView> t = new java.util.ArrayList<>();
        collect(row, t, 0);
        TextView title = null;
        for (TextView x : t) {
            CharSequence s = x.getText();
            if (s == null || s.length() < 2 || detourText(s)) continue;
            if (title == null || x.getTextSize() > title.getTextSize()) title = x;
        }
        String name = title == null ? null : title.getText().toString().replaceAll("^\\s*\\d+\\s*", "").trim();
        String address = null;
        for (TextView x : t) {
            if (x == title) continue;
            CharSequence s = x.getText();
            if (s == null || s.length() < 6 || detourText(s) || s.toString().contains("นาที") || s.toString().contains("%")) continue;
            address = s.toString().trim();
            break;
        }
        if (name == null || name.isEmpty()) { row.performClick(); return; }
        final String q = address == null ? name : name + " " + address;
        // V5.9.23: every place picked in a search list starts a NEW trip straight away (the old trip and its stops are
        // ended by the app). No question is asked; adding a stop is only ever the owner's own tap on "เพิ่มจุดแวะ".
        NatTeslaCards.startNew(a, q, name);
    }
}
