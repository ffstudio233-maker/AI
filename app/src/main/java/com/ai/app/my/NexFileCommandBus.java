package com.ai.app.my;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class NexFileCommandBus {

    public static final String ACTION_LIYA_COMMAND = "com.ai.app.my.ACTION_LIYA_COMMAND";
    public static final String ACTION_SCREEN_RESULT = "com.ai.app.my.ACTION_NEXFILE_SCREEN_RESULT";
    public static final String LIYA_PACKAGE = "com.ai.app.my";
    public static final String OWNER_TOKEN = "LIYA_SAYEM_6T9_BRIDGE_V1";
    public static final String EXTRA_FOLDER_PATH = "extra_folder_path";

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final Set<String> recentCommandIds = Collections.synchronizedSet(new LinkedHashSet<String>());
    private static volatile boolean dynamicReceiverRegistered = false;

    private static WeakReference<Activity> activeActivityRef = new WeakReference<Activity>(null);
    private static WeakReference<AudioPlayerActivity> activeAudioPlayerRef = new WeakReference<AudioPlayerActivity>(null);
    private static int savedUnmuteVolume = -1;
    private static final Map<String, Long> videoSizeByPath = Collections.synchronizedMap(new HashMap<String, Long>());

    private static final BroadcastReceiver dynamicReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (context == null || intent == null) return;
            handleCommandIntent(context, intent);
        }
    };

    public static synchronized void ensureRegistered(Context context) {
        if (dynamicReceiverRegistered || context == null) return;
        try {
            Context appCtx = context.getApplicationContext();
            IntentFilter filter = new IntentFilter(ACTION_LIYA_COMMAND);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(dynamicReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                appCtx.registerReceiver(dynamicReceiver, filter);
            }
            dynamicReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    public static void setActiveActivity(Activity activity) {
        activeActivityRef = new WeakReference<Activity>(activity);
    }

    public interface DirectUiController {
        boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult);
        String getDirectScreenSummary();
    }

    public static void setActiveAudioPlayer(AudioPlayerActivity activity) {
        activeAudioPlayerRef = new WeakReference<AudioPlayerActivity>(activity);
        if (activity != null) {
            activeActivityRef = new WeakReference<Activity>(activity);
        }
    }

    public static DirectUiController getActiveDirectController() {
        Activity a = activeActivityRef.get();
        if (a instanceof DirectUiController && !a.isFinishing()) {
            return (DirectUiController) a;
        }
        AudioPlayerActivity ap = activeAudioPlayerRef.get();
        if (ap instanceof DirectUiController && !ap.isFinishing()) {
            return (DirectUiController) ap;
        }
        if (VideoPlayerActivity.activeInstance instanceof DirectUiController
                && !VideoPlayerActivity.activeInstance.isFinishing()) {
            return (DirectUiController) VideoPlayerActivity.activeInstance;
        }
        return null;
    }

    public static List<Integer> resolveCommandIndices(Intent intent, int totalCount) {
        List<Integer> result = new ArrayList<Integer>();
        if (intent == null || totalCount <= 0) return result;
        int[] rawArr = intent.getIntArrayExtra("indices");
        boolean fromBottom = intent.getBooleanExtra("from_bottom", false);
        if (rawArr != null && rawArr.length > 0) {
            for (int v : rawArr) {
                int pos = fromBottom ? (totalCount - v) : (v - 1);
                if (pos >= 0 && pos < totalCount && !result.contains(pos)) {
                    result.add(pos);
                }
            }
            return result;
        }
        int s = intent.getIntExtra("index_start", -1);
        int e = intent.getIntExtra("index_end", s);
        if (s > 0) {
            if (e < s) e = s;
            for (int k = s; k <= e; k++) {
                int pos = fromBottom ? (totalCount - k) : (k - 1);
                if (pos >= 0 && pos < totalCount && !result.contains(pos)) {
                    result.add(pos);
                }
            }
        }
        return result;
    }

    public static void handleIncomingActivityIntent(Activity activity, Intent intent) {
        if (activity == null || intent == null) return;
        Bundle b = intent.getBundleExtra("liya_command_bundle");
        if (b != null) {
            Intent synth = new Intent(ACTION_LIYA_COMMAND);
            synth.putExtras(b);
            handleCommandIntent(activity.getApplicationContext(), synth);
        } else if (ACTION_LIYA_COMMAND.equals(intent.getAction())) {
            handleCommandIntent(activity.getApplicationContext(), intent);
        }
    }

    public static boolean isTrustedBridgeIntent(Intent intent) {
        if (intent != null && ACTION_LIYA_COMMAND.equals(intent.getAction())) return true;
        if (intent == null) return false;
        String sender = intent.getStringExtra("sender_pkg");
        String token = intent.getStringExtra("owner_token");
        boolean ownerVerified = intent.getBooleanExtra("owner_verified", false);
        if (LIYA_PACKAGE.equals(sender) && OWNER_TOKEN.equals(token) && ownerVerified) {
            return true;
        }
        Bundle nested = intent.getBundleExtra("liya_command_bundle");
        if (nested != null) {
            sender = nested.getString("sender_pkg");
            token = nested.getString("owner_token");
            ownerVerified = nested.getBoolean("owner_verified", false);
            return LIYA_PACKAGE.equals(sender) && OWNER_TOKEN.equals(token) && ownerVerified;
        }
        return false;
    }

    private static boolean markCommandProcessed(String cmdId) {
        if (cmdId == null || cmdId.trim().isEmpty()) return true;
        synchronized (recentCommandIds) {
            if (recentCommandIds.contains(cmdId)) return false;
            if (recentCommandIds.size() > 60) {
                recentCommandIds.clear();
            }
            recentCommandIds.add(cmdId);
            return true;
        }
    }

    public static void handleCommandIntent(final Context ctx, final Intent intent) {
        if (ctx == null || intent == null) return;
        if (!ACTION_LIYA_COMMAND.equals(intent.getAction())) return;
        if (!isTrustedBridgeIntent(intent)) return;

        String cmdId = intent.getStringExtra("command_id");
        if (cmdId == null || cmdId.trim().isEmpty()) {
            long numId = intent.getLongExtra("cmd_id", -1L);
            if (numId > 0L) cmdId = String.valueOf(numId);
        }
        if (!markCommandProcessed(cmdId)) return;

        // Trusted owner session bypasses AppLock redirect for hands-free automation
        NexFileHomeActivity.unlockedInCurrentSession = true;

        final Context appCtx = ctx.getApplicationContext();
        final String command = safeLower(intent.getStringExtra("command"));
        final boolean speakResult = intent.getBooleanExtra("speak_result", false);

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                dispatchCommandOnMain(appCtx, intent, command, speakResult);
            }
        });
    }

    private static void dispatchCommandOnMain(final Context appCtx,
                                              final Intent intent,
                                              final String cmd,
                                              final boolean speakResult) {
        if (cmd.isEmpty() || "open_app".equals(cmd)) {
            openHomeScreen(appCtx);
            sendResultToLiya(appCtx, "NexFile চালু করা হয়েছে।", speakResult);
            return;
        }

        // ====== 1. DEVICE VOLUME CONTROLS ======
        if ("volume_up".equals(cmd) || "volume_down".equals(cmd)
                || "volume_set".equals(cmd) || "volume_mute".equals(cmd)
                || "volume_unmute".equals(cmd)) {
            handleVolumeCommand(appCtx, intent, cmd, speakResult);
            return;
        }

        // ====== 2. MEDIA PLAY / SEARCH & PLAY ======
        if ("play_audio".equals(cmd) || "play_song".equals(cmd) || "play_music".equals(cmd)) {
            String q = firstNonEmpty(intent.getStringExtra("query"), intent.getStringExtra("item_name"));
            handlePlayAudioCommand(appCtx, q, speakResult);
            return;
        }

        if ("play_video".equals(cmd)) {
            String q = firstNonEmpty(intent.getStringExtra("query"), intent.getStringExtra("item_name"));
            handlePlayVideoCommand(appCtx, q, speakResult);
            return;
        }

        if ("play_media".equals(cmd)) {
            String q = firstNonEmpty(intent.getStringExtra("query"), intent.getStringExtra("item_name"));
            handlePlayAnyMedia(appCtx, q, speakResult);
            return;
        }

        // ====== 3. PLAYBACK CONTROLS (AUDIO & VIDEO) ======
        if ("media_pause".equals(cmd) || "pause".equals(cmd)) {
            handlePauseCommand(appCtx, speakResult);
            return;
        }
        if ("media_resume".equals(cmd) || "media_play".equals(cmd) || "resume".equals(cmd) || "play".equals(cmd)) {
            handleResumeCommand(appCtx, speakResult);
            return;
        }
        if ("media_toggle".equals(cmd) || "play_pause".equals(cmd)) {
            handleToggleCommand(appCtx, speakResult);
            return;
        }
        if ("media_stop".equals(cmd) || "stop".equals(cmd)) {
            handleStopCommand(appCtx, speakResult);
            return;
        }
        if ("media_next".equals(cmd) || "next".equals(cmd)) {
            handleNextCommand(appCtx, speakResult);
            return;
        }
        if ("media_prev".equals(cmd) || "media_previous".equals(cmd) || "prev".equals(cmd)) {
            handlePrevCommand(appCtx, speakResult);
            return;
        }
        if ("media_seek".equals(cmd) || "seek".equals(cmd)) {
            int deltaSec = intent.getIntExtra("seek_sec", 0);
            int absSec = intent.getIntExtra("seek_abs_sec", -1);
            handleSeekCommand(appCtx, deltaSec, absSec, speakResult);
            return;
        }
        if ("set_speed".equals(cmd)) {
            float speed = intent.getFloatExtra("speed", 1.0f);
            String dir = safeLower(intent.getStringExtra("direction"));
            handleSpeedCommand(appCtx, speed, dir, speakResult);
            return;
        }
        if ("set_shuffle".equals(cmd) || "toggle_shuffle".equals(cmd)) {
            String mode = safeLower(intent.getStringExtra("mode"));
            handleShuffleCommand(appCtx, mode, speakResult);
            return;
        }
        if ("set_repeat".equals(cmd) || "toggle_repeat".equals(cmd)) {
            String mode = safeLower(intent.getStringExtra("mode"));
            handleRepeatCommand(appCtx, mode, speakResult);
            return;
        }
        if ("set_equalizer".equals(cmd) || "open_equalizer".equals(cmd)) {
            String preset = safeLower(intent.getStringExtra("preset"));
            handleEqualizerCommand(appCtx, preset, speakResult);
            return;
        }
        if ("set_sleep_timer".equals(cmd)) {
            int minutes = intent.getIntExtra("minutes", 15);
            handleSleepTimerCommand(appCtx, minutes, speakResult);
            return;
        }
        if ("set_ringtone".equals(cmd)) {
            handleSetRingtoneCommand(appCtx, speakResult);
            return;
        }
        if ("video_pip".equals(cmd) || "video_play_as_audio".equals(cmd)
                || "video_fullscreen".equals(cmd) || "video_rotate".equals(cmd)) {
            handleVideoExtraCommand(appCtx, cmd, speakResult);
            return;
        }

        // ====== 3B. VISUALIZER, SAFE FOLDER & QUICK SHARE ======
        if ("set_visualizer".equals(cmd) || "open_visualizer".equals(cmd)) {
            handleVisualizerCommand(appCtx, intent, speakResult);
            return;
        }
        if ("quick_share_send".equals(cmd) || "send_share".equals(cmd)) {
            Intent si = new Intent(appCtx, SendShareActivity.class);
            si.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            appCtx.startActivity(si);
            sendResultToLiya(appCtx, "Quick Share (Send) খোলা হয়েছে।", speakResult);
            return;
        }
        if ("quick_share_receive".equals(cmd) || "receive_share".equals(cmd)) {
            Intent ri = new Intent(appCtx, ReceiveShareActivity.class);
            ri.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            appCtx.startActivity(ri);
            sendResultToLiya(appCtx, "Quick Share (Receive) খোলা হয়েছে।", speakResult);
            return;
        }
        if ("lock_safe_folder".equals(cmd)) {
            DirectUiController ctrl = getActiveDirectController();
            if (ctrl != null && ctrl.onDirectUiCommand("lock_safe_folder", intent, speakResult)) {
                return;
            }
            sendResultToLiya(appCtx, "Safe Folder বর্তমানে খোলা নেই।", speakResult);
            return;
        }

        // ====== 4. AUDIO CUTTER / TRIMMER ======
        if ("cut_audio".equals(cmd) || "trim_audio".equals(cmd) || "open_audio_cutter".equals(cmd)) {
            handleCutAudioCommand(appCtx, intent, speakResult);
            return;
        }

        // ====== 5. SCREEN / FOLDER NAVIGATION ======
        if ("open_screen".equals(cmd)) {
            String target = safeLower(intent.getStringExtra("target_screen"));
            openTargetScreen(appCtx, target, intent.getStringExtra("query"));
            sendResultToLiya(appCtx, "NexFile স্ক্রিন খোলা হয়েছে: " + target, speakResult);
            return;
        }
        if ("open_folder".equals(cmd)) {
            String folder = firstNonEmpty(intent.getStringExtra("target_folder"), intent.getStringExtra("item_name"));
            openTargetFolder(appCtx, folder, speakResult);
            return;
        }
        if ("search".equals(cmd)) {
            String q = firstNonEmpty(intent.getStringExtra("query"), intent.getStringExtra("item_name"));
            openSearchWithQuery(appCtx, q);
            sendResultToLiya(appCtx, "সার্চ করা হচ্ছে: " + q, speakResult);
            return;
        }

        // ====== 6. LIVE UI & ACCESSIBILITY AUTOMATION ======
        if ("query_nexfile".equals(cmd) || "list_audio".equals(cmd) || "list_video".equals(cmd) || "get_status".equals(cmd)) {
            String q = firstNonEmpty(intent.getStringExtra("query"), intent.getStringExtra("item_name"));
            String scope = "list_audio".equals(cmd) ? "audio" : ("list_video".equals(cmd) ? "video" : "all");
            sendResultToLiya(appCtx, inspectNexFileLiveStateJson(appCtx, scope, q, 20), speakResult);
            return;
        }
        if ("read_screen".equals(cmd)) {
            handleReadScreen(appCtx, true);
            return;
        }
        if ("open_accessibility_settings".equals(cmd)) {
            openAccessibilitySettings(appCtx);
            sendResultToLiya(appCtx, "Accessibility সেটিংস খোলা হয়েছে, NexFile চালু করুন।", speakResult);
            return;
        }

        handleUiAutomationCommand(appCtx, intent, cmd, speakResult);
    }

    // =========================================================================
    // VOLUME IMPLEMENTATION
    // =========================================================================
    private static void handleVolumeCommand(Context appCtx, Intent intent, String cmd, boolean speakResult) {
        AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) {
            sendResultToLiya(appCtx, "অডিও ম্যানেজার পাওয়া যায়নি।", speakResult);
            return;
        }
        int maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        int flags = AudioManager.FLAG_SHOW_UI;

        if ("volume_mute".equals(cmd)) {
            if (curVol > 0) savedUnmuteVolume = curVol;
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, flags);
            sendResultToLiya(appCtx, "ভলিউম মিউট করা হয়েছে।", speakResult);
            return;
        }

        if ("volume_unmute".equals(cmd)) {
            int restore = savedUnmuteVolume > 0 ? savedUnmuteVolume : Math.max(1, maxVol / 2);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.min(maxVol, restore), flags);
            int pct = Math.round((Math.min(maxVol, restore) * 100f) / Math.max(1, maxVol));
            sendResultToLiya(appCtx, "ভলিউম আনমিউট করা হয়েছে (" + pct + "%)।", speakResult);
            return;
        }

        if ("volume_set".equals(cmd)) {
            int pct = intent.getIntExtra("volume_percent", 50);
            pct = Math.max(0, Math.min(100, pct));
            int target = Math.round((pct / 100f) * maxVol);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, flags);
            sendResultToLiya(appCtx, "ভলিউম " + pct + "% সেট করা হয়েছে।", speakResult);
            return;
        }

        int step = Math.max(1, Math.round(maxVol * 0.14f));
        int next = "volume_up".equals(cmd)
                ? Math.min(maxVol, curVol + step)
                : Math.max(0, curVol - step);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, next, flags);
        int pct = Math.round((next * 100f) / Math.max(1, maxVol));
        sendResultToLiya(appCtx, ("volume_up".equals(cmd) ? "ভলিউম বাড়ানো হয়েছে: " : "ভলিউম কমানো হয়েছে: ") + pct + "%", speakResult);
    }

    // =========================================================================
    // AUDIO & VIDEO SEARCH + PLAY
    // =========================================================================
    public static void playSingleAudioFile(Context appCtx, File file) {
        if (file == null || !file.exists()) return;
        List<Music2Service.TrackItem> list = new ArrayList<Music2Service.TrackItem>();
        list.add(new Music2Service.TrackItem(
                file.getName(),
                "NexFile Cuts",
                file.getAbsolutePath(),
                Uri.fromFile(file),
                0L,
                file.length()
        ));
        startQueueAndOpenPlayer(appCtx, list, 0, "NEXFILE CUTS", true);
    }

    private static void handlePlayAudioCommand(final Context appCtx, final String query, final boolean speakResult) {
        final String cleanQ = query != null ? query.trim() : "";

        // If no song name was given and audio is already loaded, resume or open player
        if (cleanQ.isEmpty() && Music2Service.queueList != null && !Music2Service.queueList.isEmpty()) {
            if (Music2Service.instance != null && Music2Service.mediaPlayer != null) {
                if (!Music2Service.mediaPlayer.isPlaying()) {
                    Music2Service.instance.togglePlayPause();
                }
                openAudioPlayerUi(appCtx);
                int idx = Math.max(0, Math.min(Music2Service.currentIndex, Music2Service.queueList.size() - 1));
                sendResultToLiya(appCtx, "গান চলছে: " + Music2Service.queueList.get(idx).title, speakResult);
                return;
            }
        }

        // First search existing Music2Service queue if query matches strongly
        if (!cleanQ.isEmpty() && Music2Service.queueList != null && !Music2Service.queueList.isEmpty()) {
            int bestIdx = -1;
            int bestScore = 0;
            for (int i = 0; i < Music2Service.queueList.size(); i++) {
                Music2Service.TrackItem t = Music2Service.queueList.get(i);
                int score = scoreMatch(cleanQ, t.title + " " + t.artist + " " + (t.path != null ? t.path : ""));
                if (score > bestScore) {
                    bestScore = score;
                    bestIdx = i;
                }
            }
            if (bestIdx >= 0 && bestScore >= 60) {
                final Music2Service.TrackItem matched = Music2Service.queueList.get(bestIdx);
                startServicePlayAtIndex(appCtx, bestIdx);
                openAudioPlayerUi(appCtx);
                sendResultToLiya(appCtx, "গান চালু হয়েছে: " + matched.title, speakResult);
                return;
            }
        }

        // Query full device audio library in background
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Music2Service.TrackItem> tracks = queryAllAudioTracks(appCtx);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (tracks.isEmpty()) {
                            openTargetScreen(appCtx, "audio", null);
                            sendResultToLiya(appCtx, "ডিভাইসে কোনো অডিও পাওয়া যায়নি বা স্টোরেজ পারমিশন দিন।", speakResult);
                            return;
                        }

                        int targetIdx = 0;
                        if (!cleanQ.isEmpty()) {
                            int bestScore = -1;
                            for (int i = 0; i < tracks.size(); i++) {
                                Music2Service.TrackItem t = tracks.get(i);
                                int score = scoreMatch(cleanQ, t.title + " " + t.artist + " " + (t.path != null ? t.path : ""));
                                if (score > bestScore) {
                                    bestScore = score;
                                    targetIdx = i;
                                }
                            }
                            if (bestScore <= 0) {
                                // No audio match; check if a video matches the spoken name!
                                List<VideoPlayerActivity.VideoItem> vids = queryAllVideos(appCtx);
                                int bestVid = -1;
                                int bestVidScore = 0;
                                for (int i = 0; i < vids.size(); i++) {
                                    VideoPlayerActivity.VideoItem v = vids.get(i);
                                    int s = scoreMatch(cleanQ, v.title + " " + (v.path != null ? v.path : ""));
                                    if (s > bestVidScore) {
                                        bestVidScore = s;
                                        bestVid = i;
                                    }
                                }
                                if (bestVid >= 0 && bestVidScore > 0) {
                                    startVideoQueueAndOpenPlayer(appCtx, vids, bestVid);
                                    sendResultToLiya(appCtx, "ভিডিও চালু হয়েছে: " + vids.get(bestVid).title, speakResult);
                                    return;
                                }
                                sendResultToLiya(appCtx, "'" + cleanQ + "' নামে কোনো গান পাওয়া যায়নি। সার্চে খোঁজা হচ্ছে...", speakResult);
                                openSearchWithQuery(appCtx, cleanQ);
                                return;
                            }
                        }

                        Music2Service.TrackItem chosen = tracks.get(targetIdx);
                        startQueueAndOpenPlayer(appCtx, tracks, targetIdx, "ALL AUDIO", true);
                        sendResultToLiya(appCtx, "গান চালু হয়েছে: " + chosen.title, speakResult);
                    }
                });
            }
        }).start();
    }

    private static void handlePlayVideoCommand(final Context appCtx, final String query, final boolean speakResult) {
        final String cleanQ = query != null ? query.trim() : "";

        if (cleanQ.isEmpty() && VideoPlayerActivity.activeInstance != null) {
            VideoPlayerActivity.activeInstance.performVideoCommand("resume", null);
            openVideoPlayerUi(appCtx);
            sendResultToLiya(appCtx, "ভিডিও চালু হয়েছে।", speakResult);
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<VideoPlayerActivity.VideoItem> vids = queryAllVideos(appCtx);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (vids.isEmpty()) {
                            openTargetScreen(appCtx, "videos", null);
                            sendResultToLiya(appCtx, "কোনো ভিডিও পাওয়া যায়নি।", speakResult);
                            return;
                        }
                        int targetIdx = 0;
                        if (!cleanQ.isEmpty()) {
                            int bestScore = -1;
                            for (int i = 0; i < vids.size(); i++) {
                                VideoPlayerActivity.VideoItem v = vids.get(i);
                                int score = scoreMatch(cleanQ, v.title + " " + (v.path != null ? v.path : ""));
                                if (score > bestScore) {
                                    bestScore = score;
                                    targetIdx = i;
                                }
                            }
                            if (bestScore <= 0) {
                                sendResultToLiya(appCtx, "'" + cleanQ + "' নামে কোনো ভিডিও পাওয়া যায়নি।", speakResult);
                                openSearchWithQuery(appCtx, cleanQ);
                                return;
                            }
                        }
                        VideoPlayerActivity.VideoItem chosen = vids.get(targetIdx);
                        startVideoQueueAndOpenPlayer(appCtx, vids, targetIdx);
                        sendResultToLiya(appCtx, "ভিডিও চালু হয়েছে: " + chosen.title, speakResult);
                    }
                });
            }
        }).start();
    }

    private static void handlePlayAnyMedia(final Context appCtx, final String query, final boolean speakResult) {
        final String cleanQ = query != null ? query.trim() : "";
        if (cleanQ.isEmpty()) {
            handlePlayAudioCommand(appCtx, "", speakResult);
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Music2Service.TrackItem> tracks = queryAllAudioTracks(appCtx);
                final List<VideoPlayerActivity.VideoItem> vids = queryAllVideos(appCtx);

                int bestAudIdx = -1;
                int bestAudScore = 0;
                for (int i = 0; i < tracks.size(); i++) {
                    int s = scoreMatch(cleanQ, tracks.get(i).title + " " + tracks.get(i).artist);
                    if (s > bestAudScore) {
                        bestAudScore = s;
                        bestAudIdx = i;
                    }
                }

                int bestVidIdx = -1;
                int bestVidScore = 0;
                for (int i = 0; i < vids.size(); i++) {
                    int s = scoreMatch(cleanQ, vids.get(i).title);
                    if (s > bestVidScore) {
                        bestVidScore = s;
                        bestVidIdx = i;
                    }
                }

                final int fAudIdx = bestAudIdx;
                final int fAudScore = bestAudScore;
                final int fVidIdx = bestVidIdx;
                final int fVidScore = bestVidScore;

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (fVidScore > fAudScore && fVidIdx >= 0) {
                            startVideoQueueAndOpenPlayer(appCtx, vids, fVidIdx);
                            sendResultToLiya(appCtx, "ভিডিও চালু হয়েছে: " + vids.get(fVidIdx).title, speakResult);
                        } else if (fAudScore > 0 && fAudIdx >= 0) {
                            startQueueAndOpenPlayer(appCtx, tracks, fAudIdx, "ALL AUDIO", true);
                            sendResultToLiya(appCtx, "গান চালু হয়েছে: " + tracks.get(fAudIdx).title, speakResult);
                        } else {
                            // Try clicking item on screen or opening search
                            NexFileAccessibilityService a11y = NexFileAccessibilityService.getInstance();
                            if (a11y != null && a11y.clickByTextOrDesc(cleanQ)) {
                                sendResultToLiya(appCtx, "ওপেন করা হয়েছে: " + cleanQ, speakResult);
                            } else {
                                openSearchWithQuery(appCtx, cleanQ);
                                sendResultToLiya(appCtx, "খোঁজা হচ্ছে: " + cleanQ, speakResult);
                            }
                        }
                    }
                });
            }
        }).start();
    }

    private static void startQueueAndOpenPlayer(Context appCtx,
                                                 List<Music2Service.TrackItem> tracks,
                                                 int index,
                                                 String sourceTitle,
                                                 boolean openUi) {
        Music2Service.queueList.clear();
        Music2Service.queueList.addAll(tracks);
        Music2Service.currentIndex = Math.max(0, Math.min(index, tracks.size() - 1));
        Music2Service.sourceTitle = sourceTitle;

        startServicePlayAtIndex(appCtx, Music2Service.currentIndex);
        if (openUi) {
            openAudioPlayerUi(appCtx);
        }
    }

    private static void startServicePlayAtIndex(Context appCtx, int index) {
        Intent svc = new Intent(appCtx, Music2Service.class);
        svc.putExtra(Music2Service.EXTRA_PLAY_INDEX_ON_START, index);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appCtx.startForegroundService(svc);
        } else {
            appCtx.startService(svc);
        }
        if (Music2Service.instance != null) {
            Music2Service.instance.playAtIndex(index);
        }
    }

    private static void startVideoQueueAndOpenPlayer(Context appCtx,
                                                     List<VideoPlayerActivity.VideoItem> vids,
                                                     int index) {
        VideoPlayerActivity.activePlaylist = new ArrayList<VideoPlayerActivity.VideoItem>(vids);
        VideoPlayerActivity.currentVideoIndex = Math.max(0, Math.min(index, vids.size() - 1));
        VideoPlayerActivity.playlistSourceName = "Videos";
        openVideoPlayerUi(appCtx);
    }

    private static void openAudioPlayerUi(Context appCtx) {
        Intent i = new Intent(appCtx, AudioPlayerActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        appCtx.startActivity(i);
    }

    private static void openVideoPlayerUi(Context appCtx) {
        Intent i = new Intent(appCtx, VideoPlayerActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        appCtx.startActivity(i);
    }

    // =========================================================================
    // PLAYBACK CONTROLS
    // =========================================================================
    private static boolean isVideoPlayerActive() {
        return VideoPlayerActivity.activeInstance != null && !VideoPlayerActivity.activeInstance.isFinishing();
    }

    private static void handlePauseCommand(Context appCtx, boolean speakResult) {
        if (isVideoPlayerActive()) {
            VideoPlayerActivity.activeInstance.performVideoCommand("pause", null);
            sendResultToLiya(appCtx, "ভিডিও পজ করা হয়েছে।", speakResult);
            return;
        }
        if (VideoMusicService.instance != null && VideoMusicService.mediaPlayer != null
                && VideoMusicService.mediaPlayer.isPlaying()) {
            VideoMusicService.instance.togglePlayPause();
            sendResultToLiya(appCtx, "অডিও পজ করা হয়েছে।", speakResult);
            return;
        }
        if (Music2Service.instance != null && Music2Service.mediaPlayer != null) {
            if (Music2Service.mediaPlayer.isPlaying()) {
                Music2Service.instance.pausePlayback();
            }
            sendResultToLiya(appCtx, "গান পজ করা হয়েছে।", speakResult);
            return;
        }
        sendResultToLiya(appCtx, "কোনো গান বা ভিডিও চলছে না।", speakResult);
    }

    private static void handleResumeCommand(Context appCtx, boolean speakResult) {
        if (isVideoPlayerActive()) {
            VideoPlayerActivity.activeInstance.performVideoCommand("resume", null);
            sendResultToLiya(appCtx, "ভিডিও আবার চালু হয়েছে।", speakResult);
            return;
        }
        if (VideoMusicService.instance != null && VideoMusicService.mediaPlayer != null
                && !VideoMusicService.mediaPlayer.isPlaying()) {
            VideoMusicService.instance.togglePlayPause();
            sendResultToLiya(appCtx, "ব্যাকগ্রাউন্ড অডিও চালু হয়েছে।", speakResult);
            return;
        }
        if (Music2Service.instance != null && Music2Service.mediaPlayer != null) {
            if (!Music2Service.mediaPlayer.isPlaying()) {
                Music2Service.instance.resumePlayback();
            }
            sendResultToLiya(appCtx, "গান চালু করা হয়েছে।", speakResult);
            return;
        }
        if (Music2Service.queueList != null && !Music2Service.queueList.isEmpty()) {
            startServicePlayAtIndex(appCtx, Math.max(0, Music2Service.currentIndex));
            sendResultToLiya(appCtx, "গান চালু করা হয়েছে।", speakResult);
            return;
        }
        handlePlayAudioCommand(appCtx, "", speakResult);
    }

    private static void handleToggleCommand(Context appCtx, boolean speakResult) {
        if (isVideoPlayerActive()) {
            VideoPlayerActivity.activeInstance.performVideoCommand("toggle", null);
            sendResultToLiya(appCtx, "ভিডিও প্লে/পজ করা হয়েছে।", speakResult);
            return;
        }
        if (VideoMusicService.instance != null && VideoMusicService.mediaPlayer != null) {
            VideoMusicService.instance.togglePlayPause();
            sendResultToLiya(appCtx, "অডিও প্লে/পজ করা হয়েছে।", speakResult);
            return;
        }
        if (Music2Service.instance != null) {
            Music2Service.instance.togglePlayPause();
            sendResultToLiya(appCtx, "প্লে/পজ করা হয়েছে।", speakResult);
            return;
        }
        handlePlayAudioCommand(appCtx, "", speakResult);
    }

    private static void handleStopCommand(Context appCtx, boolean speakResult) {
        if (Music2Service.instance != null) {
            Intent stopIntent = new Intent(appCtx, Music2Service.class).setAction(Music2Service.ACTION_STOP);
            appCtx.startService(stopIntent);
        }
        if (VideoMusicService.instance != null) {
            VideoMusicService.instance.stopAudioAndService();
        }
        if (isVideoPlayerActive()) {
            VideoPlayerActivity.activeInstance.performVideoCommand("pause", null);
        }
        sendResultToLiya(appCtx, "প্লেব্যাক বন্ধ করা হয়েছে।", speakResult);
    }

    private static void handleNextCommand(Context appCtx, boolean speakResult) {
        if (isVideoPlayerActive()) {
            VideoPlayerActivity.activeInstance.performVideoCommand("next", null);
            String title = getCurrentVideoTitle();
            sendResultToLiya(appCtx, "পরের ভিডিও: " + title, speakResult);
            return;
        }
        if (VideoMusicService.instance != null && VideoMusicService.mediaPlayer != null) {
            VideoMusicService.instance.playNext();
            sendResultToLiya(appCtx, "পরের ট্র্যাক চালু হয়েছে।", speakResult);
            return;
        }
        if (Music2Service.instance != null && Music2Service.queueList != null && !Music2Service.queueList.isEmpty()) {
            Music2Service.instance.playNext();
            sendResultToLiya(appCtx, "পরের গান: " + getCurrentAudioTitle(), speakResult);
            return;
        }
        handlePlayAudioCommand(appCtx, "", speakResult);
    }

    private static void handlePrevCommand(Context appCtx, boolean speakResult) {
        if (isVideoPlayerActive()) {
            VideoPlayerActivity.activeInstance.performVideoCommand("prev", null);
            sendResultToLiya(appCtx, "আগের ভিডিও: " + getCurrentVideoTitle(), speakResult);
            return;
        }
        if (VideoMusicService.instance != null && VideoMusicService.mediaPlayer != null) {
            VideoMusicService.instance.playPrev();
            sendResultToLiya(appCtx, "আগের ট্র্যাক চালু হয়েছে।", speakResult);
            return;
        }
        if (Music2Service.instance != null && Music2Service.queueList != null && !Music2Service.queueList.isEmpty()) {
            Music2Service.instance.playPrevious();
            sendResultToLiya(appCtx, "আগের গান: " + getCurrentAudioTitle(), speakResult);
            return;
        }
        sendResultToLiya(appCtx, "আগের গান পাওয়া যায়নি।", speakResult);
    }

    private static void handleSeekCommand(Context appCtx, int deltaSec, int absSec, boolean speakResult) {
        if (isVideoPlayerActive()) {
            Intent extra = new Intent();
            extra.putExtra("seek_sec", deltaSec);
            extra.putExtra("seek_abs_sec", absSec);
            VideoPlayerActivity.activeInstance.performVideoCommand("seek", extra);
            sendResultToLiya(appCtx, absSec >= 0 ? ("ভিডিও " + absSec + " সেকেন্ডে নেওয়া হয়েছে।")
                    : ("ভিডিও " + (deltaSec >= 0 ? "+" : "") + deltaSec + " সেকেন্ড টানা হয়েছে।"), speakResult);
            return;
        }
        if (Music2Service.instance != null && Music2Service.mediaPlayer != null) {
            if (absSec >= 0) {
                Music2Service.instance.seekToMs(absSec * 1000);
                sendResultToLiya(appCtx, "গান " + absSec + " সেকেন্ডে নেওয়া হয়েছে।", speakResult);
            } else {
                int step = deltaSec != 0 ? deltaSec : 10;
                Music2Service.instance.seekByMs(step * 1000);
                sendResultToLiya(appCtx, "গান " + (step >= 0 ? "+" : "") + step + " সেকেন্ড টানা হয়েছে।", speakResult);
            }
            return;
        }
        sendResultToLiya(appCtx, "কোনো মিডিয়া চলছে না।", speakResult);
    }

    private static void handleSpeedCommand(Context appCtx, float speed, String dir, boolean speakResult) {
        float target = speed;
        if ("faster".equals(dir) || "up".equals(dir)) {
            target = Math.min(2.5f, (isVideoPlayerActive() ? VideoPlayerActivity.activeInstance.getActiveSpeed() : Music2Service.currentSpeed) + 0.25f);
        } else if ("slower".equals(dir) || "down".equals(dir)) {
            target = Math.max(0.5f, (isVideoPlayerActive() ? VideoPlayerActivity.activeInstance.getActiveSpeed() : Music2Service.currentSpeed) - 0.25f);
        }
        target = Math.max(0.25f, Math.min(3.0f, target));

        if (isVideoPlayerActive()) {
            Intent extra = new Intent();
            extra.putExtra("speed", target);
            VideoPlayerActivity.activeInstance.performVideoCommand("speed", extra);
        } else if (Music2Service.instance != null) {
            Music2Service.instance.setPlaybackSpeed(target);
            AudioPlayerActivity ap = activeAudioPlayerRef.get();
            if (ap != null && !ap.isFinishing()) {
                ap.performCommandAction("refresh_ui", null);
            }
        }
        sendResultToLiya(appCtx, "প্লেব্যাক স্পিড " + target + "x সেট হয়েছে।", speakResult);
    }

    private static void handleShuffleCommand(Context appCtx, String mode, boolean speakResult) {
        if ("on".equals(mode)) Music2Service.isShuffle = true;
        else if ("off".equals(mode)) Music2Service.isShuffle = false;
        else Music2Service.isShuffle = !Music2Service.isShuffle;

        AudioPlayerActivity ap = activeAudioPlayerRef.get();
        if (ap != null && !ap.isFinishing()) ap.performCommandAction("refresh_ui", null);
        sendResultToLiya(appCtx, Music2Service.isShuffle ? "শাফল চালু হয়েছে।" : "শাফল বন্ধ হয়েছে।", speakResult);
    }

    private static void handleRepeatCommand(Context appCtx, String mode, boolean speakResult) {
        if ("on".equals(mode) || "one".equals(mode) || "all".equals(mode)) Music2Service.isRepeat = true;
        else if ("off".equals(mode)) Music2Service.isRepeat = false;
        else Music2Service.isRepeat = !Music2Service.isRepeat;

        AudioPlayerActivity ap = activeAudioPlayerRef.get();
        if (ap != null && !ap.isFinishing()) ap.performCommandAction("refresh_ui", null);
        sendResultToLiya(appCtx, Music2Service.isRepeat ? "রিপিট চালু হয়েছে।" : "রিপিট বন্ধ হয়েছে।", speakResult);
    }

    private static void handleEqualizerCommand(Context appCtx, String preset, boolean speakResult) {
        if (preset == null || preset.isEmpty() || "open".equals(preset)) {
            AudioPlayerActivity ap = activeAudioPlayerRef.get();
            if (ap != null && !ap.isFinishing()) {
                ap.performCommandAction("equalizer", null);
            } else {
                openAudioPlayerUi(appCtx);
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        AudioPlayerActivity p = activeAudioPlayerRef.get();
                        if (p != null && !p.isFinishing()) p.performCommandAction("equalizer", null);
                    }
                }, 450);
            }
            sendResultToLiya(appCtx, "ইকুয়ালাইজার খোলা হয়েছে।", speakResult);
            return;
        }

        if ("off".equals(preset)) {
            Music2Service.isEqEnabled = false;
        } else {
            Music2Service.isEqEnabled = true;
            short[] vals = new short[]{0, 0, 0, 0, 0};
            if (preset.contains("bass")) vals = new short[]{600, 450, 0, 200, 400};
            else if (preset.contains("pop")) vals = new short[]{-100, 250, 450, 200, -100};
            else if (preset.contains("rock")) vals = new short[]{500, 300, -100, 300, 500};
            else if (preset.contains("classic")) vals = new short[]{400, 200, -100, 200, 350};
            System.arraycopy(vals, 0, Music2Service.bandLevels, 0, 5);
            if (preset.contains("bass")) Music2Service.bassStrength = 800;
        }
        Music2Service.applyEqualizerValues();
        AudioPlayerActivity ap = activeAudioPlayerRef.get();
        if (ap != null && !ap.isFinishing()) ap.performCommandAction("refresh_ui", null);
        sendResultToLiya(appCtx, "ইকুয়ালাইজার '" + preset + "' সেট করা হয়েছে।", speakResult);
    }

    private static void handleSleepTimerCommand(Context appCtx, int minutes, boolean speakResult) {
        if (isVideoPlayerActive()) {
            Intent extra = new Intent();
            extra.putExtra("minutes", minutes);
            VideoPlayerActivity.activeInstance.performVideoCommand("sleep_timer", extra);
            sendResultToLiya(appCtx, minutes > 0 ? ("ভিডিও স্লিপ টাইমার " + minutes + " মিনিট সেট হয়েছে।") : "স্লিপ টাইমার বন্ধ করা হয়েছে।", speakResult);
            return;
        }
        if (Music2Service.instance != null) {
            if (minutes <= 0) {
                Music2Service.instance.cancelSleepTimer();
                sendResultToLiya(appCtx, "স্লিপ টাইমার বন্ধ করা হয়েছে।", speakResult);
            } else {
                Music2Service.instance.startSleepTimer(minutes * 60000L);
                sendResultToLiya(appCtx, "স্লিপ টাইমার " + minutes + " মিনিট সেট হয়েছে।", speakResult);
            }
            AudioPlayerActivity ap = activeAudioPlayerRef.get();
            if (ap != null && !ap.isFinishing()) ap.performCommandAction("refresh_ui", null);
            return;
        }
        sendResultToLiya(appCtx, "আগে একটি গান বা ভিডিও চালু করুন।", speakResult);
    }

    private static void handleSetRingtoneCommand(final Context appCtx, final boolean speakResult) {
        AudioPlayerActivity ap = activeAudioPlayerRef.get();
        if (ap != null && !ap.isFinishing()) {
            ap.performCommandAction("ringtone", null);
            sendResultToLiya(appCtx, "বর্তমান গানটি রিংটোন হিসেবে সেট করা হচ্ছে।", speakResult);
            return;
        }
        if (Music2Service.queueList != null && !Music2Service.queueList.isEmpty()
                && Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
            openAudioPlayerUi(appCtx);
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    AudioPlayerActivity p = activeAudioPlayerRef.get();
                    if (p != null && !p.isFinishing()) p.performCommandAction("ringtone", null);
                }
            }, 500);
            sendResultToLiya(appCtx, "রিংটোন সেট করা হচ্ছে।", speakResult);
            return;
        }
        sendResultToLiya(appCtx, "রিংটোন সেট করার জন্য আগে একটি গান চালান।", speakResult);
    }

    private static void handleVideoExtraCommand(Context appCtx, String cmd, boolean speakResult) {
        if (!isVideoPlayerActive()) {
            sendResultToLiya(appCtx, "ভিডিও প্লেয়ার চালু নেই।", speakResult);
            return;
        }
        VideoPlayerActivity.activeInstance.performVideoCommand(cmd, null);
        sendResultToLiya(appCtx, "ভিডিও কমান্ড সম্পন্ন হয়েছে: " + cmd, speakResult);
    }

    // =========================================================================
    // AUDIO CUTTER / TRIMMER COMMAND
    // =========================================================================
    private static void handleCutAudioCommand(final Context appCtx, final Intent intent, final boolean speakResult) {
        final String query = firstNonEmpty(intent.getStringExtra("query"), intent.getStringExtra("item_name"));
        final int startSec = intent.getIntExtra("start_sec", -1);
        final int endSec = intent.getIntExtra("end_sec", -1);
        final String trimMode = safeLower(intent.getStringExtra("trim_mode"));
        final boolean playAfter = intent.getBooleanExtra("play_after", false);

        new Thread(new Runnable() {
            @Override
            public void run() {
                Music2Service.TrackItem target = null;
                if (query != null && !query.trim().isEmpty()) {
                    List<Music2Service.TrackItem> tracks = queryAllAudioTracks(appCtx);
                    int bestScore = 0;
                    for (Music2Service.TrackItem t : tracks) {
                        int s = scoreMatch(query.trim(), t.title + " " + t.artist);
                        if (s > bestScore) {
                            bestScore = s;
                            target = t;
                        }
                    }
                }
                if (target == null && Music2Service.queueList != null
                        && Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
                    target = Music2Service.queueList.get(Music2Service.currentIndex);
                }
                if (target == null) {
                    List<Music2Service.TrackItem> tracks = queryAllAudioTracks(appCtx);
                    if (!tracks.isEmpty()) target = tracks.get(0);
                }

                final Music2Service.TrackItem chosen = target;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (chosen == null) {
                            sendResultToLiya(appCtx, "কাটার জন্য কোনো গান পাওয়া যায়নি।", speakResult);
                            return;
                        }

                        long totalDurMs = chosen.duration > 0 ? chosen.duration : getAudioDurationQuick(appCtx, chosen);
                        if (startSec >= 0 || endSec > 0 || !trimMode.isEmpty()) {
                            long sMs = Math.max(0L, startSec) * 1000L;
                            long eMs = endSec > 0 ? endSec * 1000L : (sMs + 30000L);
                            if ("first".equals(trimMode)) {
                                sMs = 0L;
                                eMs = endSec > 0 ? endSec * 1000L : 30000L;
                            } else if ("middle".equals(trimMode) && totalDurMs > 0) {
                                long len = (endSec > 0 ? endSec * 1000L : 30000L);
                                sMs = Math.max(0L, (totalDurMs / 2L) - (len / 2L));
                                eMs = Math.min(totalDurMs, sMs + len);
                            } else if ("last".equals(trimMode) && totalDurMs > 0) {
                                long len = (endSec > 0 ? endSec * 1000L : 30000L);
                                sMs = Math.max(0L, totalDurMs - len);
                                eMs = totalDurMs;
                            }
                            Toast.makeText(appCtx, "Cutting " + chosen.title + "...", Toast.LENGTH_SHORT).show();
                            NexFileAudioTrimmer.trimAudioAsync(appCtx, chosen.path, chosen.uri, chosen.title, sMs, eMs, playAfter,
                                    new NexFileAudioTrimmer.TrimCallback() {
                                        @Override
                                        public void onTrimSuccess(File outFile, String message) {
                                            sendResultToLiya(appCtx, "গান কাটা সম্পন্ন হয়েছে: " + outFile.getName(), speakResult);
                                        }

                                        @Override
                                        public void onTrimError(String error) {
                                            sendResultToLiya(appCtx, "গান কাটা যায়নি: " + error, speakResult);
                                        }
                                    });
                        } else {
                            Activity act = activeActivityRef.get();
                            if (act == null || act.isFinishing()) {
                                openAudioPlayerUi(appCtx);
                                mainHandler.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        Activity a = activeActivityRef.get();
                                        if (a != null && !a.isFinishing()) {
                                            NexFileAudioTrimmer.showTrimDialog(a, chosen.path, chosen.uri, chosen.title, chosen.duration);
                                        }
                                    }
                                }, 500);
                            } else {
                                NexFileAudioTrimmer.showTrimDialog(act, chosen.path, chosen.uri, chosen.title, chosen.duration);
                            }
                            sendResultToLiya(appCtx, "অডিও কাটার খোলা হয়েছে: " + chosen.title, speakResult);
                        }
                    }
                });
            }
        }).start();
    }

    private static long getAudioDurationQuick(Context ctx, Music2Service.TrackItem item) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            if (item.path != null && new File(item.path).exists()) mmr.setDataSource(item.path);
            else if (item.uri != null) mmr.setDataSource(ctx, item.uri);
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d != null ? Long.parseLong(d) : 0L;
        } catch (Exception ignored) {
            return 0L;
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
    }

    // =========================================================================
    // SCREEN & FOLDER NAVIGATION
    // =========================================================================
    private static void openHomeScreen(Context appCtx) {
        Intent i = new Intent(appCtx, NexFileHomeActivity.class);
        i.putExtra(NexFileHomeActivity.EXTRA_UNLOCKED, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        appCtx.startActivity(i);
    }

    private static void openTargetScreen(Context appCtx, String target, String query) {
        Class<?> cls = NexFileHomeActivity.class;
        if ("downloads".equals(target) || "download".equals(target)) cls = DownloadsActivity.class;
        else if ("audio".equals(target) || "music".equals(target)) cls = AudioActivity.class;
        else if ("videos".equals(target) || "video".equals(target)) cls = VideosActivity.class;
        else if ("images".equals(target) || "photos".equals(target)) cls = ImagesActivity.class;
        else if ("starred".equals(target) || "favorites".equals(target)) cls = StarredActivity.class;
        else if ("safe_folder".equals(target) || "safe".equals(target)) cls = SafeFolderActivity.class;
        else if ("recents".equals(target) || "recent".equals(target)) cls = RecentsActivity.class;
        else if ("internal_storage".equals(target) || "storage".equals(target)) cls = InternalStorageActivity.class;
        else if ("search".equals(target)) cls = SearchActivity.class;
        else if ("extra".equals(target) || "share".equals(target)) cls = ExtraActivity.class;
        else if ("send_share".equals(target) || "quick_share_send".equals(target)) cls = SendShareActivity.class;
        else if ("receive_share".equals(target) || "quick_share_receive".equals(target)) cls = ReceiveShareActivity.class;
        else if ("home".equals(target) || "main".equals(target)) cls = NexFileHomeActivity.class;
        else if ("audio_player".equals(target) || "player".equals(target)) cls = AudioPlayerActivity.class;
        else if ("video_player".equals(target)) cls = VideoPlayerActivity.class;

        Intent i = new Intent(appCtx, cls);
        if (cls == NexFileHomeActivity.class) {
            i.putExtra(NexFileHomeActivity.EXTRA_UNLOCKED, true);
        }
        if (cls == SearchActivity.class && query != null && !query.trim().isEmpty()) {
            i.putExtra("query", query.trim());
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        appCtx.startActivity(i);
    }

    private static void openTargetFolder(Context appCtx, String folderName, boolean speakResult) {
        String clean = folderName != null ? folderName.trim() : "";
        if (clean.isEmpty() || "download".equalsIgnoreCase(clean) || "downloads".equalsIgnoreCase(clean)) {
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dl != null && dl.exists()) {
                Intent i = new Intent(appCtx, InternalStorageActivity.class);
                i.putExtra(EXTRA_FOLDER_PATH, dl.getAbsolutePath());
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                appCtx.startActivity(i);
                sendResultToLiya(appCtx, "Download ফোল্ডার খোলা হয়েছে।", speakResult);
                return;
            }
            openTargetScreen(appCtx, "downloads", null);
            sendResultToLiya(appCtx, "Downloads খোলা হয়েছে।", speakResult);
            return;
        }

        File root = Environment.getExternalStorageDirectory();
        File matched = findFolderRecursive(root, clean, 2);
        if (matched == null) {
            File cand = new File(root, clean);
            if (cand.exists() && cand.isDirectory()) matched = cand;
        }

        if (matched != null && matched.exists()) {
            Intent i = new Intent(appCtx, InternalStorageActivity.class);
            i.putExtra(EXTRA_FOLDER_PATH, matched.getAbsolutePath());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            appCtx.startActivity(i);
            sendResultToLiya(appCtx, matched.getName() + " ফোল্ডার খোলা হয়েছে।", speakResult);
            return;
        }

        // Try accessibility click inside current folder
        NexFileAccessibilityService a11y = NexFileAccessibilityService.getInstance();
        if (a11y != null && a11y.clickByTextOrDesc(clean)) {
            sendResultToLiya(appCtx, clean + " ফোল্ডার খোলা হয়েছে।", speakResult);
            return;
        }
        openSearchWithQuery(appCtx, clean);
        sendResultToLiya(appCtx, clean + " ফোল্ডার খোঁজা হচ্ছে।", speakResult);
    }

    private static File findFolderRecursive(File dir, String targetName, int depth) {
        if (dir == null || !dir.isDirectory() || depth < 0) return null;
        File[] children = dir.listFiles();
        if (children == null) return null;
        String q = targetName.toLowerCase(Locale.ROOT);
        for (File f : children) {
            if (f.isDirectory() && f.getName().equalsIgnoreCase(targetName)) return f;
        }
        for (File f : children) {
            if (f.isDirectory() && f.getName().toLowerCase(Locale.ROOT).contains(q)) return f;
        }
        if (depth > 0) {
            for (File f : children) {
                if (f.isDirectory() && !f.getName().startsWith(".") && !"Android".equalsIgnoreCase(f.getName())) {
                    File sub = findFolderRecursive(f, targetName, depth - 1);
                    if (sub != null) return sub;
                }
            }
        }
        return null;
    }

    private static void openSearchWithQuery(Context appCtx, String query) {
        Intent i = new Intent(appCtx, SearchActivity.class);
        if (query != null) i.putExtra("query", query.trim());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        appCtx.startActivity(i);
    }

    private static void openAccessibilitySettings(Context appCtx) {
        Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        appCtx.startActivity(i);
    }

    // =========================================================================
    // UI AUTOMATION & SCREEN READING
    // =========================================================================
    private static void handleReadScreen(Context appCtx, boolean speakResult) {
        StringBuilder sb = new StringBuilder();
        if (Music2Service.mediaPlayer != null && Music2Service.queueList != null
                && Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
            Music2Service.TrackItem cur = Music2Service.queueList.get(Music2Service.currentIndex);
            sb.append(Music2Service.mediaPlayer.isPlaying() ? "এখন বাজছে: " : "পজ করা আছে: ")
              .append(cur.title).append(". ");
        }
        DirectUiController directCtrl = getActiveDirectController();
        if (directCtrl != null) {
            String directSummary = directCtrl.getDirectScreenSummary();
            if (directSummary != null && !directSummary.trim().isEmpty()) {
                sb.append(directSummary.trim());
            }
        } else {
            NexFileAccessibilityService a11y = NexFileAccessibilityService.getInstance();
            if (a11y != null) {
                sb.append("স্ক্রিনে দেখা যাচ্ছে: ").append(a11y.readScreenSummary());
            } else if (sb.length() == 0) {
                sb.append("NexFile-এর কোনো স্ক্রিন বর্তমানে খোলা নেই।");
            }
        }
        sendResultToLiya(appCtx, sb.toString(), true);
    }

    private static void handleVisualizerCommand(final Context appCtx, final Intent intent, final boolean speakResult) {
        final String modeOrEffect = firstNonEmpty(intent.getStringExtra("preset"), intent.getStringExtra("item_name"), intent.getStringExtra("query"));
        AudioPlayerActivity ap = activeAudioPlayerRef.get();
        if (ap != null && !ap.isFinishing()) {
            Intent extra = new Intent();
            extra.putExtra("effect", modeOrEffect);
            ap.performCommandAction("set_visualizer", extra);
            sendResultToLiya(appCtx, "অডিও ভিজ্যুয়ালাইজার পরিবর্তন করা হয়েছে।", speakResult);
            return;
        }
        openAudioPlayerUi(appCtx);
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                AudioPlayerActivity p = activeAudioPlayerRef.get();
                if (p != null && !p.isFinishing()) {
                    Intent extra = new Intent();
                    extra.putExtra("effect", modeOrEffect);
                    p.performCommandAction("set_visualizer", extra);
                }
            }
        }, 450);
        sendResultToLiya(appCtx, "অডিও প্লেয়ার খুলে ভিজ্যুয়ালাইজার সেট করা হচ্ছে।", speakResult);
    }

    private static void handleUiAutomationCommand(final Context appCtx,
                                                  final Intent intent,
                                                  final String cmd,
                                                  final boolean speakResult) {
        if ("home".equals(cmd)) {
            openHomeScreen(appCtx);
            sendResultToLiya(appCtx, "NexFile হোমে যাওয়া হয়েছে।", speakResult);
            return;
        }
        DirectUiController directCtrl = getActiveDirectController();
        if (directCtrl != null && directCtrl.onDirectUiCommand(cmd, intent, speakResult)) {
            return;
        }
        if ("back".equals(cmd)) {
            Activity active = activeActivityRef.get();
            if (active != null && !active.isFinishing()) {
                active.onBackPressed();
                sendResultToLiya(appCtx, "পিছনে যাওয়া হয়েছে।", speakResult);
                return;
            }
        }
        final NexFileAccessibilityService a11y = NexFileAccessibilityService.getInstance();
        if (a11y == null) {
            // Try fallback for open_item with item_name even without accessibility!
            if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
                String name = firstNonEmpty(intent.getStringExtra("item_name"), intent.getStringExtra("query"));
                if (!name.isEmpty()) {
                    handlePlayAnyMedia(appCtx, name, speakResult);
                    return;
                }
            }
            sendResultToLiya(appCtx, "স্ক্রিনের আইটেম নিয়ন্ত্রণ করতে দয়া করে Accessibility সেটিংস থেকে NexFile চালু করুন।", speakResult);
            return;
        }

        if ("back".equals(cmd)) {
            a11y.performBackAction();
            sendResultToLiya(appCtx, "পিছনে যাওয়া হয়েছে।", speakResult);
            return;
        }
        if ("home".equals(cmd)) {
            openHomeScreen(appCtx);
            sendResultToLiya(appCtx, "NexFile হোমে যাওয়া হয়েছে।", speakResult);
            return;
        }
        if ("scroll".equals(cmd)) {
            String dir = safeLower(intent.getStringExtra("direction"));
            a11y.performScroll(dir.isEmpty() ? "down" : dir);
            sendResultToLiya(appCtx, ("up".equals(dir) ? "উপরে স্ক্রল করা হয়েছে।" : "নিচে স্ক্রল করা হয়েছে।"), speakResult);
            return;
        }
        if ("select_all".equals(cmd)) {
            a11y.performSelectAllFlow();
            sendResultToLiya(appCtx, "সব আইটেম সিলেক্ট করা হয়েছে।", speakResult);
            return;
        }
        if ("clear_selection".equals(cmd)) {
            a11y.performBackAction();
            sendResultToLiya(appCtx, "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return;
        }
        if ("click_item".equals(cmd) || "open_item".equals(cmd)) {
            String name = firstNonEmpty(intent.getStringExtra("item_name"), intent.getStringExtra("query"));
            int idx = intent.getIntExtra("index_start", -1);
            boolean fromBottom = intent.getBooleanExtra("from_bottom", false);
            if (idx > 0 && a11y.clickItemAt(idx, fromBottom)) {
                sendResultToLiya(appCtx, idx + " নম্বর আইটেম খোলা হয়েছে।", speakResult);
                return;
            }
            if (!name.isEmpty()) {
                if (a11y.clickByTextOrDesc(name)) {
                    sendResultToLiya(appCtx, name + " ওপেন করা হয়েছে।", speakResult);
                } else {
                    handlePlayAnyMedia(appCtx, name, speakResult);
                }
                return;
            }
            sendResultToLiya(appCtx, "কোন ফাইল বা বাটন ওপেন করবো বোঝা যায়নি।", speakResult);
            return;
        }
        if ("select_items".equals(cmd)) {
            int[] rawArr = intent.getIntArrayExtra("indices");
            List<Integer> idxList = new ArrayList<Integer>();
            if (rawArr != null) {
                for (int v : rawArr) idxList.add(v);
            }
            int s = intent.getIntExtra("index_start", 1);
            int e = intent.getIntExtra("index_end", s);
            boolean fromBottom = intent.getBooleanExtra("from_bottom", false);
            String itemName = intent.getStringExtra("item_name");
            a11y.selectItemsStaggered(idxList, s, e, fromBottom, itemName, new Runnable() {
                @Override
                public void run() {
                    sendResultToLiya(appCtx, "আইটেম মার্ক করা সম্পন্ন হয়েছে।", speakResult);
                }
            });
            return;
        }
        if ("rename_item".equals(cmd)) {
            final String newName = intent.getStringExtra("new_name");
            a11y.performRenameFlow(newName, new Runnable() {
                @Override
                public void run() {
                    sendResultToLiya(appCtx, "রিনেম সম্পন্ন হয়েছে: " + newName, speakResult);
                }
            });
            return;
        }
        if ("delete_selected".equals(cmd)) {
            a11y.performDeleteFlow(new Runnable() {
                @Override
                public void run() {
                    sendResultToLiya(appCtx, "ডিলিট সম্পন্ন হয়েছে।", speakResult);
                }
            });
            return;
        }
        if ("share_selected".equals(cmd)) {
            a11y.performShareFlow();
            sendResultToLiya(appCtx, "শেয়ার অপশন খোলা হয়েছে।", speakResult);
            return;
        }
        if ("star_selected".equals(cmd)) {
            if (activeAudioPlayerRef.get() != null) {
                activeAudioPlayerRef.get().performCommandAction("star", null);
            } else if (isVideoPlayerActive()) {
                VideoPlayerActivity.activeInstance.performVideoCommand("star", null);
            } else {
                a11y.clickByTextOrDesc("Starred");
            }
            sendResultToLiya(appCtx, "স্টার্ড আপডেট করা হয়েছে।", speakResult);
            return;
        }
    }

    // =========================================================================
    // DEVICE MEDIA QUERY & FUZZY MATCHING
    // =========================================================================
    private static List<Music2Service.TrackItem> queryAllAudioTracks(Context ctx) {
        List<Music2Service.TrackItem> list = new ArrayList<Music2Service.TrackItem>();
        Set<String> seenPaths = new LinkedHashSet<String>();
        try {
            ContentResolver cr = ctx.getContentResolver();
            Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] proj = new String[]{
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.DISPLAY_NAME,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.SIZE
            };
            Cursor c = cr.query(uri, proj, null, null, MediaStore.Audio.Media.DATE_ADDED + " DESC");
            if (c != null) {
                try {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        String title = c.getString(1);
                        String disp = c.getString(2);
                        String artist = c.getString(3);
                        String path = c.getString(4);
                        long dur = c.getLong(5);
                        long size = c.getLong(6);
                        if ((title == null || title.trim().isEmpty()) && disp != null) title = disp;
                        if (path != null && seenPaths.contains(path)) continue;
                        if (path != null) seenPaths.add(path);
                        Uri trackUri = ContentUris.withAppendedId(uri, id);
                        list.add(new Music2Service.TrackItem(title, artist, path, trackUri, dur, size));
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Exception ignored) {}

        // Filesystem fallback for Music & Download folders
        scanAudioFolderFallback(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), seenPaths, list);
        scanAudioFolderFallback(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), seenPaths, list);
        return list;
    }

    private static void scanAudioFolderFallback(File dir, Set<String> seen, List<Music2Service.TrackItem> out) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()) {
                String low = f.getName().toLowerCase(Locale.ROOT);
                if (low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".wav")
                        || low.endsWith(".aac") || low.endsWith(".ogg") || low.endsWith(".flac")) {
                    String p = f.getAbsolutePath();
                    if (!seen.contains(p)) {
                        seen.add(p);
                        out.add(new Music2Service.TrackItem(f.getName(), "Local Audio", p, Uri.fromFile(f), 0L, f.length()));
                    }
                }
            }
        }
    }

    private static List<VideoPlayerActivity.VideoItem> queryAllVideos(Context ctx) {
        List<VideoPlayerActivity.VideoItem> list = new ArrayList<VideoPlayerActivity.VideoItem>();
        Set<String> seen = new LinkedHashSet<String>();
        try {
            ContentResolver cr = ctx.getContentResolver();
            Uri uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            String[] proj = new String[]{
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.TITLE,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.SIZE
            };
            Cursor c = cr.query(uri, proj, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
            if (c != null) {
                try {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        String title = c.getString(1);
                        String disp = c.getString(2);
                        String path = c.getString(3);
                        long dur = c.getLong(4);
                        long sz = c.getLong(5);
                        if (sz <= 0 && path != null) { try { sz = new File(path).length(); } catch (Exception ignored) {} }
                        if (path != null) videoSizeByPath.put(path, sz);
                        if (disp != null && !disp.trim().isEmpty()) title = disp;
                        if (path != null && seen.contains(path)) continue;
                        if (path != null) seen.add(path);
                        Uri vUri = ContentUris.withAppendedId(uri, id);
                        VideoPlayerActivity.VideoItem vi = new VideoPlayerActivity.VideoItem(title, path, vUri);
                        vi.durationMs = dur;
                        list.add(vi);
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Exception ignored) {}
        return list;
    }

    private static int scoreMatch(String query, String candidate) {
        return LiyaPhoneToolsHelper.scoreFuzzyTextMatch(query, candidate);
    }

    private static String normalizeSearchText(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT)
                .replaceAll("\\.(mp3|m4a|wav|aac|ogg|flac|mp4|mkv|avi|webm|mov)$", "")
                .replace('_', ' ')
                .replace('-', ' ')
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String getCurrentAudioTitle() {
        if (Music2Service.queueList != null && Music2Service.currentIndex >= 0
                && Music2Service.currentIndex < Music2Service.queueList.size()) {
            return Music2Service.queueList.get(Music2Service.currentIndex).title;
        }
        return "Audio";
    }

    private static String getCurrentVideoTitle() {
        if (VideoPlayerActivity.activePlaylist != null && VideoPlayerActivity.currentVideoIndex >= 0
                && VideoPlayerActivity.currentVideoIndex < VideoPlayerActivity.activePlaylist.size()) {
            return VideoPlayerActivity.activePlaylist.get(VideoPlayerActivity.currentVideoIndex).title;
        }
        return "Video";
    }

    public static void sendResultToLiya(Context appCtx, String message, boolean speak) {
        if (appCtx == null) return;
        try {
            Intent res = new Intent(ACTION_SCREEN_RESULT);
        res.setPackage(LIYA_PACKAGE);
            res.setPackage(LIYA_PACKAGE);
            res.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            res.putExtra("sender_pkg", appCtx.getPackageName());
            res.putExtra("owner_token", OWNER_TOKEN);
            res.putExtra("summary", message);
            res.putExtra("speak", speak);
            appCtx.sendBroadcast(res);
        } catch (Exception ignored) {}
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    private static String firstNonEmpty(String a, String b) {
        if (a != null && !a.trim().isEmpty()) return a.trim();
        return b != null ? b.trim() : "";
    }

    private static String firstNonEmpty(String a, String b, String c) {
        if (a != null && !a.trim().isEmpty()) return a.trim();
        if (b != null && !b.trim().isEmpty()) return b.trim();
        return c != null ? c.trim() : "";
    }

    // =========================================================================
    // SMART LIVE SYNC BRIDGE FOR LIYA BABY (REAL INVENTORY, STATE & QUIET PLAY)
    // =========================================================================
    public static boolean isAnyNexFileMediaPlaying() {
        try {
            if (Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying()) return true;
        } catch (Exception ignored) {}
        try {
            if (VideoMusicService.mediaPlayer != null && VideoMusicService.mediaPlayer.isPlaying()) return true;
        } catch (Exception ignored) {}
        try {
            if (VideoPlayerActivity.activeInstance != null && !VideoPlayerActivity.activeInstance.isFinishing()
                    && VideoPlayerActivity.activeInstance.isCurrentlyPlaying()) return true;
        } catch (Exception ignored) {}
        return false;
    }

    private static String formatDurationMmSs(long ms) {
        if (ms <= 0) return "0:00";
        long totalSec = ms / 1000L;
        long hrs = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hrs > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs);
        }
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    private static String formatSizeMb(long bytes) {
        if (bytes <= 0) return "0 MB";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb < 0.1) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", mb);
    }

    private static String getFolderNameFromPath(String path) {
        if (path == null || path.trim().isEmpty()) return "";
        try {
            File parent = new File(path).getParentFile();
            return parent != null ? parent.getName() : "";
        } catch (Exception e) {
            return "";
        }
    }

    public static String inspectNexFileLiveStateJson(Context ctx, String scope, String query, int limit) {
        JSONObject root = new JSONObject();
        try {
            String sc = scope != null ? scope.trim().toLowerCase(Locale.ROOT) : "all";
            String cleanQ = query != null ? query.trim() : "";
            int maxItems = limit > 0 ? Math.min(limit, 35) : 15;

            Activity act = activeActivityRef.get();
            String activeScreen = (act != null && !act.isFinishing()) ? act.getClass().getSimpleName() : "none";
            String screenSummary = "";
            DirectUiController directCtrl = getActiveDirectController();
            if (directCtrl != null) {
                try {
                    String s = directCtrl.getDirectScreenSummary();
                    if (s != null) screenSummary = s.trim();
                } catch (Exception ignored) {}
            } else {
                NexFileAccessibilityService a11y = NexFileAccessibilityService.getInstance();
                if (a11y != null) {
                    try { screenSummary = a11y.readScreenSummary(); } catch (Exception ignored) {}
                }
            }
            root.put("active_screen", activeScreen);
            root.put("screen_summary", screenSummary.isEmpty() ? "NexFile-এর কোনো স্ক্রিন বর্তমানে খোলা নেই।" : screenSummary);

            JSONObject playback = new JSONObject();
            boolean isPlaying = false;
            boolean isPaused = false;
            String mediaType = "none";
            String curTitle = "";
            String curArtist = "";
            long posMs = 0;
            long durMs = 0;

            if (isVideoPlayerActive()) {
                mediaType = "video";
                curTitle = getCurrentVideoTitle();
                isPlaying = VideoPlayerActivity.activeInstance.isCurrentlyPlaying();
                isPaused = !isPlaying;
                posMs = VideoPlayerActivity.activeInstance.getCurrentPlaybackPositionMs();
                durMs = VideoPlayerActivity.activeInstance.getTotalDurationMs();
            } else if (VideoMusicService.instance != null && VideoMusicService.mediaPlayer != null) {
                mediaType = "audio";
                curTitle = getCurrentVideoTitle();
                try {
                    isPlaying = VideoMusicService.mediaPlayer.isPlaying();
                    isPaused = !isPlaying;
                    posMs = VideoMusicService.mediaPlayer.getCurrentPosition();
                    durMs = VideoMusicService.mediaPlayer.getDuration();
                } catch (Exception ignored) {}
            } else if (Music2Service.mediaPlayer != null && Music2Service.queueList != null
                    && Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
                Music2Service.TrackItem cur = Music2Service.queueList.get(Music2Service.currentIndex);
                mediaType = "audio";
                curTitle = cur.title;
                curArtist = cur.artist != null ? cur.artist : "";
                durMs = cur.duration;
                try {
                    isPlaying = Music2Service.mediaPlayer.isPlaying();
                    isPaused = !isPlaying;
                    posMs = Music2Service.mediaPlayer.getCurrentPosition();
                    if (durMs <= 0) durMs = Music2Service.mediaPlayer.getDuration();
                } catch (Exception ignored) {}
            }
            playback.put("is_playing", isPlaying);
            playback.put("is_paused", isPaused);
            playback.put("media_type", mediaType);
            playback.put("title", curTitle);
            playback.put("artist", curArtist);
            playback.put("position", formatDurationMmSs(posMs));
            playback.put("duration", formatDurationMmSs(durMs));
            root.put("playback", playback);

            List<Music2Service.TrackItem> audios = queryAllAudioTracks(ctx);
            List<VideoPlayerActivity.VideoItem> videos = queryAllVideos(ctx);

            long totalAudioBytes = 0L;
            for (Music2Service.TrackItem t : audios) totalAudioBytes += Math.max(0L, t.size);
            long totalVideoBytes = 0L;
            for (VideoPlayerActivity.VideoItem v : videos) {
                Long szObj = v.path != null ? videoSizeByPath.get(v.path) : null;
                long sz = szObj != null ? szObj : 0L;
                if (sz <= 0 && v.path != null) { try { sz = new File(v.path).length(); } catch (Exception ignored) {} }
                totalVideoBytes += Math.max(0L, sz);
            }

            root.put("audio_count", audios.size());
            root.put("audio_total_size", formatSizeMb(totalAudioBytes));
            root.put("video_count", videos.size());
            root.put("video_total_size", formatSizeMb(totalVideoBytes));

            if (!"video".equals(sc)) {
                JSONArray aArr = new JSONArray();
                for (int i = 0; i < audios.size() && i < maxItems; i++) {
                    Music2Service.TrackItem t = audios.get(i);
                    JSONObject o = new JSONObject();
                    o.put("index", i + 1);
                    o.put("title", t.title);
                    o.put("artist", t.artist != null ? t.artist : "");
                    o.put("duration", formatDurationMmSs(t.duration));
                    o.put("size", formatSizeMb(t.size));
                    o.put("folder", getFolderNameFromPath(t.path));
                    aArr.put(o);
                }
                root.put("audio_list", aArr);
            }

            if (!"audio".equals(sc)) {
                JSONArray vArr = new JSONArray();
                for (int i = 0; i < videos.size() && i < maxItems; i++) {
                    VideoPlayerActivity.VideoItem v = videos.get(i);
                    Long szObj = v.path != null ? videoSizeByPath.get(v.path) : null;
                    long sz = szObj != null ? szObj : 0L;
                    JSONObject o = new JSONObject();
                    o.put("index", i + 1);
                    o.put("title", v.title);
                    o.put("duration", formatDurationMmSs(v.durationMs));
                    o.put("size", formatSizeMb(sz));
                    o.put("folder", getFolderNameFromPath(v.path));
                    vArr.put(o);
                }
                root.put("video_list", vArr);
            }

            if (!cleanQ.isEmpty()) {
                List<JSONObject> matched = new ArrayList<JSONObject>();
                if (!"video".equals(sc)) {
                    for (Music2Service.TrackItem t : audios) {
                        int s = scoreMatch(cleanQ, t.title + " " + t.artist + " " + getFolderNameFromPath(t.path));
                        if (s >= 90) {
                            JSONObject o = new JSONObject();
                            o.put("type", "audio");
                            o.put("title", t.title);
                            o.put("artist", t.artist != null ? t.artist : "");
                            o.put("duration", formatDurationMmSs(t.duration));
                            o.put("size", formatSizeMb(t.size));
                            o.put("folder", getFolderNameFromPath(t.path));
                            o.put("_score", s);
                            matched.add(o);
                        }
                    }
                }
                if (!"audio".equals(sc)) {
                    for (VideoPlayerActivity.VideoItem v : videos) {
                        int s = scoreMatch(cleanQ, v.title + " " + getFolderNameFromPath(v.path));
                        if (s >= 90) {
                            Long szObj = v.path != null ? videoSizeByPath.get(v.path) : null;
                            long sz = szObj != null ? szObj : 0L;
                            JSONObject o = new JSONObject();
                            o.put("type", "video");
                            o.put("title", v.title);
                            o.put("duration", formatDurationMmSs(v.durationMs));
                            o.put("size", formatSizeMb(sz));
                            o.put("folder", getFolderNameFromPath(v.path));
                            o.put("_score", s);
                            matched.add(o);
                        }
                    }
                }
                Collections.sort(matched, new Comparator<JSONObject>() {
                    @Override
                    public int compare(JSONObject a, JSONObject b) {
                        return Integer.compare(b.optInt("_score", 0), a.optInt("_score", 0));
                    }
                });
                JSONArray mArr = new JSONArray();
                for (int i = 0; i < matched.size() && i < 12; i++) {
                    JSONObject item = matched.get(i);
                    item.remove("_score");
                    mArr.put(item);
                }
                root.put("query_matches", mArr);
            }
        } catch (Exception e) {
            try { root.put("error", e.getMessage()); } catch (Exception ignored) {}
        }
        return root.toString();
    }

    public static String executeControlCommandSync(final Context ctx, final NexFileCommandParser.ParsedCommand cmd, final long playDelayMs) {
        JSONObject res = new JSONObject();
        try {
            if (ctx == null || cmd == null) {
                res.put("status", "error");
                res.put("message", "Invalid command");
                return res.toString();
            }
            final Context appCtx = ctx.getApplicationContext();
            NexFileHomeActivity.unlockedInCurrentSession = true;
            final String c = safeLower(cmd.command);
            final String q = firstNonEmpty(cmd.query, cmd.itemName);

            if ("query_nexfile".equals(c) || "list_audio".equals(c) || "list_video".equals(c) || "get_status".equals(c) || "read_screen".equals(c)) {
                String scope = "list_audio".equals(c) ? "audio" : ("list_video".equals(c) ? "video" : "all");
                return inspectNexFileLiveStateJson(appCtx, scope, q, 20);
            }

            if ("play_audio".equals(c) || "play_song".equals(c) || "play_music".equals(c)) {
                return prepareAndPlayMediaSync(appCtx, "audio", q, playDelayMs);
            }
            if ("play_video".equals(c)) {
                return prepareAndPlayMediaSync(appCtx, "video", q, playDelayMs);
            }
            if ("play_media".equals(c)) {
                return prepareAndPlayMediaSync(appCtx, "any", q, playDelayMs);
            }

            if ("media_next".equals(c) || "next".equals(c)) {
                mainHandler.post(new Runnable() {
                    @Override public void run() { handleNextCommand(appCtx, false); }
                });
                if (isVideoPlayerActive()) {
                    res.put("status", "switched_next");
                    res.put("media_type", "video");
                    res.put("message", "পরের ভিডিও চালু করা হয়েছে।");
                } else {
                    res.put("status", "switched_next");
                    res.put("media_type", "audio");
                    res.put("message", "পরের গান চালু করা হয়েছে।");
                }
                return res.toString();
            }

            if ("media_prev".equals(c) || "prev".equals(c)) {
                mainHandler.post(new Runnable() {
                    @Override public void run() { handlePrevCommand(appCtx, false); }
                });
                res.put("status", "switched_prev");
                res.put("message", "আগের ট্র্যাক চালু করা হয়েছে।");
                return res.toString();
            }

            final Intent synth = new Intent(ACTION_LIYA_COMMAND);
            synth.setPackage(appCtx.getPackageName());
            synth.putExtras(cmd.toBundle("owner@sync"));
            synth.putExtra("speak_result", false);
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    dispatchCommandOnMain(appCtx, synth, c, false);
                }
            });

            res.put("status", "executed");
            res.put("command", c);
            if (!cmd.targetScreen.isEmpty()) res.put("target_screen", cmd.targetScreen);
            if (!cmd.targetFolder.isEmpty()) res.put("target_folder", cmd.targetFolder);
            res.put("message", "Command executed: " + c);
        } catch (Exception e) {
            try {
                res.put("status", "error");
                res.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return res.toString();
    }

    private static String prepareAndPlayMediaSync(final Context appCtx, final String mediaMode, final String cleanQ, final long playDelayMs) {
        JSONObject res = new JSONObject();
        try {
            final List<Music2Service.TrackItem> audios = queryAllAudioTracks(appCtx);
            final List<VideoPlayerActivity.VideoItem> videos = queryAllVideos(appCtx);

            if (cleanQ == null || cleanQ.trim().isEmpty()) {
                res.put("status", "needs_clarification");
                res.put("audio_count", audios.size());
                res.put("video_count", videos.size());
                JSONArray aSamples = new JSONArray();
                for (int i = 0; i < audios.size() && i < 6; i++) {
                    Music2Service.TrackItem t = audios.get(i);
                    aSamples.put(new JSONObject()
                            .put("title", t.title)
                            .put("duration", formatDurationMmSs(t.duration))
                            .put("size", formatSizeMb(t.size)));
                }
                JSONArray vSamples = new JSONArray();
                for (int i = 0; i < videos.size() && i < 6; i++) {
                    VideoPlayerActivity.VideoItem v = videos.get(i);
                    Long szObj = v.path != null ? videoSizeByPath.get(v.path) : null;
                    long sz = szObj != null ? szObj : 0L;
                    vSamples.put(new JSONObject()
                            .put("title", v.title)
                            .put("duration", formatDurationMmSs(v.durationMs))
                            .put("size", formatSizeMb(sz)));
                }
                res.put("sample_audios", aSamples);
                res.put("sample_videos", vSamples);
                res.put("instruction", "Ask the user first whether they want Audio or Video and which song name before playing anything.");
                return res.toString();
            }

            int bestAudIdx = -1;
            int bestAudScore = 0;
            if ("audio".equals(mediaMode) || "any".equals(mediaMode)) {
                for (int i = 0; i < audios.size(); i++) {
                    Music2Service.TrackItem t = audios.get(i);
                    int s = scoreMatch(cleanQ, t.title + " " + t.artist + " " + (t.path != null ? t.path : ""));
                    if (s > bestAudScore) {
                        bestAudScore = s;
                        bestAudIdx = i;
                    }
                }
            }

            int bestVidIdx = -1;
            int bestVidScore = 0;
            if ("video".equals(mediaMode) || "any".equals(mediaMode)) {
                for (int i = 0; i < videos.size(); i++) {
                    VideoPlayerActivity.VideoItem v = videos.get(i);
                    int s = scoreMatch(cleanQ, v.title + " " + (v.path != null ? v.path : ""));
                    if (s > bestVidScore) {
                        bestVidScore = s;
                        bestVidIdx = i;
                    }
                }
            }

            final int MIN_MATCH_SCORE = 90;
            boolean playVideo = false;
            boolean found = false;

            if ("video".equals(mediaMode)) {
                found = bestVidIdx >= 0 && bestVidScore >= MIN_MATCH_SCORE;
                playVideo = true;
            } else if ("audio".equals(mediaMode)) {
                found = bestAudIdx >= 0 && bestAudScore >= MIN_MATCH_SCORE;
                playVideo = false;
            } else {
                if (bestVidScore > bestAudScore && bestVidScore >= MIN_MATCH_SCORE && bestVidIdx >= 0) {
                    found = true;
                    playVideo = true;
                } else if (bestAudScore >= MIN_MATCH_SCORE && bestAudIdx >= 0) {
                    found = true;
                    playVideo = false;
                }
            }

            if (!found) {
                res.put("status", "not_found");
                res.put("requested", cleanQ);
                res.put("requested_type", mediaMode);

                JSONArray crossMatches = new JSONArray();
                if ("video".equals(mediaMode)) {
                    for (int i = 0; i < audios.size(); i++) {
                        int s = scoreMatch(cleanQ, audios.get(i).title);
                        if (s >= MIN_MATCH_SCORE) {
                            crossMatches.put(new JSONObject().put("type", "audio").put("title", audios.get(i).title).put("duration", formatDurationMmSs(audios.get(i).duration)));
                            if (crossMatches.length() >= 3) break;
                        }
                    }
                } else if ("audio".equals(mediaMode)) {
                    for (int i = 0; i < videos.size(); i++) {
                        int s = scoreMatch(cleanQ, videos.get(i).title);
                        if (s >= MIN_MATCH_SCORE) {
                            crossMatches.put(new JSONObject().put("type", "video").put("title", videos.get(i).title).put("duration", formatDurationMmSs(videos.get(i).durationMs)));
                            if (crossMatches.length() >= 3) break;
                        }
                    }
                }
                res.put("other_type_matches", crossMatches);

                JSONArray alts = new JSONArray();
                if ("video".equals(mediaMode)) {
                    for (int i = 0; i < videos.size() && i < 6; i++) {
                        alts.put(videos.get(i).title + " (" + formatDurationMmSs(videos.get(i).durationMs) + ")");
                    }
                } else {
                    for (int i = 0; i < audios.size() && i < 6; i++) {
                        alts.put(audios.get(i).title + " (" + formatDurationMmSs(audios.get(i).duration) + ")");
                    }
                }
                res.put("available_alternatives", alts);
                res.put("instruction", "Tell the user this requested song/video was not found, mention any other-type match or available alternatives, and ask which one to play.");
                return res.toString();
            }

            long delay = Math.max(0L, playDelayMs);
            if (playVideo) {
                final int targetIdx = bestVidIdx;
                final VideoPlayerActivity.VideoItem chosen = videos.get(targetIdx);
                Long szObj = chosen.path != null ? videoSizeByPath.get(chosen.path) : null;
                long sz = szObj != null ? szObj : 0L;
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        startVideoQueueAndOpenPlayer(appCtx, videos, targetIdx);
                    }
                }, delay);
                res.put("status", "will_play");
                res.put("media_type", "video");
                res.put("title", chosen.title);
                res.put("duration", formatDurationMmSs(chosen.durationMs));
                res.put("size", formatSizeMb(sz));
                res.put("folder", getFolderNameFromPath(chosen.path));
                res.put("instruction", "Say ONLY a brief Bangla confirmation like 'আমি " + chosen.title + " ভিডিওটি চালু করছি।' and STAY COMPLETELY SILENT afterwards while it plays.");
            } else {
                final int targetIdx = bestAudIdx;
                final Music2Service.TrackItem chosen = audios.get(targetIdx);
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        startQueueAndOpenPlayer(appCtx, audios, targetIdx, "ALL AUDIO", true);
                    }
                }, delay);
                res.put("status", "will_play");
                res.put("media_type", "audio");
                res.put("title", chosen.title);
                res.put("artist", chosen.artist != null ? chosen.artist : "");
                res.put("duration", formatDurationMmSs(chosen.duration));
                res.put("size", formatSizeMb(chosen.size));
                res.put("folder", getFolderNameFromPath(chosen.path));
                res.put("instruction", "Say ONLY a brief Bangla confirmation like 'আমি " + chosen.title + " গানটি চালু করছি।' and STAY COMPLETELY SILENT afterwards while the song plays.");
            }
        } catch (Exception e) {
            try {
                res.put("status", "error");
                res.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return res.toString();
    }
}
