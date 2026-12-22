package com.ai.app.my;

import android.animation.ObjectAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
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
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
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
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class RecentsActivity extends AppCompatActivity implements NexFileCommandBus.DirectUiController {

    private static final int COLOR_PRIMARY_ACCENT = Color.parseColor("#0D9488");
    private static final int COLOR_SECONDARY_ACCENT = Color.parseColor("#6366F1");
    private static final int COLOR_DANGER_ACCENT = Color.parseColor("#E11D48");

    private LinearLayout layoutRecNormalBar, layoutRecSearchBar, layoutRecSelectionBar;
    private LinearLayout layoutRecCategoryTabs, layoutEmptyRecents;
    private TextView tvRecCount, tvRecSelCount, tvRecSelSize, tvBottomBanner;
    private EditText etRecSearch;
    private RecyclerView recyclerRecents;
    private MaterialCardView cardBottomBanner;

    private List<RecentFileItem> allRecentFiles = new ArrayList<RecentFileItem>();
    private List<RecentFileItem> displayedRecentFiles = new ArrayList<RecentFileItem>();
    private Set<RecentFileItem> selectedItems = new HashSet<RecentFileItem>();
    private Set<String> starredPaths = new HashSet<String>();

    private boolean isSelectionMode = false;
    private String selectedCategory = "All";
    private String searchQuery = "";

    private RecentsAdapter adapter;
    private LruCache<String, Bitmap> thumbCache = new LruCache<String, Bitmap>(80);
    private ExecutorService workerExecutor = Executors.newFixedThreadPool(4);
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Runnable hideBannerRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardBottomBanner != null) cardBottomBanner.setVisibility(View.GONE);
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

    static class RecentFileItem {
        File file;
        String name;
        String path;
        String category;
        long sizeBytes;
        long dateModifiedMs;

        RecentFileItem(File file, String category) {
            this.file = file;
            this.name = file.getName();
            this.path = file.getAbsolutePath();
            this.category = category;
            this.sizeBytes = file.length();
            this.dateModifiedMs = file.lastModified();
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

        setContentView(R.layout.recents);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        startService(new Intent(this, Music2Service.class));
        loadStarredSet();
        initViews();
        attachBottomBanner();
        buildCategoryTabs();
        setupListeners();
        loadRecentFiles();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        loadStarredSet();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        starredPaths = new HashSet<String>(prefs.getStringSet("starred_list", new HashSet<String>()));
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", starredPaths).apply();
    }

    private void initViews() {
        layoutRecNormalBar = findViewById(R.id.layoutRecNormalBar);
        layoutRecSearchBar = findViewById(R.id.layoutRecSearchBar);
        layoutRecSelectionBar = findViewById(R.id.layoutRecSelectionBar);
        layoutRecCategoryTabs = findViewById(R.id.layoutRecCategoryTabs);
        layoutEmptyRecents = findViewById(R.id.layoutEmptyRecents);

        tvRecCount = findViewById(R.id.tvRecCount);
        tvRecSelCount = findViewById(R.id.tvRecSelCount);
        tvRecSelSize = findViewById(R.id.tvRecSelSize);
        etRecSearch = findViewById(R.id.etRecSearch);

        recyclerRecents = findViewById(R.id.recyclerRecents);
        recyclerRecents.setLayoutManager(new LinearLayoutManager(this));
        adapter = new RecentsAdapter();
        recyclerRecents.setAdapter(adapter);
    }

    private void attachBottomBanner() {
        ViewGroup contentParent = (ViewGroup) findViewById(android.R.id.content);
        if (contentParent == null || contentParent.getChildCount() == 0) return;
        View rootChild = contentParent.getChildAt(0);
        if (!(rootChild instanceof RelativeLayout)) return;
        RelativeLayout relRoot = (RelativeLayout) rootChild;

        cardBottomBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.setMargins(36, 0, 36, 44);
        cardBottomBanner.setLayoutParams(lp);
        cardBottomBanner.setRadius(24f);
        cardBottomBanner.setCardElevation(8f);
        cardBottomBanner.setCardBackgroundColor(Color.parseColor("#2B2F3A"));
        cardBottomBanner.setVisibility(View.GONE);

        tvBottomBanner = new TextView(this);
        tvBottomBanner.setTextColor(Color.WHITE);
        tvBottomBanner.setTextSize(13);
        tvBottomBanner.setTypeface(null, Typeface.BOLD);
        tvBottomBanner.setPadding(36, 22, 36, 22);
        cardBottomBanner.addView(tvBottomBanner);

        relRoot.addView(cardBottomBanner);
    }

    private void showBottomBanner(String text) {
        if (cardBottomBanner == null || tvBottomBanner == null) {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            return;
        }
        tvBottomBanner.setText(text);
        cardBottomBanner.setVisibility(View.VISIBLE);
        cardBottomBanner.removeCallbacks(hideBannerRunnable);
        cardBottomBanner.postDelayed(hideBannerRunnable, 2800);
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

    private void buildCategoryTabs() {
        layoutRecCategoryTabs.removeAllViews();
        String[] cats = {"All", "Videos", "Audio", "Images", "Docs & Code", "APK & ZIP"};

        for (final String cat : cats) {
            TextView tab = new TextView(this);
            tab.setText(cat);
            tab.setTextSize(13);
            tab.setPadding(28, 12, 28, 12);
            tab.setGravity(Gravity.CENTER);
            tab.setTag(cat);

            boolean active = cat.equals(selectedCategory);
            tab.setTextColor(active ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
            tab.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);

            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectedCategory = cat;
                    for (int i = 0; i < layoutRecCategoryTabs.getChildCount(); i++) {
                        TextView child = (TextView) layoutRecCategoryTabs.getChildAt(i);
                        boolean sel = cat.equals(child.getTag());
                        child.setTextColor(sel ? COLOR_PRIMARY_ACCENT : Color.parseColor("#444746"));
                        child.setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
                    }
                    applyFilter();
                }
            });
            layoutRecCategoryTabs.addView(tab);
        }
    }

    private void setupListeners() {
        findViewById(R.id.ivRecBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        findViewById(R.id.ivRecSearch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                layoutRecNormalBar.setVisibility(View.GONE);
                layoutRecSearchBar.setVisibility(View.VISIBLE);
                etRecSearch.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(etRecSearch, InputMethodManager.SHOW_IMPLICIT);
            }
        });

        findViewById(R.id.ivCloseRecSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        findViewById(R.id.ivClearRecSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        etRecSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString().toLowerCase(Locale.US).trim();
                applyFilter();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        findViewById(R.id.ivRecMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(RecentsActivity.this, v);
                popup.getMenu().add("Select all");
                popup.getMenu().add("Refresh");
                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String ch = item.getTitle().toString();
                        if (ch.equals("Select all")) {
                            selectedItems.clear();
                            selectedItems.addAll(displayedRecentFiles);
                            updateSelectionToolbar();
                        } else if (ch.equals("Refresh")) {
                            loadRecentFiles();
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        findViewById(R.id.ivCloseRecSel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitSelectionMode(); }
        });

        findViewById(R.id.ivRecSelStar).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int added = 0;
                for (RecentFileItem item : selectedItems) {
                    if (starredPaths.contains(item.path)) starredPaths.remove(item.path);
                    else {
                        starredPaths.add(item.path);
                        added++;
                    }
                }
                saveStarredSet();
                showBottomBanner(added > 0 ? "Added to Starred ★" : "Removed from Starred");
                exitSelectionMode();
            }
        });

        findViewById(R.id.ivRecSelShare).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selectedItems.isEmpty()) return;
                ArrayList<Uri> uris = new ArrayList<Uri>();
                for (RecentFileItem item : selectedItems) {
                    uris.add(FileProvider.getUriForFile(RecentsActivity.this, getPackageName() + ".fileprovider", item.file));
                }
                Intent in = new Intent(Intent.ACTION_SEND_MULTIPLE);
                in.setType("*/*");
                in.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(in, "Share Files"));
            }
        });

        findViewById(R.id.ivRecSelDelete).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showModernDeleteDialog(new ArrayList<RecentFileItem>(selectedItems));
            }
        });

        findViewById(R.id.ivRecSelMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(RecentsActivity.this, v);
                final boolean allSel = !displayedRecentFiles.isEmpty() && selectedItems.size() == displayedRecentFiles.size();
                popup.getMenu().add(allSel ? "Deselect all" : "Select all");
                popup.getMenu().add("Create ZIP");
                popup.getMenu().add("Move to Safe folder");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String title = item.getTitle().toString();
                        if (title.equals("Select all")) {
                            selectedItems.clear();
                            selectedItems.addAll(displayedRecentFiles);
                            updateSelectionToolbar();
                        } else if (title.equals("Deselect all")) {
                            exitSelectionMode();
                        } else if (title.equals("Create ZIP")) {
                            showCreateZipDialog(new ArrayList<RecentFileItem>(selectedItems));
                        } else if (title.equals("Move to Safe folder")) {
                            moveFilesToSafeFolderWithProgress(new ArrayList<RecentFileItem>(selectedItems));
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });
    }

    private void closeSearchBar() {
        searchQuery = "";
        etRecSearch.setText("");
        layoutRecSearchBar.setVisibility(View.GONE);
        layoutRecNormalBar.setVisibility(View.VISIBLE);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etRecSearch.getWindowToken(), 0);
        applyFilter();
    }

    private void loadRecentFiles() {
        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<RecentFileItem> temp = new ArrayList<RecentFileItem>();
                Set<String> seen = new HashSet<String>();

                try {
                    Uri filesUri = MediaStore.Files.getContentUri("external");
                    String[] proj = {MediaStore.Files.FileColumns.DATA};
                    String sortOrder = MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC";

                    try (Cursor c = getContentResolver().query(filesUri, proj, null, null, sortOrder)) {
                        if (c != null) {
                            int dataCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA);
                            while (c.moveToNext() && temp.size() < 250) {
                                String p = c.getString(dataCol);
                                if (p != null && !seen.contains(p)) {
                                    File f = new File(p);
                                    if (f.exists() && f.isFile() && !f.isHidden()) {
                                        seen.add(p);
                                        temp.add(new RecentFileItem(f, categorizeFile(f.getName())));
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {}

                scanRecentDir(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), temp, seen, 0);

                Collections.sort(temp, new Comparator<RecentFileItem>() {
                    @Override
                    public int compare(RecentFileItem o1, RecentFileItem o2) {
                        return Long.compare(o2.dateModifiedMs, o1.dateModifiedMs);
                    }
                });

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        allRecentFiles = temp;
                        applyFilter();
                    }
                });
            }
        });
    }

    private void scanRecentDir(File dir, List<RecentFileItem> target, Set<String> seen, int depth) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || depth > 2 || target.size() >= 250) return;
        File[] list = dir.listFiles();
        if (list == null) return;

        for (File f : list) {
            if (f.isHidden()) continue;
            if (f.isDirectory()) {
                scanRecentDir(f, target, seen, depth + 1);
            } else if (f.isFile()) {
                String p = f.getAbsolutePath();
                if (!seen.contains(p)) {
                    seen.add(p);
                    target.add(new RecentFileItem(f, categorizeFile(f.getName())));
                }
            }
        }
    }

    private String categorizeFile(String fileName) {
        String lower = fileName.toLowerCase(Locale.US);
        if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm")) {
            return "Videos";
        } else if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") || lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".flac")) {
            return "Audio";
        } else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif")) {
            return "Images";
        } else if (lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z")) {
            return "APK & ZIP";
        } else if (lower.endsWith(".pdf") || lower.endsWith(".doc") || lower.endsWith(".docx") || lower.endsWith(".txt") ||
                lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".php") || lower.endsWith(".json") ||
                lower.endsWith(".java") || lower.endsWith(".xml") || lower.endsWith(".js") || lower.endsWith(".css")) {
            return "Docs & Code";
        }
        return "Other";
    }

    private void applyFilter() {
        List<RecentFileItem> snapshot = new ArrayList<RecentFileItem>(allRecentFiles);
        displayedRecentFiles.clear();

        for (RecentFileItem item : snapshot) {
            boolean matchCat = selectedCategory.equals("All") || selectedCategory.equals(item.category);
            boolean matchQuery = searchQuery.isEmpty() || item.name.toLowerCase(Locale.US).contains(searchQuery);
            if (matchCat && matchQuery) {
                displayedRecentFiles.add(item);
            }
        }

        tvRecCount.setText(displayedRecentFiles.size() + " recent file(s)");
        layoutEmptyRecents.setVisibility(displayedRecentFiles.isEmpty() ? View.VISIBLE : View.GONE);
        recyclerRecents.setVisibility(displayedRecentFiles.isEmpty() ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void openRecentItem(RecentFileItem item) {
        String lower = item.name.toLowerCase(Locale.US);

        if ("Videos".equals(item.category)) {
            List<VideoPlayerActivity.VideoItem> vidList = new ArrayList<VideoPlayerActivity.VideoItem>();
            int targetIdx = 0;
            for (RecentFileItem r : displayedRecentFiles) {
                if ("Videos".equals(r.category)) {
                    if (r.path.equals(item.path)) targetIdx = vidList.size();
                    vidList.add(new VideoPlayerActivity.VideoItem(r.name, r.path, Uri.fromFile(r.file)));
                }
            }
            VideoPlayerActivity.activePlaylist = vidList;
            VideoPlayerActivity.currentVideoIndex = targetIdx;
            VideoPlayerActivity.playlistSourceName = "Recents";
            startActivity(new Intent(this, VideoPlayerActivity.class));
            return;
        }

        if ("Images".equals(item.category)) {
            List<ImageViewerActivity.ImageItem> imgList = new ArrayList<ImageViewerActivity.ImageItem>();
            int targetIdx = 0;
            for (RecentFileItem r : displayedRecentFiles) {
                if ("Images".equals(r.category)) {
                    if (r.path.equals(item.path)) targetIdx = imgList.size();
                    imgList.add(new ImageViewerActivity.ImageItem(r.name, r.path, Uri.fromFile(r.file), r.sizeBytes, r.dateModifiedMs));
                }
            }
            ImageViewerActivity.activeImageList = imgList;
            ImageViewerActivity.currentImageIndex = targetIdx;
            ImageViewerActivity.imageSourceName = "Recents";
            startActivity(new Intent(this, ImageViewerActivity.class));
            return;
        }

        if ("Audio".equals(item.category)) {
            startService(new Intent(this, Music2Service.class));
            List<Music2Service.TrackItem> trackList = new ArrayList<Music2Service.TrackItem>();
            int targetIdx = 0;
            for (RecentFileItem r : displayedRecentFiles) {
                if ("Audio".equals(r.category)) {
                    if (r.path.equals(item.path)) targetIdx = trackList.size();
                    String cleanTitle = r.name.replaceFirst("[.][^.]+$", "");
                    trackList.add(new Music2Service.TrackItem(
                            cleanTitle, "Recents", r.path, Uri.fromFile(r.file), 0, r.sizeBytes
                    ));
                }
            }
            Music2Service.queueList.clear();
            Music2Service.queueList.addAll(trackList);
            Music2Service.currentIndex = targetIdx;
            Music2Service.sourceTitle = "RECENTS";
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

        if (lower.endsWith(".pdf")) {
            Intent intent = new Intent(this, PdfViewerActivity.class);
            intent.putExtra(PdfViewerActivity.EXTRA_FILE_PATH, item.path);
            startActivity(intent);
            return;
        }

        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            Intent intent = new Intent(this, HtmlViewerActivity.class);
            intent.putExtra(HtmlViewerActivity.EXTRA_FILE_PATH, item.path);
            startActivity(intent);
            return;
        }

        if (lower.endsWith(".java") || lower.endsWith(".xml") || lower.endsWith(".php") ||
                lower.endsWith(".json") || lower.endsWith(".txt") || lower.endsWith(".js") || lower.endsWith(".css")) {
            Intent intent = new Intent(this, CodeEditorActivity.class);
            intent.putExtra(CodeEditorActivity.EXTRA_FILE_PATH, item.path);
            startActivity(intent);
            return;
        }

        if (lower.endsWith(".apk")) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(this, "Please allow 'Install unknown apps' permission", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                return;
            }
            Uri apkUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", item.file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return;
        }

        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", item.file);
            String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(item.file).toString());
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US));
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mime != null ? mime : "*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(Intent.createChooser(intent, "Open with"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open this file", Toast.LENGTH_SHORT).show();
        }
    }

    private void showCreateZipDialog(final List<RecentFileItem> targets) {
        if (targets.isEmpty()) return;

        final Dialog zipDialog = createModernDialog();
        LinearLayout root = createModernDialogBox(zipDialog, "Create ZIP (" + targets.size() + " file(s))");

        TextView tvSub = new TextView(this);
        tvSub.setText("Password is optional. Leave blank for normal ZIP.");
        tvSub.setTextSize(12);
        tvSub.setTextColor(Color.parseColor("#5F6368"));
        tvSub.setPadding(0, 6, 0, 16);
        root.addView(tvSub);

        final TextView tvZipLabel = new TextView(this);
        tvZipLabel.setText("ZIP file name");
        tvZipLabel.setTextSize(12);
        tvZipLabel.setTypeface(null, Typeface.BOLD);
        tvZipLabel.setTextColor(COLOR_PRIMARY_ACCENT);
        tvZipLabel.setPadding(12, 0, 0, 6);
        root.addView(tvZipLabel);

        final EditText etZipName = new EditText(this);
        etZipName.setText("Recent_" + System.currentTimeMillis() + ".zip");
        etZipName.setSingleLine(true);
        etZipName.setTextColor(Color.parseColor("#1F1F1F"));
        etZipName.setTextSize(14);
        etZipName.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, COLOR_PRIMARY_ACCENT);
        etZipName.setBackground(inputBg);
        root.addView(etZipName);

        TextView tvOptLabel = new TextView(this);
        tvOptLabel.setText("Optional password");
        tvOptLabel.setTextSize(12);
        tvOptLabel.setTextColor(Color.parseColor("#5F6368"));
        tvOptLabel.setPadding(12, 18, 0, 6);
        root.addView(tvOptLabel);

        final EditText etPassword = new EditText(this);
        etPassword.setHint("Leave blank if none");
        etPassword.setSingleLine(true);
        etPassword.setTextColor(Color.parseColor("#1F1F1F"));
        etPassword.setHintTextColor(Color.parseColor("#80868B"));
        etPassword.setTextSize(14);
        etPassword.setPadding(28, 24, 28, 24);
        GradientDrawable optBg = new GradientDrawable();
        optBg.setColor(Color.parseColor("#F8FAFC"));
        optBg.setCornerRadius(20f);
        optBg.setStroke(2, Color.parseColor("#CBD5E1"));
        etPassword.setBackground(optBg);
        root.addView(etPassword);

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

        MaterialButton btnCreate = new MaterialButton(this);
        btnCreate.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnCreate.setText("Create ZIP");
        btnCreate.setBackgroundColor(COLOR_PRIMARY_ACCENT);
        btnCreate.setTextColor(Color.WHITE);
        btnCreate.setCornerRadius(36);
        btnCreate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String zName = etZipName.getText().toString().trim();
                if (zName.isEmpty()) {
                    triggerInputErrorShake(etZipName, tvZipLabel, COLOR_PRIMARY_ACCENT);
                    return;
                }
                if (!zName.toLowerCase(Locale.US).endsWith(".zip")) zName += ".zip";
                String pwd = etPassword.getText().toString();
                zipDialog.dismiss();
                runZipWithLiveProgress(targets, zName, pwd);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnCreate);
        root.addView(btnRow);

        zipDialog.show();
    }

    private void runZipWithLiveProgress(final List<RecentFileItem> targets, final String zipName, final String password) {
        long total = 0;
        for (RecentFileItem r : targets) total += r.sizeBytes;
        final long finalTotalBytes = Math.max(1L, total);
        final boolean hasPwd = password != null && !password.isEmpty();

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progDialog = createProgressWaveDialog(
                hasPwd ? "Creating Protected ZIP..." : "Creating ZIP Archive...",
                "0.00 MB / " + formatSize(finalTotalBytes),
                cancelled
        );
        final TextView tvPercent = progDialog.findViewById(1001);
        final TextView tvDetail = progDialog.findViewById(1002);
        final WaveProgressView waveView = progDialog.findViewById(1003);
        progDialog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                File dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dlDir.exists()) dlDir.mkdirs();
                final File outZip = new File(dlDir, zipName);

                long doneBytes = 0;
                long startMs = System.currentTimeMillis();

                try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outZip))) {
                    if (hasPwd) {
                        zos.setComment("LOCKED_SHA256:" + sha256Hex(password));
                    }
                    byte[] buf = new byte[8192];
                    for (RecentFileItem item : targets) {
                        if (cancelled.get()) break;
                        try (InputStream in = new FileInputStream(item.file)) {
                            zos.putNextEntry(new ZipEntry(item.name));
                            int len;
                            while (!cancelled.get() && (len = in.read(buf)) > 0) {
                                zos.write(buf, 0, len);
                                doneBytes += len;

                                final long curDone = doneBytes;
                                final int pctDone = Math.min(100, (int) ((curDone * 100L) / finalTotalBytes));
                                final int pctRem = Math.max(0, 100 - pctDone);
                                long elapsed = Math.max(1L, System.currentTimeMillis() - startMs);
                                long speed = curDone / elapsed;
                                long remSec = speed > 0 ? ((finalTotalBytes - curDone) / speed) / 1000L : 0L;
                                final String timeStr = remSec + "s left";

                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        waveView.setProgressPercent(pctDone);
                                        tvPercent.setText("Done: " + pctDone + "% • Remaining: " + pctRem + "%");
                                        tvDetail.setText(formatSize(curDone) + " / " + formatSize(finalTotalBytes) + " • " + timeStr);
                                    }
                                });
                            }
                            zos.closeEntry();
                        }
                    }
                    if (!cancelled.get()) {
                        MediaScannerConnection.scanFile(RecentsActivity.this, new String[]{outZip.getAbsolutePath()}, null, null);
                    } else if (outZip.exists()) {
                        outZip.delete();
                    }
                } catch (Exception ignored) {}

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        progDialog.dismiss();
                        exitSelectionMode();
                        loadRecentFiles();
                        showBottomBanner(cancelled.get() ? "Cancelled" : ("ZIP saved to Downloads/" + zipName));
                    }
                });
            }
        });
    }

    private void moveFilesToSafeFolderWithProgress(final List<RecentFileItem> targets) {
        if (targets.isEmpty()) return;

        long total = 0;
        for (RecentFileItem r : targets) total += r.sizeBytes;
        final long finalTotalBytes = Math.max(1L, total);

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progDialog = createProgressWaveDialog(
                "Moving to Safe folder...",
                "0.00 MB / " + formatSize(finalTotalBytes),
                cancelled
        );
        final TextView tvPercent = progDialog.findViewById(1001);
        final TextView tvDetail = progDialog.findViewById(1002);
        final WaveProgressView waveView = progDialog.findViewById(1003);
        progDialog.show();

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                long movedBytes = 0;
                long startMs = System.currentTimeMillis();
                List<String> deletedPaths = new ArrayList<String>();

                for (RecentFileItem item : targets) {
                    if (cancelled.get()) break;
                    try {
                        File dest = new File(safeDir, System.currentTimeMillis() + "_" + item.name);
                        InputStream in = new FileInputStream(item.file);
                        OutputStream out = new FileOutputStream(dest);
                        byte[] buf = new byte[8192];
                        int len;
                        while (!cancelled.get() && (len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                            movedBytes += len;

                            final long curMoved = movedBytes;
                            final int pctDone = Math.min(100, (int) ((curMoved * 100L) / finalTotalBytes));
                            final int pctRem = Math.max(0, 100 - pctDone);
                            long elapsed = Math.max(1L, System.currentTimeMillis() - startMs);
                            long speed = curMoved / elapsed;
                            long remSec = speed > 0 ? ((finalTotalBytes - curMoved) / speed) / 1000L : 0L;
                            final String timeStr = remSec + "s left";

                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    waveView.setProgressPercent(pctDone);
                                    tvPercent.setText("Done: " + pctDone + "% • Remaining: " + pctRem + "%");
                                    tvDetail.setText(formatSize(curMoved) + " / " + formatSize(finalTotalBytes) + " • " + timeStr);
                                }
                            });
                        }
                        in.close();
                        out.close();

                        if (!cancelled.get()) {
                            if (item.file.delete()) deletedPaths.add(item.path);
                            starredPaths.remove(item.path);

                            SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                            Set<String> set = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                            set.add(dest.getAbsolutePath() + "|" + item.name + "|" + item.category + "|0|" + item.sizeBytes);
                            vaultPrefs.edit().putStringSet("vault_items", set).apply();
                        }

                    } catch (Exception ignored) {}
                }

                saveStarredSet();
                if (!deletedPaths.isEmpty()) {
                    MediaScannerConnection.scanFile(RecentsActivity.this, deletedPaths.toArray(new String[0]), null, null);
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        progDialog.dismiss();
                        if (!cancelled.get()) {
                            allRecentFiles.removeAll(targets);
                        }
                        exitSelectionMode();
                        applyFilter();
                        showBottomBanner(cancelled.get() ? "Cancelled" : (targets.size() + " file(s) secured in Safe folder!"));
                    }
                });
            }
        });
    }

    private void showModernDeleteDialog(final List<RecentFileItem> targets) {
        if (targets.isEmpty()) return;

        long tot = 0;
        for (RecentFileItem r : targets) tot += r.sizeBytes;
        final long finalTotBytes = Math.max(1L, tot);

        final Dialog delDialog = createModernDialog();
        LinearLayout root = createModernDialogBox(delDialog, "Delete " + targets.size() + " file(s) permanently?");

        TextView tvMsg = new TextView(this);
        String label = targets.size() == 1 ? targets.get(0).name : (targets.size() + " selected files");
        tvMsg.setText(label + " (" + formatSize(finalTotBytes) + ")\n\nThese files will be permanently erased.");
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

        MaterialButton btnDel = new MaterialButton(this);
        btnDel.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnDel.setText("Delete");
        btnDel.setBackgroundColor(COLOR_DANGER_ACCENT);
        btnDel.setTextColor(Color.WHITE);
        btnDel.setCornerRadius(36);
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                delDialog.dismiss();
                runDeleteWithProgress(targets, finalTotBytes);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnDel);
        root.addView(btnRow);

        delDialog.show();
    }

    private void runDeleteWithProgress(final List<RecentFileItem> targets, final long finalTotBytes) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progDialog = createProgressWaveDialog(
                "Deleting files permanently...",
                "0.00 MB / " + formatSize(finalTotBytes),
                cancelled
        );
        final TextView tvPercent = progDialog.findViewById(1001);
        final TextView tvDetail = progDialog.findViewById(1002);
        final WaveProgressView waveView = progDialog.findViewById(1003);
        progDialog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                long deletedBytes = 0;
                long startMs = System.currentTimeMillis();
                List<String> deletedPaths = new ArrayList<String>();

                for (RecentFileItem item : targets) {
                    if (cancelled.get()) break;
                    long sz = item.sizeBytes;
                    if (item.file.delete()) deletedPaths.add(item.path);
                    starredPaths.remove(item.path);
                    deletedBytes += sz;

                    final long curDel = deletedBytes;
                    final int pctDone = Math.min(100, (int) ((curDel * 100L) / finalTotBytes));
                    final int pctRem = Math.max(0, 100 - pctDone);
                    long elapsed = Math.max(1L, System.currentTimeMillis() - startMs);
                    long speed = curDel / elapsed;
                    long remSec = speed > 0 ? ((finalTotBytes - curDel) / speed) / 1000L : 0L;
                    final String timeStr = remSec + "s left";

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            waveView.setProgressPercent(pctDone);
                            tvPercent.setText("Done: " + pctDone + "% • Remaining: " + pctRem + "%");
                            tvDetail.setText(formatSize(curDel) + " / " + formatSize(finalTotBytes) + " • " + timeStr);
                        }
                    });
                }

                saveStarredSet();
                if (!deletedPaths.isEmpty()) {
                    MediaScannerConnection.scanFile(RecentsActivity.this, deletedPaths.toArray(new String[0]), null, null);
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        progDialog.dismiss();
                        allRecentFiles.removeAll(targets);
                        exitSelectionMode();
                        applyFilter();
                        showBottomBanner(cancelled.get() ? "Cancelled" : "Permanently deleted!");
                    }
                });
            }
        });
    }

    private Dialog createProgressWaveDialog(String titleText, String initialMbText, final AtomicBoolean cancelledFlag) {
        final Dialog progDialog = createModernDialog();
        progDialog.setCancelable(false);
        LinearLayout box = createModernDialogBox(progDialog, titleText);

        TextView tvPercent = new TextView(this);
        tvPercent.setId(1001);
        tvPercent.setText("Done: 0% • Remaining: 100%");
        tvPercent.setTextSize(14);
        tvPercent.setTypeface(null, Typeface.BOLD);
        tvPercent.setTextColor(COLOR_PRIMARY_ACCENT);
        tvPercent.setPadding(0, 18, 0, 8);
        box.addView(tvPercent);

        TextView tvDetail = new TextView(this);
        tvDetail.setId(1002);
        tvDetail.setText(initialMbText + " • 0s left");
        tvDetail.setTextSize(12);
        tvDetail.setTextColor(Color.parseColor("#5F6368"));
        tvDetail.setPadding(0, 0, 0, 12);
        box.addView(tvDetail);

        WaveProgressView waveView = new WaveProgressView(this);
        waveView.setId(1003);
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
                cancelledFlag.set(true);
                progDialog.dismiss();
            }
        });
        box.addView(btnCancel);

        return progDialog;
    }

    private void showModernInfoSheet(RecentFileItem item) {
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
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor("#D0D5DD"));
        pillBg.setCornerRadius(5f);
        handle.setBackground(pillBg);
        root.addView(handle);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(item.name);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#1F1F1F"));
        root.addView(tvTitle);

        MaterialCardView detailsCard = new MaterialCardView(this);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.setMargins(0, 24, 0, 28);
        detailsCard.setLayoutParams(dLp);
        detailsCard.setCardBackgroundColor(Color.parseColor("#F8F9FA"));
        detailsCard.setRadius(32f);
        detailsCard.setCardElevation(0f);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(32, 24, 32, 24);

        String dateStr = DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(item.dateModifiedMs)).toString();
        col.addView(createInfoRow("Category", item.category));
        col.addView(createInfoRow("File Size", formatSize(item.sizeBytes)));
        col.addView(createInfoRow("Last Modified", dateStr));
        col.addView(createInfoRow("Storage Location", item.path));

        detailsCard.addView(col);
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

    private LinearLayout createInfoRow(String label, String val) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 10, 0, 10);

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

    private void toggleSelection(RecentFileItem item) {
        if (selectedItems.contains(item)) selectedItems.remove(item);
        else selectedItems.add(item);
        updateSelectionToolbar();
    }

    private void updateSelectionToolbar() {
        if (selectedItems.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            layoutRecNormalBar.setVisibility(View.GONE);
            layoutRecSearchBar.setVisibility(View.GONE);
            layoutRecSelectionBar.setVisibility(View.VISIBLE);
            tvRecSelCount.setText(selectedItems.size() + " selected");

            long tot = 0;
            for (RecentFileItem r : selectedItems) tot += r.sizeBytes;
            tvRecSelSize.setText(formatSize(tot));
            adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedItems.clear();
        layoutRecSelectionBar.setVisibility(View.GONE);
        layoutRecNormalBar.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format(Locale.US, "%02x", b));
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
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
        } catch (Exception ignored) {}
        return null;
    }

    private void loadThumb(final RecentFileItem item, final ImageView iv) {
        final String lower = item.name.toLowerCase(Locale.US);
        iv.setTag(item.path);
        Bitmap cached = thumbCache.get(item.path);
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

        if ("Videos".equals(item.category)) {
            iv.setImageResource(R.drawable.ic_video);
            iv.setColorFilter(Color.parseColor("#D93025"), PorterDuff.Mode.SRC_IN);
        } else if ("Audio".equals(item.category)) {
            iv.setImageResource(R.drawable.ic_audio);
            iv.setColorFilter(COLOR_SECONDARY_ACCENT, PorterDuff.Mode.SRC_IN);
        } else if ("Images".equals(item.category)) {
            iv.setImageResource(R.drawable.ic_image);
            iv.setColorFilter(COLOR_PRIMARY_ACCENT, PorterDuff.Mode.SRC_IN);
        } else if (lower.endsWith(".apk")) {
            iv.setImageResource(R.drawable.ic_apps);
            iv.setColorFilter(Color.parseColor("#188038"), PorterDuff.Mode.SRC_IN);
        } else {
            iv.setImageResource(R.drawable.ic_file_doc);
            iv.setColorFilter(COLOR_PRIMARY_ACCENT, PorterDuff.Mode.SRC_IN);
        }

        if ("Videos".equals(item.category) || "Images".equals(item.category) || "Audio".equals(item.category) || lower.endsWith(".apk")) {
            workerExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    Bitmap bmp = null;
                    if (lower.endsWith(".apk")) {
                        bmp = extractApkIconBitmap(item.path);
                    } else if ("Images".equals(item.category)) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inSampleSize = 4;
                        bmp = BitmapFactory.decodeFile(item.path, opts);
                    } else if ("Videos".equals(item.category)) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            try { bmp = ThumbnailUtils.createVideoThumbnail(item.file, new Size(240, 240), null); } catch (Exception ignored) {}
                        }
                        if (bmp == null) bmp = ThumbnailUtils.createVideoThumbnail(item.path, MediaStore.Video.Thumbnails.MINI_KIND);
                    } else {
                        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                        try {
                            mmr.setDataSource(item.path);
                            byte[] art = mmr.getEmbeddedPicture();
                            if (art != null) bmp = BitmapFactory.decodeByteArray(art, 0, art.length);
                        } catch (Exception ignored) {
                        } finally {
                            try { mmr.release(); } catch (Exception ignored) {}
                        }
                    }

                    if (bmp != null) {
                        thumbCache.put(item.path, bmp);
                        final Bitmap finalBmp = bmp;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (item.path.equals(iv.getTag())) {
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
        if (isSelectionMode) exitSelectionMode();
        else if (layoutRecSearchBar.getVisibility() == View.VISIBLE) closeSearchBar();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        workerExecutor.shutdownNow();
    }

    class RecentsAdapter extends RecyclerView.Adapter<RecentsAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            final RecentFileItem item = displayedRecentFiles.get(position);
            holder.tvAudioTitle.setText(item.name);
            String dateStr = DateFormat.format("MMM dd, yyyy", new Date(item.dateModifiedMs)).toString();
            holder.tvAudioMeta.setText(item.category + " • " + formatSize(item.sizeBytes) + " • " + dateStr);

            loadThumb(item, holder.ivAudioItemThumb);

            if (holder.ivAudioStarBadge != null) {
                holder.ivAudioStarBadge.setVisibility(starredPaths.contains(item.path) ? View.VISIBLE : View.GONE);
            }

            boolean isSelected = selectedItems.contains(item);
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
                holder.cardAudioItem.setCardBackgroundColor(Color.WHITE);
                holder.ivAudioMore.setVisibility(View.VISIBLE);
                holder.ivAudioCheck.setVisibility(View.GONE);
            }

            holder.cardAudioItem.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSelectionMode) toggleSelection(item);
                    else openRecentItem(item);
                }
            });

            holder.cardAudioItem.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    toggleSelection(item);
                    return true;
                }
            });

            holder.ivAudioMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(RecentsActivity.this, v);
                    popup.getMenu().add("Open");
                    popup.getMenu().add("Create ZIP");
                    popup.getMenu().add(starredPaths.contains(item.path) ? "Remove from Starred" : "Add to Starred");
                    popup.getMenu().add("Move to Safe folder");
                    popup.getMenu().add("File info");
                    popup.getMenu().add("Share");
                    popup.getMenu().add("Delete");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem menuItem) {
                            String ch = menuItem.getTitle().toString();
                            if (ch.equals("Open")) {
                                openRecentItem(item);
                            } else if (ch.equals("Create ZIP")) {
                                List<RecentFileItem> single = new ArrayList<RecentFileItem>();
                                single.add(item);
                                showCreateZipDialog(single);
                            } else if (ch.contains("Starred")) {
                                if (starredPaths.contains(item.path)) starredPaths.remove(item.path);
                                else starredPaths.add(item.path);
                                saveStarredSet();
                                adapter.notifyDataSetChanged();
                            } else if (ch.equals("Move to Safe folder")) {
                                List<RecentFileItem> single = new ArrayList<RecentFileItem>();
                                single.add(item);
                                moveFilesToSafeFolderWithProgress(single);
                            } else if (ch.equals("File info")) {
                                showModernInfoSheet(item);
                            } else if (ch.equals("Share")) {
                                Uri u = FileProvider.getUriForFile(RecentsActivity.this, getPackageName() + ".fileprovider", item.file);
                                Intent in = new Intent(Intent.ACTION_SEND);
                                in.setType("*/*");
                                in.putExtra(Intent.EXTRA_STREAM, u);
                                in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                startActivity(Intent.createChooser(in, "Share"));
                            } else if (ch.equals("Delete")) {
                                List<RecentFileItem> single = new ArrayList<RecentFileItem>();
                                single.add(item);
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
            return displayedRecentFiles.size();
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
            if (recyclerRecents != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerRecents.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedItems.clear();
            selectedItems.addAll(displayedRecentFiles);
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedItems.size() + "টি রিসেন্ট ফাইল সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedRecentFiles.size());
            String itemName = intent != null ? intent.getStringExtra("item_name") : null;
            selectedItems.clear();
            if (!idxs.isEmpty()) {
                for (int pos : idxs) selectedItems.add(displayedRecentFiles.get(pos));
            } else if (itemName != null && !itemName.trim().isEmpty()) {
                String q = itemName.trim().toLowerCase(Locale.US);
                for (RecentFileItem r : displayedRecentFiles) {
                    if (r.name != null && r.name.toLowerCase(Locale.US).contains(q)) {
                        selectedItems.add(r);
                    }
                }
            }
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedItems.size() + "টি ফাইল সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedRecentFiles.size());
            RecentFileItem target = null;
            if (!idxs.isEmpty()) target = displayedRecentFiles.get(idxs.get(0));
            else if (intent != null && intent.getStringExtra("item_name") != null) {
                String q = intent.getStringExtra("item_name").trim().toLowerCase(Locale.US);
                for (RecentFileItem r : displayedRecentFiles) {
                    if (r.name != null && r.name.toLowerCase(Locale.US).contains(q)) {
                        target = r;
                        break;
                    }
                }
            }
            if (target != null) {
                openRecentItem(target);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), target.name + " ওপেন করা হয়েছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("rename_item".equals(cmd)) {
            RecentFileItem target = !selectedItems.isEmpty() ? selectedItems.iterator().next() : null;
            String newName = intent != null ? intent.getStringExtra("new_name") : null;
            if (target != null && newName != null && !newName.trim().isEmpty() && target.file != null) {
                File dest = new File(target.file.getParentFile(), newName.trim());
                if (target.file.renameTo(dest)) {
                    target.file = dest;
                    target.name = dest.getName();
                    target.path = dest.getAbsolutePath();
                    exitSelectionMode();
                    if (adapter != null) adapter.notifyDataSetChanged();
                    NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম সম্পন্ন হয়েছে: " + dest.getName(), speakResult);
                    return true;
                }
            }
            return false;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            showModernDeleteDialog(new ArrayList<RecentFileItem>(selectedItems));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ডিলিট ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("share_selected".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            ArrayList<Uri> uris = new ArrayList<Uri>();
            for (RecentFileItem item : selectedItems) {
                if (item.file != null) uris.add(FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", item.file));
            }
            Intent in = new Intent(Intent.ACTION_SEND_MULTIPLE);
            in.setType("*/*");
            in.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(in, "Share Files"));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "শেয়ার অপশন খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            for (RecentFileItem r : selectedItems) {
                if (r.path != null) {
                    if (starredPaths.contains(r.path)) starredPaths.remove(r.path);
                    else starredPaths.add(r.path);
                }
            }
            saveStarredSet();
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Starred আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            moveFilesToSafeFolderWithProgress(new ArrayList<RecentFileItem>(selectedItems));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Recents: মোট ").append(displayedRecentFiles.size()).append("টি ফাইল");
        if (!selectedItems.isEmpty()) sb.append(", সিলেক্টেড ").append(selectedItems.size()).append("টি");
        sb.append("। তালিকা: ");
        int lim = Math.min(12, displayedRecentFiles.size());
        for (int i = 0; i < lim; i++) {
            sb.append(i + 1).append(". ").append(displayedRecentFiles.get(i).name).append("; ");
        }
        return sb.toString();
    }

}