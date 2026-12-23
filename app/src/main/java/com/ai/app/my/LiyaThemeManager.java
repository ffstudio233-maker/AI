package com.ai.app.my;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * 2-Mode Theme Manager for Liya Baby (Night Mode & Dark Mode)
 * with automatic Phone System Dark Mode sync (MODE_AUTO is default).
 *
 * - MODE_AUTO: follows phone setting (System Dark -> Dark Mode AMOLED, System Light -> Night Mode Navy)
 * - MODE_NIGHT: Deep Midnight Navy (#070B14) with luminous cyan/indigo accents
 * - MODE_DARK: True AMOLED Obsidian (#060608) with crisp graphite surfaces
 */
public class LiyaThemeManager {

    private static final String PREFS = "liya_theme_prefs";
    private static final String KEY_MODE = "active_theme_mode_v2";

    public static final String MODE_AUTO = "auto";
    public static final String MODE_NIGHT = "night";
    public static final String MODE_DARK = "dark";

    public static class Palette {
        public final String id;
        public final String label;
        public final String subtitle;
        public final boolean isLight;
        public final int bg;
        public final int surface;
        public final int surfaceElevated;
        public final int stroke;
        public final int accent;
        public final int accentSecondary;
        public final int textPrimary;
        public final int textSecondary;
        public final int textMuted;
        public final int onAccent;
        public final int danger;
        public final int success;
        public final int warning;
        public final int ripple;

        public Palette(String id, String label, String subtitle, boolean isLight,
                       int bg, int surface, int surfaceElevated, int stroke,
                       int accent, int accentSecondary,
                       int textPrimary, int textSecondary, int textMuted,
                       int onAccent, int danger, int success, int warning, int ripple) {
            this.id = id;
            this.label = label;
            this.subtitle = subtitle;
            this.isLight = isLight;
            this.bg = bg;
            this.surface = surface;
            this.surfaceElevated = surfaceElevated;
            this.stroke = stroke;
            this.accent = accent;
            this.accentSecondary = accentSecondary;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.textMuted = textMuted;
            this.onAccent = onAccent;
            this.danger = danger;
            this.success = success;
            this.warning = warning;
            this.ripple = ripple;
        }
    }

    public static final Palette NIGHT_PALETTE = new Palette(
            MODE_NIGHT, "Night", "Deep cosmic navy", false,
            Color.parseColor("#070B14"),
            Color.parseColor("#0F172A"),
            Color.parseColor("#18243E"),
            Color.parseColor("#253657"),
            Color.parseColor("#38BDF8"),
            Color.parseColor("#818CF8"),
            Color.parseColor("#F1F5F9"),
            Color.parseColor("#94A3B8"),
            Color.parseColor("#64748B"),
            Color.parseColor("#04121F"),
            Color.parseColor("#FB7185"),
            Color.parseColor("#34D399"),
            Color.parseColor("#FBBF24"),
            Color.parseColor("#2838BDF8")
    );

    public static final Palette DARK_PALETTE = new Palette(
            MODE_DARK, "Dark", "AMOLED obsidian", false,
            Color.parseColor("#060608"),
            Color.parseColor("#111115"),
            Color.parseColor("#1B1B22"),
            Color.parseColor("#2C2C36"),
            Color.parseColor("#60A5FA"),
            Color.parseColor("#A78BFA"),
            Color.parseColor("#F4F4F5"),
            Color.parseColor("#A1A1AA"),
            Color.parseColor("#71717A"),
            Color.parseColor("#060E1A"),
            Color.parseColor("#F87171"),
            Color.parseColor("#4ADE80"),
            Color.parseColor("#FACC15"),
            Color.parseColor("#2860A5FA")
    );

    public static final Palette[] ALL_MODES = new Palette[]{NIGHT_PALETTE, DARK_PALETTE};

    /** Returns the stored preference: "auto" (default), "night", or "dark". */
    public static String getModeId(Context ctx) {
        if (ctx == null) return MODE_AUTO;
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = sp.getString(KEY_MODE, MODE_AUTO);
        if (MODE_NIGHT.equals(saved) || MODE_DARK.equals(saved) || MODE_AUTO.equals(saved)) {
            return saved;
        }
        return MODE_AUTO;
    }

    public static void setModeId(Context ctx, String modeId) {
        if (ctx == null || modeId == null) return;
        String clean = (MODE_NIGHT.equals(modeId) || MODE_DARK.equals(modeId)) ? modeId : MODE_AUTO;
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putString(KEY_MODE, clean).apply();
    }

    public static boolean isPhoneInDarkMode(Context ctx) {
        if (ctx == null) return false;
        int nightFlags = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    public static String getResolvedModeId(Context ctx) {
        String pref = getModeId(ctx);
        if (MODE_AUTO.equals(pref)) {
            return isPhoneInDarkMode(ctx) ? MODE_DARK : MODE_NIGHT;
        }
        return pref;
    }

    public static String getActiveModeDisplayLabel(Context ctx) {
        String pref = getModeId(ctx);
        String resolved = getResolvedModeId(ctx);
        String name = MODE_DARK.equals(resolved) ? "Dark Mode" : "Night Mode";
        return MODE_AUTO.equals(pref) ? (name + " (Auto Sync)") : name;
    }

    public static Palette getPalette(Context ctx) {
        return getPaletteById(getResolvedModeId(ctx));
    }

    public static Palette getPaletteById(String id) {
        return MODE_DARK.equalsIgnoreCase(id) ? DARK_PALETTE : NIGHT_PALETTE;
    }

    public static int alpha(int color, int alpha0to255) {
        return Color.argb(Math.max(0, Math.min(255, alpha0to255)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public static void applyToActivity(Activity act) {
        if (act == null) return;
        Palette p = getPalette(act);
        Window w = act.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(p.bg));
            if (Build.VERSION.SDK_INT >= 21) {
                w.setStatusBarColor(Color.TRANSPARENT);
                w.setNavigationBarColor(Color.TRANSPARENT);
            }
            WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
            if (ctrl != null) {
                ctrl.setAppearanceLightStatusBars(false);
                ctrl.setAppearanceLightNavigationBars(false);
            }
        }

        View content = act.findViewById(android.R.id.content);
        if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
            View root = ((ViewGroup) content).getChildAt(0);
            recolorRootSafely(root, p, 0);
        }
    }

    private static void recolorRootSafely(View v, Palette p, int depth) {
        if (v == null || depth > 3) return;
        if (v.getBackground() instanceof ColorDrawable) {
            int c = ((ColorDrawable) v.getBackground()).getColor();
            if (Color.alpha(c) >= 225) {
                int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                boolean isNeutral = Math.abs(r - g) < 42 && Math.abs(g - b) < 48;
                if (isNeutral && (depth == 0 || lum < 30 || lum > 228)) {
                    v.setBackgroundColor(depth == 0 ? p.bg : p.surface);
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child instanceof TextView) {
                    TextView tv = (TextView) child;
                    int tc = tv.getCurrentTextColor();
                    int r = Color.red(tc), g = Color.green(tc), b = Color.blue(tc);
                    double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                    boolean neutral = Math.abs(r - g) < 40 && Math.abs(g - b) < 45;
                    if (neutral && lum < 75) {
                        tv.setTextColor(p.textPrimary);
                    }
                }
                if (child instanceof ViewGroup && depth < 2) {
                    recolorRootSafely(child, p, depth + 1);
                }
            }
        }
    }

    public static GradientDrawable roundedCard(Context ctx, int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(LiyaDialogsHelper.dp(ctx, radiusDp));
        if (strokeDp > 0) gd.setStroke(LiyaDialogsHelper.dp(ctx, strokeDp), stroke);
        return gd;
    }
}
