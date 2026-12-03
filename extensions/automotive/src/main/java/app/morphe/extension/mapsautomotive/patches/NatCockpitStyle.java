package app.morphe.extension.mapsautomotive.patches;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.ContextThemeWrapper;
import android.widget.TextView;

/** Shared NAT cockpit colors and surfaces. The Maps renderer keeps its own theme. */
final class NatCockpitStyle {
    static final int RADIUS = 14;
    static final int TARGET = 48;
    static final int ICON = 22;

    private NatCockpitStyle() {}

    static int background(boolean dark) { return dark ? 0xff080d13 : 0xfff4f6f8; }
    static int surface(boolean dark) { return dark ? 0xff111820 : 0xffffffff; }
    static int raised(boolean dark) { return dark ? 0xff19232d : 0xffedf2f6; }
    static int primary(boolean dark) { return dark ? 0xfff4f7fa : 0xff111820; }
    static int secondary(boolean dark) { return dark ? 0xff9caab8 : 0xff596675; }
    static int titanium(boolean dark) { return dark ? 0xffb9c5d1 : 0xff445567; }
    static int accent(boolean dark) { return dark ? 0xff8dcfe8 : 0xff16688b; }
    static int green(boolean dark) { return dark ? 0xff7ddbb6 : 0xff006744; }
    static int amber(boolean dark) { return dark ? 0xffffba70 : 0xff8a4707; }
    static int red(boolean dark) { return dark ? 0xffff555f : 0xffad1c2a; }
    static int divider(boolean dark) { return dark ? 0xff273440 : 0xffdce3e9; }
    static int warningSurface(boolean dark) { return dark ? 0xff371b24 : 0xffffedf0; }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(Context context, int color, int border, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        if (border != 0) drawable.setStroke(dp(context, 1), border);
        return drawable;
    }

    static void action(TextView view, boolean dark, boolean active) {
        Context context = view.getContext();
        view.setTextColor(active ? accent(dark) : primary(dark));
        view.setFontFeatureSettings("tnum");
        view.setMinHeight(dp(context, TARGET));
        int border = active ? accent(dark) : 0;
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(dark ? 0x30ffffff : 0x20000000),
                rounded(context, raised(dark), border, RADIUS), null));
        view.setSelected(active);
    }

    static AlertDialog.Builder dialog(Context context) {
        return new AlertDialog.Builder(context, dialogTheme(context));
    }

    static Context dialogContext(Context context) {
        return new ContextThemeWrapper(context, dialogTheme(context));
    }

    private static int dialogTheme(Context context) {
        return ColorScheme.nightColors(context) ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert;
    }
}
