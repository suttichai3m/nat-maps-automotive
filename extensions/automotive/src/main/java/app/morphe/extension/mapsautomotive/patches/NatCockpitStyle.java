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
    static final int RADIUS = 6;
    static final int TARGET = 48;
    static final int ICON = 22;

    private NatCockpitStyle() {}

    static int background(boolean dark) { return dark ? 0xff111820 : 0xffe9edf0; }
    static int surface(boolean dark) { return dark ? 0xff202b35 : 0xfff1f4f7; }
    static int raised(boolean dark) { return dark ? 0xff273747 : 0xffe0ebf6; }
    static int primary(boolean dark) { return dark ? 0xffedf4fa : 0xff182633; }
    static int secondary(boolean dark) { return dark ? 0xffb5c4d0 : 0xff465969; }
    static int titanium(boolean dark) { return dark ? 0xffb6c0ba : 0xff46534d; }
    static int accent(boolean dark) { return dark ? 0xff67b6ff : 0xff0967bd; }
    static int green(boolean dark) { return dark ? 0xffa7d9bf : 0xff22654d; }
    static int amber(boolean dark) { return dark ? 0xffffba70 : 0xff8a4707; }
    static int red(boolean dark) { return dark ? 0xffe99a90 : 0xffad1c2a; }
    static int divider(boolean dark) { return dark ? 0xff303943 : 0xffc9cec4; }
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
        int border = 0;
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(dark ? 0x30ffffff : 0x20000000),
                rounded(context, active ? raised(dark) : surface(dark), border, RADIUS), null));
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
