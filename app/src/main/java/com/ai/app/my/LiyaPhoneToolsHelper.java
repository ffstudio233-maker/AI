package com.ai.app.my;

import android.Manifest;
import android.app.ActivityManager;
import android.app.NotificationManager;
import android.os.Environment;
import android.os.StatFs;
import android.provider.AlarmClock;
import android.telephony.SmsManager;
import android.app.SearchManager;
import android.bluetooth.BluetoothAdapter;
import android.content.ContentProviderOperation;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.location.LocationManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.telephony.TelephonyManager;
import android.view.KeyEvent;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telecom.TelecomManager;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class LiyaPhoneToolsHelper {

    public interface AsyncResultCallback {
        void onResult(String message);
    }

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final ExecutorService bgExecutor = Executors.newCachedThreadPool();
    private static volatile OkHttpClient ytHttpClient;
    public static final String DEFAULT_YOUTUBE_API_KEY = "AIzaSyBtWQON0bD3gC_DsJ8VYVBiaf-gFRYhIbM";
    private static volatile String activeYouTubeApiKey = DEFAULT_YOUTUBE_API_KEY;

    public static void setYouTubeApiKey(String key) {
        if (key != null && !key.trim().isEmpty()) {
            activeYouTubeApiKey = key.trim();
        } else {
            activeYouTubeApiKey = DEFAULT_YOUTUBE_API_KEY;
        }
    }

    public static String getActiveYouTubeApiKey() {
        return activeYouTubeApiKey;
    }

    // =========================================================================
    // BANGLA <-> LATIN PHONETIC TRANSLITERATION & FUZZY MATCHING
    // =========================================================================
    public static String convertBanglaDigitsToAscii(String input) {
        if (input == null || input.isEmpty()) return "";
        return input
                .replace('০', '0')
                .replace('১', '1')
                .replace('২', '2')
                .replace('৩', '3')
                .replace('৪', '4')
                .replace('৫', '5')
                .replace('৬', '6')
                .replace('৭', '7')
                .replace('৮', '8')
                .replace('৯', '9');
    }

    public static String normalizeForSearch(String input) {
        if (input == null) return "";
        return convertBanglaDigitsToAscii(input)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\.(mp3|m4a|wav|aac|ogg|flac|mp4|mkv|avi|webm|mov|3gp)$", "")
                .replace('_', ' ')
                .replace('-', ' ')
                .replace('|', ' ')
                .replace('(', ' ')
                .replace(')', ' ')
                .replace('[', ' ')
                .replace(']', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String transliterateBanglaToLatin(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '্' && i + 1 < s.length() && s.charAt(i + 1) == 'য') {
                out.append("y");
                i++;
                continue;
            }
            switch (c) {
                case 'অ': out.append("o"); break;
                case 'আ': out.append("a"); break;
                case 'ই': case 'ঈ': out.append("i"); break;
                case 'উ': case 'ঊ': out.append("u"); break;
                case 'ঋ': out.append("ri"); break;
                case 'এ': out.append("e"); break;
                case 'ঐ': out.append("oi"); break;
                case 'ও': out.append("o"); break;
                case 'ঔ': out.append("ou"); break;
                case 'া': out.append("a"); break;
                case 'ি': case 'ী': out.append("i"); break;
                case 'ু': case 'ূ': out.append("u"); break;
                case 'ৃ': out.append("ri"); break;
                case 'ে': out.append("e"); break;
                case 'ৈ': out.append("oi"); break;
                case 'ো': out.append("o"); break;
                case 'ৌ': out.append("ou"); break;
                case 'ক': out.append("k"); break;
                case 'খ': out.append("kh"); break;
                case 'গ': out.append("g"); break;
                case 'ঘ': out.append("gh"); break;
                case 'ঙ': case 'ং': out.append("ng"); break;
                case 'চ': out.append("ch"); break;
                case 'ছ': out.append("chh"); break;
                case 'জ': case 'য': out.append("j"); break;
                case 'ঝ': out.append("jh"); break;
                case 'ঞ': out.append("n"); break;
                case 'ট': case 'ত': out.append("t"); break;
                case 'ঠ': case 'থ': out.append("th"); break;
                case 'ড': case 'দ': case 'ড়': case 'ঢ়': out.append("d"); break;
                case 'ঢ': case 'ধ': out.append("dh"); break;
                case 'ণ': case 'ন': out.append("n"); break;
                case 'প': out.append("p"); break;
                case 'ফ': out.append("f"); break;
                case 'ব': out.append("b"); break;
                case 'ভ': out.append("bh"); break;
                case 'ম': out.append("m"); break;
                case 'র': out.append("r"); break;
                case 'ল': out.append("l"); break;
                case 'শ': case 'ষ': case 'স': out.append("s"); break;
                case 'হ': out.append("h"); break;
                case 'য়': out.append("y"); break;
                case 'ৎ': out.append("t"); break;
                case 'ঃ': out.append("h"); break;
                case 'ঁ':
                case '্':
                    break;
                case '০': out.append("0"); break;
                case '১': out.append("1"); break;
                case '২': out.append("2"); break;
                case '৩': out.append("3"); break;
                case '৪': out.append("4"); break;
                case '৫': out.append("5"); break;
                case '৬': out.append("6"); break;
                case '৭': out.append("7"); break;
                case '৮': out.append("8"); break;
                case '৯': out.append("9"); break;
                default: out.append(c); break;
            }
        }
        return out.toString()
                .replace("sh", "s")
                .replace("chh", "ch")
                .replace("bh", "v")
                .replace("oo", "u")
                .replace("ee", "i")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String phoneticSkeleton(String input) {
        String lat = transliterateBanglaToLatin(normalizeForSearch(input));
        return lat.replace("ph", "f")
                .replace("dh", "d")
                .replace("th", "t")
                .replace("kh", "k")
                .replace("gh", "g")
                .replace("z", "j")
                .replace("w", "o")
                .replaceAll("([a-z])\\1+", "$1")
                .trim();
    }

    public static int scoreFuzzyTextMatch(String query, String candidate) {
        if (query == null || candidate == null) return 0;
        String qNorm = normalizeForSearch(query);
        String cNorm = normalizeForSearch(candidate);
        if (qNorm.isEmpty() || cNorm.isEmpty()) return 0;

        if (cNorm.equals(qNorm)) return 1000;
        if (cNorm.contains(qNorm)) return 520 + qNorm.length() * 2;

        String qLat = transliterateBanglaToLatin(qNorm);
        String cLat = transliterateBanglaToLatin(cNorm);
        if (!qLat.isEmpty() && !cLat.isEmpty()) {
            if (cLat.equals(qLat)) return 900;
            if (cLat.contains(qLat)) return 460 + qLat.length() * 2;
        }

        String qSkel = phoneticSkeleton(qNorm);
        String cSkel = phoneticSkeleton(cNorm);
        if (!qSkel.isEmpty() && !cSkel.isEmpty()) {
            if (cSkel.equals(qSkel)) return 820;
            if (cSkel.contains(qSkel)) return 410 + qSkel.length() * 2;
        }

        int tokenScore = scoreTokens(qNorm, cNorm);
        int latTokenScore = scoreTokens(qLat, cLat);
        int skelTokenScore = scoreTokens(qSkel, cSkel);
        int best = Math.max(tokenScore, Math.max(latTokenScore, skelTokenScore));
        if (best > 0) return best;

        String qCons = qSkel.replaceAll("[aeiou\\s]+", "");
        String cCons = cSkel.replaceAll("[aeiou\\s]+", "");
        if (qCons.length() >= 3 && cCons.contains(qCons)) {
            return 220 + qCons.length() * 5;
        }
        String[] qConsWords = qSkel.split("\\s+");
        int consHits = 0;
        for (String w : qConsWords) {
            String wc = w.replaceAll("[aeiou]", "");
            if (wc.length() >= 2 && cCons.contains(wc)) {
                consHits++;
            }
        }
        if (consHits > 0) {
            return consHits * 115;
        }
        return 0;
    }

    private static int scoreTokens(String q, String c) {
        if (q.isEmpty() || c.isEmpty()) return 0;
        String[] tokens = q.split("\\s+");
        int validTokens = 0;
        int hits = 0;
        int score = 0;
        for (String tok : tokens) {
            if (tok.length() < 2) continue;
            validTokens++;
            if (c.contains(tok)) {
                hits++;
                score += 100 + tok.length() * 5;
            }
        }
        if (hits == validTokens && validTokens > 0) score += 180;
        return score;
    }

    // =========================================================================
    // 1. CONTACTS LOOKUP & SAVE NEW CONTACT
    // =========================================================================
    public static String lookupContactsJson(Context ctx, String query, int limit) {
        JSONObject root = new JSONObject();
        try {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                root.put("status", "permission_needed");
                root.put("message", "ফোনবুক পড়ার জন্য Contacts পারমিশন প্রয়োজন।");
                return root.toString();
            }
            String q = query != null ? query.trim() : "";
            String qDigits = convertBanglaDigitsToAscii(q).replaceAll("[\\s\\-()]+", "");
            int max = limit > 0 ? Math.min(limit, 25) : 10;

            List<JSONObject> scored = new ArrayList<JSONObject>();
            Map<String, String> seen = new LinkedHashMap<String, String>();

            ContentResolver cr = ctx.getContentResolver();
            Cursor c = cr.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                    },
                    null, null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            );
            if (c != null) {
                try {
                    while (c.moveToNext()) {
                        String name = c.getString(0);
                        String num = c.getString(1);
                        if (num == null || num.trim().isEmpty()) continue;
                        String cleanNum = num.replaceAll("[\\s\\-()]+", "");
                        String dedupKey = (name != null ? name.toLowerCase(Locale.ROOT) : "") + "|" + cleanNum;
                        if (seen.containsKey(dedupKey)) continue;
                        seen.put(dedupKey, cleanNum);

                        int numScore = (!qDigits.isEmpty() && cleanNum.contains(qDigits)) ? 600 : 0;
                        int score = q.isEmpty() ? 10 : Math.max(
                                scoreFuzzyTextMatch(q, name != null ? name : ""),
                                numScore
                        );
                        if (q.isEmpty() || score > 0) {
                            JSONObject item = new JSONObject();
                            item.put("name", name != null ? name : cleanNum);
                            item.put("phone_number", num.trim());
                            item.put("_score", score);
                            scored.add(item);
                        }
                    }
                } finally {
                    c.close();
                }
            }

            Collections.sort(scored, new Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject a, JSONObject b) {
                    return Integer.compare(b.optInt("_score", 0), a.optInt("_score", 0));
                }
            });

            JSONArray arr = new JSONArray();
            for (int i = 0; i < scored.size() && i < max; i++) {
                JSONObject item = scored.get(i);
                item.remove("_score");
                arr.put(item);
            }

            root.put("status", arr.length() > 0 ? "ok" : "not_found");
            root.put("count", arr.length());
            root.put("contacts", arr);
            if (arr.length() == 0) {
                root.put("message", "'" + q + "' নামে ফোনবুকে কোনো নম্বর পাওয়া যায়নি।");
            }
        } catch (Exception e) {
            try {
                root.put("status", "error");
                root.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return root.toString();
    }

    public static String saveNewContact(Context ctx, String name, String phoneNumber) {
        return saveNewContactInternal(ctx, name, phoneNumber, true);
    }

    private static String saveNewContactInternal(Context ctx, String name, String phoneNumber, boolean openEditorFallback) {
        JSONObject root = new JSONObject();
        try {
            String cleanName = name != null ? name.trim() : "";
            String cleanNum = phoneNumber != null ? convertBanglaDigitsToAscii(phoneNumber.trim()) : "";
            if (cleanName.isEmpty() || cleanNum.isEmpty()) {
                root.put("status", "error");
                root.put("message", "নাম ও ফোন নম্বর দুটোই প্রয়োজন।");
                return root.toString();
            }

            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                try {
                    ArrayList<ContentProviderOperation> ops = new ArrayList<ContentProviderOperation>();
                    ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                            .build());
                    ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                            .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                            .build());
                    ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                            .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanNum)
                            .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                            .build());
                    ctx.getContentResolver().applyBatch(ContactsContract.AUTHORITY, ops);
                    root.put("status", "saved");
                    root.put("name", cleanName);
                    root.put("phone_number", cleanNum);
                    root.put("message", cleanName + " (" + cleanNum + ") ফোনবুকে সেভ করা হয়েছে।");
                    return root.toString();
                } catch (Exception ignored) {
                }
            }

            if (!openEditorFallback) {
                root.put("status", "permission_needed");
                root.put("message", "WRITE_CONTACTS পারমিশন নেই।");
                return root.toString();
            }

            Intent intent = new Intent(ContactsContract.Intents.Insert.ACTION);
            intent.setType(ContactsContract.RawContacts.CONTENT_TYPE);
            intent.putExtra(ContactsContract.Intents.Insert.NAME, cleanName);
            intent.putExtra(ContactsContract.Intents.Insert.PHONE, cleanNum);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            root.put("status", "opened_editor");
            root.put("message", "কনট্যাক্ট সেভ স্ক্রিন খোলা হয়েছে।");
        } catch (Exception e) {
            try {
                root.put("status", "error");
                root.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return root.toString();
    }

    // =========================================================================
    // 2. CALL LOGS ("কে কখন কল করেছে")
    // =========================================================================
    public static String getCallLogsJson(Context ctx, String filterType, String query, int limit) {
        JSONObject root = new JSONObject();
        try {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
                root.put("status", "permission_needed");
                root.put("message", "কল লগ দেখার জন্য Call Log পারমিশন প্রয়োজন।");
                return root.toString();
            }

            String fType = filterType != null ? filterType.trim().toLowerCase(Locale.ROOT) : "all";
            String q = query != null ? query.trim() : "";
            String qDigits = convertBanglaDigitsToAscii(q).replaceAll("[\\s\\-()]+", "");
            int max = limit > 0 ? Math.min(limit, 30) : 12;

            JSONArray arr = new JSONArray();
            SimpleDateFormat fmt = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault());
            long now = System.currentTimeMillis();

            Cursor c = ctx.getContentResolver().query(
                    CallLog.Calls.CONTENT_URI,
                    new String[]{
                            CallLog.Calls.CACHED_NAME,
                            CallLog.Calls.NUMBER,
                            CallLog.Calls.TYPE,
                            CallLog.Calls.DATE,
                            CallLog.Calls.DURATION
                    },
                    null, null,
                    CallLog.Calls.DATE + " DESC"
            );
            if (c != null) {
                try {
                    while (c.moveToNext()) {
                        String name = c.getString(0);
                        String number = c.getString(1);
                        int type = c.getInt(2);
                        long dateMs = c.getLong(3);
                        long durSec = c.getLong(4);

                        if ("missed".equals(fType) && type != CallLog.Calls.MISSED_TYPE) continue;
                        if ("incoming".equals(fType) && type != CallLog.Calls.INCOMING_TYPE) continue;
                        if ("outgoing".equals(fType) && type != CallLog.Calls.OUTGOING_TYPE) continue;
                        if ("rejected".equals(fType) && type != CallLog.Calls.REJECTED_TYPE) continue;

                        if (!q.isEmpty()) {
                            String hay = (name != null ? name : "") + " " + (number != null ? number : "");
                            String cleanNum = number != null ? number.replaceAll("[\\s\\-()]+", "") : "";
                            boolean digitMatch = !qDigits.isEmpty() && cleanNum.contains(qDigits);
                            if (scoreFuzzyTextMatch(q, hay) <= 0 && !hay.contains(q) && !digitMatch) continue;
                        }

                        String typeLabel;
                        if (type == CallLog.Calls.INCOMING_TYPE) typeLabel = "Incoming";
                        else if (type == CallLog.Calls.OUTGOING_TYPE) typeLabel = "Outgoing";
                        else if (type == CallLog.Calls.MISSED_TYPE) typeLabel = "Missed";
                        else if (type == CallLog.Calls.REJECTED_TYPE) typeLabel = "Rejected";
                        else typeLabel = "Other";

                        JSONObject item = new JSONObject();
                        item.put("name", (name != null && !name.trim().isEmpty()) ? name.trim() : "Unknown");
                        item.put("number", number != null ? number : "");
                        item.put("type", typeLabel);
                        item.put("time", fmt.format(new Date(dateMs)));
                        item.put("ago", formatRelativeAgo(now - dateMs));
                        item.put("duration_sec", durSec);
                        arr.put(item);
                        if (arr.length() >= max) break;
                    }
                } finally {
                    c.close();
                }
            }

            root.put("status", "ok");
            root.put("count", arr.length());
            root.put("calls", arr);
            if (arr.length() == 0) {
                root.put("message", "এই ফিল্টারে কোনো কল লগ পাওয়া যায়নি।");
            }
        } catch (Exception e) {
            try {
                root.put("status", "error");
                root.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return root.toString();
    }

    private static String formatRelativeAgo(long diffMs) {
        if (diffMs < 60000L) return "এইমাত্র";
        long mins = diffMs / 60000L;
        if (mins < 60L) return mins + " মিনিট আগে";
        long hrs = mins / 60L;
        if (hrs < 24L) return hrs + " ঘণ্টা আগে";
        return (hrs / 24L) + " দিন আগে";
    }

    // =========================================================================
    // 3. DIRECT VOICE CALL + LOUD SPEAKERPHONE
    // =========================================================================
    public static String placeDirectCall(final Context ctx, String rawPhoneOrName, final boolean loudSpeaker) {
        if (ctx == null) return "Context unavailable";
        String target = rawPhoneOrName != null ? rawPhoneOrName.trim() : "";
        if (target.isEmpty()) return "ফোন নম্বর খালি।";

        String asciiTarget = convertBanglaDigitsToAscii(target);
        boolean hasLetters = asciiTarget.matches(".*[a-zA-Z\\u0980-\\u09FF].*");
        String digitsOnly = asciiTarget.replaceAll("[^0-9+*#]", "");
        String resolvedName = "";

        if (hasLetters || digitsOnly.length() < 3) {
            try {
                JSONObject res = new JSONObject(lookupContactsJson(ctx, target, 1));
                if ("permission_needed".equals(res.optString("status"))) {
                    return "নাম দিয়ে কল করার জন্য Contacts পারমিশন প্রয়োজন।";
                }
                JSONArray arr = res.optJSONArray("contacts");
                if (arr != null && arr.length() > 0) {
                    JSONObject first = arr.getJSONObject(0);
                    asciiTarget = convertBanglaDigitsToAscii(first.optString("phone_number", target));
                    resolvedName = first.optString("name", "");
                } else {
                    return "'" + target + "' নামে কোনো নম্বর ফোনবুকে পাওয়া যায়নি।";
                }
            } catch (Exception ignored) {
                return "'" + target + "' নম্বরটি খুঁজে পাওয়া যায়নি।";
            }
        }

        final String dialNumber = asciiTarget.replaceAll("[^0-9+*#]", "");
        if (dialNumber.isEmpty()) {
            return "সঠিক ফোন নম্বর পাওয়া যায়নি।";
        }

        final boolean hasCallPerm = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Intent callIntent;
                    if (hasCallPerm) {
                        callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(dialNumber, "+*#")));
                        if (loudSpeaker && Build.VERSION.SDK_INT >= 23) {
                            callIntent.putExtra(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true);
                        }
                    } else {
                        callIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(dialNumber, "+*#")));
                    }
                    callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(callIntent);

                    if (loudSpeaker && hasCallPerm) {
                        long[] delays = new long[]{900L, 1800L, 3000L};
                        for (long d : delays) {
                            mainHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    enableCallSpeakerphone(ctx);
                                }
                            }, d);
                        }
                    }
                } catch (Exception ignored) {}
            }
        });

        String label = !resolvedName.isEmpty() ? (resolvedName + " (" + dialNumber + ")") : dialNumber;
        if (!hasCallPerm) {
            return "সরাসরি কল দেওয়ার (CALL_PHONE) পারমিশন না থাকায় ডায়ালারে নম্বরটি তুলে দিয়েছি: " + label;
        }
        return loudSpeaker
                ? "লাউড স্পিকার সহ সরাসরি কল দেওয়া হয়েছে: " + label
                : "সরাসরি কল দেওয়া হয়েছে: " + label;
    }

    public static void enableCallSpeakerphone(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            am.setSpeakerphoneOn(true);
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    List<AudioDeviceInfo> devices = am.getAvailableCommunicationDevices();
                    if (devices != null) {
                        for (AudioDeviceInfo info : devices) {
                            if (info.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                                am.setCommunicationDevice(info);
                                break;
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }

    // =========================================================================
    // 4. WHATSAPP ADD / MESSAGE
    // =========================================================================
    public static String openWhatsAppChatOrAdd(Context ctx, String phoneOrName, String nameToSave, String messageText, boolean saveContactFirst) {
        return openWhatsAppChatOrAdd(ctx, phoneOrName, nameToSave, messageText, saveContactFirst, false);
    }

    public static String openWhatsAppChatOrAdd(Context ctx, String phoneOrName, String nameToSave, String messageText, boolean saveContactFirst, boolean autoSend) {
        try {
            String raw = phoneOrName != null ? phoneOrName.trim() : "";
            String resolvedNum = raw;
            String asciiRaw = convertBanglaDigitsToAscii(raw);
            boolean hasLetters = asciiRaw.matches(".*[a-zA-Z\\u0980-\\u09FF].*");

            if ((hasLetters || asciiRaw.replaceAll("[^0-9]", "").length() < 5) && !raw.isEmpty()) {
                JSONObject cRes = new JSONObject(lookupContactsJson(ctx, raw, 1));
                JSONArray arr = cRes.optJSONArray("contacts");
                if (arr != null && arr.length() > 0) {
                    resolvedNum = arr.getJSONObject(0).optString("phone_number", raw);
                    if (nameToSave == null || nameToSave.isEmpty()) {
                        nameToSave = arr.getJSONObject(0).optString("name", raw);
                    }
                }
            }

            String normalized = normalizeBangladeshOrIntlPhone(resolvedNum);
            if (normalized.isEmpty()) {
                return "WhatsApp-এর জন্য সঠিক ফোন নম্বর পাওয়া যায়নি।";
            }

            String extraNote = "";
            if (saveContactFirst && nameToSave != null && !nameToSave.trim().isEmpty()) {
                JSONObject saveRes = new JSONObject(saveNewContactInternal(ctx, nameToSave.trim(), normalized, false));
                if (!"saved".equals(saveRes.optString("status"))) {
                    extraNote = " (নোট: Contacts Write পারমিশন না থাকায় নম্বরটি স্বয়ংক্রিয়ভাবে সেভ করা যায়নি)";
                }
            }

            String digitsForWa = normalized.replace("+", "");
            String url = "https://api.whatsapp.com/send?phone=" + digitsForWa;
            if (messageText != null && !messageText.trim().isEmpty()) {
                url += "&text=" + URLEncoder.encode(messageText.trim(), "UTF-8");
            }

            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PackageManager pm = ctx.getPackageManager();
            if (isPackageInstalled(pm, "com.whatsapp")) {
                intent.setPackage("com.whatsapp");
            } else if (isPackageInstalled(pm, "com.whatsapp.w4b")) {
                intent.setPackage("com.whatsapp.w4b");
            }
            ctx.startActivity(intent);
            if (autoSend && messageText != null && !messageText.trim().isEmpty()) {
                if (LiyaAccessibilityService.isServiceEnabled(ctx)) {
                    LiyaAccessibilityService.scheduleAutoSendWhatsApp();
                    return "WhatsApp চ্যাট খোলা হয়েছে এবং স্বয়ংক্রিয়ভাবে মেসেজ পাঠানো হচ্ছে: " + normalized + extraNote;
                }
                return "WhatsApp চ্যাট খোলা হয়েছে (" + normalized + "), তবে Auto-Send করতে Accessibility -> Liya Baby অন করুন।" + extraNote;
            }
            return "WhatsApp চ্যাট খোলা হয়েছে: " + normalized + extraNote;
        } catch (Exception e) {
            return "WhatsApp খোলা যায়নি: " + e.getMessage();
        }
    }

    private static String normalizeBangladeshOrIntlPhone(String raw) {
        if (raw == null) return "";
        String cleaned = convertBanglaDigitsToAscii(raw).replaceAll("[^0-9+]", "");
        if (cleaned.startsWith("00")) cleaned = "+" + cleaned.substring(2);
        if (cleaned.startsWith("01") && cleaned.length() == 11) {
            cleaned = "+88" + cleaned;
        } else if (cleaned.startsWith("8801") && !cleaned.startsWith("+")) {
            cleaned = "+" + cleaned;
        }
        return cleaned;
    }

    private static boolean isPackageInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // =========================================================================
    // 5. PHONE TOGGLES & LIVE DEVICE STATUS ("ফোনের কী কী অন/অফ আছে")
    // =========================================================================
    public static String getPhoneStatusJson(Context ctx, boolean torchKnownOn) {
        JSONObject root = new JSONObject();
        try {
            boolean wifiOn = false;
            try {
                WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                wifiOn = wm != null && wm.isWifiEnabled();
            } catch (Exception ignored) {}

            String btStatus = "OFF";
            try {
                boolean hasBtPerm = Build.VERSION.SDK_INT < 31
                        || ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
                if (!hasBtPerm) {
                    btStatus = "UNKNOWN (permission_needed)";
                } else {
                    BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
                    btStatus = (ba != null && ba.isEnabled()) ? "ON" : "OFF";
                }
            } catch (Exception ignored) {}

            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            int ringerMode = am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
            String ringerStr = ringerMode == AudioManager.RINGER_MODE_SILENT ? "silent"
                    : (ringerMode == AudioManager.RINGER_MODE_VIBRATE ? "vibrate" : "normal");

            int mediaPct = 0;
            if (am != null) {
                int maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                if (maxVol > 0) mediaPct = Math.round((curVol * 100f) / maxVol);
            }

            boolean locationOn = false;
            try {
                LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
                if (lm != null) {
                    if (Build.VERSION.SDK_INT >= 28) locationOn = lm.isLocationEnabled();
                    else locationOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
                }
            } catch (Exception ignored) {}

            boolean dndOn = false;
            try {
                NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && Build.VERSION.SDK_INT >= 23) {
                    dndOn = nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
                }
            } catch (Exception ignored) {}

            boolean airplaneOn = Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
            boolean autoRotate = Settings.System.getInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;

            int batteryPct = -1;
            boolean charging = false;
            try {
                BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
                if (bm != null) {
                    batteryPct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                    charging = bm.isCharging();
                }
            } catch (Exception ignored) {}

            boolean mobileDataOn = false;
            String activeNet = "NONE";
            try {
                ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
                boolean hasCellularTransport = false;
                boolean hasWifiTransport = false;
                if (cm != null) {
                    if (Build.VERSION.SDK_INT >= 23) {
                        Network activeNetObj = cm.getActiveNetwork();
                        if (activeNetObj != null) {
                            NetworkCapabilities caps = cm.getNetworkCapabilities(activeNetObj);
                            if (caps != null) {
                                hasCellularTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
                                hasWifiTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                            }
                        }
                    } else {
                        NetworkInfo ni = cm.getActiveNetworkInfo();
                        if (ni != null && ni.isConnected()) {
                            hasCellularTransport = ni.getType() == ConnectivityManager.TYPE_MOBILE;
                            hasWifiTransport = ni.getType() == ConnectivityManager.TYPE_WIFI;
                        }
                    }
                }
                if (hasWifiTransport) activeNet = "WIFI";
                else if (hasCellularTransport) activeNet = "MOBILE_DATA";

                int dataGlobal = Settings.Global.getInt(ctx.getContentResolver(), "mobile_data", -1);
                int dataSim1 = Settings.Global.getInt(ctx.getContentResolver(), "mobile_data1", -1);
                int dataSim2 = Settings.Global.getInt(ctx.getContentResolver(), "mobile_data2", -1);
                boolean settingEnabled = (dataGlobal == 1) || (dataSim1 == 1) || (dataSim2 == 1);

                boolean telEnabled = false;
                try {
                    if (Build.VERSION.SDK_INT >= 26) {
                        TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
                        if (tm != null && ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                            telEnabled = tm.isDataEnabled();
                        }
                    }
                } catch (Exception ignored) {}

                mobileDataOn = hasCellularTransport || settingEnabled || telEnabled;
            } catch (Exception ignored) {}

            boolean mediaPlaying = am != null && am.isMusicActive();

            root.put("wifi", wifiOn ? "ON" : "OFF");
            root.put("mobile_data", mobileDataOn ? "ON" : "OFF");
            root.put("active_network", activeNet);
            root.put("music_or_video_playing", mediaPlaying);
            root.put("bluetooth", btStatus);
            root.put("flashlight", torchKnownOn ? "ON" : "OFF");
            root.put("location", locationOn ? "ON" : "OFF");
            root.put("ringer_mode", ringerStr);
            root.put("media_volume_percent", mediaPct);
            root.put("do_not_disturb", dndOn ? "ON" : "OFF");
            root.put("airplane_mode", airplaneOn ? "ON" : "OFF");
            root.put("auto_rotate", autoRotate ? "ON" : "OFF");
            root.put("battery_percent", batteryPct);
            root.put("charging", charging);
            int brightnessPct = -1;
            try {
                int rawBr = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, -1);
                if (rawBr >= 0) brightnessPct = Math.round((rawBr / 255f) * 100f);
            } catch (Exception ignored) {}

            long ramTotalMb = -1L, ramAvailMb = -1L;
            try {
                ActivityManager amMem = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                if (amMem != null) {
                    ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                    amMem.getMemoryInfo(mi);
                    ramTotalMb = mi.totalMem / (1024L * 1024L);
                    ramAvailMb = mi.availMem / (1024L * 1024L);
                }
            } catch (Exception ignored) {}

            double storageTotalGb = -1, storageFreeGb = -1;
            try {
                StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
                double bytesTotal = (double) sf.getBlockCountLong() * sf.getBlockSizeLong();
                double bytesFree = (double) sf.getAvailableBlocksLong() * sf.getBlockSizeLong();
                storageTotalGb = Math.round((bytesTotal / (1024.0 * 1024.0 * 1024.0)) * 10.0) / 10.0;
                storageFreeGb = Math.round((bytesFree / (1024.0 * 1024.0 * 1024.0)) * 10.0) / 10.0;
            } catch (Exception ignored) {}

            root.put("screen_brightness_percent", brightnessPct);
            root.put("ram_available_mb", ramAvailMb);
            root.put("ram_total_mb", ramTotalMb);
            root.put("storage_free_gb", storageFreeGb);
            root.put("storage_total_gb", storageTotalGb);
            root.put("notification_reader_enabled", LiyaNotificationListenerService.isServiceEnabled(ctx));
            root.put("accessibility_service_enabled", LiyaAccessibilityService.isServiceEnabled(ctx));
        } catch (Exception e) {
            try { root.put("error", e.getMessage()); } catch (Exception ignored) {}
        }
        return root.toString();
    }

    public static String applyPhoneSettingToggle(Context ctx, String feature, String action, int value) {
        String f = feature != null ? feature.trim().toLowerCase(Locale.ROOT) : "";
        String a = action != null ? action.trim().toLowerCase(Locale.ROOT) : "toggle";
        boolean wantOn = "on".equals(a) || "enable".equals(a) || "true".equals(a);
        boolean wantOff = "off".equals(a) || "disable".equals(a) || "false".equals(a);

        try {
            if (f.contains("wifi") || f.contains("ওয়াইফাই")) {
                WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (Build.VERSION.SDK_INT < 29 && wm != null) {
                    boolean target = wantOn || (!wantOff && !wm.isWifiEnabled());
                    wm.setWifiEnabled(target);
                    return target ? "Wi-Fi অন করা হয়েছে।" : "Wi-Fi অফ করা হয়েছে।";
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    if (LiyaAccessibilityService.isServiceEnabled(ctx)) {
                        String tileRes = LiyaAccessibilityService.toggleQuickSettingsTile(ctx, "wifi", a);
                        if (tileRes != null) return tileRes;
                    }
                    Intent panel = new Intent(Settings.Panel.ACTION_WIFI);
                    panel.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(panel);
                    return "Wi-Fi প্যানেল খুলে দিয়েছি। ডাইরেক্ট অন/অফ করতে Accessibility -> Liya Baby অন করুন।";
                }
            }

            if (f.contains("brightness") || f.contains("ব্রাইটনেস") || f.contains("আলো")) {
                int targetPct = value >= 0 ? value : (wantOn ? 85 : (wantOff ? 15 : 50));
                return setScreenBrightness(ctx, targetPct);
            }

            if (f.contains("hotspot") || f.contains("হটস্পট")) {
                if (LiyaAccessibilityService.isServiceEnabled(ctx)) {
                    String tileRes = LiyaAccessibilityService.toggleQuickSettingsTile(ctx, "hotspot", a);
                    if (tileRes != null) return tileRes;
                }
            }

            if (f.contains("data") || f.contains("internet") || f.contains("ডেটা") || f.contains("নেট")) {
                if (LiyaAccessibilityService.isServiceEnabled(ctx)) {
                    String tileRes = LiyaAccessibilityService.toggleQuickSettingsTile(ctx, "mobile data", a);
                    if (tileRes != null) return tileRes;
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    Intent panel = new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY);
                    panel.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(panel);
                    return "Internet/Mobile Data কুইক প্যানেল খোলা হয়েছে।";
                }
                Intent s = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(s);
                return "মোবাইল ডেটা ও নেটওয়ার্ক সেটিংস খোলা হয়েছে।";
            }

            if (f.contains("bluetooth") || f.contains("ব্লুটুথ")) {
                try {
                    BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
                    if (ba != null && Build.VERSION.SDK_INT < 33) {
                        boolean hasPerm = Build.VERSION.SDK_INT < 31
                                || ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
                        if (hasPerm) {
                            boolean target = wantOn || (!wantOff && !ba.isEnabled());
                            if (target) ba.enable(); else ba.disable();
                            return target ? "Bluetooth অন করা হয়েছে।" : "Bluetooth অফ করা হয়েছে।";
                        }
                    }
                } catch (Exception ignored) {}
                if (LiyaAccessibilityService.isServiceEnabled(ctx)) {
                    String tileRes = LiyaAccessibilityService.toggleQuickSettingsTile(ctx, "bluetooth", a);
                    if (tileRes != null) return tileRes;
                }
                Intent bt = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                bt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(bt);
                return "Bluetooth সেটিংস খোলা হয়েছে।";
            }

            if (f.contains("volume") || f.contains("sound") || f.contains("ভলিউম") || f.contains("সাউন্ড")) {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    int stream = (f.contains("ring") || f.contains("রিং")) ? AudioManager.STREAM_RING : AudioManager.STREAM_MUSIC;
                    String streamLabel = (stream == AudioManager.STREAM_RING) ? "রিং ভলিউম" : "মিডিয়া ভলিউম";
                    int max = am.getStreamMaxVolume(stream);

                    boolean isStepAction = "up".equals(a) || "down".equals(a) || "raise".equals(a) || "lower".equals(a) || wantOn || wantOff;
                    if (value >= 0 && ("set".equals(a) || !isStepAction)) {
                        int pct = Math.max(0, Math.min(100, value));
                        int target = Math.round((pct / 100f) * max);
                        am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI);
                        return streamLabel + " " + pct + "% করা হয়েছে।";
                    }
                    if ("up".equals(a) || "raise".equals(a) || wantOn) {
                        am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                        return streamLabel + " বাড়ানো হয়েছে।";
                    } else if ("down".equals(a) || "lower".equals(a) || wantOff) {
                        am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                        return streamLabel + " কমানো হয়েছে।";
                    }
                }
            }

            if (f.contains("silent") || f.contains("vibrate") || f.contains("ringer") || f.contains("ring") || f.contains("সাইলেন্ট") || f.contains("ভাইব্রেট")) {
                AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    if (f.contains("vibrate") || f.contains("ভাইব্রেট")) {
                        if (wantOff) {
                            if (am.getRingerMode() == AudioManager.RINGER_MODE_SILENT && !hasDndAccess(ctx)) {
                                openDndAccessSettings(ctx);
                                return "Silent থেকে বের হতে Do Not Disturb Access পারমিশন প্রয়োজন—সেটিংস খুলে দিয়েছি।";
                            }
                            am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
                            return "Vibrate অফ করে Normal রিং মোডে সেট করা হয়েছে।";
                        }
                        am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
                        return "ফোন Vibrate মোডে সেট করা হয়েছে।";
                    }

                    if (Build.VERSION.SDK_INT >= 24 && !hasDndAccess(ctx)) {
                        openDndAccessSettings(ctx);
                        return "ফোন Silent/Normal পরিবর্তন করতে Do Not Disturb Access পারমিশন প্রয়োজন—সেটিংস খুলে দিয়েছি।";
                    }

                    if (f.contains("silent") || f.contains("সাইলেন্ট")) {
                        boolean currentlySilent = am.getRingerMode() == AudioManager.RINGER_MODE_SILENT;
                        boolean goSilent = wantOn || (!wantOff && !currentlySilent);
                        am.setRingerMode(goSilent ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL);
                        return goSilent ? "ফোন Silent মোডে সেট করা হয়েছে।" : "Silent মোড অফ করে Normal করা হয়েছে।";
                    } else {
                        am.setRingerMode(wantOff ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL);
                        return wantOff ? "ফোন Silent করা হয়েছে।" : "ফোন Normal রিং মোডে সেট করা হয়েছে।";
                    }
                }
            }

            if (f.contains("rotate") || f.contains("রোটেট")) {
                if (Build.VERSION.SDK_INT >= 23 && Settings.System.canWrite(ctx)) {
                    int cur = Settings.System.getInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
                    int next = wantOn ? 1 : (wantOff ? 0 : (cur == 1 ? 0 : 1));
                    Settings.System.putInt(ctx.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, next);
                    return next == 1 ? "Auto-Rotate অন করা হয়েছে।" : "Auto-Rotate অফ করা হয়েছে।";
                }
                Intent s = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(s);
                return "Display সেটিংস খোলা হয়েছে।";
            }

            if (f.contains("location") || f.contains("gps") || f.contains("লোকেশন")) {
                if (LiyaAccessibilityService.isServiceEnabled(ctx)) {
                    String tileRes = LiyaAccessibilityService.toggleQuickSettingsTile(ctx, "location", a);
                    if (tileRes != null) return tileRes;
                }
                Intent s = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(s);
                return "Location সেটিংস খোলা হয়েছে।";
            }

            if (f.contains("airplane") || f.contains("flight") || f.contains("ফ্লাইট")) {
                if (LiyaAccessibilityService.isServiceEnabled(ctx)) {
                    String tileRes = LiyaAccessibilityService.toggleQuickSettingsTile(ctx, "airplane", a);
                    if (tileRes != null) return tileRes;
                }
                Intent s = new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(s);
                return "Airplane Mode সেটিংস খোলা হয়েছে।";
            }

            if (f.contains("dnd") || f.contains("disturb")) {
                if (Build.VERSION.SDK_INT >= 23 && hasDndAccess(ctx)) {
                    NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null) {
                        boolean isDnd = nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
                        boolean targetDnd = wantOn || (!wantOff && !isDnd);
                        nm.setInterruptionFilter(targetDnd
                                ? NotificationManager.INTERRUPTION_FILTER_PRIORITY
                                : NotificationManager.INTERRUPTION_FILTER_ALL);
                        return targetDnd ? "Do Not Disturb অন করা হয়েছে।" : "Do Not Disturb অফ করা হয়েছে।";
                    }
                }
                Intent s = new Intent(Settings.ACTION_SOUND_SETTINGS);
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(s);
                return "Sound ও Do Not Disturb সেটিংস খোলা হয়েছে।";
            }

            Intent fallback = new Intent(Settings.ACTION_SETTINGS);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(fallback);
            return "সেটিংস খোলা হয়েছে।";
        } catch (Exception e) {
            return "সেটিং পরিবর্তন করা যায়নি: " + e.getMessage();
        }
    }

    private static boolean hasDndAccess(Context ctx) {
        if (Build.VERSION.SDK_INT < 23) return true;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationPolicyAccessGranted();
    }

    private static void openDndAccessSettings(Context ctx) {
        if (Build.VERSION.SDK_INT >= 23) {
            Intent policyIntent = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
            policyIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(policyIntent);
        }
    }

    // =========================================================================
    // 6. YOUTUBE & YOUTUBE MUSIC DIRECT SONG FINDER & PLAYER
    // =========================================================================
    public static void playYouTubeOrMusicAsync(final Context ctx, String query, final boolean preferYtMusic, final AsyncResultCallback callback) {
        final String cleanQ = query != null ? query.trim() : "";
        if (cleanQ.isEmpty()) {
            if (callback != null) callback.onResult("ইউটিউবে কী গান বা ভিডিও খুঁজবো তা বলেননি।");
            return;
        }
        final Context appCtx = ctx.getApplicationContext();
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final String result = playYouTubeOrMusicSync(appCtx, cleanQ, preferYtMusic);
                if (callback != null) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onResult(result);
                        }
                    });
                }
            }
        });
    }

    public static String playYouTubeOrMusic(final Context ctx, String query, final boolean preferYtMusic) {
        final String cleanQ = query != null ? query.trim() : "";
        if (cleanQ.isEmpty()) {
            return "ইউটিউবে কী গান বা ভিডিও খুঁজবো তা বলেননি।";
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            final Context appCtx = ctx.getApplicationContext();
            bgExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    playYouTubeOrMusicSync(appCtx, cleanQ, preferYtMusic);
                }
            });
            return (preferYtMusic ? "YouTube Music" : "YouTube") + "-এ '" + cleanQ + "' খুঁজে চালু করা হচ্ছে...";
        }

        return playYouTubeOrMusicSync(ctx, cleanQ, preferYtMusic);
    }

    private static String playYouTubeOrMusicSync(Context ctx, String cleanQ, boolean preferYtMusic) {
        PackageManager pm = ctx.getPackageManager();
        String ytPkg = "com.google.android.youtube";
        String ytmPkg = "com.google.android.apps.youtube.music";
        boolean hasYt = isPackageInstalled(pm, ytPkg);
        boolean hasYtm = isPackageInstalled(pm, ytmPkg);

        String videoId = fetchTopYouTubeVideoId(cleanQ);

        if (preferYtMusic && hasYtm) {
            try {
                if (videoId != null) {
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/watch?v=" + videoId));
                    i.setPackage(ytmPkg);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                    return "STARTED: YouTube Music-এ '" + cleanQ + "' চালু হয়েছে। (Say ONE very short confirmation only. Do NOT repeat.)";
                }
                Intent searchPlay = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
                searchPlay.setPackage(ytmPkg);
                searchPlay.putExtra(SearchManager.QUERY, cleanQ);
                searchPlay.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio");
                searchPlay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(searchPlay);
                return "YouTube Music-এ '" + cleanQ + "' খুঁজে চালু করছি।";
            } catch (Exception ignored) {
            }
        }

        try {
            if (videoId != null) {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + videoId));
                if (hasYt) i.setPackage(ytPkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return "STARTED: YouTube-এ '" + cleanQ + "' চালু হয়েছে। (Say ONE very short confirmation only. Do NOT repeat.)";
            }

            String searchUrl = (preferYtMusic ? "https://music.youtube.com/search?q=" : "https://www.youtube.com/results?search_query=")
                    + URLEncoder.encode(cleanQ, "UTF-8");
            Intent fallback = new Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl));
            if (preferYtMusic && hasYtm) fallback.setPackage(ytmPkg);
            else if (hasYt) fallback.setPackage(ytPkg);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(fallback);
            return (preferYtMusic ? "YouTube Music" : "YouTube") + "-এ '" + cleanQ + "' সার্চ করা হয়েছে।";
        } catch (Exception e) {
            return "YouTube চালু করতে সমস্যা হয়েছে: " + e.getMessage();
        }
    }

    private static String fetchTopYouTubeVideoId(String query) {
        try {
            if (ytHttpClient == null) {
                synchronized (LiyaPhoneToolsHelper.class) {
                    if (ytHttpClient == null) {
                        ytHttpClient = new OkHttpClient.Builder()
                                .connectTimeout(5, TimeUnit.SECONDS)
                                .readTimeout(6, TimeUnit.SECONDS)
                                .build();
                    }
                }
            }

            // 1. Primary: Official YouTube Data API v3 (uses com.ai.app.my restricted key or Firebase override)
            String apiKey = activeYouTubeApiKey;
            if (apiKey != null && !apiKey.trim().isEmpty()) {
                try {
                    String apiUrl = "https://www.googleapis.com/youtube/v3/search?part=id&type=video&maxResults=1&q="
                            + URLEncoder.encode(query, "UTF-8") + "&key=" + URLEncoder.encode(apiKey.trim(), "UTF-8");
                    Request apiReq = new Request.Builder()
                            .url(apiUrl)
                            .header("X-Android-Package", "com.ai.app.my")
                            .build();
                    Response apiResp = ytHttpClient.newCall(apiReq).execute();
                    try {
                        if (apiResp.isSuccessful() && apiResp.body() != null) {
                            JSONObject root = new JSONObject(apiResp.body().string());
                            JSONArray items = root.optJSONArray("items");
                            if (items != null && items.length() > 0) {
                                JSONObject idObj = items.getJSONObject(0).optJSONObject("id");
                                if (idObj != null) {
                                    String vid = idObj.optString("videoId", "");
                                    if (!vid.isEmpty()) return vid;
                                }
                            }
                        }
                    } finally {
                        apiResp.close();
                    }
                } catch (Exception ignored) {}
            }

            // 2. Fallback: HTML scrape if API quota is exceeded or network rejects key
            String url = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query, "UTF-8");
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")
                    .header("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                    .build();
            Response resp = ytHttpClient.newCall(req).execute();
            try {
                if (resp.isSuccessful() && resp.body() != null) {
                    String html = resp.body().string();
                    Matcher organic = Pattern.compile("\"videoRenderer\"\\s*:\\s*\\{\\s*\"videoId\"\\s*:\\s*\"([a-zA-Z0-9_-]{11})\"").matcher(html);
                    if (organic.find()) {
                        return organic.group(1);
                    }
                    Matcher fallback = Pattern.compile("\"videoId\"\\s*:\\s*\"([a-zA-Z0-9_-]{11})\"").matcher(html);
                    if (fallback.find()) {
                        return fallback.group(1);
                    }
                }
            } finally {
                resp.close();
            }
        } catch (Exception ignored) {}
        return null;
    }

    // =========================================================================
    // 7. BRIGHTNESS, SMS READ/SEND, ALARM & TIMER
    // =========================================================================
    public static String setScreenBrightness(Context ctx, int percent) {
        try {
            int clamped = Math.max(1, Math.min(100, percent));
            if (Build.VERSION.SDK_INT >= 23 && !Settings.System.canWrite(ctx)) {
                Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                i.setData(Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return "ব্রাইটনেস পরিবর্তন করতে Modify System Settings পারমিশন দিন—সেটিংস খুলে দিয়েছি।";
            }
            Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            int val255 = Math.max(1, Math.min(255, Math.round((clamped / 100f) * 255f)));
            Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, val255);
            return "স্ক্রিনের ব্রাইটনেস " + clamped + "% করা হয়েছে।";
        } catch (Exception e) {
            return "ব্রাইটনেস পরিবর্তন করা যায়নি: " + e.getMessage();
        }
    }

    public static String readSmsMessagesJson(Context ctx, String filterQuery, int limit) {
        JSONObject root = new JSONObject();
        JSONArray arr = new JSONArray();
        try {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
                root.put("status", "permission_required");
                root.put("message", "SMS পড়ার পারমিশন (READ_SMS) দেওয়া নেই।");
                root.put("messages", arr);
                return root.toString();
            }
            int max = limit > 0 ? Math.min(limit, 25) : 10;
            String q = filterQuery != null ? filterQuery.trim().toLowerCase(Locale.ROOT) : "";
            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM hh:mm a", Locale.US);
            ContentResolver cr = ctx.getContentResolver();
            Cursor c = cr.query(Uri.parse("content://sms/inbox"),
                    new String[]{"address", "body", "date"}, null, null, "date DESC");
            if (c != null) {
                try {
                    while (c.moveToNext() && arr.length() < max) {
                        String addr = c.getString(0);
                        String body = c.getString(1);
                        long dt = c.getLong(2);
                        String hay = ((addr != null ? addr : "") + " " + (body != null ? body : "")).toLowerCase(Locale.ROOT);
                        if (!q.isEmpty() && !hay.contains(q)) continue;
                        JSONObject o = new JSONObject();
                        o.put("sender", addr != null ? addr : "");
                        o.put("body", body != null ? body : "");
                        o.put("time", sdf.format(new Date(dt)));
                        arr.put(o);
                    }
                } finally {
                    c.close();
                }
            }
            root.put("status", "ok");
            root.put("count", arr.length());
            root.put("messages", arr);
        } catch (Exception e) {
            try { root.put("error", e.getMessage()); } catch (Exception ignored) {}
        }
        return root.toString();
    }

    public static String sendDirectSms(Context ctx, String phoneOrName, String messageText) {
        try {
            if (messageText == null || messageText.trim().isEmpty()) {
                return "SMS-এ কী লিখব তা বলেননি।";
            }
            String raw = phoneOrName != null ? phoneOrName.trim() : "";
            String resolvedNum = raw;
            String asciiRaw = convertBanglaDigitsToAscii(raw);
            boolean hasLetters = asciiRaw.matches(".*[a-zA-Z\u0980-\u09FF].*");
            if ((hasLetters || asciiRaw.replaceAll("[^0-9]", "").length() < 4) && !raw.isEmpty()) {
                JSONObject cRes = new JSONObject(lookupContactsJson(ctx, raw, 1));
                JSONArray arr = cRes.optJSONArray("contacts");
                if (arr != null && arr.length() > 0) {
                    resolvedNum = arr.getJSONObject(0).optString("phone_number", raw);
                }
            }
            resolvedNum = convertBanglaDigitsToAscii(resolvedNum).replaceAll("[^0-9+]", "");
            if (resolvedNum.isEmpty()) return "সঠিক ফোন নম্বর পাওয়া যায়নি।";

            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                SmsManager sm = SmsManager.getDefault();
                ArrayList<String> parts = sm.divideMessage(messageText.trim());
                if (parts != null && parts.size() > 1) {
                    sm.sendMultipartTextMessage(resolvedNum, null, parts, null, null);
                } else {
                    sm.sendTextMessage(resolvedNum, null, messageText.trim(), null, null);
                }
                return resolvedNum + " নম্বরে SMS পাঠানো হয়েছে: " + messageText.trim();
            }

            Intent fallback = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + resolvedNum));
            fallback.putExtra("sms_body", messageText.trim());
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(fallback);
            return "SEND_SMS পারমিশন না থাকায় SMS অ্যাপ খুলে মেসেজ লিখে দিয়েছি।";
        } catch (Exception e) {
            return "SMS পাঠানো যায়নি: " + e.getMessage();
        }
    }

    public static String setAlarm(Context ctx, int hour24, int minute, String label) {
        try {
            int h = Math.max(0, Math.min(23, hour24));
            int m = Math.max(0, Math.min(59, minute));
            Intent i = new Intent(AlarmClock.ACTION_SET_ALARM);
            i.putExtra(AlarmClock.EXTRA_HOUR, h);
            i.putExtra(AlarmClock.EXTRA_MINUTES, m);
            i.putExtra(AlarmClock.EXTRA_MESSAGE, (label != null && !label.trim().isEmpty()) ? label.trim() : "Liya Baby Alarm");
            i.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return String.format(Locale.US, "%02d:%02d-এ অ্যালার্ম সেট করা হয়েছে।", h, m);
        } catch (Exception e) {
            return "অ্যালার্ম সেট করা যায়নি: " + e.getMessage();
        }
    }

    public static String setTimer(Context ctx, int seconds, String label) {
        try {
            int sec = Math.max(1, seconds);
            Intent i = new Intent(AlarmClock.ACTION_SET_TIMER);
            i.putExtra(AlarmClock.EXTRA_LENGTH, sec);
            i.putExtra(AlarmClock.EXTRA_MESSAGE, (label != null && !label.trim().isEmpty()) ? label.trim() : "Liya Baby Timer");
            i.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return sec + " সেকেন্ডের টাইমার চালু করা হয়েছে।";
        } catch (Exception e) {
            return "টাইমার চালু করা যায়নি: " + e.getMessage();
        }
    }

    // =========================================================================
    // 8. UNIVERSAL MEDIA PLAYBACK CONTROL (YouTube, YT Music, Spotify, NexFile)
    // =========================================================================
    public static String controlMediaPlayback(Context ctx, String command) {
        if (ctx == null) return "Context unavailable";
        String c = command != null ? command.trim().toLowerCase(Locale.ROOT) : "play_pause";
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return "AudioManager unavailable";

            int keyCode;
            String label;
            if (c.contains("pause") || c.contains("থামাও") || c.contains("পজ")) {
                keyCode = KeyEvent.KEYCODE_MEDIA_PAUSE;
                label = "Paused media";
            } else if (c.contains("stop") || c.contains("অফ") || c.contains("বন্ধ")) {
                keyCode = KeyEvent.KEYCODE_MEDIA_STOP;
                label = "Stopped media";
            } else if (c.contains("next") || c.contains("skip") || c.contains("পরের") || c.contains("চেঞ্জ")) {
                keyCode = KeyEvent.KEYCODE_MEDIA_NEXT;
                label = "Skipped to next track/video";
            } else if (c.contains("prev") || c.contains("back") || c.contains("আগের")) {
                keyCode = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
                label = "Went to previous track/video";
            } else if (c.contains("play") || c.contains("resume") || c.contains("চালাও")) {
                keyCode = KeyEvent.KEYCODE_MEDIA_PLAY;
                label = "Resumed media";
            } else {
                keyCode = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                label = "Toggled play/pause";
            }

            long eventTime = android.os.SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0));

            if (c.contains("stop") && am.isMusicActive()) {
                am.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
            }

            return "DONE: " + label + ". (Confirm briefly ONCE.)";
        } catch (Exception e) {
            return "Media control error: " + e.getMessage();
        }
    }
}
