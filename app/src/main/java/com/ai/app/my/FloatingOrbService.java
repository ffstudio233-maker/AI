package com.ai.app.my;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.lang.ref.WeakReference;

/**
 * Updated Floating Orb Service for Liya Baby (com.ai.app.my).
 * Fixes:
 * - Android 14+ (API 34) safe startForeground() type check: passes microphone type (128)
 *   only when RECORD_AUDIO is granted, preventing SecurityException crashes.
 * - Main-looper caption update guard to prevent CalledFromWrongThreadException.
 * Sketchware Pro compatible (Java 7/8, zero lambdas).
 */
public class FloatingOrbService extends Service {

    public static final String ACTION_SHOW_OR_UPDATE = "com.ai.app.my.ACTION_ORB_SHOW_OR_UPDATE";
    public static final String ACTION_STOP = "com.ai.app.my.ACTION_ORB_STOP";
    public static final String EXTRA_CAPTION = "extra_caption";
    public static final String EXTRA_IS_LIVE = "extra_is_live";

    private static final String CHANNEL_ID = "liya_floating_orb_channel";
    private static final int NOTIF_ID = 4109;
    private static final int FG_TYPE_MICROPHONE = 128;

    private static WeakReference<FloatingOrbService> activeRef = new WeakReference<FloatingOrbService>(null);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private WindowManager windowManager;
    private WindowManager.LayoutParams layoutParams;
    private LinearLayout rootView;
    private View orbView;
    private TextView captionView;
    private boolean isViewAdded = false;
    private boolean isCurrentlyLive = false;
    private String currentCaption = "Liya Baby Ready";

    @Override
    public void onCreate() {
        super.onCreate();
        activeRef = new WeakReference<FloatingOrbService>(this);
        ensureForegroundSafe();
        initOverlayIfPermitted();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        activeRef = new WeakReference<FloatingOrbService>(this);
        ensureForegroundSafe();

        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelfSafely();
            return START_NOT_STICKY;
        }

        if (intent != null) {
            String cap = intent.getStringExtra(EXTRA_CAPTION);
            boolean live = intent.getBooleanExtra(EXTRA_IS_LIVE, isCurrentlyLive);
            if (!TextUtils.isEmpty(cap)) {
                currentCaption = cap;
            }
            isCurrentlyLive = live;
        }

        if (!isViewAdded) {
            initOverlayIfPermitted();
        }
        applyCaptionOnMainThread(currentCaption, isCurrentlyLive);
        return START_STICKY;
    }

    private void ensureForegroundSafe() {
        createNotificationChannelIfNeeded();
        Notification notif = buildForegroundNotification(currentCaption);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                boolean hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED;
                if (hasMic) {
                    startForeground(NOTIF_ID, notif, FG_TYPE_MICROPHONE);
                } else {
                    startForeground(NOTIF_ID, notif);
                }
            } else if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notif);
            } else {
                startForeground(NOTIF_ID, notif);
            }
        } catch (SecurityException se) {
            try {
                startForeground(NOTIF_ID, notif);
            } catch (Exception ignored) {}
        } catch (Exception ignored) {}
    }

    private void createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Liya Floating Assistant",
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setShowBadge(false);
            ch.setDescription("Keeps Liya Baby floating orb active above other apps.");
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildForegroundNotification(String captionText) {
        Intent openIntent = new Intent(this, SplashActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        openIntent.putExtra("hide_floating_orb", true);

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) piFlags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent contentPi = PendingIntent.getActivity(this, 101, openIntent, piFlags);

        Intent stopIntent = new Intent(this, FloatingOrbService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 102, stopIntent, piFlags);

        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        nb.setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Liya Baby Active")
                .setContentText(TextUtils.isEmpty(captionText) ? "Tap to return to chat" : captionText)
                .setOngoing(true)
                .setContentIntent(contentPi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Hide", stopPi);

        return nb.build();
    }

    private void initOverlayIfPermitted() {
        if (isViewAdded) return;
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return;

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (windowManager == null) return;

        rootView = new LinearLayout(this);
        rootView.setOrientation(LinearLayout.HORIZONTAL);
        rootView.setGravity(Gravity.CENTER_VERTICAL);
        int padH = dp(10);
        int padV = dp(7);
        rootView.setPadding(padH, padV, dp(14), padV);

        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(dp(28));
        pillBg.setColor(Color.parseColor("#E60F172A"));
        pillBg.setStroke(dp(1), Color.parseColor("#6638BDF8"));
        rootView.setBackground(pillBg);

        orbView = new View(this);
        int orbSize = dp(28);
        LinearLayout.LayoutParams orbLp = new LinearLayout.LayoutParams(orbSize, orbSize);
        orbLp.rightMargin = dp(10);
        orbView.setLayoutParams(orbLp);
        GradientDrawable orbBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#38BDF8"), Color.parseColor("#8B5CF6")}
        );
        orbBg.setShape(GradientDrawable.OVAL);
        orbView.setBackground(orbBg);

        captionView = new TextView(this);
        captionView.setTextColor(Color.WHITE);
        captionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        captionView.setMaxLines(2);
        captionView.setEllipsize(TextUtils.TruncateAt.END);
        captionView.setMaxWidth(dp(210));
        captionView.setText(currentCaption);

        rootView.addView(orbView);
        rootView.addView(captionView);

        int overlayType = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        layoutParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        layoutParams.gravity = Gravity.TOP | Gravity.START;
        layoutParams.x = dp(16);
        layoutParams.y = dp(140);

        rootView.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float touchX, touchY;
            private long downTimeMs;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (layoutParams == null || windowManager == null) return false;
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = layoutParams.x;
                        initialY = layoutParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        downTimeMs = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        layoutParams.x = initialX + Math.round(event.getRawX() - touchX);
                        layoutParams.y = initialY + Math.round(event.getRawY() - touchY);
                        try {
                            windowManager.updateViewLayout(rootView, layoutParams);
                        } catch (Exception ignored) {}
                        return true;
                    case MotionEvent.ACTION_UP:
                        float dx = Math.abs(event.getRawX() - touchX);
                        float dy = Math.abs(event.getRawY() - touchY);
                        long elapsed = System.currentTimeMillis() - downTimeMs;
                        if (dx < dp(10) && dy < dp(10) && elapsed < 350L) {
                            openMainAppFromOrb();
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(rootView, layoutParams);
            isViewAdded = true;
        } catch (Exception ignored) {}
    }

    private void openMainAppFromOrb() {
        try {
            Intent open = new Intent(this, SplashActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            open.putExtra("hide_floating_orb", true);
            startActivity(open);
        } catch (Exception ignored) {}
    }

    public static boolean updateCaptionIfRunning(final String caption, final boolean isLive) {
        final FloatingOrbService svc = activeRef.get();
        if (svc == null) return false;
        svc.currentCaption = !TextUtils.isEmpty(caption) ? caption : svc.currentCaption;
        svc.isCurrentlyLive = isLive;
        svc.applyCaptionOnMainThread(svc.currentCaption, isLive);
        return true;
    }

    public static void updateAudioLevelIfRunning(final boolean isMic, final float level) {
        final FloatingOrbService svc = activeRef.get();
        if (svc == null) return;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (svc.orbView == null) return;
                float clamped = Math.max(0f, Math.min(1f, level));
                float scale = 1.0f + (clamped * 0.28f);
                svc.orbView.setScaleX(scale);
                svc.orbView.setScaleY(scale);
                svc.orbView.setAlpha(isMic ? (0.85f + clamped * 0.15f) : 1.0f);
            }
        });
    }

    private void applyCaptionOnMainThread(final String caption, final boolean isLive) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            renderCaption(caption, isLive);
        } else {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    renderCaption(caption, isLive);
                }
            });
        }
    }

    private void renderCaption(String caption, boolean isLive) {
        if (captionView != null && !TextUtils.isEmpty(caption)) {
            captionView.setText(caption);
        }
        if (orbView != null) {
            GradientDrawable orbBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    isLive
                            ? new int[]{Color.parseColor("#22D3EE"), Color.parseColor("#3B82F6")}
                            : new int[]{Color.parseColor("#A78BFA"), Color.parseColor("#6366F1")}
            );
            orbBg.setShape(GradientDrawable.OVAL);
            orbView.setBackground(orbBg);
        }
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildForegroundNotification(caption));
            }
        } catch (Exception ignored) {}
    }

    private int dp(int val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }

    private void stopSelfSafely() {
        removeOverlayView();
        try {
            stopForeground(true);
        } catch (Exception ignored) {}
        stopSelf();
    }

    private void removeOverlayView() {
        if (isViewAdded && windowManager != null && rootView != null) {
            try {
                windowManager.removeView(rootView);
            } catch (Exception ignored) {}
            isViewAdded = false;
        }
    }

    @Override
    public void onDestroy() {
        removeOverlayView();
        activeRef = new WeakReference<FloatingOrbService>(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
