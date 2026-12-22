package com.ai.app.my;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Upgraded Full-Control Accessibility Service for Liya Baby (com.ai.app.my).
 * Improvements:
 * - Clean, semantic screen reader (app name, detected screen, view ID, type, editable/clickable/checked state, hint, coords)
 * - Smart Bangla + English icon/button alias matching for WhatsApp, Chrome, YouTube, Settings & Google apps
 * - Reliable typing with Clipboard Paste fallback + optional Submit/Enter (search_in_app / type_and_enter / press_enter)
 * - Clear All Notifications & Clear All Recent Apps actions
 * - Built-in memorized UI guide for WhatsApp, Chrome, YouTube, Settings & Google apps
 * Sketchware Pro compatible (Java 7/8, zero lambdas, literal API levels).
 */
public class LiyaAccessibilityService extends AccessibilityService {

    private static WeakReference<LiyaAccessibilityService> activeRef = new WeakReference<LiyaAccessibilityService>(null);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static volatile String lastPackageName = "";
    private static volatile String lastClassName = "";

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        activeRef = new WeakReference<LiyaAccessibilityService>(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event != null) {
            if (event.getPackageName() != null) {
                lastPackageName = event.getPackageName().toString();
            }
            if (event.getClassName() != null) {
                lastClassName = event.getClassName().toString();
            }
        }
    }

    @Override
    public void onInterrupt() {
        // No-op
    }

    @Override
    public boolean onUnbind(Intent intent) {
        activeRef = new WeakReference<LiyaAccessibilityService>(null);
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        activeRef = new WeakReference<LiyaAccessibilityService>(null);
        super.onDestroy();
    }

    public static LiyaAccessibilityService getInstance() {
        return activeRef.get();
    }

    public static boolean isServiceEnabled(Context ctx) {
        if (ctx == null) return false;
        if (activeRef.get() != null) return true;
        try {
            String expected = new ComponentName(ctx, LiyaAccessibilityService.class).flattenToString();
            String enabled = Settings.Secure.getString(
                    ctx.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            );
            if (TextUtils.isEmpty(enabled)) return false;
            String[] parts = enabled.split(":");
            for (String p : parts) {
                if (expected.equalsIgnoreCase(p.trim())) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static void openAccessibilitySettings(Context ctx) {
        if (ctx == null) return;
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Exception ignored) {}
    }

    public static String executeAction(Context ctx, String action, String target, String text, int x, int y) {
        LiyaAccessibilityService svc = activeRef.get();
        String a = action != null ? action.trim().toLowerCase(Locale.ROOT) : "";
        String t = target != null ? target.trim() : "";
        String tx = text != null ? text : "";

        if ("app_ui_guide".equals(a) || "ui_map".equals(a)) {
            return getMemorizedAppUiGuide(t.isEmpty() ? lastPackageName : t);
        }

        if (svc == null) {
            return "Accessibility Service চালু নেই। Settings -> Accessibility -> Liya Baby Full Control অন করুন।";
        }

        try {
            if ("back".equals(a) || "go_back".equals(a)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_BACK);
                return ok ? "Back done" : "Back failed";
            }
            if ("home".equals(a) || "go_home".equals(a)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_HOME);
                return ok ? "Home opened" : "Home failed";
            }
            if ("recents".equals(a) || "recent_apps".equals(a)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_RECENTS);
                return ok ? "Recents opened" : "Recents failed";
            }
            if ("clear_recents".equals(a) || "close_all_apps".equals(a) || "clear_all_recents".equals(a)) {
                return svc.clearRecentApps();
            }
            if ("notifications".equals(a) || "open_notifications".equals(a)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                return ok ? "Notification panel opened" : "Notification panel failed";
            }
            if ("clear_notifications".equals(a) || "clear_all_notifications".equals(a) || "dismiss_notifications".equals(a)) {
                return svc.clearAllNotifications();
            }
            if ("quick_settings".equals(a)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
                return ok ? "Quick Settings opened" : "Quick Settings failed";
            }
            if ("power_dialog".equals(a)) {
                boolean ok = svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
                return ok ? "Power menu opened" : "Power menu failed";
            }
            if ("split_screen".equals(a)) {
                if (Build.VERSION.SDK_INT >= 24) {
                    boolean ok = svc.performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
                    return ok ? "Split screen toggled" : "Split screen failed";
                }
                return "Split screen requires Android 7+";
            }
            if ("lock".equals(a) || "lock_screen".equals(a)) {
                if (Build.VERSION.SDK_INT >= 28) {
                    boolean ok = svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                    return ok ? "Screen locked" : "Lock failed";
                }
                return "Lock screen requires Android 9+";
            }
            if ("screenshot".equals(a) || "take_screenshot".equals(a)) {
                if (Build.VERSION.SDK_INT >= 28) {
                    boolean ok = svc.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
                    return ok ? "Screenshot taken" : "Screenshot failed";
                }
                return "Screenshot requires Android 9+";
            }
            if ("read_screen".equals(a) || "inspect".equals(a)) {
                return svc.readScreenNodesJson(75);
            }
            if ("click".equals(a) || "click_text".equals(a) || "tap_text".equals(a) || "click_icon".equals(a)) {
                if (t.isEmpty()) return "Missing target label/icon name";
                boolean ok = svc.clickNodeSmart(t, false);
                return ok ? "Clicked: " + t : "Not found on screen: " + t + " (call read_screen first to inspect exact labels)";
            }
            if ("long_click".equals(a)) {
                if (t.isEmpty()) return "Missing target for long click";
                boolean ok = svc.clickNodeSmart(t, true);
                return ok ? "Long-clicked: " + t : "Not found on screen: " + t;
            }
            if ("type".equals(a) || "input".equals(a) || "type_text".equals(a)) {
                boolean ok = svc.typeTextIntoNode(t, tx, false);
                return ok ? "Typed: " + tx : "No editable input box found. Tap search icon or input field first.";
            }
            if ("type_and_enter".equals(a) || "type_submit".equals(a)) {
                boolean ok = svc.typeTextIntoNode(t, tx, true);
                return ok ? "Typed and submitted: " + tx : "Could not find input box to type/submit.";
            }
            if ("search_in_app".equals(a) || "search".equals(a)) {
                String query = !tx.isEmpty() ? tx : t;
                if (query.isEmpty()) return "Missing search query";
                return svc.performInAppSearch(query);
            }
            if ("press_enter".equals(a) || "enter".equals(a) || "submit".equals(a)) {
                boolean ok = svc.pressEnterOrSend();
                return ok ? "Enter/Search pressed" : "Could not trigger Enter/Search button";
            }
            if ("scroll_down".equals(a) || "scroll_up".equals(a) || "scroll_left".equals(a) || "scroll_right".equals(a) || "scroll".equals(a)) {
                String dir = "scroll".equals(a) ? (t.isEmpty() ? "down" : t.toLowerCase(Locale.ROOT)) : a.replace("scroll_", "");
                boolean ok = svc.performSmartScroll(dir);
                return ok ? "Scrolled " + dir : "Scroll failed";
            }
            if ("tap".equals(a) || "tap_xy".equals(a)) {
                if (Build.VERSION.SDK_INT >= 24) {
                    DisplayMetrics dm = svc.getResources().getDisplayMetrics();
                    float fx = (x >= 0 && x <= 100 && y >= 0 && y <= 100) ? (x / 100f) * dm.widthPixels : x;
                    float fy = (x >= 0 && x <= 100 && y >= 0 && y <= 100) ? (y / 100f) * dm.heightPixels : y;
                    boolean ok = svc.dispatchTap(fx, fy);
                    return ok ? "Tapped at (" + Math.round(fx) + "," + Math.round(fy) + ")" : "Tap failed";
                }
                return "Tap requires Android 7+";
            }
            if ("toggle_tile".equals(a) || "quick_toggle".equals(a)) {
                String res = toggleQuickSettingsTile(ctx, t, tx);
                return res != null ? res : "Tile not supported: " + t;
            }
            if ("whatsapp_send".equals(a)) {
                scheduleAutoSendWhatsApp();
                return "WhatsApp Send button triggered";
            }
            return "Unknown screen action: " + action;
        } catch (Exception e) {
            return "Screen control error: " + e.getMessage();
        }
    }

    // =========================================================================
    // DEEP SEMANTIC SCREEN READER
    // =========================================================================
    public String readScreenNodesJson(int maxNodes) {
        JSONObject root = new JSONObject();
        JSONArray items = new JSONArray();
        try {
            AccessibilityNodeInfo win = getRootInActiveWindow();
            String pkg = lastPackageName;
            if (win != null && win.getPackageName() != null) {
                pkg = win.getPackageName().toString();
            }
            String appLabel = resolveAppLabel(pkg);
            root.put("package", pkg);
            root.put("app_name", appLabel);
            root.put("activity_hint", lastClassName);
            root.put("detected_screen", detectSemanticScreen(pkg, lastClassName));
            if (win == null) {
                root.put("status", "empty_window");
                root.put("elements", items);
                return root.toString();
            }
            collectSemanticNodes(win, items, maxNodes);
            root.put("status", "ok");
            root.put("count", items.length());
            root.put("elements", items);
        } catch (Exception e) {
            try { root.put("error", e.getMessage()); } catch (Exception ignored) {}
        }
        return root.toString();
    }

    private String resolveAppLabel(String pkg) {
        if (TextUtils.isEmpty(pkg)) return "";
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence l = pm.getApplicationLabel(ai);
            return l != null ? l.toString() : pkg;
        } catch (Exception e) {
            return pkg;
        }
    }

    private String detectSemanticScreen(String pkg, String cls) {
        String p = pkg != null ? pkg.toLowerCase(Locale.ROOT) : "";
        String c = cls != null ? cls.toLowerCase(Locale.ROOT) : "";
        if (p.contains("whatsapp")) {
            if (c.contains("conversation")) return "WhatsApp Chat Screen";
            if (c.contains("settings")) return "WhatsApp Settings";
            if (c.contains("homeactivity") || c.contains("main")) return "WhatsApp Home (Chats/Updates/Communities/Calls)";
            return "WhatsApp Screen";
        }
        if (p.contains("chrome")) {
            if (c.contains("settings")) return "Chrome Settings";
            return "Chrome Browser (Address bar top, Tabs/Menu top-right)";
        }
        if (p.contains("youtube.music")) return "YouTube Music";
        if (p.contains("youtube")) {
            if (c.contains("search")) return "YouTube Search";
            if (c.contains("watch") || c.contains("player")) return "YouTube Video Player";
            return "YouTube Home/Feed";
        }
        if (p.contains("settings")) return "Android System Settings";
        if (p.contains("googlequicksearchbox")) return "Google Search / Discover";
        if (p.contains("gm")) return "Gmail";
        if (p.contains("maps")) return "Google Maps";
        if (p.contains("vending")) return "Google Play Store";
        return "";
    }

    private void collectSemanticNodes(AccessibilityNodeInfo node, JSONArray out, int maxNodes) {
        if (node == null || out.length() >= maxNodes) return;
        try {
            String t = node.getText() != null ? node.getText().toString().trim() : "";
            String d = node.getContentDescription() != null ? node.getContentDescription().toString().trim() : "";
            String h = (Build.VERSION.SDK_INT >= 26 && node.getHintText() != null)
                    ? node.getHintText().toString().trim() : "";
            String rawId = node.getViewIdResourceName() != null ? node.getViewIdResourceName() : "";
            String shortId = rawId.contains(":id/") ? rawId.substring(rawId.indexOf(":id/") + 4) : rawId;
            String cls = node.getClassName() != null ? node.getClassName().toString() : "";
            String shortCls = cls.contains(".") ? cls.substring(cls.lastIndexOf(".") + 1) : cls;

            boolean clickable = node.isClickable();
            boolean editable = node.isEditable();
            boolean scrollable = node.isScrollable();
            boolean checkable = node.isCheckable();

            boolean useful = !t.isEmpty() || !d.isEmpty() || !h.isEmpty() || editable
                    || (clickable && !shortId.isEmpty() && isMeaningfulId(shortId));

            if (useful && node.isVisibleToUser()) {
                JSONObject o = new JSONObject();
                o.put("type", shortCls);
                if (!t.isEmpty()) o.put("text", t.length() > 80 ? t.substring(0, 80) : t);
                if (!d.isEmpty() && !d.equals(t)) o.put("desc", d.length() > 80 ? d.substring(0, 80) : d);
                if (!h.isEmpty()) o.put("hint", h);
                if (!shortId.isEmpty() && shortId.length() <= 36) o.put("id", shortId);
                if (clickable) o.put("clickable", true);
                if (editable) o.put("editable", true);
                if (scrollable) o.put("scrollable", true);
                if (checkable) o.put("checked", node.isChecked());
                if (node.isSelected()) o.put("selected", true);
                if (Build.VERSION.SDK_INT >= 30 && node.getStateDescription() != null) {
                    o.put("state", node.getStateDescription().toString());
                }
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                o.put("cx", r.centerX());
                o.put("cy", r.centerY());
                out.put(o);
            }

            int count = node.getChildCount();
            for (int i = 0; i < count && out.length() < maxNodes; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) collectSemanticNodes(child, out, maxNodes);
            }
        } catch (Exception ignored) {}
    }

    private boolean isMeaningfulId(String id) {
        String low = id.toLowerCase(Locale.ROOT);
        return low.contains("search") || low.contains("send") || low.contains("menu")
                || low.contains("tab") || low.contains("url") || low.contains("btn")
                || low.contains("button") || low.contains("close") || low.contains("clear")
                || low.contains("play") || low.contains("pause") || low.contains("next")
                || low.contains("prev") || low.contains("back") || low.contains("more")
                || low.contains("fab") || low.contains("entry") || low.contains("switch")
                || low.contains("settings") || low.contains("call") || low.contains("video")
                || low.contains("attach") || low.contains("camera") || low.contains("mic");
    }

    // =========================================================================
    // SMART ALIAS CLICKING (WhatsApp, Chrome, YouTube, Settings, Google)
    // =========================================================================
    private boolean clickNodeSmart(String query, boolean longClick) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        List<String> candidates = expandQueryAliases(query);

        // Pass 1: exact text/desc/id match
        for (String cand : candidates) {
            AccessibilityNodeInfo exact = findBestMatchingNode(root, cand, true);
            if (exact != null && triggerClickOnNode(exact, longClick)) return true;
        }
        // Pass 2: partial contains match
        for (String cand : candidates) {
            AccessibilityNodeInfo partial = findBestMatchingNode(root, cand, false);
            if (partial != null && triggerClickOnNode(partial, longClick)) return true;
        }
        return false;
    }

    private List<String> expandQueryAliases(String raw) {
        List<String> list = new ArrayList<String>();
        String q = raw != null ? raw.trim().toLowerCase(Locale.ROOT) : "";
        if (q.isEmpty()) return list;
        list.add(q);

        if (q.contains("search") || q.contains("সার্চ") || q.contains("খোঁজ") || q.contains("খোজ")) {
            list.add("search"); list.add("search_button"); list.add("search_icon");
            list.add("menu_search"); list.add("url_bar"); list.add("search_box");
            list.add("search_src_text"); list.add("search_bar"); list.add("খুঁজুন");
        } else if (q.contains("send") || q.contains("পাঠাও") || q.contains("সেন্ড")) {
            list.add("send"); list.add("send_message"); list.add("পাঠান");
        } else if (q.contains("more") || q.contains("menu") || q.contains("three dot") || q.contains("মেনু") || q.contains("থ্রি ডট")) {
            list.add("more options"); list.add("menu_button"); list.add("menuitem_overflow");
            list.add("more"); list.add("menu"); list.add("overflow");
        } else if (q.contains("settings") || q.contains("সেটিং")) {
            list.add("settings"); list.add("সেটিংস"); list.add("menuitem_settings");
        } else if (q.contains("tab") || q.contains("ট্যাব")) {
            list.add("tab_switcher_button"); list.add("switch or close tabs"); list.add("tabs"); list.add("new tab");
        } else if (q.contains("new tab") || q.contains("নতুন ট্যাব")) {
            list.add("new tab"); list.add("new_tab_button");
        } else if (q.contains("clear all") || q.contains("সব মুছ") || q.contains("ক্লিয়ার")) {
            list.add("clear all"); list.add("close all"); list.add("dismiss all");
            list.add("clear_all"); list.add("dismiss_text"); list.add("সব মুছুন"); list.add("সব বন্ধ করুন");
        } else if (q.contains("back") || q.contains("পিছনে") || q.contains("ব্যাক")) {
            list.add("navigate up"); list.add("back"); list.add("collapse");
        } else if (q.contains("play") || q.contains("চালাও")) {
            list.add("play"); list.add("play video"); list.add("resume");
        } else if (q.contains("pause") || q.contains("পজ")) {
            list.add("pause"); list.add("pause video");
        } else if (q.contains("next") || q.contains("পরের") || q.contains("চেঞ্জ")) {
            list.add("next"); list.add("next video"); list.add("skip");
        } else if (q.contains("prev") || q.contains("আগের")) {
            list.add("previous"); list.add("previous video");
        } else if (q.contains("fullscreen") || q.contains("ফুল স্ক্রিন")) {
            list.add("enter fullscreen"); list.add("fullscreen");
        } else if (q.contains("attach") || q.contains("অ্যাটাচ") || q.contains("ফাইল")) {
            list.add("attach"); list.add("input_attach_button");
        } else if (q.contains("camera") || q.contains("ক্যামেরা")) {
            list.add("camera"); list.add("camera_btn");
        } else if (q.contains("call") || q.contains("কল")) {
            list.add("voice call"); list.add("audio call"); list.add("menuitem_call"); list.add("call");
        } else if (q.contains("video call") || q.contains("ভিডিও কল")) {
            list.add("video call"); list.add("menuitem_video_call");
        } else if (q.contains("status") || q.contains("updates") || q.contains("স্ট্যাটাস")) {
            list.add("updates"); list.add("status");
        } else if (q.contains("chats") || q.contains("চ্যাট")) {
            list.add("chats");
        } else if (q.contains("shorts") || q.contains("শর্টস")) {
            list.add("shorts");
        } else if (q.contains("subscriptions") || q.contains("সাবস্ক্রিপশন")) {
            list.add("subscriptions");
        } else if (q.contains("history") || q.contains("হিস্ট্রি")) {
            list.add("history");
        } else if (q.contains("download") || q.contains("ডাউনলোড")) {
            list.add("downloads"); list.add("download");
        } else if (q.contains("incognito") || q.contains("ইনকগনিটো")) {
            list.add("new incognito tab"); list.add("incognito");
        } else if (q.contains("address") || q.contains("url") || q.contains("ওয়েবসাইট")) {
            list.add("url_bar"); list.add("search or type url"); list.add("search_box_text");
        }
        return list;
    }

    private boolean triggerClickOnNode(AccessibilityNodeInfo target, boolean longClick) {
        AccessibilityNodeInfo cur = target;
        int depth = 0;
        while (cur != null && depth < 6) {
            if (longClick ? cur.isLongClickable() : cur.isClickable()) {
                if (cur.performAction(longClick ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
            }
            cur = cur.getParent();
            depth++;
        }
        if (Build.VERSION.SDK_INT >= 24) {
            Rect r = new Rect();
            target.getBoundsInScreen(r);
            if (!r.isEmpty()) {
                return dispatchTap(r.centerX(), r.centerY());
            }
        }
        return target.performAction(longClick ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK);
    }

    private AccessibilityNodeInfo findBestMatchingNode(AccessibilityNodeInfo node, String lowerQuery, boolean exactMatch) {
        if (node == null) return null;
        String ts = node.getText() != null ? node.getText().toString().trim().toLowerCase(Locale.ROOT) : "";
        String ds = node.getContentDescription() != null ? node.getContentDescription().toString().trim().toLowerCase(Locale.ROOT) : "";
        String hs = (Build.VERSION.SDK_INT >= 26 && node.getHintText() != null)
                ? node.getHintText().toString().trim().toLowerCase(Locale.ROOT) : "";
        String rawId = node.getViewIdResourceName() != null ? node.getViewIdResourceName().toLowerCase(Locale.ROOT) : "";
        String shortId = rawId.contains(":id/") ? rawId.substring(rawId.indexOf(":id/") + 4) : rawId;

        boolean hit;
        if (exactMatch) {
            hit = ts.equals(lowerQuery) || ds.equals(lowerQuery) || hs.equals(lowerQuery) || shortId.equals(lowerQuery);
        } else {
            hit = ts.contains(lowerQuery) || ds.contains(lowerQuery) || hs.contains(lowerQuery) || shortId.contains(lowerQuery);
        }
        if (hit && node.isVisibleToUser()) {
            return node;
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo found = findBestMatchingNode(node.getChild(i), lowerQuery, exactMatch);
            if (found != null) return found;
        }
        return null;
    }

    // =========================================================================
    // RELIABLE TYPING, CLIPBOARD PASTE FALLBACK & IN-APP SEARCH
    // =========================================================================
    private boolean typeTextIntoNode(String fieldHint, String text, boolean submitAfter) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo target = null;

        if (!TextUtils.isEmpty(fieldHint)) {
            target = findEditableByHint(root, fieldHint.trim().toLowerCase(Locale.ROOT));
        }
        if (target == null) {
            target = findKnownInputField(root);
        }
        if (target == null) {
            target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        }
        if (target == null) {
            target = findFirstEditable(root);
        }
        if (target == null) return false;

        target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS);

        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        boolean ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);

        if (!ok) {
            // Clipboard paste fallback for Chrome / WebView / custom EditTexts
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("liya_input", text));
                    target.performAction(AccessibilityNodeInfo.ACTION_PASTE);
                    ok = true;
                }
            } catch (Exception ignored) {}
        }

        if (ok && submitAfter) {
            final AccessibilityNodeInfo submitNode = target;
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    triggerImeEnter(submitNode);
                }
            }, 350L);
        }
        return ok;
    }

    private AccessibilityNodeInfo findKnownInputField(AccessibilityNodeInfo root) {
        String[] knownIds = new String[]{
                "com.whatsapp:id/entry",
                "com.whatsapp.w4b:id/entry",
                "com.whatsapp:id/search_input",
                "com.whatsapp:id/search_src_text",
                "com.android.chrome:id/url_bar",
                "com.android.chrome:id/search_box_text",
                "com.google.android.youtube:id/search_edit_text",
                "com.google.android.apps.youtube.music:id/search_edit_text",
                "com.android.settings:id/search_src_text",
                "android:id/search_src_text",
                "com.google.android.googlequicksearchbox:id/search_box"
        };
        for (String id : knownIds) {
            List<AccessibilityNodeInfo> list = root.findAccessibilityNodeInfosByViewId(id);
            if (list != null) {
                for (AccessibilityNodeInfo n : list) {
                    if (n != null && n.isVisibleToUser()) return n;
                }
            }
        }
        return null;
    }

    private boolean triggerImeEnter(AccessibilityNodeInfo node) {
        if (Build.VERSION.SDK_INT >= 30 && node != null) {
            try {
                if (node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) {
                    return true;
                }
            } catch (Exception ignored) {}
        }
        if (clickNodeSmart("search", false)) return true;
        if (clickNodeSmart("go", false)) return true;
        if (clickNodeSmart("send", false)) return true;
        return false;
    }

    private boolean pressEnterOrSend() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused == null) focused = findKnownInputField(root);
        return triggerImeEnter(focused);
    }

    private String performInAppSearch(final String query) {
        boolean typed = typeTextIntoNode("", query, true);
        if (typed) {
            return "Searched inside current app for: " + query;
        }
        // Try tapping the search icon first, then typing after short delay
        boolean clickedSearch = clickNodeSmart("search", false);
        if (!clickedSearch) {
            return "Search icon/box not found on this screen. Try read_screen first.";
        }
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                typeTextIntoNode("", query, true);
            }
        }, 700L);
        return "Opened Search and typing: " + query;
    }

    private AccessibilityNodeInfo findEditableByHint(AccessibilityNodeInfo node, String lowerHint) {
        if (node == null) return null;
        if (node.isEditable()) {
            String t = node.getText() != null ? node.getText().toString().toLowerCase(Locale.ROOT) : "";
            String d = node.getContentDescription() != null ? node.getContentDescription().toString().toLowerCase(Locale.ROOT) : "";
            String h = (Build.VERSION.SDK_INT >= 26 && node.getHintText() != null)
                    ? node.getHintText().toString().toLowerCase(Locale.ROOT) : "";
            if (t.contains(lowerHint) || d.contains(lowerHint) || h.contains(lowerHint)) {
                return node;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo res = findEditableByHint(node.getChild(i), lowerHint);
            if (res != null) return res;
        }
        return null;
    }

    private AccessibilityNodeInfo findFirstEditable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable() && node.isVisibleToUser()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo res = findFirstEditable(node.getChild(i));
            if (res != null) return res;
        }
        return null;
    }

    // =========================================================================
    // CLEAR ALL NOTIFICATIONS & CLEAR ALL RECENTS
    // =========================================================================
    private String clearAllNotifications() {
        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean cleared = tryClickClearButton(new String[]{
                        "com.android.systemui:id/dismiss_text",
                        "com.android.systemui:id/clear_all",
                        "com.android.systemui:id/clear_button"
                }, new String[]{"clear all", "clear", "dismiss all", "সব মুছুন", "মুছে ফেলুন", "ক্লিয়ার"});
                if (!cleared) {
                    performSmartScroll("down");
                    mainHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            tryClickClearButton(new String[]{
                                    "com.android.systemui:id/dismiss_text",
                                    "com.android.systemui:id/clear_all"
                            }, new String[]{"clear all", "clear", "dismiss all", "সব মুছুন"});
                            mainHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    performGlobalAction(GLOBAL_ACTION_BACK);
                                }
                            }, 450L);
                        }
                    }, 450L);
                } else {
                    mainHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            performGlobalAction(GLOBAL_ACTION_BACK);
                        }
                    }, 450L);
                }
            }
        }, 650L);
        return "Notifications clearing in progress.";
    }

    private String clearRecentApps() {
        performGlobalAction(GLOBAL_ACTION_RECENTS);
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean cleared = tryClickClearButton(new String[]{
                        "com.android.launcher3:id/clear_all",
                        "com.sec.android.app.launcher:id/clear_all_button",
                        "com.miui.home:id/clearAnimView",
                        "com.coloros.launcher:id/clear_all",
                        "com.oplus.launcher:id/clear_all",
                        "com.transsion.launcher3:id/clear_all",
                        "com.vivo.launcher:id/clear_all"
                }, new String[]{"clear all", "close all", "clear", "সব বন্ধ করুন", "সব মুছুন", "ক্লিয়ার"});
                if (!cleared) {
                    // Some launchers (Pixel/Stock) put Clear All at the far left
                    performSmartScroll("left");
                    mainHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            boolean retry = tryClickClearButton(new String[]{},
                                    new String[]{"clear all", "close all", "সব বন্ধ করুন", "সব মুছুন"});
                            if (!retry) performGlobalAction(GLOBAL_ACTION_HOME);
                        }
                    }, 500L);
                }
            }
        }, 700L);
        return "Recent apps clearing in progress.";
    }

    private boolean tryClickClearButton(String[] viewIds, String[] labels) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        for (String id : viewIds) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
            if (nodes != null) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n != null && n.isVisibleToUser()) {
                        if (triggerClickOnNode(n, false)) return true;
                    }
                }
            }
        }
        for (String lbl : labels) {
            AccessibilityNodeInfo hit = findBestMatchingNode(root, lbl, true);
            if (hit == null) hit = findBestMatchingNode(root, lbl, false);
            if (hit != null && triggerClickOnNode(hit, false)) return true;
        }
        return false;
    }

    // =========================================================================
    // SCROLL / TAP / SWIPE
    // =========================================================================
    private boolean performSmartScroll(String direction) {
        if (Build.VERSION.SDK_INT >= 24) {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            float w = dm.widthPixels;
            float h = dm.heightPixels;
            float x1 = w * 0.5f, y1 = h * 0.72f, x2 = w * 0.5f, y2 = h * 0.28f;
            if ("up".equals(direction)) {
                y1 = h * 0.30f; y2 = h * 0.75f;
            } else if ("left".equals(direction)) {
                x1 = w * 0.22f; x2 = w * 0.78f; y1 = h * 0.5f; y2 = h * 0.5f;
            } else if ("right".equals(direction)) {
                x1 = w * 0.78f; x2 = w * 0.22f; y1 = h * 0.5f; y2 = h * 0.5f;
            }
            return dispatchSwipe(x1, y1, x2, y2, 320);
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo scrollable = findScrollableNode(root);
        if (scrollable == null) return false;
        int action = "up".equals(direction) ? AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD : AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
        return scrollable.performAction(action);
    }

    private AccessibilityNodeInfo findScrollableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isScrollable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo res = findScrollableNode(node.getChild(i));
            if (res != null) return res;
        }
        return null;
    }

    private boolean dispatchTap(float x, float y) {
        if (Build.VERSION.SDK_INT < 24) return false;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, 70);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        return dispatchGesture(gesture, null, null);
    }

    private boolean dispatchSwipe(float x1, float y1, float x2, float y2, long durationMs) {
        if (Build.VERSION.SDK_INT < 24) return false;
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, durationMs);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        return dispatchGesture(gesture, null, null);
    }

    // =========================================================================
    // WHATSAPP AUTO-SEND
    // =========================================================================
    public static void scheduleAutoSendWhatsApp() {
        final int[] attempts = new int[]{0};
        final Runnable poll = new Runnable() {
            @Override
            public void run() {
                LiyaAccessibilityService svc = activeRef.get();
                if (svc == null) return;
                attempts[0]++;
                boolean clicked = svc.tryClickWhatsAppSendButton();
                if (!clicked && attempts[0] < 10) {
                    mainHandler.postDelayed(this, 450L);
                }
            }
        };
        mainHandler.postDelayed(poll, 1100L);
    }

    private boolean tryClickWhatsAppSendButton() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        String[] sendIds = new String[]{
                "com.whatsapp:id/send",
                "com.whatsapp.w4b:id/send"
        };
        for (String id : sendIds) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
            if (nodes != null) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n != null && n.isVisibleToUser() && n.isClickable()) {
                        return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    }
                }
            }
        }
        return clickNodeSmart("send", false);
    }

    // =========================================================================
    // QUICK SETTINGS AUTO-TOGGLE
    // =========================================================================
    public static String toggleQuickSettingsTile(Context ctx, final String feature, final String desiredAction) {
        final LiyaAccessibilityService svc = activeRef.get();
        if (svc == null) return null;

        final List<String> keywords = buildTileKeywords(feature);
        if (keywords.isEmpty()) return null;

        final String want = desiredAction != null ? desiredAction.trim().toLowerCase(Locale.ROOT) : "toggle";

        try {
            svc.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    boolean toggled = svc.findAndClickTile(keywords, want);
                    if (!toggled && Build.VERSION.SDK_INT >= 24) {
                        svc.performSmartScroll("right");
                        mainHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                svc.findAndClickTile(keywords, want);
                                mainHandler.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        svc.performGlobalAction(GLOBAL_ACTION_BACK);
                                    }
                                }, 550L);
                            }
                        }, 450L);
                    } else {
                        mainHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                svc.performGlobalAction(GLOBAL_ACTION_BACK);
                            }
                        }, 550L);
                    }
                }
            }, 650L);
            return "Toggling Quick Settings tile: " + feature + " (" + want + ")";
        } catch (Exception e) {
            return null;
        }
    }

    private static List<String> buildTileKeywords(String raw) {
        List<String> list = new ArrayList<String>();
        String f = raw != null ? raw.toLowerCase(Locale.ROOT) : "";
        if (f.contains("wifi") || f.contains("wi-fi") || f.contains("ওয়াইফাই")) {
            list.add("wi-fi"); list.add("wifi"); list.add("internet");
        } else if (f.contains("data") || f.contains("mobile") || f.contains("ডেটা") || f.contains("নেট")) {
            list.add("mobile data"); list.add("cellular"); list.add("internet"); list.add("data");
        } else if (f.contains("bluetooth") || f.contains("ব্লুটুথ")) {
            list.add("bluetooth");
        } else if (f.contains("location") || f.contains("gps") || f.contains("লোকেশন")) {
            list.add("location"); list.add("gps");
        } else if (f.contains("airplane") || f.contains("flight") || f.contains("ফ্লাইট")) {
            list.add("airplane"); list.add("flight");
        } else if (f.contains("hotspot") || f.contains("হটস্পট")) {
            list.add("hotspot");
        }
        return list;
    }

    private boolean findAndClickTile(List<String> keywords, String desiredAction) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo tile = findTileRecursive(root, keywords);
        if (tile == null) return false;

        boolean isOn = detectTileCheckedState(tile);
        boolean wantOn = "on".equals(desiredAction) || "enable".equals(desiredAction) || "true".equals(desiredAction);
        boolean wantOff = "off".equals(desiredAction) || "disable".equals(desiredAction) || "false".equals(desiredAction);

        if ((wantOn && isOn) || (wantOff && !isOn)) {
            return true;
        }
        return triggerClickOnNode(tile, false);
    }

    private AccessibilityNodeInfo findTileRecursive(AccessibilityNodeInfo node, List<String> keywords) {
        if (node == null) return null;
        String desc = node.getContentDescription() != null ? node.getContentDescription().toString().toLowerCase(Locale.ROOT) : "";
        String text = node.getText() != null ? node.getText().toString().toLowerCase(Locale.ROOT) : "";
        for (String kw : keywords) {
            if ((desc.contains(kw) || text.contains(kw)) && node.isVisibleToUser()) {
                return node;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findTileRecursive(node.getChild(i), keywords);
            if (hit != null) return hit;
        }
        return null;
    }

    private boolean detectTileCheckedState(AccessibilityNodeInfo node) {
        if (node.isChecked()) return true;
        String desc = node.getContentDescription() != null ? node.getContentDescription().toString().toLowerCase(Locale.ROOT) : "";
        if (Build.VERSION.SDK_INT >= 30 && node.getStateDescription() != null) {
            String sd = node.getStateDescription().toString().toLowerCase(Locale.ROOT);
            if (sd.contains("on") || sd.contains("connected") || sd.contains("চালু")) return true;
            if (sd.contains("off") || sd.contains("disconnected") || sd.contains("বন্ধ")) return false;
        }
        return desc.contains(", on") || desc.contains(" on.") || desc.endsWith(" on");
    }

    // =========================================================================
    // MEMORIZED UI GUIDE (WhatsApp, Chrome, YouTube, Settings, Google Apps)
    // =========================================================================
    public static String getMemorizedAppUiGuide(String query) {
        String q = query != null ? query.toLowerCase(Locale.ROOT) : "";
        if (q.contains("whatsapp")) {
            return "WHATSAPP UI MAP: Top-right has Camera, Search (search_button), and Three-dot Menu (More options -> New group, Linked devices, Settings). Bottom nav has Chats, Updates (Status/Channels), Communities, Calls. Inside a chat: Top bar has Back, Contact Name, Video Call, Voice Call, More options. Bottom has Emoji, Message box (id: entry), Attach (paperclip), Camera, Mic/Send (id: send).";
        }
        if (q.contains("chrome")) {
            return "CHROME UI MAP: Top has Home icon, Address/Search bar (id: url_bar / search_box_text), New Tab (+), Tab Switcher (square with number), Three-dot Menu (More options -> New tab, New incognito tab, History, Downloads, Bookmarks, Settings, Find in page, Desktop site). Settings contains Privacy and security, Search engine, Site settings, Passwords, Downloads, Theme.";
        }
        if (q.contains("youtube") || q.contains("music")) {
            return "YOUTUBE UI MAP: Top-right has Cast, Notifications, Search icon (search_button -> search_edit_text). Bottom nav has Home, Shorts, Create (+), Subscriptions, You (History, Playlists, Downloads, Settings). To change/pause/skip a playing song: use control_media tool (pause, play, next, prev, stop) or play_youtube_music for a new song.";
        }
        if (q.contains("settings")) {
            return "ANDROID SETTINGS UI MAP: Top has Search Settings bar (search_src_text). Main sections: Network & internet (Wi-Fi, Mobile data, Airplane, Hotspot), Connected devices (Bluetooth), Apps, Notifications, Battery, Storage, Sound & vibration, Display (Brightness, Auto-rotate, Dark theme), Security & privacy, Location, Accessibility, System.";
        }
        return "GOOGLE APPS UI MAP: Use read_screen to inspect exact live buttons. Google Search has search_box + mic/lens icons. Gmail has Search in mail, Compose button, Menu drawer. Play Store has Search bar, Games/Apps/Books tabs, Profile icon (Manage apps). Maps has Search here, Directions, Start. Always call search_in_app or type_and_enter for search inputs.";
    }
}
