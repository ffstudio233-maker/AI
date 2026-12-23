package com.ai.app.my;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.util.Locale;

public class LiyaSettingsPage {

    public static void show(final Context ctx, String infoText, String ownerPhone, String ownerTelegram,
                            boolean hasOverlayPerm, int cachedCount, String cachedReadableSize,
                            final LiyaDialogsHelper.SettingsListener listener) {
        final LiyaThemeManager.Palette p = LiyaThemeManager.getPalette(ctx);
        final String savedPref = LiyaThemeManager.getModeId(ctx);
        final String resolvedLabel = LiyaThemeManager.getActiveModeDisplayLabel(ctx);
        final boolean phoneDark = LiyaThemeManager.isPhoneInDarkMode(ctx);

        String userName = "Liya User";
        String userEmail = "";
        String modelName = "";
        String voiceName = "";
        String parsedRole = "";
        if (infoText != null) {
            String[] lines = infoText.split("\\n");
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (line.startsWith("Name:")) {
                    String n = line.substring(5).trim();
                    if (!n.isEmpty()) userName = n;
                } else if (line.startsWith("Account:")) {
                    userEmail = line.substring(8).trim();
                } else if (line.startsWith("Role:")) {
                    parsedRole = line.substring(5).trim();
                } else if (line.startsWith("Model:")) {
                    String rest = line.substring(6).trim();
                    int dotIdx = rest.indexOf("•");
                    if (dotIdx >= 0) {
                        modelName = rest.substring(0, dotIdx).trim();
                        String right = rest.substring(dotIdx + 1).trim();
                        voiceName = right.startsWith("Voice:") ? right.substring(6).trim() : right;
                    } else {
                        modelName = rest;
                    }
                }
            }
        }
        String initial = userName.isEmpty() ? "U" : userName.substring(0, 1).toUpperCase(Locale.ROOT);
        String normalizedEmail = userEmail.trim().toLowerCase(Locale.ROOT);
        boolean isOwner = !parsedRole.isEmpty()
                ? "OWNER".equalsIgnoreCase(parsedRole)
                : "tsayem439@gmail.com".equals(normalizedEmail);

        LinearLayout page = new LinearLayout(ctx);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(p.bg);
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final Dialog dialog = LiyaDialogsHelper.buildSlidePageDialog(ctx, page, true);

        // Sticky Top App Bar with 48dp back button
        LinearLayout topBar = new LinearLayout(ctx);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(p.surface);
        topBar.setPadding(dp(ctx, 8), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));

        FrameLayout btnBack = new FrameLayout(ctx);
        btnBack.setContentDescription("Back");
        btnBack.setClickable(true);
        btnBack.setFocusable(true);
        btnBack.setBackground(makePress(ctx, p.surfaceElevated, p.stroke, 24, true, p.ripple));
        ImageView ivBack = new ImageView(ctx);
        ivBack.setImageResource(R.drawable.ic_back_modern);
        ivBack.setColorFilter(p.textPrimary);
        ivBack.setContentDescription("Close settings");
        btnBack.addView(ivBack, new FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER));
        btnBack.setOnClickListener(v -> dialog.dismiss());
        topBar.addView(btnBack, new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48)));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tColLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tColLp.leftMargin = dp(ctx, 12);
        titleCol.setLayoutParams(tColLp);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText("Settings");
        tvTitle.setTextColor(p.textPrimary);
        tvTitle.setTextSize(20f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(ctx);
        tvSub.setText("Liya Baby  •  " + resolvedLabel);
        tvSub.setTextColor(p.textSecondary);
        tvSub.setTextSize(12f);
        titleCol.addView(tvSub);
        topBar.addView(titleCol);
        page.addView(topBar);

        View topDivider = new View(ctx);
        topDivider.setBackgroundColor(p.stroke);
        page.addView(topDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1)));

        // Scrollable Full-Page Content
        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 28));
        scroll.addView(content);

        // 1. PROFILE HERO CARD
        LinearLayout hero = new LinearLayout(ctx);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(makePress(ctx, p.surface, p.stroke, 20, true, p.ripple));
        hero.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 14));
        hero.setOnClickListener(v -> {
            dialog.dismiss();
            if (listener != null) listener.onOpenAccountCard();
        });

        LinearLayout heroTop = new LinearLayout(ctx);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);

        TextView avatar = new TextView(ctx);
        avatar.setText(initial);
        avatar.setTextColor(Color.WHITE);
        avatar.setTextSize(20f);
        avatar.setTypeface(Typeface.DEFAULT_BOLD);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable avatarBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{p.accent, p.accentSecondary});
        avatarBg.setShape(GradientDrawable.OVAL);
        avatar.setBackground(avatarBg);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48));
        avLp.rightMargin = dp(ctx, 12);
        heroTop.addView(avatar, avLp);

        LinearLayout nameCol = new LinearLayout(ctx);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout nameRow = new LinearLayout(ctx);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvName = new TextView(ctx);
        tvName.setText(userName);
        tvName.setTextColor(p.textPrimary);
        tvName.setTextSize(16f);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setSingleLine(true);
        tvName.setEllipsize(TextUtils.TruncateAt.END);
        nameRow.addView(tvName);

        if (isOwner) {
            TextView ownerTag = new TextView(ctx);
            ownerTag.setText("OWNER");
            ownerTag.setTextColor(p.accent);
            ownerTag.setTextSize(11f);
            ownerTag.setTypeface(Typeface.DEFAULT_BOLD);
            ownerTag.setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2));
            ownerTag.setBackground(LiyaThemeManager.roundedCard(ctx, LiyaThemeManager.alpha(p.accent, 36), p.accent, 6, 1));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.leftMargin = dp(ctx, 8);
            nameRow.addView(ownerTag, tLp);
        }
        nameCol.addView(nameRow);

        if (!userEmail.isEmpty()) {
            TextView tvEmail = new TextView(ctx);
            tvEmail.setText(userEmail);
            tvEmail.setTextColor(p.textSecondary);
            tvEmail.setTextSize(12.5f);
            tvEmail.setSingleLine(true);
            tvEmail.setEllipsize(TextUtils.TruncateAt.END);
            nameCol.addView(tvEmail);
        }
        heroTop.addView(nameCol);

        TextView heroChev = new TextView(ctx);
        heroChev.setText("›");
        heroChev.setTextColor(p.textMuted);
        heroChev.setTextSize(22f);
        heroTop.addView(heroChev);
        hero.addView(heroTop);

        if (!modelName.isEmpty() || !voiceName.isEmpty()) {
            View heroDiv = new View(ctx);
            heroDiv.setBackgroundColor(p.stroke);
            LinearLayout.LayoutParams hdLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
            hdLp.topMargin = dp(ctx, 12);
            hdLp.bottomMargin = dp(ctx, 10);
            hero.addView(heroDiv, hdLp);

            LinearLayout chipsRow = new LinearLayout(ctx);
            chipsRow.setOrientation(LinearLayout.HORIZONTAL);
            if (!modelName.isEmpty()) {
                chipsRow.addView(buildMetaChip(ctx, p, "MODEL", modelName, p.accent));
            }
            if (!voiceName.isEmpty()) {
                chipsRow.addView(new View(ctx), new LinearLayout.LayoutParams(dp(ctx, 8), 1));
                chipsRow.addView(buildMetaChip(ctx, p, "VOICE", voiceName, p.accentSecondary));
            }
            hero.addView(chipsRow);
        }
        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        heroLp.bottomMargin = dp(ctx, 18);
        content.addView(hero, heroLp);

        // 2. THEME SECTION: NIGHT MODE / DARK MODE / AUTO SYNC WITH PHONE
        addSectionHeader(ctx, p, content, "DISPLAY MODE  •  AUTO PHONE SYNC");
        LinearLayout themeCard = new LinearLayout(ctx);
        themeCard.setOrientation(LinearLayout.VERTICAL);
        themeCard.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 18, 1));
        themeCard.setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12));

        LinearLayout segRow = new LinearLayout(ctx);
        segRow.setOrientation(LinearLayout.HORIZONTAL);
        segRow.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
        segRow.setBackground(LiyaThemeManager.roundedCard(ctx, p.bg, p.stroke, 14, 1));

        String[][] opts = new String[][]{
                {LiyaThemeManager.MODE_AUTO, "Auto Sync"},
                {LiyaThemeManager.MODE_NIGHT, "Night"},
                {LiyaThemeManager.MODE_DARK, "Dark"}
        };
        for (final String[] opt : opts) {
            final boolean active = opt[0].equals(savedPref);
            TextView tab = new TextView(ctx);
            tab.setText(opt[1] + (active ? " ✓" : ""));
            tab.setTextColor(active ? p.onAccent : p.textSecondary);
            tab.setTextSize(13f);
            tab.setTypeface(Typeface.DEFAULT_BOLD);
            tab.setGravity(Gravity.CENTER);
            tab.setMinimumHeight(dp(ctx, 48));
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setContentDescription(opt[1] + " mode");
            if (active) {
                tab.setBackground(LiyaThemeManager.roundedCard(ctx, p.accent, p.accent, 11, 0));
            }
            tab.setOnClickListener(v -> {
                LiyaThemeManager.setModeId(ctx, opt[0]);
                dialog.dismiss();
                if (ctx instanceof Activity) {
                    LiyaThemeManager.applyToActivity((Activity) ctx);
                    LiyaEdgeToEdgeHelper.apply((Activity) ctx, true);
                }
                Toast.makeText(ctx, LiyaThemeManager.getActiveModeDisplayLabel(ctx), Toast.LENGTH_SHORT).show();
                show(ctx, infoText, ownerPhone, ownerTelegram, hasOverlayPerm, cachedCount, cachedReadableSize, listener);
            });
            segRow.addView(tab, new LinearLayout.LayoutParams(0, dp(ctx, 48), 1f));
        }
        themeCard.addView(segRow);

        TextView syncHint = new TextView(ctx);
        syncHint.setText(LiyaThemeManager.MODE_AUTO.equals(savedPref)
                ? ("Phone Sync active • Phone is in " + (phoneDark ? "Dark Mode → AMOLED Dark" : "Standard Mode → Cosmic Night"))
                : ("Manual override • Active: " + resolvedLabel));
        syncHint.setTextColor(p.textSecondary);
        syncHint.setTextSize(12f);
        syncHint.setPadding(dp(ctx, 4), dp(ctx, 10), dp(ctx, 4), dp(ctx, 2));
        themeCard.addView(syncHint);

        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tcLp.bottomMargin = dp(ctx, 18);
        content.addView(themeCard, tcLp);

        // 3. SYSTEM CONTROL
        boolean accEnabled = false;
        boolean notifEnabled = false;
        try { accEnabled = LiyaAccessibilityService.isServiceEnabled(ctx); } catch (Exception ignored) {}
        try { notifEnabled = LiyaNotificationListenerService.isServiceEnabled(ctx); } catch (Exception ignored) {}

        addSectionHeader(ctx, p, content, "PHONE & LIVE CONTROL");
        LinearLayout grpControl = createGroup(ctx, p);
        addGroupRow(ctx, p, grpControl, R.drawable.ic_sliders, p.accent,
                "Accessibility Full Control",
                accEnabled ? "Screen tap, scroll & auto-send active" : "Tap to enable full hands-free control",
                accEnabled ? "ON" : "OFF", accEnabled, true,
                v -> {
                    dialog.dismiss();
                    LiyaAccessibilityService.openAccessibilitySettings(ctx);
                });
        addGroupRow(ctx, p, grpControl, R.drawable.ic_inbox_pro, p.accentSecondary,
                "Notification Reader & Reply",
                notifEnabled ? "Reading & direct reply enabled" : "Tap to enable Notification Access",
                notifEnabled ? "ON" : "OFF", notifEnabled, true,
                v -> {
                    dialog.dismiss();
                    LiyaNotificationListenerService.openNotificationListenerSettings(ctx);
                });
        addGroupRow(ctx, p, grpControl, R.drawable.ic_orb_pro, p.success,
                "Live Background Orb",
                hasOverlayPerm ? "Floats over apps during Live mode" : "Tap to enable Draw Over Apps",
                hasOverlayPerm ? "ON" : "OFF", hasOverlayPerm, false,
                v -> {
                    dialog.dismiss();
                    if (listener != null) listener.onFloatingOrbClick();
                });
        content.addView(grpControl);

        // 4. WORKSPACE & COMPANION MEMORY
        boolean nexInstalled = NexFileCommandBus.isExternalNexFileInstalled(ctx);
        addSectionHeader(ctx, p, content, "COMPANION & TOOLS");
        LinearLayout grpTools = createGroup(ctx, p);
        addGroupRow(ctx, p, grpTools, R.drawable.ic_folder_modern, p.accent,
                "NexFile App (Separate)",
                nexInstalled
                        ? "Installed • Tap to open standalone NexFile"
                        : "Separate app • Liya remembers all NexFile screens & controls",
                nexInstalled ? "READY" : "GUIDE", nexInstalled, true,
                v -> { dialog.dismiss(); if (listener != null) listener.onOpenNexFileHub(); });
        addGroupRow(ctx, p, grpTools, R.drawable.ic_safe_folder, p.accentSecondary,
                "App Permissions",
                "Storage, mic, SMS, contacts & calls",
                null, false, true,
                v -> { dialog.dismiss(); if (listener != null) listener.onRequestPermissions(); });
        addGroupRow(ctx, p, grpTools, R.drawable.ic_key_pro, p.success,
                "My Gemini API Key",
                "Use or update your personal API key",
                null, false, false,
                v -> { dialog.dismiss(); if (listener != null) listener.onOpenCustomApiKey(); });
        content.addView(grpTools);

        // 5. ACCOUNT & STORAGE
        addSectionHeader(ctx, p, content, "ACCOUNT & STORAGE");
        LinearLayout grpAccount = createGroup(ctx, p);
        addGroupRow(ctx, p, grpAccount, R.drawable.ic_user_pro, p.accent,
                "Account & Switch Email",
                "Manage signed-in profile & sign out",
                null, false, true,
                v -> { dialog.dismiss(); if (listener != null) listener.onOpenAccountCard(); });
        addGroupRow(ctx, p, grpAccount, R.drawable.ic_trash_pro, p.danger,
                "Local Image Cache",
                cachedCount + " cached file(s) • Tap to clear",
                cachedReadableSize, false, true,
                v -> { dialog.dismiss(); if (listener != null) listener.onClearLocalCache(); });
        addGroupRow(ctx, p, grpAccount, R.drawable.ic_phone_pro, p.accent,
                "Contact Developer",
                ownerPhone + " • " + ownerTelegram,
                null, false, false,
                v -> { dialog.dismiss(); if (listener != null) listener.onContactSayem(); });
        content.addView(grpAccount);

        TextView footer = new TextView(ctx);
        footer.setText("Liya Baby  •  " + resolvedLabel + "  •  com.ai.app.my");
        footer.setTextColor(p.textMuted);
        footer.setTextSize(11.5f);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = dp(ctx, 12);
        content.addView(footer, fLp);

        dialog.show();
    }

    private static View buildMetaChip(Context ctx, LiyaThemeManager.Palette p, String label, String value, int accent) {
        LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(ctx, 10), dp(ctx, 5), dp(ctx, 10), dp(ctx, 5));
        chip.setBackground(LiyaThemeManager.roundedCard(ctx, p.surfaceElevated, p.stroke, 9, 1));

        TextView tvL = new TextView(ctx);
        tvL.setText(label + " ");
        tvL.setTextColor(accent);
        tvL.setTextSize(11f);
        tvL.setTypeface(Typeface.DEFAULT_BOLD);
        chip.addView(tvL);

        TextView tvV = new TextView(ctx);
        tvV.setText(value);
        tvV.setTextColor(p.textPrimary);
        tvV.setTextSize(11.5f);
        tvV.setSingleLine(true);
        tvV.setEllipsize(TextUtils.TruncateAt.END);
        chip.addView(tvV);
        return chip;
    }

    private static void addSectionHeader(Context ctx, LiyaThemeManager.Palette p, LinearLayout parent, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.textMuted);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 21) tv.setLetterSpacing(0.06f);
        tv.setPadding(dp(ctx, 6), dp(ctx, 2), dp(ctx, 6), dp(ctx, 8));
        parent.addView(tv);
    }

    private static LinearLayout createGroup(Context ctx, LiyaThemeManager.Palette p) {
        LinearLayout group = new LinearLayout(ctx);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(LiyaThemeManager.roundedCard(ctx, p.surface, p.stroke, 18, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 16);
        group.setLayoutParams(lp);
        return group;
    }

    private static void addGroupRow(Context ctx, LiyaThemeManager.Palette p, LinearLayout group,
                                    int iconRes, int iconTint,
                                    String title, String subtitle,
                                    @Nullable String trailingBadge, boolean badgePositive,
                                    boolean showDivider, View.OnClickListener clickListener) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 56));
        row.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12));
        row.setClickable(true);
        row.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 21) {
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(p.ripple), null, null));
        }
        row.setOnClickListener(clickListener);

        FrameLayout iconBox = new FrameLayout(ctx);
        iconBox.setBackground(LiyaThemeManager.roundedCard(ctx, LiyaThemeManager.alpha(iconTint, 34), LiyaThemeManager.alpha(iconTint, 70), 12, 1));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(iconTint);
        iv.setContentDescription(title);
        iconBox.addView(iv, new FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.CENTER));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38));
        ibLp.rightMargin = dp(ctx, 12);
        row.addView(iconBox, ibLp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(p.textPrimary);
        tvTitle.setTextSize(14.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvTitle);

        TextView tvSub = new TextView(ctx);
        tvSub.setText(subtitle);
        tvSub.setTextColor(p.textSecondary);
        tvSub.setTextSize(12f);
        tvSub.setMaxLines(2);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvSub);
        row.addView(textCol);

        if (trailingBadge != null && !trailingBadge.isEmpty()) {
            TextView badge = new TextView(ctx);
            badge.setText(trailingBadge);
            badge.setTextSize(11f);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            boolean isStatusPill = "ON".equals(trailingBadge) || "OFF".equals(trailingBadge)
                    || "READY".equals(trailingBadge) || "GUIDE".equals(trailingBadge);
            if (isStatusPill) {
                int bc = badgePositive ? p.success : p.warning;
                badge.setTextColor(bc);
                badge.setBackground(LiyaThemeManager.roundedCard(ctx, LiyaThemeManager.alpha(bc, 36), bc, 8, 1));
                badge.setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3));
            } else {
                badge.setTextColor(p.textSecondary);
                badge.setPadding(dp(ctx, 4), 0, dp(ctx, 4), 0);
            }
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.leftMargin = dp(ctx, 6);
            row.addView(badge, bLp);
        }

        TextView chev = new TextView(ctx);
        chev.setText("›");
        chev.setTextColor(p.textMuted);
        chev.setTextSize(20f);
        chev.setPadding(dp(ctx, 6), 0, dp(ctx, 2), 0);
        row.addView(chev);
        group.addView(row);

        if (showDivider) {
            View div = new View(ctx);
            div.setBackgroundColor(p.stroke);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
            dLp.leftMargin = dp(ctx, 64);
            group.addView(div, dLp);
        }
    }

    private static android.graphics.drawable.Drawable makePress(Context ctx, int fill, int stroke, int radiusDp, boolean hasStroke, int ripple) {
        GradientDrawable base = LiyaThemeManager.roundedCard(ctx, fill, stroke, radiusDp, hasStroke ? 1 : 0);
        if (Build.VERSION.SDK_INT >= 21) {
            return new RippleDrawable(ColorStateList.valueOf(ripple), base, null);
        }
        return base;
    }

    private static int dp(Context ctx, int val) {
        return LiyaDialogsHelper.dp(ctx, val);
    }
}
