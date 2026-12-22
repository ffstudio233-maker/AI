package com.ai.app.my;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.media.RingtoneManager;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class StarredActivity extends AppCompatActivity implements Music2Service.OnMusic2StateListener, NexFileCommandBus.DirectUiController {

    private static final int COLOR_PRIMARY_ACCENT = Color.parseColor("#0D9488");
    private static final int COLOR_SECONDARY_ACCENT = Color.parseColor("#6366F1");
    private static final int COLOR_DANGER_ACCENT = Color.parseColor("#E11D48");

    private static final int REQ_DELETE_PERMISSION = 301;
    private static final int REQ_RENAME_PERMISSION = 302;
    private static final int REQ_INSTALL_UNKNOWN_APPS = 303;

    private static final Set<String> CODE_AND_TEXT_EXTENSIONS = new HashSet<String>(Arrays.asList(
            ".java", ".xml", ".php", ".js", ".jsx", ".ts", ".tsx",
            ".css", ".scss", ".sass", ".less",
            ".xhtml",
            ".json", ".txt", ".text", ".md", ".markdown", ".log",
            ".py", ".c", ".cpp", ".cc", ".cxx", ".h", ".hpp",
            ".kt", ".kts", ".gradle", ".properties", ".pro",
            ".sql", ".sh", ".bat", ".cmd", ".ps1",
            ".yml", ".yaml", ".ini", ".cfg", ".conf", ".toml", ".env", ".csv"
    ));

    private LinearLayout layoutStarNormalBar, layoutStarSearchBar, layoutStarSelectionBar;
    private LinearLayout layoutEmptyStarred, layoutStarCategoryTabs;
    private TextView tvStarTotalCount, tvStarSelectedCount, tvStarBanner;
    private EditText etSearchStarred;
    private RecyclerView recyclerStarred;
    private MaterialCardView cardStarBanner;

    // Mini Player Views
    private MaterialCardView starMiniPlayerCard, cardStarMiniPlayPause;
    private ImageView ivStarMiniThumb, ivStarMiniPrev, ivStarMiniPlayPause, ivStarMiniNext;
    private TextView tvStarMiniTitle, tvStarMiniArtist;

    private List<AudioActivity.AudioModel> allStarredList = new ArrayList<AudioActivity.AudioModel>();
    private List<AudioActivity.AudioModel> displayedStarredList = new ArrayList<AudioActivity.AudioModel>();
    private Set<AudioActivity.AudioModel> selectedAudios = new HashSet<AudioActivity.AudioModel>();
    private Set<String> starredPaths = new HashSet<String>();
    private boolean isSelectionMode = false;
    private String selectedCategory = "All";
    private StarredAudioAdapter adapter;

    private LruCache<String, Bitmap> artCache = new LruCache<String, Bitmap>(80);
    private ExecutorService artExecutor = Executors.newFixedThreadPool(4);
    private ExecutorService loadExecutor = Executors.newSingleThreadExecutor();
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private TextView activeCountdownTextView;
    private AudioActivity.AudioModel pendingRenameAudio;
    private String pendingNewFileName;
    private AudioActivity.AudioModel pendingInstallApkAudio;

    // Full Screen Player Views
    private Dialog fullDialog;
    private LinearLayout fullRootLayout;
    private SeekBar fullSeekBar;
    private TextView tvFullCurrentTime, tvFullTotalTime, tvFullTitle, tvFullArtist, tvNowPlayingLabel, tvVolumeBadge;
    private ImageView ivFullPlayPause, ivFullArt, ivFullDown, ivFullMore, ivFullPrev, ivFullNext;

    private final Runnable hideBannerRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardStarBanner != null) cardStarBanner.setVisibility(View.GONE);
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

        setContentView(R.layout.starred);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        startService(new Intent(this, MusicService.class));
        startService(new Intent(this, Music2Service.class));

        Music2Service.stateListener = this;
        loadStarredSet();
        initViews();
        attachStarBanner();
        setupListeners();
        loadAllStarredFiles();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        Music2Service.stateListener = this;
        loadStarredSet();
        loadAllStarredFiles();
        syncMiniPlayerWithService();
    }

    private String normalizeFileKey(File f) {
        if (f == null) return "";
        try {
            return f.getCanonicalPath();
        } catch (Exception e) {
            return f.getAbsolutePath();
        }
    }

    private boolean isImageFileName(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.US);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")
                || lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".svg");
    }

    private boolean isHtmlFileName(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.US);
        return lower.endsWith(".html") || lower.endsWith(".htm");
    }

    private boolean isApkFileName(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.US);
        return lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".xapk");
    }

    private boolean isCodeOrTextFile(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase(Locale.US);
        int dotIdx = lower.lastIndexOf('.');
        if (dotIdx < 0) return false;
        String ext = lower.substring(dotIdx);
        return CODE_AND_TEXT_EXTENSIONS.contains(ext);
    }

    private AudioActivity.AudioModel trackToAudioModel(Music2Service.TrackItem track) {
        String name = track.path != null ? new File(track.path).getName() : track.title;
        return new AudioActivity.AudioModel(
                track.path != null ? track.path.hashCode() : track.title.hashCode(),
                0,
                track.title,
                name,
                track.artist,
                track.duration,
                track.size,
                track.path,
                track.uri
        );
    }

    private void syncMiniPlayerWithService() {
        if (Music2Service.mediaPlayer != null && Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
            Music2Service.TrackItem current = Music2Service.queueList.get(Music2Service.currentIndex);
            starMiniPlayerCard.setVisibility(View.VISIBLE);
            tvStarMiniTitle.setText(current.title);
            tvStarMiniArtist.setText(current.artist);
            ivStarMiniPlayPause.setImageResource(Music2Service.mediaPlayer.isPlaying() ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
            loadMediaArtSafe(trackToAudioModel(current), ivStarMiniThumb, 10, true, false);
            adapter.notifyDataSetChanged();
            startSeekBarUpdater();
        } else {
            starMiniPlayerCard.setVisibility(View.GONE);
        }
    }

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        Set<String> rawSet = prefs.getStringSet("starred_list", new HashSet<String>());
        starredPaths = new HashSet<String>();
        for (String p : rawSet) {
            if (p != null && !p.trim().isEmpty()) {
                starredPaths.add(p.trim());
            }
        }
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", new HashSet<String>(starredPaths)).apply();
    }

    private void initViews() {
        layoutStarNormalBar = findViewById(R.id.layoutStarNormalBar);
        layoutStarSearchBar = findViewById(R.id.layoutStarSearchBar);
        layoutStarSelectionBar = findViewById(R.id.layoutStarSelectionBar);
        layoutEmptyStarred = findViewById(R.id.layoutEmptyStarred);
        layoutStarCategoryTabs = findViewById(R.id.layoutStarCategoryTabs);

        tvStarTotalCount = findViewById(R.id.tvStarTotalCount);
        tvStarSelectedCount = findViewById(R.id.tvStarSelectedCount);
        etSearchStarred = findViewById(R.id.etSearchStarred);
        recyclerStarred = findViewById(R.id.recyclerStarred);

        starMiniPlayerCard = findViewById(R.id.starMiniPlayerCard);
        cardStarMiniPlayPause = findViewById(R.id.cardStarMiniPlayPause);
        ivStarMiniThumb = findViewById(R.id.ivStarMiniThumb);
        ivStarMiniPrev = findViewById(R.id.ivStarMiniPrev);
        ivStarMiniPlayPause = findViewById(R.id.ivStarMiniPlayPause);
        ivStarMiniNext = findViewById(R.id.ivStarMiniNext);
        tvStarMiniTitle = findViewById(R.id.tvStarMiniTitle);
        tvStarMiniArtist = findViewById(R.id.tvStarMiniArtist);

        tvStarMiniTitle.setSelected(true);
        recyclerStarred.setLayoutManager(new LinearLayoutManager(this));
        adapter = new StarredAudioAdapter();
        recyclerStarred.setAdapter(adapter);
    }

    private void attachStarBanner() {
        ViewGroup contentParent = (ViewGroup) findViewById(android.R.id.content);
        if (contentParent == null || contentParent.getChildCount() == 0) return;
        View rootChild = contentParent.getChildAt(0);
        if (!(rootChild instanceof RelativeLayout)) return;
        RelativeLayout relRoot = (RelativeLayout) rootChild;

        cardStarBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.setMargins(36, 0, 36, 160);
        cardStarBanner.setLayoutParams(lp);
        cardStarBanner.setRadius(24f);
        cardStarBanner.setCardElevation(8f);
        cardStarBanner.setCardBackgroundColor(Color.parseColor("#2B2F3A"));
        cardStarBanner.setVisibility(View.GONE);

        tvStarBanner = new TextView(this);
        tvStarBanner.setTextColor(Color.WHITE);
        tvStarBanner.setTextSize(13);
        tvStarBanner.setTypeface(null, Typeface.BOLD);
        tvStarBanner.setPadding(36, 22, 36, 22);
        cardStarBanner.addView(tvStarBanner);

        relRoot.addView(cardStarBanner);
    }

    private void showStarBanner(String text) {
        if (cardStarBanner == null || tvStarBanner == null) {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            return;
        }
        tvStarBanner.setText(text);
        cardStarBanner.setVisibility(View.VISIBLE);
        cardStarBanner.removeCallbacks(hideBannerRunnable);
        cardStarBanner.postDelayed(hideBannerRunnable, 2800);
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

    private Dialog createModernDialog() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return dlg;
    }

    private LinearLayout createModernDialogBox(Dialog dlg, String title) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(52f);
        card.setCardElevation(14f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 40);
        box.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        box.addView(tvTitle);

        card.addView(box);
        dlg.setContentView(card);
        return box;
    }

    private void setupListeners() {
        findViewById(R.id.ivStarBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        findViewById(R.id.ivStarSearch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                layoutStarNormalBar.setVisibility(View.GONE);
                layoutStarSearchBar.setVisibility(View.VISIBLE);
                etSearchStarred.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(etSearchStarred, InputMethodManager.SHOW_IMPLICIT);
            }
        });

        findViewById(R.id.ivCloseStarSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        findViewById(R.id.ivClearStarSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        findViewById(R.id.ivStarNormalMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(StarredActivity.this, v);
                popup.getMenu().add("Select all");
                popup.getMenu().add("Unstar all");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String title = item.getTitle().toString();
                        if (title.equals("Select all")) {
                            selectedAudios.clear();
                            selectedAudios.addAll(displayedStarredList);
                            isSelectionMode = true;
                            layoutStarNormalBar.setVisibility(View.GONE);
                            layoutStarSelectionBar.setVisibility(View.VISIBLE);
                            tvStarSelectedCount.setText(selectedAudios.size() + " selected");
                            adapter.notifyDataSetChanged();
                        } else if (title.equals("Unstar all")) {
                            starredPaths.clear();
                            saveStarredSet();
                            loadAllStarredFiles();
                            showStarBanner("All items unstarred");
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        findViewById(R.id.ivCloseStarSelection).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitSelectionMode(); }
        });

        findViewById(R.id.ivStarSelUnstar).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { removeSelectedFromStarred(); }
        });

        findViewById(R.id.ivStarSelShare).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareSelectedAudios(); }
        });

        findViewById(R.id.ivStarSelDelete).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmAndDeleteSelected(); }
        });

        findViewById(R.id.ivStarSelMore).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSelectionMoreOptions(v); }
        });

        etSearchStarred.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filterStarredAudio(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });

        cardStarMiniPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); }
        });

        ivStarMiniNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playNextSong(); }
        });

        ivStarMiniPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPrevSong(); }
        });

        starMiniPlayerCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Music2Service.queueList.isEmpty() || Music2Service.currentIndex < 0) return;
                Music2Service.TrackItem cur = Music2Service.queueList.get(Music2Service.currentIndex);
                String fileName = cur.path != null ? new File(cur.path).getName() : cur.title;
                String lower = fileName != null ? fileName.toLowerCase(Locale.US) : "";

                if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm")) {
                    List<VideoPlayerActivity.VideoItem> restoredPlaylist = new ArrayList<VideoPlayerActivity.VideoItem>();
                    for (Music2Service.TrackItem t : Music2Service.queueList) {
                        String tName = t.path != null ? new File(t.path).getName() : t.title;
                        VideoPlayerActivity.VideoItem vi = new VideoPlayerActivity.VideoItem(tName, t.path, t.uri);
                        vi.durationMs = t.duration;
                        restoredPlaylist.add(vi);
                    }
                    VideoPlayerActivity.activePlaylist = restoredPlaylist;
                    VideoPlayerActivity.currentVideoIndex = Music2Service.currentIndex;
                    VideoPlayerActivity.playlistSourceName = "Starred";
                    startActivity(new Intent(StarredActivity.this, VideoPlayerActivity.class));
                } else {
                    startActivity(new Intent(StarredActivity.this, AudioPlayerActivity.class));
                }
            }
        });
    }

    private void closeSearchBar() {
        etSearchStarred.setText("");
        layoutStarSearchBar.setVisibility(View.GONE);
        layoutStarNormalBar.setVisibility(View.VISIBLE);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etSearchStarred.getWindowToken(), 0);
        filterStarredAudio("");
    }

    private String detectCategoryByName(String fileName) {
        String lower = fileName.toLowerCase(Locale.US);
        if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm")) {
            return "Videos";
        } else if (isImageFileName(lower)) {
            return "Images";
        } else if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") || lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".flac")) {
            return "Audio";
        } else if (lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z") || lower.endsWith(".tar") || lower.endsWith(".gz")) {
            return "Archives";
        } else if (isApkFileName(lower)) {
            return "Apps";
        } else if (lower.endsWith(".pdf") || lower.endsWith(".doc") || lower.endsWith(".docx") || lower.endsWith(".txt")
                || lower.endsWith(".xls") || lower.endsWith(".xlsx") || lower.endsWith(".ppt") || isHtmlFileName(lower)) {
            return "Documents";
        } else if (isCodeOrTextFile(lower)) {
            return "Documents";
        }
        return "Other";
    }

    private void loadAllStarredFiles() {
        final Set<String> snapshotPaths = new HashSet<String>(starredPaths);
        loadExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<AudioActivity.AudioModel> builtList = new ArrayList<AudioActivity.AudioModel>();
                final Set<String> missingPaths = new HashSet<String>();
                Map<String, File> uniqueFilesByCanonicalPath = new LinkedHashMap<String, File>();

                for (String path : snapshotPaths) {
                    if (path == null || path.trim().isEmpty()) continue;
                    File f = new File(path);
                    if (f.exists() && f.isFile()) {
                        String canonKey = normalizeFileKey(f);
                        if (!uniqueFilesByCanonicalPath.containsKey(canonKey)) {
                            uniqueFilesByCanonicalPath.put(canonKey, f);
                        }
                    } else {
                        missingPaths.add(path);
                    }
                }

                List<File> foundFiles = new ArrayList<File>(uniqueFilesByCanonicalPath.values());
                Collections.sort(foundFiles, new Comparator<File>() {
                    @Override
                    public int compare(File o1, File o2) {
                        return Long.compare(o2.lastModified(), o1.lastModified());
                    }
                });

                for (File f : foundFiles) {
                    String path = f.getAbsolutePath();
                    String cat = detectCategoryByName(f.getName());
                    long dur = 0;
                    if (cat.equals("Videos") || cat.equals("Audio")) {
                        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                        try {
                            mmr.setDataSource(path);
                            String dStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                            if (dStr != null) dur = Long.parseLong(dStr);
                        } catch (Exception ignored) {
                        } finally {
                            try { mmr.release(); } catch (Exception ignored) {}
                        }
                    }
                    String cleanTitle = f.getName().replaceFirst("[.][^.]+$", "");
                    builtList.add(new AudioActivity.AudioModel(
                            path.hashCode(), 0, cleanTitle, f.getName(), cat, dur, f.length(), path, Uri.fromFile(f)
                    ));
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!missingPaths.isEmpty()) {
                            starredPaths.removeAll(missingPaths);
                            saveStarredSet();
                        }
                        allStarredList.clear();
                        allStarredList.addAll(builtList);
                        buildCategoryTabs();
                        filterStarredAudio(etSearchStarred.getText().toString());
                        syncMiniPlayerWithService();
                    }
                });
            }
        });
    }

    private void buildCategoryTabs() {
        layoutStarCategoryTabs.removeAllViews();
        String[] cats = {"All", "Videos", "Images", "Audio", "Archives", "Apps", "Documents"};

        for (final String cat : cats) {
            int count = 0;
            if (cat.equals("All")) {
                count = allStarredList.size();
            } else {
                for (AudioActivity.AudioModel item : allStarredList) {
                    if (cat.equals(item.artist)) count++;
                }
            }
            if (!cat.equals("All") && count == 0) continue;

            TextView tab = new TextView(this);
            tab.setText(cat + " (" + count + ")");
            tab.setTextSize(13);
            tab.setPadding(28, 14, 28, 14);
            tab.setGravity(Gravity.CENTER);
            tab.setTag(cat);

            boolean isSel = cat.equals(selectedCategory);
            tab.setTextColor(isSel ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
            tab.setTypeface(null, isSel ? Typeface.BOLD : Typeface.NORMAL);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCategory = cat;
                    for (int i = 0; i < layoutStarCategoryTabs.getChildCount(); i++) {
                        TextView ch = (TextView) layoutStarCategoryTabs.getChildAt(i);
                        boolean active = cat.equals(ch.getTag());
                        ch.setTextColor(active ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
                        ch.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
                    }
                    filterStarredAudio(etSearchStarred.getText().toString());
                }
            });
            layoutStarCategoryTabs.addView(tab);
        }
    }

    private void updateEmptyAndCountUI() {
        tvStarTotalCount.setText(displayedStarredList.size() + " files");
        layoutEmptyStarred.setVisibility(displayedStarredList.isEmpty() ? View.VISIBLE : View.GONE);
        recyclerStarred.setVisibility(displayedStarredList.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void filterStarredAudio(String query) {
        displayedStarredList.clear();
        String q = query.toLowerCase().trim();
        Set<String> seenKeys = new HashSet<String>();

        for (AudioActivity.AudioModel item : allStarredList) {
            String dedupKey = item.path != null ? normalizeFileKey(new File(item.path)) : String.valueOf(item.id);
            if (seenKeys.contains(dedupKey)) continue;
            seenKeys.add(dedupKey);

            boolean matchesCat = selectedCategory.equals("All") || selectedCategory.equals(item.artist);
            boolean matchesQuery = q.isEmpty() || item.title.toLowerCase().contains(q) || item.displayName.toLowerCase().contains(q);
            if (matchesCat && matchesQuery) {
                displayedStarredList.add(item);
            }
        }
        updateEmptyAndCountUI();
        adapter.notifyDataSetChanged();
    }

    private void openStarredItem(AudioActivity.AudioModel item, int position) {
        String nameToCheck = item.displayName != null ? item.displayName : item.title;
        String cat = item.artist != null ? item.artist : detectCategoryByName(nameToCheck != null ? nameToCheck : "");

        if ("Images".equals(cat) || isImageFileName(nameToCheck)) {
            List<ImageViewerActivity.ImageItem> viewerList = new ArrayList<ImageViewerActivity.ImageItem>();
            Set<String> seenImgKeys = new HashSet<String>();
            int targetIdx = 0;

            for (AudioActivity.AudioModel m : displayedStarredList) {
                String mName = m.displayName != null ? m.displayName : m.title;
                String mCat = m.artist != null ? m.artist : detectCategoryByName(mName != null ? mName : "");
                if ("Images".equals(mCat) || isImageFileName(mName)) {
                    String imgKey = m.path != null ? normalizeFileKey(new File(m.path)) : String.valueOf(m.id);
                    if (seenImgKeys.contains(imgKey)) continue;
                    seenImgKeys.add(imgKey);

                    String itemKey = item.path != null ? normalizeFileKey(new File(item.path)) : String.valueOf(item.id);
                    if (imgKey.equals(itemKey)) {
                        targetIdx = viewerList.size();
                    }

                    File f = m.path != null ? new File(m.path) : null;
                    long modMs = (f != null && f.exists()) ? f.lastModified() : System.currentTimeMillis();
                    viewerList.add(new ImageViewerActivity.ImageItem(
                            m.displayName != null ? m.displayName : m.title,
                            m.path,
                            m.uri,
                            m.size,
                            modMs
                    ));
                }
            }

            if (!viewerList.isEmpty()) {
                ImageViewerActivity.activeImageList = viewerList;
                ImageViewerActivity.currentImageIndex = Math.max(0, Math.min(targetIdx, viewerList.size() - 1));
                ImageViewerActivity.imageSourceName = "Starred Images";
                startActivity(new Intent(this, ImageViewerActivity.class));
                return;
            }
        }

        if (cat.equals("Videos")) {
            List<VideoPlayerActivity.VideoItem> vidPlaylist = new ArrayList<VideoPlayerActivity.VideoItem>();
            Set<String> seenVidKeys = new HashSet<String>();
            int targetIdx = 0;
            for (AudioActivity.AudioModel m : displayedStarredList) {
                if ("Videos".equals(m.artist)) {
                    String vidKey = m.path != null ? normalizeFileKey(new File(m.path)) : String.valueOf(m.id);
                    if (seenVidKeys.contains(vidKey)) continue;
                    seenVidKeys.add(vidKey);

                    if (m.path != null && m.path.equals(item.path)) {
                        targetIdx = vidPlaylist.size();
                    }
                    VideoPlayerActivity.VideoItem vi = new VideoPlayerActivity.VideoItem(m.displayName, m.path, m.uri);
                    vi.durationMs = m.duration;
                    vidPlaylist.add(vi);
                }
            }
            VideoPlayerActivity.activePlaylist = vidPlaylist;
            VideoPlayerActivity.currentVideoIndex = targetIdx;
            VideoPlayerActivity.playlistSourceName = "Starred Videos";
            startActivity(new Intent(this, VideoPlayerActivity.class));
            return;
        }

        if (cat.equals("Audio")) {
            startService(new Intent(this, Music2Service.class));
            List<Music2Service.TrackItem> trackPlaylist = new ArrayList<Music2Service.TrackItem>();
            Set<String> seenAudKeys = new HashSet<String>();
            int targetIdx = 0;
            for (AudioActivity.AudioModel m : displayedStarredList) {
                if ("Audio".equals(m.artist)) {
                    String audKey = m.path != null ? normalizeFileKey(new File(m.path)) : String.valueOf(m.id);
                    if (seenAudKeys.contains(audKey)) continue;
                    seenAudKeys.add(audKey);

                    if (m.path != null && m.path.equals(item.path)) {
                        targetIdx = trackPlaylist.size();
                    }
                    trackPlaylist.add(new Music2Service.TrackItem(
                            m.title, "Starred", m.path, m.uri, m.duration, m.size
                    ));
                }
            }
            Music2Service.queueList.clear();
            Music2Service.queueList.addAll(trackPlaylist);
            Music2Service.currentIndex = targetIdx;
            Music2Service.sourceTitle = "STARRED";
            final int playIdx = targetIdx;
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (Music2Service.instance != null) Music2Service.instance.playAtIndex(playIdx);
                }
            }, 250);
            startActivity(new Intent(this, AudioPlayerActivity.class));
            return;
        }

        if (item.path != null && nameToCheck != null && nameToCheck.toLowerCase(Locale.US).endsWith(".pdf")) {
            Intent pdfIntent = new Intent(this, PdfViewerActivity.class);
            pdfIntent.putExtra(PdfViewerActivity.EXTRA_FILE_PATH, item.path);
            startActivity(pdfIntent);
            return;
        }

        if (item.path != null && nameToCheck != null && isHtmlFileName(nameToCheck)) {
            Intent htmlIntent = new Intent(this, HtmlViewerActivity.class);
            htmlIntent.putExtra(HtmlViewerActivity.EXTRA_FILE_PATH, item.path);
            startActivity(htmlIntent);
            return;
        }

        if (item.path != null && nameToCheck != null && isApkFileName(nameToCheck)) {
            installApkFile(item);
            return;
        }

        if (item.path != null && nameToCheck != null && isCodeOrTextFile(nameToCheck)) {
            Intent editorIntent = new Intent(this, CodeEditorActivity.class);
            editorIntent.putExtra(CodeEditorActivity.EXTRA_FILE_PATH, item.path);
            startActivity(editorIntent);
            return;
        }

        openWithExternalApp(item);
    }

    private void installApkFile(AudioActivity.AudioModel apkItem) {
        if (apkItem == null || apkItem.path == null) {
            Toast.makeText(this, "APK file not found", Toast.LENGTH_SHORT).show();
            return;
        }
        File apkFile = new File(apkItem.path);
        if (!apkFile.exists()) {
            Toast.makeText(this, "APK file does not exist", Toast.LENGTH_SHORT).show();
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!getPackageManager().canRequestPackageInstalls()) {
                pendingInstallApkAudio = apkItem;
                Toast.makeText(this, "Allow 'Install unknown apps' permission to install APK", Toast.LENGTH_LONG).show();
                try {
                    Intent allowIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                    allowIntent.setData(Uri.parse("package:" + getPackageName()));
                    startActivityForResult(allowIntent, REQ_INSTALL_UNKNOWN_APPS);
                } catch (Exception e) {
                    Toast.makeText(this, "Please enable unknown app installs in Settings", Toast.LENGTH_SHORT).show();
                }
                return;
            }
        }

        try {
            Uri apkUri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", apkFile)
                    : Uri.fromFile(apkFile);

            Intent installIntent = new Intent(Intent.ACTION_VIEW);
            installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                installIntent.setClipData(ClipData.newRawUri("APK", apkUri));
            }
            startActivity(installIntent);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to launch APK installer: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    public void togglePlayPause() {
        if (Music2Service.instance != null) Music2Service.instance.togglePlayPause();
    }

    public void playNextSong() {
        if (Music2Service.instance != null) Music2Service.instance.playNext();
    }

    public void playPrevSong() {
        if (Music2Service.instance != null) Music2Service.instance.playPrevious();
    }

    @Override
    public void onTrackChanged(int index) {
        if (index < 0 || index >= Music2Service.queueList.size()) return;
        Music2Service.TrackItem track = Music2Service.queueList.get(index);
        AudioActivity.AudioModel audio = trackToAudioModel(track);

        starMiniPlayerCard.setVisibility(View.VISIBLE);
        tvStarMiniTitle.setText(track.title);
        tvStarMiniArtist.setText(track.artist);
        ivStarMiniPlayPause.setImageResource(Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying() ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        loadMediaArtSafe(audio, ivStarMiniThumb, 10, true, false);

        if (fullDialog != null && fullDialog.isShowing()) {
            if (tvFullTitle != null) tvFullTitle.setText(track.title);
            if (tvFullArtist != null) tvFullArtist.setText(track.artist);
            if (ivFullPlayPause != null) ivFullPlayPause.setImageResource(Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying() ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
            if (ivFullArt != null) loadMediaArtSafe(audio, ivFullArt, 48, true, true);
            if (fullSeekBar != null && Music2Service.mediaPlayer != null) {
                fullSeekBar.setMax(Music2Service.mediaPlayer.getDuration());
                tvFullTotalTime.setText(formatDuration(Music2Service.mediaPlayer.getDuration()));
            }
        }
        adapter.notifyDataSetChanged();
        startSeekBarUpdater();
    }

    @Override
    public void onPlayStateChanged(boolean isPlaying) {
        ivStarMiniPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        if (ivFullPlayPause != null) {
            ivFullPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
            ivFullPlayPause.setColorFilter(Color.parseColor("#181C2E"), PorterDuff.Mode.SRC_IN);
        }
        if (isPlaying) startSeekBarUpdater();
    }

    @Override
    public void onSleepTick(long millisLeft) {
        if (activeCountdownTextView != null) {
            activeCountdownTextView.setText(formatHMS(millisLeft));
        }
    }

    @Override
    public void onSleepFinished() {
        activeCountdownTextView = null;
        showStarBanner("Sleep timer finished. Playback stopped.");
    }

    private void startSeekBarUpdater() {
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying()) {
                    if (fullSeekBar != null && tvFullCurrentTime != null) {
                        int pos = Music2Service.mediaPlayer.getCurrentPosition();
                        fullSeekBar.setProgress(pos);
                        tvFullCurrentTime.setText(formatDuration(pos));
                    }
                    mainHandler.postDelayed(this, 500);
                }
            }
        }, 500);
    }

    private Bitmap drawableToBitmap(Drawable drawable) {
        if (drawable == null) return null;
        if (drawable instanceof BitmapDrawable) {
            BitmapDrawable bd = (BitmapDrawable) drawable;
            if (bd.getBitmap() != null) return bd.getBitmap();
        }
        int w = drawable.getIntrinsicWidth() > 0 ? drawable.getIntrinsicWidth() : 160;
        int h = drawable.getIntrinsicHeight() > 0 ? drawable.getIntrinsicHeight() : 160;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);
        return bmp;
    }

    private Bitmap extractApkIconBitmap(String apkPath) {
        try {
            PackageManager pm = getPackageManager();
            PackageInfo pkgInfo = pm.getPackageArchiveInfo(apkPath, 0);
            if (pkgInfo != null && pkgInfo.applicationInfo != null) {
                pkgInfo.applicationInfo.sourceDir = apkPath;
                pkgInfo.applicationInfo.publicSourceDir = apkPath;
                Drawable iconDrawable = pkgInfo.applicationInfo.loadIcon(pm);
                return drawableToBitmap(iconDrawable);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void loadMediaArtSafe(final AudioActivity.AudioModel audio, final ImageView imageView, final int fallbackPaddingDp, final boolean isWhiteFallback, final boolean updatePlayerTheme) {
        final String key = audio.path != null ? normalizeFileKey(new File(audio.path)) : String.valueOf(audio.id);
        imageView.setTag(key);

        Bitmap cached = artCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            applyBitmapToView(imageView, cached);
            if (updatePlayerTheme) applyDynamicThemeFromBitmap(cached);
            return;
        }

        applyCategoryFallbackIcon(imageView, audio.artist, fallbackPaddingDp, isWhiteFallback);
        if (updatePlayerTheme) applyDynamicThemeFromBitmap(null);

        boolean isApk = audio.displayName != null && audio.displayName.toLowerCase(Locale.US).endsWith(".apk");
        if (!"Images".equals(audio.artist) && !"Videos".equals(audio.artist) && !"Audio".equals(audio.artist) && !isApk) {
            return;
        }

        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = null;
                try {
                    bitmap = extractMediaThumbnail(audio);
                } catch (Throwable t) {
                    bitmap = null;
                }
                if (bitmap != null && !bitmap.isRecycled()) {
                    artCache.put(key, bitmap);
                    final Bitmap finalBmp = bitmap;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (key.equals(imageView.getTag()) && !finalBmp.isRecycled()) {
                                applyBitmapToView(imageView, finalBmp);
                                if (updatePlayerTheme) applyDynamicThemeFromBitmap(finalBmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private Bitmap extractMediaThumbnail(AudioActivity.AudioModel audio) {
        String lower = audio.displayName != null ? audio.displayName.toLowerCase(Locale.US) : "";
        if (lower.endsWith(".apk") && audio.path != null) {
            return extractApkIconBitmap(audio.path);
        }
        String cat = audio.artist != null ? audio.artist : "";
        if ("Images".equals(cat) && audio.path != null && !lower.endsWith(".svg")) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(audio.path, bounds);
            int sample = 4;
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
                sample = Math.max(4, maxDim / 300);
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(audio.path, opts);
        }
        if ("Videos".equals(cat) && audio.path != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    return ThumbnailUtils.createVideoThumbnail(new File(audio.path), new Size(260, 260), null);
                } catch (Throwable ignored) {}
            }
            return ThumbnailUtils.createVideoThumbnail(audio.path, MediaStore.Video.Thumbnails.MINI_KIND);
        }
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            if (audio.path != null) retriever.setDataSource(audio.path);
            else retriever.setDataSource(this, audio.uri);
            byte[] art = retriever.getEmbeddedPicture();
            if (art != null) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 2;
                opts.inPreferredConfig = Bitmap.Config.RGB_565;
                return BitmapFactory.decodeByteArray(art, 0, art.length, opts);
            }
        } catch (Throwable ignored) {
        } finally {
            try { retriever.release(); } catch (Throwable ignored) {}
        }
        return null;
    }

    private void applyBitmapToView(ImageView imageView, Bitmap bitmap) {
        imageView.clearColorFilter();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            imageView.setImageTintList(null);
        }
        imageView.setPadding(0, 0, 0, 0);
        imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imageView.setImageBitmap(bitmap);
    }

    private void applyCategoryFallbackIcon(ImageView imageView, String category, int paddingDp, boolean isWhiteFallback) {
        int px = (int) (paddingDp * getResources().getDisplayMetrics().density);
        imageView.setPadding(px, px, px, px);
        imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);

        if ("Videos".equals(category)) {
            imageView.setImageResource(R.drawable.ic_video);
            imageView.setColorFilter(isWhiteFallback ? Color.WHITE : Color.parseColor("#D93025"), PorterDuff.Mode.SRC_IN);
        } else if ("Images".equals(category)) {
            imageView.setImageResource(R.drawable.ic_image);
            imageView.setColorFilter(isWhiteFallback ? Color.WHITE : COLOR_PRIMARY_ACCENT, PorterDuff.Mode.SRC_IN);
        } else if ("Apps".equals(category)) {
            imageView.setImageResource(R.drawable.ic_apps);
            imageView.setColorFilter(isWhiteFallback ? Color.WHITE : Color.parseColor("#188038"), PorterDuff.Mode.SRC_IN);
        } else if ("Archives".equals(category) || "Documents".equals(category)) {
            imageView.setImageResource(R.drawable.ic_file_doc);
            imageView.setColorFilter(isWhiteFallback ? Color.WHITE : COLOR_PRIMARY_ACCENT, PorterDuff.Mode.SRC_IN);
        } else {
            imageView.setImageResource(R.drawable.ic_audio);
            imageView.setColorFilter(isWhiteFallback ? Color.WHITE : COLOR_SECONDARY_ACCENT, PorterDuff.Mode.SRC_IN);
        }
    }

    private void applyDynamicThemeFromBitmap(Bitmap bitmap) {
        if (fullDialog == null || !fullDialog.isShowing() || fullRootLayout == null) return;
        int bgColor = Color.parseColor("#181C2E");
        if (bitmap != null && !bitmap.isRecycled()) {
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 1, 1, true);
            int pixel = scaled.getPixel(0, 0);
            float[] hsv = new float[3];
            Color.colorToHSV(pixel, hsv);
            hsv[1] = Math.min(hsv[1] + 0.15f, 0.85f);
            hsv[2] = Math.min(Math.max(hsv[2] * 0.55f, 0.16f), 0.42f);
            bgColor = Color.HSVToColor(hsv);
        }
        fullRootLayout.setBackgroundColor(bgColor);
        Window window = fullDialog.getWindow();
        if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(bgColor);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.getDecorView().setSystemUiVisibility(0);
            }
        }
    }

    private void openFullScreenPlayer() {
        fullDialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar);
        final Music2Service.TrackItem track = Music2Service.queueList.get(Music2Service.currentIndex);
        final AudioActivity.AudioModel audio = trackToAudioModel(track);

        fullRootLayout = new LinearLayout(this);
        fullRootLayout.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fullRootLayout.setOrientation(LinearLayout.VERTICAL);
        fullRootLayout.setBackgroundColor(Color.parseColor("#181C2E"));
        fullRootLayout.setPadding(48, 32, 48, 48);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        ivFullDown = new ImageView(this);
        ivFullDown.setImageResource(R.drawable.ic_back_modern);
        ivFullDown.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivFullDown.setRotation(-90f);
        ivFullDown.setPadding(20, 20, 20, 20);
        ivFullDown.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { fullDialog.dismiss(); }
        });

        tvNowPlayingLabel = new TextView(this);
        tvNowPlayingLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvNowPlayingLabel.setText("STARRED PLAYLIST");
        tvNowPlayingLabel.setGravity(Gravity.CENTER);
        tvNowPlayingLabel.setTextColor(Color.parseColor("#D0D5DD"));
        tvNowPlayingLabel.setTextSize(13);

        ivFullMore = new ImageView(this);
        ivFullMore.setImageResource(R.drawable.ic_more_vert);
        ivFullMore.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivFullMore.setPadding(20, 20, 20, 20);
        ivFullMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final Music2Service.TrackItem currentTrack = Music2Service.queueList.get(Music2Service.currentIndex);
                final AudioActivity.AudioModel currentAudio = trackToAudioModel(currentTrack);
                PopupMenu popup = new PopupMenu(StarredActivity.this, v);
                popup.getMenu().add("Remove from Starred");
                popup.getMenu().add("Move to Safe folder");
                popup.getMenu().add("Open with");
                popup.getMenu().add("Set as ringtone");
                popup.getMenu().add(String.format(Locale.US, "Playback speed (%.2fx)", Music2Service.currentSpeed));
                popup.getMenu().add(Music2Service.remainingSleepMillis > 0 ? "Sleep timer (Active)" : "Sleep timer");
                popup.getMenu().add("Share");
                popup.getMenu().add("Rename");
                popup.getMenu().add("Delete");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String choice = item.getTitle().toString();
                        if (choice.equals("Remove from Starred")) {
                            selectedAudios.clear();
                            selectedAudios.add(currentAudio);
                            removeSelectedFromStarred();
                            fullDialog.dismiss();
                        } else if (choice.equals("Move to Safe folder")) {
                            List<AudioActivity.AudioModel> listToMove = new ArrayList<AudioActivity.AudioModel>();
                            listToMove.add(currentAudio);
                            moveFilesToSafeFolderWithDialog(listToMove);
                        } else if (choice.equals("Open with")) {
                            openWithExternalApp(currentAudio);
                        } else if (choice.equals("Set as ringtone")) {
                            setAudioAsRingtone(currentAudio);
                        } else if (choice.startsWith("Playback speed")) {
                            showModernPlaybackSpeedDialog();
                        } else if (choice.startsWith("Sleep timer")) {
                            showWheelSleepTimerDialog();
                        } else if (choice.equals("Share")) {
                            selectedAudios.clear();
                            selectedAudios.add(currentAudio);
                            shareSelectedAudios();
                            selectedAudios.clear();
                        } else if (choice.equals("Rename")) {
                            showRenameDialog(currentAudio);
                        } else if (choice.equals("Delete")) {
                            selectedAudios.clear();
                            selectedAudios.add(currentAudio);
                            confirmAndDeleteSelected();
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        topBar.addView(ivFullDown);
        topBar.addView(tvNowPlayingLabel);
        topBar.addView(ivFullMore);
        fullRootLayout.addView(topBar);

        LinearLayout centerBox = new LinearLayout(this);
        centerBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        centerBox.setGravity(Gravity.CENTER);
        centerBox.setOrientation(LinearLayout.VERTICAL);

        final MaterialCardView artCard = new MaterialCardView(this);
        artCard.setLayoutParams(new LinearLayout.LayoutParams(640, 640));
        artCard.setCardBackgroundColor(Color.parseColor("#2A304A"));
        artCard.setRadius(72f);
        artCard.setCardElevation(12f);

        FrameLayout artContainer = new FrameLayout(this);
        artContainer.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ivFullArt = new ImageView(this);
        ivFullArt.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        artContainer.addView(ivFullArt);

        tvVolumeBadge = new TextView(this);
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        tvVolumeBadge.setLayoutParams(badgeParams);
        tvVolumeBadge.setBackgroundColor(Color.parseColor("#B3000000"));
        tvVolumeBadge.setTextColor(Color.WHITE);
        tvVolumeBadge.setTextSize(16);
        tvVolumeBadge.setPadding(36, 18, 36, 18);
        tvVolumeBadge.setVisibility(View.GONE);
        artContainer.addView(tvVolumeBadge);

        artCard.addView(artContainer);

        final AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        artCard.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startVolume;
            int maxVolume = audioManager != null ? audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : 15;
            boolean isVerticalSwipe = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        isVerticalSwipe = false;
                        if (audioManager != null) startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float deltaX = event.getX() - downX;
                        float deltaY = downY - event.getY();
                        if (Math.abs(deltaY) > 30 && Math.abs(deltaY) > Math.abs(deltaX)) {
                            isVerticalSwipe = true;
                            if (audioManager != null && maxVolume > 0) {
                                float ratio = deltaY / v.getHeight();
                                int newVol = Math.min(maxVolume, Math.max(0, startVolume + (int) (ratio * maxVolume)));
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0);
                                int percent = (int) ((newVol / (float) maxVolume) * 100);
                                tvVolumeBadge.setText("Volume: " + percent + "%");
                                tvVolumeBadge.setVisibility(View.VISIBLE);
                            }
                        } else if (!isVerticalSwipe) {
                            artCard.setTranslationX(deltaX * 0.25f);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        tvVolumeBadge.setVisibility(View.GONE);
                        artCard.animate().translationX(0f).setDuration(150).start();
                        if (!isVerticalSwipe) {
                            float totalDeltaX = event.getX() - downX;
                            if (totalDeltaX < -120) playNextSong();
                            else if (totalDeltaX > 120) playPrevSong();
                        }
                        return true;
                }
                return false;
            }
        });

        centerBox.addView(artCard);
        fullRootLayout.addView(centerBox);

        tvFullTitle = new TextView(this);
        tvFullTitle.setText(track.title);
        tvFullTitle.setTextSize(22);
        tvFullTitle.setTextColor(Color.WHITE);
        tvFullTitle.setGravity(Gravity.CENTER);
        tvFullTitle.setMaxLines(2);
        fullRootLayout.addView(tvFullTitle);

        tvFullArtist = new TextView(this);
        tvFullArtist.setText(track.artist);
        tvFullArtist.setTextSize(15);
        tvFullArtist.setTextColor(Color.parseColor("#D0D5DD"));
        tvFullArtist.setGravity(Gravity.CENTER);
        tvFullArtist.setPadding(0, 12, 0, 48);
        fullRootLayout.addView(tvFullArtist);

        fullSeekBar = new SeekBar(this);
        fullSeekBar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        fullSeekBar.getProgressDrawable().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        fullSeekBar.getThumb().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        if (Music2Service.mediaPlayer != null) {
            fullSeekBar.setMax(Music2Service.mediaPlayer.getDuration());
            fullSeekBar.setProgress(Music2Service.mediaPlayer.getCurrentPosition());
        }
        fullSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && Music2Service.mediaPlayer != null) {
                    Music2Service.mediaPlayer.seekTo(progress);
                    tvFullCurrentTime.setText(formatDuration(progress));
                    if (Music2Service.instance != null) Music2Service.instance.updateNotification();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        fullRootLayout.addView(fullSeekBar);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setPadding(24, 12, 24, 48);
        tvFullCurrentTime = new TextView(this);
        tvFullCurrentTime.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvFullCurrentTime.setTextColor(Color.parseColor("#E4E7EC"));
        tvFullCurrentTime.setText(Music2Service.mediaPlayer != null ? formatDuration(Music2Service.mediaPlayer.getCurrentPosition()) : "00:00");

        tvFullTotalTime = new TextView(this);
        tvFullTotalTime.setTextColor(Color.parseColor("#E4E7EC"));
        tvFullTotalTime.setText(formatDuration(track.duration));
        timeRow.addView(tvFullCurrentTime);
        timeRow.addView(tvFullTotalTime);
        fullRootLayout.addView(timeRow);

        LinearLayout controlsRow = new LinearLayout(this);
        controlsRow.setOrientation(LinearLayout.HORIZONTAL);
        controlsRow.setGravity(Gravity.CENTER);
        controlsRow.setPadding(0, 0, 0, 36);

        final ImageView ivShuffle = new ImageView(this);
        ivShuffle.setImageResource(R.drawable.ic_shuffle_modern);
        ivShuffle.setPadding(28, 28, 28, 28);
        ivShuffle.setColorFilter(Music2Service.isShuffle ? Color.parseColor("#8AB4F8") : Color.parseColor("#B0B7C3"));
        ivShuffle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Music2Service.isShuffle = !Music2Service.isShuffle;
                ivShuffle.setColorFilter(Music2Service.isShuffle ? Color.parseColor("#8AB4F8") : Color.parseColor("#B0B7C3"));
            }
        });

        ivFullPrev = new ImageView(this);
        ivFullPrev.setImageResource(R.drawable.ic_prev_modern);
        ivFullPrev.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivFullPrev.setPadding(36, 28, 36, 28);
        ivFullPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPrevSong(); }
        });

        MaterialCardView playBtnCard = new MaterialCardView(this);
        playBtnCard.setCardBackgroundColor(Color.WHITE);
        playBtnCard.setRadius(60f);
        ivFullPlayPause = new ImageView(this);
        ivFullPlayPause.setImageResource(Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying() ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        ivFullPlayPause.setColorFilter(Color.parseColor("#181C2E"), PorterDuff.Mode.SRC_IN);
        ivFullPlayPause.setPadding(44, 44, 44, 44);
        playBtnCard.addView(ivFullPlayPause);
        playBtnCard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlayPause(); }
        });

        ivFullNext = new ImageView(this);
        ivFullNext.setImageResource(R.drawable.ic_next_modern);
        ivFullNext.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivFullNext.setPadding(36, 28, 36, 28);
        ivFullNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playNextSong(); }
        });

        final ImageView ivRepeat = new ImageView(this);
        ivRepeat.setImageResource(R.drawable.ic_repeat_modern);
        ivRepeat.setPadding(28, 28, 28, 28);
        ivRepeat.setColorFilter(Music2Service.isRepeat ? Color.parseColor("#8AB4F8") : Color.parseColor("#B0B7C3"));
        ivRepeat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Music2Service.isRepeat = !Music2Service.isRepeat;
                ivRepeat.setColorFilter(Music2Service.isRepeat ? Color.parseColor("#8AB4F8") : Color.parseColor("#B0B7C3"));
            }
        });

        controlsRow.addView(ivShuffle);
        controlsRow.addView(ivFullPrev);
        controlsRow.addView(playBtnCard);
        controlsRow.addView(ivFullNext);
        controlsRow.addView(ivRepeat);
        fullRootLayout.addView(controlsRow);

        fullDialog.setContentView(fullRootLayout);
        fullDialog.show();
        loadMediaArtSafe(audio, ivFullArt, 48, true, true);
    }

    private void showWheelSleepTimerDialog() {
        final Dialog timerDialog = createModernDialog();
        LinearLayout layout = createModernDialogBox(timerDialog, "Sleep Timer");
        layout.setGravity(Gravity.CENTER_HORIZONTAL);

        if (Music2Service.remainingSleepMillis > 0) {
            TextView tvStatus = new TextView(this);
            tvStatus.setText("Timer is currently running. Cancel it first to set a new timer.");
            tvStatus.setTextSize(13);
            tvStatus.setTextColor(Color.parseColor("#5F6368"));
            tvStatus.setGravity(Gravity.CENTER);
            tvStatus.setPadding(0, 16, 0, 32);
            layout.addView(tvStatus);

            MaterialCardView timerBox = new MaterialCardView(this);
            timerBox.setCardBackgroundColor(Color.parseColor("#F3F5F9"));
            timerBox.setRadius(32f);
            timerBox.setCardElevation(0f);

            activeCountdownTextView = new TextView(this);
            activeCountdownTextView.setText(formatHMS(Music2Service.remainingSleepMillis));
            activeCountdownTextView.setTextSize(34);
            activeCountdownTextView.setTypeface(null, Typeface.BOLD);
            activeCountdownTextView.setTextColor(COLOR_PRIMARY_ACCENT);
            activeCountdownTextView.setPadding(64, 32, 64, 32);
            timerBox.addView(activeCountdownTextView);
            layout.addView(timerBox);

            LinearLayout actionRow = new LinearLayout(this);
            actionRow.setOrientation(LinearLayout.HORIZONTAL);
            actionRow.setGravity(Gravity.CENTER);
            actionRow.setPadding(0, 40, 0, 0);

            MaterialButton btnCancelTimer = new MaterialButton(this);
            btnCancelTimer.setText("Cancel Timer");
            btnCancelTimer.setBackgroundColor(COLOR_DANGER_ACCENT);
            btnCancelTimer.setTextColor(Color.WHITE);
            btnCancelTimer.setCornerRadius(40);
            btnCancelTimer.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Music2Service.instance != null) Music2Service.instance.cancelSleepTimer();
                    activeCountdownTextView = null;
                    timerDialog.dismiss();
                    showStarBanner("Sleep timer cancelled");
                    showWheelSleepTimerDialog();
                }
            });

            MaterialButton btnClose = new MaterialButton(this);
            btnClose.setText("Close");
            btnClose.setBackgroundColor(Color.parseColor("#E8EAED"));
            btnClose.setTextColor(Color.parseColor("#1F1F1F"));
            btnClose.setCornerRadius(40);
            LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            closeParams.setMargins(24, 0, 0, 0);
            btnClose.setLayoutParams(closeParams);
            btnClose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    activeCountdownTextView = null;
                    timerDialog.dismiss();
                }
            });

            actionRow.addView(btnCancelTimer);
            actionRow.addView(btnClose);
            layout.addView(actionRow);

        } else {
            TextView tvSub = new TextView(this);
            tvSub.setText("Scroll to select Hours, Minutes & Seconds");
            tvSub.setTextSize(13);
            tvSub.setTextColor(Color.parseColor("#5F6368"));
            tvSub.setPadding(0, 8, 0, 28);
            layout.addView(tvSub);

            LinearLayout pickerRow = new LinearLayout(this);
            pickerRow.setOrientation(LinearLayout.HORIZONTAL);
            pickerRow.setGravity(Gravity.CENTER);

            final NumberPicker npHour = createWheelPicker(0, 23, 0);
            final NumberPicker npMin = createWheelPicker(0, 59, 15);
            final NumberPicker npSec = createWheelPicker(0, 59, 0);

            pickerRow.addView(wrapPickerWithLabel(npHour, "Hours"));
            pickerRow.addView(createColonView());
            pickerRow.addView(wrapPickerWithLabel(npMin, "Minutes"));
            pickerRow.addView(createColonView());
            pickerRow.addView(wrapPickerWithLabel(npSec, "Seconds"));
            layout.addView(pickerRow);

            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.END);
            btnRow.setPadding(0, 36, 0, 0);

            TextView btnCancel = new TextView(this);
            btnCancel.setText("Cancel");
            btnCancel.setTextColor(Color.parseColor("#5F6368"));
            btnCancel.setTextSize(15);
            btnCancel.setPadding(24, 16, 36, 16);
            btnCancel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { timerDialog.dismiss(); }
            });

            MaterialButton btnStart = new MaterialButton(this);
            btnStart.setText("Start Timer");
            btnStart.setBackgroundColor(COLOR_PRIMARY_ACCENT);
            btnStart.setTextColor(Color.WHITE);
            btnStart.setCornerRadius(40);
            btnStart.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    int h = npHour.getValue();
                    int m = npMin.getValue();
                    int s = npSec.getValue();
                    long totalMs = ((h * 3600L) + (m * 60L) + s) * 1000L;
                    if (totalMs <= 0) {
                        showStarBanner("Please select a valid duration");
                        return;
                    }
                    if (Music2Service.instance != null) Music2Service.instance.startSleepTimer(totalMs);
                    timerDialog.dismiss();
                    showStarBanner("Sleep timer set for " + formatHMS(totalMs));
                }
            });

            btnRow.addView(btnCancel);
            btnRow.addView(btnStart);
            layout.addView(btnRow);
        }

        timerDialog.show();
    }

    private NumberPicker createWheelPicker(int min, int max, int defaultVal) {
        NumberPicker picker = new NumberPicker(this);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setValue(defaultVal);
        picker.setFormatter(new NumberPicker.Formatter() {
            @Override
            public String format(int value) {
                return String.format(Locale.US, "%02d", value);
            }
        });
        return picker;
    }

    private LinearLayout wrapPickerWithLabel(NumberPicker picker, String label) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(12, 0, 12, 0);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12);
        tv.setTextColor(Color.parseColor("#5F6368"));
        tv.setPadding(0, 0, 0, 8);

        col.addView(tv);
        col.addView(picker);
        return col;
    }

    private TextView createColonView() {
        TextView colon = new TextView(this);
        colon.setText(":");
        colon.setTextSize(24);
        colon.setTypeface(null, Typeface.BOLD);
        colon.setTextColor(Color.parseColor("#1F1F1F"));
        colon.setPadding(4, 32, 4, 0);
        return colon;
    }

    private String formatHMS(long millis) {
        long totalSeconds = millis / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds);
    }

    private void showModernPlaybackSpeedDialog() {
        final Dialog speedDialog = createModernDialog();
        LinearLayout root = createModernDialogBox(speedDialog, "Playback Speed");
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        final TextView tvSpeedValue = new TextView(this);
        tvSpeedValue.setText(String.format(Locale.US, "%.2fx", Music2Service.currentSpeed));
        tvSpeedValue.setTextSize(38);
        tvSpeedValue.setTypeface(null, Typeface.BOLD);
        tvSpeedValue.setTextColor(COLOR_PRIMARY_ACCENT);
        tvSpeedValue.setPadding(0, 24, 0, 24);
        root.addView(tvSpeedValue);

        LinearLayout sliderRow = new LinearLayout(this);
        sliderRow.setOrientation(LinearLayout.HORIZONTAL);
        sliderRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView btnMinus = createRoundStepButton("-");
        final SeekBar speedSeek = new SeekBar(this);
        speedSeek.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        speedSeek.setMax(55);
        speedSeek.setProgress(Math.round((Music2Service.currentSpeed - 0.25f) / 0.05f));

        TextView btnPlus = createRoundStepButton("+");

        sliderRow.addView(btnMinus);
        sliderRow.addView(speedSeek);
        sliderRow.addView(btnPlus);
        root.addView(sliderRow);

        speedSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float speed = 0.25f + (progress * 0.05f);
                tvSpeedValue.setText(String.format(Locale.US, "%.2fx", speed));
                if (Music2Service.instance != null) Music2Service.instance.setPlaybackSpeed(speed);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnMinus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { speedSeek.setProgress(Math.max(0, speedSeek.getProgress() - 1)); }
        });

        btnPlus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { speedSeek.setProgress(Math.min(55, speedSeek.getProgress() + 1)); }
        });

        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setGravity(Gravity.CENTER);
        presetRow.setPadding(0, 32, 0, 36);

        float[] presets = {0.5f, 1.0f, 1.25f, 1.5f, 2.0f};
        for (final float preset : presets) {
            TextView chip = new TextView(this);
            chip.setText(preset + "x");
            chip.setTextSize(13);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setTextColor(COLOR_PRIMARY_ACCENT);
            chip.setPadding(24, 14, 24, 14);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#CCFBF1"));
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
        btnDone.setBackgroundColor(COLOR_PRIMARY_ACCENT);
        btnDone.setTextColor(Color.WHITE);
        btnDone.setCornerRadius(40);
        btnDone.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { speedDialog.dismiss(); }
        });
        root.addView(btnDone);

        speedDialog.show();
    }

    private TextView createRoundStepButton(String symbol) {
        TextView btn = new TextView(this);
        btn.setText(symbol);
        btn.setTextSize(20);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setTextColor(Color.parseColor("#1F1F1F"));
        btn.setGravity(Gravity.CENTER);
        btn.setWidth(84);
        btn.setHeight(84);

        GradientDrawable circle = new GradientDrawable();
        circle.setColor(Color.parseColor("#F1F3F4"));
        circle.setCornerRadius(42f);
        btn.setBackground(circle);
        return btn;
    }

    private void showModernFileInfoSheet(AudioActivity.AudioModel item) {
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

        TextView tvName = new TextView(this);
        tvName.setText(item.displayName != null ? item.displayName : item.title);
        tvName.setTextSize(17);
        tvName.setTypeface(null, Typeface.BOLD);
        tvName.setTextColor(Color.parseColor("#1F1F1F"));
        root.addView(tvName);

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

        File f = item.path != null ? new File(item.path) : null;
        String dateStr = (f != null && f.exists()) ? DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(f.lastModified())).toString() : "Unknown";
        detCol.addView(createInfoRow("Category", item.artist));
        detCol.addView(createInfoRow("File Size", formatSize(item.size)));
        detCol.addView(createInfoRow("Last Modified", dateStr));
        detCol.addView(createInfoRow("Storage Location", item.path != null ? item.path : "Internal"));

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

    private LinearLayout createInfoRow(String label, String value) {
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

    private void moveFilesToSafeFolderWithDialog(final List<AudioActivity.AudioModel> filesToMove) {
        if (filesToMove.isEmpty()) return;

        long totalBytes = 0;
        for (AudioActivity.AudioModel a : filesToMove) totalBytes += a.size;
        final long finalTotalBytes = Math.max(1L, totalBytes);

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progDialog = createModernDialog();
        progDialog.setCancelable(false);
        LinearLayout box = createModernDialogBox(progDialog, "Moving to Safe folder...");

        final TextView tvPercent = new TextView(this);
        tvPercent.setText("Done: 0% • Remaining: 100%");
        tvPercent.setTextSize(14);
        tvPercent.setTypeface(null, Typeface.BOLD);
        tvPercent.setTextColor(COLOR_PRIMARY_ACCENT);
        tvPercent.setPadding(0, 16, 0, 6);
        box.addView(tvPercent);

        final TextView tvDetails = new TextView(this);
        tvDetails.setText("0.00 MB / " + formatSize(finalTotalBytes));
        tvDetails.setTextSize(12);
        tvDetails.setTextColor(Color.parseColor("#5F6368"));
        tvDetails.setPadding(0, 0, 0, 12);
        box.addView(tvDetails);

        final WaveProgressView waveView = new WaveProgressView(this);
        box.addView(waveView);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(COLOR_PRIMARY_ACCENT);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.END;
        cLp.topMargin = 16;
        btnCancel.setLayoutParams(cLp);
        btnCancel.setPadding(24, 12, 12, 8);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelled.set(true);
                progDialog.dismiss();
            }
        });
        box.addView(btnCancel);

        progDialog.show();

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                long movedBytes = 0;

                for (int i = 0; i < filesToMove.size(); i++) {
                    if (cancelled.get()) break;
                    final AudioActivity.AudioModel audio = filesToMove.get(i);
                    try {
                        File destFile = new File(safeDir, System.currentTimeMillis() + "_" + audio.displayName);
                        InputStream in = getContentResolver().openInputStream(audio.uri);
                        if (in == null && audio.path != null) in = new FileInputStream(new File(audio.path));
                        OutputStream out = new FileOutputStream(destFile);

                        byte[] buf = new byte[8192];
                        int len;
                        while (!cancelled.get() && in != null && (len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                            movedBytes += len;
                            final long curMoved = movedBytes;
                            final int pctDone = Math.min(100, (int) ((curMoved * 100L) / finalTotalBytes));
                            final int pctRem = Math.max(0, 100 - pctDone);

                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    waveView.setProgressPercent(pctDone);
                                    tvPercent.setText("Done: " + pctDone + "% • Remaining: " + pctRem + "%");
                                    tvDetails.setText(formatSize(curMoved) + " / " + formatSize(finalTotalBytes));
                                }
                            });
                        }
                        if (in != null) in.close();
                        out.close();

                        if (!cancelled.get()) {
                            if (audio.path != null) {
                                File orig = new File(audio.path);
                                if (orig.exists()) orig.delete();
                                MediaScannerConnection.scanFile(StarredActivity.this, new String[]{audio.path}, null, null);
                                starredPaths.remove(audio.path);
                                saveStarredSet();
                            }
                            try { getContentResolver().delete(audio.uri, null, null); } catch (Exception ignored) {}

                            SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                            Set<String> vaultEntries = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                            vaultEntries.add(destFile.getAbsolutePath() + "|" + audio.displayName + "|" + audio.artist + "|" + audio.duration + "|" + audio.size);
                            vaultPrefs.edit().putStringSet("vault_items", vaultEntries).apply();
                        } else if (destFile.exists()) {
                            destFile.delete();
                        }

                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        progDialog.dismiss();
                        if (fullDialog != null && fullDialog.isShowing()) fullDialog.dismiss();
                        if (!cancelled.get()) {
                            allStarredList.removeAll(filesToMove);
                            displayedStarredList.removeAll(filesToMove);
                            removeMatchingFromQueue(filesToMove);
                        }
                        buildCategoryTabs();
                        updateEmptyAndCountUI();
                        exitSelectionMode();
                        showStarBanner(cancelled.get() ? "Cancelled" : (filesToMove.size() + " file(s) secured in Safe folder!"));
                    }
                });
            }
        });
    }

    private void removeMatchingFromQueue(List<AudioActivity.AudioModel> items) {
        if (items == null || items.isEmpty()) return;
        Set<String> pathsToRemove = new HashSet<String>();
        for (AudioActivity.AudioModel a : items) {
            if (a.path != null) pathsToRemove.add(a.path);
        }
        List<Music2Service.TrackItem> toRemove = new ArrayList<Music2Service.TrackItem>();
        for (Music2Service.TrackItem t : Music2Service.queueList) {
            if (t.path != null && pathsToRemove.contains(t.path)) {
                toRemove.add(t);
            }
        }
        Music2Service.queueList.removeAll(toRemove);
    }

    private void openWithExternalApp(AudioActivity.AudioModel audio) {
        try {
            Uri openUri = audio.uri;
            if (audio.path != null && new File(audio.path).exists()) {
                openUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(audio.path));
            }
            String ext = MimeTypeMap.getFileExtensionFromUrl(openUri.toString());
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US));
            if (mime == null) {
                String lower = audio.displayName != null ? audio.displayName.toLowerCase(Locale.US) : "";
                if (lower.endsWith(".apk")) mime = "application/vnd.android.package-archive";
                else if (lower.endsWith(".zip")) mime = "application/zip";
                else if (lower.endsWith(".jpg") || lower.endsWith(".png") || lower.endsWith(".jpeg")) mime = "image/*";
                else if (lower.endsWith(".pdf")) mime = "application/pdf";
                else mime = "*/*";
            }

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(openUri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                intent.setClipData(ClipData.newRawUri("File", openUri));
            }
            startActivity(Intent.createChooser(intent, "Open with"));
        } catch (Exception e) {
            Toast.makeText(this, "No external app found to open this file", Toast.LENGTH_SHORT).show();
        }
    }

    private void setAudioAsRingtone(AudioActivity.AudioModel audio) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!Settings.System.canWrite(this)) {
                Toast.makeText(this, "Allow 'Modify system settings' permission first", Toast.LENGTH_LONG).show();
                Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
                return;
            }
        }
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.IS_RINGTONE, true);
            getContentResolver().update(audio.uri, values, null, null);
            RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, audio.uri);
            showStarBanner("Ringtone set: " + audio.title);
        } catch (Exception e) {
            Toast.makeText(this, "Failed to set ringtone", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmAndDeleteSelected() {
        if (selectedAudios.isEmpty()) return;
        final Dialog delDialog = createModernDialog();
        LinearLayout root = createModernDialogBox(delDialog, "Delete " + selectedAudios.size() + " file(s) permanently?");
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView tvMsg = new TextView(this);
        tvMsg.setText("These files will be permanently erased from your phone memory.");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(Color.parseColor("#5F6368"));
        tvMsg.setGravity(Gravity.CENTER);
        tvMsg.setPadding(0, 16, 0, 32);
        root.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        MaterialButton btnCancel = new MaterialButton(this);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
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
        btnDelete.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnDelete.setText("Delete");
        btnDelete.setBackgroundColor(COLOR_DANGER_ACCENT);
        btnDelete.setTextColor(Color.WHITE);
        btnDelete.setCornerRadius(36);
        btnDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                delDialog.dismiss();
                performScopedDelete(new ArrayList<AudioActivity.AudioModel>(selectedAudios));
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnDelete);
        root.addView(btnRow);

        delDialog.show();
    }

    private void performScopedDelete(List<AudioActivity.AudioModel> targets) {
        boolean allDeletedDirectly = true;
        List<String> deletedPaths = new ArrayList<String>();
        for (AudioActivity.AudioModel a : targets) {
            if (a.path != null) {
                File f = new File(a.path);
                if (f.exists()) {
                    if (f.delete()) deletedPaths.add(a.path);
                    else allDeletedDirectly = false;
                }
            }
            try { getContentResolver().delete(a.uri, null, null); } catch (Exception ignored) {}
        }
        if (!deletedPaths.isEmpty()) {
            MediaScannerConnection.scanFile(this, deletedPaths.toArray(new String[0]), null, null);
        }

        if (!allDeletedDirectly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                List<Uri> uris = new ArrayList<Uri>();
                for (AudioActivity.AudioModel a : targets) uris.add(a.uri);
                PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE_PERMISSION, null, 0, 0, 0);
                return;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        onDeleteSuccess();
    }

    private void onDeleteSuccess() {
        for (AudioActivity.AudioModel a : selectedAudios) {
            if (a.path != null) starredPaths.remove(a.path);
        }
        saveStarredSet();
        allStarredList.removeAll(selectedAudios);
        displayedStarredList.removeAll(selectedAudios);
        removeMatchingFromQueue(new ArrayList<AudioActivity.AudioModel>(selectedAudios));
        buildCategoryTabs();
        updateEmptyAndCountUI();
        exitSelectionMode();
        if (fullDialog != null && fullDialog.isShowing()) fullDialog.dismiss();
        showStarBanner("Permanently deleted!");
    }

    private void showRenameDialog(final AudioActivity.AudioModel audio) {
        final Dialog renDialog = createModernDialog();
        LinearLayout root = createModernDialogBox(renDialog, "Rename file");

        final TextView tvFloatingLabel = new TextView(this);
        tvFloatingLabel.setText("Name");
        tvFloatingLabel.setTextSize(12);
        tvFloatingLabel.setTypeface(null, Typeface.BOLD);
        tvFloatingLabel.setTextColor(COLOR_SECONDARY_ACCENT);
        tvFloatingLabel.setPadding(12, 20, 0, 6);
        root.addView(tvFloatingLabel);

        final EditText input = new EditText(this);
        input.setText(audio.displayName);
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
            @Override public void onClick(View v) { renDialog.dismiss(); }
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
                renDialog.dismiss();
                performScopedRename(audio, newName);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnSave);
        root.addView(btnRow);

        renDialog.show();
    }

    private void performScopedRename(AudioActivity.AudioModel audio, String newDisplayName) {
        try {
            if (audio.path != null) {
                File oldFile = new File(audio.path);
                File newFile = new File(oldFile.getParent(), newDisplayName);
                if (oldFile.exists() && oldFile.renameTo(newFile)) {
                    starredPaths.remove(audio.path);
                    starredPaths.add(newFile.getAbsolutePath());
                    saveStarredSet();
                    MediaScannerConnection.scanFile(this, new String[]{audio.path, newFile.getAbsolutePath()}, null, null);
                    audio.path = newFile.getAbsolutePath();
                    audio.uri = Uri.fromFile(newFile);
                    audio.displayName = newDisplayName;
                    audio.title = newDisplayName.replaceFirst("[.][^.]+$", "");
                    audio.artist = detectCategoryByName(newDisplayName);
                    buildCategoryTabs();
                    adapter.notifyDataSetChanged();
                    exitSelectionMode();
                    showStarBanner("Renamed successfully!");
                    return;
                }
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, newDisplayName);
            int rows = getContentResolver().update(audio.uri, values, null, null);
            if (rows > 0) {
                audio.displayName = newDisplayName;
                audio.title = newDisplayName.replaceFirst("[.][^.]+$", "");
                adapter.notifyDataSetChanged();
                exitSelectionMode();
                showStarBanner("Renamed successfully!");
            }
        } catch (SecurityException securityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && securityException instanceof RecoverableSecurityException) {
                pendingRenameAudio = audio;
                pendingNewFileName = newDisplayName;
                RecoverableSecurityException rse = (RecoverableSecurityException) securityException;
                try {
                    startIntentSenderForResult(rse.getUserAction().getActionIntent().getIntentSender(), REQ_RENAME_PERMISSION, null, 0, 0, 0);
                } catch (IntentSender.SendIntentException e) {
                    e.printStackTrace();
                }
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_INSTALL_UNKNOWN_APPS && pendingInstallApkAudio != null) {
            AudioActivity.AudioModel apkToInstall = pendingInstallApkAudio;
            pendingInstallApkAudio = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && getPackageManager().canRequestPackageInstalls()) {
                installApkFile(apkToInstall);
            } else {
                Toast.makeText(this, "Install permission not granted", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (resultCode == Activity.RESULT_OK) {
            if (requestCode == REQ_DELETE_PERMISSION) {
                onDeleteSuccess();
            } else if (requestCode == REQ_RENAME_PERMISSION && pendingRenameAudio != null) {
                performScopedRename(pendingRenameAudio, pendingNewFileName);
                pendingRenameAudio = null;
            }
        }
    }

    private void toggleSelection(AudioActivity.AudioModel audio) {
        if (selectedAudios.contains(audio)) {
            selectedAudios.remove(audio);
        } else {
            selectedAudios.add(audio);
        }

        if (selectedAudios.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            layoutStarNormalBar.setVisibility(View.GONE);
            layoutStarSearchBar.setVisibility(View.GONE);
            layoutStarSelectionBar.setVisibility(View.VISIBLE);
            tvStarSelectedCount.setText(selectedAudios.size() + " selected");
            adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedAudios.clear();
        layoutStarSelectionBar.setVisibility(View.GONE);
        layoutStarNormalBar.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void removeSelectedFromStarred() {
        for (AudioActivity.AudioModel a : selectedAudios) {
            if (a.path != null) starredPaths.remove(a.path);
        }
        saveStarredSet();
        allStarredList.removeAll(selectedAudios);
        displayedStarredList.removeAll(selectedAudios);
        buildCategoryTabs();
        updateEmptyAndCountUI();
        showStarBanner("Removed from Starred");
        exitSelectionMode();
    }

    private void shareSelectedAudios() {
        if (selectedAudios.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (AudioActivity.AudioModel a : selectedAudios) {
            if (a.path != null && new File(a.path).exists()) {
                uris.add(FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(a.path)));
            } else {
                uris.add(a.uri);
            }
        }
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType("*/*");
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Share Starred Files"));
    }

    private void showSelectionMoreOptions(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);

        final boolean allSelected = !displayedStarredList.isEmpty() && selectedAudios.size() == displayedStarredList.size();
        popup.getMenu().add(allSelected ? "Unselect all" : "Select all");
        popup.getMenu().add("Move to Safe folder");

        if (selectedAudios.size() == 1) {
            popup.getMenu().add("Rename");
        }

        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                String title = item.getTitle().toString();
                if (title.equals("Select all")) {
                    selectedAudios.clear();
                    selectedAudios.addAll(displayedStarredList);
                    tvStarSelectedCount.setText(selectedAudios.size() + " selected");
                    adapter.notifyDataSetChanged();
                } else if (title.equals("Unselect all")) {
                    exitSelectionMode();
                } else if (title.equals("Move to Safe folder") && !selectedAudios.isEmpty()) {
                    moveFilesToSafeFolderWithDialog(new ArrayList<AudioActivity.AudioModel>(selectedAudios));
                } else if (title.equals("Rename") && selectedAudios.size() == 1) {
                    showRenameDialog(selectedAudios.iterator().next());
                }
                return true;
            }
        });
        popup.show();
    }

    private String formatDuration(long millis) {
        long totalSec = millis / 1000;
        long min = totalSec / 60;
        long sec = totalSec % 60;
        return String.format(Locale.getDefault(), "%02d:%02d", min, sec);
    }

    private String formatSize(long bytes) {
        double mb = bytes / (1024.0 * 1024.0);
        return String.format(Locale.US, "%.2f MB", mb);
    }

    @Override
    public void onBackPressed() {
        if (isSelectionMode) {
            exitSelectionMode();
        } else if (layoutStarSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        if (Music2Service.stateListener == this) {
            Music2Service.stateListener = null;
        }
        artExecutor.shutdownNow();
        loadExecutor.shutdownNow();
    }

    class StarredAudioAdapter extends RecyclerView.Adapter<StarredAudioAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, final int position) {
            final AudioActivity.AudioModel audio = displayedStarredList.get(position);
            holder.tvAudioTitle.setText(audio.displayName != null ? audio.displayName : audio.title);

            String meta = audio.artist;
            if (audio.duration > 0) meta += " • " + formatDuration(audio.duration);
            meta += " • " + formatSize(audio.size);
            holder.tvAudioMeta.setText(meta);

            loadMediaArtSafe(audio, holder.ivAudioItemThumb, 12, false, false);

            if (holder.ivAudioStarBadge != null) {
                holder.ivAudioStarBadge.setVisibility(View.VISIBLE);
            }

            boolean isSelected = selectedAudios.contains(audio);
            boolean isCurrentlyPlaying = (Music2Service.currentIndex >= 0 &&
                    Music2Service.currentIndex < Music2Service.queueList.size() &&
                    audio.path != null && audio.path.equals(Music2Service.queueList.get(Music2Service.currentIndex).path));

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
                if (isCurrentlyPlaying) {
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
                    if (isSelectionMode) {
                        toggleSelection(audio);
                    } else {
                        openStarredItem(audio, position);
                    }
                }
            });

            holder.cardAudioItem.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    toggleSelection(audio);
                    return true;
                }
            });

            holder.ivAudioMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(StarredActivity.this, v);
                    popup.getMenu().add("Open / Play");
                    popup.getMenu().add("Remove from Starred");
                    popup.getMenu().add("Move to Safe folder");
                    popup.getMenu().add("File info");
                    popup.getMenu().add("Open with");
                    if ("Audio".equals(audio.artist)) {
                        popup.getMenu().add("Set as ringtone");
                    }
                    popup.getMenu().add("Share");
                    popup.getMenu().add("Rename");
                    popup.getMenu().add("Delete");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem item) {
                            String choice = item.getTitle().toString();
                            if (choice.equals("Open / Play")) {
                                openStarredItem(audio, position);
                            } else if (choice.equals("Remove from Starred")) {
                                selectedAudios.clear();
                                selectedAudios.add(audio);
                                removeSelectedFromStarred();
                            } else if (choice.equals("Move to Safe folder")) {
                                List<AudioActivity.AudioModel> list = new ArrayList<AudioActivity.AudioModel>();
                                list.add(audio);
                                moveFilesToSafeFolderWithDialog(list);
                            } else if (choice.equals("File info")) {
                                showModernFileInfoSheet(audio);
                            } else if (choice.equals("Open with")) {
                                openWithExternalApp(audio);
                            } else if (choice.equals("Set as ringtone")) {
                                setAudioAsRingtone(audio);
                            } else if (choice.equals("Share")) {
                                selectedAudios.clear();
                                selectedAudios.add(audio);
                                shareSelectedAudios();
                                selectedAudios.clear();
                            } else if (choice.equals("Rename")) {
                                showRenameDialog(audio);
                            } else if (choice.equals("Delete")) {
                                selectedAudios.clear();
                                selectedAudios.add(audio);
                                confirmAndDeleteSelected();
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
            return displayedStarredList.size();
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
            if (recyclerStarred != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerStarred.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedAudios.clear();
            selectedAudios.addAll(displayedStarredList);
            isSelectionMode = !selectedAudios.isEmpty();
            layoutStarNormalBar.setVisibility(View.GONE);
            layoutStarSearchBar.setVisibility(View.GONE);
            layoutStarSelectionBar.setVisibility(View.VISIBLE);
            tvStarSelectedCount.setText(selectedAudios.size() + " selected");
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedAudios.size() + "টি আইটেম সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedStarredList.size());
            String itemName = intent != null ? intent.getStringExtra("item_name") : null;
            selectedAudios.clear();
            if (!idxs.isEmpty()) {
                for (int pos : idxs) selectedAudios.add(displayedStarredList.get(pos));
            } else if (itemName != null && !itemName.trim().isEmpty()) {
                String q = itemName.trim().toLowerCase(Locale.US);
                for (AudioActivity.AudioModel a : displayedStarredList) {
                    if ((a.title != null && a.title.toLowerCase(Locale.US).contains(q))
                            || (a.displayName != null && a.displayName.toLowerCase(Locale.US).contains(q))) {
                        selectedAudios.add(a);
                    }
                }
            }
            if (selectedAudios.isEmpty()) {
                exitSelectionMode();
            } else {
                isSelectionMode = true;
                layoutStarNormalBar.setVisibility(View.GONE);
                layoutStarSearchBar.setVisibility(View.GONE);
                layoutStarSelectionBar.setVisibility(View.VISIBLE);
                tvStarSelectedCount.setText(selectedAudios.size() + " selected");
                if (adapter != null) adapter.notifyDataSetChanged();
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedAudios.size() + "টি আইটেম সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedStarredList.size());
            int hit = -1;
            if (!idxs.isEmpty()) hit = idxs.get(0);
            else if (intent != null && intent.getStringExtra("item_name") != null) {
                String q = intent.getStringExtra("item_name").trim().toLowerCase(Locale.US);
                for (int i = 0; i < displayedStarredList.size(); i++) {
                    AudioActivity.AudioModel a = displayedStarredList.get(i);
                    if ((a.title != null && a.title.toLowerCase(Locale.US).contains(q))
                            || (a.displayName != null && a.displayName.toLowerCase(Locale.US).contains(q))) {
                        hit = i;
                        break;
                    }
                }
            }
            if (hit >= 0) {
                openStarredItem(displayedStarredList.get(hit), hit);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), displayedStarredList.get(hit).title + " ওপেন করা হয়েছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("rename_item".equals(cmd)) {
            AudioActivity.AudioModel target = !selectedAudios.isEmpty() ? selectedAudios.iterator().next() : null;
            if (target == null) return false;
            String newName = intent != null ? intent.getStringExtra("new_name") : null;
            if (newName != null && !newName.trim().isEmpty()) {
                performScopedRename(target, newName.trim());
                exitSelectionMode();
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম সম্পন্ন হয়েছে: " + newName.trim(), speakResult);
                return true;
            }
            showRenameDialog(target);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedAudios.isEmpty()) return false;
            confirmAndDeleteSelected();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ডিলিট করা হচ্ছে।", speakResult);
            return true;
        }
        if ("share_selected".equals(cmd)) {
            if (selectedAudios.isEmpty()) return false;
            shareSelectedAudios();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "শেয়ার অপশন খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            if (selectedAudios.isEmpty()) return false;
            removeSelectedFromStarred();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Starred থেকে আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (selectedAudios.isEmpty()) return false;
            moveFilesToSafeFolderWithDialog(new ArrayList<AudioActivity.AudioModel>(selectedAudios));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Starred: মোট ").append(displayedStarredList.size()).append("টি আইটেম");
        if (!selectedAudios.isEmpty()) sb.append(", সিলেক্টেড ").append(selectedAudios.size()).append("টি");
        sb.append("। তালিকা: ");
        int lim = Math.min(12, displayedStarredList.size());
        for (int i = 0; i < lim; i++) {
            sb.append(i + 1).append(". ").append(displayedStarredList.get(i).title).append("; ");
        }
        return sb.toString();
    }

}