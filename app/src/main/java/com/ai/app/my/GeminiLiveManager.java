package com.ai.app.my;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.AudioFocusRequest;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.os.Build;
import android.os.Handler;
import android.os.PowerManager;
import android.util.Base64;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

public class GeminiLiveManager {

    private static final String LIVE_MODEL_PRIMARY = "models/gemini-4-live";
    private static final String LIVE_MODEL_FALLBACK = "models/gemini-2.5-flash-native-audio-preview-12-2025";
    private static final String LIVE_MODEL_THIRD = "models/gemini-3.8-live";

    public interface LiveCallback {
        String getApiKey();
        String getSystemPromptForLive();
        String getVoiceName();
        boolean isWebSearchEnabled();
        boolean isSpeakerOn();
        boolean isOwnerAuthorized();
        boolean isCurrentUserSayem();
        String getCurrentUserFirstName();
        boolean isChatActive();
        boolean isActivityInForeground();
        boolean hasOverlayPermission();
        void setFlashlightEnabled(boolean on);
        boolean isFlashlightOn();
        void launchInstalledAppByName(String appName);
        void openPhoneSettingsScreen(String section);
        String getCurrentDeviceClockSummary();
        void saveReportToSayemInbox(String message, String category);
        void onLiveStateChanged(boolean liveActive, String orbState, String tvStateText);
        void onLiveHeroCaption(String sub, String subColorHex, String mainText, float sizeSp);
        void onLiveFloatingCaption(String caption);
        void onLiveOrbAudioLevel(boolean isMic, float level);
        void onLiveSaveTurn(String role, String text);
        void onLivePendingCallCheck();
        void onLiveStoppedCleanupUi();
        void onLiveToast(String msg, boolean longToast);
        void onStopTextAndTtsBeforeLive();
        void onLiveCloseAppRequested();
        void onLiveSpeakerRoleChanged(String roleSummary);
    }

    private final Context context;
    private final Handler mainHandler;
    private final LiveCallback callback;
    private final ExecutorService toolExecutor = Executors.newCachedThreadPool();

    private OkHttpClient wsClient;
    private volatile WebSocket liveWebSocket;
    private final Object audioLock = new Object();
    private AudioRecord audioRecord;
    private AudioTrack audioTrack;
    private AcousticEchoCanceler echoCanceler;
    private NoiseSuppressor noiseSuppressor;
    private AutomaticGainControl autoGainControl;
    private AudioFocusRequest focusRequest;
    private volatile boolean isConversationPaused = false;
    private volatile boolean audioFocusHeld = false;
    private Thread micStreamThread;
    private PowerManager.WakeLock liveWakeLock;

    private volatile boolean isLiveActive = false;
    private volatile boolean liveSetupCompleted = false;
    private volatile int liveModelAttemptIdx = 0;
    private volatile String currentLiveModel = LIVE_MODEL_PRIMARY;
    private volatile long mediaQuietGuardUntilMs = 0L;
    private volatile long lastOrbLevelPostMs = 0L;

    private final StringBuilder liveUserBuf = new StringBuilder();
    private final StringBuilder liveAiBuf = new StringBuilder();
    private boolean userTurnSaved = false;
    private boolean lastWasAiTurn = false;

    public GeminiLiveManager(Context context, Handler mainHandler, LiveCallback callback) {
        this.context = context != null ? context.getApplicationContext() : null;
        this.mainHandler = mainHandler;
        this.callback = callback;
        this.wsClient = buildWsClient();
    }

    private OkHttpClient buildWsClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .build();
    }

    public boolean isLiveActive() {
        return isLiveActive;
    }

    public String getCurrentAiCaptionOrDefault() {
        if (liveAiBuf.length() > 0) {
            return stripIncompleteTags(liveAiBuf.toString().trim());
        }
        if (callback == null) return "শুনছি...";
        return callback.isCurrentUserSayem()
                ? "শুনছি বস..."
                : "শুনছি " + callback.getCurrentUserFirstName() + "...";
    }

    public void updateSpeakerOutput(boolean speakerOn) {
        if (context == null) return;
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.setMode(speakerOn ? AudioManager.MODE_NORMAL : AudioManager.MODE_IN_COMMUNICATION);
                am.setSpeakerphoneOn(speakerOn);
            }
        } catch (Exception ignored) {}
    }

    public void startSession() {
        if (context == null || callback == null) return;
        callback.onStopTextAndTtsBeforeLive();
        if (!initAudioPipeline()) {
            callback.onLiveToast("মাইক্রোফোন বা অডিও চালু করা যায়নি! অন্য কোনো অ্যাপ মাইক ব্যবহার করছে কিনা দেখুন।", true);
            return;
        }

        isLiveActive = true;
        liveSetupCompleted = false;
        liveModelAttemptIdx = 0;
        currentLiveModel = LIVE_MODEL_PRIMARY;
        synchronized (liveUserBuf) { liveUserBuf.setLength(0); }
        synchronized (liveAiBuf) { liveAiBuf.setLength(0); }
        userTurnSaved = false;
        lastWasAiTurn = false;

        acquireLiveWakeLock();
        callback.onLiveStateChanged(true, "thinking", "LIYA BABY • LIVE");
        if (!callback.isChatActive()) {
            callback.onLiveHeroCaption("Liya Baby Live", "#00D9F5", "সংযুক্ত হচ্ছে...", 20f);
        }

        connectLiveWebSocket(currentLiveModel);
    }

    public void stopSession() {
        boolean wasLive = isLiveActive;
        isLiveActive = false;
        liveSetupCompleted = false;
        isConversationPaused = false;
        releaseDuckFocus();
        if (wasLive) {
            flushLiveUserTurn();
            flushLiveAiTurn();
        }
        releaseWakeLock();
        if (micStreamThread != null) {
            micStreamThread.interrupt();
            micStreamThread = null;
        }
        WebSocket wsToClose = liveWebSocket;
        liveWebSocket = null;
        if (wsToClose != null) {
            try { wsToClose.close(1000, "User stopped"); } catch (Exception ignored) {}
        }
        synchronized (audioLock) {
            if (echoCanceler != null) { try { echoCanceler.release(); } catch (Exception ignored) {} echoCanceler = null; }
            if (noiseSuppressor != null) { try { noiseSuppressor.release(); } catch (Exception ignored) {} noiseSuppressor = null; }
            if (autoGainControl != null) { try { autoGainControl.release(); } catch (Exception ignored) {} autoGainControl = null; }
            if (audioRecord != null) { try { audioRecord.stop(); audioRecord.release(); } catch (Exception ignored) {} audioRecord = null; }
            if (audioTrack != null) { try { audioTrack.stop(); audioTrack.release(); } catch (Exception ignored) {} audioTrack = null; }
        }
        if (callback != null) {
            callback.onLiveStateChanged(false, "idle", null);
            callback.onLiveStoppedCleanupUi();
        }
    }

    public void releaseWakeLock() {
        try {
            if (liveWakeLock != null && liveWakeLock.isHeld()) liveWakeLock.release();
        } catch (Exception ignored) {}
    }

    public void shutdown() {
        if (isLiveActive) stopSession();
        toolExecutor.shutdownNow();
        if (wsClient != null) {
            try { wsClient.dispatcher().executorService().shutdown(); } catch (Exception ignored) {}
        }
        releaseWakeLock();
    }

    private void acquireLiveWakeLock() {
        if (context == null) return;
        try {
            if (liveWakeLock == null) {
                PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                if (pm != null) liveWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LIYA_BABY:LiveLock");
            }
            if (liveWakeLock != null && !liveWakeLock.isHeld()) {
                liveWakeLock.acquire(60 * 60 * 1000L);
            }
        } catch (Exception ignored) {}
    }

    private boolean tryNextLiveFallbackModel() {
        if (!isLiveActive || liveSetupCompleted) return false;
        liveModelAttemptIdx++;
        if (liveModelAttemptIdx == 1) {
            currentLiveModel = LIVE_MODEL_FALLBACK;
            connectLiveWebSocket(currentLiveModel);
            return true;
        } else if (liveModelAttemptIdx == 2) {
            currentLiveModel = LIVE_MODEL_THIRD;
            connectLiveWebSocket(currentLiveModel);
            return true;
        }
        return false;
    }

    private void connectLiveWebSocket(final String modelToUse) {
        if (callback == null) return;
        if (wsClient == null) {
            wsClient = buildWsClient();
        }
        WebSocket oldWs = liveWebSocket;
        liveWebSocket = null;
        if (oldWs != null) {
            try { oldWs.close(1000, "Switching model"); } catch (Exception ignored) {}
        }

        String apiKey = callback.getApiKey() != null ? callback.getApiKey().trim() : "";
        String encodedKey;
        try {
            encodedKey = URLEncoder.encode(apiKey, "UTF-8");
        } catch (Exception e) {
            encodedKey = apiKey;
        }

        String wsUrl = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key="
                + encodedKey;
        Request request = new Request.Builder().url(wsUrl).build();

        WebSocket newWs = wsClient.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(@NonNull WebSocket webSocket, @NonNull Response response) {
                if (webSocket != liveWebSocket || !isLiveActive) return;
                try {
                    JSONObject setup = new JSONObject();
                    setup.put("model", modelToUse);

                    JSONObject genCfg = new JSONObject();
                    genCfg.put("responseModalities", new JSONArray().put("AUDIO"));
                    genCfg.put("speechConfig", new JSONObject().put("voiceConfig",
                            new JSONObject().put("prebuiltVoiceConfig",
                                    new JSONObject().put("voiceName", callback.getVoiceName()))));
                    if (modelToUse.contains("2.5")) {
                        genCfg.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                    }
                    setup.put("generationConfig", genCfg);

                    JSONObject aad = new JSONObject();
                    aad.put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH");
                    aad.put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH");
                    aad.put("prefixPaddingMs", 150);
                    aad.put("silenceDurationMs", 500);
                    setup.put("realtimeInputConfig", new JSONObject().put("automaticActivityDetection", aad));

                    setup.put("systemInstruction", new JSONObject().put("parts",
                            new JSONArray().put(new JSONObject().put("text", callback.getSystemPromptForLive()))));
                    setup.put("inputAudioTranscription", new JSONObject());
                    setup.put("outputAudioTranscription", new JSONObject());

                    JSONArray toolsArr = new JSONArray();
                    toolsArr.put(new JSONObject().put("functionDeclarations", buildLiveFunctionDeclarations()));
                    if (callback.isWebSearchEnabled()) {
                        toolsArr.put(new JSONObject().put("googleSearch", new JSONObject()));
                    }
                    setup.put("tools", toolsArr);

                    webSocket.send(new JSONObject().put("setup", setup).toString());
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (callback != null) callback.onLiveToast("Live Setup Error: " + e.getMessage(), true);
                            stopSession();
                        }
                    });
                }
            }

            @Override
            public void onMessage(@NonNull WebSocket webSocket, @NonNull String text) {
                if (webSocket == liveWebSocket && isLiveActive) handleLiveServerMessage(text);
            }

            @Override
            public void onMessage(@NonNull WebSocket webSocket, @NonNull ByteString bytes) {
                if (webSocket == liveWebSocket && isLiveActive) handleLiveServerMessage(bytes.utf8());
            }

            @Override
            public void onFailure(@NonNull final WebSocket webSocket, @NonNull final Throwable t, Response response) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (webSocket != liveWebSocket || !isLiveActive) return;
                        if (tryNextLiveFallbackModel()) return;
                        if (callback != null) callback.onLiveToast("Live Error: " + t.getMessage(), true);
                        stopSession();
                    }
                });
            }

            @Override
            public void onClosed(@NonNull final WebSocket webSocket, final int code, @NonNull final String reason) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (webSocket != liveWebSocket || !isLiveActive) return;
                        if (tryNextLiveFallbackModel()) return;
                        String msg = "Live Closed (" + code + ")" + (reason.isEmpty() ? "" : ": " + reason);
                        if (callback != null) callback.onLiveToast(msg, true);
                        stopSession();
                    }
                });
            }
        });
        liveWebSocket = newWs;
    }

    private boolean initAudioPipeline() {
        synchronized (audioLock) {
            try {
                boolean speaker = callback.isSpeakerOn();
                AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    // Use MODE_IN_COMMUNICATION so hardware Acoustic Echo Cancellation stays active
                    // even when speakerphone is ON (crucial when YouTube/music plays in background).
                    am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    am.setSpeakerphoneOn(speaker);
                }
                int minIn = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (minIn <= 0) minIn = 3200;
                audioRecord = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minIn, 3200));
                if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                    audioRecord.release();
                    audioRecord = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000,
                            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minIn, 3200));
                }
                if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                    audioRecord.release();
                    audioRecord = null;
                    return false;
                }

                int recSessionId = audioRecord.getAudioSessionId();
                if (recSessionId != 0) {
                    if (AcousticEchoCanceler.isAvailable()) {
                        try {
                            echoCanceler = AcousticEchoCanceler.create(recSessionId);
                            if (echoCanceler != null) echoCanceler.setEnabled(true);
                        } catch (Exception ignored) {}
                    }
                    if (NoiseSuppressor.isAvailable()) {
                        try {
                            noiseSuppressor = NoiseSuppressor.create(recSessionId);
                            if (noiseSuppressor != null) noiseSuppressor.setEnabled(true);
                        } catch (Exception ignored) {}
                    }
                    if (AutomaticGainControl.isAvailable()) {
                        try {
                            autoGainControl = AutomaticGainControl.create(recSessionId);
                            if (autoGainControl != null) autoGainControl.setEnabled(true);
                        } catch (Exception ignored) {}
                    }
                }

                int minOut = AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                if (minOut <= 0) minOut = 4800;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(speaker ? AudioAttributes.USAGE_MEDIA : AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build();
                    AudioFormat fmt = new AudioFormat.Builder()
                            .setSampleRate(24000)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build();
                    audioTrack = new AudioTrack(attrs, fmt, Math.max(minOut, 4800),
                            AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
                } else {
                    audioTrack = new AudioTrack(AudioManager.STREAM_MUSIC, 24000,
                            AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minOut, 4800), AudioTrack.MODE_STREAM);
                }
                audioTrack.play();
                return true;
            } catch (Exception e) {
                if (audioRecord != null) { try { audioRecord.release(); } catch (Exception ignored) {} audioRecord = null; }
                if (audioTrack != null) { try { audioTrack.release(); } catch (Exception ignored) {} audioTrack = null; }
                return false;
            }
        }
    }

    private float computePcm16Amplitude(byte[] pcm, int len) {
        if (pcm == null || len < 2) return 0f;
        long sumSq = 0L;
        int samples = len / 2;
        for (int i = 0; i < len - 1; i += 2) {
            short sample = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8));
            sumSq += (long) sample * (long) sample;
        }
        float norm = (float) Math.min(1.0, Math.sqrt((double) sumSq / Math.max(1, samples)) / 9000.0);
        return norm < 0.03f ? 0f : norm;
    }

    private void postOrbAudioLevel(final boolean isMic, final float level) {
        long now = System.currentTimeMillis();
        if (now - lastOrbLevelPostMs < 45L) return;
        lastOrbLevelPostMs = now;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (isLiveActive && callback != null) callback.onLiveOrbAudioLevel(isMic, level);
            }
        });
    }

    private void startMicStreaming() {
        final AudioRecord recRef;
        synchronized (audioLock) { recRef = audioRecord; }
        if (recRef == null || recRef.getState() != AudioRecord.STATE_INITIALIZED) {
            stopSession();
            return;
        }
        try {
            recRef.startRecording();
        } catch (Exception e) {
            stopSession();
            return;
        }

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (isLiveActive && callback != null) callback.onLiveStateChanged(true, "listening", "LIYA BABY • MIC ON");
            }
        });

        micStreamThread = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] buffer = new byte[1280];
                while (isLiveActive && !Thread.currentThread().isInterrupted()) {
                    AudioRecord currentRec;
                    WebSocket wsRef = liveWebSocket;
                    synchronized (audioLock) { currentRec = audioRecord; }
                    if (currentRec == null || wsRef == null) break;
                    int read;
                    try { read = currentRec.read(buffer, 0, buffer.length); } catch (Exception ignored) { break; }
                    if (read > 0 && isLiveActive) {
                        long nowMs = System.currentTimeMillis();
                        if (nowMs < mediaQuietGuardUntilMs) {
                            continue;
                        }
                        float amp = computePcm16Amplitude(buffer, read);
                        AudioManager amLoop = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                        boolean bgMediaActive = NexFileCommandBus.isAnyNexFileMediaPlaying()
                                || (amLoop != null && amLoop.isMusicActive());
                        // Slightly raise gate when YouTube/music plays so loud speakers do not false-trigger AI,
                        // while real user speech still passes cleanly with hardware AEC + NoiseSuppressor.
                        if (bgMediaActive && amp < 0.068f) {
                            continue;
                        }
                        if (amp > 0.04f) postOrbAudioLevel(true, amp);
                        try {
                            JSONObject audioObj = new JSONObject()
                                    .put("data", Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP))
                                    .put("mimeType", "audio/pcm;rate=16000");
                            if (!wsRef.send(new JSONObject().put("realtimeInput", new JSONObject().put("audio", audioObj)).toString())) {
                                break;
                            }
                        } catch (Exception ignored) { break; }
                    }
                }
            }
        });
        micStreamThread.start();
    }

    private void flushLiveUserTurn() {
        if (userTurnSaved) return;
        final String uText;
        synchronized (liveUserBuf) {
            uText = liveUserBuf.toString().trim();
        }
        if (!uText.isEmpty()) {
            userTurnSaved = true;
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (callback != null) callback.onLiveSaveTurn("user", uText);
                }
            });
        }
    }

    private void flushLiveAiTurn() {
        final String aText;
        synchronized (liveAiBuf) {
            aText = liveAiBuf.toString().trim();
            liveAiBuf.setLength(0);
        }
        if (!aText.isEmpty()) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (callback != null) {
                        callback.onLiveSaveTurn("model", aText);
                        callback.onLivePendingCallCheck();
                    }
                }
            });
        }
    }

    private JSONArray buildLiveFunctionDeclarations() {
        JSONArray arr = new JSONArray();
        try {
            arr.put(new JSONObject()
                    .put("name", "control_flashlight")
                    .put("description", "Turn the phone rear flashlight/torch ON or OFF.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject().put("state", new JSONObject()
                                    .put("type", "STRING").put("description", "Use 'on' or 'off'")))
                            .put("required", new JSONArray().put("state"))));

            arr.put(new JSONObject()
                    .put("name", "open_device_app")
                    .put("description", "Open any installed app on the phone (e.g. YouTube, YouTube Music, WhatsApp, Facebook, Messenger, Chrome, Camera, Play Store).")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject().put("app_name", new JSONObject()
                                    .put("type", "STRING").put("description", "Name of the app to launch")))
                            .put("required", new JSONArray().put("app_name"))));

            arr.put(new JSONObject()
                    .put("name", "open_device_settings")
                    .put("description", "Open Android phone settings or a specific section (main, wifi, bluetooth, display, sound, location, battery, apps, date, security).")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject().put("section", new JSONObject()
                                    .put("type", "STRING").put("description", "Settings section name")))
                            .put("required", new JSONArray().put("section"))));

            arr.put(new JSONObject()
                    .put("name", "lookup_contacts")
                    .put("description", "Search the user's phonebook contacts by name (supports Bangla and English names like আব্বু/Abbu) or phone number.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("query", new JSONObject().put("type", "STRING").put("description", "Contact name or partial phone number"))
                                    .put("limit", new JSONObject().put("type", "INTEGER").put("description", "Max results (default 10)")))
                            .put("required", new JSONArray().put("query"))));

            arr.put(new JSONObject()
                    .put("name", "save_contact")
                    .put("description", "Save a new person's name and phone number directly to the phonebook.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("name", new JSONObject().put("type", "STRING").put("description", "Full contact name"))
                                    .put("phone_number", new JSONObject().put("type", "STRING").put("description", "Phone number")))
                            .put("required", new JSONArray().put("name").put("phone_number"))));

            arr.put(new JSONObject()
                    .put("name", "get_call_logs")
                    .put("description", "Check recent phone call history (who called when, missed/incoming/outgoing calls, duration, time).")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("filter_type", new JSONObject().put("type", "STRING").put("description", "all, missed, incoming, or outgoing"))
                                    .put("query", new JSONObject().put("type", "STRING").put("description", "Optional name or number filter"))
                                    .put("limit", new JSONObject().put("type", "INTEGER").put("description", "Max records (default 10)")))));

            arr.put(new JSONObject()
                    .put("name", "call_phone_number")
                    .put("description", "Place a direct phone call WITHOUT screen popup once the user verbally confirms ('হ্যাঁ'). Supports loud_speaker=true for speakerphone.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("phone_number", new JSONObject().put("type", "STRING").put("description", "Phone number to dial (or contact name)"))
                                    .put("contact_name", new JSONObject().put("type", "STRING").put("description", "Person or label name"))
                                    .put("loud_speaker", new JSONObject().put("type", "BOOLEAN").put("description", "True if user wants call on loud speakerphone"))
                                    .put("confirmed_by_user", new JSONObject().put("type", "BOOLEAN").put("description", "Set true ONLY after user verbally confirmed calling, or if calling Sayem with explicit confirmation")))
                            .put("required", new JSONArray().put("phone_number").put("confirmed_by_user"))));

            arr.put(new JSONObject()
                    .put("name", "whatsapp_action")
                    .put("description", "Open WhatsApp chat with a contact name or phone number, optionally saving the number to Contacts first and pre-filling a message.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("phone_or_name", new JSONObject().put("type", "STRING").put("description", "Phone number or saved contact name"))
                                    .put("name_to_save", new JSONObject().put("type", "STRING").put("description", "Optional name if saving contact first"))
                                    .put("message", new JSONObject().put("type", "STRING").put("description", "Optional text message"))
                                    .put("save_contact_first", new JSONObject().put("type", "BOOLEAN").put("description", "True to save to Contacts before opening WhatsApp"))
                                    .put("auto_send", new JSONObject().put("type", "BOOLEAN").put("description", "True to automatically tap Send via Accessibility Service")))
                            .put("required", new JSONArray().put("phone_or_name"))));

            arr.put(new JSONObject()
                    .put("name", "phone_settings_control")
                    .put("description", "Check what phone features are ON or OFF (wifi, bluetooth, flashlight, location, ringer/silent, media volume, DND, airplane mode, auto-rotate, battery) OR toggle/adjust them.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("mode", new JSONObject().put("type", "STRING").put("description", "get_status or toggle"))
                                    .put("feature", new JSONObject().put("type", "STRING").put("description", "wifi, bluetooth, flashlight, mobile_data, location, silent, vibrate, normal, volume, dnd, auto_rotate, airplane"))
                                    .put("action", new JSONObject().put("type", "STRING").put("description", "on, off, toggle, up, down, or set"))
                                    .put("value", new JSONObject().put("type", "INTEGER").put("description", "0-100 when setting volume")))
                            .put("required", new JSONArray().put("mode"))));

            arr.put(new JSONObject()
                    .put("name", "read_notifications")
                    .put("description", "Read active and recent phone notifications (including WhatsApp, Messenger, SMS, missed calls, etc.) with app name, title, message, and time.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("app_filter", new JSONObject().put("type", "STRING").put("description", "Optional app or keyword filter"))
                                    .put("limit", new JSONObject().put("type", "INTEGER").put("description", "Max notifications to read"))
                                    .put("open_settings_if_needed", new JSONObject().put("type", "BOOLEAN").put("description", "True if user wants to open Notification Access settings")))));

            arr.put(new JSONObject()
                    .put("name", "play_youtube_music")
                    .put("description", "Find and play a specific song or video directly on YouTube or YouTube Music.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("query", new JSONObject().put("type", "STRING").put("description", "Song or video name to search and play"))
                                    .put("platform", new JSONObject().put("type", "STRING").put("description", "youtube or youtube_music")))
                            .put("required", new JSONArray().put("query"))));

            arr.put(new JSONObject()
                    .put("name", "report_to_sayem")
                    .put("description", "Save a message or app development request for Sayem in his Firebase Inbox so he sees it when online.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("message", new JSONObject().put("type", "STRING").put("description", "Summary of what the user wants to tell Sayem"))
                                    .put("category", new JSONObject().put("type", "STRING").put("description", "app_inquiry or user_message")))
                            .put("required", new JSONArray().put("message"))));

            arr.put(new JSONObject()
                    .put("name", "control_nexfile")
                    .put("description", "Owner-only tool to inspect and control ALL NexFile features: inspect real audio/video inventory with counts, durations, sizes (query_nexfile, list_audio, list_video, get_status, read_screen), play specific audio/video with fuzzy Bangla+English matching (play_audio, play_video, play_media), playback controls (media_pause, media_resume, media_next, media_prev, media_stop, media_seek, set_speed, toggle_shuffle, toggle_repeat, set_equalizer, set_sleep_timer, set_ringtone, cut_audio, set_visualizer), screens/folders/files (open_app, home, open_screen, open_folder, select_items, open_item, rename_item, delete_selected, share_selected, star_selected, move_to_safe_folder, lock_safe_folder, select_all, clear_selection, search, scroll, back), volume, video modes (video_pip, video_play_as_audio, video_fullscreen, video_rotate), quick share.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("command", new JSONObject().put("type", "STRING").put("description", "Action name"))
                                    .put("volume_percent", new JSONObject().put("type", "INTEGER").put("description", "0-100 for volume_set"))
                                    .put("preset", new JSONObject().put("type", "STRING").put("description", "Equalizer preset or visualizer effect"))
                                    .put("speed", new JSONObject().put("type", "NUMBER").put("description", "Playback speed e.g. 0.75, 1.0, 1.5, 2.0"))
                                    .put("minutes", new JSONObject().put("type", "INTEGER").put("description", "Minutes for set_sleep_timer"))
                                    .put("seek_sec", new JSONObject().put("type", "INTEGER").put("description", "Relative seek seconds"))
                                    .put("target_screen", new JSONObject().put("type", "STRING").put("description", "Screen name"))
                                    .put("target_folder", new JSONObject().put("type", "STRING").put("description", "Folder name in internal storage"))
                                    .put("item_name", new JSONObject().put("type", "STRING").put("description", "File/folder/song name"))
                                    .put("index_start", new JSONObject().put("type", "INTEGER").put("description", "1-based start item position"))
                                    .put("index_end", new JSONObject().put("type", "INTEGER").put("description", "1-based end item position"))
                                    .put("from_bottom", new JSONObject().put("type", "BOOLEAN").put("description", "True if counting from bottom"))
                                    .put("new_name", new JSONObject().put("type", "STRING").put("description", "New filename when command is rename_item"))
                                    .put("query", new JSONObject().put("type", "STRING").put("description", "Song/video/search query"))
                                    .put("direction", new JSONObject().put("type", "STRING").put("description", "up or down for scroll")))
                            .put("required", new JSONArray().put("command"))));

            arr.put(new JSONObject()
                    .put("name", "control_screen")
                    .put("description", "Full real phone control via Accessibility Service: back, home, recents, clear_recents, notifications, clear_notifications, quick_settings, lock_screen, screenshot, power_dialog, split_screen, read_screen, app_ui_guide, click_text, long_click, type_text, type_and_enter, search_in_app, press_enter, scroll_down, scroll_up, scroll_left, scroll_right, tap_xy, toggle_tile, whatsapp_send. ALWAYS call read_screen when unsure what buttons are visible.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("action", new JSONObject().put("type", "STRING").put("description", "Action name"))
                                    .put("target", new JSONObject().put("type", "STRING").put("description", "Button text, field hint, or tile name"))
                                    .put("text", new JSONObject().put("type", "STRING").put("description", "Text to type or tile desired state (on/off/toggle)"))
                                    .put("x", new JSONObject().put("type", "INTEGER").put("description", "Tap X coordinate or 0-100 percent"))
                                    .put("y", new JSONObject().put("type", "INTEGER").put("description", "Tap Y coordinate or 0-100 percent")))
                            .put("required", new JSONArray().put("action"))));

            arr.put(new JSONObject()
                    .put("name", "sms_control")
                    .put("description", "Read recent SMS inbox messages or send a direct SMS.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("mode", new JSONObject().put("type", "STRING").put("description", "read or send"))
                                    .put("query_or_phone", new JSONObject().put("type", "STRING").put("description", "Filter keyword for read, or contact/phone for send"))
                                    .put("message", new JSONObject().put("type", "STRING").put("description", "SMS body text when mode=send"))
                                    .put("limit", new JSONObject().put("type", "INTEGER").put("description", "Max SMS messages when reading")))
                            .put("required", new JSONArray().put("mode"))));

            arr.put(new JSONObject()
                    .put("name", "set_alarm_timer")
                    .put("description", "Set an alarm (hour 0-23, minute 0-59) or countdown timer (seconds).")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("type", new JSONObject().put("type", "STRING").put("description", "alarm or timer"))
                                    .put("hour", new JSONObject().put("type", "INTEGER").put("description", "24-hour value for alarm"))
                                    .put("minute", new JSONObject().put("type", "INTEGER").put("description", "Minute value for alarm"))
                                    .put("seconds", new JSONObject().put("type", "INTEGER").put("description", "Countdown seconds for timer"))
                                    .put("label", new JSONObject().put("type", "STRING").put("description", "Optional label")))
                            .put("required", new JSONArray().put("type"))));

            arr.put(new JSONObject()
                    .put("name", "reply_notification")
                    .put("description", "Directly reply to the latest WhatsApp, Messenger, SMS, or Telegram notification via RemoteInput.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("app_or_sender", new JSONObject().put("type", "STRING").put("description", "Optional app or sender filter"))
                                    .put("reply_text", new JSONObject().put("type", "STRING").put("description", "Message reply text")))
                            .put("required", new JSONArray().put("reply_text"))));

            arr.put(new JSONObject()
                    .put("name", "set_brightness")
                    .put("description", "Set screen brightness percentage (1-100).")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("percent", new JSONObject().put("type", "INTEGER").put("description", "Brightness 1-100")))
                            .put("required", new JSONArray().put("percent"))));

            arr.put(new JSONObject()
                    .put("name", "control_media")
                    .put("description", "Control currently playing media (YouTube, YouTube Music, Spotify, NexFile, Chrome video): pause, play, play_pause, next, prev, stop.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("command", new JSONObject().put("type", "STRING").put("description", "pause, play, play_pause, next, prev, or stop")))
                            .put("required", new JSONArray().put("command"))));

            arr.put(new JSONObject()
                    .put("name", "control_conversation")
                    .put("description", "Manage conversation state: pause (standby/quiet until user says Liya bolo), resume, close_app (stop conversation and exit app like Gemini), or set_speaker_role (e.g. sister, brother, uncle, mother, father, nephew_teacher, niece_teacher). Never use sayem/owner unless the signed-in account is verified owner.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject()
                                    .put("action", new JSONObject().put("type", "STRING").put("description", "pause, resume, close_app, or set_speaker_role"))
                                    .put("role", new JSONObject().put("type", "STRING").put("description", "Family member or speaker role when action=set_speaker_role")))
                            .put("required", new JSONArray().put("action"))));

            arr.put(new JSONObject()
                    .put("name", "get_current_time")
                    .put("description", "Get the exact current date, day of week, and local time from the phone.")
                    .put("parameters", new JSONObject()
                            .put("type", "OBJECT")
                            .put("properties", new JSONObject())));
        } catch (Exception ignored) {}
        return arr;
    }

    private void handleLiveToolCall(final WebSocket ws, final JSONObject toolCallObj) {
        if (toolExecutor.isShutdown()) return;
        toolExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONArray fnCalls = toolCallObj.optJSONArray("functionCalls");
                    if (fnCalls == null || fnCalls.length() == 0) return;
                    final JSONArray fnResponses = new JSONArray();
                    for (int i = 0; i < fnCalls.length(); i++) {
                        JSONObject fc = fnCalls.getJSONObject(i);
                        final String callId = fc.optString("id", "");
                        final String name = fc.optString("name", "");
                        final JSONObject args = fc.optJSONObject("args") != null ? fc.optJSONObject("args") : new JSONObject();
                        String resultMsg = "Done";

                        if ("control_nexfile".equals(name)) {
                            if (callback == null || !callback.isOwnerAuthorized()) {
                                resultMsg = "Unauthorized: NexFile control is restricted to Owner Sayem.";
                            } else {
                                final NexFileCommandParser.ParsedCommand cmd = NexFileCommandParser.fromJson(args);
                                resultMsg = NexFileCommandBus.executeControlCommandSync(context, cmd, 1800L);
                                try {
                                    JSONObject rj = new JSONObject(resultMsg);
                                    if ("will_play".equals(rj.optString("status"))) {
                                        mediaQuietGuardUntilMs = System.currentTimeMillis() + 5500L;
                                    }
                                } catch (Exception ignored) {}
                            }
                        } else if ("lookup_contacts".equals(name)) {
                            resultMsg = LiyaPhoneToolsHelper.lookupContactsJson(
                                    context, args.optString("query", ""), args.optInt("limit", 10));
                        } else if ("save_contact".equals(name)) {
                            resultMsg = LiyaPhoneToolsHelper.saveNewContact(
                                    context, args.optString("name", ""), args.optString("phone_number", ""));
                        } else if ("get_call_logs".equals(name)) {
                            resultMsg = LiyaPhoneToolsHelper.getCallLogsJson(
                                    context, args.optString("filter_type", "all"),
                                    args.optString("query", ""), args.optInt("limit", 10));
                        } else if ("call_phone_number".equals(name)) {
                            final String num = args.optString("phone_number", "").trim();
                            final String lbl = args.optString("contact_name", num).trim();
                            final boolean loudSpeaker = args.optBoolean("loud_speaker", false);
                            final boolean confirmed = args.optBoolean("confirmed_by_user", false);
                            String target = !num.isEmpty() ? num : lbl;
                            if (confirmed) {
                                resultMsg = LiyaPhoneToolsHelper.placeDirectCall(context, target, loudSpeaker);
                            } else {
                                String resolved = target;
                                if (target.replaceAll("[^0-9+*#]", "").length() < 3 && !target.isEmpty()) {
                                    try {
                                        JSONObject cr = new JSONObject(LiyaPhoneToolsHelper.lookupContactsJson(context, target, 1));
                                        JSONArray arr = cr.optJSONArray("contacts");
                                        if (arr != null && arr.length() > 0) {
                                            resolved = arr.getJSONObject(0).optString("phone_number", target);
                                        }
                                    } catch (Exception ignored) {}
                                }
                                resultMsg = new JSONObject()
                                        .put("status", "need_voice_confirmation")
                                        .put("contact_name", lbl)
                                        .put("phone_number", resolved)
                                        .put("loud_speaker", loudSpeaker)
                                        .put("instruction", "Do NOT show any popup. Ask the user verbally in Bangla right now to confirm calling "
                                                + lbl + (loudSpeaker ? " on loud speaker" : "")
                                                + ". Once user says yes/হ্যাঁ, call call_phone_number immediately with confirmed_by_user=true.")
                                        .toString();
                            }
                        } else if ("whatsapp_action".equals(name)) {
                            resultMsg = LiyaPhoneToolsHelper.openWhatsAppChatOrAdd(
                                    context, args.optString("phone_or_name", ""),
                                    args.optString("name_to_save", ""), args.optString("message", ""),
                                    args.optBoolean("save_contact_first", false),
                                    args.optBoolean("auto_send", false));
                        } else if ("control_screen".equals(name)) {
                            resultMsg = LiyaAccessibilityService.executeAction(
                                    context,
                                    args.optString("action", ""),
                                    args.optString("target", ""),
                                    args.optString("text", ""),
                                    args.optInt("x", 0),
                                    args.optInt("y", 0));
                        } else if ("sms_control".equals(name)) {
                            String smsMode = args.optString("mode", "read").trim().toLowerCase(Locale.ROOT);
                            if ("send".equals(smsMode)) {
                                resultMsg = LiyaPhoneToolsHelper.sendDirectSms(
                                        context, args.optString("query_or_phone", ""), args.optString("message", ""));
                            } else {
                                resultMsg = LiyaPhoneToolsHelper.readSmsMessagesJson(
                                        context, args.optString("query_or_phone", ""), args.optInt("limit", 10));
                            }
                        } else if ("set_alarm_timer".equals(name)) {
                            String kind = args.optString("type", "alarm").trim().toLowerCase(Locale.ROOT);
                            if ("timer".equals(kind)) {
                                resultMsg = LiyaPhoneToolsHelper.setTimer(
                                        context, args.optInt("seconds", 60), args.optString("label", ""));
                            } else {
                                resultMsg = LiyaPhoneToolsHelper.setAlarm(
                                        context, args.optInt("hour", 7), args.optInt("minute", 0), args.optString("label", ""));
                            }
                        } else if ("reply_notification".equals(name)) {
                            resultMsg = LiyaNotificationListenerService.replyToNotification(
                                    context, args.optString("app_or_sender", ""), args.optString("reply_text", ""));
                        } else if ("set_brightness".equals(name)) {
                            resultMsg = LiyaPhoneToolsHelper.setScreenBrightness(
                                    context, args.optInt("percent", 50));
                        } else if ("control_media".equals(name)) {
                            resultMsg = LiyaPhoneToolsHelper.controlMediaPlayback(
                                    context, args.optString("command", "play_pause"));
                        } else if ("control_conversation".equals(name)) {
                            String convAct = args.optString("action", "").trim().toLowerCase(Locale.ROOT);
                            if ("pause".equals(convAct)) {
                                setPausedInternal(true);
                                resultMsg = "PAUSED: Stay completely silent now until user calls Liya bolo.";
                            } else if ("resume".equals(convAct)) {
                                setPausedInternal(false);
                                resultMsg = "RESUMED: Say one short sweet line that you are listening again.";
                            } else if ("close_app".equals(convAct)) {
                                resultMsg = "CLOSING: Say a tiny bye only once.";
                                mainHandler.postDelayed(new Runnable() {
                                    @Override public void run() {
                                        stopSession();
                                        if (callback != null) callback.onLiveCloseAppRequested();
                                    }
                                }, 900L);
                            } else if ("set_speaker_role".equals(convAct)) {
                                final String role = args.optString("role", "guest").trim();
                                String lowerRole = role.toLowerCase(Locale.ROOT);
                                boolean claimsOwner = lowerRole.contains("sayem") || lowerRole.contains("owner")
                                        || lowerRole.contains("boss") || lowerRole.contains("admin")
                                        || lowerRole.contains("creator") || role.contains("সায়েম")
                                        || role.contains("সায়েম") || role.contains("বস")
                                        || role.contains("মালিক");
                                if (claimsOwner && (callback == null || !callback.isCurrentUserSayem())) {
                                    resultMsg = "DENIED: Only the verified owner account (tsayem439@gmail.com) can use Owner/Sayem role. Keep Guest mode.";
                                } else {
                                    mainHandler.post(new Runnable() {
                                        @Override public void run() {
                                            if (callback != null) callback.onLiveSpeakerRoleChanged(role);
                                        }
                                    });
                                    resultMsg = "Speaker role updated to: " + role + ". Immediately adapt tone (teacher mode for nephew/niece!).";
                                }
                            }
                        } else if ("phone_settings_control".equals(name)) {
                            String mode = args.optString("mode", "get_status").trim().toLowerCase(Locale.ROOT);
                            if ("get_status".equals(mode)) {
                                resultMsg = LiyaPhoneToolsHelper.getPhoneStatusJson(
                                        context, callback != null && callback.isFlashlightOn());
                            } else {
                                final String feat = args.optString("feature", "");
                                final String act = args.optString("action", "toggle");
                                final int val = args.optInt("value", -1);
                                if (feat.toLowerCase(Locale.ROOT).contains("flash") || feat.contains("লাইট") || feat.contains("টর্চ")) {
                                    final boolean on = "on".equalsIgnoreCase(act)
                                            || (!"off".equalsIgnoreCase(act) && callback != null && !callback.isFlashlightOn());
                                    mainHandler.post(new Runnable() {
                                        @Override public void run() {
                                            if (callback != null) callback.setFlashlightEnabled(on);
                                        }
                                    });
                                    resultMsg = on ? "ফ্লাশলাইট অন করা হয়েছে।" : "ফ্লাশলাইট অফ করা হয়েছে।";
                                } else {
                                    resultMsg = LiyaPhoneToolsHelper.applyPhoneSettingToggle(context, feat, act, val);
                                }
                            }
                        } else if ("read_notifications".equals(name)) {
                            boolean openSet = args.optBoolean("open_settings_if_needed", false);
                            if (openSet && !LiyaNotificationListenerService.isServiceEnabled(context)) {
                                LiyaNotificationListenerService.openNotificationListenerSettings(context);
                                resultMsg = "Notification Access সেটিংস খোলা হয়েছে, Liya Baby চালু করে দিন।";
                            } else {
                                resultMsg = LiyaNotificationListenerService.getNotificationsSummaryJson(
                                        context, args.optString("app_filter", ""), args.optInt("limit", 12));
                            }
                        } else if ("play_youtube_music".equals(name)) {
                            String q = args.optString("query", "").trim();
                            String plat = args.optString("platform", "youtube").trim().toLowerCase(Locale.ROOT);
                            boolean preferYtm = plat.contains("music");
                            mediaQuietGuardUntilMs = System.currentTimeMillis() + 1800L;
                            resultMsg = LiyaPhoneToolsHelper.playYouTubeOrMusic(context, q, preferYtm);
                        } else if ("get_current_time".equals(name)) {
                            resultMsg = callback != null ? callback.getCurrentDeviceClockSummary() : "";
                        } else if ("report_to_sayem".equals(name)) {
                            if (callback != null) {
                                callback.saveReportToSayemInbox(args.optString("message", "").trim(),
                                        args.optString("category", "user_message").trim());
                            }
                            resultMsg = "Saved to Sayem's inbox";
                        } else if ("control_flashlight".equals(name)) {
                            final boolean turnOn = !"off".equalsIgnoreCase(args.optString("state", "on").trim());
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    if (callback != null) callback.setFlashlightEnabled(turnOn);
                                }
                            });
                            resultMsg = turnOn ? "Flashlight turned ON" : "Flashlight turned OFF";
                        } else if ("open_device_app".equals(name)) {
                            final String appName = args.optString("app_name", "").trim();
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    if (callback != null) callback.launchInstalledAppByName(appName);
                                }
                            });
                            resultMsg = "Launching " + appName;
                        } else if ("open_device_settings".equals(name)) {
                            final String sec = args.optString("section", "main").trim();
                            mainHandler.post(new Runnable() {
                                @Override public void run() {
                                    if (callback != null) callback.openPhoneSettingsScreen(sec);
                                }
                            });
                            resultMsg = "Opening settings: " + sec;
                        }

                        fnResponses.put(new JSONObject()
                                .put("id", callId)
                                .put("name", name)
                                .put("response", new JSONObject().put("result", resultMsg)));
                    }

                    if (ws != null && ws == liveWebSocket && isLiveActive) {
                        ws.send(new JSONObject().put("toolResponse", new JSONObject().put("functionResponses", fnResponses)).toString());
                    }
                } catch (Exception ignored) {}
            }
        });
    }

    private void handleLiveServerMessage(String jsonStr) {
        try {
            JSONObject root = new JSONObject(jsonStr);
            if (root.has("toolCall")) {
                handleLiveToolCall(liveWebSocket, root.getJSONObject("toolCall"));
                return;
            }
            if (root.has("setupComplete")) {
                liveSetupCompleted = true;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isLiveActive || callback == null) return;
                        String greet = callback.isCurrentUserSayem()
                                ? "হুম বলো বস, আমি শুনতেছি..."
                                : "হ্যালো " + callback.getCurrentUserFirstName() + ", আমি শুনছি। বলুন কীভাবে সাহায্য করতে পারি?";
                        if (!callback.isChatActive()) {
                            callback.onLiveHeroCaption("Liya Live (" + callback.getVoiceName() + ")", "#00F5A0", greet, 20f);
                        }
                        if (!callback.isActivityInForeground() && callback.hasOverlayPermission()) {
                            callback.onLiveFloatingCaption(greet);
                        }
                        startMicStreaming();
                    }
                });
                return;
            }
            if (root.has("serverContent")) {
                JSONObject sc = root.getJSONObject("serverContent");
                if (sc.optBoolean("interrupted", false)) {
                    synchronized (audioLock) {
                        if (audioTrack != null) {
                            try { audioTrack.pause(); audioTrack.flush(); audioTrack.play(); } catch (Exception ignored) {}
                        }
                    }
                    flushLiveAiTurn();
                    synchronized (liveUserBuf) { liveUserBuf.setLength(0); }
                    userTurnSaved = false;
                    lastWasAiTurn = false;
                    mainHandler.post(new Runnable() {
                        @Override public void run() {
                            if (isLiveActive && callback != null) callback.onLiveStateChanged(true, "listening", "LIYA BABY • LIVE");
                        }
                    });
                }
                if (sc.has("inputTranscription")) {
                    String uTxt = sc.getJSONObject("inputTranscription").optString("text", "");
                    if (!uTxt.isEmpty()) {
                        if (lastWasAiTurn) {
                            flushLiveAiTurn();
                            synchronized (liveUserBuf) { liveUserBuf.setLength(0); }
                            userTurnSaved = false;
                            lastWasAiTurn = false;
                        }
                        final String displayUser;
                        synchronized (liveUserBuf) {
                            liveUserBuf.append(uTxt);
                            displayUser = liveUserBuf.toString().trim();
                        }
                        // Instant local voice command intercept for Pause / Resume / Close App
                        handleInstantVoiceControl(displayUser);
                        if (!isConversationPaused) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (isLiveActive && callback != null) {
                                        callback.onLiveStateChanged(true, "listening", "LIYA BABY • LIVE");
                                        if (!callback.isChatActive()) {
                                            callback.onLiveHeroCaption(
                                                    callback.isCurrentUserSayem() ? "শুনছি বস" : "শুনছি " + callback.getCurrentUserFirstName(),
                                                    "#00F5A0", displayUser, 20f);
                                        }
                                        if (!callback.isActivityInForeground()) callback.onLiveFloatingCaption(displayUser);
                                    }
                                }
                            });
                        }
                    }
                }
                if (sc.has("outputTranscription")) {
                    if (isConversationPaused) {
                        // Drop AI text while paused/standby
                    } else {
                    String aTxt = sc.getJSONObject("outputTranscription").optString("text", "");
                    if (!aTxt.isEmpty()) {
                        if (!lastWasAiTurn) {
                            flushLiveUserTurn();
                            synchronized (liveAiBuf) { liveAiBuf.setLength(0); }
                            lastWasAiTurn = true;
                        }
                        final String displayAi;
                        synchronized (liveAiBuf) {
                            liveAiBuf.append(aTxt);
                            displayAi = stripIncompleteTags(liveAiBuf.toString().trim());
                        }
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (isLiveActive && callback != null) {
                                    callback.onLiveStateChanged(true, "speaking", "LIYA BABY • SPEAKING");
                                    if (!callback.isChatActive()) {
                                        callback.onLiveHeroCaption("Liya Baby • Live", "#00D9F5", displayAi, 19f);
                                    }
                                    if (!callback.isActivityInForeground()) callback.onLiveFloatingCaption(displayAi);
                                }
                            }
                        });
                    }
                    }
                }
                if (sc.has("modelTurn")) {
                    if (isConversationPaused) {
                        continueOrIgnorePlaceholder();
                    } else {
                    if (!lastWasAiTurn) {
                        flushLiveUserTurn();
                        lastWasAiTurn = true;
                    }
                    JSONArray parts = sc.getJSONObject("modelTurn").optJSONArray("parts");
                    if (parts != null) {
                        requestDuckFocus();
                        for (int i = 0; i < parts.length(); i++) {
                            JSONObject p = parts.getJSONObject(i);
                            if (p.has("inlineData")) {
                                String b64Audio = p.getJSONObject("inlineData").optString("data", "");
                                if (!b64Audio.isEmpty() && !isConversationPaused) {
                                    byte[] pcm = Base64.decode(b64Audio, Base64.DEFAULT);
                                    postOrbAudioLevel(false, Math.max(0.20f, computePcm16Amplitude(pcm, pcm.length)));
                                    synchronized (audioLock) {
                                        if (audioTrack != null && isLiveActive && !isConversationPaused) {
                                            try { audioTrack.write(pcm, 0, pcm.length); } catch (Exception ignored) {}
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }
                if (sc.optBoolean("turnComplete", false)) {
                    releaseDuckFocus();
                    if (!isConversationPaused) {
                        flushLiveUserTurn();
                        flushLiveAiTurn();
                    }
                    synchronized (liveUserBuf) { liveUserBuf.setLength(0); }
                    userTurnSaved = false;
                    lastWasAiTurn = true;
                    mainHandler.post(new Runnable() {
                        @Override public void run() {
                            if (isLiveActive && callback != null) callback.onLiveStateChanged(true, "listening", "LIYA BABY • LIVE");
                        }
                    });
                }
            }
        } catch (Exception ignored) {}
    }

    private void continueOrIgnorePlaceholder() {
        // Silently ignore AI audio chunks during standby pause mode
    }

    public boolean isPaused() {
        return isConversationPaused;
    }

    private void setPausedInternal(final boolean pause) {
        isConversationPaused = pause;
        if (pause) {
            releaseDuckFocus();
            synchronized (audioLock) {
                if (audioTrack != null) {
                    try { audioTrack.pause(); audioTrack.flush(); audioTrack.play(); } catch (Exception ignored) {}
                }
            }
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (isLiveActive && callback != null) {
                        callback.onLiveStateChanged(true, "idle", "LIYA BABY • PAUSED");
                        if (!callback.isChatActive()) {
                            callback.onLiveHeroCaption("Standby Mode", "#FBBF24", "আমি চুপ আছি... 'লিয়া বলো' বললে আবার শুরু করব।", 17f);
                        }
                    }
                }
            });
        } else {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    if (isLiveActive && callback != null) {
                        callback.onLiveStateChanged(true, "listening", "LIYA BABY • LIVE");
                        if (!callback.isChatActive()) {
                            callback.onLiveHeroCaption("Listening", "#00F5A0", "হুম বলো, আমি শুনছি...", 19f);
                        }
                    }
                }
            });
        }
    }

    private void handleInstantVoiceControl(String transcript) {
        if (transcript == null) return;
        String low = transcript.trim().toLowerCase(Locale.ROOT);
        if (low.isEmpty()) return;

        // Close conversation & app like Gemini
        if (low.contains("বন্ধ হয়ে যাও") || low.contains("বন্ধ হয়ে যাও")
                || low.contains("স্টপ কনভারসেশন") || low.contains("কনভারসেশন বন্ধ")
                || low.contains("অ্যাপ বন্ধ") || low.contains("stop conversation")
                || low.contains("close app") || low.contains("bye liya close")) {
            mainHandler.post(new Runnable() {
                @Override public void run() {
                    stopSession();
                    if (callback != null) callback.onLiveCloseAppRequested();
                }
            });
            return;
        }

        // Resume from pause/standby
        if (isConversationPaused) {
            if (low.contains("লিয়া বলো") || low.contains("লিয়া বলো")
                    || low.contains("হুম বলো") || low.contains("এখন বলো")
                    || low.contains("হ্যাঁ লিয়া বলো") || low.contains("হ্যাঁ লিয়া বলো")
                    || low.contains("শুরু করো") || low.contains("আবার বলো")
                    || low.contains("liya bolo") || low.contains("resume")
                    || low.contains("unpause") || low.contains("talk now")) {
                setPausedInternal(false);
            }
            return;
        }

        // Pause / standby trigger
        if (low.equals("থামো") || low.equals("চুপ") || low.equals("দাঁড়াও") || low.equals("দাঁড়াও")
                || low.equals("স্টপ") || low.equals("stop") || low.equals("wait") || low.equals("pause")
                || low.contains("একটু অপেক্ষা করো") || low.contains("চুপ থাকো")
                || low.contains("চুপ করো") || low.contains("কথা বলো না")
                || low.contains("be quiet") || low.contains("hold on")) {
            setPausedInternal(true);
        }
    }

    private void requestDuckFocus() {
        if (audioFocusHeld || context == null) return;
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusRequest == null) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build();
                    focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                            .setAudioAttributes(attrs)
                            .setWillPauseWhenDucked(false)
                            .build();
                }
                if (am.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    audioFocusHeld = true;
                }
            } else {
                if (am.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    audioFocusHeld = true;
                }
            }
        } catch (Exception ignored) {}
    }

    private void releaseDuckFocus() {
        if (!audioFocusHeld || context == null) return;
        audioFocusHeld = false;
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
                am.abandonAudioFocusRequest(focusRequest);
            } else {
                am.abandonAudioFocus(null);
            }
        } catch (Exception ignored) {}
    }

    private static String stripIncompleteTags(String s) {
        if (s == null) return "";
        int idx = s.indexOf("[[");
        if (idx >= 0) return s.substring(0, idx).trim();
        return s;
    }
}
