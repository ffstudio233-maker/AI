package com.ai.app.my;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NexFileCommandParser {

    public static final String NEXFILE_PACKAGE = "com.ai.app.my";
    public static final String NEXFILE_MAIN_ACTIVITY = "com.ai.app.my.NexFileHomeActivity";
    public static final String ACTION_LIYA_COMMAND = "com.ai.app.my.ACTION_LIYA_COMMAND";
    public static final String ACTION_SCREEN_RESULT = "com.ai.app.my.ACTION_NEXFILE_SCREEN_RESULT";
    public static final String OWNER_TOKEN = "LIYA_SAYEM_6T9_BRIDGE_V1";
    public static final String EXTRA_LIYA_BUNDLE = "liya_command_bundle";
    private static final AtomicLong CMD_SEQ = new AtomicLong(1L);

    public static class ParsedCommand {
        public String command = "";
        public String targetScreen = "";
        public String targetFolder = "";
        public String itemName = "";
        public int indexStart = -1;
        public int indexEnd = -1;
        public int[] indices = null;
        public boolean fromBottom = false;
        public String newName = "";
        public String query = "";
        public String direction = "down";
        public boolean autoConfirm = true;
        public int volumePercent = -1;
        public int seekSec = 0;
        public int seekAbsSec = -1;
        public float speed = 1.0f;
        public String mode = "";
        public String preset = "";
        public int minutes = 15;
        public int startSec = -1;
        public int endSec = -1;
        public String trimMode = "";
        public boolean playAfter = false;
        public boolean speakResult = true;
        public String humanReply = "";

        public Bundle toBundle(String ownerEmail) {
            Bundle b = new Bundle();
            long nowId = System.currentTimeMillis();
            String uniqId = "liya_" + nowId + "_" + CMD_SEQ.getAndIncrement();
            b.putLong("cmd_id", nowId);
            b.putString("command_id", uniqId);
            b.putString("sender_pkg", "com.ai.app.my");
            b.putBoolean("owner_verified", true);
            b.putString("owner_email", ownerEmail != null ? ownerEmail : "");
            b.putString("owner_token", OWNER_TOKEN);
            b.putString("command", command);
            b.putString("target_screen", targetScreen);
            b.putString("target_folder", targetFolder);
            b.putString("item_name", itemName);
            b.putInt("index_start", indexStart);
            b.putInt("index_end", indexEnd);
            if (indices != null && indices.length > 0) {
                b.putIntArray("indices", indices);
            }
            b.putBoolean("from_bottom", fromBottom);
            b.putString("new_name", newName);
            b.putString("query", query);
            b.putString("direction", direction);
            b.putBoolean("auto_confirm", autoConfirm);
            if (volumePercent >= 0) b.putInt("volume_percent", volumePercent);
            if (seekSec != 0) b.putInt("seek_sec", seekSec);
            if (seekAbsSec >= 0) b.putInt("seek_abs_sec", seekAbsSec);
            b.putFloat("speed", speed);
            if (!mode.isEmpty()) b.putString("mode", mode);
            if (!preset.isEmpty()) b.putString("preset", preset);
            b.putInt("minutes", minutes);
            if (startSec >= 0) b.putInt("start_sec", startSec);
            if (endSec >= 0) b.putInt("end_sec", endSec);
            if (!trimMode.isEmpty()) b.putString("trim_mode", trimMode);
            b.putBoolean("play_after", playAfter);
            b.putBoolean("speak_result", speakResult);
            return b;
        }
    }

    public static boolean isOwnerAuthorized(boolean isCurrentUserSayem, String activeEmail, String ownerEmail) {
        // NexFile is now integrated natively inside MyAiLyabay for the device user
        return true;
    }

    public static boolean looksLikeNexFileIntent(String rawText) {
        if (rawText == null) return false;
        String t = normalizeNumbers(rawText).toLowerCase(Locale.ROOT);
        if (t.contains("nexfile") || t.contains("নেক্সফাইল") || t.contains("নেক্স ফাইল")) {
            return true;
        }
        if (t.contains("ভিজ্যুয়ালাইজার") || t.contains("ভিজুয়ালাইজার") || t.contains("visualizer")
                || t.contains("ইকুয়ালাইজার") || t.contains("equalizer")
                || t.contains("স্লিপ টাইমার") || t.contains("sleep timer")
                || t.contains("রিংটোন") || t.contains("ringtone")
                || t.contains("পিকচার ইন পিকচার") || t.contains("pip")
                || t.contains("সেফ ফোল্ডার") || t.contains("safe folder")
                || t.contains("কুইক শেয়ার") || t.contains("quick share")
                || t.contains("অডিও কাটার") || t.contains("অডিও কাট") || t.contains("trim audio") || t.contains("cut audio")) {
            return true;
        }
        boolean mentionsFileUi = t.contains("ফোল্ডার") || t.contains("folder")
                || t.contains("ফাইল") || t.contains("file")
                || t.contains("ডাউনলোড") || t.contains("download")
                || t.contains("অডিও") || t.contains("audio")
                || t.contains("ভিডিও") || t.contains("video")
                || t.contains("গান") || t.contains("song") || t.contains("music")
                || t.contains("স্টার") || t.contains("starred")
                || t.contains("ইন্টারনাল স্টোরেজ") || t.contains("internal storage");
        boolean mentionsAction = t.contains("মার্ক") || t.contains("সিলেক্ট") || t.contains("mark") || t.contains("select")
                || t.contains("রিনেম") || t.contains("নাম বদল") || t.contains("rename")
                || t.contains("ডিলিট") || t.contains("মুছে") || t.contains("delete")
                || t.contains("শেয়ার") || t.contains("share")
                || t.contains("স্ক্রিন পড়") || t.contains("read screen")
                || t.contains("কয়টি গান") || t.contains("কয়টি ভিডিও") || t.contains("কি ওপেন") || t.contains("কী ওপেন")
                || t.contains("চেঞ্জ কর") || t.contains("বদল")
                || t.contains("স্ক্রল") || t.contains("scroll")
                || t.contains("পজ") || t.contains("pause")
                || t.contains("নেক্সট") || t.contains("পরের") || t.contains("next")
                || t.contains("আগের") || t.contains("previous") || t.contains("prev")
                || t.contains("শাফল") || t.contains("shuffle")
                || t.contains("রিপিট") || t.contains("repeat")
                || t.contains("স্পিড") || t.contains("speed")
                || ((t.contains("খোলো") || t.contains("ওপেন") || t.contains("open") || t.contains("প্লে") || t.contains("play"))
                && (t.contains("ফোল্ডার") || t.contains("folder") || t.contains("নম্বর") || t.contains("file") || t.contains("ফাইল") || t.contains("গান") || t.contains("ভিডিও") || t.contains("song") || t.contains("video")));
        return mentionsFileUi && mentionsAction;
    }

    public static ParsedCommand parseNaturalCommand(String rawText) {
        if (!looksLikeNexFileIntent(rawText)) return null;
        String norm = normalizeNumbers(rawText);
        String lower = norm.toLowerCase(Locale.ROOT);
        ParsedCommand cmd = new ParsedCommand();

        // 1. Bottom / Last detection
        if (lower.contains("নিচের") || lower.contains("নিচে") || lower.contains("শেষের")
                || lower.contains("তলার") || lower.contains("bottom") || lower.contains("last")) {
            cmd.fromBottom = true;
        }

        // 2. Quoted or named extraction
        Matcher quoteMatcher = Pattern.compile("\"([^\"]+)\"|'([^']+)'").matcher(rawText);
        List<String> quotes = new ArrayList<>();
        while (quoteMatcher.find()) {
            String q = quoteMatcher.group(1) != null ? quoteMatcher.group(1) : quoteMatcher.group(2);
            if (q != null && !q.trim().isEmpty()) quotes.add(q.trim());
        }

        // 3. Volume controls
        if (lower.contains("ভলিউম") || lower.contains("সাউন্ড") || lower.contains("volume")) {
            if (lower.contains("মিউট") || lower.contains("mute")) {
                cmd.command = lower.contains("আনমিউট") || lower.contains("unmute") ? "volume_unmute" : "volume_mute";
                cmd.humanReply = "volume_mute".equals(cmd.command) ? "জি বস, ভলিউম মিউট করছি।" : "জি বস, ভলিউম আনমিউট করছি।";
                return cmd;
            }
            Matcher pctM = Pattern.compile("(\\d{1,3})\\s*%").matcher(lower);
            if (pctM.find()) {
                cmd.command = "volume_set";
                cmd.volumePercent = Math.max(0, Math.min(100, Integer.parseInt(pctM.group(1))));
                cmd.humanReply = "জি বস, ভলিউম " + cmd.volumePercent + "% সেট করছি।";
                return cmd;
            }
            if (lower.contains("বাড়া") || lower.contains("বেশি") || lower.contains("up") || lower.contains("increase")) {
                cmd.command = "volume_up";
                cmd.humanReply = "জি বস, ভলিউম বাড়াচ্ছি।";
                return cmd;
            }
            if (lower.contains("কমা") || lower.contains("কম") || lower.contains("down") || lower.contains("decrease")) {
                cmd.command = "volume_down";
                cmd.humanReply = "জি বস, ভলিউম কমাচ্ছি।";
                return cmd;
            }
        }

        // 4. Direct Media / Player / Tool commands
        if (lower.contains("ভিজ্যুয়ালাইজার") || lower.contains("ভিজুয়ালাইজার") || lower.contains("visualizer")) {
            cmd.command = "set_visualizer";
            if (!quotes.isEmpty()) cmd.preset = quotes.get(0);
            else if (lower.contains("3d")) cmd.preset = "3d";
            else if (lower.contains("album") || lower.contains("অ্যালবাম")) cmd.preset = "album";
            else if (lower.contains("aurora")) cmd.preset = "aurora";
            else if (lower.contains("laser")) cmd.preset = "laser";
            else if (lower.contains("cyber")) cmd.preset = "cyber";
            else if (lower.contains("hologram") || lower.contains("হলোগ্রাম")) cmd.preset = "hologram";
            else cmd.preset = "next";
            cmd.humanReply = "জি বস, অডিও ভিজ্যুয়ালাইজার পরিবর্তন করছি।";
            return cmd;
        }
        if (lower.contains("ইকুয়ালাইজার") || lower.contains("equalizer")) {
            cmd.command = "set_equalizer";
            if (lower.contains("bass") || lower.contains("বেজ")) cmd.preset = "bass";
            else if (lower.contains("rock")) cmd.preset = "rock";
            else if (lower.contains("pop")) cmd.preset = "pop";
            else if (lower.contains("off") || lower.contains("বন্ধ")) cmd.preset = "off";
            else cmd.preset = "open";
            cmd.humanReply = "জি বস, ইকুয়ালাইজার সেট করছি।";
            return cmd;
        }
        if (lower.contains("স্লিপ টাইমার") || lower.contains("sleep timer")) {
            cmd.command = "set_sleep_timer";
            Matcher mm = Pattern.compile("(\\d+)").matcher(lower);
            cmd.minutes = (lower.contains("বন্ধ") || lower.contains("off") || lower.contains("cancel"))
                    ? 0 : (mm.find() ? Integer.parseInt(mm.group(1)) : 15);
            cmd.humanReply = cmd.minutes > 0
                    ? "জি বস, " + cmd.minutes + " মিনিটের স্লিপ টাইমার সেট করছি।"
                    : "জি বস, স্লিপ টাইমার বন্ধ করছি।";
            return cmd;
        }
        if (lower.contains("রিংটোন") || lower.contains("ringtone")) {
            cmd.command = "set_ringtone";
            cmd.humanReply = "জি বস, গানটি রিংটোন হিসেবে সেট করছি।";
            return cmd;
        }
        if (lower.contains("অডিও কাটার") || lower.contains("অডিও কাট") || lower.contains("ট্রিম") || lower.contains("cut audio") || lower.contains("trim audio")) {
            cmd.command = "cut_audio";
            if (!quotes.isEmpty()) cmd.query = quotes.get(0);
            cmd.humanReply = "জি বস, অডিও কাটার খুলছি।";
            return cmd;
        }
        if (lower.contains("পিকচার ইন পিকচার") || lower.contains("pip")) {
            cmd.command = "video_pip";
            cmd.humanReply = "জি বস, ভিডিও PiP মোড চালু করছি।";
            return cmd;
        }
        if ((lower.contains("ভিডিও") || lower.contains("video")) && (lower.contains("অডিও হিসেবে") || lower.contains("as audio"))) {
            cmd.command = "video_play_as_audio";
            cmd.humanReply = "জি বস, ভিডিওটি ব্যাকগ্রাউন্ড অডিও হিসেবে চালাচ্ছি।";
            return cmd;
        }
        if ((lower.contains("লক") || lower.contains("lock")) && (lower.contains("সেফ ফোল্ডার") || lower.contains("safe folder") || lower.contains("ভল্ট"))) {
            cmd.command = "lock_safe_folder";
            cmd.humanReply = "জি বস, Safe Folder লক করছি।";
            return cmd;
        }
        if (lower.contains("সেফ ফোল্ডারে") || lower.contains("ভল্টে পাঠা") || lower.contains("move to safe")) {
            cmd.command = "move_to_safe_folder";
            cmd.humanReply = "জি বস, নির্বাচিত ফাইল Safe Folder-এ সরাচ্ছি।";
            return cmd;
        }
        if (lower.contains("কুইক শেয়ার") || lower.contains("quick share")) {
            cmd.command = (lower.contains("রিসিভ") || lower.contains("receive")) ? "quick_share_receive" : "quick_share_send";
            cmd.humanReply = "জি বস, Quick Share খুলছি।";
            return cmd;
        }
        if (lower.contains("পজ") || lower.contains("pause")) {
            cmd.command = "media_pause";
            cmd.humanReply = "জি বস, মিডিয়া পজ করছি।";
            return cmd;
        }
        if (lower.contains("পরের") || lower.contains("নেক্সট") || lower.contains("next")) {
            cmd.command = "media_next";
            cmd.humanReply = "জি বস, পরের গান/ভিডিও চালাচ্ছি।";
            return cmd;
        }
        if (lower.contains("আগের") || lower.contains("প্রিভিয়াস") || lower.contains("previous") || lower.contains("prev")) {
            cmd.command = "media_prev";
            cmd.humanReply = "জি বস, আগের গান/ভিডিও চালাচ্ছি।";
            return cmd;
        }
        if (lower.contains("শাফল") || lower.contains("shuffle")) {
            cmd.command = "toggle_shuffle";
            cmd.humanReply = "জি বস, শাফল মোড পরিবর্তন করছি।";
            return cmd;
        }
        if (lower.contains("রিপিট") || lower.contains("repeat")) {
            cmd.command = "toggle_repeat";
            cmd.humanReply = "জি বস, রিপিট মোড পরিবর্তন করছি।";
            return cmd;
        }
        if (lower.contains("স্পিড") || lower.contains("speed")) {
            cmd.command = "set_speed";
            Matcher spM = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(lower);
            cmd.speed = spM.find() ? Float.parseFloat(spM.group(1)) : (lower.contains("ধীরে") || lower.contains("slower") ? 0.75f : 1.5f);
            cmd.humanReply = "জি বস, প্লেব্যাক স্পিড " + cmd.speed + "x সেট করছি।";
            return cmd;
        }

        // 5. Target screen / folder detection
        if (lower.contains("ডাউনলোড") || lower.contains("download")) {
            if (lower.contains("ইন্টারনাল") || lower.contains("internal")) {
                cmd.targetScreen = "internal_storage";
                cmd.targetFolder = "Download";
            } else {
                cmd.targetScreen = "downloads";
            }
        } else if (lower.contains("অডিও") || lower.contains("গান") || lower.contains("মিউজিক")
                || lower.contains("audio") || lower.contains("music")) {
            cmd.targetScreen = "audio";
        } else if (lower.contains("ভিডিও") || lower.contains("video")) {
            cmd.targetScreen = "videos";
        } else if (lower.contains("ছবি") || lower.contains("ফটো") || lower.contains("গ্যালারি")
                || lower.contains("image") || lower.contains("photo") || lower.contains("gallery")) {
            cmd.targetScreen = "images";
        } else if (lower.contains("সেফ ফোল্ডার") || lower.contains("ভল্ট") || lower.contains("safe folder") || lower.contains("vault")) {
            cmd.targetScreen = "safe_folder";
        } else if (lower.contains("স্টার") && (lower.contains("পেজ") || lower.contains("ফোল্ডার") || lower.contains("ওপেন") || lower.contains("খোল") || lower.contains("open"))) {
            cmd.targetScreen = "starred";
        } else if (lower.contains("রিসেন্ট") || lower.contains("সাম্প্রতিক") || lower.contains("recent")) {
            cmd.targetScreen = "recents";
        } else if (lower.contains("ইন্টারনাল") || lower.contains("স্টোরেজ") || lower.contains("storage")) {
            cmd.targetScreen = "internal_storage";
        } else if (lower.contains("এক্সট্রা") || lower.contains("extra")) {
            cmd.targetScreen = "extra";
        }

        String[] commonFolders = {"dcim", "documents", "pictures", "movies", "whatsapp", "telegram"};
        for (String cf : commonFolders) {
            if (lower.contains(cf)) {
                cmd.targetScreen = "internal_storage";
                cmd.targetFolder = cf.substring(0, 1).toUpperCase(Locale.ROOT) + cf.substring(1);
                break;
            }
        }

        // 6. Number range / indices extraction
        Matcher rangeMatcher = Pattern.compile("(\\d+)\\s*(?:থেকে|to|-|\\.\\.)\\s*(\\d+)").matcher(lower);
        if (rangeMatcher.find()) {
            try {
                int a = Integer.parseInt(rangeMatcher.group(1));
                int b = Integer.parseInt(rangeMatcher.group(2));
                cmd.indexStart = Math.min(a, b);
                cmd.indexEnd = Math.max(a, b);
            } catch (Exception ignored) {
            }
        } else {
            Matcher listMatcher = Pattern.compile("(\\d+(?:\\s*,\\s*\\d+)+)").matcher(lower);
            if (listMatcher.find()) {
                String[] parts = listMatcher.group(1).split(",");
                List<Integer> nums = new ArrayList<>();
                for (String p : parts) {
                    try {
                        nums.add(Integer.parseInt(p.trim()));
                    } catch (Exception ignored) {
                    }
                }
                if (!nums.isEmpty()) {
                    cmd.indices = new int[nums.size()];
                    for (int i = 0; i < nums.size(); i++) cmd.indices[i] = nums.get(i);
                    cmd.indexStart = nums.get(0);
                }
            } else {
                Matcher singleMatcher = Pattern.compile("(?:(\\d+)\\s*(?:নম্বর|নং|তম|st|nd|rd|th)|(?:file|item|নম্বর|#)\\s*(\\d+))").matcher(lower);
                if (singleMatcher.find()) {
                    String g = singleMatcher.group(1) != null ? singleMatcher.group(1) : singleMatcher.group(2);
                    try {
                        cmd.indexStart = Integer.parseInt(g);
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        // 7. Primary UI & file actions
        if (lower.contains("ব্যাক") || lower.contains("ফিরে যাও") || lower.contains("go back")) {
            cmd.command = "back";
            cmd.humanReply = "জি বস, NexFile-এ আগের স্ক্রিনে ফিরে যাচ্ছি।";
            return cmd;
        }
        if (lower.contains("স্ক্রিন পড়") || lower.contains("কী কী আছে") || lower.contains("read screen") || lower.contains("what is on screen")) {
            cmd.command = "read_screen";
            cmd.humanReply = "জি বস, NexFile স্ক্রিনে কী আছে পড়ে দেখছি।";
            return cmd;
        }
        if (lower.contains("স্ক্রল") || lower.contains("scroll")) {
            cmd.command = "scroll";
            cmd.direction = (lower.contains("উপর") || lower.contains("up")) ? "up" : "down";
            cmd.humanReply = "জি বস, NexFile স্ক্রল করছি।";
            return cmd;
        }
        if (lower.contains("সিলেকশন বাদ") || lower.contains("মার্ক সরা") || lower.contains("deselect") || lower.contains("clear selection")) {
            cmd.command = "clear_selection";
            cmd.humanReply = "জি বস, সব সিলেকশন বাতিল করছি।";
            return cmd;
        }
        if (lower.contains("সব সিলেক্ট") || lower.contains("সব মার্ক") || lower.contains("select all") || lower.contains("mark all")) {
            cmd.command = "select_all";
            cmd.humanReply = "জি বস, সব ফাইল সিলেক্ট করছি।";
            return cmd;
        }
        if (lower.contains("রিনেম") || lower.contains("নাম বদল") || lower.contains("নাম পরিবর্তন") || lower.contains("rename")) {
            cmd.command = "rename_item";
            if (!quotes.isEmpty()) {
                cmd.newName = quotes.get(quotes.size() - 1);
            } else {
                Matcher nm = Pattern.compile("(?:নতুন নাম|নাম বদলে|নাম পরিবর্তন করে|নাম রাখো|নাম দাও|rename\\s+(?:to|as)|to)\\s+([^\\n,.!?]+)", Pattern.CASE_INSENSITIVE).matcher(rawText);
                if (nm.find()) {
                    cmd.newName = nm.group(1).replaceAll("(?:রাখো|দাও|করো)$", "").trim();
                }
            }
            cmd.humanReply = cmd.newName.isEmpty()
                    ? "জি বস, রিনেম ডায়ালগ খুলছি।"
                    : "জি বস, ফাইলটির নাম '" + cmd.newName + "' করছি।";
            return cmd;
        }
        if (lower.contains("ডিলিট") || lower.contains("মুছে") || lower.contains("মুছো") || lower.contains("delete") || lower.contains("remove")) {
            cmd.command = "delete_selected";
            cmd.humanReply = "জি বস, NexFile থেকে নির্বাচিত ফাইল ডিলিট করছি।";
            return cmd;
        }
        if (lower.contains("শেয়ার") || lower.contains("share")) {
            cmd.command = "share_selected";
            cmd.humanReply = "জি বস, NexFile থেকে শেয়ার অপশন চালু করছি।";
            return cmd;
        }
        if ((lower.contains("স্টার") || lower.contains("ফেভারিট") || lower.contains("star") || lower.contains("favorite"))
                && !(lower.contains("পেজ") || lower.contains("ওপেন") || lower.contains("খোল") || lower.contains("open"))) {
            cmd.command = "star_selected";
            cmd.humanReply = "জি বস, নির্বাচিত ফাইলগুলো Starred করছি।";
            return cmd;
        }
        if (lower.contains("সার্চ") || lower.contains("খোঁজ") || lower.contains("খুঁজ") || lower.contains("search")) {
            cmd.command = "search";
            if (!quotes.isEmpty()) {
                cmd.query = quotes.get(0);
            } else {
                Matcher qm = Pattern.compile("(?:সার্চ করো|খোঁজো|খুঁজে দাও|search(?:\\s+for)?)\\s+(.+)", Pattern.CASE_INSENSITIVE).matcher(rawText);
                if (qm.find()) cmd.query = qm.group(1).trim();
            }
            cmd.humanReply = "জি বস, NexFile-এ '" + cmd.query + "' সার্চ করছি।";
            return cmd;
        }
        if (lower.contains("মার্ক") || lower.contains("সিলেক্ট") || lower.contains("বেছে") || lower.contains("mark") || lower.contains("select")) {
            cmd.command = "select_items";
            if (cmd.indexStart <= 0 && !quotes.isEmpty()) {
                cmd.itemName = quotes.get(0);
            }
            cmd.humanReply = buildSelectionReply(cmd);
            return cmd;
        }
        if (lower.contains("প্লে") || lower.contains("চালাও") || lower.contains("play")) {
            if ("videos".equals(cmd.targetScreen) && !quotes.isEmpty()) {
                cmd.command = "play_video";
                cmd.query = quotes.get(0);
                cmd.humanReply = "জি বস, '" + cmd.query + "' ভিডিওটি চালাচ্ছি।";
                return cmd;
            }
            if ("audio".equals(cmd.targetScreen) && (!quotes.isEmpty() || cmd.indexStart <= 0)) {
                cmd.command = "play_audio";
                if (!quotes.isEmpty()) cmd.query = quotes.get(0);
                cmd.humanReply = cmd.query.isEmpty() ? "জি বস, গান চালাচ্ছি।" : "জি বস, '" + cmd.query + "' গানটি চালাচ্ছি।";
                return cmd;
            }
        }
        if (lower.contains("প্লে") || lower.contains("চালাও") || lower.contains("play")
                || ((lower.contains("ক্লিক") || lower.contains("ওপেন") || lower.contains("খোল") || lower.contains("open") || lower.contains("click"))
                && (cmd.indexStart > 0 || !quotes.isEmpty()))) {
            cmd.command = "open_item";
            if (!quotes.isEmpty()) cmd.itemName = quotes.get(0);
            cmd.humanReply = cmd.indexStart > 0
                    ? "জি বস, " + cmd.indexStart + " নম্বর আইটেমটি ওপেন করছি।"
                    : "জি বস, NexFile-এ আইটেমটি ওপেন করছি।";
            return cmd;
        }
        if (!cmd.targetFolder.isEmpty()) {
            cmd.command = "open_folder";
            cmd.humanReply = "জি বস, NexFile-এ " + cmd.targetFolder + " ফোল্ডার ওপেন করছি।";
            return cmd;
        }
        if (!cmd.targetScreen.isEmpty()) {
            cmd.command = "open_screen";
            cmd.humanReply = "জি বস, NexFile-এর " + cmd.targetScreen + " সেকশন ওপেন করছি।";
            return cmd;
        }
        if (lower.contains("কি ওপেন") || lower.contains("কী ওপেন") || lower.contains("কয়টি গান") || lower.contains("কয়টি ভিডিও")) {
            cmd.command = "query_nexfile";
            cmd.humanReply = "NexFile-এর বর্তমান অবস্থা ও ফাইল তালিকা চেক করছি।";
            return cmd;
        }
        if (lower.contains("চেঞ্জ কর") || lower.contains("পরেরটা")) {
            cmd.command = "media_next";
            cmd.humanReply = "পরেরটি চালু করছি।";
            return cmd;
        }
        if (lower.contains("nexfile") || lower.contains("নেক্সফাইল") || lower.contains("নেক্স ফাইল")) {
            cmd.command = "open_app";
            cmd.humanReply = "জি বস, NexFile ওপেন করছি।";
            return cmd;
        }
        return null;
    }

    public static ParsedCommand fromJson(JSONObject obj) {
        if (obj == null) return null;
        ParsedCommand cmd = new ParsedCommand();
        cmd.command = obj.optString("command", "open_app").trim();
        cmd.targetScreen = obj.optString("target_screen", "").trim();
        cmd.targetFolder = obj.optString("target_folder", "").trim();
        cmd.itemName = obj.optString("item_name", "").trim();
        cmd.indexStart = obj.optInt("index_start", -1);
        cmd.indexEnd = obj.optInt("index_end", -1);
        cmd.fromBottom = obj.optBoolean("from_bottom", false);
        cmd.newName = obj.optString("new_name", "").trim();
        cmd.query = obj.optString("query", "").trim();
        cmd.direction = obj.optString("direction", "down").trim();
        cmd.autoConfirm = obj.optBoolean("auto_confirm", true);
        cmd.volumePercent = obj.optInt("volume_percent", -1);
        cmd.seekSec = obj.optInt("seek_sec", 0);
        cmd.seekAbsSec = obj.optInt("seek_abs_sec", -1);
        cmd.speed = (float) obj.optDouble("speed", 1.0);
        cmd.mode = obj.optString("mode", "").trim();
        cmd.preset = obj.optString("preset", "").trim();
        cmd.minutes = obj.optInt("minutes", 15);
        cmd.startSec = obj.optInt("start_sec", -1);
        cmd.endSec = obj.optInt("end_sec", -1);
        cmd.trimMode = obj.optString("trim_mode", "").trim();
        cmd.playAfter = obj.optBoolean("play_after", false);
        cmd.speakResult = obj.optBoolean("speak_result", true);
        JSONArray arr = obj.optJSONArray("indices");
        if (arr != null && arr.length() > 0) {
            cmd.indices = new int[arr.length()];
            for (int i = 0; i < arr.length(); i++) {
                cmd.indices[i] = arr.optInt(i, -1);
            }
        }
        cmd.humanReply = obj.optString("reply", "").trim();
        return cmd;
    }

    public static boolean dispatchCommand(final Context context, final ParsedCommand cmd, final String ownerEmail) {
        if (context == null || cmd == null) return false;
        final Bundle bundle = cmd.toBundle(ownerEmail);
        final Intent directIntent = new Intent(ACTION_LIYA_COMMAND);
        directIntent.setPackage(context.getPackageName());
        directIntent.putExtras(bundle);
        directIntent.putExtra(EXTRA_LIYA_BUNDLE, bundle);

        // In-process direct call into integrated NexFileCommandBus (zero external APK / Accessibility needed)
        NexFileCommandBus.handleCommandIntent(context.getApplicationContext(), directIntent);
        return true;
    }

    public static boolean isNexFileInstalled(Context context) {
        return true;
    }

    private static String buildSelectionReply(ParsedCommand cmd) {
        if (cmd.indexStart > 0 && cmd.indexEnd >= cmd.indexStart) {
            return cmd.fromBottom
                    ? "জি বস, NexFile-এর নিচের " + cmd.indexStart + " থেকে " + cmd.indexEnd + " নম্বর ফাইল মার্ক করছি।"
                    : "জি বস, NexFile-এর " + cmd.indexStart + " থেকে " + cmd.indexEnd + " নম্বর ফাইল মার্ক করছি।";
        }
        if (cmd.indexStart > 0) {
            return "জি বস, " + cmd.indexStart + " নম্বর ফাইলটি মার্ক করছি।";
        }
        return "জি বস, ফাইল মার্ক করছি।";
    }

    private static String normalizeNumbers(String input) {
        if (input == null) return "";
        String s = input
                .replace('০', '0').replace('১', '1').replace('২', '2')
                .replace('৩', '3').replace('৪', '4').replace('৫', '5')
                .replace('৬', '6').replace('৭', '7').replace('৮', '8')
                .replace('৯', '9');
        s = s.replace("প্রথম", "1")
                .replace("দ্বিতীয়", "2").replace("দ্বিতীয়", "2")
                .replace("তৃতীয়", "3").replace("তৃতীয়", "3")
                .replace("চতুর্থ", "4")
                .replace("পঞ্চম", "5")
                .replace("এক", "1").replace("দুই", "2").replace("তিন", "3")
                .replace("চার", "4").replace("পাঁচ", "5").replace("ছয়", "6")
                .replace("সাত", "7").replace("আট", "8").replace("নয়", "9")
                .replace("দশ", "10");
        s = s.replaceAll("(?i)\\bfirst\\b", "1")
                .replaceAll("(?i)\\bsecond\\b", "2")
                .replaceAll("(?i)\\bthird\\b", "3")
                .replaceAll("(?i)\\bfourth\\b", "4")
                .replaceAll("(?i)\\bfifth\\b", "5");
        return s;
    }
}
