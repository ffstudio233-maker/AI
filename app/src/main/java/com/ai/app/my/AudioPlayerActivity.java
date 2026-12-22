package com.ai.app.my;

import android.Manifest;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.media.RingtoneManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AudioPlayerActivity extends AppCompatActivity implements Music2Service.OnMusic2StateListener, NexFileCommandBus.DirectUiController {

    private static final int MODE_VISUALIZER = 0;
    private static final int MODE_3D_CHARACTER = 1;
    private static final int MODE_ALBUM_ART = 2;
    private static final int MODE_SYSTEM_STATUS = 3;
    private static final int TOTAL_MODES = 4;

    private static final long AUTO_SCROLL_INTERVAL_MS = 30_000L;
    private static final int REQ_RECORD_AUDIO = 409;

    private static final String PREF_EFFECT_ID = "selected_visual_effect_id";

    private RelativeLayout rootAudioPlayer, layoutApDrawerOverlay;
    private LinearLayout panelLeftApDrawer, layoutDrawerNormalHead, layoutDrawerSelHead, layoutApSystemStatus;
    private FrameLayout layoutVisualizerHost;
    private MaterialCardView cardApArt, cardApVolumeBadge;
    private MusicCharacter3DView character3dView;
    private View activeVisualizerView;
    private BatteryGaugeIconView batteryGaugeIcon;
    private ImageView ivSysWifiIcon, ivSysDataIcon;

    private ImageView ivApBack, ivApQueueBtn, ivApShare, ivApStar, ivApMore;
    private ImageView ivApAlbumArt, ivApShuffle, ivApPrev, ivApPlayPause, ivApNext, ivApRepeat;
    private ImageView ivApSleepIcon, ivApSpeedIcon, ivApEqIcon;
    private TextView btnApThemeToggle;
    private TextView tvApSourceLabel, tvApTitle, tvApArtist, tvApCurrentTime, tvApTotalTime;
    private TextView tvApStatusBadge, tvApSpeedLabel, tvApSleepLabel, tvApEqLabel, tvApDrawerTitle, tvQueueSelCount;
    private TextView tvSysClock, tvSysDate;
    private SeekBar sbApProgress;
    private RecyclerView recyclerApQueue;

    private QueueAdapter queueAdapter;
    private Set<String> starredPaths = new HashSet<>();
    private Set<Music2Service.TrackItem> markedQueueItems = new HashSet<>();
    private boolean isQueueMarkMode = false;
    private boolean isSeeking = false;
    private boolean isNightMode = true;
    private boolean isAutoScrollCardMode = false;
    private int currentCardMode = MODE_VISUALIZER;
    private int selectedEffectIndex = 0;
    private int lastAttachedSessionId = -1;
    private TextView activeSleepCountdownTv;

    private Handler handler = new Handler(Looper.getMainLooper());
    private ExecutorService artExecutor = Executors.newFixedThreadPool(3);
    private LruCache<String, Bitmap> artCache = new LruCache<>(60);

    private Runnable hideBadgeRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardApVolumeBadge != null) cardApVolumeBadge.setVisibility(View.GONE);
        }
    };

    private Runnable seekUpdaterRunnable = new Runnable() {
        @Override
        public void run() {
            if (Music2Service.mediaPlayer != null && !isSeeking) {
                try {
                    int dur = Music2Service.mediaPlayer.getDuration();
                    int pos = Music2Service.mediaPlayer.getCurrentPosition();
                    if (dur > 0) {
                        sbApProgress.setMax(dur);
                        sbApProgress.setProgress(pos);
                        tvApCurrentTime.setText(formatDuration(pos));
                        tvApTotalTime.setText(formatDuration(dur));
                    }
                    if (currentCardMode == MODE_VISUALIZER && Music2Service.mediaPlayer.isPlaying()) {
                        ensureAudioPermissionAndAttach(false);
                    }
                } catch (Exception ignored) {}
            }
            if (currentCardMode == MODE_SYSTEM_STATUS) {
                updateSystemStatusCard();
            }
            handler.postDelayed(this, 400);
        }
    };

    private Runnable autoScrollModeRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAutoScrollCardMode) return;
            cycleCardMode(false);
            handler.postDelayed(this, AUTO_SCROLL_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences themePrefs = getSharedPreferences("PlayerThemePrefs", MODE_PRIVATE);
        isNightMode = themePrefs.getBoolean("is_night_mode", true);
        isAutoScrollCardMode = themePrefs.getBoolean("auto_scroll_card_mode", false);
        String savedEffectId = themePrefs.getString(PREF_EFFECT_ID, null);
        selectedEffectIndex = VisualEffectRegistry.indexOfId(savedEffectId);

        enableFullscreenDark();
        setContentView(R.layout.audio_player);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        startService(new Intent(this, Music2Service.class));
        Music2Service.stateListener = this;

        loadStarredSet();
        initViews();
        rebuildActiveVisualizerView();
        applyCardModeVisibility(false);
        applyPlayerThemeMode();
        updateDrawerWidth();
        setupListeners();
        setupThumbnailSwipeGestures();
        syncWithCurrentTrack();
        handler.post(seekUpdaterRunnable);
        resetAutoScrollTimer();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveAudioPlayer(this);
        Music2Service.stateListener = this;
        loadStarredSet();
        applyPlayerThemeMode();
        syncWithCurrentTrack();
        handler.removeCallbacks(seekUpdaterRunnable);
        handler.post(seekUpdaterRunnable);
        resetAutoScrollTimer();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(autoScrollModeRunnable);
    }

    private void rebuildActiveVisualizerView() {
        if (layoutVisualizerHost == null) return;
        releaseEffectView(activeVisualizerView);
        layoutVisualizerHost.removeAllViews();
        lastAttachedSessionId = -1;

        View created = VisualEffectRegistry.createViewByIndex(this, selectedEffectIndex);
        if (created != null) {
            activeVisualizerView = created;
            layoutVisualizerHost.addView(created);
            applyNightModeToEffectView(activeVisualizerView, isNightMode);
            boolean playing = Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying();
            setPlayingOnEffectView(activeVisualizerView, playing);
            if (currentCardMode == MODE_VISUALIZER) {
                ensureAudioPermissionAndAttach(true);
            }
        }
    }

    private void applyNightModeToEffectView(View v, boolean night) {
        if (v == null) return;
        try {
            Method m = v.getClass().getMethod("setNightMode", boolean.class);
            m.invoke(v, night);
        } catch (Exception ignored) {}
    }

    private void setPlayingOnEffectView(View v, boolean playing) {
        if (v == null) return;
        try {
            Method m = v.getClass().getMethod("setPlayingState", boolean.class);
            m.invoke(v, playing);
        } catch (Exception ignored) {}
    }

    private void attachSessionToEffectView(View v, int sessionId) {
        if (v == null || sessionId <= 0) return;
        try {
            Method m = v.getClass().getMethod("attachAudioSession", int.class);
            m.invoke(v, sessionId);
        } catch (Exception ignored) {}
    }

    private void triggerTrackChangeOnEffectView(View v) {
        if (v == null) return;
        try {
            Method m = v.getClass().getMethod("triggerTrackChangeAction");
            m.invoke(v);
        } catch (Exception ignored) {}
    }

    private void releaseEffectView(View v) {
        if (v == null) return;
        try {
            Method m = v.getClass().getMethod("releaseVisualizer");
            m.setAccessible(true);
            m.invoke(v);
        } catch (Exception ignored) {}
    }

    private boolean hasAudioRecordPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureAudioPermissionAndAttach(boolean requestIfMissing) {
        if (activeVisualizerView == null || Music2Service.mediaPlayer == null) return;
        if (!hasAudioRecordPermission()) {
            if (requestIfMissing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.RECORD_AUDIO},
                        REQ_RECORD_AUDIO
                );
            }
            return;
        }
        try {
            int sessionId = Music2Service.mediaPlayer.getAudioSessionId();
            if (sessionId > 0 && sessionId != lastAttachedSessionId) {
                lastAttachedSessionId = sessionId;
                attachSessionToEffectView(activeVisualizerView, sessionId);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                lastAttachedSessionId = -1;
                ensureAudioPermissionAndAttach(false);
                if (activeVisualizerView != null && Music2Service.mediaPlayer != null) {
                    setPlayingOnEffectView(activeVisualizerView, Music2Service.mediaPlayer.isPlaying());
                }
            }
        }
    }

    private void resetAutoScrollTimer() {
        handler.removeCallbacks(autoScrollModeRunnable);
        if (isAutoScrollCardMode) {
            handler.postDelayed(autoScrollModeRunnable, AUTO_SCROLL_INTERVAL_MS);
        }
    }

    private void cycleCardMode(boolean showToastBadge) {
        currentCardMode = (currentCardMode + 1) % TOTAL_MODES;
        applyCardModeVisibility(showToastBadge);
    }

    private void applyCardModeVisibility(boolean showToastBadge) {
        if (layoutVisualizerHost != null) {
            layoutVisualizerHost.setVisibility(currentCardMode == MODE_VISUALIZER ? View.VISIBLE : View.GONE);
            if (currentCardMode == MODE_VISUALIZER) {
                ensureAudioPermissionAndAttach(true);
            }
        }
        if (character3dView != null) {
            character3dView.setVisibility(currentCardMode == MODE_3D_CHARACTER ? View.VISIBLE : View.GONE);
        }
        ivApAlbumArt.setVisibility(currentCardMode == MODE_ALBUM_ART ? View.VISIBLE : View.GONE);
        if (layoutApSystemStatus != null) {
            layoutApSystemStatus.setVisibility(currentCardMode == MODE_SYSTEM_STATUS ? View.VISIBLE : View.GONE);
            if (currentCardMode == MODE_SYSTEM_STATUS) {
                updateSystemStatusCard();
            }
        }

        if (showToastBadge) {
            String label;
            if (currentCardMode == MODE_VISUALIZER) label = "✨ Visualizer";
            else if (currentCardMode == MODE_3D_CHARACTER) label = "🕺 3D Character";
            else if (currentCardMode == MODE_ALBUM_ART) label = "🖼️ Album Art";
            else label = "📱 System Status";
            showBadge(label);
        }
    }

    private void updateSystemStatusCard() {
        if (layoutApSystemStatus == null) return;

        Date now = new Date();
        String dateStr = new SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(now);
        String timeStr = new SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(now);

        if (tvSysDate != null) tvSysDate.setText(dateStr);
        if (tvSysClock != null) tvSysClock.setText(timeStr);

        int batteryPct = getBatteryPercentage();
        if (batteryGaugeIcon != null) {
            batteryGaugeIcon.setPercentage(batteryPct >= 0 ? batteryPct : 0);
            batteryGaugeIcon.setNightMode(isNightMode);
        }

        boolean wifiOn = isWifiConnected();
        boolean dataOn = isMobileDataConnected();

        int primaryText = isNightMode ? Color.WHITE : Color.parseColor("#0F172A");
        int secondaryText = isNightMode ? Color.parseColor("#CBD5E1") : Color.parseColor("#475569");
        int offIconColor = isNightMode ? Color.parseColor("#475569") : Color.parseColor("#94A3B8");
        int wifiActiveColor = isNightMode ? Color.parseColor("#22D3EE") : Color.parseColor("#0284C7");
        int dataActiveColor = isNightMode ? Color.parseColor("#34D399") : Color.parseColor("#059669");

        if (tvSysClock != null) tvSysClock.setTextColor(primaryText);
        if (tvSysDate != null) tvSysDate.setTextColor(secondaryText);

        if (ivSysWifiIcon != null) {
            ivSysWifiIcon.setImageResource(R.drawable.ic_status_wifi);
            ivSysWifiIcon.setColorFilter(wifiOn ? wifiActiveColor : offIconColor, PorterDuff.Mode.SRC_IN);
        }
        if (ivSysDataIcon != null) {
            ivSysDataIcon.setImageResource(R.drawable.ic_status_data);
            ivSysDataIcon.setColorFilter(dataOn ? dataActiveColor : offIconColor, PorterDuff.Mode.SRC_IN);
        }
    }

    private int getBatteryPercentage() {
        try {
            IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent batteryStatus = registerReceiver(null, ifilter);
            if (batteryStatus == null) return -1;
            int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level < 0 || scale <= 0) return -1;
            return Math.round((level / (float) scale) * 100f);
        } catch (Exception e) {
            return -1;
        }
    }

    private boolean isWifiConnected() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.net.Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } else {
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected() && info.getType() == ConnectivityManager.TYPE_WIFI;
        }
    }

    private boolean isMobileDataConnected() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.net.Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        } else {
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected() && info.getType() == ConnectivityManager.TYPE_MOBILE;
        }
    }

    private void enableFullscreenDark() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            int barColor = isNightMode ? Color.parseColor("#181C2E") : Color.parseColor("#F1F5F9");
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(barColor);
            window.setNavigationBarColor(barColor);
        }
    }

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        starredPaths = new HashSet<>(prefs.getStringSet("starred_list", new HashSet<String>()));
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", starredPaths).apply();
    }

    private void updateDrawerWidth() {
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(dm);
        int w = Math.max((int) (dm.widthPixels * 0.68f), (int) (260 * dm.density));
        ViewGroup.LayoutParams lp = panelLeftApDrawer.getLayoutParams();
        lp.width = w;
        panelLeftApDrawer.setLayoutParams(lp);
    }

    private void initViews() {
        rootAudioPlayer = findViewById(R.id.rootAudioPlayer);
        layoutApDrawerOverlay = findViewById(R.id.layoutApDrawerOverlay);
        panelLeftApDrawer = findViewById(R.id.panelLeftApDrawer);
        layoutDrawerNormalHead = findViewById(R.id.layoutDrawerNormalHead);
        layoutDrawerSelHead = findViewById(R.id.layoutDrawerSelHead);
        layoutApSystemStatus = findViewById(R.id.layoutApSystemStatus);
        layoutVisualizerHost = findViewById(R.id.layoutVisualizerHost);
        cardApArt = findViewById(R.id.cardApArt);
        cardApVolumeBadge = findViewById(R.id.cardApVolumeBadge);
        character3dView = findViewById(R.id.character3dView);
        btnApThemeToggle = findViewById(R.id.btnApThemeToggle);

        tvSysClock = findViewById(R.id.tvSysClock);
        tvSysDate = findViewById(R.id.tvSysDate);
        batteryGaugeIcon = findViewById(R.id.batteryGaugeIcon);
        ivSysWifiIcon = findViewById(R.id.ivSysWifiIcon);
        ivSysDataIcon = findViewById(R.id.ivSysDataIcon);

        ivApBack = findViewById(R.id.ivApBack);
        ivApQueueBtn = findViewById(R.id.ivApQueueBtn);
        ivApShare = findViewById(R.id.ivApShare);
        ivApStar = findViewById(R.id.ivApStar);
        ivApMore = findViewById(R.id.ivApMore);

        ivApAlbumArt = findViewById(R.id.ivApAlbumArt);
        ivApShuffle = findViewById(R.id.ivApShuffle);
        ivApPrev = findViewById(R.id.ivApPrev);
        ivApPlayPause = findViewById(R.id.ivApPlayPause);
        ivApNext = findViewById(R.id.ivApNext);
        ivApRepeat = findViewById(R.id.ivApRepeat);

        ivApSleepIcon = findViewById(R.id.ivApSleepIcon);
        ivApSpeedIcon = findViewById(R.id.ivApSpeedIcon);
        ivApEqIcon = findViewById(R.id.ivApEqIcon);

        tvApSourceLabel = findViewById(R.id.tvApSourceLabel);
        tvApTitle = findViewById(R.id.tvApTitle);
        tvApArtist = findViewById(R.id.tvApArtist);
        tvApCurrentTime = findViewById(R.id.tvApCurrentTime);
        tvApTotalTime = findViewById(R.id.tvApTotalTime);
        tvApStatusBadge = findViewById(R.id.tvApStatusBadge);
        tvApSpeedLabel = findViewById(R.id.tvApSpeedLabel);
        tvApSleepLabel = findViewById(R.id.tvApSleepLabel);
        tvApEqLabel = findViewById(R.id.tvApEqLabel);
        tvApDrawerTitle = findViewById(R.id.tvApDrawerTitle);
        tvQueueSelCount = findViewById(R.id.tvQueueSelCount);

        tvApTitle.setSelected(true);
        tvApSourceLabel.setSelected(true);

        sbApProgress = findViewById(R.id.sbApProgress);
        recyclerApQueue = findViewById(R.id.recyclerApQueue);
        recyclerApQueue.setLayoutManager(new LinearLayoutManager(this));
        queueAdapter = new QueueAdapter();
        recyclerApQueue.setAdapter(queueAdapter);
    }

    private void applyPlayerThemeMode() {
        int bgColor = isNightMode ? Color.parseColor("#181C2E") : Color.parseColor("#F1F5F9");
        int cardBg = isNightMode ? Color.parseColor("#222842") : Color.parseColor("#FFFFFF");
        int primaryText = isNightMode ? Color.WHITE : Color.parseColor("#0F172A");
        int secondaryText = isNightMode ? Color.parseColor("#D0D5DD") : Color.parseColor("#475569");
        int playBtnBg = isNightMode ? Color.WHITE : Color.parseColor("#0284C7");
        int playIconTint = isNightMode ? Color.parseColor("#181C2E") : Color.WHITE;

        rootAudioPlayer.setBackgroundColor(bgColor);
        cardApArt.setCardBackgroundColor(cardBg);
        tvApSourceLabel.setTextColor(secondaryText);
        tvApTitle.setTextColor(primaryText);
        tvApArtist.setTextColor(secondaryText);
        tvApCurrentTime.setTextColor(secondaryText);
        tvApTotalTime.setTextColor(secondaryText);

        ivApBack.setColorFilter(primaryText, PorterDuff.Mode.SRC_IN);
        ivApQueueBtn.setColorFilter(primaryText, PorterDuff.Mode.SRC_IN);
        ivApShare.setColorFilter(primaryText, PorterDuff.Mode.SRC_IN);
        ivApMore.setColorFilter(primaryText, PorterDuff.Mode.SRC_IN);
        ivApPrev.setColorFilter(primaryText, PorterDuff.Mode.SRC_IN);
        ivApNext.setColorFilter(primaryText, PorterDuff.Mode.SRC_IN);

        MaterialCardView cardPlay = findViewById(R.id.cardApPlayPause);
        cardPlay.setCardBackgroundColor(playBtnBg);
        ivApPlayPause.setColorFilter(playIconTint, PorterDuff.Mode.SRC_IN);

        btnApThemeToggle.setText(isNightMode ? "🌙 Night" : "☀️ Day");
        if (character3dView != null) character3dView.setNightMode(isNightMode);
        applyNightModeToEffectView(activeVisualizerView, isNightMode);
        if (currentCardMode == MODE_SYSTEM_STATUS) updateSystemStatusCard();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(bgColor);
            getWindow().setNavigationBarColor(bgColor);
        }
        updateBottomToolColors();
    }

    private void updateBottomToolColors() {
        int defaultTint = isNightMode ? Color.WHITE : Color.parseColor("#1E293B");
        int activeColor = isNightMode ? Color.parseColor("#38BDF8") : Color.parseColor("#0284C7");

        boolean sleepActive = Music2Service.remainingSleepMillis > 0;
        ivApSleepIcon.setColorFilter(sleepActive ? activeColor : defaultTint, PorterDuff.Mode.SRC_IN);
        tvApSleepLabel.setTextColor(sleepActive ? activeColor : defaultTint);

        boolean speedActive = Math.abs(Music2Service.currentSpeed - 1.0f) > 0.01f;
        ivApSpeedIcon.setColorFilter(speedActive ? activeColor : defaultTint, PorterDuff.Mode.SRC_IN);
        tvApSpeedLabel.setTextColor(speedActive ? activeColor : defaultTint);

        boolean eqActive = Music2Service.isEqEnabled || Music2Service.bassStrength > 0 || Music2Service.virtualizerStrength > 0;
        ivApEqIcon.setColorFilter(eqActive ? activeColor : defaultTint, PorterDuff.Mode.SRC_IN);
        tvApEqLabel.setTextColor(eqActive ? activeColor : defaultTint);
    }

    private void setupThumbnailSwipeGestures() {
        final AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        cardApArt.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startVol;
            int maxVol = audioManager != null ? audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : 15;
            boolean isVerticalGesture = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        isVerticalGesture = false;
                        resetAutoScrollTimer();
                        if (audioManager != null) {
                            startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                        }
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getX() - downX;
                        float dy = downY - event.getY();

                        if (Math.abs(dy) > 20 && Math.abs(dy) > Math.abs(dx)) {
                            isVerticalGesture = true;
                            if (audioManager != null && maxVol > 0) {
                                float ratio = dy / (float) v.getHeight();
                                int newVol = Math.min(maxVol, Math.max(0, startVol + Math.round(ratio * maxVol)));
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0);
                                int pct = Math.round((newVol / (float) maxVol) * 100f);
                                showBadge("🔊 Volume: " + pct + "%");
                            }
                        } else if (!isVerticalGesture) {
                            cardApArt.setTranslationX(dx * 0.28f);
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        cardApArt.animate().translationX(0f).setDuration(150).start();
                        resetAutoScrollTimer();
                        if (!isVerticalGesture) {
                            float totalDx = event.getX() - downX;
                            float totalDy = event.getY() - downY;
                            if (totalDx < -110 && Music2Service.instance != null) {
                                Music2Service.instance.playNext();
                            } else if (totalDx > 110 && Music2Service.instance != null) {
                                Music2Service.instance.playPrevious();
                            } else if (Math.abs(totalDx) < 15 && Math.abs(totalDy) < 15) {
                                cycleCardMode(true);
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void setupListeners() {
        ivApBack.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        btnApThemeToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isNightMode = !isNightMode;
                getSharedPreferences("PlayerThemePrefs", MODE_PRIVATE)
                        .edit().putBoolean("is_night_mode", isNightMode).apply();
                applyPlayerThemeMode();
                Music2Service.TrackItem cur = getCurrentTrack();
                if (cur != null) updateStarIcon(cur);
                showBadge(isNightMode ? "🌙 Night Mode" : "☀️ Day Mode");
            }
        });

        ivApQueueBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateDrawerWidth();
                exitQueueMarkMode();
                tvApDrawerTitle.setText("Queue (" + Music2Service.queueList.size() + ")");
                queueAdapter.notifyDataSetChanged();
                layoutApDrawerOverlay.setVisibility(View.VISIBLE);
            }
        });

        findViewById(R.id.ivCloseApDrawer).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                exitQueueMarkMode();
                layoutApDrawerOverlay.setVisibility(View.GONE);
            }
        });

        layoutApDrawerOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                exitQueueMarkMode();
                layoutApDrawerOverlay.setVisibility(View.GONE);
            }
        });

        findViewById(R.id.ivClearQueueSel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitQueueMarkMode(); }
        });

        findViewById(R.id.btnQueuePlayNext).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                applyMarkedPlayNext();
            }
        });

        findViewById(R.id.cardApPlayPause).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (Music2Service.instance != null) Music2Service.instance.togglePlayPause(); }
        });

        ivApNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (Music2Service.instance != null) Music2Service.instance.playNext(); }
        });

        ivApPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (Music2Service.instance != null) Music2Service.instance.playPrevious(); }
        });

        ivApShuffle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Music2Service.isShuffle = !Music2Service.isShuffle;
                updateShuffleRepeatIcons();
                showBadge(Music2Service.isShuffle ? "Shuffle ON" : "Shuffle OFF");
            }
        });

        ivApRepeat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Music2Service.isRepeat = !Music2Service.isRepeat;
                updateShuffleRepeatIcons();
                showBadge(Music2Service.isRepeat ? "Repeat ON" : "Repeat OFF");
            }
        });

        sbApProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && tvApCurrentTime != null) tvApCurrentTime.setText(formatDuration(progress));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { isSeeking = true; }
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                isSeeking = false;
                if (Music2Service.mediaPlayer != null) {
                    Music2Service.mediaPlayer.seekTo(seekBar.getProgress());
                    if (Music2Service.instance != null) Music2Service.instance.updateNotification();
                }
            }
        });

        ivApStar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Music2Service.TrackItem cur = getCurrentTrack();
                if (cur != null && cur.path != null) {
                    if (starredPaths.contains(cur.path)) {
                        starredPaths.remove(cur.path);
                        Toast.makeText(AudioPlayerActivity.this, "Removed from Starred", Toast.LENGTH_SHORT).show();
                    } else {
                        starredPaths.add(cur.path);
                        Toast.makeText(AudioPlayerActivity.this, "Added to Starred ★", Toast.LENGTH_SHORT).show();
                    }
                    saveStarredSet();
                    updateStarIcon(cur);
                }
            }
        });

        ivApShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Music2Service.TrackItem cur = getCurrentTrack();
                if (cur == null) return;
                Uri u = (cur.path != null && new File(cur.path).exists())
                        ? FileProvider.getUriForFile(AudioPlayerActivity.this, getPackageName() + ".fileprovider", new File(cur.path))
                        : cur.uri;
                Intent in = new Intent(Intent.ACTION_SEND);
                in.setType("audio/*");
                in.putExtra(Intent.EXTRA_STREAM, u);
                in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(in, "Share Audio"));
            }
        });

        ivApMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final Music2Service.TrackItem cur = getCurrentTrack();
                if (cur == null) return;
                PopupMenu popup = new PopupMenu(AudioPlayerActivity.this, v);

                MenuItem fxItem = popup.getMenu().add("Visual Effects");
                fxItem.setIcon(R.drawable.ic_fx_menu);

                final String autoModeMenuTitle = isAutoScrollCardMode
                        ? "Auto card switch: ON"
                        : "Auto card switch: OFF";
                popup.getMenu().add(autoModeMenuTitle);
                popup.getMenu().add("Cut / Trim Audio");
                popup.getMenu().add("Rename");
                popup.getMenu().add("Set as ringtone");
                popup.getMenu().add("Open with");
                popup.getMenu().add("Move to Safe folder");
                popup.getMenu().add("File info");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String ch = item.getTitle().toString();
                        if (ch.equals("Visual Effects")) {
                            showModernVisualEffectsDialog();
                        } else if (ch.equals(autoModeMenuTitle)) {
                            isAutoScrollCardMode = !isAutoScrollCardMode;
                            getSharedPreferences("PlayerThemePrefs", MODE_PRIVATE)
                                    .edit().putBoolean("auto_scroll_card_mode", isAutoScrollCardMode).apply();
                            resetAutoScrollTimer();
                            showBadge(isAutoScrollCardMode ? "🔄 Auto Switch ON" : "⏹️ Auto Switch OFF");
                        } else if (ch.equals("Cut / Trim Audio")) {
                            NexFileAudioTrimmer.showTrimDialog(AudioPlayerActivity.this, cur.path, cur.uri, cur.title, cur.duration);
                        } else if (ch.equals("Rename")) showModernRenameDialog(cur);
                        else if (ch.equals("Set as ringtone")) setTrackAsRingtone(cur);
                        else if (ch.equals("Open with")) openWithExternalPlayer(cur);
                        else if (ch.equals("Move to Safe folder")) moveToSafeFolder(cur);
                        else if (ch.equals("File info")) showModernFileInfoSheet(cur);
                        return true;
                    }
                });
                popup.show();
            }
        });

        findViewById(R.id.btnApSleep).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSleepTimerDialog(); }
        });

        findViewById(R.id.btnApSpeed).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSpeedDialogWithShortcuts(); }
        });

        findViewById(R.id.btnApEqualizer).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showModernEqualizerDialog(); }
        });

        findViewById(R.id.btnApDelete).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Music2Service.TrackItem cur = getCurrentTrack();
                if (cur != null) deleteCurrentTrack(cur);
            }
        });
    }

    private void showModernVisualEffectsDialog() {
        List<VisualEffectRegistry.EffectDescriptor> effects = VisualEffectRegistry.getEffects();
        final List<View> livePreviewViews = new ArrayList<>();

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView shellCard = new MaterialCardView(this);
        shellCard.setCardBackgroundColor(Color.parseColor("#0B1021"));
        shellCard.setStrokeColor(Color.parseColor("#243154"));
        shellCard.setStrokeWidth(2);
        shellCard.setRadius(48f);
        shellCard.setCardElevation(16f);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.setPadding(40, 36, 40, 36);
        mainCol.setMinimumWidth(880);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Visual Effects Studio");
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.WHITE);
        mainCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Live preview • " + effects.size() + " effect(s) ready");
        tvSub.setTextSize(12);
        tvSub.setTextColor(Color.parseColor("#94A3B8"));
        tvSub.setPadding(0, 4, 0, 20);
        mainCol.addView(tvSub);

        ScrollView scrollView = new ScrollView(this);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (420 * getResources().getDisplayMetrics().density)
        );
        scrollView.setLayoutParams(svLp);

        LinearLayout listCol = new LinearLayout(this);
        listCol.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < effects.size(); i++) {
            final int idx = i;
            final VisualEffectRegistry.EffectDescriptor desc = effects.get(i);
            boolean isSelected = (idx == selectedEffectIndex);

            MaterialCardView itemCard = new MaterialCardView(this);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            icLp.setMargins(0, 0, 0, 18);
            itemCard.setLayoutParams(icLp);
            itemCard.setRadius(32f);
            itemCard.setCardElevation(0f);
            itemCard.setCardBackgroundColor(isSelected ? Color.parseColor("#13223D") : Color.parseColor("#121A2F"));
            itemCard.setStrokeColor(isSelected ? Color.parseColor("#22D3EE") : Color.parseColor("#1E293B"));
            itemCard.setStrokeWidth(isSelected ? 4 : 2);

            LinearLayout itemBox = new LinearLayout(this);
            itemBox.setOrientation(LinearLayout.VERTICAL);
            itemBox.setPadding(24, 20, 24, 20);

            MaterialCardView previewBox = new MaterialCardView(this);
            int previewH = (int) (135 * getResources().getDisplayMetrics().density);
            previewBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, previewH));
            previewBox.setRadius(24f);
            previewBox.setCardElevation(0f);
            previewBox.setCardBackgroundColor(Color.parseColor("#070B16"));

            FrameLayout previewHost = new FrameLayout(this);
            previewHost.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            View pv = VisualEffectRegistry.createViewByIndex(this, idx);
            if (pv != null) {
                applyNightModeToEffectView(pv, true);
                setPlayingOnEffectView(pv, true);
                previewHost.addView(pv);
                livePreviewViews.add(pv);
            }
            previewBox.addView(previewHost);
            itemBox.addView(previewBox);

            LinearLayout metaRow = new LinearLayout(this);
            metaRow.setOrientation(LinearLayout.HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER_VERTICAL);
            metaRow.setPadding(4, 16, 4, 2);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(this);
            tvName.setText(desc.title);
            tvName.setTextSize(15);
            tvName.setTypeface(null, Typeface.BOLD);
            tvName.setTextColor(Color.WHITE);

            TextView tvDesc = new TextView(this);
            tvDesc.setText(desc.subtitle);
            tvDesc.setTextSize(11);
            tvDesc.setTextColor(Color.parseColor("#94A3B8"));
            tvDesc.setPadding(0, 2, 0, 0);

            textCol.addView(tvName);
            textCol.addView(tvDesc);

            TextView tvBadge = new TextView(this);
            tvBadge.setText(isSelected ? "ACTIVE" : "SELECT");
            tvBadge.setTextSize(11);
            tvBadge.setTypeface(null, Typeface.BOLD);
            tvBadge.setTextColor(isSelected ? Color.parseColor("#070B16") : Color.parseColor("#22D3EE"));
            tvBadge.setPadding(22, 10, 22, 10);

            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(24f);
            badgeBg.setColor(isSelected ? Color.parseColor("#22D3EE") : Color.parseColor("#1E293B"));
            tvBadge.setBackground(badgeBg);

            metaRow.addView(textCol);
            metaRow.addView(tvBadge);
            itemBox.addView(metaRow);

            itemCard.addView(itemBox);
            itemCard.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedEffectIndex = idx;
                    getSharedPreferences("PlayerThemePrefs", MODE_PRIVATE)
                            .edit().putString(PREF_EFFECT_ID, desc.id).apply();

                    currentCardMode = MODE_VISUALIZER;
                    rebuildActiveVisualizerView();
                    applyCardModeVisibility(true);
                    dlg.dismiss();
                }
            });

            listCol.addView(itemCard);
        }

        scrollView.addView(listCol);
        mainCol.addView(scrollView);

        MaterialButton btnClose = new MaterialButton(this);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        closeLp.setMargins(0, 18, 0, 0);
        btnClose.setLayoutParams(closeLp);
        btnClose.setText("Close");
        btnClose.setBackgroundColor(Color.parseColor("#22D3EE"));
        btnClose.setTextColor(Color.parseColor("#070B16"));
        btnClose.setCornerRadius(32);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        mainCol.addView(btnClose);

        shellCard.addView(mainCol);
        dlg.setContentView(shellCard);
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface dialog) {
                for (View pv : livePreviewViews) {
                    releaseEffectView(pv);
                }
                livePreviewViews.clear();
            }
        });
        dlg.show();
    }

    private void toggleQueueMark(Music2Service.TrackItem item) {
        if (markedQueueItems.contains(item)) markedQueueItems.remove(item);
        else markedQueueItems.add(item);

        if (markedQueueItems.isEmpty()) {
            exitQueueMarkMode();
        } else {
            isQueueMarkMode = true;
            layoutDrawerNormalHead.setVisibility(View.GONE);
            layoutDrawerSelHead.setVisibility(View.VISIBLE);
            tvQueueSelCount.setText(markedQueueItems.size() + " marked");
            queueAdapter.notifyDataSetChanged();
        }
    }

    private void exitQueueMarkMode() {
        isQueueMarkMode = false;
        markedQueueItems.clear();
        if (layoutDrawerSelHead != null) layoutDrawerSelHead.setVisibility(View.GONE);
        if (layoutDrawerNormalHead != null) layoutDrawerNormalHead.setVisibility(View.VISIBLE);
        if (queueAdapter != null) queueAdapter.notifyDataSetChanged();
    }

    private void applyMarkedPlayNext() {
        if (markedQueueItems.isEmpty() || Music2Service.currentIndex < 0 || Music2Service.currentIndex >= Music2Service.queueList.size()) return;

        Music2Service.TrackItem currentTrack = Music2Service.queueList.get(Music2Service.currentIndex);
        List<Music2Service.TrackItem> toMove = new ArrayList<>();
        for (Music2Service.TrackItem t : Music2Service.queueList) {
            if (markedQueueItems.contains(t) && t != currentTrack) {
                toMove.add(t);
            }
        }

        if (!toMove.isEmpty()) {
            Music2Service.queueList.removeAll(toMove);
            int curIdx = Music2Service.queueList.indexOf(currentTrack);
            int insertPos = Math.min(curIdx + 1, Music2Service.queueList.size());
            Music2Service.queueList.addAll(insertPos, toMove);
            Music2Service.currentIndex = curIdx;
            Toast.makeText(this, toMove.size() + " track(s) set to Play next", Toast.LENGTH_SHORT).show();
        }

        exitQueueMarkMode();
        queueAdapter.notifyDataSetChanged();
    }

    private void showModernEqualizerDialog() {
        final Dialog eqDialog = new Dialog(this);
        eqDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (eqDialog.getWindow() != null) eqDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.parseColor("#0F1528"));
        card.setRadius(48f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 40, 48, 40);
        root.setMinimumWidth(860);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvTitle.setText("Sound Equalizer & Bass");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.WHITE);

        final Switch swEq = new Switch(this);
        swEq.setChecked(Music2Service.isEqEnabled);
        swEq.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                Music2Service.isEqEnabled = isChecked;
                Music2Service.applyEqualizerValues();
                updateBottomToolColors();
            }
        });

        headerRow.addView(tvTitle);
        headerRow.addView(swEq);
        root.addView(headerRow);

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setGravity(Gravity.CENTER);
        presetRow.setPadding(0, 22, 0, 20);

        final SeekBar[] bandSeekBars = new SeekBar[5];
        final short[][] presetsData = {
                {0, 0, 0, 0, 0},
                {600, 450, 0, 200, 400},
                {-100, 250, 450, 200, -100},
                {500, 300, -100, 300, 500},
                {400, 200, -100, 200, 350}
        };
        String[] presetNames = {"Flat", "Bass", "Pop", "Rock", "Classic"};

        for (int i = 0; i < presetNames.length; i++) {
            final int idx = i;
            TextView chip = new TextView(this);
            chip.setText(presetNames[i]);
            chip.setTextSize(12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setTextColor(Color.parseColor("#38BDF8"));
            chip.setPadding(20, 12, 20, 12);

            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(Color.parseColor("#1E293B"));
            chipBg.setCornerRadius(28f);
            chip.setBackground(chipBg);

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.setMargins(6, 0, 6, 0);
            chip.setLayoutParams(cLp);

            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Music2Service.isEqEnabled = true;
                    swEq.setChecked(true);
                    short[] vals = presetsData[idx];
                    for (int b = 0; b < 5; b++) {
                        Music2Service.bandLevels[b] = vals[b];
                        if (bandSeekBars[b] != null) bandSeekBars[b].setProgress(vals[b] + 1500);
                    }
                    Music2Service.applyEqualizerValues();
                    updateBottomToolColors();
                }
            });
            presetRow.addView(chip);
        }
        root.addView(presetRow);

        String[] bandLabels = {"60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz"};
        for (int b = 0; b < 5; b++) {
            final int bandIdx = b;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, 8, 0, 8);

            TextView tvBand = new TextView(this);
            tvBand.setWidth(140);
            tvBand.setText(bandLabels[b]);
            tvBand.setTextSize(12);
            tvBand.setTextColor(Color.parseColor("#94A3B8"));

            SeekBar sbBand = new SeekBar(this);
            sbBand.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            sbBand.setMax(3000);
            sbBand.setProgress(Music2Service.bandLevels[b] + 1500);
            sbBand.getProgressDrawable().setColorFilter(Color.parseColor("#38BDF8"), PorterDuff.Mode.SRC_IN);
            sbBand.getThumb().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
            bandSeekBars[b] = sbBand;

            sbBand.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        Music2Service.isEqEnabled = true;
                        swEq.setChecked(true);
                        Music2Service.bandLevels[bandIdx] = (short) (progress - 1500);
                        Music2Service.applyEqualizerValues();
                        updateBottomToolColors();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });

            row.addView(tvBand);
            row.addView(sbBand);
            root.addView(row);
        }

        MaterialCardView fxCard = new MaterialCardView(this);
        LinearLayout.LayoutParams fxLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fxLp.setMargins(0, 20, 0, 24);
        fxCard.setLayoutParams(fxLp);
        fxCard.setCardBackgroundColor(Color.parseColor("#182038"));
        fxCard.setRadius(32f);
        fxCard.setCardElevation(0f);

        LinearLayout fxCol = new LinearLayout(this);
        fxCol.setOrientation(LinearLayout.VERTICAL);
        fxCol.setPadding(28, 22, 28, 22);

        final TextView tvBassLabel = new TextView(this);
        tvBassLabel.setText("Bass Boost: " + (Music2Service.bassStrength / 10) + "%");
        tvBassLabel.setTextColor(Color.WHITE);
        tvBassLabel.setTextSize(13);
        tvBassLabel.setTypeface(null, Typeface.BOLD);
        fxCol.addView(tvBassLabel);

        SeekBar sbBass = new SeekBar(this);
        sbBass.setMax(1000);
        sbBass.setProgress(Music2Service.bassStrength);
        sbBass.getProgressDrawable().setColorFilter(Color.parseColor("#38BDF8"), PorterDuff.Mode.SRC_IN);
        sbBass.getThumb().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        sbBass.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                Music2Service.bassStrength = (short) progress;
                if (progress > 0 && !Music2Service.isEqEnabled) {
                    Music2Service.isEqEnabled = true;
                    swEq.setChecked(true);
                }
                tvBassLabel.setText("Bass Boost: " + (progress / 10) + "%");
                Music2Service.applyEqualizerValues();
                updateBottomToolColors();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        fxCol.addView(sbBass);

        final TextView tvVirtLabel = new TextView(this);
        tvVirtLabel.setText("3D Surround: " + (Music2Service.virtualizerStrength / 10) + "%");
        tvVirtLabel.setTextColor(Color.WHITE);
        tvVirtLabel.setTextSize(13);
        tvVirtLabel.setTypeface(null, Typeface.BOLD);
        tvVirtLabel.setPadding(0, 16, 0, 0);
        fxCol.addView(tvVirtLabel);

        SeekBar sbVirt = new SeekBar(this);
        sbVirt.setMax(1000);
        sbVirt.setProgress(Music2Service.virtualizerStrength);
        sbVirt.getProgressDrawable().setColorFilter(Color.parseColor("#38BDF8"), PorterDuff.Mode.SRC_IN);
        sbVirt.getThumb().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        sbVirt.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                Music2Service.virtualizerStrength = (short) progress;
                if (progress > 0 && !Music2Service.isEqEnabled) {
                    Music2Service.isEqEnabled = true;
                    swEq.setChecked(true);
                }
                tvVirtLabel.setText("3D Surround: " + (progress / 10) + "%");
                Music2Service.applyEqualizerValues();
                updateBottomToolColors();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        fxCol.addView(sbVirt);

        fxCard.addView(fxCol);
        root.addView(fxCard);

        MaterialButton btnCloseEq = new MaterialButton(this);
        btnCloseEq.setText("Done");
        btnCloseEq.setBackgroundColor(Color.parseColor("#38BDF8"));
        btnCloseEq.setTextColor(Color.parseColor("#020617"));
        btnCloseEq.setCornerRadius(36);
        btnCloseEq.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { eqDialog.dismiss(); }
        });
        root.addView(btnCloseEq);

        card.addView(root);
        eqDialog.setContentView(card);
        eqDialog.show();
    }

    private void showSpeedDialogWithShortcuts() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(48f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 44);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Playback Speed");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        box.addView(tvTitle);

        final TextView tvVal = new TextView(this);
        tvVal.setText(String.format(Locale.US, "%.2fx", Music2Service.currentSpeed));
        tvVal.setTextSize(34);
        tvVal.setTypeface(null, Typeface.BOLD);
        tvVal.setTextColor(Color.parseColor("#0B57D0"));
        tvVal.setPadding(0, 16, 0, 16);
        box.addView(tvVal);

        final SeekBar sb = new SeekBar(this);
        sb.setMax(55);
        sb.setProgress(Math.round((Music2Service.currentSpeed - 0.25f) / 0.05f));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float sp = 0.25f + (progress * 0.05f);
                tvVal.setText(String.format(Locale.US, "%.2fx", sp));
                tvApSpeedLabel.setText(String.format(Locale.US, "%.2fx", sp));
                if (Music2Service.instance != null) Music2Service.instance.setPlaybackSpeed(sp);
                updateBottomToolColors();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(sb);

        LinearLayout shortcutRow = new LinearLayout(this);
        shortcutRow.setOrientation(LinearLayout.HORIZONTAL);
        shortcutRow.setGravity(Gravity.CENTER);
        shortcutRow.setPadding(0, 26, 0, 28);

        float[] presets = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        for (final float p : presets) {
            TextView chip = new TextView(this);
            chip.setText(p + "x");
            chip.setTextSize(12);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setTextColor(Color.parseColor("#0B57D0"));
            chip.setPadding(18, 12, 18, 12);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#E8F0FE"));
            bg.setCornerRadius(28f);
            chip.setBackground(bg);

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.setMargins(6, 0, 6, 0);
            chip.setLayoutParams(cLp);

            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sb.setProgress(Math.round((p - 0.25f) / 0.05f));
                }
            });
            shortcutRow.addView(chip);
        }
        box.addView(shortcutRow);

        MaterialButton btnDone = new MaterialButton(this);
        btnDone.setText("Done");
        btnDone.setBackgroundColor(Color.parseColor("#0B57D0"));
        btnDone.setTextColor(Color.WHITE);
        btnDone.setCornerRadius(36);
        btnDone.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        box.addView(btnDone);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void showModernFileInfoSheet(Music2Service.TrackItem cur) {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(44, 24, 44, 44);
        root.setBackgroundColor(Color.WHITE);

        View handle = new View(this);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(96, 10);
        hLp.gravity = Gravity.CENTER_HORIZONTAL;
        hLp.setMargins(0, 0, 0, 28);
        handle.setLayoutParams(hLp);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Color.parseColor("#D0D5DD"));
        pill.setCornerRadius(5f);
        handle.setBackground(pill);
        root.addView(handle);

        TextView tvT = new TextView(this);
        tvT.setText(cur.title);
        tvT.setTextSize(17);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setTextColor(Color.parseColor("#1F1F1F"));
        root.addView(tvT);

        MaterialCardView infoCard = new MaterialCardView(this);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMargins(0, 22, 0, 26);
        infoCard.setLayoutParams(cLp);
        infoCard.setCardBackgroundColor(Color.parseColor("#F8F9FA"));
        infoCard.setRadius(32f);
        infoCard.setCardElevation(0f);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(32, 24, 32, 24);

        File f = cur.path != null ? new File(cur.path) : null;
        long realDur = (Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.getDuration() > 0)
                ? Music2Service.mediaPlayer.getDuration() : cur.duration;
        String dt = (f != null && f.exists()) ? DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(f.lastModified())).toString() : "Unknown";

        col.addView(createModernInfoRow("Artist", cur.artist));
        col.addView(createModernInfoRow("Duration", formatDuration(realDur)));
        col.addView(createModernInfoRow("File Size", String.format(Locale.US, "%.2f MB", cur.size / (1024.0 * 1024.0))));
        col.addView(createModernInfoRow("Modified", dt));
        col.addView(createModernInfoRow("Storage Location", cur.path != null ? cur.path : "Internal"));

        infoCard.addView(col);
        root.addView(infoCard);

        MaterialButton btnClose = new MaterialButton(this);
        btnClose.setText("Close");
        btnClose.setBackgroundColor(Color.parseColor("#0B57D0"));
        btnClose.setTextColor(Color.WHITE);
        btnClose.setCornerRadius(40);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sheet.dismiss(); }
        });
        root.addView(btnClose);

        sheet.setContentView(root);
        sheet.show();
    }

    private LinearLayout createModernInfoRow(String label, String val) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 9, 0, 9);

        TextView tvL = new TextView(this);
        tvL.setText(label);
        tvL.setTextSize(11);
        tvL.setTextColor(Color.parseColor("#5F6368"));

        TextView tvV = new TextView(this);
        tvV.setText(val);
        tvV.setTextSize(13);
        tvV.setTypeface(null, Typeface.BOLD);
        tvV.setTextColor(Color.parseColor("#1F1F1F"));
        tvV.setPadding(0, 2, 0, 0);

        row.addView(tvL);
        row.addView(tvV);
        return row;
    }

    private void showModernRenameDialog(final Music2Service.TrackItem cur) {
        if (cur.path == null) return;
        final File oldFile = new File(cur.path);
        if (!oldFile.exists()) return;

        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(44f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 40, 48, 40);
        box.setMinimumWidth(800);

        TextView tv = new TextView(this);
        tv.setText("Rename Audio");
        tv.setTextSize(18);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(Color.parseColor("#1F1F1F"));
        box.addView(tv);

        final EditText et = new EditText(this);
        et.setText(oldFile.getName());
        et.setTextColor(Color.parseColor("#1F1F1F"));
        et.setPadding(28, 24, 28, 24);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F3F5F9"));
        bg.setCornerRadius(24f);
        et.setBackground(bg);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.setMargins(0, 20, 0, 26);
        et.setLayoutParams(etLp);
        box.addView(et);

        MaterialButton btnSave = new MaterialButton(this);
        btnSave.setText("Save");
        btnSave.setBackgroundColor(Color.parseColor("#0B57D0"));
        btnSave.setTextColor(Color.WHITE);
        btnSave.setCornerRadius(36);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String nName = et.getText().toString().trim();
                if (!nName.isEmpty() && oldFile.getParentFile() != null) {
                    File newFile = new File(oldFile.getParentFile(), nName);
                    if (oldFile.renameTo(newFile)) {
                        if (starredPaths.contains(cur.path)) {
                            starredPaths.remove(cur.path);
                            starredPaths.add(newFile.getAbsolutePath());
                            saveStarredSet();
                        }
                        MediaScannerConnection.scanFile(AudioPlayerActivity.this, new String[]{cur.path, newFile.getAbsolutePath()}, null, null);
                        cur.path = newFile.getAbsolutePath();
                        cur.uri = Uri.fromFile(newFile);
                        cur.title = nName.replaceFirst("[.][^.]+$", "");
                        tvApTitle.setText(cur.title);
                        if (queueAdapter != null) queueAdapter.notifyDataSetChanged();
                        dlg.dismiss();
                        Toast.makeText(AudioPlayerActivity.this, "Renamed successfully!", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        box.addView(btnSave);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void setTrackAsRingtone(Music2Service.TrackItem cur) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            Toast.makeText(this, "Allow 'Modify system settings' permission first", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
            return;
        }
        try {
            Uri targetUri = cur.uri;
            if (cur.path != null) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DATA, cur.path);
                values.put(MediaStore.MediaColumns.TITLE, cur.title);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "audio/*");
                values.put(MediaStore.Audio.Media.IS_RINGTONE, true);
                Uri externalUri = MediaStore.Audio.Media.getContentUriForPath(cur.path);
                if (externalUri != null) {
                    getContentResolver().delete(externalUri, MediaStore.MediaColumns.DATA + "=?", new String[]{cur.path});
                    targetUri = getContentResolver().insert(externalUri, values);
                }
            }
            if (targetUri != null) {
                RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, targetUri);
                Toast.makeText(this, "Ringtone set: " + cur.title, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Unable to set ringtone", Toast.LENGTH_SHORT).show();
        }
    }

    private void openWithExternalPlayer(Music2Service.TrackItem cur) {
        try {
            Uri u = (cur.path != null && new File(cur.path).exists())
                    ? FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(cur.path))
                    : cur.uri;
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(u, "audio/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(Intent.createChooser(intent, "Open with"));
        } catch (Exception e) {
            Toast.makeText(this, "No external app found", Toast.LENGTH_SHORT).show();
        }
    }

    public void performCommandAction(String cmd, Intent extra) {
        Music2Service.TrackItem cur = getCurrentTrack();
        if ("equalizer".equals(cmd)) {
            showModernEqualizerDialog();
        } else if ("ringtone".equals(cmd)) {
            if (cur != null) setTrackAsRingtone(cur);
        } else if ("star".equals(cmd)) {
            if (cur != null && cur.path != null) {
                if (starredPaths.contains(cur.path)) starredPaths.remove(cur.path);
                else starredPaths.add(cur.path);
                saveStarredSet();
                updateStarIcon(cur);
            }
        } else if ("trim".equals(cmd)) {
            if (cur != null) {
                NexFileAudioTrimmer.showTrimDialog(this, cur.path, cur.uri, cur.title, cur.duration);
            }
        } else if ("refresh_ui".equals(cmd)) {
            updateShuffleRepeatIcons();
            updateBottomToolColors();
        } else if ("move_to_safe_folder".equals(cmd)) {
            if (cur != null) moveToSafeFolder(cur);
        } else if ("delete".equals(cmd)) {
            if (cur != null) deleteCurrentTrack(cur);
        } else if ("rename".equals(cmd)) {
            if (cur != null) showModernRenameDialog(cur);
        } else if ("set_visualizer".equals(cmd)) {
            String eff = extra != null ? extra.getStringExtra("effect") : "";
            String lower = eff != null ? eff.trim().toLowerCase(Locale.US) : "";
            if (lower.contains("3d") && !lower.contains("cyber")) {
                currentCardMode = MODE_3D_CHARACTER;
                applyCardModeVisibility(true);
            } else if (lower.contains("album") || lower.contains("art") || lower.contains("cover")) {
                currentCardMode = MODE_ALBUM_ART;
                applyCardModeVisibility(true);
            } else if (lower.contains("status") || lower.contains("system") || lower.contains("battery")) {
                currentCardMode = MODE_SYSTEM_STATUS;
                applyCardModeVisibility(true);
            } else {
                java.util.List<VisualEffectRegistry.EffectDescriptor> effects = VisualEffectRegistry.getEffects();
                if (!effects.isEmpty()) {
                    int targetIdx = selectedEffectIndex;
                    if (lower.isEmpty() || "next".equals(lower)) {
                        targetIdx = (selectedEffectIndex + 1) % effects.size();
                    } else {
                        for (int idx = 0; idx < effects.size(); idx++) {
                            VisualEffectRegistry.EffectDescriptor d = effects.get(idx);
                            if (d.id.toLowerCase(Locale.US).contains(lower) || d.title.toLowerCase(Locale.US).contains(lower)) {
                                targetIdx = idx;
                                break;
                            }
                        }
                    }
                    selectedEffectIndex = targetIdx;
                    getSharedPreferences("PlayerThemePrefs", MODE_PRIVATE)
                            .edit().putString(PREF_EFFECT_ID, effects.get(targetIdx).id).apply();
                    currentCardMode = MODE_VISUALIZER;
                    rebuildActiveVisualizerView();
                    applyCardModeVisibility(true);
                }
            }
        }
    }

    private Music2Service.TrackItem getCurrentTrack() {
        if (Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
            return Music2Service.queueList.get(Music2Service.currentIndex);
        }
        return null;
    }

    private void syncWithCurrentTrack() {
        Music2Service.TrackItem cur = getCurrentTrack();
        if (cur == null) return;

        tvApSourceLabel.setText(Music2Service.sourceTitle);
        tvApTitle.setText(cur.title);
        tvApArtist.setText(cur.artist);
        tvApTotalTime.setText(formatDuration(cur.duration));
        tvApSpeedLabel.setText(String.format(Locale.US, "%.2fx", Music2Service.currentSpeed));
        tvApSleepLabel.setText(Music2Service.remainingSleepMillis > 0 ? formatHMS(Music2Service.remainingSleepMillis) : "Sleep");
        updateBottomToolColors();

        boolean playing = Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying();
        ivApPlayPause.setImageResource(playing ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        ivApPlayPause.setColorFilter(isNightMode ? Color.parseColor("#181C2E") : Color.WHITE, PorterDuff.Mode.SRC_IN);
        if (character3dView != null) character3dView.setPlayingState(playing);
        if (activeVisualizerView != null) {
            ensureAudioPermissionAndAttach(currentCardMode == MODE_VISUALIZER);
            setPlayingOnEffectView(activeVisualizerView, playing);
        }

        updateShuffleRepeatIcons();
        updateStarIcon(cur);
        loadAlbumArtSafe(cur);
        if (queueAdapter != null) queueAdapter.notifyDataSetChanged();
    }

    private void updateShuffleRepeatIcons() {
        ivApShuffle.setColorFilter(Color.parseColor(Music2Service.isShuffle ? "#8AB4F8" : "#B0B7C3"), PorterDuff.Mode.SRC_IN);
        ivApRepeat.setColorFilter(Color.parseColor(Music2Service.isRepeat ? "#8AB4F8" : "#B0B7C3"), PorterDuff.Mode.SRC_IN);
    }

    private void updateStarIcon(Music2Service.TrackItem cur) {
        if (cur.path != null && starredPaths.contains(cur.path)) {
            ivApStar.setImageResource(R.drawable.ic_star_filled);
            ivApStar.clearColorFilter();
        } else {
            ivApStar.setImageResource(R.drawable.ic_star);
            ivApStar.setColorFilter(isNightMode ? Color.WHITE : Color.parseColor("#0F172A"), PorterDuff.Mode.SRC_IN);
        }
    }

    private void loadAlbumArtSafe(final Music2Service.TrackItem audio) {
        final String key = audio.path != null ? audio.path : audio.title;
        ivApAlbumArt.setTag(key);
        Bitmap cached = artCache.get(key);
        if (cached != null) {
            applyArtBitmap(cached);
            return;
        }

        ivApAlbumArt.setImageResource(R.drawable.ic_audio);
        ivApAlbumArt.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = (int) (42 * getResources().getDisplayMetrics().density);
        ivApAlbumArt.setPadding(pad, pad, pad, pad);
        ivApAlbumArt.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);

        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = extractSmallOrLargeArt(audio.path, 400);
                if (bmp != null) {
                    artCache.put(key, bmp);
                    final Bitmap finalBmp = bmp;
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (key.equals(ivApAlbumArt.getTag())) {
                                applyArtBitmap(finalBmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private Bitmap extractSmallOrLargeArt(String filePath, int sampleDiv) {
        if (filePath == null) return null;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(filePath);
            byte[] data = mmr.getEmbeddedPicture();
            if (data != null) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sampleDiv > 200 ? 2 : 6;
                return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            }
        } catch (Exception ignored) {
        } finally {
            try { mmr.release(); } catch (Exception ignored) {}
        }
        return null;
    }

    private void applyArtBitmap(Bitmap bmp) {
        ivApAlbumArt.clearColorFilter();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) ivApAlbumArt.setImageTintList(null);
        ivApAlbumArt.setPadding(0, 0, 0, 0);
        ivApAlbumArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivApAlbumArt.setImageBitmap(bmp);
    }

    private void showSleepTimerDialog() {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(48f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 44);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setMinimumWidth(820);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Sleep Timer");
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        box.addView(tvTitle);

        if (Music2Service.remainingSleepMillis > 0) {
            activeSleepCountdownTv = new TextView(this);
            activeSleepCountdownTv.setText(formatHMS(Music2Service.remainingSleepMillis));
            activeSleepCountdownTv.setTextSize(30);
            activeSleepCountdownTv.setTypeface(null, Typeface.BOLD);
            activeSleepCountdownTv.setTextColor(Color.parseColor("#0B57D0"));
            activeSleepCountdownTv.setPadding(0, 20, 0, 24);
            box.addView(activeSleepCountdownTv);

            MaterialButton btnCancel = new MaterialButton(this);
            btnCancel.setText("Cancel Timer");
            btnCancel.setBackgroundColor(Color.parseColor("#D93025"));
            btnCancel.setTextColor(Color.WHITE);
            btnCancel.setCornerRadius(36);
            btnCancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Music2Service.instance != null) Music2Service.instance.cancelSleepTimer();
                    activeSleepCountdownTv = null;
                    tvApSleepLabel.setText("Sleep");
                    updateBottomToolColors();
                    dlg.dismiss();
                }
            });
            box.addView(btnCancel);
        } else {
            LinearLayout pickRow = new LinearLayout(this);
            pickRow.setOrientation(LinearLayout.HORIZONTAL);
            pickRow.setGravity(Gravity.CENTER);
            pickRow.setPadding(0, 20, 0, 24);

            final NumberPicker npH = new NumberPicker(this);
            npH.setMinValue(0); npH.setMaxValue(23); npH.setValue(0);
            final NumberPicker npM = new NumberPicker(this);
            npM.setMinValue(0); npM.setMaxValue(59); npM.setValue(15);
            final NumberPicker npS = new NumberPicker(this);
            npS.setMinValue(0); npS.setMaxValue(59); npS.setValue(0);

            pickRow.addView(npH);
            pickRow.addView(npM);
            pickRow.addView(npS);
            box.addView(pickRow);

            MaterialButton btnStart = new MaterialButton(this);
            btnStart.setText("Start Timer");
            btnStart.setBackgroundColor(Color.parseColor("#0B57D0"));
            btnStart.setTextColor(Color.WHITE);
            btnStart.setCornerRadius(36);
            btnStart.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    long ms = ((npH.getValue() * 3600L) + (npM.getValue() * 60L) + npS.getValue()) * 1000L;
                    if (ms <= 0) {
                        Toast.makeText(AudioPlayerActivity.this, "Select a valid time", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (Music2Service.instance != null) Music2Service.instance.startSleepTimer(ms);
                    updateBottomToolColors();
                    dlg.dismiss();
                    Toast.makeText(AudioPlayerActivity.this, "Sleep timer started", Toast.LENGTH_SHORT).show();
                }
            });
            box.addView(btnStart);
        }

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void moveToSafeFolder(final Music2Service.TrackItem cur) {
        if (cur.path == null) return;
        final File src = new File(cur.path);
        if (!src.exists()) return;

        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    File safeDir = new File(getFilesDir(), ".SafeVault");
                    if (!safeDir.exists()) safeDir.mkdirs();
                    File dest = new File(safeDir, System.currentTimeMillis() + "_" + src.getName());

                    java.io.InputStream in = new java.io.FileInputStream(src);
                    java.io.OutputStream out = new java.io.FileOutputStream(dest);
                    byte[] buf = new byte[8192];
                    int len;
                    while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                    in.close();
                    out.close();

                    src.delete();
                    MediaScannerConnection.scanFile(AudioPlayerActivity.this, new String[]{cur.path}, null, null);
                    starredPaths.remove(cur.path);
                    saveStarredSet();

                    SharedPreferences vp = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                    Set<String> set = new HashSet<>(vp.getStringSet("vault_items", new HashSet<String>()));
                    set.add(dest.getAbsolutePath() + "|" + src.getName() + "|Audio|" + cur.duration + "|" + cur.size);
                    vp.edit().putStringSet("vault_items", set).apply();

                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(AudioPlayerActivity.this, "Secured in Safe folder!", Toast.LENGTH_SHORT).show();
                            if (Music2Service.instance != null) Music2Service.instance.playNext();
                        }
                    });
                } catch (Exception ignored) {}
            }
        });
    }

    private void deleteCurrentTrack(final Music2Service.TrackItem cur) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(44f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 38, 48, 38);
        box.setMinimumWidth(780);

        TextView tvT = new TextView(this);
        tvT.setText("Delete Permanently?");
        tvT.setTextSize(18);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setTextColor(Color.parseColor("#1F1F1F"));
        box.addView(tvT);

        TextView tvM = new TextView(this);
        tvM.setText(cur.title + "\n\nThis audio file will be permanently deleted.");
        tvM.setTextSize(13);
        tvM.setTextColor(Color.parseColor("#5F6368"));
        tvM.setPadding(0, 14, 0, 24);
        box.addView(tvM);

        MaterialButton btnDel = new MaterialButton(this);
        btnDel.setText("Delete");
        btnDel.setBackgroundColor(Color.parseColor("#D93025"));
        btnDel.setTextColor(Color.WHITE);
        btnDel.setCornerRadius(32);
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (cur.path != null) {
                    File f = new File(cur.path);
                    if (f.delete()) {
                        MediaScannerConnection.scanFile(AudioPlayerActivity.this, new String[]{cur.path}, null, null);
                    }
                    starredPaths.remove(cur.path);
                    saveStarredSet();
                }
                dlg.dismiss();
                Toast.makeText(AudioPlayerActivity.this, "Deleted!", Toast.LENGTH_SHORT).show();
                if (Music2Service.queueList.size() > 1 && Music2Service.instance != null) {
                    Music2Service.queueList.remove(cur);
                    Music2Service.instance.playAtIndex(Math.min(Music2Service.currentIndex, Music2Service.queueList.size() - 1));
                } else {
                    finish();
                }
            }
        });
        box.addView(btnDel);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void showBadge(String msg) {
        tvApStatusBadge.setText(msg);
        cardApVolumeBadge.setVisibility(View.VISIBLE);
        cardApVolumeBadge.removeCallbacks(hideBadgeRunnable);
        cardApVolumeBadge.postDelayed(hideBadgeRunnable, 950);
    }

    private String formatDuration(long ms) {
        if (ms <= 0) return "00:00";
        long sec = ms / 1000;
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    private String formatHMS(long ms) {
        long sec = ms / 1000;
        return String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60);
    }

    @Override
    public void onTrackChanged(int index) {
        lastAttachedSessionId = -1;
        if (character3dView != null) character3dView.triggerTrackChangeAction();
        if (activeVisualizerView != null) {
            ensureAudioPermissionAndAttach(false);
            triggerTrackChangeOnEffectView(activeVisualizerView);
        }
        syncWithCurrentTrack();
    }

    @Override
    public void onPlayStateChanged(boolean isPlaying) {
        ivApPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        ivApPlayPause.setColorFilter(isNightMode ? Color.parseColor("#181C2E") : Color.WHITE, PorterDuff.Mode.SRC_IN);
        if (character3dView != null) character3dView.setPlayingState(isPlaying);
        if (activeVisualizerView != null) {
            if (isPlaying) {
                lastAttachedSessionId = -1;
            }
            ensureAudioPermissionAndAttach(currentCardMode == MODE_VISUALIZER);
            setPlayingOnEffectView(activeVisualizerView, isPlaying);
        }
    }

    @Override
    public void onSleepTick(long millisLeft) {
        tvApSleepLabel.setText(formatHMS(millisLeft));
        updateBottomToolColors();
        if (activeSleepCountdownTv != null) activeSleepCountdownTv.setText(formatHMS(millisLeft));
    }

    @Override
    public void onSleepFinished() {
        tvApSleepLabel.setText("Sleep");
        updateBottomToolColors();
        activeSleepCountdownTv = null;
        Toast.makeText(this, "Sleep timer finished", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        releaseEffectView(activeVisualizerView);
        if (Music2Service.stateListener == this) Music2Service.stateListener = null;
        artExecutor.shutdownNow();
    }

    class QueueAdapter extends RecyclerView.Adapter<QueueAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(parent.getContext());
            row.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(14, 10, 12, 10);

            MaterialCardView thumbCard = new MaterialCardView(parent.getContext());
            thumbCard.setLayoutParams(new LinearLayout.LayoutParams(96, 96));
            thumbCard.setRadius(14f);
            thumbCard.setCardBackgroundColor(Color.parseColor("#2A304A"));
            thumbCard.setCardElevation(0f);

            ImageView ivThumb = new ImageView(parent.getContext());
            ivThumb.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ivThumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            ivThumb.setPadding(18, 18, 18, 18);
            ivThumb.setImageResource(R.drawable.ic_audio);
            ivThumb.setColorFilter(Color.parseColor("#38BDF8"), PorterDuff.Mode.SRC_IN);
            thumbCard.addView(ivThumb);

            TextView tvTitle = new TextView(parent.getContext());
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tvLp.setMargins(14, 0, 8, 0);
            tvTitle.setLayoutParams(tvLp);
            tvTitle.setTextSize(12);
            tvTitle.setMaxLines(2);

            ImageView ivMark = new ImageView(parent.getContext());
            ivMark.setLayoutParams(new LinearLayout.LayoutParams(44, 44));
            ivMark.setPadding(8, 8, 8, 8);

            row.addView(thumbCard);
            row.addView(tvTitle);
            row.addView(ivMark);
            return new ViewHolder(row, ivThumb, tvTitle, ivMark);
        }

        @Override
        public void onBindViewHolder(@NonNull final ViewHolder holder, final int position) {
            final Music2Service.TrackItem item = Music2Service.queueList.get(position);
            boolean isCurrent = position == Music2Service.currentIndex;
            boolean isMarked = markedQueueItems.contains(item);

            holder.tvTitle.setText((position + 1) + ". " + item.title);
            holder.tvTitle.setTextColor(isCurrent ? Color.parseColor("#38BDF8") : Color.WHITE);
            holder.tvTitle.setTypeface(null, isCurrent ? Typeface.BOLD : Typeface.NORMAL);

            holder.rootRow.setBackgroundColor(isMarked
                    ? Color.parseColor("#3338BDF8")
                    : (isCurrent ? Color.parseColor("#22FFFFFF") : Color.TRANSPARENT));

            holder.ivMark.setVisibility(isQueueMarkMode || isMarked ? View.VISIBLE : View.INVISIBLE);
            holder.ivMark.setImageResource(isMarked ? R.drawable.ic_check_circle : R.drawable.ic_uncheck_circle);

            final String key = item.path != null ? item.path : String.valueOf(position);
            holder.ivThumb.setTag(key);
            Bitmap cached = artCache.get(key);
            if (cached != null) {
                holder.ivThumb.clearColorFilter();
                holder.ivThumb.setPadding(0, 0, 0, 0);
                holder.ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                holder.ivThumb.setImageBitmap(cached);
            } else {
                holder.ivThumb.setPadding(18, 18, 18, 18);
                holder.ivThumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                holder.ivThumb.setImageResource(R.drawable.ic_audio);
                holder.ivThumb.setColorFilter(Color.parseColor("#38BDF8"), PorterDuff.Mode.SRC_IN);

                if (item.path != null) {
                    artExecutor.execute(new Runnable() {
                        @Override
                        public void run() {
                            Bitmap bmp = extractSmallOrLargeArt(item.path, 120);
                            if (bmp != null) {
                                artCache.put(key, bmp);
                                final Bitmap finalBmp = bmp;
                                handler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (key.equals(holder.ivThumb.getTag())) {
                                            holder.ivThumb.clearColorFilter();
                                            holder.ivThumb.setPadding(0, 0, 0, 0);
                                            holder.ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                            holder.ivThumb.setImageBitmap(finalBmp);
                                        }
                                    }
                                });
                            }
                        }
                    });
                }
            }

            holder.rootRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isQueueMarkMode) {
                        toggleQueueMark(item);
                    } else {
                        if (Music2Service.instance != null) {
                            Music2Service.instance.playAtIndex(position);
                        }
                        layoutApDrawerOverlay.setVisibility(View.GONE);
                    }
                }
            });

            holder.rootRow.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    toggleQueueMark(item);
                    return true;
                }
            });
        }

        @Override
        public int getItemCount() {
            return Music2Service.queueList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            LinearLayout rootRow;
            ImageView ivThumb, ivMark;
            TextView tvTitle;

            ViewHolder(View itemView, ImageView ivThumb, TextView tvTitle, ImageView ivMark) {
                super(itemView);
                this.rootRow = (LinearLayout) itemView;
                this.ivThumb = ivThumb;
                this.tvTitle = tvTitle;
                this.ivMark = ivMark;
            }
        }
    }


    @Override
    public boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult) {
        if ("back".equals(cmd)) {
            finish();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "অডিও প্লেয়ার থেকে পিছনে যাওয়া হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            performCommandAction("star", null);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "গানটির Starred অবস্থা আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            performCommandAction("delete", null);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "বর্তমান গান ডিলিট ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("rename_item".equals(cmd)) {
            performCommandAction("rename", null);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            performCommandAction("move_to_safe_folder", null);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "গানটি Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        Music2Service.TrackItem cur = getCurrentTrack();
        if (cur == null) return "Audio Player খোলা আছে, বর্তমানে কোনো গান লোড করা নেই।";
        boolean playing = Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying();
        return "Audio Player: " + (playing ? "বাজছে" : "পজ করা") + " — " + cur.title + " (" + cur.artist + ")। কিউতে মোট " + Music2Service.queueList.size() + "টি গান আছে।";
    }

}