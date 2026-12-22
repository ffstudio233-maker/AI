package com.ai.app.my;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class VideosActivity extends AppCompatActivity implements MusicService.OnPlayerStateListener, NexFileCommandBus.DirectUiController {

    private static final int COLOR_PRIMARY_ACCENT = Color.parseColor("#0D9488");
    private static final int COLOR_SECONDARY_ACCENT = Color.parseColor("#6366F1");
    private static final int COLOR_DANGER_ACCENT = Color.parseColor("#E11D48");

    private static final int REQ_DELETE_VIDEOS = 501;
    private static final int REQ_RENAME_VIDEO = 502;

    private LinearLayout layoutVidNormalBar, layoutVidSearchBar, layoutVidSelectionBar, layoutVidFolderTabs;
    private TextView tvVidSelectedCount, tvVidBanner;
    private EditText etSearchVideos;
    private RecyclerView recyclerVideos;
    private MaterialCardView cardVidBanner;

    private MaterialCardView vidMiniPlayerCard, cardVidMiniPlayPause;
    private ImageView ivVidMiniThumb, ivVidMiniPrev, ivVidMiniPlayPause, ivVidMiniNext;
    private TextView tvVidMiniTitle, tvVidMiniSubtitle;

    private List<VideoModel> allVideos = new ArrayList<VideoModel>();
    private List<VideoModel> displayedVideos = new ArrayList<VideoModel>();
    private Set<VideoModel> selectedVideos = new HashSet<VideoModel>();
    private Set<String> starredPaths = new HashSet<String>();

    private boolean isSelectionMode = false;
    private String selectedFolder = "All";
    private String searchQuery = "";
    private int sortMode = 0;

    private VideoModel pendingRenameVideo;
    private String pendingNewVideoName;

    private String lastMiniTrackPath = "";
    private LruCache<String, Bitmap> miniThumbCache = new LruCache<String, Bitmap>(20);

    private VideoAdapter adapter;
    private LruCache<Long, Bitmap> thumbCache = new LruCache<Long, Bitmap>(80);
    private ExecutorService thumbExecutor = Executors.newFixedThreadPool(4);
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Runnable hideBannerRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardVidBanner != null) cardVidBanner.setVisibility(View.GONE);
        }
    };

    private final Runnable miniSyncRunnable = new Runnable() {
        @Override
        public void run() {
            syncVideoMiniPlayer();
            mainHandler.postDelayed(this, 1000);
        }
    };

    static class WaveProgressView extends View {
        private int progressPercent = 0;
        private int activeColor = COLOR_PRIMARY_ACCENT;
        private int trackColor = Color.parseColor("#CBD5E1");
        private float phase = 0f;
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wavePath = new Path();
        private final Handler animHandler = new Handler(Looper.getMainLooper());

        private final Runnable animRunnable = new Runnable() {
            @Override
            public void run() {
                phase += 0.25f;
                invalidate();
                animHandler.postDelayed(this, 45);
            }
        };

        WaveProgressView(Context context) {
            super(context);
            setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 64));
            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeWidth(7f);
            wavePaint.setStrokeCap(Paint.Cap.ROUND);

            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(5f);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);

            dotPaint.setStyle(Paint.Style.FILL);
        }

        void setActiveColor(int color) {
            this.activeColor = color;
            invalidate();
        }

        void setProgressPercent(int pct) {
            this.progressPercent = Math.max(0, Math.min(100, pct));
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            animHandler.removeCallbacks(animRunnable);
            animHandler.post(animRunnable);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            animHandler.removeCallbacks(animRunnable);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float centerY = h / 2f;
            float activeEndX = (w - 16f) * (progressPercent / 100f);

            trackPaint.setColor(trackColor);
            if (activeEndX < w - 12f) {
                canvas.drawLine(Math.max(8f, activeEndX + 8f), centerY, w - 12f, centerY, trackPaint);
            }

            dotPaint.setColor(activeColor);
            canvas.drawCircle(w - 8f, centerY, 5f, dotPaint);

            wavePaint.setColor(activeColor);
            wavePath.reset();
            float amp = 6.5f;
            float freq = 0.085f;
            boolean started = false;
            for (float x = 8f; x <= Math.max(8f, activeEndX); x += 4f) {
                float y = centerY + (float) Math.sin((x * freq) + phase) * amp;
                if (!started) {
                    wavePath.moveTo(x, y);
                    started = true;
                } else {
                    wavePath.lineTo(x, y);
                }
            }
            if (started) {
                canvas.drawPath(wavePath, wavePaint);
            }
        }
    }

    static class ModernProgressHolder {
        Dialog dialog;
        WaveProgressView waveView;
        TextView tvTitle, tvMbStats, tvPercent, tvFileStatus;

        void update(long processedBytes, long totalBytes, int currentFileIdx, int totalFiles, String currentFileName) {
            int pct = totalBytes > 0 ? (int) ((processedBytes * 100L) / totalBytes) : 100;
            pct = Math.max(0, Math.min(100, pct));
            waveView.setProgressPercent(pct);
            tvPercent.setText(pct + "%");
            tvMbStats.setText(formatBytesStatic(processedBytes) + " / " + formatBytesStatic(totalBytes));
            tvFileStatus.setText("File " + currentFileIdx + " of " + totalFiles + " • " + currentFileName);
        }

        private static String formatBytesStatic(long bytes) {
            if (bytes < 1024) return bytes + " B";
            double kb = bytes / 1024.0;
            if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
            double mb = kb / 1024.0;
            if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb);
            return String.format(Locale.US, "%.2f GB", mb / 1024.0);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.WHITE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        }

        setContentView(R.layout.videos);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        loadStarredSet();
        initViews();
        attachVidBanner();
        setupListeners();
        loadAllVideos();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        MusicService.stateListener = this;
        loadStarredSet();
        syncVideoMiniPlayer();
        mainHandler.removeCallbacks(miniSyncRunnable);
        mainHandler.postDelayed(miniSyncRunnable, 1000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mainHandler.removeCallbacks(miniSyncRunnable);
    }

    private boolean isVideoMusicServiceActive() {
        return VideoMusicService.mediaPlayer != null
                && VideoMusicService.playlist != null
                && !VideoMusicService.playlist.isEmpty()
                && VideoMusicService.currentIndex >= 0
                && VideoMusicService.currentIndex < VideoMusicService.playlist.size();
    }

    private void loadMiniThumbnailAsync(final String path) {
        if (path == null || path.isEmpty()) {
            ivVidMiniThumb.setImageResource(R.drawable.ic_video);
            return;
        }
        Bitmap cached = miniThumbCache.get(path);
        if (cached != null) {
            ivVidMiniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ivVidMiniThumb.setImageBitmap(cached);
            return;
        }
        ivVidMiniThumb.setImageResource(R.drawable.ic_video);
        thumbExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try { bmp = ThumbnailUtils.createVideoThumbnail(new File(path), new Size(200, 200), null); } catch (Exception ignored) {}
                }
                if (bmp == null) {
                    bmp = ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
                }
                if (bmp != null) {
                    miniThumbCache.put(path, bmp);
                    final Bitmap finalBmp = bmp;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (path.equals(lastMiniTrackPath)) {
                                ivVidMiniThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                ivVidMiniThumb.setImageBitmap(finalBmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private void syncVideoMiniPlayer() {
        if (isVideoMusicServiceActive()) {
            VideoPlayerActivity.VideoItem cur = VideoMusicService.playlist.get(VideoMusicService.currentIndex);
            if (vidMiniPlayerCard.getVisibility() != View.VISIBLE) {
                vidMiniPlayerCard.setVisibility(View.VISIBLE);
            }

            boolean playing = false;
            try { playing = VideoMusicService.mediaPlayer.isPlaying(); } catch (Exception ignored) {}
            ivVidMiniPlayPause.setImageResource(playing ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);

            String currentPath = cur.path != null ? cur.path : "";
            if (!currentPath.equals(lastMiniTrackPath)) {
                lastMiniTrackPath = currentPath;
                tvVidMiniTitle.setText(cur.title != null ? cur.title : "Video Audio");
                tvVidMiniSubtitle.setText("Background Audio • Tap to open full video");
                loadMiniThumbnailAsync(currentPath);
                if (adapter != null) adapter.notifyDataSetChanged();
            }
            return;
        }

        if (MusicService.mediaPlayer != null && MusicService.currentIndex >= 0 && MusicService.currentIndex < MusicService.queueList.size()) {
            AudioActivity.AudioModel cur = MusicService.queueList.get(MusicService.currentIndex);
            if (vidMiniPlayerCard.getVisibility() != View.VISIBLE) {
                vidMiniPlayerCard.setVisibility(View.VISIBLE);
            }

            boolean playing = false;
            try { playing = MusicService.mediaPlayer.isPlaying(); } catch (Exception ignored) {}
            ivVidMiniPlayPause.setImageResource(playing ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);

            String currentPath = cur.path != null ? cur.path : "";
            if (!currentPath.equals(lastMiniTrackPath)) {
                lastMiniTrackPath = currentPath;
                tvVidMiniTitle.setText(cur.title);
                tvVidMiniSubtitle.setText("Audio mode • Tap to open full video");
                loadMiniThumbnailAsync(currentPath);
                if (adapter != null) adapter.notifyDataSetChanged();
            }
        } else {
            if (vidMiniPlayerCard.getVisibility() == View.VISIBLE) {
                vidMiniPlayerCard.setVisibility(View.GONE);
            }
            if (!lastMiniTrackPath.isEmpty()) {
                lastMiniTrackPath = "";
                if (adapter != null) adapter.notifyDataSetChanged();
            }
        }
    }

    @Override
    public void onTrackChanged(int index) {
        syncVideoMiniPlayer();
    }

    @Override
    public void onPlayStateChanged(boolean isPlaying) {
        if (!isVideoMusicServiceActive()) {
            ivVidMiniPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        }
    }

    @Override public void onSleepTick(long millisLeft) {}
    @Override public void onSleepFinished() {}

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        starredPaths = new HashSet<String>(prefs.getStringSet("starred_list", new HashSet<String>()));
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", starredPaths).apply();
    }

    private void initViews() {
        layoutVidNormalBar = findViewById(R.id.layoutVidNormalBar);
        layoutVidSearchBar = findViewById(R.id.layoutVidSearchBar);
        layoutVidSelectionBar = findViewById(R.id.layoutVidSelectionBar);
        layoutVidFolderTabs = findViewById(R.id.layoutVidFolderTabs);

        tvVidSelectedCount = findViewById(R.id.tvVidSelectedCount);
        etSearchVideos = findViewById(R.id.etSearchVideos);
        recyclerVideos = findViewById(R.id.recyclerVideos);

        vidMiniPlayerCard = findViewById(R.id.vidMiniPlayerCard);
        cardVidMiniPlayPause = findViewById(R.id.cardVidMiniPlayPause);
        ivVidMiniThumb = findViewById(R.id.ivVidMiniThumb);
        ivVidMiniPrev = findViewById(R.id.ivVidMiniPrev);
        ivVidMiniPlayPause = findViewById(R.id.ivVidMiniPlayPause);
        ivVidMiniNext = findViewById(R.id.ivVidMiniNext);
        tvVidMiniTitle = findViewById(R.id.tvVidMiniTitle);
        tvVidMiniSubtitle = findViewById(R.id.tvVidMiniSubtitle);
        tvVidMiniTitle.setSelected(true);

        recyclerVideos.setLayoutManager(new LinearLayoutManager(this));
        adapter = new VideoAdapter();
        recyclerVideos.setAdapter(adapter);
    }

    private void attachVidBanner() {
        ViewGroup contentParent = (ViewGroup) findViewById(android.R.id.content);
        if (contentParent == null || contentParent.getChildCount() == 0) return;
        View rootChild = contentParent.getChildAt(0);
        if (!(rootChild instanceof RelativeLayout)) return;
        RelativeLayout relRoot = (RelativeLayout) rootChild;

        cardVidBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.setMargins(36, 0, 36, 160);
        cardVidBanner.setLayoutParams(lp);
        cardVidBanner.setRadius(24f);
        cardVidBanner.setCardElevation(8f);
        cardVidBanner.setCardBackgroundColor(Color.parseColor("#2B2F3A"));
        cardVidBanner.setVisibility(View.GONE);

        tvVidBanner = new TextView(this);
        tvVidBanner.setTextColor(Color.WHITE);
        tvVidBanner.setTextSize(13);
        tvVidBanner.setTypeface(null, Typeface.BOLD);
        tvVidBanner.setPadding(36, 22, 36, 22);
        cardVidBanner.addView(tvVidBanner);

        relRoot.addView(cardVidBanner);
    }

    private void showVidBanner(String text) {
        if (cardVidBanner == null || tvVidBanner == null) {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            return;
        }
        tvVidBanner.setText(text);
        cardVidBanner.setVisibility(View.VISIBLE);
        cardVidBanner.removeCallbacks(hideBannerRunnable);
        cardVidBanner.postDelayed(hideBannerRunnable, 2800);
    }

    private void triggerInputErrorShake(final EditText editText, final TextView labelView, final int defaultBorderColor) {
        if (editText == null) return;

        GradientDrawable errBg = new GradientDrawable();
        errBg.setColor(Color.parseColor("#FFF1F2"));
        errBg.setCornerRadius(20f);
        errBg.setStroke(4, COLOR_DANGER_ACCENT);
        editText.setBackground(errBg);

        if (labelView != null) {
            labelView.setTextColor(COLOR_DANGER_ACCENT);
        }

        ObjectAnimator animator = ObjectAnimator.ofFloat(
                editText, "translationX", 0f, -18f, 18f, -14f, 14f, -8f, 8f, 0f
        );
        animator.setDuration(380);
        animator.start();

        editText.postDelayed(new Runnable() {
            @Override
            public void run() {
                GradientDrawable normalBg = new GradientDrawable();
                normalBg.setColor(Color.WHITE);
                normalBg.setCornerRadius(20f);
                normalBg.setStroke(3, defaultBorderColor);
                editText.setBackground(normalBg);
                if (labelView != null) {
                    labelView.setTextColor(defaultBorderColor);
                }
            }
        }, 1200);
    }

    private void setupListeners() {
        findViewById(R.id.ivVidBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        findViewById(R.id.ivVidSearch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                layoutVidNormalBar.setVisibility(View.GONE);
                layoutVidSearchBar.setVisibility(View.VISIBLE);
                etSearchVideos.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(etSearchVideos, InputMethodManager.SHOW_IMPLICIT);
            }
        });

        findViewById(R.id.ivCloseVidSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        findViewById(R.id.ivClearVidSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        etSearchVideos.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString().toLowerCase(Locale.US).trim();
                applyFilterAndSort();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        findViewById(R.id.ivVidNormalMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(VideosActivity.this, v);
                popup.getMenu().add("Select all");
                popup.getMenu().add("Sort by");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String title = item.getTitle().toString();
                        if (title.equals("Select all")) {
                            selectedVideos.clear();
                            selectedVideos.addAll(displayedVideos);
                            updateSelectionToolbar();
                        } else if (title.equals("Sort by")) {
                            showSortBottomSheet();
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        findViewById(R.id.ivCloseVidSelection).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitSelectionMode(); }
        });

        findViewById(R.id.ivVidSelStar).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleStarSelected(); }
        });

        findViewById(R.id.ivVidSelShare).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareSelectedVideos(); }
        });

        findViewById(R.id.ivVidSelDelete).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showModernDeleteDialog(new ArrayList<VideoModel>(selectedVideos)); }
        });

        findViewById(R.id.ivVidSelMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(VideosActivity.this, v);
                final boolean allSel = !displayedVideos.isEmpty() && selectedVideos.size() == displayedVideos.size();
                popup.getMenu().add(allSel ? "Deselect all" : "Select all");
                popup.getMenu().add("Move to Safe folder");
                popup.getMenu().add("Compress");
                if (selectedVideos.size() == 1) {
                    popup.getMenu().add("Rename");
                }

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String title = item.getTitle().toString();
                        if (title.equals("Select all")) {
                            selectedVideos.clear();
                            selectedVideos.addAll(displayedVideos);
                            updateSelectionToolbar();
                        } else if (title.equals("Deselect all")) {
                            exitSelectionMode();
                        } else if (title.equals("Move to Safe folder")) {
                            moveVideosToSafeFolder(new ArrayList<VideoModel>(selectedVideos));
                        } else if (title.equals("Compress")) {
                            showCompressDialog(new ArrayList<VideoModel>(selectedVideos));
                        } else if (title.equals("Rename") && selectedVideos.size() == 1) {
                            showModernRenameDialog(selectedVideos.iterator().next());
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        cardVidMiniPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isVideoMusicServiceActive() && VideoMusicService.instance != null) {
                    VideoMusicService.instance.togglePlayPause();
                    syncVideoMiniPlayer();
                } else if (MusicService.instance != null) {
                    MusicService.instance.togglePlayPause();
                }
            }
        });

        ivVidMiniNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isVideoMusicServiceActive() && VideoMusicService.instance != null) {
                    VideoMusicService.instance.playNext();
                    mainHandler.postDelayed(new Runnable() {
                        @Override public void run() { syncVideoMiniPlayer(); }
                    }, 200);
                } else if (MusicService.instance != null) {
                    MusicService.instance.playNext();
                }
            }
        });

        ivVidMiniPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isVideoMusicServiceActive() && VideoMusicService.instance != null) {
                    VideoMusicService.instance.playPrev();
                    mainHandler.postDelayed(new Runnable() {
                        @Override public void run() { syncVideoMiniPlayer(); }
                    }, 200);
                } else if (MusicService.instance != null) {
                    MusicService.instance.playPrevious();
                }
            }
        });

        // মিনি প্লেয়ারে ট্যাপ করলে VideoPlayerActivity-তে পূর্ণ স্ক্রিন ভিডিও চালু হবে
        vidMiniPlayerCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isVideoMusicServiceActive()) {
                    VideoPlayerActivity.activePlaylist = new ArrayList<VideoPlayerActivity.VideoItem>(VideoMusicService.playlist);
                    VideoPlayerActivity.currentVideoIndex = VideoMusicService.currentIndex;
                    VideoPlayerActivity.playlistSourceName = "Videos";
                    startActivity(new Intent(VideosActivity.this, VideoPlayerActivity.class));
                    return;
                }

                if (MusicService.queueList.isEmpty() || MusicService.currentIndex < 0) return;
                List<VideoPlayerActivity.VideoItem> restoredPlaylist = new ArrayList<VideoPlayerActivity.VideoItem>();
                for (AudioActivity.AudioModel a : MusicService.queueList) {
                    VideoPlayerActivity.VideoItem vi = new VideoPlayerActivity.VideoItem(a.title, a.path, a.uri);
                    vi.durationMs = a.duration;
                    restoredPlaylist.add(vi);
                }
                VideoPlayerActivity.activePlaylist = restoredPlaylist;
                VideoPlayerActivity.currentVideoIndex = MusicService.currentIndex;
                VideoPlayerActivity.playlistSourceName = "Videos";
                startActivity(new Intent(VideosActivity.this, VideoPlayerActivity.class));
            }
        });
    }

    private ModernProgressHolder showModernProgressCard(String headerTitle, int iconRes, int accentColor, long totalBytes, int totalFiles) {
        ModernProgressHolder holder = new ModernProgressHolder();
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(48f);
        card.setCardElevation(12f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(52, 44, 52, 44);
        root.setMinimumWidth(860);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        MaterialCardView badge = new MaterialCardView(this);
        badge.setLayoutParams(new LinearLayout.LayoutParams(92, 92));
        badge.setRadius(46f);
        badge.setCardElevation(0f);
        badge.setCardBackgroundColor(Color.parseColor("#CCFBF1"));

        ImageView ivIcon = new ImageView(this);
        ivIcon.setImageResource(iconRes);
        ivIcon.setColorFilter(accentColor, PorterDuff.Mode.SRC_IN);
        ivIcon.setPadding(22, 22, 22, 22);
        badge.addView(ivIcon);

        TextView tvTitle = new TextView(this);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMargins(24, 0, 0, 0);
        tvTitle.setLayoutParams(tLp);
        tvTitle.setText(headerTitle);
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));

        headerRow.addView(badge);
        headerRow.addView(tvTitle);
        root.addView(headerRow);

        LinearLayout statsRow = new LinearLayout(this);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.setMargins(0, 32, 0, 12);
        statsRow.setLayoutParams(stLp);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvMbStats = new TextView(this);
        tvMbStats.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvMbStats.setText("0.00 MB / " + formatSize(totalBytes));
        tvMbStats.setTextSize(13);
        tvMbStats.setTypeface(null, Typeface.BOLD);
        tvMbStats.setTextColor(Color.parseColor("#3C4043"));

        TextView tvPercent = new TextView(this);
        tvPercent.setText("0%");
        tvPercent.setTextSize(15);
        tvPercent.setTypeface(null, Typeface.BOLD);
        tvPercent.setTextColor(accentColor);

        statsRow.addView(tvMbStats);
        statsRow.addView(tvPercent);
        root.addView(statsRow);

        WaveProgressView waveView = new WaveProgressView(this);
        waveView.setActiveColor(accentColor);
        root.addView(waveView);

        TextView tvFileStatus = new TextView(this);
        tvFileStatus.setText("Preparing " + totalFiles + " file(s)...");
        tvFileStatus.setTextSize(12);
        tvFileStatus.setTextColor(Color.parseColor("#5F6368"));
        tvFileStatus.setSingleLine(true);
        tvFileStatus.setPadding(0, 14, 0, 4);
        root.addView(tvFileStatus);

        card.addView(root);
        dialog.setContentView(card);
        dialog.show();

        holder.dialog = dialog;
        holder.waveView = waveView;
        holder.tvTitle = tvTitle;
        holder.tvMbStats = tvMbStats;
        holder.tvPercent = tvPercent;
        holder.tvFileStatus = tvFileStatus;
        return holder;
    }

    private void closeSearchBar() {
        searchQuery = "";
        etSearchVideos.setText("");
        layoutVidSearchBar.setVisibility(View.GONE);
        layoutVidNormalBar.setVisibility(View.VISIBLE);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etSearchVideos.getWindowToken(), 0);
        applyFilterAndSort();
    }

    private void loadAllVideos() {
        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                allVideos.clear();
                final Set<String> folders = new LinkedHashSet<String>();
                folders.add("All");

                Uri uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                String[] projection = {
                        MediaStore.Video.Media._ID,
                        MediaStore.Video.Media.DISPLAY_NAME,
                        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                        MediaStore.Video.Media.DURATION,
                        MediaStore.Video.Media.SIZE,
                        MediaStore.Video.Media.DATA,
                        MediaStore.Video.Media.DATE_MODIFIED
                };
                String sortOrder = MediaStore.Video.Media.DATE_MODIFIED + " DESC";

                try (Cursor cursor = getContentResolver().query(uri, projection, null, null, sortOrder)) {
                    if (cursor != null) {
                        int idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
                        int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
                        int bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
                        int durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
                        int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
                        int dataCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA);
                        int dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED);

                        while (cursor.moveToNext()) {
                            long id = cursor.getLong(idCol);
                            String name = cursor.getString(nameCol);
                            String bucket = cursor.getString(bucketCol);
                            long dur = cursor.getLong(durCol);
                            long size = cursor.getLong(sizeCol);
                            String path = cursor.getString(dataCol);
                            long dateSec = cursor.getLong(dateCol);

                            if (bucket != null && !bucket.trim().isEmpty()) {
                                folders.add(bucket);
                            }

                            Uri contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                            allVideos.add(new VideoModel(id, name, bucket != null ? bucket : "Other", dur, size, path, dateSec * 1000L, contentUri));
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        buildFolderTabs(new ArrayList<String>(folders));
                        applyFilterAndSort();
                    }
                });
            }
        });
    }

    private void buildFolderTabs(List<String> folders) {
        layoutVidFolderTabs.removeAllViews();
        for (final String folder : folders) {
            TextView tab = new TextView(this);
            tab.setText(folder);
            tab.setTextSize(14);
            tab.setPadding(32, 16, 32, 16);
            tab.setGravity(Gravity.CENTER);

            boolean isSelected = folder.equals(selectedFolder);
            tab.setTextColor(isSelected ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
            tab.setTypeface(null, isSelected ? Typeface.BOLD : Typeface.NORMAL);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedFolder = folder;
                    for (int i = 0; i < layoutVidFolderTabs.getChildCount(); i++) {
                        TextView child = (TextView) layoutVidFolderTabs.getChildAt(i);
                        boolean active = child.getText().toString().equals(selectedFolder);
                        child.setTextColor(active ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
                        child.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
                    }
                    applyFilterAndSort();
                }
            });
            layoutVidFolderTabs.addView(tab);
        }
    }

    private void applyFilterAndSort() {
        displayedVideos.clear();
        for (VideoModel v : allVideos) {
            boolean matchesFolder = selectedFolder.equals("All") || selectedFolder.equalsIgnoreCase(v.folderName);
            boolean matchesSearch = searchQuery.isEmpty() || v.name.toLowerCase(Locale.US).contains(searchQuery);
            if (matchesFolder && matchesSearch) {
                displayedVideos.add(v);
            }
        }

        Collections.sort(displayedVideos, new Comparator<VideoModel>() {
            @Override
            public int compare(VideoModel o1, VideoModel o2) {
                switch (sortMode) {
                    case 1: return Long.compare(o1.dateModified, o2.dateModified);
                    case 2: return Long.compare(o2.size, o1.size);
                    case 3: return Long.compare(o1.size, o2.size);
                    case 4: return o1.name.compareToIgnoreCase(o2.name);
                    default: return Long.compare(o2.dateModified, o1.dateModified);
                }
            }
        });

        adapter.notifyDataSetChanged();
    }

    private void showSortBottomSheet() {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 36, 48, 48);
        root.setBackgroundColor(Color.WHITE);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Sort by");
        tvTitle.setTextSize(16);
        tvTitle.setTextColor(Color.parseColor("#5F6368"));
        tvTitle.setPadding(0, 0, 0, 24);
        root.addView(tvTitle);

        String[] options = {"Newest date first", "Oldest date first", "Largest first", "Smallest first", "Name A → Z"};
        RadioGroup radioGroup = new RadioGroup(this);

        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            RadioButton rb = new RadioButton(this);
            rb.setText(options[i]);
            rb.setTextSize(16);
            rb.setTextColor(Color.parseColor("#1F1F1F"));
            rb.setPadding(24, 24, 24, 24);
            rb.setChecked(sortMode == i);
            rb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sortMode = idx;
                    applyFilterAndSort();
                    sheet.dismiss();
                }
            });
            radioGroup.addView(rb);
        }

        root.addView(radioGroup);
        sheet.setContentView(root);
        sheet.show();
    }

    private void openVideoInPlayer(int position) {
        List<VideoPlayerActivity.VideoItem> videoPagePlaylist = new ArrayList<VideoPlayerActivity.VideoItem>();
        for (VideoModel v : displayedVideos) {
            VideoPlayerActivity.VideoItem item = new VideoPlayerActivity.VideoItem(v.name, v.path, v.uri);
            item.durationMs = v.duration;
            videoPagePlaylist.add(item);
        }
        VideoPlayerActivity.activePlaylist = videoPagePlaylist;
        VideoPlayerActivity.currentVideoIndex = position;
        VideoPlayerActivity.playlistSourceName = selectedFolder.equals("All") ? "Videos" : selectedFolder;
        startActivity(new Intent(this, VideoPlayerActivity.class));
    }

    private void loadVideoThumbnail(final VideoModel video, final ImageView iv) {
        iv.setTag(video.id);
        Bitmap cached = thumbCache.get(video.id);
        if (cached != null) {
            iv.clearColorFilter();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) iv.setImageTintList(null);
            iv.setPadding(0, 0, 0, 0);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(cached);
            return;
        }

        int px = (int) (12 * getResources().getDisplayMetrics().density);
        iv.setPadding(px, px, px, px);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setImageResource(R.drawable.ic_video);
        iv.setColorFilter(COLOR_PRIMARY_ACCENT, PorterDuff.Mode.SRC_IN);

        thumbExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try { bmp = getContentResolver().loadThumbnail(video.uri, new Size(260, 260), null); } catch (Exception ignored) {}
                }
                if (bmp == null && video.path != null) {
                    bmp = ThumbnailUtils.createVideoThumbnail(video.path, MediaStore.Video.Thumbnails.MINI_KIND);
                }
                if (bmp != null) {
                    thumbCache.put(video.id, bmp);
                    final Bitmap finalBmp = bmp;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Object tag = iv.getTag();
                            if (tag != null && tag.equals(video.id)) {
                                iv.clearColorFilter();
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) iv.setImageTintList(null);
                                iv.setPadding(0, 0, 0, 0);
                                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                iv.setImageBitmap(finalBmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private void showModernFileInfoSheet(VideoModel video) {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(44, 24, 44, 44);
        root.setBackgroundColor(Color.WHITE);

        View handle = new View(this);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(96, 10);
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.setMargins(0, 0, 0, 28);
        handle.setLayoutParams(handleLp);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor("#D0D5DD"));
        pillBg.setCornerRadius(5f);
        handle.setBackground(pillBg);
        root.addView(handle);

        MaterialCardView headerCard = new MaterialCardView(this);
        headerCard.setCardBackgroundColor(Color.parseColor("#F3F5F9"));
        headerCard.setRadius(32f);
        headerCard.setCardElevation(0f);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(24, 24, 24, 24);

        MaterialCardView thumbCard = new MaterialCardView(this);
        thumbCard.setLayoutParams(new LinearLayout.LayoutParams(150, 105));
        thumbCard.setRadius(20f);
        thumbCard.setCardBackgroundColor(Color.parseColor("#CCFBF1"));
        ImageView ivThumb = new ImageView(this);
        ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap cached = thumbCache.get(video.id);
        if (cached != null) ivThumb.setImageBitmap(cached);
        else if (video.path != null) {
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
        tvName.setText(video.name);
        tvName.setTextSize(15);
        tvName.setTypeface(null, Typeface.BOLD);
        tvName.setTextColor(Color.parseColor("#1F1F1F"));
        tvName.setMaxLines(2);

        TextView tvBadge = new TextView(this);
        tvBadge.setText("Folder: " + video.folderName);
        tvBadge.setTextSize(12);
        tvBadge.setTextColor(COLOR_PRIMARY_ACCENT);
        tvBadge.setPadding(0, 6, 0, 0);

        titleCol.addView(tvName);
        titleCol.addView(tvBadge);

        headerRow.addView(thumbCard);
        headerRow.addView(titleCol);
        headerCard.addView(headerRow);
        root.addView(headerCard);

        MaterialCardView detailsCard = new MaterialCardView(this);
        LinearLayout.LayoutParams detLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detLp.setMargins(0, 24, 0, 28);
        detailsCard.setLayoutParams(detLp);
        detailsCard.setCardBackgroundColor(Color.parseColor("#F8F9FA"));
        detailsCard.setRadius(32f);
        detailsCard.setCardElevation(0f);

        LinearLayout detCol = new LinearLayout(this);
        detCol.setOrientation(LinearLayout.VERTICAL);
        detCol.setPadding(32, 24, 32, 24);

        String dateStr = DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(video.dateModified)).toString();
        detCol.addView(createModernInfoRow("File Size", formatSize(video.size)));
        detCol.addView(createModernInfoRow("Duration", formatDuration(video.duration)));
        detCol.addView(createModernInfoRow("Last Modified", dateStr));
        detCol.addView(createModernInfoRow("Storage Location", video.path));

        detailsCard.addView(detCol);
        root.addView(detailsCard);

        MaterialButton btnClose = new MaterialButton(this);
        btnClose.setText("Close");
        btnClose.setBackgroundColor(COLOR_PRIMARY_ACCENT);
        btnClose.setTextColor(Color.WHITE);
        btnClose.setCornerRadius(40);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sheet.dismiss(); }
        });
        root.addView(btnClose);

        sheet.setContentView(root);
        sheet.show();
    }

    private LinearLayout createModernInfoRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 10, 0, 10);

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextSize(11);
        tvLabel.setTextColor(Color.parseColor("#5F6368"));

        TextView tvVal = new TextView(this);
        tvVal.setText(value);
        tvVal.setTextSize(13);
        tvVal.setTypeface(null, Typeface.BOLD);
        tvVal.setTextColor(Color.parseColor("#1F1F1F"));
        tvVal.setPadding(0, 2, 0, 0);

        row.addView(tvLabel);
        row.addView(tvVal);
        return row;
    }

    private void showModernRenameDialog(final VideoModel video) {
        final Dialog renameDialog = new Dialog(this);
        renameDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (renameDialog.getWindow() != null) {
            renameDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(48f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(52, 44, 52, 44);
        root.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Rename video");
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        root.addView(tvTitle);

        final TextView tvFloatingLabel = new TextView(this);
        tvFloatingLabel.setText("Name");
        tvFloatingLabel.setTextSize(12);
        tvFloatingLabel.setTypeface(null, Typeface.BOLD);
        tvFloatingLabel.setTextColor(COLOR_SECONDARY_ACCENT);
        tvFloatingLabel.setPadding(12, 20, 0, 6);
        root.addView(tvFloatingLabel);

        final EditText input = new EditText(this);
        input.setText(video.name);
        input.setSelection(0, input.getText().length());
        input.setSingleLine(true);
        input.setTextColor(Color.parseColor("#1F1F1F"));
        input.setTextSize(15);
        input.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, COLOR_SECONDARY_ACCENT);
        input.setBackground(inputBg);
        root.addView(input);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, 32, 0, 0);
        btnRow.setLayoutParams(rowLp);

        MaterialButton btnCancel = new MaterialButton(this);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnCancel.setText("Cancel");
        btnCancel.setBackgroundColor(Color.parseColor("#F1F3F4"));
        btnCancel.setTextColor(Color.parseColor("#1F1F1F"));
        btnCancel.setCornerRadius(36);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { renameDialog.dismiss(); }
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(24, 1));

        MaterialButton btnSave = new MaterialButton(this);
        btnSave.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnSave.setText("Save");
        btnSave.setBackgroundColor(COLOR_SECONDARY_ACCENT);
        btnSave.setTextColor(Color.WHITE);
        btnSave.setCornerRadius(36);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String newName = input.getText().toString().trim();
                if (newName.isEmpty()) {
                    triggerInputErrorShake(input, tvFloatingLabel, COLOR_SECONDARY_ACCENT);
                    return;
                }
                renameDialog.dismiss();
                if (!newName.equals(video.name)) {
                    performScopedVideoRename(video, newName);
                }
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnSave);
        root.addView(btnRow);

        card.addView(root);
        renameDialog.setContentView(card);
        renameDialog.show();
    }

    private void performScopedVideoRename(VideoModel video, String newName) {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME, newName);
            int rows = getContentResolver().update(video.uri, values, null, null);
            if (rows > 0) {
                if (video.path != null) {
                    File oldFile = new File(video.path);
                    File newFile = new File(oldFile.getParent(), newName);
                    video.path = newFile.getAbsolutePath();
                }
                video.name = newName;
                exitSelectionMode();
                applyFilterAndSort();
                showVidBanner("Video renamed!");
            }
        } catch (SecurityException se) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && se instanceof RecoverableSecurityException) {
                pendingRenameVideo = video;
                pendingNewVideoName = newName;
                RecoverableSecurityException rse = (RecoverableSecurityException) se;
                try {
                    startIntentSenderForResult(rse.getUserAction().getActionIntent().getIntentSender(), REQ_RENAME_VIDEO, null, 0, 0, 0);
                } catch (IntentSender.SendIntentException e) {
                    e.printStackTrace();
                }
            }
        }
    }

    private void showCompressDialog(final List<VideoModel> targets) {
        if (targets.isEmpty()) return;
        final Dialog zipDialog = new Dialog(this);
        zipDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (zipDialog.getWindow() != null) {
            zipDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(48f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(52, 44, 52, 44);
        root.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Compress " + targets.size() + " video(s) to ZIP");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        root.addView(tvTitle);

        final TextView tvZipLabel = new TextView(this);
        tvZipLabel.setText("ZIP file name");
        tvZipLabel.setTextSize(12);
        tvZipLabel.setTypeface(null, Typeface.BOLD);
        tvZipLabel.setTextColor(COLOR_PRIMARY_ACCENT);
        tvZipLabel.setPadding(12, 20, 0, 6);
        root.addView(tvZipLabel);

        final EditText etZipName = new EditText(this);
        etZipName.setText("Videos_" + System.currentTimeMillis() + ".zip");
        etZipName.setSingleLine(true);
        etZipName.setTextColor(Color.parseColor("#1F1F1F"));
        etZipName.setTextSize(15);
        etZipName.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, COLOR_PRIMARY_ACCENT);
        etZipName.setBackground(inputBg);
        root.addView(etZipName);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, 32, 0, 0);
        btnRow.setLayoutParams(rowLp);

        MaterialButton btnCancel = new MaterialButton(this);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnCancel.setText("Cancel");
        btnCancel.setBackgroundColor(Color.parseColor("#F1F3F4"));
        btnCancel.setTextColor(Color.parseColor("#1F1F1F"));
        btnCancel.setCornerRadius(36);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { zipDialog.dismiss(); }
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(24, 1));

        MaterialButton btnOk = new MaterialButton(this);
        btnOk.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnOk.setText("Compress");
        btnOk.setBackgroundColor(COLOR_PRIMARY_ACCENT);
        btnOk.setTextColor(Color.WHITE);
        btnOk.setCornerRadius(36);
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = etZipName.getText().toString().trim();
                if (name.isEmpty()) {
                    triggerInputErrorShake(etZipName, tvZipLabel, COLOR_PRIMARY_ACCENT);
                    return;
                }
                if (!name.toLowerCase(Locale.US).endsWith(".zip")) name += ".zip";
                zipDialog.dismiss();
                compressVideosToZip(targets, name);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnOk);
        root.addView(btnRow);

        card.addView(root);
        zipDialog.setContentView(card);
        zipDialog.show();
    }

    private void compressVideosToZip(final List<VideoModel> targets, final String zipFileName) {
        long totalBytes = 0;
        for (VideoModel v : targets) totalBytes += v.size;
        final long finalTotalBytes = Math.max(1L, totalBytes);

        final ModernProgressHolder prog = showModernProgressCard(
                "Compressing to ZIP...",
                R.drawable.ic_file_doc,
                COLOR_PRIMARY_ACCENT,
                finalTotalBytes,
                targets.size()
        );

        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                File dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dlDir.exists()) dlDir.mkdirs();
                final File outZip = new File(dlDir, zipFileName);

                long processedBytes = 0;
                try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outZip))) {
                    byte[] buffer = new byte[8192];
                    for (int i = 0; i < targets.size(); i++) {
                        final VideoModel v = targets.get(i);
                        final int idx = i + 1;
                        InputStream in = getContentResolver().openInputStream(v.uri);
                        if (in == null && v.path != null) in = new FileInputStream(new File(v.path));
                        if (in != null) {
                            zos.putNextEntry(new ZipEntry(v.name));
                            int len;
                            while ((len = in.read(buffer)) > 0) {
                                zos.write(buffer, 0, len);
                                processedBytes += len;
                                final long curProcessed = processedBytes;
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        prog.update(curProcessed, finalTotalBytes, idx, targets.size(), v.name);
                                    }
                                });
                            }
                            zos.closeEntry();
                            in.close();
                        }
                    }
                    MediaScannerConnection.scanFile(VideosActivity.this, new String[]{outZip.getAbsolutePath()}, null, null);
                } catch (Exception e) {
                    e.printStackTrace();
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        prog.dialog.dismiss();
                        exitSelectionMode();
                        showVidBanner("Saved to Downloads/" + zipFileName);
                    }
                });
            }
        });
    }

    private void moveVideosToSafeFolder(final List<VideoModel> targets) {
        if (targets.isEmpty()) return;

        long totalBytes = 0;
        for (VideoModel v : targets) totalBytes += v.size;
        final long finalTotalBytes = Math.max(1L, totalBytes);

        final ModernProgressHolder prog = showModernProgressCard(
                "Moving to Safe folder...",
                android.R.drawable.ic_lock_idle_lock,
                COLOR_PRIMARY_ACCENT,
                finalTotalBytes,
                targets.size()
        );

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                long movedBytes = 0;
                for (int i = 0; i < targets.size(); i++) {
                    final VideoModel video = targets.get(i);
                    final int count = i + 1;
                    try {
                        File destFile = new File(safeDir, System.currentTimeMillis() + "_" + video.name);
                        InputStream in = getContentResolver().openInputStream(video.uri);
                        if (in == null && video.path != null) in = new FileInputStream(new File(video.path));
                        OutputStream out = new FileOutputStream(destFile);

                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                            movedBytes += len;
                            final long curMoved = movedBytes;
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    prog.update(curMoved, finalTotalBytes, count, targets.size(), video.name);
                                }
                            });
                        }
                        in.close();
                        out.close();

                        SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                        Set<String> vaultEntries = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                        vaultEntries.add(destFile.getAbsolutePath() + "|" + video.name + "|Video|" + video.duration + "|" + video.size);
                        vaultPrefs.edit().putStringSet("vault_items", vaultEntries).apply();

                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        prog.dialog.dismiss();
                        selectedVideos.clear();
                        selectedVideos.addAll(targets);
                        performPermanentDelete(targets, true);
                        showVidBanner(targets.size() + " video(s) secured in Safe folder!");
                    }
                });
            }
        });
    }

    private void showModernDeleteDialog(final List<VideoModel> targets) {
        if (targets.isEmpty()) return;
        long totalBytes = 0;
        for (VideoModel v : targets) totalBytes += v.size;
        final String totalSizeLabel = formatSize(totalBytes);

        final Dialog delDialog = new Dialog(this);
        delDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (delDialog.getWindow() != null) {
            delDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(48f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(52, 44, 52, 44);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setMinimumWidth(840);

        MaterialCardView iconBadge = new MaterialCardView(this);
        iconBadge.setLayoutParams(new LinearLayout.LayoutParams(112, 112));
        iconBadge.setCardBackgroundColor(Color.parseColor("#FFE4E6"));
        iconBadge.setRadius(56f);
        iconBadge.setCardElevation(0f);

        ImageView ivTrash = new ImageView(this);
        ivTrash.setImageResource(R.drawable.ic_delete_modern);
        ivTrash.setColorFilter(COLOR_DANGER_ACCENT, PorterDuff.Mode.SRC_IN);
        ivTrash.setPadding(28, 28, 28, 28);
        iconBadge.addView(ivTrash);
        root.addView(iconBadge);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Delete " + targets.size() + " video(s) (" + totalSizeLabel + ")?");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        tvTitle.setPadding(0, 24, 0, 12);
        root.addView(tvTitle);

        TextView tvMsg = new TextView(this);
        tvMsg.setText("Selected video(s) will be permanently deleted from your phone storage.");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(Color.parseColor("#5F6368"));
        tvMsg.setGravity(Gravity.CENTER);
        tvMsg.setPadding(0, 0, 0, 32);
        root.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton btnCancel = new MaterialButton(this);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, 112, 1f));
        btnCancel.setText("Cancel");
        btnCancel.setBackgroundColor(Color.parseColor("#F1F3F4"));
        btnCancel.setTextColor(Color.parseColor("#1F1F1F"));
        btnCancel.setCornerRadius(36);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { delDialog.dismiss(); }
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(24, 1));

        MaterialButton btnDelete = new MaterialButton(this);
        btnDelete.setLayoutParams(new LinearLayout.LayoutParams(0, 112, 1f));
        btnDelete.setText("Delete");
        btnDelete.setBackgroundColor(COLOR_DANGER_ACCENT);
        btnDelete.setTextColor(Color.WHITE);
        btnDelete.setCornerRadius(36);
        btnDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                delDialog.dismiss();
                selectedVideos.clear();
                selectedVideos.addAll(targets);
                performPermanentDelete(targets, false);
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

    private void performPermanentDelete(final List<VideoModel> targets, boolean silentAfterSafeMove) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                List<Uri> uris = new ArrayList<Uri>();
                for (VideoModel v : targets) uris.add(v.uri);
                PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE_VIDEOS, null, 0, 0, 0);
                return;
            } catch (Exception ignored) {}
        }

        long totalBytes = 0;
        for (VideoModel v : targets) totalBytes += v.size;
        final long finalTotalBytes = Math.max(1L, totalBytes);

        final ModernProgressHolder delProg = silentAfterSafeMove ? null : showModernProgressCard(
                "Deleting videos...",
                R.drawable.ic_delete_modern,
                COLOR_DANGER_ACCENT,
                finalTotalBytes,
                targets.size()
        );

        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                long deletedBytes = 0;
                for (int i = 0; i < targets.size(); i++) {
                    final VideoModel v = targets.get(i);
                    final int idx = i + 1;
                    if (v.path != null) {
                        File f = new File(v.path);
                        if (f.exists()) f.delete();
                        MediaScannerConnection.scanFile(VideosActivity.this, new String[]{v.path}, null, null);
                    }
                    try { getContentResolver().delete(v.uri, null, null); } catch (Exception ignored) {}

                    deletedBytes += v.size;
                    final long curDel = deletedBytes;
                    if (delProg != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                delProg.update(curDel, finalTotalBytes, idx, targets.size(), v.name);
                            }
                        });
                    }
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (delProg != null) delProg.dialog.dismiss();
                        onDeleteSuccess();
                    }
                });
            }
        });
    }

    private void onDeleteSuccess() {
        for (VideoModel v : selectedVideos) {
            if (v.path != null) starredPaths.remove(v.path);
        }
        saveStarredSet();
        allVideos.removeAll(selectedVideos);
        exitSelectionMode();
        applyFilterAndSort();
        showVidBanner("Permanently deleted!");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == Activity.RESULT_OK) {
            if (requestCode == REQ_DELETE_VIDEOS) {
                onDeleteSuccess();
            } else if (requestCode == REQ_RENAME_VIDEO && pendingRenameVideo != null) {
                performScopedVideoRename(pendingRenameVideo, pendingNewVideoName);
                pendingRenameVideo = null;
            }
        }
    }

    private void toggleSelection(VideoModel v) {
        if (selectedVideos.contains(v)) selectedVideos.remove(v);
        else selectedVideos.add(v);
        updateSelectionToolbar();
    }

    private void updateSelectionToolbar() {
        if (selectedVideos.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            layoutVidNormalBar.setVisibility(View.GONE);
            layoutVidSearchBar.setVisibility(View.GONE);
            layoutVidSelectionBar.setVisibility(View.VISIBLE);
            tvVidSelectedCount.setText(selectedVideos.size() + " selected");
            adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedVideos.clear();
        layoutVidSelectionBar.setVisibility(View.GONE);
        layoutVidNormalBar.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void toggleStarSelected() {
        int added = 0;
        for (VideoModel v : selectedVideos) {
            if (starredPaths.contains(v.path)) starredPaths.remove(v.path);
            else {
                starredPaths.add(v.path);
                added++;
            }
        }
        saveStarredSet();
        showVidBanner(added > 0 ? "Added to Starred ★" : "Removed from Starred");
        exitSelectionMode();
    }

    private void shareSelectedVideos() {
        if (selectedVideos.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (VideoModel v : selectedVideos) uris.add(v.uri);
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType("video/*");
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Share Videos"));
    }

    private String formatDuration(long millis) {
        long totalSec = millis / 1000;
        return String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60);
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    @Override
    public void onBackPressed() {
        if (isSelectionMode) {
            exitSelectionMode();
        } else if (layoutVidSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        MusicService.stateListener = null;
        thumbExecutor.shutdownNow();
    }

    static class VideoModel {
        long id, duration, size, dateModified;
        String name, folderName, path;
        Uri uri;

        VideoModel(long id, String name, String folderName, long duration, long size, String path, long dateModified, Uri uri) {
            this.id = id;
            this.name = name != null ? name : "Video.mp4";
            this.folderName = folderName;
            this.duration = duration;
            this.size = size;
            this.path = path;
            this.dateModified = dateModified;
            this.uri = uri;
        }
    }

    class VideoAdapter extends RecyclerView.Adapter<VideoAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, final int position) {
            final VideoModel video = displayedVideos.get(position);
            holder.tvAudioTitle.setText(video.name);
            holder.tvAudioMeta.setText(formatDuration(video.duration) + " • " + formatSize(video.size));

            loadVideoThumbnail(video, holder.ivAudioItemThumb);

            if (holder.ivAudioStarBadge != null) {
                holder.ivAudioStarBadge.setVisibility(starredPaths.contains(video.path) ? View.VISIBLE : View.GONE);
            }

            boolean isSelected = selectedVideos.contains(video);
            boolean isCurrentlyRunning = false;

            if (isVideoMusicServiceActive() && video.path != null) {
                VideoPlayerActivity.VideoItem bgCur = VideoMusicService.playlist.get(VideoMusicService.currentIndex);
                isCurrentlyRunning = video.path.equals(bgCur.path);
            } else if (MusicService.currentIndex >= 0 &&
                    MusicService.currentIndex < MusicService.queueList.size() &&
                    video.path != null && video.path.equals(MusicService.queueList.get(MusicService.currentIndex).path)) {
                isCurrentlyRunning = true;
            }

            if (isSelectionMode) {
                holder.ivAudioMore.setVisibility(View.GONE);
                holder.ivAudioCheck.setVisibility(View.VISIBLE);
                if (isSelected) {
                    holder.cardAudioItem.setCardBackgroundColor(Color.parseColor("#CCFBF1"));
                    holder.ivAudioCheck.setImageResource(R.drawable.ic_check_circle);
                } else {
                    holder.cardAudioItem.setCardBackgroundColor(Color.WHITE);
                    holder.ivAudioCheck.setImageResource(R.drawable.ic_uncheck_circle);
                }
            } else {
                holder.ivAudioMore.setVisibility(View.VISIBLE);
                holder.ivAudioCheck.setVisibility(View.GONE);
                if (isCurrentlyRunning) {
                    holder.cardAudioItem.setCardBackgroundColor(Color.parseColor("#CCFBF1"));
                    holder.tvAudioTitle.setTextColor(COLOR_PRIMARY_ACCENT);
                } else {
                    holder.cardAudioItem.setCardBackgroundColor(Color.WHITE);
                    holder.tvAudioTitle.setTextColor(Color.parseColor("#1F1F1F"));
                }
            }

            holder.cardAudioItem.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSelectionMode) toggleSelection(video);
                    else openVideoInPlayer(position);
                }
            });

            holder.cardAudioItem.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    toggleSelection(video);
                    return true;
                }
            });

            holder.ivAudioMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(VideosActivity.this, v);
                    popup.getMenu().add("Play");
                    popup.getMenu().add(starredPaths.contains(video.path) ? "Remove from Starred" : "Add to Starred");
                    popup.getMenu().add("Move to Safe folder");
                    popup.getMenu().add("File info");
                    popup.getMenu().add("Rename");
                    popup.getMenu().add("Share");
                    popup.getMenu().add("Delete");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem item) {
                            String choice = item.getTitle().toString();
                            if (choice.equals("Play")) {
                                openVideoInPlayer(position);
                            } else if (choice.contains("Starred")) {
                                selectedVideos.clear();
                                selectedVideos.add(video);
                                toggleStarSelected();
                            } else if (choice.equals("Move to Safe folder")) {
                                List<VideoModel> single = new ArrayList<VideoModel>();
                                single.add(video);
                                moveVideosToSafeFolder(single);
                            } else if (choice.equals("File info")) {
                                showModernFileInfoSheet(video);
                            } else if (choice.equals("Rename")) {
                                showModernRenameDialog(video);
                            } else if (choice.equals("Share")) {
                                selectedVideos.clear();
                                selectedVideos.add(video);
                                shareSelectedVideos();
                                selectedVideos.clear();
                            } else if (choice.equals("Delete")) {
                                List<VideoModel> single = new ArrayList<VideoModel>();
                                single.add(video);
                                showModernDeleteDialog(single);
                            }
                            return true;
                        }
                    });
                    popup.show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return displayedVideos.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            MaterialCardView cardAudioItem;
            ImageView ivAudioItemThumb, ivAudioStarBadge, ivAudioMore, ivAudioCheck;
            TextView tvAudioTitle, tvAudioMeta;

            ViewHolder(View itemView) {
                super(itemView);
                cardAudioItem = itemView.findViewById(R.id.cardAudioItem);
                ivAudioItemThumb = itemView.findViewById(R.id.ivAudioItemThumb);
                ivAudioStarBadge = itemView.findViewById(R.id.ivAudioStarBadge);
                tvAudioTitle = itemView.findViewById(R.id.tvAudioTitle);
                tvAudioMeta = itemView.findViewById(R.id.tvAudioMeta);
                ivAudioMore = itemView.findViewById(R.id.ivAudioMore);
                ivAudioCheck = itemView.findViewById(R.id.ivAudioCheck);
            }
        }
    }


    @Override
    public boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult) {
        if ("back".equals(cmd)) {
            finish();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "পিছনে যাওয়া হয়েছে।", speakResult);
            return true;
        }
        if ("scroll".equals(cmd)) {
            if (recyclerVideos != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerVideos.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedVideos.clear();
            selectedVideos.addAll(displayedVideos);
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedVideos.size() + "টি ভিডিও সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedVideos.size());
            String itemName = intent != null ? intent.getStringExtra("item_name") : null;
            selectedVideos.clear();
            if (!idxs.isEmpty()) {
                for (int pos : idxs) selectedVideos.add(displayedVideos.get(pos));
            } else if (itemName != null && !itemName.trim().isEmpty()) {
                String q = itemName.trim().toLowerCase(Locale.US);
                for (VideoModel v : displayedVideos) {
                    if (v.name != null && v.name.toLowerCase(Locale.US).contains(q)) {
                        selectedVideos.add(v);
                    }
                }
            }
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedVideos.size() + "টি ভিডিও সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedVideos.size());
            int hit = -1;
            if (!idxs.isEmpty()) {
                hit = idxs.get(0);
            } else if (intent != null && intent.getStringExtra("item_name") != null) {
                String q = intent.getStringExtra("item_name").trim().toLowerCase(Locale.US);
                for (int i = 0; i < displayedVideos.size(); i++) {
                    if (displayedVideos.get(i).name != null && displayedVideos.get(i).name.toLowerCase(Locale.US).contains(q)) {
                        hit = i;
                        break;
                    }
                }
            }
            if (hit >= 0) {
                openVideoInPlayer(hit);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), displayedVideos.get(hit).name + " চালানো হচ্ছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("rename_item".equals(cmd)) {
            VideoModel target = !selectedVideos.isEmpty() ? selectedVideos.iterator().next() : null;
            if (target == null) {
                java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedVideos.size());
                if (!idxs.isEmpty()) target = displayedVideos.get(idxs.get(0));
            }
            if (target == null) return false;
            String newName = intent != null ? intent.getStringExtra("new_name") : null;
            if (newName != null && !newName.trim().isEmpty()) {
                performScopedVideoRename(target, newName.trim());
                exitSelectionMode();
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম সম্পন্ন হয়েছে: " + newName.trim(), speakResult);
                return true;
            }
            showModernRenameDialog(target);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedVideos.isEmpty()) return false;
            showModernDeleteDialog(new ArrayList<VideoModel>(selectedVideos));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ভিডিও ডিলিট ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("share_selected".equals(cmd)) {
            if (selectedVideos.isEmpty()) return false;
            shareSelectedVideos();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "শেয়ার অপশন খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            if (selectedVideos.isEmpty()) return false;
            toggleStarSelected();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Starred আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (selectedVideos.isEmpty()) return false;
            moveVideosToSafeFolder(new ArrayList<VideoModel>(selectedVideos));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ভিডিও Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Videos: মোট ").append(displayedVideos.size()).append("টি ভিডিও");
        if (!selectedVideos.isEmpty()) sb.append(", সিলেক্টেড ").append(selectedVideos.size()).append("টি");
        sb.append("। তালিকা: ");
        int lim = Math.min(12, displayedVideos.size());
        for (int i = 0; i < lim; i++) {
            sb.append(i + 1).append(". ").append(displayedVideos.get(i).name).append("; ");
        }
        return sb.toString();
    }

}