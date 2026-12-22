package com.ai.app.my;

import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.MediaScannerConnection;
import android.media.PlaybackParams;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.Rational;
import android.util.Size;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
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
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VideoPlayerActivity extends AppCompatActivity implements TextureView.SurfaceTextureListener, NexFileCommandBus.DirectUiController {

    private static final String ACTION_PIP_CONTROL = "com.ai.app.my.PIP_CONTROL";
    private static final String EXTRA_CONTROL_TYPE = "control_type";
    private static final int CONTROL_PREV = 1;
    private static final int CONTROL_PLAY_PAUSE = 2;
    private static final int CONTROL_NEXT = 3;

    private static final int REQ_PERM_DELETE_VIDEO = 701;
    private static final int REQ_SAFE_DELETE_VIDEO = 702;

    private static final int COLOR_ACTIVE_ICON = Color.parseColor("#8AB4F8");
    private static final int COLOR_DEFAULT_ICON = Color.WHITE;

    public static class VideoItem {
        public String title;
        public String path;
        public Uri uri;
        public long durationMs;

        public VideoItem(String title, String path, Uri uri) {
            this.title = title;
            this.path = path;
            this.uri = uri;
            this.durationMs = 0;
        }
    }

    public static VideoPlayerActivity activeInstance;
    public static List<VideoItem> activePlaylist = new ArrayList<>();
    public static int currentVideoIndex = 0;
    public static String playlistSourceName = "Videos";

    private FrameLayout videoZoomContainer;
    private TextureView textureView;
    private Surface videoSurface;
    private MediaPlayer mediaPlayer;

    private RelativeLayout rootVideoPlayer, layoutPlayerControls, layoutPlaylistDrawerOverlay;
    private LinearLayout panelLeftPlaylist;
    private TextView tvVideoTitle, tvVideoCurTime, tvVideoTotTime, tvGestureIndicator;
    private TextView tvDrawerPlaylistHeader, btnDrawerPlayNext, tvSleepBtnLabel, tvSpeedBtnLabel, tvAudioBtnLabel, tvPipBtnLabel;
    private ImageView ivPlayerBack, ivPlayerPlaylistBtn, ivPlayerShare, ivPlayerStar, ivPlayerMore;
    private ImageView ivVideoPrev, ivVideoPlayPause, ivVideoNext, ivRotateOrientation, ivFullscreenToggle;
    private ImageView ivAudioBtnIcon, ivSleepBtnIcon, ivSpeedBtnIcon, ivPipBtnIcon;
    private MaterialCardView cardCenterPlayPause;
    private SeekBar videoSeekBar;
    private RecyclerView recyclerSidePlaylist;

    private SidePlaylistAdapter sideAdapter;
    private Set<VideoItem> markedPlaylistVideos = new HashSet<>();
    private Set<String> starredPaths = new HashSet<>();

    private Handler handler = new Handler(Looper.getMainLooper());
    private ExecutorService thumbExecutor = Executors.newFixedThreadPool(3);
    private LruCache<String, Bitmap> thumbCache = new LruCache<>(60);

    private boolean isControlsVisible = true;
    private float currentSpeed = 1.0f;
    private boolean isSurfaceReady = false;
    private boolean isInPipMode = false;
    private boolean isEnteringPip = false;
    private boolean isBgAudioModeActive = false;

    private int screenSizeMode = 1;
    private VideoItem pendingDeleteTarget;

    private CountDownTimer videoSleepTimer;
    private long remainingSleepMillis = 0;
    private TextView activeSleepCountdownTv;

    private GestureDetector gestureDetector;
    private AudioManager audioManager;
    private BroadcastReceiver pipControlReceiver;

    private Runnable hideControlsRunnable = new Runnable() {
        @Override
        public void run() {
            if (isControlsVisible && mediaPlayer != null && mediaPlayer.isPlaying()
                    && layoutPlaylistDrawerOverlay.getVisibility() != View.VISIBLE) {
                layoutPlayerControls.setVisibility(View.GONE);
                isControlsVisible = false;
            }
        }
    };

    private Runnable hideBadgeRunnable = new Runnable() {
        @Override
        public void run() {
            tvGestureIndicator.setVisibility(View.GONE);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        stopBackgroundAudioServices();

        enableEdgeToEdgeFullscreen();
        setContentView(R.layout.video_player);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        isBgAudioModeActive = VideoMusicService.isBackgroundAudioEnabled;

        loadStarredSet();
        initViews();
        syncFeatureButtonColors();
        updateDrawerWidthOneThird();
        setupControlsAndGestures();
        registerPipReceiver();
        NexFileCommandBus.ensureRegistered(this);
        activeInstance = this;
        NexFileCommandBus.setActiveActivity(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        activeInstance = this;
        NexFileCommandBus.setActiveActivity(this);
    }

    private void stopBackgroundAudioServices() {
        if (VideoMusicService.instance != null) {
            if (!VideoMusicService.playlist.isEmpty()) {
                activePlaylist = new ArrayList<>(VideoMusicService.playlist);
                currentVideoIndex = VideoMusicService.currentIndex;
            }
            int bgPos = VideoMusicService.instance.getCurrentPositionSafe();
            if (bgPos > 0 && currentVideoIndex >= 0 && currentVideoIndex < activePlaylist.size()) {
                VideoItem cur = activePlaylist.get(currentVideoIndex);
                String key = cur.path != null ? cur.path : cur.title;
                getSharedPreferences("VideoResumePrefs", MODE_PRIVATE).edit().putInt(key, bgPos).apply();
            }
            boolean keepFlag = VideoMusicService.isBackgroundAudioEnabled;
            VideoMusicService.instance.stopAudioAndService();
            VideoMusicService.isBackgroundAudioEnabled = keepFlag;
        }

        if (Music2Service.instance != null) {
            Music2Service.instance.pauseForVideoPlayback();
        } else if (Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying()) {
            try { Music2Service.mediaPlayer.pause(); } catch (Exception ignored) {}
        }

        if (MusicService.mediaPlayer != null && MusicService.mediaPlayer.isPlaying() && MusicService.instance != null) {
            if (MusicService.currentIndex >= 0 && MusicService.currentIndex < MusicService.queueList.size()) {
                AudioActivity.AudioModel runningAudio = MusicService.queueList.get(MusicService.currentIndex);
                if (runningAudio.path != null) {
                    int pos = MusicService.mediaPlayer.getCurrentPosition();
                    getSharedPreferences("VideoResumePrefs", MODE_PRIVATE)
                            .edit().putInt(runningAudio.path, pos).apply();
                }
            }
            MusicService.instance.togglePlayPause();
        }
    }

    private void registerPipReceiver() {
        pipControlReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || !ACTION_PIP_CONTROL.equals(intent.getAction())) return;
                int type = intent.getIntExtra(EXTRA_CONTROL_TYPE, 0);
                if (type == CONTROL_PREV) {
                    playPrevVideo();
                } else if (type == CONTROL_PLAY_PAUSE) {
                    togglePlayPause();
                } else if (type == CONTROL_NEXT) {
                    playNextVideo();
                }
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipControlReceiver, new IntentFilter(ACTION_PIP_CONTROL), Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(pipControlReceiver, new IntentFilter(ACTION_PIP_CONTROL));
        }
    }

    private void enableEdgeToEdgeFullscreen() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(lp);
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        starredPaths = new HashSet<>(prefs.getStringSet("starred_list", new HashSet<String>()));
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", starredPaths).apply();
    }

    private void saveVideoPlaybackPosition() {
        if (mediaPlayer == null || currentVideoIndex < 0 || currentVideoIndex >= activePlaylist.size()) return;
        try {
            VideoItem cur = activePlaylist.get(currentVideoIndex);
            String key = cur.path != null ? cur.path : cur.title;
            int pos = mediaPlayer.getCurrentPosition();
            int dur = mediaPlayer.getDuration();
            int savePos = (dur > 0 && pos >= dur - 2000) ? 0 : pos;
            getSharedPreferences("VideoResumePrefs", MODE_PRIVATE)
                    .edit().putInt(key, savePos).apply();
        } catch (Exception ignored) {}
    }

    private int getSavedVideoPosition(VideoItem video) {
        String key = video.path != null ? video.path : video.title;
        return getSharedPreferences("VideoResumePrefs", MODE_PRIVATE).getInt(key, 0);
    }

    private void updateDrawerWidthOneThird() {
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(dm);
        int oneThirdWidth = Math.max(dm.widthPixels / 3, (int) (245 * dm.density));
        ViewGroup.LayoutParams lp = panelLeftPlaylist.getLayoutParams();
        lp.width = oneThirdWidth;
        panelLeftPlaylist.setLayoutParams(lp);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        enableEdgeToEdgeFullscreen();
        updateDrawerWidthOneThird();
        rootVideoPlayer.post(new Runnable() {
            @Override
            public void run() {
                applyCurrentScreenSizeMode(false);
            }
        });
    }

    private void initViews() {
        rootVideoPlayer = findViewById(R.id.rootVideoPlayer);
        videoZoomContainer = findViewById(R.id.videoZoomContainer);
        layoutPlayerControls = findViewById(R.id.layoutPlayerControls);
        textureView = findViewById(R.id.videoTextureView);
        textureView.setSurfaceTextureListener(this);

        tvVideoTitle = findViewById(R.id.tvVideoTitle);
        tvVideoCurTime = findViewById(R.id.tvVideoCurTime);
        tvVideoTotTime = findViewById(R.id.tvVideoTotTime);
        tvGestureIndicator = findViewById(R.id.tvGestureIndicator);
        tvSleepBtnLabel = findViewById(R.id.tvSleepBtnLabel);
        tvSpeedBtnLabel = findViewById(R.id.tvSpeedBtnLabel);

        ivPlayerBack = findViewById(R.id.ivPlayerBack);
        ivPlayerPlaylistBtn = findViewById(R.id.ivPlayerPlaylistBtn);
        ivPlayerShare = findViewById(R.id.ivPlayerShare);
        ivPlayerStar = findViewById(R.id.ivPlayerStar);
        ivPlayerMore = findViewById(R.id.ivPlayerMore);

        ivVideoPrev = findViewById(R.id.ivVideoPrev);
        cardCenterPlayPause = findViewById(R.id.cardCenterPlayPause);
        ivVideoPlayPause = findViewById(R.id.ivVideoPlayPause);
        ivVideoNext = findViewById(R.id.ivVideoNext);
        ivRotateOrientation = findViewById(R.id.ivRotateOrientation);
        ivFullscreenToggle = findViewById(R.id.ivFullscreenToggle);

        LinearLayout btnAudio = findViewById(R.id.btnPlayAsAudio);
        if (btnAudio != null) {
            for (int i = 0; i < btnAudio.getChildCount(); i++) {
                View child = btnAudio.getChildAt(i);
                if (child instanceof ImageView) ivAudioBtnIcon = (ImageView) child;
                else if (child instanceof TextView) tvAudioBtnLabel = (TextView) child;
            }
        }

        LinearLayout btnSleep = findViewById(R.id.btnVideoSleepTimer);
        if (btnSleep != null) {
            for (int i = 0; i < btnSleep.getChildCount(); i++) {
                View child = btnSleep.getChildAt(i);
                if (child instanceof ImageView) ivSleepBtnIcon = (ImageView) child;
            }
        }

        LinearLayout btnSpeed = findViewById(R.id.btnVideoSpeedControl);
        if (btnSpeed != null) {
            for (int i = 0; i < btnSpeed.getChildCount(); i++) {
                View child = btnSpeed.getChildAt(i);
                if (child instanceof ImageView) ivSpeedBtnIcon = (ImageView) child;
            }
        }

        LinearLayout btnPip = findViewById(R.id.btnVideoPipMode);
        if (btnPip != null) {
            for (int i = 0; i < btnPip.getChildCount(); i++) {
                View child = btnPip.getChildAt(i);
                if (child instanceof ImageView) ivPipBtnIcon = (ImageView) child;
                else if (child instanceof TextView) tvPipBtnLabel = (TextView) child;
            }
        }

        videoSeekBar = findViewById(R.id.videoSeekBar);
        videoSeekBar.getProgressDrawable().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        videoSeekBar.getThumb().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        tvVideoTitle.setSelected(true);

        layoutPlaylistDrawerOverlay = findViewById(R.id.layoutPlaylistDrawerOverlay);
        panelLeftPlaylist = findViewById(R.id.panelLeftPlaylist);
        tvDrawerPlaylistHeader = findViewById(R.id.tvDrawerPlaylistHeader);
        btnDrawerPlayNext = findViewById(R.id.btnDrawerPlayNext);
        recyclerSidePlaylist = findViewById(R.id.recyclerSidePlaylist);

        recyclerSidePlaylist.setLayoutManager(new LinearLayoutManager(this));
        sideAdapter = new SidePlaylistAdapter();
        recyclerSidePlaylist.setAdapter(sideAdapter);
    }

    private void syncFeatureButtonColors() {
        // ১. Audio বাটন (ডিফল্ট সাদা, চালু থাকলে নীল)
        int audioCol = isBgAudioModeActive ? COLOR_ACTIVE_ICON : COLOR_DEFAULT_ICON;
        if (ivAudioBtnIcon != null) ivAudioBtnIcon.setColorFilter(audioCol, PorterDuff.Mode.SRC_IN);
        if (tvAudioBtnLabel != null) tvAudioBtnLabel.setTextColor(audioCol);

        // ২. Sleep Timer বাটন (ডিফল্ট সাদা, চালু থাকলে নীল)
        boolean sleepActive = remainingSleepMillis > 0;
        int sleepCol = sleepActive ? COLOR_ACTIVE_ICON : COLOR_DEFAULT_ICON;
        if (ivSleepBtnIcon != null) ivSleepBtnIcon.setColorFilter(sleepCol, PorterDuff.Mode.SRC_IN);
        if (tvSleepBtnLabel != null) tvSleepBtnLabel.setTextColor(sleepCol);

        // ৩. Speed বাটন (ডিফল্ট 1.00x সাদা, পরিবর্তন করলে নীল)
        boolean speedActive = Math.abs(currentSpeed - 1.0f) > 0.01f;
        int speedCol = speedActive ? COLOR_ACTIVE_ICON : COLOR_DEFAULT_ICON;
        if (ivSpeedBtnIcon != null) ivSpeedBtnIcon.setColorFilter(speedCol, PorterDuff.Mode.SRC_IN);
        if (tvSpeedBtnLabel != null) tvSpeedBtnLabel.setTextColor(speedCol);

        // ৪. Mini Screen বাটন (ডিফল্ট সাদা, চালু থাকলে নীল)
        boolean pipActive = isInPipMode || isEnteringPip;
        int pipCol = pipActive ? COLOR_ACTIVE_ICON : COLOR_DEFAULT_ICON;
        if (ivPipBtnIcon != null) ivPipBtnIcon.setColorFilter(pipCol, PorterDuff.Mode.SRC_IN);
        if (tvPipBtnLabel != null) tvPipBtnLabel.setTextColor(pipCol);
    }

    private void setupControlsAndGestures() {
        ivPlayerBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleExitToBackgroundAudioIfEnabled();
                finish();
            }
        });

        ivPlayerPlaylistBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateDrawerWidthOneThird();
                markedPlaylistVideos.clear();
                btnDrawerPlayNext.setVisibility(View.GONE);
                tvDrawerPlaylistHeader.setText(playlistSourceName + " (" + activePlaylist.size() + ")");
                sideAdapter.notifyDataSetChanged();
                layoutPlaylistDrawerOverlay.setVisibility(View.VISIBLE);
                handler.removeCallbacks(hideControlsRunnable);
            }
        });

        findViewById(R.id.ivClosePlaylistDrawer).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                layoutPlaylistDrawerOverlay.setVisibility(View.GONE);
                scheduleAutoHide();
            }
        });

        layoutPlaylistDrawerOverlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                layoutPlaylistDrawerOverlay.setVisibility(View.GONE);
                scheduleAutoHide();
            }
        });

        btnDrawerPlayNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!markedPlaylistVideos.isEmpty()) {
                    addMarkedVideosToPlayNext(new ArrayList<>(markedPlaylistVideos));
                    markedPlaylistVideos.clear();
                    btnDrawerPlayNext.setVisibility(View.GONE);
                    tvDrawerPlaylistHeader.setText(playlistSourceName + " (" + activePlaylist.size() + ")");
                    sideAdapter.notifyDataSetChanged();
                }
            }
        });

        ivPlayerShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentVideoIndex >= 0 && currentVideoIndex < activePlaylist.size()) {
                    VideoItem cur = activePlaylist.get(currentVideoIndex);
                    Uri shareUri = cur.path != null && new File(cur.path).exists()
                            ? FileProvider.getUriForFile(VideoPlayerActivity.this, getPackageName() + ".fileprovider", new File(cur.path))
                            : cur.uri;
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("video/*");
                    intent.putExtra(Intent.EXTRA_STREAM, shareUri);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(intent, "Share Video"));
                }
            }
        });

        ivPlayerStar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentVideoIndex >= 0 && currentVideoIndex < activePlaylist.size()) {
                    VideoItem cur = activePlaylist.get(currentVideoIndex);
                    if (cur.path != null) {
                        if (starredPaths.contains(cur.path)) {
                            starredPaths.remove(cur.path);
                            Toast.makeText(VideoPlayerActivity.this, "Removed from Starred", Toast.LENGTH_SHORT).show();
                        } else {
                            starredPaths.add(cur.path);
                            Toast.makeText(VideoPlayerActivity.this, "Added to Starred ★", Toast.LENGTH_SHORT).show();
                        }
                        saveStarredSet();
                        updateTopStarIcon();
                    }
                }
            }
        });

        ivPlayerMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentVideoIndex < 0 || currentVideoIndex >= activePlaylist.size()) return;
                final VideoItem cur = activePlaylist.get(currentVideoIndex);

                PopupMenu popup = new PopupMenu(VideoPlayerActivity.this, v);
                popup.getMenu().add("Open with");
                popup.getMenu().add("Move to Safe folder");
                popup.getMenu().add("File info");
                popup.getMenu().add("Delete");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String choice = item.getTitle().toString();
                        if (choice.equals("Open with")) {
                            Uri u = cur.path != null && new File(cur.path).exists()
                                    ? FileProvider.getUriForFile(VideoPlayerActivity.this, getPackageName() + ".fileprovider", new File(cur.path))
                                    : cur.uri;
                            Intent intent = new Intent(Intent.ACTION_VIEW);
                            intent.setDataAndType(u, "video/*");
                            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(intent, "Open with"));
                        } else if (choice.equals("Move to Safe folder")) {
                            moveCurrentVideoToSafeFolder(cur);
                        } else if (choice.equals("File info")) {
                            showModernVideoInfoSheet(cur);
                        } else if (choice.equals("Delete")) {
                            showModernDeleteDialog(cur);
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        cardCenterPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlayPause();
                scheduleAutoHide();
            }
        });

        ivVideoNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveVideoPlaybackPosition();
                playNextVideo();
            }
        });

        ivVideoPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveVideoPlaybackPosition();
                playPrevVideo();
            }
        });

        ivRotateOrientation.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int orientation = getResources().getConfiguration().orientation;
                if (orientation == Configuration.ORIENTATION_PORTRAIT) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    ivRotateOrientation.setColorFilter(COLOR_ACTIVE_ICON, PorterDuff.Mode.SRC_IN);
                    showGestureBadge("Long Display (Landscape)");
                } else {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    ivRotateOrientation.setColorFilter(COLOR_DEFAULT_ICON, PorterDuff.Mode.SRC_IN);
                    showGestureBadge("Portrait Mode");
                }
                tvGestureIndicator.removeCallbacks(hideBadgeRunnable);
                tvGestureIndicator.postDelayed(hideBadgeRunnable, 900);
                scheduleAutoHide();
            }
        });

        ivFullscreenToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                screenSizeMode = (screenSizeMode + 1) % 4;
                applyCurrentScreenSizeMode(true);
                scheduleAutoHide();
            }
        });

        // হেডফোন (Audio) বাটন: ট্যাপ করলে অ্যাক্টিভ হবে, ভিডিও চলতে থাকবে এবং ব্যাক/স্ক্রিন অফ করলে ব্যাকগ্রাউন্ডে অডিও হয়ে চলবে
        findViewById(R.id.btnPlayAsAudio).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isBgAudioModeActive = !isBgAudioModeActive;
                VideoMusicService.isBackgroundAudioEnabled = isBgAudioModeActive;
                syncFeatureButtonColors();

                if (isBgAudioModeActive) {
                    showGestureBadge("Background Audio ON");
                } else {
                    showGestureBadge("Background Audio OFF");
                }
                tvGestureIndicator.removeCallbacks(hideBadgeRunnable);
                tvGestureIndicator.postDelayed(hideBadgeRunnable, 1100);
                scheduleAutoHide();
            }
        });

        findViewById(R.id.btnVideoSleepTimer).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showWheelSleepTimerDialog();
            }
        });

        findViewById(R.id.btnVideoSpeedControl).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showModernPlaybackSpeedDialog();
            }
        });

        findViewById(R.id.btnVideoPipMode).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                enterPictureInPictureSmallScreen();
            }
        });

        videoSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && mediaPlayer != null) {
                    mediaPlayer.seekTo(progress);
                    tvVideoCurTime.setText(formatTime(progress));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { handler.removeCallbacks(hideControlsRunnable); }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { scheduleAutoHide(); }
        });

        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (isControlsVisible) {
                    layoutPlayerControls.setVisibility(View.GONE);
                    isControlsVisible = false;
                } else {
                    layoutPlayerControls.setVisibility(View.VISIBLE);
                    isControlsVisible = true;
                    scheduleAutoHide();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (mediaPlayer == null) return true;
                int screenW = rootVideoPlayer.getWidth();
                int curPos = mediaPlayer.getCurrentPosition();
                int dur = mediaPlayer.getDuration();

                if (e.getX() < screenW / 2f) {
                    mediaPlayer.seekTo(Math.max(0, curPos - 10000));
                    showGestureBadge("« -10s");
                } else {
                    mediaPlayer.seekTo(Math.min(dur, curPos + 10000));
                    showGestureBadge("+10s »");
                }
                return true;
            }
        });

        rootVideoPlayer.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startVolume, startSeekPos;
            float startBrightness;
            int maxVolume = audioManager != null ? audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : 15;
            int gestureMode = 0;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                gestureDetector.onTouchEvent(event);

                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        gestureMode = 0;
                        if (audioManager != null) startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                        if (mediaPlayer != null) startSeekPos = mediaPlayer.getCurrentPosition();
                        startBrightness = getWindow().getAttributes().screenBrightness;
                        if (startBrightness < 0) startBrightness = 0.5f;
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float deltaX = event.getX() - downX;
                        float deltaY = downY - event.getY();

                        if (gestureMode == 0) {
                            if (Math.abs(deltaX) > 35 && Math.abs(deltaX) > Math.abs(deltaY)) {
                                gestureMode = 4;
                            } else if (Math.abs(deltaY) > 25 && Math.abs(deltaY) > Math.abs(deltaX)) {
                                gestureMode = (downX < v.getWidth() / 2f) ? 1 : 2;
                            }
                        }

                        if (gestureMode == 4 && mediaPlayer != null) {
                            int dur = mediaPlayer.getDuration();
                            int seekDelta = (int) ((deltaX / v.getWidth()) * 90000);
                            int targetPos = Math.max(0, Math.min(dur, startSeekPos + seekDelta));
                            mediaPlayer.seekTo(targetPos);
                            videoSeekBar.setProgress(targetPos);
                            tvVideoCurTime.setText(formatTime(targetPos));
                            showGestureBadge(formatTime(targetPos) + " / " + formatTime(dur));
                        } else if (gestureMode == 1) {
                            float change = (deltaY / (v.getHeight() * 0.75f));
                            float newBright = Math.min(1.0f, Math.max(0.05f, startBrightness + change));
                            WindowManager.LayoutParams lp = getWindow().getAttributes();
                            lp.screenBrightness = newBright;
                            getWindow().setAttributes(lp);
                            showGestureBadge("Brightness: " + (int) (newBright * 100) + "%");
                        } else if (gestureMode == 2 && audioManager != null) {
                            float change = (deltaY / (v.getHeight() * 0.75f));
                            int newVol = Math.min(maxVolume, Math.max(0, startVolume + Math.round(change * maxVolume)));
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0);
                            int percent = (int) ((newVol / (float) maxVolume) * 100);
                            showGestureBadge("Volume: " + percent + "%");
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        gestureMode = 0;
                        tvGestureIndicator.postDelayed(hideBadgeRunnable, 450);
                        return true;
                }
                return false;
            }
        });
    }

    private void handleExitToBackgroundAudioIfEnabled() {
        saveVideoPlaybackPosition();
        if (!isBgAudioModeActive) return;
        if (currentVideoIndex < 0 || currentVideoIndex >= activePlaylist.size()) return;

        final int resumePos = mediaPlayer != null ? mediaPlayer.getCurrentPosition() : 0;
        final int targetIdx = currentVideoIndex;
        final List<VideoItem> copyList = new ArrayList<>(activePlaylist);
        final float speed = currentSpeed;

        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            try { mediaPlayer.pause(); } catch (Exception ignored) {}
        }

        Intent srvIntent = new Intent(this, VideoMusicService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(srvIntent);
        } else {
            startService(srvIntent);
        }

        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                if (VideoMusicService.instance != null) {
                    VideoMusicService.instance.startVideoAudio(copyList, targetIdx, resumePos, speed);
                }
            }
        }, 200);
    }

    private void applyCurrentScreenSizeMode(boolean showBadge) {
        if (mediaPlayer == null) return;
        int videoWidth = mediaPlayer.getVideoWidth();
        int videoHeight = mediaPlayer.getVideoHeight();
        int screenW = rootVideoPlayer.getWidth();
        int screenH = rootVideoPlayer.getHeight();
        if (videoWidth <= 0 || videoHeight <= 0 || screenW <= 0 || screenH <= 0) return;

        float videoProportion = (float) videoWidth / (float) videoHeight;
        float screenProportion = (float) screenW / (float) screenH;

        int baseW, baseH;
        if (videoProportion > screenProportion) {
            baseW = screenW;
            baseH = (int) ((float) screenW / videoProportion);
        } else {
            baseW = (int) (videoProportion * (float) screenH);
            baseH = screenH;
        }

        ViewGroup.LayoutParams lp = textureView.getLayoutParams();
        String label = "";

        if (screenSizeMode == 0) {
            if (videoProportion > screenProportion) {
                lp.height = screenH;
                lp.width = (int) (videoProportion * (float) screenH);
            } else {
                lp.width = screenW;
                lp.height = (int) ((float) screenW / videoProportion);
            }
            ivFullscreenToggle.setImageResource(R.drawable.ic_fullscreen_modern);
            label = "Full Screen (Fill)";
        } else if (screenSizeMode == 1) {
            lp.width = baseW;
            lp.height = baseH;
            ivFullscreenToggle.setImageResource(R.drawable.ic_fit_screen);
            label = "Fit Screen (100%)";
        } else if (screenSizeMode == 2) {
            lp.width = (int) (baseW * 0.80f);
            lp.height = (int) (baseH * 0.80f);
            ivFullscreenToggle.setImageResource(R.drawable.ic_medium_screen);
            label = "Medium Screen (80%)";
        } else {
            lp.width = (int) (baseW * 0.60f);
            lp.height = (int) (baseH * 0.60f);
            ivFullscreenToggle.setImageResource(R.drawable.ic_compact_screen);
            label = "Compact Screen (60%)";
        }

        textureView.setLayoutParams(lp);
        if (showBadge) {
            showGestureBadge(label);
            tvGestureIndicator.removeCallbacks(hideBadgeRunnable);
            tvGestureIndicator.postDelayed(hideBadgeRunnable, 900);
        }
    }

    private void showWheelSleepTimerDialog() {
        final Dialog timerDialog = new Dialog(this);
        timerDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (timerDialog.getWindow() != null) {
            timerDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.parseColor("#181C2E"));
        card.setRadius(48f);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(56, 48, 56, 48);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Video Sleep Timer");
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.WHITE);
        layout.addView(tvTitle);

        if (remainingSleepMillis > 0) {
            activeSleepCountdownTv = new TextView(this);
            activeSleepCountdownTv.setText(formatHMS(remainingSleepMillis));
            activeSleepCountdownTv.setTextSize(34);
            activeSleepCountdownTv.setTypeface(null, Typeface.BOLD);
            activeSleepCountdownTv.setTextColor(COLOR_ACTIVE_ICON);
            activeSleepCountdownTv.setPadding(0, 24, 0, 24);
            layout.addView(activeSleepCountdownTv);

            MaterialButton btnCancel = new MaterialButton(this);
            btnCancel.setText("Cancel Timer");
            btnCancel.setBackgroundColor(Color.parseColor("#D93025"));
            btnCancel.setTextColor(Color.WHITE);
            btnCancel.setCornerRadius(36);
            btnCancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (videoSleepTimer != null) videoSleepTimer.cancel();
                    remainingSleepMillis = 0;
                    activeSleepCountdownTv = null;
                    tvSleepBtnLabel.setText("Sleep");
                    syncFeatureButtonColors();
                    timerDialog.dismiss();
                }
            });
            layout.addView(btnCancel);
        } else {
            TextView tvSub = new TextView(this);
            tvSub.setText("Select Hours, Minutes & Seconds");
            tvSub.setTextSize(12);
            tvSub.setTextColor(Color.parseColor("#B0B7C3"));
            tvSub.setPadding(0, 6, 0, 16);
            layout.addView(tvSub);

            LinearLayout pickerRow = new LinearLayout(this);
            pickerRow.setOrientation(LinearLayout.HORIZONTAL);
            pickerRow.setGravity(Gravity.CENTER);
            pickerRow.setPadding(0, 12, 0, 24);

            final NumberPicker npHour = createWhiteWheelPicker(0, 23, 0);
            final NumberPicker npMin = createWhiteWheelPicker(0, 59, 15);
            final NumberPicker npSec = createWhiteWheelPicker(0, 59, 0);

            pickerRow.addView(wrapDarkPicker(npHour, "Hours"));
            pickerRow.addView(wrapDarkPicker(npMin, "Minutes"));
            pickerRow.addView(wrapDarkPicker(npSec, "Seconds"));
            layout.addView(pickerRow);

            MaterialButton btnStart = new MaterialButton(this);
            btnStart.setText("Start Timer");
            btnStart.setBackgroundColor(Color.parseColor("#0B57D0"));
            btnStart.setTextColor(Color.WHITE);
            btnStart.setCornerRadius(36);
            btnStart.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    long totalMs = ((npHour.getValue() * 3600L) + (npMin.getValue() * 60L) + npSec.getValue()) * 1000L;
                    if (totalMs <= 0) return;
                    if (videoSleepTimer != null) videoSleepTimer.cancel();
                    remainingSleepMillis = totalMs;
                    syncFeatureButtonColors();

                    videoSleepTimer = new CountDownTimer(totalMs, 1000) {
                        @Override
                        public void onTick(long millisUntilFinished) {
                            remainingSleepMillis = millisUntilFinished;
                            tvSleepBtnLabel.setText(formatTime(millisUntilFinished));
                            syncFeatureButtonColors();
                            if (activeSleepCountdownTv != null) {
                                activeSleepCountdownTv.setText(formatHMS(millisUntilFinished));
                            }
                        }

                        @Override
                        public void onFinish() {
                            remainingSleepMillis = 0;
                            tvSleepBtnLabel.setText("Sleep");
                            syncFeatureButtonColors();
                            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                                togglePlayPause();
                            }
                            if (VideoMusicService.instance != null) {
                                VideoMusicService.instance.stopAudioAndService();
                            }
                            Toast.makeText(VideoPlayerActivity.this, "Sleep timer finished", Toast.LENGTH_SHORT).show();
                        }
                    }.start();

                    timerDialog.dismiss();
                    Toast.makeText(VideoPlayerActivity.this, "Sleep timer started", Toast.LENGTH_SHORT).show();
                }
            });
            layout.addView(btnStart);
        }

        card.addView(layout);
        timerDialog.setContentView(card);
        timerDialog.show();
    }

    private NumberPicker createWhiteWheelPicker(int min, int max, int def) {
        NumberPicker np = new NumberPicker(this);
        np.setMinValue(min);
        np.setMaxValue(max);
        np.setValue(def);
        np.setFormatter(new NumberPicker.Formatter() {
            @Override public String format(int value) { return String.format(Locale.US, "%02d", value); }
        });
        setNumberPickerTextColor(np, Color.WHITE);
        return np;
    }

    private LinearLayout wrapDarkPicker(NumberPicker picker, String label) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(16, 0, 16, 0);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12);
        tv.setTextColor(COLOR_ACTIVE_ICON);
        tv.setPadding(0, 0, 0, 8);

        col.addView(tv);
        col.addView(picker);
        return col;
    }

    private void setNumberPickerTextColor(NumberPicker numberPicker, int color) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            numberPicker.setTextColor(color);
        }
        try {
            Field selectorWheelPaintField = NumberPicker.class.getDeclaredField("mSelectorWheelPaint");
            selectorWheelPaintField.setAccessible(true);
            ((Paint) selectorWheelPaintField.get(numberPicker)).setColor(color);
        } catch (Exception ignored) {}

        for (int i = 0; i < numberPicker.getChildCount(); i++) {
            View child = numberPicker.getChildAt(i);
            if (child instanceof EditText) {
                ((EditText) child).setTextColor(color);
            }
        }
        numberPicker.invalidate();
    }

    private String formatHMS(long millis) {
        long s = millis / 1000;
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60);
    }

    private void showModernVideoInfoSheet(final VideoItem video) {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(44, 24, 44, 44);
        root.setBackgroundColor(Color.parseColor("#181C2E"));

        View handle = new View(this);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(96, 10);
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.setMargins(0, 0, 0, 28);
        handle.setLayoutParams(handleLp);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor("#475467"));
        pillBg.setCornerRadius(5f);
        handle.setBackground(pillBg);
        root.addView(handle);

        MaterialCardView headerCard = new MaterialCardView(this);
        headerCard.setCardBackgroundColor(Color.parseColor("#232942"));
        headerCard.setRadius(32f);
        headerCard.setCardElevation(0f);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(24, 24, 24, 24);

        MaterialCardView thumbCard = new MaterialCardView(this);
        thumbCard.setLayoutParams(new LinearLayout.LayoutParams(150, 105));
        thumbCard.setRadius(20f);
        thumbCard.setCardBackgroundColor(Color.BLACK);
        ImageView ivThumb = new ImageView(this);
        ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (video.path != null) {
            Bitmap bmp = ThumbnailUtils.createVideoThumbnail(video.path, MediaStore.Video.Thumbnails.MINI_KIND);
            if (bmp != null) ivThumb.setImageBitmap(bmp);
            else ivThumb.setImageResource(R.drawable.ic_video);
        }
        thumbCard.addView(ivThumb);

        LinearLayout titleCol = new LinearLayout(this);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMargins(24, 0, 0, 0);
        titleCol.setLayoutParams(colLp);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvName = new TextView(this);
        tvName.setText(video.title);
        tvName.setTextSize(15);
        tvName.setTypeface(null, Typeface.BOLD);
        tvName.setTextColor(Color.WHITE);
        tvName.setMaxLines(2);

        TextView tvBadge = new TextView(this);
        tvBadge.setText("Source: " + playlistSourceName);
        tvBadge.setTextSize(12);
        tvBadge.setTextColor(COLOR_ACTIVE_ICON);
        tvBadge.setPadding(0, 6, 0, 0);

        titleCol.addView(tvName);
        titleCol.addView(tvBadge);

        headerRow.addView(thumbCard);
        headerRow.addView(titleCol);
        headerCard.addView(headerRow);
        root.addView(headerCard);

        File f = video.path != null ? new File(video.path) : null;
        String sizeStr = (f != null && f.exists()) ? formatFileSize(f.length()) : "Unknown";
        String dateStr = (f != null && f.exists()) ? DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(f.lastModified())).toString() : "Unknown";
        String resStr = (mediaPlayer != null && mediaPlayer.getVideoWidth() > 0)
                ? (mediaPlayer.getVideoWidth() + " × " + mediaPlayer.getVideoHeight() + " px")
                : "HD Video";
        String durStr = (mediaPlayer != null && mediaPlayer.getDuration() > 0)
                ? formatTime(mediaPlayer.getDuration())
                : formatTime(video.durationMs);

        MaterialCardView detailsCard = new MaterialCardView(this);
        LinearLayout.LayoutParams detLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detLp.setMargins(0, 24, 0, 28);
        detailsCard.setLayoutParams(detLp);
        detailsCard.setCardBackgroundColor(Color.parseColor("#232942"));
        detailsCard.setRadius(32f);
        detailsCard.setCardElevation(0f);

        LinearLayout detCol = new LinearLayout(this);
        detCol.setOrientation(LinearLayout.VERTICAL);
        detCol.setPadding(32, 24, 32, 24);

        detCol.addView(createInfoRow("File Size", sizeStr));
        detCol.addView(createInfoRow("Resolution", resStr));
        detCol.addView(createInfoRow("Duration", durStr));
        detCol.addView(createInfoRow("Modified", dateStr));
        detCol.addView(createInfoRow("Storage Path", video.path != null ? video.path : "Internal Media"));

        detailsCard.addView(detCol);
        root.addView(detailsCard);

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

    private LinearLayout createInfoRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 10, 0, 10);

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(11);
        tvLabel.setTextColor(Color.parseColor("#98A2B3"));

        TextView tvVal = new TextView(this);
        tvVal.setText(value);
        tvVal.setTextSize(13);
        tvVal.setTextColor(Color.WHITE);
        tvVal.setPadding(0, 2, 0, 0);

        row.addView(tvLabel);
        row.addView(tvVal);
        return row;
    }

    private void showModernDeleteDialog(final VideoItem video) {
        final Dialog delDialog = new Dialog(this);
        delDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (delDialog.getWindow() != null) {
            delDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.parseColor("#181C2E"));
        card.setRadius(48f);
        card.setCardElevation(16f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(52, 44, 52, 44);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setMinimumWidth(840);

        MaterialCardView iconBadge = new MaterialCardView(this);
        iconBadge.setLayoutParams(new LinearLayout.LayoutParams(116, 116));
        iconBadge.setCardBackgroundColor(Color.parseColor("#3B1820"));
        iconBadge.setRadius(58f);
        iconBadge.setCardElevation(0f);

        ImageView ivTrash = new ImageView(this);
        ivTrash.setImageResource(R.drawable.ic_delete_modern);
        ivTrash.setColorFilter(Color.parseColor("#F28B82"), PorterDuff.Mode.SRC_IN);
        ivTrash.setPadding(30, 30, 30, 30);
        iconBadge.addView(ivTrash);
        root.addView(iconBadge);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Delete Permanently?");
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setPadding(0, 24, 0, 12);
        root.addView(tvTitle);

        File f = video.path != null ? new File(video.path) : null;
        String sizeInfo = (f != null && f.exists()) ? " (" + formatFileSize(f.length()) + ")" : "";

        TextView tvMsg = new TextView(this);
        tvMsg.setText(video.title + sizeInfo + "\n\nThis video will be permanently erased from your phone memory and cannot be recovered.");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(Color.parseColor("#D0D5DD"));
        tvMsg.setGravity(Gravity.CENTER);
        tvMsg.setPadding(0, 0, 0, 36);
        root.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton btnCancel = new MaterialButton(this);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, 112, 1f));
        btnCancel.setText("Cancel");
        btnCancel.setBackgroundColor(Color.parseColor("#2A304A"));
        btnCancel.setTextColor(Color.WHITE);
        btnCancel.setCornerRadius(36);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { delDialog.dismiss(); }
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(24, 1));

        MaterialButton btnDelete = new MaterialButton(this);
        btnDelete.setLayoutParams(new LinearLayout.LayoutParams(0, 112, 1f));
        btnDelete.setText("Delete");
        btnDelete.setBackgroundColor(Color.parseColor("#D93025"));
        btnDelete.setTextColor(Color.WHITE);
        btnDelete.setCornerRadius(36);
        btnDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                delDialog.dismiss();
                executePermanentVideoDelete(video, false);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnDelete);
        root.addView(btnRow);

        card.addView(root);
        delDialog.setContentView(card);
        delDialog.show();
    }

    private void executePermanentVideoDelete(VideoItem video, boolean isFromSafeVaultMove) {
        pendingDeleteTarget = video;
        int reqCode = isFromSafeVaultMove ? REQ_SAFE_DELETE_VIDEO : REQ_PERM_DELETE_VIDEO;

        boolean directDeleted = false;
        if (video.path != null) {
            File f = new File(video.path);
            if (f.exists()) {
                directDeleted = f.delete();
            }
        }

        Uri mediaStoreUri = getMediaStoreVideoUri(video);

        if (directDeleted) {
            if (mediaStoreUri != null) {
                try { getContentResolver().delete(mediaStoreUri, null, null); } catch (Exception ignored) {}
            }
            if (video.path != null) {
                MediaScannerConnection.scanFile(this, new String[]{video.path}, null, null);
            }
            onPermanentDeleteCompleted(video, isFromSafeVaultMove);
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mediaStoreUri != null) {
            try {
                List<Uri> uris = new ArrayList<>();
                uris.add(mediaStoreUri);
                PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                startIntentSenderForResult(pi.getIntentSender(), reqCode, null, 0, 0, 0);
                return;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        if (mediaStoreUri != null) {
            try {
                int rows = getContentResolver().delete(mediaStoreUri, null, null);
                if (rows > 0) {
                    onPermanentDeleteCompleted(video, isFromSafeVaultMove);
                    return;
                }
            } catch (Exception ignored) {}
        }

        Toast.makeText(this, "Could not delete file.", Toast.LENGTH_SHORT).show();
    }

    private Uri getMediaStoreVideoUri(VideoItem video) {
        if (video.uri != null && "content".equals(video.uri.getScheme())) {
            return video.uri;
        }
        if (video.path == null) return null;
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {MediaStore.Video.Media._ID};
        String sel = MediaStore.Video.Media.DATA + "=?";
        try (Cursor c = getContentResolver().query(collection, proj, sel, new String[]{video.path}, null)) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(c.getColumnIndexOrThrow(MediaStore.Video.Media._ID));
                return ContentUris.withAppendedId(collection, id);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void onPermanentDeleteCompleted(VideoItem video, boolean isFromSafeVaultMove) {
        if (video == null) return;
        if (video.path != null) {
            starredPaths.remove(video.path);
            saveStarredSet();
        }
        activePlaylist.remove(video);
        if (sideAdapter != null) sideAdapter.notifyDataSetChanged();

        if (!isFromSafeVaultMove) {
            Toast.makeText(this, "Permanently deleted from phone memory!", Toast.LENGTH_SHORT).show();
        }

        if (activePlaylist.isEmpty()) {
            finish();
        } else {
            if (currentVideoIndex >= activePlaylist.size()) currentVideoIndex = 0;
            playVideoAt(currentVideoIndex);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == Activity.RESULT_OK && pendingDeleteTarget != null) {
            if (requestCode == REQ_PERM_DELETE_VIDEO) {
                onPermanentDeleteCompleted(pendingDeleteTarget, false);
                pendingDeleteTarget = null;
            } else if (requestCode == REQ_SAFE_DELETE_VIDEO) {
                onPermanentDeleteCompleted(pendingDeleteTarget, true);
                pendingDeleteTarget = null;
            }
        }
    }

    private void moveCurrentVideoToSafeFolder(final VideoItem video) {
        if (video.path == null) return;
        final File src = new File(video.path);
        if (!src.exists()) return;

        final Dialog progDialog = new Dialog(this);
        progDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        progDialog.setCancelable(false);
        if (progDialog.getWindow() != null) {
            progDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.parseColor("#181C2E"));
        card.setRadius(44f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 44);
        box.setMinimumWidth(820);

        TextView tvHeader = new TextView(this);
        tvHeader.setText("Moving to Safe folder...");
        tvHeader.setTextSize(17);
        tvHeader.setTypeface(null, Typeface.BOLD);
        tvHeader.setTextColor(Color.WHITE);
        box.addView(tvHeader);

        final TextView tvSub = new TextView(this);
        tvSub.setText("Securing " + video.title + " • 0%");
        tvSub.setTextSize(12);
        tvSub.setTextColor(Color.parseColor("#B0B7C3"));
        tvSub.setPadding(0, 12, 0, 24);
        box.addView(tvSub);

        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        box.addView(pb);

        card.addView(box);
        progDialog.setContentView(card);
        progDialog.show();

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final long totalSz = src.length();
                    File dest = new File(safeDir, System.currentTimeMillis() + "_" + src.getName());
                    InputStream in = new FileInputStream(src);
                    OutputStream out = new FileOutputStream(dest);
                    byte[] buf = new byte[8192];
                    int len;
                    long moved = 0;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                        moved += len;
                        final int pct = totalSz > 0 ? (int) ((moved * 100) / totalSz) : 100;
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                pb.setProgress(pct);
                                tvSub.setText("Securing video • " + pct + "%");
                            }
                        });
                    }
                    in.close();
                    out.close();

                    SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                    Set<String> vaultEntries = new HashSet<>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                    vaultEntries.add(dest.getAbsolutePath() + "|" + video.title + "|Video|0|" + totalSz);
                    vaultPrefs.edit().putStringSet("vault_items", vaultEntries).apply();

                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            progDialog.dismiss();
                            Toast.makeText(VideoPlayerActivity.this, "Video secured in Safe folder!", Toast.LENGTH_SHORT).show();
                            executePermanentVideoDelete(video, true);
                        }
                    });
                } catch (Exception e) {
                    handler.post(new Runnable() {
                        @Override public void run() { progDialog.dismiss(); }
                    });
                }
            }
        });
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    private void enterPictureInPictureSmallScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                isEnteringPip = true;
                syncFeatureButtonColors();
                layoutPlayerControls.setVisibility(View.GONE);
                layoutPlaylistDrawerOverlay.setVisibility(View.GONE);
                screenSizeMode = 1;
                applyCurrentScreenSizeMode(false);

                PictureInPictureParams params = buildPipParams();
                boolean entered = enterPictureInPictureMode(params);
                if (!entered) {
                    isEnteringPip = false;
                    syncFeatureButtonColors();
                    layoutPlayerControls.setVisibility(View.VISIBLE);
                }
            } catch (Exception e) {
                isEnteringPip = false;
                syncFeatureButtonColors();
                layoutPlayerControls.setVisibility(View.VISIBLE);
                Toast.makeText(this, "Mini Screen not supported", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Requires Android 8.0 or higher", Toast.LENGTH_SHORT).show();
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private PictureInPictureParams buildPipParams() {
        Rational aspectRatio = new Rational(16, 9);
        if (mediaPlayer != null && mediaPlayer.getVideoWidth() > 0 && mediaPlayer.getVideoHeight() > 0) {
            float ratio = (float) mediaPlayer.getVideoWidth() / (float) mediaPlayer.getVideoHeight();
            if (ratio >= 0.45f && ratio <= 2.35f) {
                aspectRatio = new Rational(mediaPlayer.getVideoWidth(), mediaPlayer.getVideoHeight());
            }
        }

        List<RemoteAction> actions = new ArrayList<>();

        PendingIntent prevPi = PendingIntent.getBroadcast(
                this, CONTROL_PREV,
                new Intent(ACTION_PIP_CONTROL).setPackage(getPackageName()).putExtra(EXTRA_CONTROL_TYPE, CONTROL_PREV),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        actions.add(new RemoteAction(
                Icon.createWithResource(this, R.drawable.ic_prev_modern),
                "Previous", "Previous Video", prevPi
        ));

        boolean isPlaying = (mediaPlayer != null && mediaPlayer.isPlaying());
        PendingIntent playPausePi = PendingIntent.getBroadcast(
                this, CONTROL_PLAY_PAUSE,
                new Intent(ACTION_PIP_CONTROL).setPackage(getPackageName()).putExtra(EXTRA_CONTROL_TYPE, CONTROL_PLAY_PAUSE),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        actions.add(new RemoteAction(
                Icon.createWithResource(this, isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern),
                isPlaying ? "Pause" : "Play", "Play or Pause", playPausePi
        ));

        PendingIntent nextPi = PendingIntent.getBroadcast(
                this, CONTROL_NEXT,
                new Intent(ACTION_PIP_CONTROL).setPackage(getPackageName()).putExtra(EXTRA_CONTROL_TYPE, CONTROL_NEXT),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        actions.add(new RemoteAction(
                Icon.createWithResource(this, R.drawable.ic_next_modern),
                "Next", "Next Video", nextPi
        ));

        return new PictureInPictureParams.Builder()
                .setAspectRatio(aspectRatio)
                .setActions(actions)
                .build();
    }

    private void updatePipActionsIfActive() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode()) {
            try {
                setPictureInPictureParams(buildPipParams());
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        isInPipMode = isInPictureInPictureMode;
        isEnteringPip = false;
        syncFeatureButtonColors();

        if (isInPictureInPictureMode) {
            layoutPlayerControls.setVisibility(View.GONE);
            layoutPlaylistDrawerOverlay.setVisibility(View.GONE);
            if (mediaPlayer != null && !mediaPlayer.isPlaying()) {
                stopBackgroundAudioServices();
                mediaPlayer.start();
            }
            updatePipActionsIfActive();
        } else {
            enableEdgeToEdgeFullscreen();
            layoutPlayerControls.setVisibility(View.VISIBLE);
            isControlsVisible = true;
            scheduleAutoHide();
        }
    }

    private void showModernPlaybackSpeedDialog() {
        final Dialog speedDialog = new Dialog(this);
        speedDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (speedDialog.getWindow() != null) {
            speedDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.parseColor("#181C2E"));
        card.setRadius(48f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(56, 48, 56, 48);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setMinimumWidth(820);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Playback Speed");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.WHITE);
        root.addView(tvTitle);

        final TextView tvSpeedVal = new TextView(this);
        tvSpeedVal.setText(String.format(Locale.US, "%.2fx", currentSpeed));
        tvSpeedVal.setTextSize(36);
        tvSpeedVal.setTypeface(null, Typeface.BOLD);
        tvSpeedVal.setTextColor(COLOR_ACTIVE_ICON);
        tvSpeedVal.setPadding(0, 20, 0, 20);
        root.addView(tvSpeedVal);

        final SeekBar speedSeek = new SeekBar(this);
        speedSeek.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        speedSeek.setMax(55);
        speedSeek.setProgress(Math.round((currentSpeed - 0.25f) / 0.05f));
        speedSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float sp = 0.25f + (progress * 0.05f);
                applyVideoSpeed(sp);
                tvSpeedVal.setText(String.format(Locale.US, "%.2fx", sp));
                tvSpeedBtnLabel.setText(String.format(Locale.US, "%.2fx", sp));
                syncFeatureButtonColors();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        root.addView(speedSeek);

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setGravity(Gravity.CENTER);
        presetRow.setPadding(0, 28, 0, 28);

        float[] presets = {0.5f, 1.0f, 1.25f, 1.5f, 2.0f};
        for (final float preset : presets) {
            TextView chip = new TextView(this);
            chip.setText(preset + "x");
            chip.setTextSize(13);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setTextColor(COLOR_ACTIVE_ICON);
            chip.setPadding(22, 12, 22, 12);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#2A304A"));
            bg.setCornerRadius(32f);
            chip.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(8, 0, 8, 0);
            chip.setLayoutParams(lp);

            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    speedSeek.setProgress(Math.round((preset - 0.25f) / 0.05f));
                }
            });
            presetRow.addView(chip);
        }
        root.addView(presetRow);

        MaterialButton btnDone = new MaterialButton(this);
        btnDone.setText("Done");
        btnDone.setBackgroundColor(Color.parseColor("#0B57D0"));
        btnDone.setTextColor(Color.WHITE);
        btnDone.setCornerRadius(36);
        btnDone.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { speedDialog.dismiss(); }
        });
        root.addView(btnDone);

        card.addView(root);
        speedDialog.setContentView(card);
        speedDialog.show();
    }

    private void addMarkedVideosToPlayNext(List<VideoItem> selectedOnes) {
        if (currentVideoIndex < 0 || currentVideoIndex >= activePlaylist.size()) return;
        VideoItem currentlyPlaying = activePlaylist.get(currentVideoIndex);
        selectedOnes.remove(currentlyPlaying);
        if (selectedOnes.isEmpty()) return;

        activePlaylist.removeAll(selectedOnes);
        int updatedCurrent = activePlaylist.indexOf(currentlyPlaying);
        int insertPos = Math.min(updatedCurrent + 1, activePlaylist.size());
        activePlaylist.addAll(insertPos, selectedOnes);
        currentVideoIndex = updatedCurrent;

        Toast.makeText(this, selectedOnes.size() + " video(s) added to Play Next", Toast.LENGTH_SHORT).show();
    }

    private void applyVideoSpeed(float speed) {
        currentSpeed = speed;
        if (mediaPlayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                PlaybackParams params = mediaPlayer.getPlaybackParams();
                params.setSpeed(currentSpeed);
                mediaPlayer.setPlaybackParams(params);
            } catch (Exception ignored) {}
        }
    }

    private void updateTopStarIcon() {
        if (currentVideoIndex >= 0 && currentVideoIndex < activePlaylist.size()) {
            VideoItem cur = activePlaylist.get(currentVideoIndex);
            if (cur.path != null && starredPaths.contains(cur.path)) {
                ivPlayerStar.setImageResource(R.drawable.ic_star_filled);
                ivPlayerStar.clearColorFilter();
            } else {
                ivPlayerStar.setImageResource(R.drawable.ic_star);
                ivPlayerStar.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
            }
        }
    }

    private void showGestureBadge(String text) {
        tvGestureIndicator.setText(text);
        tvGestureIndicator.setVisibility(View.VISIBLE);
    }

    private void playVideoAt(int index) {
        if (activePlaylist == null || activePlaylist.isEmpty()) {
            Toast.makeText(this, "No videos in playlist", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (index < 0) index = activePlaylist.size() - 1;
        if (index >= activePlaylist.size()) index = 0;

        stopBackgroundAudioServices();

        currentVideoIndex = index;
        final VideoItem video = activePlaylist.get(currentVideoIndex);

        tvVideoTitle.setText(video.title);
        updateTopStarIcon();
        if (sideAdapter != null) sideAdapter.notifyDataSetChanged();

        try {
            if (mediaPlayer != null) {
                mediaPlayer.stop();
                mediaPlayer.release();
            }
            mediaPlayer = new MediaPlayer();
            if (video.path != null && new File(video.path).exists()) {
                mediaPlayer.setDataSource(video.path);
            } else if (video.uri != null) {
                mediaPlayer.setDataSource(this, video.uri);
            }

            if (isSurfaceReady && videoSurface != null) {
                mediaPlayer.setSurface(videoSurface);
            }

            mediaPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    applyCurrentScreenSizeMode(false);
                    videoSeekBar.setMax(mp.getDuration());
                    tvVideoTotTime.setText(formatTime(mp.getDuration()));

                    int savedPos = getSavedVideoPosition(video);
                    if (savedPos > 0 && savedPos < mp.getDuration() - 1000) {
                        mp.seekTo(savedPos);
                        videoSeekBar.setProgress(savedPos);
                        tvVideoCurTime.setText(formatTime(savedPos));
                    }

                    applyVideoSpeed(currentSpeed);
                    mp.start();
                    ivVideoPlayPause.setImageResource(R.drawable.ic_pause_modern);
                    updatePipActionsIfActive();
                    startSeekUpdater();
                    scheduleAutoHide();
                }
            });

            mediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    saveVideoPlaybackPosition();
                    playNextVideo();
                }
            });

            mediaPlayer.prepareAsync();

        } catch (Exception e) {
            Toast.makeText(this, "Unable to play this video", Toast.LENGTH_SHORT).show();
        }
    }

    private void togglePlayPause() {
        if (mediaPlayer == null) return;
        if (mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            saveVideoPlaybackPosition();
            ivVideoPlayPause.setImageResource(R.drawable.ic_play_modern);
        } else {
            stopBackgroundAudioServices();
            mediaPlayer.start();
            ivVideoPlayPause.setImageResource(R.drawable.ic_pause_modern);
            startSeekUpdater();
        }
        updatePipActionsIfActive();
    }

    private void playNextVideo() {
        playVideoAt(currentVideoIndex + 1);
    }

    private void playPrevVideo() {
        playVideoAt(currentVideoIndex - 1);
    }

    public float getActiveSpeed() {
        return currentSpeed;
    }

    public void performVideoCommand(String cmd, Intent extra) {
        if ("pause".equals(cmd)) {
            if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                mediaPlayer.pause();
                saveVideoPlaybackPosition();
                ivVideoPlayPause.setImageResource(R.drawable.ic_play_modern);
                updatePipActionsIfActive();
            }
        } else if ("resume".equals(cmd)) {
            if (mediaPlayer != null && !mediaPlayer.isPlaying()) {
                stopBackgroundAudioServices();
                mediaPlayer.start();
                ivVideoPlayPause.setImageResource(R.drawable.ic_pause_modern);
                startSeekUpdater();
                updatePipActionsIfActive();
            }
        } else if ("toggle".equals(cmd)) {
            togglePlayPause();
        } else if ("next".equals(cmd)) {
            saveVideoPlaybackPosition();
            playNextVideo();
        } else if ("prev".equals(cmd)) {
            saveVideoPlaybackPosition();
            playPrevVideo();
        } else if ("seek".equals(cmd) && mediaPlayer != null && extra != null) {
            int absSec = extra.getIntExtra("seek_abs_sec", -1);
            int deltaSec = extra.getIntExtra("seek_sec", 0);
            int dur = mediaPlayer.getDuration();
            int cur = mediaPlayer.getCurrentPosition();
            int target = absSec >= 0 ? (absSec * 1000) : (cur + (deltaSec * 1000));
            target = Math.max(0, dur > 0 ? Math.min(dur, target) : target);
            mediaPlayer.seekTo(target);
            videoSeekBar.setProgress(target);
            tvVideoCurTime.setText(formatTime(target));
        } else if ("speed".equals(cmd) && extra != null) {
            float spd = extra.getFloatExtra("speed", 1.0f);
            applyVideoSpeed(spd);
            syncFeatureButtonColors();
            showGestureBadge("Speed " + spd + "x");
        } else if ("sleep_timer".equals(cmd) && extra != null) {
            int mins = extra.getIntExtra("minutes", 0);
            if (videoSleepTimer != null) videoSleepTimer.cancel();
            if (mins <= 0) {
                remainingSleepMillis = 0;
                tvSleepBtnLabel.setText("Sleep");
                syncFeatureButtonColors();
            } else {
                long totalMs = mins * 60000L;
                remainingSleepMillis = totalMs;
                syncFeatureButtonColors();
                videoSleepTimer = new CountDownTimer(totalMs, 1000) {
                    @Override
                    public void onTick(long millisUntilFinished) {
                        remainingSleepMillis = millisUntilFinished;
                        tvSleepBtnLabel.setText(formatTime(millisUntilFinished));
                        syncFeatureButtonColors();
                    }
                    @Override
                    public void onFinish() {
                        remainingSleepMillis = 0;
                        tvSleepBtnLabel.setText("Sleep");
                        syncFeatureButtonColors();
                        if (mediaPlayer != null && mediaPlayer.isPlaying()) togglePlayPause();
                    }
                }.start();
            }
        } else if ("video_pip".equals(cmd)) {
            enterPictureInPictureSmallScreen();
        } else if ("video_play_as_audio".equals(cmd)) {
            isBgAudioModeActive = !isBgAudioModeActive;
            VideoMusicService.isBackgroundAudioEnabled = isBgAudioModeActive;
            syncFeatureButtonColors();
            showGestureBadge(isBgAudioModeActive ? "Background Audio ON" : "Background Audio OFF");
        } else if ("video_fullscreen".equals(cmd)) {
            screenSizeMode = (screenSizeMode + 1) % 4;
            applyCurrentScreenSizeMode(true);
        } else if ("video_rotate".equals(cmd)) {
            int orientation = getResources().getConfiguration().orientation;
            if (orientation == Configuration.ORIENTATION_PORTRAIT) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            }
        } else if ("star".equals(cmd)) {
            if (currentVideoIndex >= 0 && currentVideoIndex < activePlaylist.size()) {
                VideoItem cur = activePlaylist.get(currentVideoIndex);
                if (cur.path != null) {
                    if (starredPaths.contains(cur.path)) starredPaths.remove(cur.path);
                    else starredPaths.add(cur.path);
                    getSharedPreferences("StarredMedia", MODE_PRIVATE).edit().putStringSet("starred_list", starredPaths).apply();
                    updateTopStarIcon();
                }
            }
        }
    }

    private void startSeekUpdater() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    int pos = mediaPlayer.getCurrentPosition();
                    videoSeekBar.setProgress(pos);
                    tvVideoCurTime.setText(formatTime(pos));
                    handler.postDelayed(this, 500);
                }
            }
        }, 500);
    }

    private void scheduleAutoHide() {
        handler.removeCallbacks(hideControlsRunnable);
        handler.postDelayed(hideControlsRunnable, 3500);
    }

    private String formatTime(long millis) {
        long totalSec = millis / 1000;
        long hours = totalSec / 3600;
        long min = (totalSec % 3600) / 60;
        long sec = totalSec % 60;
        if (hours > 0) return String.format(Locale.US, "%02d:%02d:%02d", hours, min, sec);
        return String.format(Locale.US, "%02d:%02d", min, sec);
    }

    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surface, int width, int height) {
        isSurfaceReady = true;
        videoSurface = new Surface(surface);
        if (mediaPlayer != null) {
            mediaPlayer.setSurface(videoSurface);
        } else {
            playVideoAt(currentVideoIndex);
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surface, int width, int height) {
        applyCurrentScreenSizeMode(false);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {
        isSurfaceReady = false;
        if (videoSurface != null) {
            videoSurface.release();
            videoSurface = null;
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) {}

    @Override
    public void onBackPressed() {
        handleExitToBackgroundAudioIfEnabled();
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveVideoPlaybackPosition();
        boolean activePip = isInPipMode || isEnteringPip || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode());
        if (!activePip && isBgAudioModeActive && mediaPlayer != null && mediaPlayer.isPlaying()) {
            // স্ক্রিন অফ বা ব্যাক করে বের হলে VideoMusicService দিয়ে অডিও চালু রাখা
            handleExitToBackgroundAudioIfEnabled();
        } else if (!activePip && mediaPlayer != null && mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
            ivVideoPlayPause.setImageResource(R.drawable.ic_play_modern);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (isInPipMode && mediaPlayer != null && mediaPlayer.isPlaying()) {
            mediaPlayer.pause();
        }
    }

    @Override
    protected void onDestroy() {
        if (activeInstance == this) activeInstance = null;
        super.onDestroy();
        if (pipControlReceiver != null) {
            try { unregisterReceiver(pipControlReceiver); } catch (Exception ignored) {}
        }
        saveVideoPlaybackPosition();
        if (videoSleepTimer != null) videoSleepTimer.cancel();
        handler.removeCallbacksAndMessages(null);
        thumbExecutor.shutdownNow();
        if (mediaPlayer != null) {
            try {
                mediaPlayer.stop();
                mediaPlayer.release();
            } catch (Exception ignored) {}
            mediaPlayer = null;
        }
    }

    class SidePlaylistAdapter extends RecyclerView.Adapter<SidePlaylistAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(parent.getContext());
            row.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(16, 12, 10, 12);

            MaterialCardView thumbCard = new MaterialCardView(parent.getContext());
            thumbCard.setLayoutParams(new LinearLayout.LayoutParams(120, 76));
            thumbCard.setRadius(14f);
            thumbCard.setCardBackgroundColor(Color.parseColor("#2A304A"));
            thumbCard.setCardElevation(0f);

            ImageView ivThumb = new ImageView(parent.getContext());
            ivThumb.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbCard.addView(ivThumb);

            LinearLayout infoCol = new LinearLayout(parent.getContext());
            LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            infoLp.setMargins(14, 0, 6, 0);
            infoCol.setLayoutParams(infoLp);
            infoCol.setOrientation(LinearLayout.VERTICAL);

            TextView tvTitle = new TextView(parent.getContext());
            tvTitle.setTextColor(Color.WHITE);
            tvTitle.setTextSize(12);
            tvTitle.setMaxLines(2);

            TextView tvDur = new TextView(parent.getContext());
            tvDur.setTextColor(Color.parseColor("#B0B7C3"));
            tvDur.setTextSize(10);
            tvDur.setPadding(0, 4, 0, 0);

            infoCol.addView(tvTitle);
            infoCol.addView(tvDur);

            ImageView ivMore = new ImageView(parent.getContext());
            ivMore.setLayoutParams(new LinearLayout.LayoutParams(64, 64));
            ivMore.setPadding(14, 14, 14, 14);
            ivMore.setImageResource(R.drawable.ic_more_vert);
            ivMore.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);

            row.addView(thumbCard);
            row.addView(infoCol);
            row.addView(ivMore);

            return new ViewHolder(row, ivThumb, tvTitle, tvDur, ivMore);
        }

        @Override
        public void onBindViewHolder(@NonNull final ViewHolder holder, final int position) {
            final VideoItem item = activePlaylist.get(position);
            holder.tvTitle.setText(item.title);

            boolean isPlayingNow = (position == currentVideoIndex);
            boolean isMarked = markedPlaylistVideos.contains(item);

            if (isMarked) {
                holder.rootRow.setBackgroundColor(Color.parseColor("#4D0B57D0"));
                holder.tvTitle.setTextColor(COLOR_ACTIVE_ICON);
            } else if (isPlayingNow) {
                holder.rootRow.setBackgroundColor(Color.parseColor("#33FFFFFF"));
                holder.tvTitle.setTextColor(COLOR_ACTIVE_ICON);
            } else {
                holder.rootRow.setBackgroundColor(Color.TRANSPARENT);
                holder.tvTitle.setTextColor(Color.WHITE);
            }

            final String key = item.path != null ? item.path : String.valueOf(position);
            holder.ivThumb.setTag(key);
            Bitmap cached = thumbCache.get(key);
            if (cached != null) {
                holder.ivThumb.setImageBitmap(cached);
            } else {
                holder.ivThumb.setImageResource(R.drawable.ic_video);
                thumbExecutor.execute(new Runnable() {
                    @Override
                    public void run() {
                        Bitmap bmp = null;
                        long dur = item.durationMs;
                        if (item.path != null) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                try { bmp = ThumbnailUtils.createVideoThumbnail(new File(item.path), new Size(180, 120), null); } catch (Exception ignored) {}
                            } else {
                                bmp = ThumbnailUtils.createVideoThumbnail(item.path, MediaStore.Video.Thumbnails.MINI_KIND);
                            }
                            if (dur <= 0) {
                                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                                try {
                                    mmr.setDataSource(item.path);
                                    String dStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                                    if (dStr != null) dur = Long.parseLong(dStr);
                                    item.durationMs = dur;
                                } catch (Exception ignored) {
                                } finally {
                                    try { mmr.release(); } catch (Exception ignored) {}
                                }
                            }
                        }
                        if (bmp != null) thumbCache.put(key, bmp);
                        final Bitmap finalBmp = bmp;
                        final long finalDur = dur;
                        handler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (key.equals(holder.ivThumb.getTag())) {
                                    if (finalBmp != null) holder.ivThumb.setImageBitmap(finalBmp);
                                    holder.tvDur.setText(finalDur > 0 ? formatTime(finalDur) : "Video");
                                }
                            }
                        });
                    }
                });
            }
            holder.tvDur.setText(item.durationMs > 0 ? formatTime(item.durationMs) : "Loading...");

            holder.rootRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!markedPlaylistVideos.isEmpty()) {
                        toggleMarkItem(item);
                    } else {
                        saveVideoPlaybackPosition();
                        playVideoAt(position);
                    }
                }
            });

            holder.rootRow.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    toggleMarkItem(item);
                    return true;
                }
            });

            holder.ivMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(VideoPlayerActivity.this, v);
                    popup.getMenu().add(markedPlaylistVideos.contains(item) ? "Unmark" : "Mark");
                    popup.getMenu().add("Play next");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem menuItem) {
                            String ch = menuItem.getTitle().toString();
                            if (ch.equals("Mark") || ch.equals("Unmark")) {
                                toggleMarkItem(item);
                            } else if (ch.equals("Play next")) {
                                List<VideoItem> single = new ArrayList<>();
                                single.add(item);
                                addMarkedVideosToPlayNext(single);
                                sideAdapter.notifyDataSetChanged();
                            }
                            return true;
                        }
                    });
                    popup.show();
                }
            });
        }

        private void toggleMarkItem(VideoItem item) {
            if (markedPlaylistVideos.contains(item)) markedPlaylistVideos.remove(item);
            else markedPlaylistVideos.add(item);

            if (markedPlaylistVideos.isEmpty()) {
                btnDrawerPlayNext.setVisibility(View.GONE);
                tvDrawerPlaylistHeader.setText(playlistSourceName + " (" + activePlaylist.size() + ")");
            } else {
                btnDrawerPlayNext.setVisibility(View.VISIBLE);
                tvDrawerPlaylistHeader.setText(String.valueOf(markedPlaylistVideos.size()));
            }
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return activePlaylist.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            LinearLayout rootRow;
            ImageView ivThumb, ivMore;
            TextView tvTitle, tvDur;

            ViewHolder(View itemView, ImageView ivThumb, TextView tvTitle, TextView tvDur, ImageView ivMore) {
                super(itemView);
                this.rootRow = (LinearLayout) itemView;
                this.ivThumb = ivThumb;
                this.tvTitle = tvTitle;
                this.tvDur = tvDur;
                this.ivMore = ivMore;
            }
        }
    }


    @Override
    public boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult) {
        if ("back".equals(cmd)) {
            finish();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ভিডিও প্লেয়ার থেকে পিছনে যাওয়া হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            performVideoCommand("star", null);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ভিডিওর Starred আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        VideoItem cur = (activePlaylist != null && currentVideoIndex >= 0 && currentVideoIndex < activePlaylist.size())
                ? activePlaylist.get(currentVideoIndex) : null;
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (cur == null) return false;
            moveCurrentVideoToSafeFolder(cur);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ভিডিও Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            if (cur == null) return false;
            showModernDeleteDialog(cur);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ভিডিও ডিলিট ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        String title = (tvVideoTitle != null && tvVideoTitle.getText() != null) ? tvVideoTitle.getText().toString() : "Video";
        boolean playing = mediaPlayer != null && mediaPlayer.isPlaying();
        return "Video Player: " + (playing ? "চলছে" : "পজ করা") + " — " + title;
    }


    public boolean isCurrentlyPlaying() {
        return mediaPlayer != null && mediaPlayer.isPlaying();
    }

    public int getCurrentPlaybackPositionMs() {
        try { return mediaPlayer != null ? mediaPlayer.getCurrentPosition() : 0; } catch (Exception e) { return 0; }
    }

    public int getTotalDurationMs() {
        try { return mediaPlayer != null ? mediaPlayer.getDuration() : 0; } catch (Exception e) { return 0; }
    }
}
