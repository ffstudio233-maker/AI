package com.ai.app.my;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class LiyaEdgeToEdgeHelper {

    public static void apply(Activity act) {
        apply(act, false);
    }

    public static void apply(Activity act, boolean handleIme) {
        if (act == null) return;
        Window w = act.getWindow();
        if (w == null) return;

        WindowCompat.setDecorFitsSystemWindows(w, false);
        if (Build.VERSION.SDK_INT >= 21) {
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
        }

        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(act);
        WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
        if (ctrl != null) {
            ctrl.setAppearanceLightStatusBars(p.isLight);
            ctrl.setAppearanceLightNavigationBars(p.isLight);
        }

        View content = act.findViewById(android.R.id.content);
        if (!(content instanceof ViewGroup) || ((ViewGroup) content).getChildCount() == 0) return;
        final View root = ((ViewGroup) content).getChildAt(0);
        if (Boolean.TRUE.equals(root.getTag(R.id.liya_insets_applied))) return;
        root.setTag(R.id.liya_insets_applied, Boolean.TRUE);

        final int initL = root.getPaddingLeft();
        final int initT = root.getPaddingTop();
        final int initR = root.getPaddingRight();
        final int initB = root.getPaddingBottom();

        final int mask = handleIme
                ? (WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.displayCutout())
                : (WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(mask);
            v.setPadding(
                    initL + bars.left,
                    initT + bars.top,
                    initR + bars.right,
                    initB + bars.bottom
            );
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    public static void applyToDialogWindow(Window w, boolean isLight) {
        if (w == null) return;
        WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
        if (ctrl != null) {
            ctrl.setAppearanceLightStatusBars(isLight);
            ctrl.setAppearanceLightNavigationBars(isLight);
        }
    }
}
