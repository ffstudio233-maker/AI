package com.ai.app.my;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class LiyaDialogsHelper {

    public static class CosmicDialogRef {
        public Dialog dialog;
        public LinearLayout body;
        public TextView primaryBtn;
        public TextView cancelBtn;
    }

    public static class InboxReportItem {
        public String id, senderName, senderEmail, message, category;
        public long timestamp;
        public boolean read;

        public InboxReportItem(String id, String senderName, String senderEmail,
                               String message, String category, long timestamp, boolean read) {
            this.id = id;
            this.senderName = senderName;
            this.senderEmail = senderEmail;
            this.message = message;
            this.category = category;
            this.timestamp = timestamp;
            this.read = read;
        }
    }

    public interface AccountCardListener {
        void onOpenCustomApiKey();
        void onSignOutOrSwitch();
    }

    public interface CustomApiKeyListener {
        void onSaveKey(String key);
        void onSwitchToDefault();
    }

    public interface CallPermissionListener {
        void onInitiateCall(String number);
        void onOpenTelegram();
    }

    public interface InboxListener {
        void onMarkRead(InboxReportItem item);
        void onDeleteReport(InboxReportItem item);
    }

    public interface PromptListener {
        void onPromptSelected(String promptText);
    }

    public interface AttachmentPickerListener {
        void onPickCamera();
        void onPickPhotos();
        void onPickFiles();
    }

    public interface MemoryListener {
        void onDeleteMemory(String node, String key);
        void onSaveNote(String text);
    }

    public interface ModelVoiceListener {
        void onModelSelected(String model);
        void onVoiceSelected(String voice);
    }

    public interface SettingsListener {
        void onOpenNexFileHub();
        void onRequestPermissions();
        void onOpenCustomApiKey();
        void onOpenAccountCard();
        void onContactSayem();
        void onFloatingOrbClick();
        void onClearLocalCache();
    }

    public interface ChatActionListener {
        void onRename(String newTitle);
        void onConfirmDelete();
    }

    public interface UserMsgActionListener {
        void onEditInPrompt(String text);
    }

    public static int dp(Context ctx, int dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private static void copyTextSafe(Context ctx, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text != null ? text : ""));
            }
        } catch (Exception ignored) {}
    }

    // -------------------------------------------------------------------------
    // DISTINCT PRESENTATION BUILDERS (replaces repetitive bottom sheets)
    // -------------------------------------------------------------------------

    /** Style A: Full-screen slide-in-right modal page (Settings, Inbox, Memory Vault) */
    public static Dialog buildSlidePageDialog(Context ctx, View view, boolean cancelable) {
        Dialog d = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(view);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
            w.setBackgroundDrawable(new ColorDrawable(p.bg));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setGravity(Gravity.END);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setWindowAnimations(R.style.LiyaSlidePageAnim);
            if (Build.VERSION.SDK_INT >= 21) {
                w.setStatusBarColor(p.surface);
                w.setNavigationBarColor(p.bg);
            }
            LiyaEdgeToEdgeHelper.applyToDialogWindow(w, p.isLight);
        }
        return d;
    }

    /** Style B: Centered elevated glass card (Confirm, Rename, Add Note, API Key, Call, Info) */
    public static Dialog buildCenterCardDialog(Context ctx, View view, boolean cancelable) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(view);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int targetW = Math.min(screenW - dp(ctx, 28), dp(ctx, 440));
            w.setLayout(targetW, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setDimAmount(0.58f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.setWindowAnimations(R.style.LiyaCenterCardAnim);
        }
        return d;
    }

    /** Style C: Top-aligned floating popover (Profile Card, Sort Menu) */
    public static Dialog buildTopPopoverDialog(Context ctx, View view, boolean cancelable) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(view);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int targetW = Math.min(screenW - dp(ctx, 24), dp(ctx, 420));
            w.setLayout(targetW, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.y = dp(ctx, 56);
            w.setAttributes(attrs);
            w.setDimAmount(0.42f);
            w.setWindowAnimations(R.style.LiyaTopPopoverAnim);
        }
        return d;
    }

    /** Style D: Floating card deck positioned cleanly above input bar (Attachments, Quick Prompts) */
    public static Dialog buildFloatingDeckDialog(Context ctx, View view, boolean cancelable) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(view);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int targetW = Math.min(screenW - dp(ctx, 24), dp(ctx, 460));
            w.setLayout(targetW, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.y = dp(ctx, 76);
            w.setAttributes(attrs);
            w.setDimAmount(0.38f);
            w.setWindowAnimations(R.style.LiyaFloatingDeckAnim);
        }
        return d;
    }

    /** Legacy method name preserved — upgraded from bottom sheet to centered card dialog */
    public static Dialog buildBottomSheetDialog(Context ctx, View view, boolean cancelable) {
        return buildCenterCardDialog(ctx, view, cancelable);
    }

    /** Replacement helper for NexFile Sort By / Options dialogs (Top Floating Popover) */
    public static Dialog createThemedSortPopover(Context ctx, View view) {
        styleLegacySheetView(ctx, view);
        return buildTopPopoverDialog(ctx, view, true);
    }

    /** Replacement helper for NexFile File Info / Details dialogs (Center Properties Card) */
    public static Dialog createThemedCenterDialog(Context ctx, View view) {
        styleLegacySheetView(ctx, view);
        return buildCenterCardDialog(ctx, view, true);
    }

    private static void styleLegacySheetView(Context ctx, View view) {
        if (view == null) return;
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        if (view.getBackground() == null) {
            view.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 22, 1));
        }
    }

    // -------------------------------------------------------------------------
    // REUSABLE THEMED CENTER CARD BUILDER
    // -------------------------------------------------------------------------

    public static CosmicDialogRef inflateCosmicDialog(Context ctx, int iconRes, String title,
                                                      @Nullable String subtitle,
                                                      @Nullable String infoCardText,
                                                      String cancelLabel) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 24, 1));
        card.setPadding(dp(ctx, 18), dp(ctx, 18), dp(ctx, 18), dp(ctx, 16));

        // Header row
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout badge = new FrameLayout(ctx);
        badge.setBackground(LiyaThemeManager.roundedCard(ctx, LiyaThemeManager.alpha(p.accent, 34), LiyaThemeManager.alpha(p.accent, 80), 14, 1));
        ImageView ivIcon = new ImageView(ctx);
        ivIcon.setImageResource(iconRes);
        ivIcon.setColorFilter(p.accent);
        ivIcon.setContentDescription(title != null ? title : "Dialog icon");
        badge.addView(ivIcon, new FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER));
        header.addView(badge, new LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 44)));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tcLp.leftMargin = dp(ctx, 12);
        titleCol.setLayoutParams(tcLp);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title != null ? title : "");
        tvTitle.setTextColor(p.textPrimary);
        tvTitle.setTextSize(17.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(tvTitle);

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextColor(p.textSecondary);
            tvSub.setTextSize(12.5f);
            titleCol.addView(tvSub);
        }
        header.addView(titleCol);
        card.addView(header);

        View div = new View(ctx);
        div.setBackgroundColor(p.stroke);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
        dLp.topMargin = dp(ctx, 14);
        dLp.bottomMargin = dp(ctx, 12);
        card.addView(div, dLp);

        if (infoCardText != null && !infoCardText.trim().isEmpty()) {
            TextView tvInfo = new TextView(ctx);
            tvInfo.setText(infoCardText);
            tvInfo.setTextColor(p.textPrimary);
            tvInfo.setTextSize(13f);
            tvInfo.setLineSpacing(dp(ctx, 3), 1f);
            tvInfo.setPadding(dp(ctx, 12), dp(ctx, 11), dp(ctx, 12), dp(ctx, 11));
            tvInfo.setBackground(LiyaThemeManager.roundedCard(ctx, p.surfaceElevated, p.stroke, 14, 1));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            iLp.bottomMargin = dp(ctx, 12);
            card.addView(tvInfo, iLp);
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.48f);
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (v.getHeight() > maxH) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp.height != maxH) {
                    lp.height = maxH;
                    v.setLayoutParams(lp);
                }
            }
        });

        // Side-by-side action bar (Cancel + Primary) — cleaner than stacked sheet bars
        LinearLayout actionRow = new LinearLayout(ctx);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(ctx, 12);

        TextView btnCancel = new TextView(ctx);
        btnCancel.setText(cancelLabel != null ? cancelLabel : "Close");
        btnCancel.setTextColor(p.textPrimary);
        btnCancel.setTextSize(14f);
        btnCancel.setTypeface(Typeface.DEFAULT_BOLD);
        btnCancel.setGravity(Gravity.CENTER);
        btnCancel.setMinimumHeight(dp(ctx, 48));
        btnCancel.setClickable(true);
        btnCancel.setFocusable(true);
        btnCancel.setBackground(makePress(ctx, p.surfaceElevated, p.stroke, 14, true, p.ripple));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(ctx, 48), 1f);
        actionRow.addView(btnCancel, cLp);

        TextView btnPrimary = new TextView(ctx);
        btnPrimary.setText("Confirm");
        btnPrimary.setTextColor(p.onAccent);
        btnPrimary.setTextSize(14f);
        btnPrimary.setTypeface(Typeface.DEFAULT_BOLD);
        btnPrimary.setGravity(Gravity.CENTER);
        btnPrimary.setMinimumHeight(dp(ctx, 48));
        btnPrimary.setClickable(true);
        btnPrimary.setFocusable(true);
        btnPrimary.setBackground(makePress(ctx, p.accent, p.accent, 14, false, p.ripple));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, dp(ctx, 48), 1f);
        pLp.leftMargin = dp(ctx, 10);
        btnPrimary.setVisibility(View.GONE);
        actionRow.addView(btnPrimary, pLp);

        card.addView(actionRow, arLp);

        CosmicDialogRef ref = new CosmicDialogRef();
        ref.dialog = buildCenterCardDialog(ctx, card, true);
        ref.body = body;
        ref.primaryBtn = btnPrimary;
        ref.cancelBtn = btnCancel;
        return ref;
    }

    public static void addStyledOptionCard(Context ctx, LinearLayout parent, int iconRes, String badgeBgHex,
                                           String title, @Nullable String subtitle, View.OnClickListener listener) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(dp(ctx, 56));
        card.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
        card.setClickable(true);
        card.setFocusable(true);
        card.setBackground(makePress(ctx, p.surfaceElevated, p.stroke, 15, true, p.ripple));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = dp(ctx, 8);
        card.setLayoutParams(cLp);

        FrameLayout badge = new FrameLayout(ctx);
        int bgCol = LiyaThemeManager.alpha(p.accent, 34);
        if (badgeBgHex != null) {
            try { bgCol = Color.parseColor(badgeBgHex); } catch (Exception ignored) {}
        }
        badge.setBackground(LiyaThemeManager.roundedCard(ctx, bgCol, p.stroke, 12, 1));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(p.isLight ? p.textPrimary : Color.WHITE);
        iv.setContentDescription(title != null ? title : "Option");
        badge.addView(iv, new FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.CENTER));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40));
        bLp.rightMargin = dp(ctx, 12);
        card.addView(badge, bLp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title != null ? title : "");
        tvTitle.setTextColor(p.textPrimary);
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvTitle);

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextColor(p.textSecondary);
            tvSub.setTextSize(12f);
            tvSub.setMaxLines(2);
            tvSub.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(tvSub);
        }
        card.addView(textCol);

        TextView chev = new TextView(ctx);
        chev.setText("›");
        chev.setTextColor(p.textMuted);
        chev.setTextSize(20f);
        card.addView(chev);

        card.setOnClickListener(listener);
        parent.addView(card);
    }

    public static EditText createStyledAuthInput(Context ctx, String hint, int inputType) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setHintTextColor(p.textMuted);
        et.setTextColor(p.textPrimary);
        et.setTextSize(14.5f);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setMinimumHeight(dp(ctx, 48));
        et.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        et.setBackground(LiyaThemeManager.roundedCard(ctx, p.surfaceElevated, p.stroke, 14, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 10);
        et.setLayoutParams(lp);
        return et;
    }

    public static void addSectionHeader(Context ctx, LinearLayout parent, String title) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextColor(p.accent);
        tv.setTextSize(11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(ctx, 4), dp(ctx, 10), 0, dp(ctx, 6));
        parent.addView(tv);
    }

    public static void addMutedEmptyHint(Context ctx, LinearLayout parent, String msg) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        TextView tv = new TextView(ctx);
        tv.setText(msg);
        tv.setTextColor(p.textMuted);
        tv.setTextSize(13f);
        tv.setPadding(dp(ctx, 4), dp(ctx, 6), 0, dp(ctx, 10));
        parent.addView(tv);
    }

    private static android.graphics.drawable.Drawable makePress(Context ctx, int fill, int stroke, int radiusDp, boolean hasStroke, int ripple) {
        GradientDrawable base = LiyaThemeManager.roundedCard(ctx, fill, stroke, radiusDp, hasStroke ? 1 : 0);
        if (Build.VERSION.SDK_INT >= 21) {
            return new RippleDrawable(ColorStateList.valueOf(ripple), base, null);
        }
        return base;
    }

    // -------------------------------------------------------------------------
    // STYLE C: TOP-FLOATING PROFILE POPOVER (Google-style drop-down card)
    // -------------------------------------------------------------------------
    public static void showAccountCardSheet(Context ctx, String fullName, String firstName,
                                            String email, boolean isSayem, boolean customEnabled,
                                            final AccountCardListener listener) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout pop = new LinearLayout(ctx);
        pop.setOrientation(LinearLayout.VERTICAL);
        pop.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 24, 1));
        pop.setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 16));

        // Top close row
        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvBadge = new TextView(ctx);
        tvBadge.setText(isSayem ? "OWNER ACCOUNT" : "LIYA ACCOUNT");
        tvBadge.setTextColor(p.accent);
        tvBadge.setTextSize(11f);
        tvBadge.setTypeface(Typeface.DEFAULT_BOLD);
        tvBadge.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(tvBadge);

        FrameLayout btnClose = new FrameLayout(ctx);
        btnClose.setClickable(true);
        btnClose.setFocusable(true);
        btnClose.setContentDescription("Close account card");
        btnClose.setBackground(makePress(ctx, p.surfaceElevated, p.stroke, 24, true, p.ripple));
        TextView xTxt = new TextView(ctx);
        xTxt.setText("✕");
        xTxt.setTextColor(p.textSecondary);
        xTxt.setTextSize(15f);
        xTxt.setGravity(Gravity.CENTER);
        btnClose.addView(xTxt, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        topRow.addView(btnClose, new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48)));
        pop.addView(topRow);

        // Profile row
        LinearLayout prof = new LinearLayout(ctx);
        prof.setOrientation(LinearLayout.HORIZONTAL);
        prof.setGravity(Gravity.CENTER_VERTICAL);
        prof.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 14));

        String safeFirst = firstName != null ? firstName.trim() : "";
        String safeFull = fullName != null ? fullName.trim() : "";
        TextView tvAv = new TextView(ctx);
        tvAv.setText(safeFirst.isEmpty() ? "U" : safeFirst.substring(0, 1).toUpperCase(Locale.ROOT));
        tvAv.setTextColor(Color.WHITE);
        tvAv.setTextSize(22f);
        tvAv.setTypeface(Typeface.DEFAULT_BOLD);
        tvAv.setGravity(Gravity.CENTER);
        GradientDrawable avBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{p.accent, p.accentSecondary});
        avBg.setShape(GradientDrawable.OVAL);
        tvAv.setBackground(avBg);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(ctx, 54), dp(ctx, 54));
        avLp.rightMargin = dp(ctx, 14);
        prof.addView(tvAv, avLp);

        LinearLayout infoCol = new LinearLayout(ctx);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvName = new TextView(ctx);
        tvName.setText(safeFull.isEmpty() ? "Friend" : safeFull);
        tvName.setTextColor(p.textPrimary);
        tvName.setTextSize(17f);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        infoCol.addView(tvName);

        TextView tvEmail = new TextView(ctx);
        tvEmail.setText(email != null ? email : "");
        tvEmail.setTextColor(p.textSecondary);
        tvEmail.setTextSize(12.5f);
        infoCol.addView(tvEmail);
        prof.addView(infoCol);
        pop.addView(prof);

        final Dialog dlg = buildTopPopoverDialog(ctx, pop, true);
        btnClose.setOnClickListener(v -> dlg.dismiss());

        // Compact Pill Action Buttons
        TextView btnApi = makeActionPill(ctx, p, customEnabled ? "My API Key (Active)" : "Use My Own API Key", p.surfaceElevated, p.textPrimary, true);
        btnApi.setOnClickListener(v -> { dlg.dismiss(); if (listener != null) listener.onOpenCustomApiKey(); });
        pop.addView(btnApi);

        LinearLayout bottomRow = new LinearLayout(ctx);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = dp(ctx, 8);

        TextView btnSwitch = makeActionPill(ctx, p, "Switch Account", p.surfaceElevated, p.textPrimary, true);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(0, dp(ctx, 48), 1f);
        btnSwitch.setOnClickListener(v -> { dlg.dismiss(); if (listener != null) listener.onSignOutOrSwitch(); });
        bottomRow.addView(btnSwitch, swLp);

        TextView btnOut = makeActionPill(ctx, p, "Sign Out", LiyaThemeManager.alpha(p.danger, 40), p.danger, false);
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(0, dp(ctx, 48), 1f);
        outLp.leftMargin = dp(ctx, 8);
        btnOut.setOnClickListener(v -> { dlg.dismiss(); if (listener != null) listener.onSignOutOrSwitch(); });
        bottomRow.addView(btnOut, outLp);

        pop.addView(bottomRow, brLp);
        dlg.show();
    }

    private static TextView makeActionPill(Context ctx, LiyaThemeManager.Palette p, String label, int bg, int fg, boolean stroke) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(fg);
        tv.setTextSize(13.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumHeight(dp(ctx, 48));
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setBackground(makePress(ctx, bg, p.stroke, 14, stroke, p.ripple));
        return tv;
    }

    // -------------------------------------------------------------------------
    // STYLE B: CENTERED GLASS CARD DIALOGS
    // -------------------------------------------------------------------------
    public static void showCustomApiKeySheet(final Context ctx, boolean currentlyUsing,
                                             String savedKey, final CustomApiKeyListener listener) {
        String safeKey = savedKey != null ? savedKey : "";
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_key_pro, "My Gemini API Key",
                "Use your personal API key anytime",
                "Status: " + (currentlyUsing && !safeKey.isEmpty() ? "Custom Key Active" : "Using App Default Key"),
                "Cancel"
        );
        final EditText etKey = createStyledAuthInput(ctx, "AIzaSy... (Paste your Gemini API Key)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        etKey.setText(safeKey);
        ref.body.addView(etKey);

        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Save Key");
        ref.primaryBtn.setOnClickListener(v -> {
            String k = etKey.getText().toString().trim();
            if (k.length() < 15) {
                Toast.makeText(ctx, "Please enter a valid Gemini API Key", Toast.LENGTH_SHORT).show();
                return;
            }
            if (listener != null) listener.onSaveKey(k);
            dialog.dismiss();
        });

        if (currentlyUsing) {
            addStyledOptionCard(ctx, ref.body, R.drawable.ic_power_pro, null,
                    "Switch to Default Key", "Use the app's default API Key", v -> {
                        if (listener != null) listener.onSwitchToDefault();
                        dialog.dismiss();
                    });
        }
        ref.cancelBtn.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    public static void showCallPermissionSheet(Context ctx, String rawNumber, String rawLabel,
                                               String ownerPhone, String ownerTelegram,
                                               final CallPermissionListener listener) {
        final String targetNumber = (rawNumber != null && !rawNumber.trim().isEmpty()) ? rawNumber.trim() : ownerPhone;
        final String displayLabel = (rawLabel != null && !rawLabel.trim().isEmpty()) ? rawLabel.trim() : targetNumber;
        final boolean isSayemTarget = (ownerPhone != null && ownerPhone.equals(targetNumber))
                || displayLabel.toLowerCase(Locale.ROOT).contains("sayem");

        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_phone_pro,
                isSayemTarget ? "Call Sayem?" : "Place Phone Call?",
                displayLabel + " • " + targetNumber,
                isSayemTarget
                        ? "Call Md Sayem Islam directly or message on Telegram (" + ownerTelegram + ")."
                        : "Confirm starting a direct phone call to " + targetNumber + ".",
                "Cancel"
        );
        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Call Now");
        ref.primaryBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (listener != null) listener.onInitiateCall(targetNumber);
        });
        if (isSayemTarget) {
            addStyledOptionCard(ctx, ref.body, R.drawable.ic_spark_pro, null,
                    "Message on Telegram (" + ownerTelegram + ")", "Open Telegram chat directly",
                    v -> { dialog.dismiss(); if (listener != null) listener.onOpenTelegram(); });
        }
        ref.cancelBtn.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    // -------------------------------------------------------------------------
    // STYLE A: FULL-SCREEN SLIDE-IN INBOX & MEMORY VAULT PAGES
    // -------------------------------------------------------------------------
    public static void showSayemInboxSheet(final Context ctx, List<InboxReportItem> reports, final InboxListener listener) {
        final LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        int count = reports != null ? reports.size() : 0;

        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(p.bg);
        final Dialog dialog = buildSlidePageDialog(ctx, page, true);

        page.addView(buildSlidePageTopBar(ctx, p, "User Inbox", count + " message(s) / request(s)", dialog));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 24));
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (reports == null || reports.isEmpty()) {
            addMutedEmptyHint(ctx, body, "No user messages left for Sayem Boss yet.");
        } else {
            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault());
            for (final InboxReportItem r : reports) {
                if (r == null) continue;
                String statusTag = r.read ? "Read" : "NEW";
                String sub = statusTag + " • " + r.senderEmail + " • " + sdf.format(new Date(r.timestamp));
                addStyledOptionCard(ctx, body, R.drawable.ic_user_pro, null,
                        r.senderName + ": " + r.message, sub, v -> {
                            dialog.dismiss();
                            showInboxDetailSheet(ctx, r, listener);
                        });
            }
        }
        dialog.show();
    }

    public static void showInboxDetailSheet(final Context ctx, final InboxReportItem r, final InboxListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_inbox_pro, r.senderName, r.senderEmail, r.message, "Close");
        final Dialog d = ref.dialog;
        if (!r.read && listener != null) listener.onMarkRead(r);

        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Copy");
        ref.primaryBtn.setOnClickListener(v -> {
            copyTextSafe(ctx, "Inbox", r.senderName + " (" + r.senderEmail + "): " + r.message);
            Toast.makeText(ctx, "Copied!", Toast.LENGTH_SHORT).show();
        });
        addStyledOptionCard(ctx, ref.body, R.drawable.ic_trash_pro, null,
                "Delete Report", "Remove from inbox", v -> {
                    d.dismiss();
                    if (listener != null) listener.onDeleteReport(r);
                    Toast.makeText(ctx, "Deleted", Toast.LENGTH_SHORT).show();
                });
        ref.cancelBtn.setOnClickListener(v -> d.dismiss());
        d.show();
    }

    public static void showMemoryVaultDialog(final Context ctx, Map<String, String> facts,
                                             Map<String, String> notes, final MemoryListener listener) {
        final LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(p.bg);
        final Dialog dialog = buildSlidePageDialog(ctx, page, true);

        int fCount = facts != null ? facts.size() : 0;
        int nCount = notes != null ? notes.size() : 0;
        page.addView(buildSlidePageTopBar(ctx, p, "Memory Vault", fCount + " facts  •  " + nCount + " notes", dialog));

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 20));
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        addSectionHeader(ctx, body, "FACTS (" + fCount + ")");
        if (facts == null || facts.isEmpty()) addMutedEmptyHint(ctx, body, "No facts saved yet.");
        else for (Map.Entry<String, String> entry : facts.entrySet()) {
            addMemoryCard(ctx, body, entry.getValue(), "facts", entry.getKey(), listener);
        }

        addSectionHeader(ctx, body, "NOTES (" + nCount + ")");
        if (notes == null || notes.isEmpty()) addMutedEmptyHint(ctx, body, "No notes saved yet.");
        else for (Map.Entry<String, String> entry : notes.entrySet()) {
            addMemoryCard(ctx, body, entry.getValue(), "notes", entry.getKey(), listener);
        }

        // Fixed bottom CTA inside full-screen page
        FrameLayout footer = new FrameLayout(ctx);
        footer.setBackgroundColor(p.surface);
        footer.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 14));
        TextView btnAdd = makeActionPill(ctx, p, "+ Add New Note", p.accent, p.onAccent, false);
        btnAdd.setOnClickListener(v -> { dialog.dismiss(); showAddNoteDialog(ctx, listener); });
        footer.addView(btnAdd, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 48)));
        page.addView(footer);
        dialog.show();
    }

    private static View buildSlidePageTopBar(Context ctx, LiyaThemeManager.Palette p, String title, String subtitle, final Dialog dialog) {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(p.surface);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 8), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));

        FrameLayout back = new FrameLayout(ctx);
        back.setClickable(true);
        back.setFocusable(true);
        back.setContentDescription("Back");
        back.setBackground(makePress(ctx, p.surfaceElevated, p.stroke, 24, true, p.ripple));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(R.drawable.ic_back_modern);
        iv.setColorFilter(p.textPrimary);
        iv.setContentDescription("Go back");
        back.addView(iv, new FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER));
        back.setOnClickListener(v -> dialog.dismiss());
        row.addView(back, new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48)));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = dp(ctx, 12);
        col.setLayoutParams(colLp);

        TextView tvT = new TextView(ctx);
        tvT.setText(title);
        tvT.setTextColor(p.textPrimary);
        tvT.setTextSize(19f);
        tvT.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(tvT);

        TextView tvS = new TextView(ctx);
        tvS.setText(subtitle);
        tvS.setTextColor(p.textSecondary);
        tvS.setTextSize(12f);
        col.addView(tvS);
        row.addView(col);
        bar.addView(row);

        View div = new View(ctx);
        div.setBackgroundColor(p.stroke);
        bar.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1)));
        return bar;
    }

    private static void addMemoryCard(final Context ctx, final LinearLayout parent, final String text,
                                      final String node, final String key, final MemoryListener listener) {
        addStyledOptionCard(ctx, parent, R.drawable.ic_trash_pro, null, text, "Tap to remove", v -> {
            final View clicked = v;
            CosmicDialogRef confirm = inflateCosmicDialog(ctx, R.drawable.ic_trash_pro, "Delete Memory?", "This memory item will be removed", text, "Cancel");
            confirm.primaryBtn.setVisibility(View.VISIBLE);
            confirm.primaryBtn.setText("Delete");
            final LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
            confirm.primaryBtn.setBackground(makePress(ctx, p.danger, p.danger, 14, false, p.ripple));
            confirm.primaryBtn.setTextColor(Color.WHITE);
            final Dialog cd = confirm.dialog;
            confirm.primaryBtn.setOnClickListener(vv -> {
                cd.dismiss();
                if (listener != null) listener.onDeleteMemory(node, key);
                parent.removeView(clicked);
            });
            confirm.cancelBtn.setOnClickListener(vv -> cd.dismiss());
            cd.show();
        });
    }

    public static void showAddNoteDialog(Context ctx, final MemoryListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_edit_pro, "Save to Memory", "Write something for Liya Baby to remember", null, "Cancel");
        final EditText et = createStyledAuthInput(ctx, "Write fact or note...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setSingleLine(false);
        et.setMaxLines(4);
        ref.body.addView(et);
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Save Note");
        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setOnClickListener(v -> {
            String val = et.getText().toString().trim();
            if (!val.isEmpty() && listener != null) {
                listener.onSaveNote(val);
                dialog.dismiss();
            }
        });
        ref.cancelBtn.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    // -------------------------------------------------------------------------
    // STYLE D: FLOATING 3-COLUMN TILE DECK (Attachment Picker above input bar)
    // -------------------------------------------------------------------------
    public static void showAttachmentPickerDialog(Context ctx, final AttachmentPickerListener listener) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout deck = new LinearLayout(ctx);
        deck.setOrientation(LinearLayout.VERTICAL);
        deck.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 24, 1));
        deck.setPadding(dp(ctx, 14), dp(ctx, 14), dp(ctx, 14), dp(ctx, 14));

        TextView label = new TextView(ctx);
        label.setText("ATTACH  •  UP TO 6 ITEMS");
        label.setTextColor(p.textMuted);
        label.setTextSize(11f);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setPadding(dp(ctx, 4), 0, dp(ctx, 4), dp(ctx, 10));
        deck.addView(label);

        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.HORIZONTAL);
        final Dialog dialog = buildFloatingDeckDialog(ctx, deck, true);

        grid.addView(buildTileButton(ctx, p, R.drawable.ic_camera_pro, "Camera", p.warning,
                v -> { dialog.dismiss(); if (listener != null) listener.onPickCamera(); }), tileLp(ctx, 0));
        grid.addView(buildTileButton(ctx, p, R.drawable.ic_gallery_pro, "Photos", p.success,
                v -> { dialog.dismiss(); if (listener != null) listener.onPickPhotos(); }), tileLp(ctx, 8));
        grid.addView(buildTileButton(ctx, p, R.drawable.ic_file_pro, "Files", p.accent,
                v -> { dialog.dismiss(); if (listener != null) listener.onPickFiles(); }), tileLp(ctx, 8));

        deck.addView(grid);
        dialog.show();
    }

    private static LinearLayout.LayoutParams tileLp(Context ctx, int leftMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(ctx, 96), 1f);
        lp.leftMargin = dp(ctx, leftMarginDp);
        return lp;
    }

    private static View buildTileButton(Context ctx, LiyaThemeManager.Palette p, int iconRes, String label, int tint, View.OnClickListener onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setContentDescription(label);
        tile.setBackground(makePress(ctx, p.surfaceElevated, p.stroke, 18, true, p.ripple));
        tile.setOnClickListener(onClick);

        FrameLayout circle = new FrameLayout(ctx);
        circle.setBackground(LiyaThemeManager.roundedCard(ctx, LiyaThemeManager.alpha(tint, 40), tint, 22, 1));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(tint);
        iv.setContentDescription(label);
        circle.addView(iv, new FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER));
        tile.addView(circle, new LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 44)));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(p.textPrimary);
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = dp(ctx, 8);
        tile.addView(tv, tLp);
        return tile;
    }

    // -------------------------------------------------------------------------
    // STYLE E: FLOATING 2-COLUMN QUICK PROMPTS CHIP DECK
    // -------------------------------------------------------------------------
    public static void showQuickPromptsDialog(Context ctx, final PromptListener listener) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout deck = new LinearLayout(ctx);
        deck.setOrientation(LinearLayout.VERTICAL);
        deck.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 24, 1));
        deck.setPadding(dp(ctx, 14), dp(ctx, 14), dp(ctx, 14), dp(ctx, 14));

        TextView header = new TextView(ctx);
        header.setText("QUICK PROMPTS");
        header.setTextColor(p.accent);
        header.setTextSize(11.5f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setPadding(dp(ctx, 4), 0, dp(ctx, 4), dp(ctx, 10));
        deck.addView(header);

        final Dialog dialog = buildFloatingDeckDialog(ctx, deck, true);
        final String[][] presets = new String[][]{
                {"Open NexFile", "Files, media & vault", "Open NexFile"},
                {"Play Music", "Next track & EQ", "Open Audio in NexFile and play the next song"},
                {"Build an App", "With Sayem Boss", "I want to build an Android app with Sayem. Please tell me the details."},
                {"Contact Sayem", "Call or Telegram", "I want to contact Sayem directly."},
                {"Fix Java / XML", "Debug & refactor", "Find and fix the issues in this Java/XML code:\n"},
                {"Translate Text", "Natural English", "Translate the following text cleanly into English:\n"}
        };

        GridLayout grid = new GridLayout(ctx);
        grid.setColumnCount(2);
        for (final String[] pr : presets) {
            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.VERTICAL);
            chip.setMinimumHeight(dp(ctx, 64));
            chip.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setBackground(makePress(ctx, p.surfaceElevated, p.stroke, 16, true, p.ripple));
            chip.setOnClickListener(v -> { dialog.dismiss(); if (listener != null) listener.onPromptSelected(pr[2]); });

            TextView tvT = new TextView(ctx);
            tvT.setText(pr[0]);
            tvT.setTextColor(p.textPrimary);
            tvT.setTextSize(13.5f);
            tvT.setTypeface(Typeface.DEFAULT_BOLD);
            chip.addView(tvT);

            TextView tvS = new TextView(ctx);
            tvS.setText(pr[1]);
            tvS.setTextColor(p.textSecondary);
            tvS.setTextSize(11.5f);
            chip.addView(tvS);

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            glp.setMargins(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
            grid.addView(chip, glp);
        }
        deck.addView(grid);
        dialog.show();
    }

    // -------------------------------------------------------------------------
    // STYLE F: CENTER TABBED STUDIO PICKER (Chat Model + Live Voice Tabs)
    // -------------------------------------------------------------------------
    public static void showCustomizeSheet(final Context ctx, final List<String> availableModels,
                                          final String activeModel, final String liveVoiceName,
                                          final ModelVoiceListener listener) {
        showTabbedModelVoiceCard(ctx, availableModels, activeModel, liveVoiceName, 0, listener);
    }

    public static void showModelPickerDialog(Context ctx, List<String> models, String activeModel, final ModelVoiceListener listener) {
        showTabbedModelVoiceCard(ctx, models, activeModel, "Aoede", 0, listener);
    }

    public static void showVoicePickerDialog(Context ctx, String liveVoiceName, final ModelVoiceListener listener) {
        showTabbedModelVoiceCard(ctx, null, "", liveVoiceName, 1, listener);
    }

    private static void showTabbedModelVoiceCard(final Context ctx, @Nullable final List<String> models,
                                                 final String activeModel, final String liveVoiceName,
                                                 int initialTab, final ModelVoiceListener listener) {
        final LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 24, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 14));

        // Segmented tab pill switcher
        LinearLayout tabs = new LinearLayout(ctx);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
        tabs.setBackground(LiyaThemeManager.roundedCard(ctx, p.bg, p.stroke, 16, 1));

        final TextView tabModel = new TextView(ctx);
        tabModel.setText("Chat Models");
        tabModel.setGravity(Gravity.CENTER);
        tabModel.setTextSize(13.5f);
        tabModel.setTypeface(Typeface.DEFAULT_BOLD);
        tabModel.setMinimumHeight(dp(ctx, 44));
        tabs.addView(tabModel, new LinearLayout.LayoutParams(0, dp(ctx, 44), 1f));

        final TextView tabVoice = new TextView(ctx);
        tabVoice.setText("Live Voices");
        tabVoice.setGravity(Gravity.CENTER);
        tabVoice.setTextSize(13.5f);
        tabVoice.setTypeface(Typeface.DEFAULT_BOLD);
        tabVoice.setMinimumHeight(dp(ctx, 44));
        tabs.addView(tabVoice, new LinearLayout.LayoutParams(0, dp(ctx, 44), 1f));
        card.addView(tabs);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(ctx, 12), 0, dp(ctx, 4));
        scroll.addView(body);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 320));
        card.addView(scroll, scLp);

        final Dialog dialog = buildCenterCardDialog(ctx, card, true);

        final Runnable[] renderTab = new Runnable[1];
        final int[] curTab = new int[]{initialTab};

        renderTab[0] = () -> {
            boolean isModel = curTab[0] == 0;
            tabModel.setBackground(isModel ? LiyaThemeManager.roundedCard(ctx, p.accent, p.accent, 12, 0) : null);
            tabModel.setTextColor(isModel ? p.onAccent : p.textSecondary);
            tabVoice.setBackground(!isModel ? LiyaThemeManager.roundedCard(ctx, p.accent, p.accent, 12, 0) : null);
            tabVoice.setTextColor(!isModel ? p.onAccent : p.textSecondary);

            body.removeAllViews();
            if (isModel) {
                if (models == null || models.isEmpty()) {
                    addMutedEmptyHint(ctx, body, "Open from Customize menu to switch Gemini models.");
                } else {
                    for (final String m : models) {
                        if (m == null || m.isEmpty()) continue;
                        boolean sel = m.equals(activeModel);
                        addStyledOptionCard(ctx, body, R.drawable.ic_spark_pro,
                                sel ? String.format("#%06X", 0xFFFFFF & LiyaThemeManager.alpha(p.success, 70)) : null,
                                m + (sel ? "  ✓" : ""), sel ? "Active model" : "Tap to select",
                                v -> { if (listener != null) listener.onModelSelected(m); dialog.dismiss(); });
                    }
                }
            } else {
                String[] voices = {"Aoede", "Despina", "Achernar", "Sulafat", "Leda", "Kore", "Zephyr", "Puck", "Orus"};
                String[] descs = {
                        "Sweet, melodic & natural", "Warm & expressive", "Soft & soothing",
                        "Warm & affectionate", "Youthful & lively", "Clear & vibrant",
                        "Bright & friendly", "Playful & upbeat", "Deep & calm"
                };
                for (int i = 0; i < voices.length; i++) {
                    final String vn = voices[i];
                    boolean sel = vn.equals(liveVoiceName);
                    addStyledOptionCard(ctx, body, R.drawable.ic_waveform, null,
                            vn + (sel ? "  ✓" : ""), descs[i],
                            v -> { if (listener != null) listener.onVoiceSelected(vn); dialog.dismiss(); });
                }
            }
        };

        tabModel.setOnClickListener(v -> { curTab[0] = 0; renderTab[0].run(); });
        tabVoice.setOnClickListener(v -> { curTab[0] = 1; renderTab[0].run(); });
        renderTab[0].run();

        TextView closeBtn = makeActionPill(ctx, p, "Done", p.surfaceElevated, p.textPrimary, true);
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 48));
        clLp.topMargin = dp(ctx, 10);
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        card.addView(closeBtn, clLp);

        dialog.show();
    }

    // -------------------------------------------------------------------------
    // STYLE G: FULL-SCREEN SETTINGS DELEGATE
    // -------------------------------------------------------------------------
    public static void showSettingsDialog(final Context ctx, String infoText, String ownerPhone, String ownerTelegram,
                                          boolean hasOverlayPerm, int cachedCount, String cachedReadableSize,
                                          final SettingsListener listener) {
        LiyaSettingsPage.show(ctx, infoText, ownerPhone, ownerTelegram, hasOverlayPerm, cachedCount, cachedReadableSize, listener);
    }

    // -------------------------------------------------------------------------
    // STYLE H: COMPACT SIDE-BY-SIDE CONTEXT MENUS
    // -------------------------------------------------------------------------
    public static void showChatOptionsDialog(final Context ctx, final String title, int msgCount, final ChatActionListener listener) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 22, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 14));

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(p.textPrimary);
        tvTitle.setTextSize(16f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(tvTitle);

        TextView tvSub = new TextView(ctx);
        tvSub.setText(msgCount + " messages");
        tvSub.setTextColor(p.textSecondary);
        tvSub.setTextSize(12f);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.bottomMargin = dp(ctx, 14);
        card.addView(tvSub, sLp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final Dialog dialog = buildCenterCardDialog(ctx, card, true);

        row.addView(buildTileButton(ctx, p, R.drawable.ic_edit_pro, "Rename", p.accent,
                v -> { dialog.dismiss(); showRenameChatDialog(ctx, title, listener); }), tileLp(ctx, 0));
        row.addView(buildTileButton(ctx, p, R.drawable.ic_trash_pro, "Delete", p.danger,
                v -> { dialog.dismiss(); confirmDeleteChat(ctx, title, listener); }), tileLp(ctx, 10));
        card.addView(row);
        dialog.show();
    }

    public static void showRenameChatDialog(Context ctx, String oldTitle, final ChatActionListener listener) {
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_edit_pro, "Rename Chat", "Enter a new title for this chat", null, "Cancel");
        final EditText et = createStyledAuthInput(ctx, "Chat title...", InputType.TYPE_CLASS_TEXT);
        et.setText(oldTitle);
        ref.body.addView(et);
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Save");
        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setOnClickListener(v -> {
            String n = et.getText().toString().trim();
            if (!n.isEmpty() && listener != null) {
                listener.onRename(n);
                dialog.dismiss();
            }
        });
        ref.cancelBtn.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    public static void confirmDeleteChat(Context ctx, String title, final ChatActionListener listener) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        CosmicDialogRef ref = inflateCosmicDialog(ctx, R.drawable.ic_trash_pro, "Delete Chat?", "This cannot be undone", "\"" + title + "\"", "Cancel");
        final Dialog dialog = ref.dialog;
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Delete");
        ref.primaryBtn.setBackground(makePress(ctx, p.danger, p.danger, 14, false, p.ripple));
        ref.primaryBtn.setTextColor(Color.WHITE);
        ref.primaryBtn.setOnClickListener(v -> {
            dialog.dismiss();
            if (listener != null) listener.onConfirmDelete();
        });
        ref.cancelBtn.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    public static void showUserMessageOptionsDialog(final Context ctx, final String msgText, final UserMsgActionListener listener) {
        LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 22, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 14));

        TextView preview = new TextView(ctx);
        preview.setText(msgText);
        preview.setTextColor(p.textSecondary);
        preview.setTextSize(12.5f);
        preview.setMaxLines(2);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        preview.setBackground(LiyaThemeManager.roundedCard(ctx, p.surfaceElevated, p.stroke, 12, 1));
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pvLp.bottomMargin = dp(ctx, 12);
        card.addView(preview, pvLp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final Dialog dialog = buildCenterCardDialog(ctx, card, true);

        row.addView(buildTileButton(ctx, p, R.drawable.ic_spark_pro, "Copy", p.accent,
                v -> {
                    dialog.dismiss();
                    copyTextSafe(ctx, "LiyaBaby", msgText);
                    Toast.makeText(ctx, "Copied!", Toast.LENGTH_SHORT).show();
                }), tileLp(ctx, 0));
        row.addView(buildTileButton(ctx, p, R.drawable.ic_edit_pro, "Edit", p.success,
                v -> {
                    dialog.dismiss();
                    if (listener != null) listener.onEditInPrompt(msgText);
                }), tileLp(ctx, 10));
        card.addView(row);
        dialog.show();
    }

    public static void showAllFilesAccessDialog(Context ctx, final Runnable onGrant) {
        CosmicDialogRef ref = inflateCosmicDialog(
                ctx, R.drawable.ic_folder_modern,
                "All Files Access Required",
                "Needed for File Manager, Media & Safe Folder",
                "Allow All Files Access on the next screen so browsing, downloads, rename, delete, and media tools work smoothly.",
                "Later"
        );
        final Dialog dlg = ref.dialog;
        ref.cancelBtn.setOnClickListener(v -> dlg.dismiss());
        ref.primaryBtn.setVisibility(View.VISIBLE);
        ref.primaryBtn.setText("Allow");
        ref.primaryBtn.setOnClickListener(v -> {
            dlg.dismiss();
            if (onGrant != null) onGrant.run();
        });
        dlg.show();
    }
}
