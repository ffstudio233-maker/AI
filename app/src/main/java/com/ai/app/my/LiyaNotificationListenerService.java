package com.ai.app.my;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Updated Notification Listener Service for Liya Baby (com.ai.app.my).
 * Adds:
 * - SharedPreferences persistence across service restarts / phone reboots
 * - RemoteInput Direct Reply support for WhatsApp, Messenger, SMS, Telegram, etc.
 * Sketchware Pro compatible (Java 7/8, zero lambdas).
 */
public class LiyaNotificationListenerService extends NotificationListenerService {

    public static class NotifRecord {
        public String key;
        public String packageName;
        public String appName;
        public String title;
        public String text;
        public long postTime;
        public boolean ongoing;
    }

    private static final String PREFS_NAME = "liya_notif_history_prefs";
    private static final String KEY_HISTORY_JSON = "recent_history_json";
    private static final int MAX_HISTORY = 60;

    private static WeakReference<LiyaNotificationListenerService> activeRef = new WeakReference<LiyaNotificationListenerService>(null);
    private static final List<NotifRecord> recentHistory = Collections.synchronizedList(new LinkedList<NotifRecord>());
    private static final Map<String, Notification.Action> replyActionMap = Collections.synchronizedMap(new LinkedHashMap<String, Notification.Action>());
    private static volatile boolean historyLoadedFromDisk = false;

    @Override
    public void onCreate() {
        super.onCreate();
        ensureHistoryLoaded(this);
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        activeRef = new WeakReference<LiyaNotificationListenerService>(this);
        ensureHistoryLoaded(this);
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    recordNotification(sbn);
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        activeRef = new WeakReference<LiyaNotificationListenerService>(null);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        super.onNotificationPosted(sbn);
        recordNotification(sbn);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        super.onNotificationRemoved(sbn);
        if (sbn != null && sbn.getKey() != null) {
            replyActionMap.remove(sbn.getKey());
        }
    }

    @Override
    public void onDestroy() {
        persistHistoryToDisk(this);
        activeRef = new WeakReference<LiyaNotificationListenerService>(null);
        super.onDestroy();
    }

    private void recordNotification(StatusBarNotification sbn) {
        if (sbn == null) return;
        NotifRecord rec = extractRecord(this, sbn);
        if (rec == null) return;
        if (TextUtils.isEmpty(rec.title) && TextUtils.isEmpty(rec.text)) return;

        Notification.Action replyAction = findReplyAction(sbn.getNotification());
        if (replyAction != null && rec.key != null) {
            replyActionMap.put(rec.key, replyAction);
        }

        insertIntoHistory(rec);
        persistHistoryToDisk(this);
    }

    private static Notification.Action findReplyAction(Notification n) {
        if (n == null || Build.VERSION.SDK_INT < 20 || n.actions == null) return null;
        for (Notification.Action act : n.actions) {
            if (act == null || act.actionIntent == null) continue;
            RemoteInput[] inputs = act.getRemoteInputs();
            if (inputs != null && inputs.length > 0) {
                return act;
            }
        }
        return null;
    }

    private static void insertIntoHistory(NotifRecord rec) {
        if (rec == null) return;
        synchronized (recentHistory) {
            for (int i = recentHistory.size() - 1; i >= 0; i--) {
                NotifRecord old = recentHistory.get(i);
                if (old.key != null && old.key.equals(rec.key)) {
                    recentHistory.remove(i);
                }
            }
            recentHistory.add(0, rec);
            while (recentHistory.size() > MAX_HISTORY) {
                recentHistory.remove(recentHistory.size() - 1);
            }
        }
    }

    private static void ensureHistoryLoaded(Context ctx) {
        if (historyLoadedFromDisk || ctx == null) return;
        historyLoadedFromDisk = true;
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_HISTORY_JSON, "[]");
            JSONArray arr = new JSONArray(raw);
            synchronized (recentHistory) {
                recentHistory.clear();
                for (int i = 0; i < arr.length() && i < MAX_HISTORY; i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    NotifRecord r = new NotifRecord();
                    r.key = o.optString("key", "");
                    r.packageName = o.optString("package", "");
                    r.appName = o.optString("app", r.packageName);
                    r.title = o.optString("title", "");
                    r.text = o.optString("text", "");
                    r.postTime = o.optLong("time", 0L);
                    r.ongoing = o.optBoolean("ongoing", false);
                    recentHistory.add(r);
                }
            }
        } catch (Exception ignored) {}
    }

    private static void persistHistoryToDisk(Context ctx) {
        if (ctx == null) return;
        try {
            JSONArray arr = new JSONArray();
            synchronized (recentHistory) {
                for (int i = 0; i < recentHistory.size() && i < MAX_HISTORY; i++) {
                    NotifRecord r = recentHistory.get(i);
                    if (r == null) continue;
                    JSONObject o = new JSONObject();
                    o.put("key", r.key != null ? r.key : "");
                    o.put("package", r.packageName != null ? r.packageName : "");
                    o.put("app", r.appName != null ? r.appName : "");
                    o.put("title", r.title != null ? r.title : "");
                    o.put("text", r.text != null ? r.text : "");
                    o.put("time", r.postTime);
                    o.put("ongoing", r.ongoing);
                    arr.put(o);
                }
            }
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private static NotifRecord extractRecord(Context ctx, StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return null;
        Notification n = sbn.getNotification();
        Bundle extras = n.extras;
        String title = "";
        String text = "";
        if (extras != null) {
            CharSequence t = extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence b = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            CharSequence tx = extras.getCharSequence(Notification.EXTRA_TEXT);
            CharSequence sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT);
            CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);

            if (t != null) title = t.toString().trim();
            if (b != null && b.length() > 0) text = b.toString().trim();
            else if (tx != null && tx.length() > 0) text = tx.toString().trim();
            else if (lines != null && lines.length > 0) {
                StringBuilder sb = new StringBuilder();
                for (CharSequence line : lines) {
                    if (line != null && line.length() > 0) {
                        if (sb.length() > 0) sb.append(" | ");
                        sb.append(line.toString().trim());
                    }
                }
                text = sb.toString();
            } else if (sub != null && sub.length() > 0) {
                text = sub.toString().trim();
            }
        }

        String pkg = sbn.getPackageName() != null ? sbn.getPackageName() : "";
        String appName = pkg;
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            if (label != null && label.length() > 0) appName = label.toString();
        } catch (Exception ignored) {}

        NotifRecord rec = new NotifRecord();
        rec.key = sbn.getKey();
        rec.packageName = pkg;
        rec.appName = appName;
        rec.title = title;
        rec.text = text;
        rec.postTime = sbn.getPostTime();
        rec.ongoing = sbn.isOngoing();
        return rec;
    }

    public static boolean isServiceEnabled(Context ctx) {
        if (ctx == null) return false;
        if (activeRef.get() != null) return true;
        try {
            String pkg = ctx.getPackageName();
            String flat = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
            if (TextUtils.isEmpty(flat)) return false;
            String expected = new ComponentName(pkg, LiyaNotificationListenerService.class.getName()).flattenToString();
            for (String item : flat.split(":")) {
                if (expected.equalsIgnoreCase(item.trim()) || item.trim().contains(pkg)) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static void openNotificationListenerSettings(Context ctx) {
        if (ctx == null) return;
        try {
            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Exception ignored) {}
    }

    public static String getNotificationsSummaryJson(Context ctx, String appFilter, int limit) {
        JSONObject root = new JSONObject();
        JSONArray arr = new JSONArray();
        try {
            if (!isServiceEnabled(ctx)) {
                root.put("status", "permission_required");
                root.put("message", "Notification Access চালু নেই। Settings থেকে Liya Baby চালু করুন।");
                root.put("notifications", arr);
                return root.toString();
            }

            ensureHistoryLoaded(ctx);

            Map<String, NotifRecord> merged = new LinkedHashMap<String, NotifRecord>();
            LiyaNotificationListenerService svc = activeRef.get();
            if (svc != null) {
                try {
                    StatusBarNotification[] active = svc.getActiveNotifications();
                    if (active != null) {
                        for (StatusBarNotification sbn : active) {
                            NotifRecord rec = extractRecord(ctx, sbn);
                            if (rec != null && (!TextUtils.isEmpty(rec.title) || !TextUtils.isEmpty(rec.text))) {
                                merged.put(rec.key != null ? rec.key : (rec.packageName + rec.postTime), rec);
                                Notification.Action ra = findReplyAction(sbn.getNotification());
                                if (ra != null && rec.key != null) {
                                    replyActionMap.put(rec.key, ra);
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }

            synchronized (recentHistory) {
                for (NotifRecord r : recentHistory) {
                    if (r != null && r.key != null && !merged.containsKey(r.key)) {
                        merged.put(r.key, r);
                    }
                }
            }

            List<NotifRecord> list = new ArrayList<NotifRecord>(merged.values());
            Collections.sort(list, new Comparator<NotifRecord>() {
                @Override
                public int compare(NotifRecord a, NotifRecord b) {
                    return Long.compare(b.postTime, a.postTime);
                }
            });

            String filter = appFilter != null ? appFilter.trim().toLowerCase(Locale.ROOT) : "";
            int max = limit > 0 ? Math.min(limit, 30) : 12;
            SimpleDateFormat sdf = new SimpleDateFormat("hh:mm a", Locale.US);

            for (NotifRecord r : list) {
                if (arr.length() >= max) break;
                if (r.ongoing && filter.isEmpty()) continue;
                if (!filter.isEmpty()) {
                    String hay = (r.appName + " " + r.packageName + " " + r.title + " " + r.text).toLowerCase(Locale.ROOT);
                    if (!hay.contains(filter)) continue;
                }
                JSONObject o = new JSONObject();
                o.put("app", r.appName);
                o.put("package", r.packageName);
                o.put("title", r.title);
                o.put("text", r.text);
                o.put("time", r.postTime > 0 ? sdf.format(new Date(r.postTime)) : "");
                o.put("can_reply", r.key != null && replyActionMap.containsKey(r.key));
                arr.put(o);
            }

            root.put("status", "ok");
            root.put("count", arr.length());
            root.put("notifications", arr);
        } catch (Exception e) {
            try { root.put("error", e.getMessage()); } catch (Exception ignored) {}
        }
        return root.toString();
    }

    /**
     * Direct reply to the latest matching notification (WhatsApp, Messenger, SMS, Telegram, etc.)
     * using RemoteInput without opening the target app.
     */
    public static String replyToNotification(Context ctx, String appOrSenderQuery, String replyText) {
        if (ctx == null) return "Context নেই।";
        if (!isServiceEnabled(ctx)) {
            openNotificationListenerSettings(ctx);
            return "Notification Access চালু নেই—সেটিংস খুলে দিয়েছি।";
        }
        if (TextUtils.isEmpty(replyText)) {
            return "কী রিপ্লাই পাঠাব তা বলেননি।";
        }
        if (Build.VERSION.SDK_INT < 20) {
            return "এই Android ভার্সনে Direct Reply সাপোর্ট করে না।";
        }

        ensureHistoryLoaded(ctx);
        String q = appOrSenderQuery != null ? appOrSenderQuery.trim().toLowerCase(Locale.ROOT) : "";

        NotifRecord match = null;
        Notification.Action action = null;

        LiyaNotificationListenerService svc = activeRef.get();
        if (svc != null) {
            try {
                StatusBarNotification[] active = svc.getActiveNotifications();
                if (active != null) {
                    for (StatusBarNotification sbn : active) {
                        NotifRecord r = extractRecord(ctx, sbn);
                        Notification.Action ra = findReplyAction(sbn.getNotification());
                        if (r == null || ra == null) continue;
                        if (matchesQuery(r, q)) {
                            if (match == null || r.postTime > match.postTime) {
                                match = r;
                                action = ra;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        if (action == null) {
            synchronized (recentHistory) {
                for (NotifRecord r : recentHistory) {
                    if (r == null || r.key == null) continue;
                    Notification.Action ra = replyActionMap.get(r.key);
                    if (ra != null && matchesQuery(r, q)) {
                        match = r;
                        action = ra;
                        break;
                    }
                }
            }
        }

        if (action == null || match == null) {
            return "রিপ্লাই দেওয়ার মতো সাম্প্রতিক নোটিফিকেশন পাওয়া যায়নি" + (q.isEmpty() ? "।" : (" (" + appOrSenderQuery + ")।"));
        }

        try {
            RemoteInput[] remoteInputs = action.getRemoteInputs();
            if (remoteInputs == null || remoteInputs.length == 0) {
                return "এই নোটিফিকেশনে ডাইরেক্ট রিপ্লাই সাপোর্ট নেই।";
            }
            Intent fillIntent = new Intent();
            Bundle bundle = new Bundle();
            for (RemoteInput ri : remoteInputs) {
                bundle.putCharSequence(ri.getResultKey(), replyText);
            }
            RemoteInput.addResultsToIntent(remoteInputs, fillIntent, bundle);
            action.actionIntent.send(ctx, 0, fillIntent);
            return match.appName + "-এ '" + match.title + "'-কে রিপ্লাই পাঠানো হয়েছে: " + replyText;
        } catch (PendingIntent.CanceledException e) {
            return "রিপ্লাই পাঠানো যায়নি (নোটিফিকেশনটি আর অ্যাক্টিভ নেই)।";
        } catch (Exception e) {
            return "রিপ্লাই error: " + e.getMessage();
        }
    }

    private static boolean matchesQuery(NotifRecord r, String q) {
        if (TextUtils.isEmpty(q)) return true;
        String hay = (r.appName + " " + r.packageName + " " + r.title + " " + r.text).toLowerCase(Locale.ROOT);
        return hay.contains(q);
    }
}
