package com.ai.app.my;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Replaces repetitive Material BottomSheetDialogs with context-appropriate
 * themed overlays (Top Floating Popover for Sort menus, Center Properties Card for Info/Details).
 */
public class LiyaSmartModal extends Dialog {

    public static final int STYLE_CENTER_CARD = 0;
    public static final int STYLE_TOP_POPOVER = 1;

    private final int style;

    public LiyaSmartModal(Context context, int style) {
        super(context);
        this.style = style;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
    }

    @Override
    public void setContentView(View view) {
        if (view != null) {
            LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(getContext());
            GradientDrawable bg = LiyaThemeManager.roundedCard(getContext(), p.surface, p.stroke, 22, 1);
            view.setBackground(bg);
            adaptTreeForTheme(view, p, 0);
        }
        super.setContentView(view);
        configureWindow();
    }

    private void configureWindow() {
        Window w = getWindow();
        if (w == null) return;
        Context ctx = getContext();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int targetW = Math.min(screenW - LiyaDialogsHelper.dp(ctx, 28), LiyaDialogsHelper.dp(ctx, 430));
        w.setLayout(targetW, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (style == STYLE_TOP_POPOVER) {
            w.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.y = LiyaDialogsHelper.dp(ctx, 64);
            w.setAttributes(lp);
            w.setDimAmount(0.40f);
            w.setWindowAnimations(R.style.LiyaTopPopoverAnim);
        } else {
            w.setGravity(Gravity.CENTER);
            w.setDimAmount(0.55f);
            w.setWindowAnimations(R.style.LiyaCenterCardAnim);
        }
    }

    private void adaptTreeForTheme(View v, LiyaThemeManager.Palette p, int depth) {
        if (v == null || depth > 5) return;
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            int tc = tv.getCurrentTextColor();
            int r = Color.red(tc), g = Color.green(tc), b = Color.blue(tc);
            double lum = 0.299 * r + 0.587 * g + 0.114 * b;
            boolean neutral = Math.abs(r - g) < 40 && Math.abs(g - b) < 45;
            if (neutral) {
                if (!p.isLight && lum < 85) tv.setTextColor(p.textPrimary);
                else if (!p.isLight && lum < 145) tv.setTextColor(p.textSecondary);
                else if (p.isLight && lum > 200) tv.setTextColor(p.textPrimary);
            }
        } else if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            if (depth > 0 && v.getBackground() instanceof ColorDrawable) {
                int c = ((ColorDrawable) v.getBackground()).getColor();
                if (Color.alpha(c) >= 220) {
                    int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                    double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                    if (Math.abs(r - g) < 35 && Math.abs(g - b) < 40) {
                        if (lum > 220 && !p.isLight) v.setBackgroundColor(p.surfaceElevated);
                        else if (lum < 35 && p.isLight) v.setBackgroundColor(p.surfaceElevated);
                    }
                }
            } else if (v instanceof ImageView) {
                // Keep icon tints readable
            }
            for (int i = 0; i < vg.getChildCount(); i++) {
                adaptTreeForTheme(vg.getChildAt(i), p, depth + 1);
            }
        }
    }
}
