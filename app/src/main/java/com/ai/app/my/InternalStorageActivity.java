package com.ai.app.my;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.media.RingtoneManager;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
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
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.documentfile.provider.DocumentFile;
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
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.Stack;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class InternalStorageActivity extends AppCompatActivity implements NexFileCommandBus.DirectUiController {

    private static final int COLOR_PRIMARY_ACCENT = Color.parseColor("#0D9488"); // Teal
    private static final int COLOR_SECONDARY_ACCENT = Color.parseColor("#6366F1"); // Indigo
    private static final int COLOR_DANGER_ACCENT = Color.parseColor("#E11D48"); // Rose

    // Global Theme Mode Keys (controlled from NexFileHomeActivity)
    private static final String MODE_DEFAULT = "default";
    private static final String MODE_DARK = "dark";
    private static final String MODE_AUTO = "auto";
    private static final String MODE_3D = "3d";
    private static final String MODE_BUTTERFLY = "butterfly";
    private static final String MODE_CUSTOM = "custom";

    private RelativeLayout rootInternalStorage, topStorageHeader;
    private LinearLayout layoutStorageNormalBar, layoutStorageSearchBar, layoutStorageSelectionBar, layoutEmptyStorage, layoutBreadcrumbBar;
    private HorizontalScrollView layoutBreadcrumbScroll;
    private FrameLayout layoutTheme3dOverlay, fabNewFolder;
    private TextView tvStorageTitle, tvStorageSelCount, tvEmptyStorageTitle, tvBottomBanner;
    private EditText etStorageSearch;
    private RecyclerView recyclerStorage;
    private MaterialCardView cardBottomBanner;
    private ImageView ivFabFolderIcon, ivStorageThemeBg;
    private ThemeScene3DView themeScene3DView;

    private File rootStorageDir;
    private File currentDirectory;
    private File diskThumbCacheDir;
    private File pendingSafGrantDir;
    private final Stack<File> folderHistory = new Stack<>();

    private List<StorageEntry> allEntries = new ArrayList<>();
    private List<StorageEntry> globalSearchPool = new ArrayList<>();
    private volatile boolean isGlobalSearchPoolLoaded = false;
    private boolean isFirstResume = true;
    private final AtomicInteger searchToken = new AtomicInteger(0);

    private List<StorageEntry> displayedEntries = new ArrayList<>();
    private final Set<StorageEntry> selectedEntries = new HashSet<>();
    private final Set<String> starredPaths = Collections.synchronizedSet(new HashSet<String>());

    private boolean isSelectionMode = false;
    private String currentThemeMode = MODE_DEFAULT;
    private boolean isNightMode = false;
    private boolean showHiddenFiles = false;
    private String searchQuery = "";
    private int sortMode = 0;

    private StorageAdapter adapter;
    private ActivityResultLauncher<Intent> safFolderPickerLauncher;

    // Cache size measured in KB (~12 MB cap)
    private final LruCache<String, Bitmap> thumbCache = new LruCache<String, Bitmap>(12288) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            int kb = value.getByteCount() / 1024;
            return Math.max(1, kb);
        }
    };

    private final ExecutorService workerExecutor = Executors.newFixedThreadPool(6);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Runnable hideBannerRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardBottomBanner != null) cardBottomBanner.setVisibility(View.GONE);
        }
    };

    static class StorageEntry {
        final File file;
        final DocumentFile docFile;
        final String displayName;
        final boolean isDirectory;
        final long sizeBytes;
        final long lastModifiedMs;

        StorageEntry(File file) {
            this.file = file;
            this.docFile = null;
            this.displayName = file.getName();
            this.isDirectory = file.isDirectory();
            this.lastModifiedMs = file.lastModified();
            this.sizeBytes = isDirectory ? 0L : file.length();
        }

        StorageEntry(DocumentFile docFile, String virtualPath) {
            this.docFile = docFile;
            this.file = new File(virtualPath);
            this.displayName = docFile.getName() != null ? docFile.getName() : file.getName();
            this.isDirectory = docFile.isDirectory();
            this.lastModifiedMs = docFile.lastModified();
            this.sizeBytes = isDirectory ? 0L : docFile.length();
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) return true;
            if (!(o instanceof StorageEntry)) return false;
            StorageEntry that = (StorageEntry) o;
            return Objects.equals(file.getAbsolutePath(), that.file.getAbsolutePath());
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(file.getAbsolutePath());
        }
    }

    static class ZipPreviewEntry {
        final String name;
        final long size;
        final boolean isDir;

        ZipPreviewEntry(String name, long size, boolean isDir) {
            this.name = name;
            this.size = size;
            this.isDir = isDir;
        }
    }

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

        void setColors(int active, int track) {
            this.activeColor = active;
            this.trackColor = track;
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

    /**
     * Realistic 3D Tree leaning in from the middle-right towards screen center +
     * Distinct shimmering-wing butterflies in multiple color variations.
     */
    static class ThemeScene3DView extends View {
        private String sceneMode = "none";
        private float leanProgress = 0f;
        private float swayPhase = 0f;
        private float shimmerTime = 0f;

        private final Paint trunkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint branchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint foliagePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint foliageHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wingInnerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparklePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Random random = new Random(42);
        private final List<ButterflySpec> butterflies = new ArrayList<>();

        private final Runnable tickRunnable = new Runnable() {
            @Override
            public void run() {
                if (!"none".equals(sceneMode)) {
                    if (leanProgress < 1f) {
                        leanProgress = Math.min(1f, leanProgress + 0.025f);
                    }
                    swayPhase += 0.035f;
                    shimmerTime += 0.16f;
                    updateButterflies();
                    invalidate();
                    handler.postDelayed(this, 24);
                }
            }
        };

        static class ButterflySpec {
            float x, y;
            float vx, vy;
            float size;
            float flapPhase;
            float shimmerSeed;
            int primaryColor;
            int secondaryColor;

            ButterflySpec(float x, float y, float vx, float vy, float size, float seed, int c1, int c2) {
                this.x = x;
                this.y = y;
                this.vx = vx;
                this.vy = vy;
                this.size = size;
                this.flapPhase = seed * 3f;
                this.shimmerSeed = seed;
                this.primaryColor = c1;
                this.secondaryColor = c2;
            }
        }

        ThemeScene3DView(Context context) {
            super(context);
            setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            trunkPaint.setStyle(Paint.Style.FILL);
            branchPaint.setStyle(Paint.Style.STROKE);
            branchPaint.setStrokeCap(Paint.Cap.ROUND);
            foliagePaint.setStyle(Paint.Style.FILL);
            foliageHighlightPaint.setStyle(Paint.Style.FILL);
            wingPaint.setStyle(Paint.Style.FILL);
            wingInnerPaint.setStyle(Paint.Style.FILL);
            sparklePaint.setStyle(Paint.Style.FILL);
            bodyPaint.setStyle(Paint.Style.FILL);
            bodyPaint.setColor(Color.parseColor("#1E1B4B"));

            initButterflies();
        }

        private void initButterflies() {
            butterflies.clear();
            int[][] palettePairs = {
                    {Color.parseColor("#FF4D94"), Color.parseColor("#A855F7")},
                    {Color.parseColor("#22D3EE"), Color.parseColor("#3B82F6")},
                    {Color.parseColor("#FACC15"), Color.parseColor("#F97316")},
                    {Color.parseColor("#34D399"), Color.parseColor("#059669")},
                    {Color.parseColor("#F472B6"), Color.parseColor("#FDE047")},
                    {Color.parseColor("#C084FC"), Color.parseColor("#60A5FA")}
            };
            for (int i = 0; i < 7; i++) {
                int[] pair = palettePairs[i % palettePairs.length];
                butterflies.add(new ButterflySpec(
                        200 + random.nextInt(500),
                        240 + random.nextInt(900),
                        (random.nextFloat() - 0.5f) * 3.2f,
                        -1.1f - random.nextFloat() * 1.4f,
                        24f + random.nextFloat() * 16f,
                        i * 1.37f,
                        pair[0],
                        pair[1]
                ));
            }
        }

        void setSceneMode(String mode) {
            if (MODE_3D.equals(mode)) {
                this.sceneMode = "3d_tree";
                this.leanProgress = 0.05f;
                startLoop();
            } else if (MODE_BUTTERFLY.equals(mode)) {
                this.sceneMode = "butterfly_3d";
                this.leanProgress = 0.05f;
                startLoop();
            } else {
                this.sceneMode = "none";
                this.leanProgress = 0f;
                handler.removeCallbacks(tickRunnable);
                invalidate();
            }
        }

        private void startLoop() {
            handler.removeCallbacks(tickRunnable);
            handler.post(tickRunnable);
        }

        private void updateButterflies() {
            int w = Math.max(1, getWidth());
            int h = Math.max(1, getHeight());
            for (int i = 0; i < butterflies.size(); i++) {
                ButterflySpec b = butterflies.get(i);
                b.flapPhase += 0.34f;
                b.x += b.vx + (float) Math.sin(shimmerTime * 0.4f + b.shimmerSeed) * 1.4f;
                b.y += b.vy + (float) Math.cos(shimmerTime * 0.5f + b.shimmerSeed) * 1.1f;

                if (b.x < 40) b.vx = Math.abs(b.vx) + 0.6f;
                if (b.x > w - 40) b.vx = -Math.abs(b.vx) - 0.6f;
                if (b.y < 140) b.vy = Math.abs(b.vy) * 0.8f + 0.5f;
                if (b.y > h - 140) b.vy = -Math.abs(b.vy) - 0.8f;
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (!"none".equals(sceneMode)) startLoop();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            handler.removeCallbacks(tickRunnable);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if ("none".equals(sceneMode)) return;

            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float eased = 1f - (float) Math.pow(1f - leanProgress, 3f);

            float anchorX = w * 0.94f;
            float anchorY = h * 0.56f;
            float swayAngle = (float) Math.sin(swayPhase) * 2.5f;

            canvas.save();
            canvas.translate(anchorX, anchorY);
            float tiltDeg = (-28f * eased) + swayAngle;
            canvas.rotate(tiltDeg);

            drawRealistic3DTree(canvas, w, h);
            canvas.restore();

            int count = "butterfly_3d".equals(sceneMode) ? butterflies.size() : 3;
            for (int i = 0; i < count; i++) {
                drawShimmerButterfly(canvas, butterflies.get(i));
            }
        }

        private void drawRealistic3DTree(Canvas canvas, float w, float h) {
            float treeHeight = Math.min(h * 0.44f, 430f);
            float baseThickness = Math.max(22f, w * 0.036f);

            Path trunkPath = new Path();
            trunkPath.moveTo(-baseThickness * 0.65f, 18f);
            trunkPath.quadTo(-baseThickness * 0.35f, -treeHeight * 0.45f, -baseThickness * 0.28f, -treeHeight * 0.85f);
            trunkPath.lineTo(baseThickness * 0.28f, -treeHeight * 0.85f);
            trunkPath.quadTo(baseThickness * 0.45f, -treeHeight * 0.45f, baseThickness * 0.65f, 18f);
            trunkPath.close();

            LinearGradient trunkGrad = new LinearGradient(
                    -baseThickness * 0.65f, 0f, baseThickness * 0.65f, 0f,
                    new int[]{
                            Color.parseColor("#3E2314"),
                            Color.parseColor("#7C4727"),
                            Color.parseColor("#A4633B"),
                            Color.parseColor("#4A2A18")
                    },
                    null, Shader.TileMode.CLAMP
            );
            trunkPaint.setShader(trunkGrad);
            trunkPaint.setAlpha(220);
            canvas.drawPath(trunkPath, trunkPaint);

            branchPaint.setColor(Color.parseColor("#6B3E23"));
            branchPaint.setAlpha(215);

            branchPaint.setStrokeWidth(baseThickness * 0.36f);
            canvas.drawLine(0f, -treeHeight * 0.42f, -treeHeight * 0.34f, -treeHeight * 0.68f, branchPaint);

            branchPaint.setStrokeWidth(baseThickness * 0.30f);
            canvas.drawLine(0f, -treeHeight * 0.56f, treeHeight * 0.26f, -treeHeight * 0.78f, branchPaint);

            branchPaint.setStrokeWidth(baseThickness * 0.25f);
            canvas.drawLine(0f, -treeHeight * 0.72f, -treeHeight * 0.14f, -treeHeight * 0.96f, branchPaint);

            int deepLeaf = "butterfly_3d".equals(sceneMode) ? Color.parseColor("#5B21B6") : Color.parseColor("#065F46");
            int midLeaf = "butterfly_3d".equals(sceneMode) ? Color.parseColor("#8B5CF6") : Color.parseColor("#10B981");
            int lightLeaf = "butterfly_3d".equals(sceneMode) ? Color.parseColor("#F472B6") : Color.parseColor("#34D399");

            float[][] clusters = {
                    {-treeHeight * 0.36f, -treeHeight * 0.72f, treeHeight * 0.24f},
                    {treeHeight * 0.28f, -treeHeight * 0.80f, treeHeight * 0.22f},
                    {-treeHeight * 0.08f, -treeHeight * 0.96f, treeHeight * 0.27f},
                    {-treeHeight * 0.20f, -treeHeight * 0.82f, treeHeight * 0.25f}
            };

            for (float[] c : clusters) {
                foliagePaint.setColor(deepLeaf);
                foliagePaint.setAlpha(155);
                canvas.drawCircle(c[0], c[1] + 8f, c[2], foliagePaint);

                RadialGradient leafGrad = new RadialGradient(
                        c[0] - c[2] * 0.25f, c[1] - c[2] * 0.25f, c[2] * 1.1f,
                        new int[]{lightLeaf, midLeaf, deepLeaf},
                        null, Shader.TileMode.CLAMP
                );
                foliageHighlightPaint.setShader(leafGrad);
                foliageHighlightPaint.setAlpha(175);
                canvas.drawCircle(c[0], c[1], c[2] * 0.92f, foliageHighlightPaint);
            }
        }

        private void drawShimmerButterfly(Canvas canvas, ButterflySpec b) {
            float wingSpread = 0.28f + 0.72f * Math.abs((float) Math.sin(b.flapPhase));
            float wingW = b.size * wingSpread;
            float wingH = b.size * 0.72f;

            float shimmerWave = 0.5f + 0.5f * (float) Math.sin(shimmerTime * 2.2f + b.shimmerSeed * 5f);
            int shimmerAlpha = (int) (110 + shimmerWave * 145);

            canvas.save();
            canvas.translate(b.x, b.y);

            for (int side : new int[]{-1, 1}) {
                canvas.save();
                canvas.scale(side, 1f);

                wingPaint.setColor(b.primaryColor);
                wingPaint.setAlpha(215);
                Path upperWing = new Path();
                upperWing.moveTo(0f, 0f);
                upperWing.cubicTo(wingW * 0.9f, -wingH * 1.15f, wingW * 1.35f, -wingH * 0.1f, wingW * 0.45f, wingH * 0.15f);
                upperWing.close();
                canvas.drawPath(upperWing, wingPaint);

                wingInnerPaint.setColor(b.secondaryColor);
                wingInnerPaint.setAlpha(195);
                Path lowerWing = new Path();
                lowerWing.moveTo(0f, wingH * 0.05f);
                lowerWing.cubicTo(wingW * 0.95f, wingH * 0.25f, wingW * 0.75f, wingH * 1.1f, 0f, wingH * 0.75f);
                lowerWing.close();
                canvas.drawPath(lowerWing, wingInnerPaint);

                sparklePaint.setColor(Color.WHITE);
                sparklePaint.setAlpha(shimmerAlpha);
                canvas.drawCircle(wingW * 0.78f, -wingH * 0.42f, 2.4f + shimmerWave * 2.2f, sparklePaint);
                canvas.drawCircle(wingW * 0.52f, wingH * 0.45f, 1.8f + shimmerWave * 1.8f, sparklePaint);

                canvas.restore();
            }

            canvas.drawOval(-2.5f, -wingH * 0.45f, 2.5f, wingH * 0.65f, bodyPaint);
            canvas.restore();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        registerSafLauncher();
        setContentView(R.layout.internal_storage);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        diskThumbCacheDir = new File(getCacheDir(), ".VideoThumbs");
        if (!diskThumbCacheDir.exists()) diskThumbCacheDir.mkdirs();

        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        rootStorageDir = Environment.getExternalStorageDirectory();
        if (rootStorageDir == null) {
            rootStorageDir = getFilesDir();
        }
        currentDirectory = rootStorageDir;
        String extraFolder = getIntent() != null ? getIntent().getStringExtra(NexFileCommandBus.EXTRA_FOLDER_PATH) : null;
        if (extraFolder != null && !extraFolder.trim().isEmpty()) {
            File targetDir = new File(extraFolder.trim());
            if (targetDir.exists() && targetDir.isDirectory()) {
                currentDirectory = targetDir;
            }
        }
        folderHistory.clear();

        loadStarredSet();
        initViews();
        attachBottomBanner();
        applyGlobalThemeFromPrefs();
        setupListeners();
        setupModernBackHandler();
        openDirectory(currentDirectory, false);
    }

    private void applyGlobalThemeFromPrefs() {
        SharedPreferences themePrefs = getSharedPreferences("StorageThemePrefs", MODE_PRIVATE);
        showHiddenFiles = themePrefs.getBoolean("show_hidden", false);

        String mode = themePrefs.getString("theme_mode", null);
        if (mode == null) {
            boolean legacyNight = themePrefs.getBoolean("night_mode", false);
            mode = legacyNight ? MODE_DARK : MODE_DEFAULT;
        }
        currentThemeMode = mode;

        if (MODE_AUTO.equals(mode)) {
            int uiMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            isNightMode = (uiMode == Configuration.UI_MODE_NIGHT_YES);
        } else if (MODE_DARK.equals(mode) || MODE_3D.equals(mode) || MODE_BUTTERFLY.equals(mode) || MODE_CUSTOM.equals(mode)) {
            isNightMode = true;
        } else {
            isNightMode = false;
        }

        int bgColor;
        int barColor;
        int crumbColor;
        int fabBgColor;
        int accent = getActiveAccentColor();

        if (ivStorageThemeBg != null) {
            ivStorageThemeBg.setVisibility(View.GONE);
            ivStorageThemeBg.clearColorFilter();
        }
        if (layoutTheme3dOverlay != null) {
            layoutTheme3dOverlay.setVisibility(View.GONE);
        }
        if (themeScene3DView != null) {
            themeScene3DView.setSceneMode("none");
        }

        if (MODE_3D.equals(mode)) {
            bgColor = Color.parseColor("#051A16");
            barColor = Color.parseColor("#0B2A24");
            crumbColor = Color.parseColor("#09221D");
            fabBgColor = Color.parseColor("#113E36");
            if (ivStorageThemeBg != null) {
                GradientDrawable grad3d = new GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        new int[]{Color.parseColor("#041E19"), Color.parseColor("#09362E"), Color.parseColor("#071622")}
                );
                ivStorageThemeBg.setImageDrawable(grad3d);
                ivStorageThemeBg.setVisibility(View.VISIBLE);
            }
            if (layoutTheme3dOverlay != null && themeScene3DView != null) {
                layoutTheme3dOverlay.setVisibility(View.VISIBLE);
                themeScene3DView.setSceneMode(MODE_3D);
            }
        } else if (MODE_BUTTERFLY.equals(mode)) {
            bgColor = Color.parseColor("#120922");
            barColor = Color.parseColor("#1D1036");
            crumbColor = Color.parseColor("#180C2D");
            fabBgColor = Color.parseColor("#311857");
            if (ivStorageThemeBg != null) {
                GradientDrawable gradButterfly = new GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        new int[]{Color.parseColor("#18092C"), Color.parseColor("#35104E"), Color.parseColor("#130F36")}
                );
                ivStorageThemeBg.setImageDrawable(gradButterfly);
                ivStorageThemeBg.setVisibility(View.VISIBLE);
            }
            if (layoutTheme3dOverlay != null && themeScene3DView != null) {
                layoutTheme3dOverlay.setVisibility(View.VISIBLE);
                themeScene3DView.setSceneMode(MODE_BUTTERFLY);
            }
        } else if (MODE_CUSTOM.equals(mode)) {
            bgColor = Color.parseColor("#0B0F1A");
            barColor = Color.parseColor("#99111827");
            crumbColor = Color.parseColor("#80111827");
            fabBgColor = Color.parseColor("#CC1E293B");
            String customPath = themePrefs.getString("custom_bg_path", null);
            if (ivStorageThemeBg != null && customPath != null && new File(customPath).exists()) {
                Bitmap customBmp = BitmapFactory.decodeFile(customPath);
                if (customBmp != null) {
                    ivStorageThemeBg.setImageBitmap(customBmp);
                    ivStorageThemeBg.setColorFilter(Color.parseColor("#59000000"), PorterDuff.Mode.DARKEN);
                    ivStorageThemeBg.setVisibility(View.VISIBLE);
                }
            }
        } else if (isNightMode) {
            bgColor = Color.parseColor("#0A0E17");
            barColor = Color.parseColor("#121826");
            crumbColor = Color.parseColor("#0F1522");
            fabBgColor = Color.parseColor("#1E293B");
        } else {
            bgColor = Color.parseColor("#F3F5F9");
            barColor = Color.WHITE;
            crumbColor = Color.WHITE;
            fabBgColor = Color.parseColor("#E8F2FF");
        }

        int primaryText = isNightMode ? Color.parseColor("#F8FAFC") : Color.parseColor("#1F1F1F");
        int secondaryText = isNightMode ? Color.parseColor("#CBD5E1") : Color.parseColor("#475569");
        int iconTint = isNightMode ? Color.parseColor("#F8FAFC") : Color.parseColor("#1F1F1F");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            int statusBarCol = MODE_CUSTOM.equals(mode) ? Color.parseColor("#111827") : barColor;
            window.setStatusBarColor(statusBarCol);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.getDecorView().setSystemUiVisibility(isNightMode ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        }

        rootInternalStorage.setBackgroundColor(bgColor);
        topStorageHeader.setBackgroundColor(barColor);
        layoutStorageNormalBar.setBackgroundColor(barColor);
        layoutStorageSearchBar.setBackgroundColor(barColor);
        layoutStorageSelectionBar.setBackgroundColor(barColor);
        layoutBreadcrumbScroll.setBackgroundColor(crumbColor);

        tvStorageTitle.setTextColor(primaryText);
        tvStorageSelCount.setTextColor(primaryText);
        tvEmptyStorageTitle.setTextColor(primaryText);
        etStorageSearch.setTextColor(primaryText);
        etStorageSearch.setHintTextColor(secondaryText);

        ((ImageView) findViewById(R.id.ivStorageBack)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivStorageSearch)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivStorageMore)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivCloseStorageSearch)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivClearStorageSearch)).setColorFilter(secondaryText, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivCloseStorageSel)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivStorageSelQuickShare)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivStorageSelDelete)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);
        ((ImageView) findViewById(R.id.ivStorageSelMore)).setColorFilter(iconTint, PorterDuff.Mode.SRC_IN);

        if (fabNewFolder != null) {
            GradientDrawable fabBg = new GradientDrawable();
            fabBg.setColor(fabBgColor);
            fabBg.setCornerRadius(28f * getResources().getDisplayMetrics().density);
            if (MODE_3D.equals(mode) || MODE_BUTTERFLY.equals(mode)) {
                fabBg.setStroke(4, accent);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    fabNewFolder.setElevation(18f);
                }
            } else {
                fabBg.setStroke(0, Color.TRANSPARENT);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    fabNewFolder.setElevation(6f);
                }
            }
            fabNewFolder.setBackground(fabBg);
        }

        if (ivFabFolderIcon != null) {
            ivFabFolderIcon.clearColorFilter();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                ivFabFolderIcon.setImageTintList(null);
            }
            ivFabFolderIcon.setImageResource(R.drawable.s_app);
        }

        rebuildBreadcrumbs();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private int getActiveAccentColor() {
        if (MODE_3D.equals(currentThemeMode)) {
            return Color.parseColor("#10B981");
        } else if (MODE_BUTTERFLY.equals(currentThemeMode)) {
            return Color.parseColor("#EC4899");
        } else if (MODE_CUSTOM.equals(currentThemeMode)) {
            return Color.parseColor("#38BDF8");
        }
        return COLOR_PRIMARY_ACCENT;
    }

    private void registerSafLauncher() {
        safFolderPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                new ActivityResultCallback<ActivityResult>() {
                    @Override
                    public void onActivityResult(ActivityResult result) {
                        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                            Uri treeUri = result.getData().getData();
                            if (treeUri != null) {
                                final int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                                try {
                                    getContentResolver().takePersistableUriPermission(treeUri, takeFlags);
                                } catch (Exception ignored) {}

                                String key = getSafPrefKeyForPath(pendingSafGrantDir != null ? pendingSafGrantDir : currentDirectory);
                                if (key != null) {
                                    getSharedPreferences("SafFolderPrefs", MODE_PRIVATE)
                                            .edit().putString(key, treeUri.toString()).apply();
                                }
                                isGlobalSearchPoolLoaded = false;
                                showBottomBanner("Android folder access granted!");
                                openDirectory(currentDirectory, false);
                            }
                        } else {
                            showBottomBanner("Folder permission was not granted");
                        }
                        pendingSafGrantDir = null;
                    }
                }
        );
    }

    private boolean isRestrictedAndroidSubfolder(File dir) {
        if (dir == null || rootStorageDir == null) return false;
        String root = rootStorageDir.getAbsolutePath();
        String p = dir.getAbsolutePath();
        return p.equals(root + "/Android/data")
                || p.startsWith(root + "/Android/data/")
                || p.equals(root + "/Android/obb")
                || p.startsWith(root + "/Android/obb/")
                || p.equals(root + "/Android/media")
                || p.startsWith(root + "/Android/media/");
    }

    private File getSafAnchorDir(File dir) {
        if (dir == null || rootStorageDir == null) return null;
        String root = rootStorageDir.getAbsolutePath();
        String p = dir.getAbsolutePath();
        if (p.equals(root + "/Android/data") || p.startsWith(root + "/Android/data/")) {
            return new File(root, "Android/data");
        }
        if (p.equals(root + "/Android/obb") || p.startsWith(root + "/Android/obb/")) {
            return new File(root, "Android/obb");
        }
        if (p.equals(root + "/Android/media") || p.startsWith(root + "/Android/media/")) {
            return new File(root, "Android/media");
        }
        return null;
    }

    private String getSafPrefKeyForPath(File dir) {
        File anchor = getSafAnchorDir(dir);
        return anchor != null ? "saf_uri_" + anchor.getAbsolutePath() : null;
    }

    private DocumentFile getGrantedSafRoot(File dir) {
        String key = getSafPrefKeyForPath(dir);
        if (key == null) return null;
        String uriStr = getSharedPreferences("SafFolderPrefs", MODE_PRIVATE).getString(key, null);
        if (uriStr == null) return null;
        try {
            Uri uri = Uri.parse(uriStr);
            DocumentFile rootDoc = DocumentFile.fromTreeUri(this, uri);
            if (rootDoc != null && rootDoc.canRead()) {
                return rootDoc;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private DocumentFile resolveSafDocumentFile(File targetFile) {
        if (targetFile == null || rootStorageDir == null) return null;
        DocumentFile rootDoc = getGrantedSafRoot(targetFile);
        File anchor = getSafAnchorDir(targetFile);
        if (rootDoc == null || anchor == null) return null;

        String anchorPath = anchor.getAbsolutePath();
        String fullPath = targetFile.getAbsolutePath();
        if (fullPath.equals(anchorPath)) return rootDoc;
        if (!fullPath.startsWith(anchorPath + "/")) return null;

        String rel = fullPath.substring(anchorPath.length() + 1);
        String[] parts = rel.split("/");
        DocumentFile cur = rootDoc;
        for (String part : parts) {
            if (part.isEmpty()) continue;
            cur = cur.findFile(part);
            if (cur == null) return null;
        }
        return cur;
    }

    private void requestSafPermissionForDir(File dir) {
        File anchor = getSafAnchorDir(dir);
        if (anchor == null) return;
        pendingSafGrantDir = anchor;

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            String docId = "primary:Android/" + anchor.getName();
            Uri initialUri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId);
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri);
        }

        try {
            safFolderPickerLauncher.launch(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open folder selector", Toast.LENGTH_SHORT).show();
        }
    }

    private void showSafGrantPromptDialog(final File targetDir) {
        final File anchor = getSafAnchorDir(targetDir);
        final String folderLabel = anchor != null ? "Android/" + anchor.getName() : targetDir.getName();

        final Dialog dlg = createThemedDialog();
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(isNightMode ? Color.parseColor("#182038") : Color.WHITE);
        card.setRadius(56f);
        card.setCardElevation(14f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 40);
        box.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Allow access to " + folderLabel);
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(getPrimaryTextColor());
        box.addView(tvTitle);

        TextView tvDesc = new TextView(this);
        tvDesc.setText("Select \"Use this folder\" on the next screen to view, copy, move, rename, and delete files inside " + folderLabel + ".");
        tvDesc.setTextSize(13);
        tvDesc.setTextColor(getSecondaryTextColor());
        tvDesc.setPadding(0, 16, 0, 28);
        box.addView(tvDesc);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(getActiveAccentColor());
        btnCancel.setPadding(28, 18, 36, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        MaterialButton btnAllow = new MaterialButton(this);
        btnAllow.setText("Allow Access");
        btnAllow.setBackgroundColor(getActiveAccentColor());
        btnAllow.setTextColor(Color.WHITE);
        btnAllow.setCornerRadius(32);
        btnAllow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                requestSafPermissionForDir(targetDir);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnAllow);
        box.addView(btnRow);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private List<StorageEntry> loadEntriesForDirectory(File dir) {
        List<StorageEntry> temp = new ArrayList<>();
        if (dir == null) return temp;

        if (isRestrictedAndroidSubfolder(dir)) {
            DocumentFile docDir = resolveSafDocumentFile(dir);
            if (docDir != null && docDir.canRead()) {
                for (DocumentFile child : docDir.listFiles()) {
                    String name = child.getName();
                    if (name == null) continue;
                    if (!showHiddenFiles && name.startsWith(".")) continue;
                    temp.add(new StorageEntry(child, new File(dir, name).getAbsolutePath()));
                }
                return temp;
            }
        }

        if (dir.exists() && dir.isDirectory() && dir.canRead()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (showHiddenFiles || (!f.isHidden() && !f.getName().startsWith("."))) {
                        temp.add(new StorageEntry(f));
                    }
                }
            }
        }
        return temp;
    }

    private void setupModernBackHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        });
    }

    private void handleBackNavigation() {
        if (layoutStorageSearchBar != null && layoutStorageSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
            return;
        }
        if (isSelectionMode) {
            exitSelectionMode();
            return;
        }
        navigateUpOrFinish();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null) {
            String extraFolder = intent.getStringExtra(NexFileCommandBus.EXTRA_FOLDER_PATH);
            if (extraFolder != null && !extraFolder.trim().isEmpty()) {
                File targetDir = new File(extraFolder.trim());
                if (targetDir.exists() && targetDir.isDirectory()) {
                    openDirectory(targetDir, true);
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        loadStarredSet();
        applyGlobalThemeFromPrefs();
        if (isFirstResume) {
            isFirstResume = false;
            return;
        }
        refreshCurrentDirectoryLightly();
    }

    private void refreshCurrentDirectoryLightly() {
        if (currentDirectory == null) return;
        if (!isRestrictedAndroidSubfolder(currentDirectory) && !currentDirectory.exists()) return;
        final File dir = currentDirectory;
        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<StorageEntry> temp = loadEntriesForDirectory(dir);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dir.getAbsolutePath().equals(currentDirectory.getAbsolutePath()) && searchQuery.isEmpty()) {
                            allEntries = temp;
                            List<StorageEntry> nextDisplayed = new ArrayList<>(allEntries);
                            sortEntries(nextDisplayed);
                            displayedEntries = nextDisplayed;
                            selectedEntries.retainAll(displayedEntries);
                            if (isSelectionMode && selectedEntries.isEmpty()) {
                                exitSelectionMode();
                            }
                            layoutEmptyStorage.setVisibility(displayedEntries.isEmpty() ? View.VISIBLE : View.GONE);
                            recyclerStorage.setVisibility(displayedEntries.isEmpty() ? View.GONE : View.VISIBLE);
                            if (adapter != null) adapter.notifyDataSetChanged();
                        }
                    }
                });
            }
        });
    }

    private void loadStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        Set<String> saved = prefs.getStringSet("starred_list", null);
        synchronized (starredPaths) {
            starredPaths.clear();
            if (saved != null) {
                starredPaths.addAll(saved);
            }
        }
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        Set<String> copy;
        synchronized (starredPaths) {
            copy = new HashSet<>(starredPaths);
        }
        prefs.edit().putStringSet("starred_list", copy).apply();
    }

    private Uri getSafeUri(StorageEntry entry) {
        if (entry != null && entry.docFile != null) {
            return entry.docFile.getUri();
        }
        return getSafeUri(entry != null ? entry.file : null);
    }

    @Nullable
    private Uri getSafeUri(@Nullable File file) {
        if (file == null) return null;
        try {
            return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        } catch (Exception e) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                return Uri.fromFile(file);
            }
            return null;
        }
    }

    private void initViews() {
        rootInternalStorage = findViewById(R.id.rootInternalStorage);
        ivStorageThemeBg = findViewById(R.id.ivStorageThemeBg);
        layoutTheme3dOverlay = findViewById(R.id.layoutTheme3dOverlay);
        topStorageHeader = findViewById(R.id.topStorageHeader);
        layoutStorageNormalBar = findViewById(R.id.layoutStorageNormalBar);
        layoutStorageSearchBar = findViewById(R.id.layoutStorageSearchBar);
        layoutStorageSelectionBar = findViewById(R.id.layoutStorageSelectionBar);
        layoutEmptyStorage = findViewById(R.id.layoutEmptyStorage);
        layoutBreadcrumbBar = findViewById(R.id.layoutBreadcrumbBar);
        layoutBreadcrumbScroll = findViewById(R.id.layoutBreadcrumbScroll);

        tvStorageTitle = findViewById(R.id.tvStorageTitle);
        tvStorageSelCount = findViewById(R.id.tvStorageSelCount);
        tvEmptyStorageTitle = findViewById(R.id.tvEmptyStorageTitle);
        etStorageSearch = findViewById(R.id.etStorageSearch);
        fabNewFolder = findViewById(R.id.fabNewFolder);
        ivFabFolderIcon = findViewById(R.id.ivFabFolderIcon);

        if (layoutTheme3dOverlay != null) {
            themeScene3DView = new ThemeScene3DView(this);
            layoutTheme3dOverlay.addView(themeScene3DView);
        }

        recyclerStorage = findViewById(R.id.recyclerStorage);
        recyclerStorage.setLayoutManager(new LinearLayoutManager(this));
        recyclerStorage.setItemViewCacheSize(24);
        adapter = new StorageAdapter();
        recyclerStorage.setAdapter(adapter);
    }

    private void attachBottomBanner() {
        cardBottomBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.ALIGN_PARENT_START);
        lp.setMargins(36, 0, 180, 44);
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

        rootInternalStorage.addView(cardBottomBanner);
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

    private void triggerInputErrorShake(final EditText editText, final TextView labelView,
                                        final int defaultBorderColor, final String errorMessage) {
        if (editText == null) return;

        GradientDrawable errBg = new GradientDrawable();
        errBg.setColor(isNightMode ? Color.parseColor("#2A131A") : Color.parseColor("#FFF1F2"));
        errBg.setCornerRadius(20f);
        errBg.setStroke(4, COLOR_DANGER_ACCENT);
        editText.setBackground(errBg);

        if (labelView != null) {
            labelView.setTextColor(COLOR_DANGER_ACCENT);
            if (errorMessage != null && !errorMessage.isEmpty()) {
                labelView.setText(errorMessage);
            }
        }
        if (errorMessage != null && !errorMessage.isEmpty()) {
            showBottomBanner(errorMessage);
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
                normalBg.setColor(isNightMode ? Color.parseColor("#1E293B") : Color.WHITE);
                normalBg.setCornerRadius(20f);
                normalBg.setStroke(3, defaultBorderColor);
                editText.setBackground(normalBg);
                if (labelView != null) {
                    labelView.setTextColor(defaultBorderColor);
                }
            }
        }, 1400);
    }

    private String buildSafeRenamedFileName(String rawInput, String origName, boolean isDirectory) {
        String cleaned = rawInput.trim();
        if (cleaned.isEmpty()) return "";
        if (isDirectory) {
            return cleaned;
        }

        int lastDot = origName.lastIndexOf('.');
        String origExt = (lastDot > 0 && lastDot < origName.length() - 1)
                ? origName.substring(lastDot)
                : "";

        if (origExt.isEmpty()) {
            return cleaned;
        }

        String basePart = cleaned;
        int inputDot = cleaned.lastIndexOf('.');
        if (inputDot > 0) {
            basePart = cleaned.substring(0, inputDot);
        }
        if (basePart.trim().isEmpty()) {
            basePart = cleaned;
        }

        return basePart.trim() + origExt;
    }

    private boolean isNameConflictInParent(File parentDir, String candidateName, File ignoreFile) {
        if (parentDir == null || candidateName == null) return false;
        if (isRestrictedAndroidSubfolder(parentDir)) {
            DocumentFile parentDoc = resolveSafDocumentFile(parentDir);
            if (parentDoc != null) {
                for (DocumentFile child : parentDoc.listFiles()) {
                    if (child.getName() == null) continue;
                    if (ignoreFile != null && child.getName().equals(ignoreFile.getName())) continue;
                    if (child.getName().equalsIgnoreCase(candidateName)) return true;
                }
            }
            return false;
        }

        File candidate = new File(parentDir, candidateName);
        if (ignoreFile != null && candidate.getAbsolutePath().equals(ignoreFile.getAbsolutePath())) {
            return false;
        }
        if (candidate.exists()) return true;

        File[] siblings = parentDir.listFiles();
        if (siblings != null) {
            for (File sib : siblings) {
                if (ignoreFile != null && sib.getAbsolutePath().equals(ignoreFile.getAbsolutePath())) continue;
                if (sib.getName().equalsIgnoreCase(candidateName)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void rebuildBreadcrumbs() {
        if (layoutBreadcrumbBar == null || currentDirectory == null || rootStorageDir == null) return;
        layoutBreadcrumbBar.removeAllViews();

        List<File> chain = new ArrayList<>();
        File cur = currentDirectory;
        String rootPath = rootStorageDir.getAbsolutePath();
        while (cur != null) {
            chain.add(cur);
            if (cur.getAbsolutePath().equals(rootPath)) break;
            cur = cur.getParentFile();
        }
        Collections.reverse(chain);

        int activeAccent = getActiveAccentColor();

        for (int i = 0; i < chain.size(); i++) {
            final File target = chain.get(i);
            boolean isRoot = target.getAbsolutePath().equals(rootPath);
            String label = isRoot ? "Internal storage" : target.getName();

            TextView tvCrumb = new TextView(this);
            tvCrumb.setText(label);
            tvCrumb.setTextSize(13);
            tvCrumb.setTypeface(null, i == chain.size() - 1 ? Typeface.BOLD : Typeface.NORMAL);
            tvCrumb.setTextColor(i == chain.size() - 1
                    ? activeAccent
                    : (isNightMode ? Color.parseColor("#E2E8F0") : Color.parseColor("#444746")));

            tvCrumb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!target.getAbsolutePath().equals(currentDirectory.getAbsolutePath())) {
                        while (!folderHistory.isEmpty() && !folderHistory.peek().getAbsolutePath().equals(target.getAbsolutePath())) {
                            folderHistory.pop();
                        }
                        if (!folderHistory.isEmpty() && folderHistory.peek().getAbsolutePath().equals(target.getAbsolutePath())) {
                            folderHistory.pop();
                        }
                        openDirectory(target, false);
                    }
                }
            });
            layoutBreadcrumbBar.addView(tvCrumb);

            if (i < chain.size() - 1) {
                TextView sep = new TextView(this);
                sep.setText("  >  ");
                sep.setTextSize(13);
                sep.setTextColor(isNightMode ? Color.parseColor("#94A3B8") : Color.parseColor("#5F6368"));
                layoutBreadcrumbBar.addView(sep);
            }
        }

        if (layoutBreadcrumbScroll != null) {
            layoutBreadcrumbScroll.post(new Runnable() {
                @Override
                public void run() {
                    layoutBreadcrumbScroll.fullScroll(HorizontalScrollView.FOCUS_RIGHT);
                }
            });
        }
    }

    private void setupListeners() {
        findViewById(R.id.ivStorageBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { handleBackNavigation(); }
        });

        fabNewFolder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showCreateFolderDialog(currentDirectory, null); }
        });

        findViewById(R.id.ivStorageSearch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                layoutStorageNormalBar.setVisibility(View.GONE);
                layoutStorageSearchBar.setVisibility(View.VISIBLE);
                etStorageSearch.setHint("Search all files & folders...");
                etStorageSearch.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(etStorageSearch, InputMethodManager.SHOW_IMPLICIT);
                ensureGlobalSearchPoolLoaded();
            }
        });

        findViewById(R.id.ivCloseStorageSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        findViewById(R.id.ivClearStorageSearch).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSearchBar(); }
        });

        etStorageSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString().toLowerCase(Locale.US).trim();
                applyFilterAndSort();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        findViewById(R.id.ivStorageMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(InternalStorageActivity.this, v);
                popup.getMenu().add("Select all");
                popup.getMenu().add("Sort by");
                popup.getMenu().add("Add new folder");
                popup.getMenu().add("Grant Android/data & obb access");
                popup.getMenu().add(showHiddenFiles ? "Hide hidden files" : "Show hidden files");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String ch = item.getTitle().toString();
                        if (ch.equals("Select all")) {
                            selectedEntries.clear();
                            selectedEntries.addAll(displayedEntries);
                            updateSelectionToolbar();
                        } else if (ch.equals("Sort by")) {
                            showSortDialog();
                        } else if (ch.equals("Add new folder")) {
                            showCreateFolderDialog(currentDirectory, null);
                        } else if (ch.equals("Grant Android/data & obb access")) {
                            File target = isRestrictedAndroidSubfolder(currentDirectory)
                                    ? currentDirectory
                                    : new File(rootStorageDir, "Android/data");
                            requestSafPermissionForDir(target);
                        } else if (ch.contains("hidden files")) {
                            showHiddenFiles = !showHiddenFiles;
                            getSharedPreferences("StorageThemePrefs", MODE_PRIVATE)
                                    .edit().putBoolean("show_hidden", showHiddenFiles).apply();
                            isGlobalSearchPoolLoaded = false;
                            openDirectory(currentDirectory, false);
                            showBottomBanner(showHiddenFiles ? "Hidden files shown" : "Hidden files hidden");
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });

        findViewById(R.id.ivCloseStorageSel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitSelectionMode(); }
        });

        findViewById(R.id.ivStorageSelQuickShare).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareSelectedDirect(); }
        });

        findViewById(R.id.ivStorageSelDelete).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showConfirmActionDialog(new ArrayList<>(selectedEntries), "DELETE"); }
        });

        findViewById(R.id.ivStorageSelMore).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu popup = new PopupMenu(InternalStorageActivity.this, v);
                final boolean allSel = !displayedEntries.isEmpty() && selectedEntries.size() == displayedEntries.size();
                popup.getMenu().add(allSel ? "Deselect all" : "Select all");
                if (selectedEntries.size() > 1) {
                    popup.getMenu().add("Batch rename");
                }
                popup.getMenu().add("Move to");
                popup.getMenu().add("Copy to");
                popup.getMenu().add("Compress");
                popup.getMenu().add("Move to Safe folder");
                popup.getMenu().add("Delete permanently");

                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        String title = item.getTitle().toString();
                        if (title.equals("Select all")) {
                            selectedEntries.clear();
                            selectedEntries.addAll(displayedEntries);
                            updateSelectionToolbar();
                        } else if (title.equals("Deselect all")) {
                            exitSelectionMode();
                        } else if (title.equals("Batch rename")) {
                            showBatchRenameDialog(new ArrayList<>(selectedEntries));
                        } else if (title.equals("Move to")) {
                            showConfirmActionDialog(new ArrayList<>(selectedEntries), "MOVE");
                        } else if (title.equals("Copy to")) {
                            showConfirmActionDialog(new ArrayList<>(selectedEntries), "COPY");
                        } else if (title.equals("Compress")) {
                            showCompressNameDialog(new ArrayList<>(selectedEntries));
                        } else if (title.equals("Move to Safe folder")) {
                            moveSelectedFilesToSafeFolder(new ArrayList<>(selectedEntries));
                        } else if (title.equals("Delete permanently")) {
                            showConfirmActionDialog(new ArrayList<>(selectedEntries), "DELETE");
                        }
                        return true;
                    }
                });
                popup.show();
            }
        });
    }

    private void ensureGlobalSearchPoolLoaded() {
        if (isGlobalSearchPoolLoaded || rootStorageDir == null) return;
        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                List<StorageEntry> collected = new ArrayList<>();
                scanDirectoryRecursive(rootStorageDir, collected);
                synchronized (globalSearchPool) {
                    globalSearchPool = collected;
                    isGlobalSearchPoolLoaded = true;
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!searchQuery.isEmpty()) {
                            applyFilterAndSort();
                        }
                    }
                });
            }
        });
    }

    private void scanDirectoryRecursive(File dir, List<StorageEntry> out) {
        if (dir == null) return;
        if (isRestrictedAndroidSubfolder(dir)) {
            DocumentFile docDir = resolveSafDocumentFile(dir);
            if (docDir != null && docDir.canRead()) {
                scanSafRecursive(docDir, dir, out);
            }
            return;
        }
        if (!dir.exists() || !dir.isDirectory() || !dir.canRead()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!showHiddenFiles && (f.isHidden() || f.getName().startsWith("."))) continue;
            out.add(new StorageEntry(f));
            if (f.isDirectory()) {
                scanDirectoryRecursive(f, out);
            }
        }
    }

    private void scanSafRecursive(DocumentFile docDir, File virtualParent, List<StorageEntry> out) {
        for (DocumentFile child : docDir.listFiles()) {
            String name = child.getName();
            if (name == null) continue;
            if (!showHiddenFiles && name.startsWith(".")) continue;
            File vFile = new File(virtualParent, name);
            StorageEntry entry = new StorageEntry(child, vFile.getAbsolutePath());
            out.add(entry);
            if (child.isDirectory()) {
                scanSafRecursive(child, vFile, out);
            }
        }
    }

    private String getRelativeFolderPath(File file) {
        if (file == null || file.getParentFile() == null) return "";
        String parentPath = file.getParentFile().getAbsolutePath();
        String rootPath = rootStorageDir != null ? rootStorageDir.getAbsolutePath() : "";
        if (!rootPath.isEmpty() && parentPath.startsWith(rootPath)) {
            String rel = parentPath.substring(rootPath.length());
            if (rel.startsWith("/")) rel = rel.substring(1);
            return rel.isEmpty() ? "Internal storage" : rel;
        }
        return parentPath;
    }

    private void navigateUpOrFinish() {
        if (isSelectionMode) {
            exitSelectionMode();
            return;
        }

        while (!folderHistory.isEmpty()) {
            File previousDir = folderHistory.pop();
            if (previousDir != null && (isRestrictedAndroidSubfolder(previousDir) || (previousDir.exists() && previousDir.isDirectory()))
                    && !previousDir.getAbsolutePath().equals(currentDirectory.getAbsolutePath())) {
                openDirectory(previousDir, false);
                return;
            }
        }

        if (currentDirectory != null && rootStorageDir != null) {
            String curPath = currentDirectory.getAbsolutePath();
            String rootPath = rootStorageDir.getAbsolutePath();
            if (!curPath.equals(rootPath) && curPath.startsWith(rootPath)) {
                File parent = currentDirectory.getParentFile();
                if (parent != null && (isRestrictedAndroidSubfolder(parent) || parent.canRead())) {
                    openDirectory(parent, false);
                    return;
                }
            }
        }

        finish();
    }

    private void closeSearchBar() {
        searchQuery = "";
        searchToken.incrementAndGet();
        etStorageSearch.setText("");
        layoutStorageSearchBar.setVisibility(View.GONE);
        layoutStorageNormalBar.setVisibility(View.VISIBLE);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etStorageSearch.getWindowToken(), 0);
        applyFilterAndSort();
    }

    private void openDirectory(final File dir, final boolean pushToHistory) {
        if (dir == null) return;

        if (isRestrictedAndroidSubfolder(dir) && resolveSafDocumentFile(dir) == null) {
            showSafGrantPromptDialog(dir);
            return;
        }

        if (!isRestrictedAndroidSubfolder(dir) && (!dir.exists() || !dir.isDirectory())) return;

        if (pushToHistory && currentDirectory != null
                && !currentDirectory.getAbsolutePath().equals(dir.getAbsolutePath())) {
            folderHistory.push(currentDirectory);
        }

        currentDirectory = dir;
        if (tvStorageTitle != null && rootStorageDir != null) {
            boolean isRoot = dir.getAbsolutePath().equals(rootStorageDir.getAbsolutePath());
            tvStorageTitle.setText(isRoot ? "Internal storage" : dir.getName());
        }

        if (!searchQuery.isEmpty()) {
            searchQuery = "";
            searchToken.incrementAndGet();
            if (etStorageSearch != null) etStorageSearch.setText("");
            if (layoutStorageSearchBar != null) layoutStorageSearchBar.setVisibility(View.GONE);
            if (layoutStorageNormalBar != null) layoutStorageNormalBar.setVisibility(View.VISIBLE);
        }

        allEntries = new ArrayList<>();
        displayedEntries = new ArrayList<>();
        exitSelectionMode();
        rebuildBreadcrumbs();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<StorageEntry> temp = loadEntriesForDirectory(dir);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (dir.getAbsolutePath().equals(currentDirectory.getAbsolutePath())) {
                            allEntries = temp;
                            applyFilterAndSort();
                            if (recyclerStorage != null) {
                                recyclerStorage.scrollToPosition(0);
                            }
                        }
                    }
                });
            }
        });
    }

    private void applyFilterAndSort() {
        final String query = searchQuery;
        final int currentToken = searchToken.incrementAndGet();

        if (query.isEmpty()) {
            List<StorageEntry> snapshot = new ArrayList<>(allEntries);
            List<StorageEntry> nextDisplayed = new ArrayList<>(snapshot);
            sortEntries(nextDisplayed);
            displayedEntries = nextDisplayed;
            layoutEmptyStorage.setVisibility(displayedEntries.isEmpty() ? View.VISIBLE : View.GONE);
            recyclerStorage.setVisibility(displayedEntries.isEmpty() ? View.GONE : View.VISIBLE);
            if (adapter != null) adapter.notifyDataSetChanged();
            return;
        }

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                List<StorageEntry> poolSnapshot;
                synchronized (globalSearchPool) {
                    if (!isGlobalSearchPoolLoaded) {
                        List<StorageEntry> scanned = new ArrayList<>();
                        scanDirectoryRecursive(rootStorageDir, scanned);
                        globalSearchPool = scanned;
                        isGlobalSearchPoolLoaded = true;
                    }
                    poolSnapshot = new ArrayList<>(globalSearchPool);
                }

                final List<StorageEntry> matches = new ArrayList<>();
                for (StorageEntry entry : poolSnapshot) {
                    String nameLower = entry.displayName.toLowerCase(Locale.US);
                    String pathLower = entry.file.getAbsolutePath().toLowerCase(Locale.US);
                    if (nameLower.contains(query) || pathLower.contains(query)) {
                        matches.add(entry);
                    }
                }
                sortEntries(matches);

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (currentToken != searchToken.get() || !query.equals(searchQuery)) return;
                        displayedEntries = matches;
                        layoutEmptyStorage.setVisibility(displayedEntries.isEmpty() ? View.VISIBLE : View.GONE);
                        recyclerStorage.setVisibility(displayedEntries.isEmpty() ? View.GONE : View.VISIBLE);
                        if (adapter != null) adapter.notifyDataSetChanged();
                    }
                });
            }
        });
    }

    private void sortEntries(List<StorageEntry> list) {
        Collections.sort(list, new Comparator<StorageEntry>() {
            @Override
            public int compare(StorageEntry o1, StorageEntry o2) {
                if (sortMode == 1) return o1.displayName.compareToIgnoreCase(o2.displayName);
                if (sortMode == 2) return Long.compare(o2.sizeBytes, o1.sizeBytes);
                if (o1.isDirectory && !o2.isDirectory) return -1;
                if (!o1.isDirectory && o2.isDirectory) return 1;
                return Long.compare(o2.lastModifiedMs, o1.lastModifiedMs);
            }
        });
    }

    private void showSortDialog() {
        final Dialog dlg = createThemedDialog();
        LinearLayout box = createDialogBox(dlg, "Sort by");

        String[] opts = {"Folders first & Newest", "Name (A → Z)", "Largest size first"};
        for (int i = 0; i < opts.length; i++) {
            final int mode = i;
            TextView tv = new TextView(this);
            tv.setText(opts[i]);
            tv.setTextSize(15);
            tv.setPadding(16, 22, 16, 22);
            tv.setTextColor(sortMode == mode ? getActiveAccentColor() : getPrimaryTextColor());
            tv.setTypeface(null, sortMode == mode ? Typeface.BOLD : Typeface.NORMAL);
            tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sortMode = mode;
                    dlg.dismiss();
                    applyFilterAndSort();
                }
            });
            box.addView(tv);
        }
        dlg.show();
    }

    private void showBatchRenameDialog(final List<StorageEntry> targets) {
        if (targets.isEmpty()) return;

        final Dialog dlg = createThemedDialog();
        LinearLayout box = createDialogBox(dlg, "Batch rename (" + targets.size() + " items)");

        LinearLayout fieldWrap = new LinearLayout(this);
        fieldWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fwLp.setMargins(0, 24, 0, 28);
        fieldWrap.setLayoutParams(fwLp);

        final TextView tvLabel = new TextView(this);
        tvLabel.setText("Base name (e.g. File → File_1, File_2)");
        tvLabel.setTextSize(12);
        tvLabel.setTypeface(null, Typeface.BOLD);
        tvLabel.setTextColor(COLOR_SECONDARY_ACCENT);
        tvLabel.setPadding(12, 0, 0, 6);
        fieldWrap.addView(tvLabel);

        final EditText et = new EditText(this);
        et.setHint("Enter base name");
        et.setSingleLine(true);
        et.setTextColor(getPrimaryTextColor());
        et.setHintTextColor(getSecondaryTextColor());
        et.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(isNightMode ? Color.parseColor("#1E293B") : Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, COLOR_SECONDARY_ACCENT);
        et.setBackground(inputBg);
        fieldWrap.addView(et);
        box.addView(fieldWrap);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(COLOR_SECONDARY_ACCENT);
        btnCancel.setPadding(28, 18, 36, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        MaterialButton btnApply = new MaterialButton(this);
        btnApply.setText("Rename All");
        btnApply.setBackgroundColor(COLOR_SECONDARY_ACCENT);
        btnApply.setTextColor(Color.WHITE);
        btnApply.setCornerRadius(32);
        btnApply.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final String baseName = et.getText().toString().trim();
                if (baseName.isEmpty()) {
                    triggerInputErrorShake(et, tvLabel, COLOR_SECONDARY_ACCENT, "Please enter a name");
                    return;
                }
                dlg.dismiss();
                workerExecutor.execute(new Runnable() {
                    @Override
                    public void run() {
                        int renamedCount = 0;
                        List<String> scanned = new ArrayList<>();
                        for (int i = 0; i < targets.size(); i++) {
                            StorageEntry entry = targets.get(i);
                            if (entry.file.getParentFile() == null) continue;
                            String oldPath = entry.file.getAbsolutePath();
                            String candidate = buildSafeRenamedFileName(
                                    baseName + "_" + (i + 1), entry.displayName, entry.isDirectory
                            );
                            if (isNameConflictInParent(entry.file.getParentFile(), candidate, entry.file)) {
                                continue;
                            }
                            if (entry.docFile != null) {
                                if (entry.docFile.renameTo(candidate)) {
                                    renamedCount++;
                                }
                            } else {
                                File dest = new File(entry.file.getParentFile(), candidate);
                                if (!dest.exists() && entry.file.renameTo(dest)) {
                                    renamedCount++;
                                    scanned.add(oldPath);
                                    scanned.add(dest.getAbsolutePath());
                                    synchronized (starredPaths) {
                                        if (starredPaths.remove(oldPath)) {
                                            starredPaths.add(dest.getAbsolutePath());
                                        }
                                    }
                                }
                            }
                        }
                        saveStarredSet();
                        if (!scanned.isEmpty()) {
                            isGlobalSearchPoolLoaded = false;
                            MediaScannerConnection.scanFile(InternalStorageActivity.this, scanned.toArray(new String[0]), null, null);
                        }
                        final int finalCount = renamedCount;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                openDirectory(currentDirectory, false);
                                showBottomBanner(finalCount + " item(s) renamed.");
                            }
                        });
                    }
                });
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnApply);
        box.addView(btnRow);
        dlg.show();
    }

    private void showCreateFolderDialog(final File targetParentDir, final Runnable onCreatedCallback) {
        final Dialog dlg = createThemedDialog();
        LinearLayout box = createDialogBox(dlg, "New folder");

        LinearLayout fieldWrap = new LinearLayout(this);
        fieldWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fwLp.setMargins(0, 24, 0, 28);
        fieldWrap.setLayoutParams(fwLp);

        final TextView tvLabel = new TextView(this);
        tvLabel.setText("Folder name");
        tvLabel.setTextSize(12);
        tvLabel.setTypeface(null, Typeface.BOLD);
        tvLabel.setTextColor(getActiveAccentColor());
        tvLabel.setPadding(12, 0, 0, 6);
        fieldWrap.addView(tvLabel);

        final EditText et = new EditText(this);
        et.setHint("Enter new folder name");
        et.setSingleLine(true);
        et.setTextColor(getPrimaryTextColor());
        et.setHintTextColor(getSecondaryTextColor());
        et.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(isNightMode ? Color.parseColor("#1E293B") : Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, getActiveAccentColor());
        et.setBackground(inputBg);
        fieldWrap.addView(et);
        box.addView(fieldWrap);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(getActiveAccentColor());
        btnCancel.setPadding(28, 18, 36, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        MaterialButton btnCreate = new MaterialButton(this);
        btnCreate.setText("Create Folder");
        btnCreate.setBackgroundColor(getActiveAccentColor());
        btnCreate.setTextColor(Color.WHITE);
        btnCreate.setCornerRadius(32);
        btnCreate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String folderName = et.getText().toString().trim();
                if (folderName.isEmpty()) {
                    triggerInputErrorShake(et, tvLabel, getActiveAccentColor(), "Please enter a folder name");
                    return;
                }
                if (isNameConflictInParent(targetParentDir, folderName, null)) {
                    triggerInputErrorShake(et, tvLabel, getActiveAccentColor(), "This folder already exists!");
                    return;
                }

                boolean created = false;
                if (isRestrictedAndroidSubfolder(targetParentDir)) {
                    DocumentFile parentDoc = resolveSafDocumentFile(targetParentDir);
                    if (parentDoc != null && parentDoc.createDirectory(folderName) != null) {
                        created = true;
                    }
                } else {
                    created = new File(targetParentDir, folderName).mkdirs();
                }

                if (created) {
                    isGlobalSearchPoolLoaded = false;
                    dlg.dismiss();
                    showBottomBanner("Folder created: " + folderName);
                    if (targetParentDir.getAbsolutePath().equals(currentDirectory.getAbsolutePath())) {
                        openDirectory(currentDirectory, false);
                    }
                    if (onCreatedCallback != null) onCreatedCallback.run();
                } else {
                    triggerInputErrorShake(et, tvLabel, getActiveAccentColor(), "Unable to create folder");
                }
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnCreate);
        box.addView(btnRow);

        dlg.show();
    }

    private void showRenameDialog(final StorageEntry entry) {
        final Dialog dlg = createThemedDialog();
        LinearLayout box = createDialogBox(dlg, entry.isDirectory ? "Rename folder" : "Rename file");

        LinearLayout fieldWrap = new LinearLayout(this);
        fieldWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fwLp.setMargins(0, 24, 0, 28);
        fieldWrap.setLayoutParams(fwLp);

        final TextView tvFloatingLabel = new TextView(this);
        tvFloatingLabel.setText(entry.isDirectory ? "Folder name" : "File name (extension auto-kept)");
        tvFloatingLabel.setTextSize(12);
        tvFloatingLabel.setTypeface(null, Typeface.BOLD);
        tvFloatingLabel.setTextColor(COLOR_SECONDARY_ACCENT);
        tvFloatingLabel.setPadding(12, 0, 0, 6);
        fieldWrap.addView(tvFloatingLabel);

        final EditText et = new EditText(this);
        et.setText(entry.displayName);
        et.setSelection(0, et.getText().length());
        et.setSingleLine(true);
        et.setTextColor(getPrimaryTextColor());
        et.setTextSize(15);
        et.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(isNightMode ? Color.parseColor("#1E293B") : Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, COLOR_SECONDARY_ACCENT);
        et.setBackground(inputBg);
        fieldWrap.addView(et);
        box.addView(fieldWrap);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(COLOR_SECONDARY_ACCENT);
        btnCancel.setPadding(28, 20, 40, 20);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        MaterialButton btnOk = new MaterialButton(this);
        btnOk.setText("OK");
        btnOk.setBackgroundColor(COLOR_SECONDARY_ACCENT);
        btnOk.setTextColor(Color.WHITE);
        btnOk.setCornerRadius(36);
        btnOk.setPadding(44, 0, 44, 0);
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String rawName = et.getText().toString().trim();
                if (rawName.isEmpty()) {
                    triggerInputErrorShake(et, tvFloatingLabel, COLOR_SECONDARY_ACCENT, "Please enter a name");
                    return;
                }
                String safeTargetName = buildSafeRenamedFileName(rawName, entry.displayName, entry.isDirectory);
                if (safeTargetName.isEmpty()) {
                    triggerInputErrorShake(et, tvFloatingLabel, COLOR_SECONDARY_ACCENT, "Invalid name");
                    return;
                }

                File parent = entry.file.getParentFile();
                if (parent != null) {
                    if (isNameConflictInParent(parent, safeTargetName, entry.file)) {
                        String conflictMsg = entry.isDirectory
                                ? "This folder already exists!"
                                : "This file already exists!";
                        triggerInputErrorShake(et, tvFloatingLabel, COLOR_SECONDARY_ACCENT, conflictMsg);
                        return;
                    }

                    boolean success = false;
                    if (entry.docFile != null) {
                        success = entry.docFile.renameTo(safeTargetName);
                    } else {
                        String oldPath = entry.file.getAbsolutePath();
                        File dest = new File(parent, safeTargetName);
                        success = entry.file.getAbsolutePath().equals(dest.getAbsolutePath()) || entry.file.renameTo(dest);
                        if (success) {
                            synchronized (starredPaths) {
                                if (starredPaths.remove(oldPath)) {
                                    starredPaths.add(dest.getAbsolutePath());
                                }
                            }
                            saveStarredSet();
                            MediaScannerConnection.scanFile(InternalStorageActivity.this, new String[]{oldPath, dest.getAbsolutePath()}, null, null);
                        }
                    }

                    if (success) {
                        isGlobalSearchPoolLoaded = false;
                        dlg.dismiss();
                        if (!searchQuery.isEmpty()) {
                            applyFilterAndSort();
                        } else {
                            openDirectory(currentDirectory, false);
                        }
                        showBottomBanner("Renamed to " + safeTargetName);
                    } else {
                        triggerInputErrorShake(et, tvFloatingLabel, COLOR_SECONDARY_ACCENT, "Unable to rename");
                    }
                }
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnOk);
        box.addView(btnRow);

        dlg.show();
    }

    private void showCompressNameDialog(final List<StorageEntry> targets) {
        if (targets.isEmpty()) return;

        final Dialog dlg = createThemedDialog();
        LinearLayout box = createDialogBox(dlg, "Compress to ZIP");

        LinearLayout fieldWrap = new LinearLayout(this);
        fieldWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams fwLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fwLp.setMargins(0, 24, 0, 28);
        fieldWrap.setLayoutParams(fwLp);

        final TextView tvLabel = new TextView(this);
        tvLabel.setText("ZIP file name");
        tvLabel.setTextSize(12);
        tvLabel.setTypeface(null, Typeface.BOLD);
        tvLabel.setTextColor(getActiveAccentColor());
        tvLabel.setPadding(12, 0, 0, 6);
        fieldWrap.addView(tvLabel);

        final EditText et = new EditText(this);
        et.setHint("Enter zip file name");
        et.setSingleLine(true);
        et.setTextColor(getPrimaryTextColor());
        et.setHintTextColor(getSecondaryTextColor());
        et.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(isNightMode ? Color.parseColor("#1E293B") : Color.WHITE);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, getActiveAccentColor());
        et.setBackground(inputBg);
        fieldWrap.addView(et);
        box.addView(fieldWrap);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(getActiveAccentColor());
        btnCancel.setPadding(28, 18, 36, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        TextView btnCompress = new TextView(this);
        btnCompress.setText("Compress");
        btnCompress.setTextSize(14);
        btnCompress.setTypeface(null, Typeface.BOLD);
        btnCompress.setTextColor(getActiveAccentColor());
        btnCompress.setPadding(28, 18, 16, 18);
        btnCompress.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String zName = et.getText().toString().trim();
                if (zName.isEmpty()) {
                    triggerInputErrorShake(et, tvLabel, getActiveAccentColor(), "Please enter a zip name");
                    return;
                }
                if (!zName.toLowerCase(Locale.US).endsWith(".zip")) zName += ".zip";
                if (isNameConflictInParent(currentDirectory, zName, null)) {
                    triggerInputErrorShake(et, tvLabel, getActiveAccentColor(), "This file already exists!");
                    return;
                }
                dlg.dismiss();
                runCalculatingThenCompress(targets, zName);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnCompress);
        box.addView(btnRow);
        dlg.show();
    }

    private void openFileWithExternalApp(StorageEntry entry) {
        try {
            Uri uri = getSafeUri(entry);
            if (uri == null) {
                Toast.makeText(this, "Unable to access file URI", Toast.LENGTH_SHORT).show();
                return;
            }
            String ext = MimeTypeMap.getFileExtensionFromUrl(entry.displayName.replace(" ", "_"));
            if (ext == null || ext.isEmpty()) {
                int dot = entry.displayName.lastIndexOf('.');
                if (dot > 0 && dot < entry.displayName.length() - 1) {
                    ext = entry.displayName.substring(dot + 1);
                }
            }
            String mime = ext != null ? MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US)) : null;
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mime != null ? mime : "*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(Intent.createChooser(intent, "Open with"));
        } catch (Exception e) {
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareSingleFile(StorageEntry entry) {
        try {
            Uri uri = getSafeUri(entry);
            if (uri == null) {
                Toast.makeText(this, "Unable to share file", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Share"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to share file", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleStarSingle(File file) {
        String p = file.getAbsolutePath();
        boolean nowStarred;
        synchronized (starredPaths) {
            if (starredPaths.contains(p)) {
                starredPaths.remove(p);
                nowStarred = false;
            } else {
                starredPaths.add(p);
                nowStarred = true;
            }
        }
        saveStarredSet();
        showBottomBanner(nowStarred ? "Added to Starred ★" : "Removed from Starred");
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void setAudioAsRingtone(File audioFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            Toast.makeText(this, "Allow 'Modify system settings' permission first", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
            return;
        }
        try {
            Uri targetUri = getSafeUri(audioFile);
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DATA, audioFile.getAbsolutePath());
                values.put(MediaStore.MediaColumns.TITLE, audioFile.getName().replaceFirst("[.][^.]+$", ""));
                values.put(MediaStore.MediaColumns.MIME_TYPE, "audio/*");
                values.put(MediaStore.Audio.Media.IS_RINGTONE, true);

                Uri extUri = MediaStore.Audio.Media.getContentUriForPath(audioFile.getAbsolutePath());
                if (extUri != null) {
                    getContentResolver().delete(extUri, MediaStore.MediaColumns.DATA + "=?", new String[]{audioFile.getAbsolutePath()});
                    Uri inserted = getContentResolver().insert(extUri, values);
                    if (inserted != null) targetUri = inserted;
                }
            } else {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, audioFile.getName());
                values.put(MediaStore.MediaColumns.TITLE, audioFile.getName().replaceFirst("[.][^.]+$", ""));
                values.put(MediaStore.MediaColumns.MIME_TYPE, "audio/*");
                values.put(MediaStore.Audio.Media.IS_RINGTONE, true);

                Uri inserted = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values);
                if (inserted != null) {
                    try (InputStream in = new FileInputStream(audioFile);
                         OutputStream out = getContentResolver().openOutputStream(inserted)) {
                        if (out != null) {
                            byte[] buf = new byte[8192];
                            int len;
                            while ((len = in.read(buf)) > 0) {
                                out.write(buf, 0, len);
                            }
                        }
                    }
                    targetUri = inserted;
                }
            }
            RingtoneManager.setActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE, targetUri);
            showBottomBanner("Ringtone set: " + audioFile.getName());
        } catch (Exception e) {
            Toast.makeText(this, "Unable to set ringtone", Toast.LENGTH_SHORT).show();
        }
    }

    private InputStream openEntryInputStream(StorageEntry entry) throws Exception {
        if (entry.docFile != null) {
            return getContentResolver().openInputStream(entry.docFile.getUri());
        }
        return new FileInputStream(entry.file);
    }

    private OutputStream openDestOutputStream(File destFile, String mimeType) throws Exception {
        if (isRestrictedAndroidSubfolder(destFile)) {
            DocumentFile parentDoc = resolveSafDocumentFile(destFile.getParentFile());
            if (parentDoc == null) throw new Exception("No SAF permission for destination");
            DocumentFile existing = parentDoc.findFile(destFile.getName());
            if (existing != null) existing.delete();
            DocumentFile created = parentDoc.createFile(mimeType != null ? mimeType : "application/octet-stream", destFile.getName());
            if (created == null) throw new Exception("Failed to create SAF file");
            return getContentResolver().openOutputStream(created.getUri());
        }
        if (destFile.getParentFile() != null && !destFile.getParentFile().exists()) {
            destFile.getParentFile().mkdirs();
        }
        return new FileOutputStream(destFile);
    }

    private void moveSelectedFilesToSafeFolder(final List<StorageEntry> targets) {
        final List<StorageEntry> validFiles = new ArrayList<>();
        for (StorageEntry e : targets) {
            if (!e.isDirectory && (e.docFile != null || e.file.exists())) validFiles.add(e);
        }
        if (validFiles.isEmpty()) {
            Toast.makeText(this, "Select file(s) to move to Safe folder", Toast.LENGTH_SHORT).show();
            return;
        }

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        long tot = 0L;
        for (StorageEntry e : validFiles) tot += e.sizeBytes;
        final long totalBytes = Math.max(1L, tot);

        final Dialog prog = createThemedDialog();
        prog.setCancelable(false);
        LinearLayout box = createDialogBox(prog, "Moving to Safe folder");

        final TextView tvSize = new TextView(this);
        tvSize.setText("0 B / " + formatSize(totalBytes));
        tvSize.setTextSize(13);
        tvSize.setTextColor(getSecondaryTextColor());
        tvSize.setPadding(0, 14, 0, 12);
        box.addView(tvSize);

        final WaveProgressView waveView = new WaveProgressView(this);
        waveView.setColors(getActiveAccentColor(), isNightMode ? Color.parseColor("#334155") : Color.parseColor("#CBD5E1"));
        box.addView(waveView);

        box.addView(createCancelButton(prog, cancelled));
        prog.show();

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                long moved = 0L;
                List<String> scanned = new ArrayList<>();

                for (StorageEntry entry : validFiles) {
                    if (cancelled.get()) break;
                    try {
                        File dest = new File(safeDir, System.currentTimeMillis() + "_" + entry.displayName);
                        InputStream in = openEntryInputStream(entry);
                        OutputStream out = new FileOutputStream(dest);
                        byte[] buf = new byte[8192];
                        int len;
                        while (!cancelled.get() && (len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                            moved += len;
                            final long cur = moved;
                            final int pct = Math.min(100, (int) ((cur * 100L) / totalBytes));
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    waveView.setProgressPercent(pct);
                                    tvSize.setText(formatSize(cur) + " / " + formatSize(totalBytes));
                                }
                            });
                        }
                        in.close();
                        out.close();

                        if (!cancelled.get()) {
                            String oldP = entry.file.getAbsolutePath();
                            long sz = dest.length();
                            if (entry.docFile != null) {
                                entry.docFile.delete();
                            } else if (entry.file.delete()) {
                                scanned.add(oldP);
                            }
                            starredPaths.remove(oldP);

                            SharedPreferences vp = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                            Set<String> set = new HashSet<>(vp.getStringSet("vault_items", new HashSet<String>()));
                            set.add(dest.getAbsolutePath() + "|" + entry.displayName + "|File|0|" + sz);
                            vp.edit().putStringSet("vault_items", set).apply();
                        }
                    } catch (Exception ignored) {}
                }

                saveStarredSet();
                if (!scanned.isEmpty()) {
                    isGlobalSearchPoolLoaded = false;
                    MediaScannerConnection.scanFile(InternalStorageActivity.this, scanned.toArray(new String[0]), null, null);
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        prog.dismiss();
                        openDirectory(currentDirectory, false);
                        showBottomBanner(cancelled.get() ? "Cancelled" : (validFiles.size() + " file(s) moved to Safe folder."));
                    }
                });
            }
        });
    }

    private void showZipExtractAlertDialog(final StorageEntry entry) {
        final Dialog calcDialog = createCalculatingDialog("Reading archive...");
        calcDialog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<ZipPreviewEntry> entries = new ArrayList<>();
                int fileCount = 0;

                try (ZipInputStream zis = new ZipInputStream(openEntryInputStream(entry))) {
                    ZipEntry ze;
                    while ((ze = zis.getNextEntry()) != null) {
                        String clean = ze.getName().replaceAll("/+$", "");
                        String base = clean.contains("/") ? clean.substring(clean.lastIndexOf('/') + 1) : clean;
                        if (!base.isEmpty()) {
                            entries.add(new ZipPreviewEntry(base, Math.max(0L, ze.getSize()), ze.isDirectory()));
                            if (!ze.isDirectory()) fileCount++;
                        }
                        zis.closeEntry();
                    }
                } catch (Exception ignored) {}

                final int totalFilesCount = Math.max(1, fileCount);
                String label = "Files";
                if (!entries.isEmpty()) {
                    String firstLower = entries.get(0).name.toLowerCase(Locale.US);
                    if (firstLower.endsWith(".apk") || firstLower.endsWith(".xapk") || firstLower.endsWith(".apks")) {
                        label = "App install files (APKs)";
                    } else if (isVideoName(firstLower) || isAudioName(firstLower) || isImageName(firstLower)) {
                        label = "Media files";
                    } else if (firstLower.endsWith(".zip") || firstLower.endsWith(".rar")) {
                        label = "Archives";
                    }
                }
                final String groupLabel = label;

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        calcDialog.dismiss();
                        renderZipExtractDialog(entry, entries, totalFilesCount, groupLabel);
                    }
                });
            }
        });
    }

    private void renderZipExtractDialog(final StorageEntry entry, List<ZipPreviewEntry> entries,
                                        int totalFilesCount, String groupLabel) {
        final Dialog dlg = createThemedDialog();
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(isNightMode ? Color.parseColor("#182038") : Color.WHITE);
        card.setRadius(56f);
        card.setCardElevation(14f);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 44, 48, 36);
        root.setMinimumWidth(860);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Extract\n\"" + entry.displayName + "\"?");
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(getPrimaryTextColor());
        root.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(totalFilesCount + (totalFilesCount == 1 ? " file" : " files") + " will be extracted and organized by category.");
        tvSub.setTextSize(13);
        tvSub.setTextColor(getSecondaryTextColor());
        tvSub.setPadding(0, 14, 0, 22);
        root.addView(tvSub);

        root.addView(createDividerLine());

        TextView tvGroup = new TextView(this);
        tvGroup.setText("📦  " + groupLabel);
        tvGroup.setTextSize(14);
        tvGroup.setTypeface(null, Typeface.BOLD);
        tvGroup.setTextColor(getPrimaryTextColor());
        tvGroup.setPadding(0, 20, 0, 14);
        root.addView(tvGroup);

        int showMax = Math.min(4, entries.size());
        for (int i = 0; i < showMax; i++) {
            ZipPreviewEntry ze = entries.get(i);
            LinearLayout fRow = new LinearLayout(this);
            fRow.setOrientation(LinearLayout.VERTICAL);
            fRow.setPadding(36, 8, 8, 8);

            TextView tvFName = new TextView(this);
            tvFName.setText(ze.name);
            tvFName.setTextSize(13);
            tvFName.setTextColor(getPrimaryTextColor());
            tvFName.setSingleLine(true);

            TextView tvFSize = new TextView(this);
            tvFSize.setText(ze.size > 0 ? formatSize(ze.size) : formatSize(entry.sizeBytes));
            tvFSize.setTextSize(12);
            tvFSize.setTextColor(getSecondaryTextColor());

            fRow.addView(tvFName);
            fRow.addView(tvFSize);
            root.addView(fRow);
        }

        if (entries.size() > showMax) {
            TextView tvMore = new TextView(this);
            tvMore.setText("+" + (entries.size() - showMax) + " more item(s)");
            tvMore.setTextSize(12);
            tvMore.setTextColor(getActiveAccentColor());
            tvMore.setPadding(36, 8, 0, 8);
            root.addView(tvMore);
        }

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = 28;
        btnRow.setLayoutParams(bLp);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(getActiveAccentColor());
        btnCancel.setPadding(28, 18, 40, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        TextView btnExtract = new TextView(this);
        btnExtract.setText("Extract");
        btnExtract.setTextSize(14);
        btnExtract.setTypeface(null, Typeface.BOLD);
        btnExtract.setTextColor(getActiveAccentColor());
        btnExtract.setPadding(28, 18, 16, 18);
        btnExtract.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                extractZipArchive(entry);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnExtract);
        root.addView(btnRow);

        card.addView(root);
        dlg.setContentView(card);
        dlg.show();
    }

    private void showConfirmActionDialog(final List<StorageEntry> targets, final String actionType) {
        if (targets.isEmpty()) return;

        int folders = 0, files = 0;
        for (StorageEntry e : targets) {
            if (e.isDirectory) folders++;
            else files++;
        }
        String summary = buildItemSummaryText(folders, files);

        final Dialog dlg = createThemedDialog();
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(isNightMode ? Color.parseColor("#182038") : Color.WHITE);
        card.setRadius(56f);
        card.setCardElevation(14f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 40);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setMinimumWidth(840);

        MaterialCardView topBadge = new MaterialCardView(this);
        topBadge.setLayoutParams(new LinearLayout.LayoutParams(124, 124));
        topBadge.setRadius(32f);
        topBadge.setCardElevation(0f);

        final boolean isDelete = "DELETE".equals(actionType);
        int badgeBg = isDelete ? Color.parseColor("#FEE2E2") : Color.parseColor("#E8F2FF");
        int badgeIconTint = isDelete ? COLOR_DANGER_ACCENT : getActiveAccentColor();
        int badgeIconRes = isDelete ? R.drawable.ic_delete_modern : R.drawable.s_app;

        topBadge.setCardBackgroundColor(badgeBg);
        ImageView ivBadge = new ImageView(this);
        ivBadge.setImageResource(badgeIconRes);
        if (isDelete) {
            ivBadge.setColorFilter(badgeIconTint, PorterDuff.Mode.SRC_IN);
            ivBadge.setPadding(28, 28, 28, 28);
        } else {
            ivBadge.clearColorFilter();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) ivBadge.setImageTintList(null);
            ivBadge.setPadding(16, 16, 16, 16);
        }
        topBadge.addView(ivBadge);
        box.addView(topBadge);

        TextView tvTitle = new TextView(this);
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(getPrimaryTextColor());
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setPadding(0, 24, 0, 14);

        TextView tvMsg = new TextView(this);
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(getSecondaryTextColor());
        tvMsg.setGravity(Gravity.CENTER);
        tvMsg.setPadding(0, 0, 0, 32);

        String confirmLabel = "Choose folder";
        if (isDelete) {
            tvTitle.setText("Delete " + summary + " permanently?");
            tvMsg.setText("This is permanent and cannot be undone. Files inside folders will also be permanently deleted.");
            confirmLabel = "Delete";
        } else if ("MOVE".equals(actionType)) {
            tvTitle.setText("Move " + summary + "?");
            tvMsg.setText("Choose a destination folder to move the selected items.");
        } else {
            tvTitle.setText("Copy " + summary + "?");
            tvMsg.setText("Choose a destination folder to copy the selected items.");
        }

        box.addView(tvTitle);
        box.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        btnRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(getActiveAccentColor());
        btnCancel.setPadding(28, 18, 40, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        TextView btnAction = new TextView(this);
        btnAction.setText(confirmLabel);
        btnAction.setTextSize(14);
        btnAction.setTypeface(null, Typeface.BOLD);
        btnAction.setTextColor(isDelete ? COLOR_DANGER_ACCENT : getActiveAccentColor());
        btnAction.setPadding(28, 18, 16, 18);
        btnAction.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                if (isDelete) {
                    runCalculatingThenDelete(targets);
                } else {
                    runCalculatingThenOpenPicker(targets, "MOVE".equals(actionType));
                }
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnAction);
        box.addView(btnRow);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void runCalculatingThenDelete(final List<StorageEntry> targets) {
        final Dialog calcDialog = createCalculatingDialog("Calculating...");
        calcDialog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final int[] counts = new int[2];
                final long totalBytes = computeTargetsTotalBytes(targets, counts);

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        calcDialog.dismiss();
                        runLiveProgressOperation(
                                targets,
                                null,
                                null,
                                "DELETE",
                                counts[0],
                                counts[1],
                                Math.max(1L, totalBytes)
                        );
                    }
                });
            }
        });
    }

    private void runCalculatingThenOpenPicker(final List<StorageEntry> targets, final boolean isMove) {
        final Dialog calcDialog = createCalculatingDialog("Calculating...");
        calcDialog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try { Thread.sleep(150); } catch (Exception ignored) {}
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        calcDialog.dismiss();
                        showDestinationPickerSheet(targets, isMove);
                    }
                });
            }
        });
    }

    private void runCalculatingThenCompress(final List<StorageEntry> targets, final String zipName) {
        final Dialog calcDialog = createCalculatingDialog("Calculating...");
        calcDialog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final int[] counts = new int[2];
                final long totalBytes = computeTargetsTotalBytes(targets, counts);

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        calcDialog.dismiss();
                        runLiveProgressOperation(
                                targets,
                                null,
                                zipName,
                                "COMPRESS",
                                counts[0],
                                counts[1],
                                Math.max(1L, totalBytes)
                        );
                    }
                });
            }
        });
    }

    private void extractZipArchive(final StorageEntry zipEntry) {
        final Dialog calcDialog = createCalculatingDialog("Calculating...");
        calcDialog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final long totalSz = Math.max(1L, zipEntry.sizeBytes);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        calcDialog.dismiss();
                        runUnzipWithProgress(zipEntry, totalSz);
                    }
                });
            }
        });
    }

    private void runUnzipWithProgress(final StorageEntry zipEntry, final long totalSz) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog prog = createThemedDialog();
        prog.setCancelable(false);
        LinearLayout box = createDialogBox(prog, "Unzipping " + zipEntry.displayName);

        final TextView tvSizeStatus = new TextView(this);
        tvSizeStatus.setText("0 B / " + formatSize(totalSz));
        tvSizeStatus.setTextSize(13);
        tvSizeStatus.setTextColor(getSecondaryTextColor());
        tvSizeStatus.setPadding(0, 14, 0, 12);
        box.addView(tvSizeStatus);

        final WaveProgressView waveView = new WaveProgressView(this);
        waveView.setColors(getActiveAccentColor(), isNightMode ? Color.parseColor("#334155") : Color.parseColor("#CBD5E1"));
        box.addView(waveView);

        box.addView(createCancelButton(prog, cancelled));
        prog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                String folderName = zipEntry.displayName.replaceFirst("[.][^.]+$", "");
                final File outDir = new File(currentDirectory, folderName);
                if (!outDir.exists()) outDir.mkdirs();

                long done = 0;
                try (ZipInputStream zis = new ZipInputStream(openEntryInputStream(zipEntry))) {
                    ZipEntry ze;
                    byte[] buf = new byte[8192];
                    String canon = outDir.getCanonicalPath();
                    String safePrefix = canon + File.separator;
                    while (!cancelled.get() && (ze = zis.getNextEntry()) != null) {
                        File target = new File(outDir, ze.getName());
                        String targetCanon = target.getCanonicalPath();
                        if (!targetCanon.startsWith(safePrefix) && !targetCanon.equals(canon)) continue;
                        if (ze.isDirectory()) {
                            target.mkdirs();
                        } else {
                            if (target.getParentFile() != null && !target.getParentFile().exists()) target.getParentFile().mkdirs();
                            try (FileOutputStream fos = new FileOutputStream(target)) {
                                int len;
                                while (!cancelled.get() && (len = zis.read(buf)) > 0) {
                                    fos.write(buf, 0, len);
                                    done += len;
                                    final long curDone = done;
                                    final int pct = Math.min(100, (int) ((curDone * 100L) / totalSz));
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            waveView.setProgressPercent(pct);
                                            tvSizeStatus.setText(formatSize(curDone) + " / " + formatSize(totalSz));
                                        }
                                    });
                                }
                            }
                        }
                        zis.closeEntry();
                    }
                    isGlobalSearchPoolLoaded = false;
                    MediaScannerConnection.scanFile(InternalStorageActivity.this, new String[]{outDir.getAbsolutePath()}, null, null);
                } catch (Exception ignored) {}

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        prog.dismiss();
                        openDirectory(currentDirectory, false);
                        showBottomBanner(cancelled.get() ? "Unzip cancelled" : ("Unzipped to " + outDir.getName()));
                    }
                });
            }
        });
    }

    private void showDestinationPickerSheet(final List<StorageEntry> targets, final boolean isMove) {
        final Dialog pickerDialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        RelativeLayout root = new RelativeLayout(this);
        root.setBackgroundColor(isNightMode ? Color.parseColor("#0A0E17") : Color.parseColor("#F3F5F9"));

        final File[] pickerDir = {currentDirectory};
        final List<StorageEntry> pickerEntries = new ArrayList<>();
        final Runnable[] refreshHolder = new Runnable[1];

        LinearLayout topBar = new LinearLayout(this);
        topBar.setId(2001);
        topBar.setLayoutParams(new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 168));
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(isNightMode ? Color.parseColor("#121826") : Color.WHITE);
        topBar.setPadding(24, 16, 24, 16);

        ImageView ivBack = new ImageView(this);
        ivBack.setLayoutParams(new LinearLayout.LayoutParams(84, 84));
        ivBack.setPadding(16, 16, 16, 16);
        ivBack.setImageResource(R.drawable.ic_back_modern);
        ivBack.setColorFilter(getPrimaryTextColor(), PorterDuff.Mode.SRC_IN);

        final TextView tvDirTitle = new TextView(this);
        tvDirTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvDirTitle.setPadding(18, 0, 18, 0);
        tvDirTitle.setTextSize(18);
        tvDirTitle.setTypeface(null, Typeface.BOLD);
        tvDirTitle.setTextColor(getPrimaryTextColor());
        tvDirTitle.setSingleLine(true);

        topBar.addView(ivBack);
        topBar.addView(tvDirTitle);
        root.addView(topBar);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setId(2002);
        RelativeLayout.LayoutParams botLp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        botLp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        bottomBar.setLayoutParams(botLp);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setBackgroundColor(isNightMode ? Color.parseColor("#121826") : Color.WHITE);
        bottomBar.setPadding(28, 22, 28, 28);

        MaterialButton btnNewFold = new MaterialButton(this);
        btnNewFold.setLayoutParams(new LinearLayout.LayoutParams(0, 112, 1f));
        btnNewFold.setText("NEW FOLDER");
        btnNewFold.setBackgroundColor(isNightMode ? Color.parseColor("#1E293B") : Color.parseColor("#F1F3F4"));
        btnNewFold.setTextColor(getPrimaryTextColor());
        btnNewFold.setCornerRadius(40);

        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(24, 1));

        MaterialButton btnConfirm = new MaterialButton(this);
        btnConfirm.setLayoutParams(new LinearLayout.LayoutParams(0, 112, 1f));
        btnConfirm.setText(isMove ? "MOVE HERE" : "COPY HERE");
        btnConfirm.setBackgroundColor(getActiveAccentColor());
        btnConfirm.setTextColor(Color.WHITE);
        btnConfirm.setCornerRadius(40);

        bottomBar.addView(btnNewFold);
        bottomBar.addView(gap);
        bottomBar.addView(btnConfirm);
        root.addView(bottomBar);

        final RecyclerView rvPicker = new RecyclerView(this);
        RelativeLayout.LayoutParams rvLp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        rvLp.addRule(RelativeLayout.BELOW, 2001);
        rvLp.addRule(RelativeLayout.ABOVE, 2002);
        rvPicker.setLayoutParams(rvLp);
        rvPicker.setLayoutManager(new LinearLayoutManager(this));
        rvPicker.setPadding(24, 16, 24, 16);
        rvPicker.setClipToPadding(false);

        final RecyclerView.Adapter<StorageAdapter.ViewHolder> pickerAdapter = new RecyclerView.Adapter<StorageAdapter.ViewHolder>() {
            @NonNull
            @Override
            public StorageAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
                return adapter.new ViewHolder(view);
            }

            @Override
            public void onBindViewHolder(@NonNull StorageAdapter.ViewHolder holder, int position) {
                final StorageEntry entry = pickerEntries.get(position);
                holder.tvAudioTitle.setText(entry.displayName);
                holder.tvAudioTitle.setTextColor(getPrimaryTextColor());

                String dateStr = DateFormat.format("MMM dd", new Date(entry.lastModifiedMs)).toString();
                holder.tvAudioMeta.setText(entry.isDirectory ? dateStr : (formatSize(entry.sizeBytes) + " • " + dateStr));
                holder.tvAudioMeta.setTextColor(getSecondaryTextColor());

                loadEntryThumb(entry, holder.ivAudioItemThumb);
                holder.ivAudioMore.setVisibility(View.GONE);
                holder.ivAudioCheck.setVisibility(View.GONE);
                if (holder.ivAudioStarBadge != null) holder.ivAudioStarBadge.setVisibility(View.GONE);
                holder.cardAudioItem.setCardBackgroundColor(isNightMode ? Color.parseColor("#121826") : Color.WHITE);

                holder.cardAudioItem.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (entry.isDirectory) {
                            if (isRestrictedAndroidSubfolder(entry.file) && resolveSafDocumentFile(entry.file) == null) {
                                showSafGrantPromptDialog(entry.file);
                                return;
                            }
                            pickerDir[0] = entry.file;
                            if (refreshHolder[0] != null) refreshHolder[0].run();
                        }
                    }
                });
            }

            @Override
            public int getItemCount() {
                return pickerEntries.size();
            }
        };
        rvPicker.setAdapter(pickerAdapter);
        root.addView(rvPicker);

        refreshHolder[0] = new Runnable() {
            @Override
            public void run() {
                tvDirTitle.setText(pickerDir[0].getAbsolutePath().equals(rootStorageDir.getAbsolutePath())
                        ? "Internal storage" : pickerDir[0].getName());
                pickerEntries.clear();

                List<StorageEntry> loaded = loadEntriesForDirectory(pickerDir[0]);
                pickerEntries.addAll(loaded);
                Collections.sort(pickerEntries, new Comparator<StorageEntry>() {
                    @Override
                    public int compare(StorageEntry o1, StorageEntry o2) {
                        if (o1.isDirectory && !o2.isDirectory) return -1;
                        if (!o1.isDirectory && o2.isDirectory) return 1;
                        return o1.displayName.compareToIgnoreCase(o2.displayName);
                    }
                });
                pickerAdapter.notifyDataSetChanged();
            }
        };

        ivBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!pickerDir[0].getAbsolutePath().equals(rootStorageDir.getAbsolutePath()) && pickerDir[0].getParentFile() != null) {
                    pickerDir[0] = pickerDir[0].getParentFile();
                    if (refreshHolder[0] != null) refreshHolder[0].run();
                } else {
                    pickerDialog.dismiss();
                }
            }
        });

        btnNewFold.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCreateFolderDialog(pickerDir[0], refreshHolder[0]);
            }
        });

        btnConfirm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final File destFolder = pickerDir[0];
                if (isRestrictedAndroidSubfolder(destFolder) && resolveSafDocumentFile(destFolder) == null) {
                    showSafGrantPromptDialog(destFolder);
                    return;
                }
                pickerDialog.dismiss();

                final Dialog calcDialog = createCalculatingDialog("Calculating...");
                calcDialog.show();

                workerExecutor.execute(new Runnable() {
                    @Override
                    public void run() {
                        final int[] counts = new int[2];
                        final long totalBytes = computeTargetsTotalBytes(targets, counts);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                calcDialog.dismiss();
                                runLiveProgressOperation(
                                        targets,
                                        destFolder,
                                        null,
                                        isMove ? "MOVE" : "COPY",
                                        counts[0],
                                        counts[1],
                                        Math.max(1L, totalBytes)
                                );
                            }
                        });
                    }
                });
            }
        });

        refreshHolder[0].run();
        pickerDialog.setContentView(root);
        pickerDialog.show();
    }

    private void runLiveProgressOperation(final List<StorageEntry> targets, final File destDir,
                                          final String zipName, final String opType,
                                          final int folders, final int files, final long totalBytes) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog prog = createThemedDialog();
        prog.setCancelable(false);

        final String itemPart = buildItemSummaryText(folders, files);
        String verbTitle;
        if ("DELETE".equals(opType)) verbTitle = "Deleting " + itemPart;
        else if ("MOVE".equals(opType)) verbTitle = "Moving " + itemPart;
        else if ("COPY".equals(opType)) verbTitle = "Copying " + itemPart;
        else verbTitle = "Compressing " + itemPart;

        LinearLayout box = createDialogBox(prog, verbTitle);

        final TextView tvSizeStatus = new TextView(this);
        tvSizeStatus.setText("0 B / " + formatSize(totalBytes));
        tvSizeStatus.setTextSize(13);
        tvSizeStatus.setTextColor(getSecondaryTextColor());
        tvSizeStatus.setPadding(0, 14, 0, 12);
        box.addView(tvSizeStatus);

        final WaveProgressView waveView = new WaveProgressView(this);
        waveView.setColors(getActiveAccentColor(), isNightMode ? Color.parseColor("#334155") : Color.parseColor("#CBD5E1"));
        box.addView(waveView);

        box.addView(createCancelButton(prog, cancelled));
        prog.show();

        workerExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final long[] processedBytes = {0L};
                final List<String> scanned = new ArrayList<>();

                if ("DELETE".equals(opType)) {
                    for (StorageEntry entry : targets) {
                        if (cancelled.get()) break;
                        deleteEntryTrackingBytes(entry, totalBytes, processedBytes, scanned, waveView, tvSizeStatus);
                        starredPaths.remove(entry.file.getAbsolutePath());
                    }
                    saveStarredSet();
                } else if ("MOVE".equals(opType) || "COPY".equals(opType)) {
                    for (StorageEntry entry : targets) {
                        if (cancelled.get()) break;
                        File dest = new File(destDir, entry.displayName);
                        if (!entry.file.getAbsolutePath().equals(dest.getAbsolutePath())) {
                            copyEntryTrackingBytes(entry, dest, totalBytes, processedBytes, scanned, waveView, tvSizeStatus, cancelled);
                            if ("MOVE".equals(opType) && !cancelled.get()) {
                                if (entry.docFile != null) {
                                    entry.docFile.delete();
                                } else if (deleteRecursively(entry.file)) {
                                    scanned.add(entry.file.getAbsolutePath());
                                }
                            }
                        }
                    }
                } else if ("COMPRESS".equals(opType)) {
                    File outZip = new File(currentDirectory, zipName);
                    try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outZip))) {
                        for (StorageEntry e : targets) {
                            if (cancelled.get()) break;
                            zipEntryRecursive(e, e.displayName, zos, totalBytes, processedBytes, waveView, tvSizeStatus, cancelled);
                        }
                        scanned.add(outZip.getAbsolutePath());
                    } catch (Exception ignored) {}
                }

                if (!scanned.isEmpty()) {
                    isGlobalSearchPoolLoaded = false;
                    MediaScannerConnection.scanFile(InternalStorageActivity.this, scanned.toArray(new String[0]), null, null);
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        prog.dismiss();
                        openDirectory(currentDirectory, false);

                        if (cancelled.get()) {
                            showBottomBanner("Cancelled");
                        } else if ("DELETE".equals(opType)) {
                            showBottomBanner(itemPart + " deleted.");
                        } else if ("MOVE".equals(opType)) {
                            showBottomBanner(itemPart + " moved to " + destDir.getName() + ".");
                        } else if ("COPY".equals(opType)) {
                            showBottomBanner(itemPart + " copied to " + destDir.getName() + ".");
                        } else {
                            showBottomBanner("Created " + zipName + ".");
                        }
                    }
                });
            }
        });
    }

    private void zipEntryRecursive(StorageEntry source, String entryPath, ZipOutputStream zos,
                                   final long totalBytes, final long[] processedBytes,
                                   final WaveProgressView waveView, final TextView tvSizeStatus,
                                   final AtomicBoolean cancelled) throws Exception {
        if (cancelled.get()) return;
        if (source.isDirectory) {
            String dirEntryName = entryPath.endsWith("/") ? entryPath : entryPath + "/";
            zos.putNextEntry(new ZipEntry(dirEntryName));
            zos.closeEntry();

            if (source.docFile != null) {
                for (DocumentFile child : source.docFile.listFiles()) {
                    if (cancelled.get()) break;
                    String cName = child.getName() != null ? child.getName() : "item";
                    zipEntryRecursive(new StorageEntry(child, new File(source.file, cName).getAbsolutePath()),
                            dirEntryName + cName, zos, totalBytes, processedBytes, waveView, tvSizeStatus, cancelled);
                }
            } else {
                File[] children = source.file.listFiles();
                if (children != null) {
                    for (File child : children) {
                        if (cancelled.get()) break;
                        zipEntryRecursive(new StorageEntry(child), dirEntryName + child.getName(),
                                zos, totalBytes, processedBytes, waveView, tvSizeStatus, cancelled);
                    }
                }
            }
        } else {
            try (InputStream in = openEntryInputStream(source)) {
                zos.putNextEntry(new ZipEntry(entryPath));
                byte[] buf = new byte[8192];
                int len;
                while (!cancelled.get() && (len = in.read(buf)) > 0) {
                    zos.write(buf, 0, len);
                    processedBytes[0] += len;
                    final long cur = processedBytes[0];
                    final int pct = Math.min(100, (int) ((cur * 100L) / totalBytes));
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            waveView.setProgressPercent(pct);
                            tvSizeStatus.setText(formatSize(cur) + " / " + formatSize(totalBytes));
                        }
                    });
                }
                zos.closeEntry();
            }
        }
    }

    private void copyEntryTrackingBytes(StorageEntry srcEntry, File dest, final long totalBytes, final long[] processedBytes,
                                        final List<String> scanned, final WaveProgressView waveView, final TextView tvSizeStatus,
                                        final AtomicBoolean cancelled) {
        if (cancelled.get()) return;
        if (srcEntry.isDirectory) {
            if (isRestrictedAndroidSubfolder(dest)) {
                DocumentFile parentDoc = resolveSafDocumentFile(dest.getParentFile());
                if (parentDoc != null && parentDoc.findFile(dest.getName()) == null) {
                    parentDoc.createDirectory(dest.getName());
                }
            } else if (!dest.exists()) {
                dest.mkdirs();
            }

            if (srcEntry.docFile != null) {
                for (DocumentFile child : srcEntry.docFile.listFiles()) {
                    if (cancelled.get()) break;
                    String cName = child.getName() != null ? child.getName() : "item";
                    copyEntryTrackingBytes(new StorageEntry(child, new File(srcEntry.file, cName).getAbsolutePath()),
                            new File(dest, cName), totalBytes, processedBytes, scanned, waveView, tvSizeStatus, cancelled);
                }
            } else {
                File[] children = srcEntry.file.listFiles();
                if (children != null) {
                    for (File c : children) {
                        if (cancelled.get()) break;
                        copyEntryTrackingBytes(new StorageEntry(c), new File(dest, c.getName()),
                                totalBytes, processedBytes, scanned, waveView, tvSizeStatus, cancelled);
                    }
                }
            }
        } else {
            try (InputStream in = openEntryInputStream(srcEntry);
                 OutputStream out = openDestOutputStream(dest, srcEntry.docFile != null ? srcEntry.docFile.getType() : null)) {
                byte[] buf = new byte[8192];
                int len;
                while (!cancelled.get() && (len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                    processedBytes[0] += len;
                    final long cur = processedBytes[0];
                    final int pct = Math.min(100, (int) ((cur * 100L) / totalBytes));
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            waveView.setProgressPercent(pct);
                            tvSizeStatus.setText(formatSize(cur) + " / " + formatSize(totalBytes));
                        }
                    });
                }
                if (!isRestrictedAndroidSubfolder(dest)) {
                    scanned.add(dest.getAbsolutePath());
                }
            } catch (Exception ignored) {}
        }
    }

    private void deleteEntryTrackingBytes(StorageEntry entry, final long totalBytes, final long[] deletedSoFar,
                                          final List<String> scanned, final WaveProgressView waveView, final TextView tvSizeStatus) {
        if (entry.docFile != null) {
            long sz = Math.max(1L, entry.sizeBytes);
            if (entry.docFile.delete()) {
                deletedSoFar[0] += sz;
                final long curDel = deletedSoFar[0];
                final int pct = Math.min(100, (int) ((curDel * 100L) / totalBytes));
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        waveView.setProgressPercent(pct);
                        tvSizeStatus.setText(formatSize(curDel) + " / " + formatSize(totalBytes));
                    }
                });
            }
            return;
        }

        File f = entry.file;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) {
                    deleteEntryTrackingBytes(new StorageEntry(c), totalBytes, deletedSoFar, scanned, waveView, tvSizeStatus);
                }
            }
            if (f.delete()) scanned.add(f.getAbsolutePath());
        } else {
            long sz = f.length();
            if (f.delete()) {
                scanned.add(f.getAbsolutePath());
                deletedSoFar[0] += sz;
                final long curDel = deletedSoFar[0];
                final int pct = Math.min(100, (int) ((curDel * 100L) / totalBytes));
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        waveView.setProgressPercent(pct);
                        tvSizeStatus.setText(formatSize(curDel) + " / " + formatSize(totalBytes));
                    }
                });
            }
        }
    }

    private TextView createCancelButton(final Dialog dlg, final AtomicBoolean cancelledFlag) {
        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(getActiveAccentColor());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.END;
        cLp.topMargin = 20;
        btnCancel.setLayoutParams(cLp);
        btnCancel.setPadding(24, 14, 12, 8);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelledFlag.set(true);
                dlg.dismiss();
            }
        });
        return btnCancel;
    }

    private long computeTargetsTotalBytes(List<StorageEntry> targets, int[] counts) {
        long tot = 0L;
        for (StorageEntry e : targets) {
            if (e.isDirectory) {
                counts[0]++;
                tot += computeFolderStats(e, counts);
            } else {
                counts[1]++;
                tot += e.sizeBytes;
            }
        }
        return tot;
    }

    private long computeFolderStats(StorageEntry entry, int[] counts) {
        long sz = 0L;
        if (entry.docFile != null) {
            for (DocumentFile child : entry.docFile.listFiles()) {
                String cName = child.getName() != null ? child.getName() : "item";
                StorageEntry childEntry = new StorageEntry(child, new File(entry.file, cName).getAbsolutePath());
                if (child.isDirectory()) {
                    counts[0]++;
                    sz += computeFolderStats(childEntry, counts);
                } else {
                    counts[1]++;
                    sz += childEntry.sizeBytes;
                }
            }
            return sz;
        }
        File[] list = entry.file.listFiles();
        if (list != null) {
            for (File f : list) {
                if (f.isDirectory()) {
                    counts[0]++;
                    sz += computeFolderStats(new StorageEntry(f), counts);
                } else {
                    counts[1]++;
                    sz += f.length();
                }
            }
        }
        return sz;
    }

    private String buildItemSummaryText(int folders, int files) {
        List<String> parts = new ArrayList<>();
        if (folders > 0) parts.add(folders + (folders == 1 ? " folder" : " folders"));
        if (files > 0) parts.add(files + (files == 1 ? " file" : " files"));
        if (parts.isEmpty()) return "0 items";
        if (parts.size() == 1) return parts.get(0);
        return parts.get(0) + " and " + parts.get(1);
    }

    private Dialog createCalculatingDialog(String label) {
        Dialog dlg = createThemedDialog();
        dlg.setCancelable(false);
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(isNightMode ? Color.parseColor("#182038") : Color.WHITE);
        card.setRadius(56f);
        card.setCardElevation(14f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 42, 52, 42);
        box.setMinimumWidth(840);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(18);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(getPrimaryTextColor());
        tv.setPadding(0, 0, 0, 18);
        box.addView(tv);

        WaveProgressView wave = new WaveProgressView(this);
        wave.setColors(getActiveAccentColor(), isNightMode ? Color.parseColor("#334155") : Color.parseColor("#CBD5E1"));
        wave.setProgressPercent(45);
        box.addView(wave);

        card.addView(box);
        dlg.setContentView(card);
        return dlg;
    }

    private void showInfoSheet(final StorageEntry entry) {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(44, 24, 44, 44);
        root.setBackgroundColor(isNightMode ? Color.parseColor("#121826") : Color.WHITE);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(0, 0, 0, 20);

        ImageView ivBack = new ImageView(this);
        ivBack.setLayoutParams(new LinearLayout.LayoutParams(76, 76));
        ivBack.setPadding(14, 14, 14, 14);
        ivBack.setImageResource(R.drawable.ic_back_modern);
        ivBack.setColorFilter(getPrimaryTextColor(), PorterDuff.Mode.SRC_IN);
        ivBack.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sheet.dismiss(); }
        });

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(16, 0, 16, 0);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(entry.displayName);
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(getPrimaryTextColor());
        tvTitle.setSingleLine(true);

        final TextView tvSubMeta = new TextView(this);
        String relTime = dateUtilsRelative(entry.lastModifiedMs);
        tvSubMeta.setText(entry.isDirectory
                ? ("Calculating size • " + relTime)
                : (formatSize(entry.sizeBytes) + " • " + relTime));
        tvSubMeta.setTextSize(12);
        tvSubMeta.setTextColor(getSecondaryTextColor());

        titleCol.addView(tvTitle);
        titleCol.addView(tvSubMeta);

        ImageView ivClose = new ImageView(this);
        ivClose.setLayoutParams(new LinearLayout.LayoutParams(76, 76));
        ivClose.setPadding(16, 16, 16, 16);
        ivClose.setImageResource(R.drawable.ic_close_modern);
        ivClose.setColorFilter(getPrimaryTextColor(), PorterDuff.Mode.SRC_IN);
        ivClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sheet.dismiss(); }
        });

        topBar.addView(ivBack);
        topBar.addView(titleCol);
        topBar.addView(ivClose);
        root.addView(topBar);

        MaterialCardView previewCard = new MaterialCardView(this);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 460);
        pLp.setMargins(0, 8, 0, 28);
        previewCard.setLayoutParams(pLp);
        previewCard.setRadius(36f);
        previewCard.setCardElevation(0f);
        previewCard.setCardBackgroundColor(isNightMode ? Color.parseColor("#1E293B") : Color.parseColor("#E6E8EC"));

        ImageView ivBigPreview = new ImageView(this);
        ivBigPreview.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (entry.isDirectory) {
            ivBigPreview.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            ivBigPreview.setPadding(110, 110, 110, 110);
            ivBigPreview.clearColorFilter();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) ivBigPreview.setImageTintList(null);
            ivBigPreview.setImageResource(R.drawable.s_app);
        } else {
            loadEntryThumb(entry, ivBigPreview);
        }
        previewCard.addView(ivBigPreview);
        root.addView(previewCard);

        String dateStr = DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(entry.lastModifiedMs)).toString();
        root.addView(createCleanInfoBlock("Last modified", dateStr));
        root.addView(createDividerLine());

        final TextView tvContentsVal = new TextView(this);
        tvContentsVal.setTextSize(14);
        tvContentsVal.setTextColor(getPrimaryTextColor());
        tvContentsVal.setPadding(0, 6, 0, 16);
        tvContentsVal.setText(entry.isDirectory ? "Calculating..." : "File");

        LinearLayout contentsBlock = new LinearLayout(this);
        contentsBlock.setOrientation(LinearLayout.VERTICAL);
        contentsBlock.setPadding(0, 10, 0, 4);
        TextView tvCLabel = new TextView(this);
        tvCLabel.setText(entry.isDirectory ? "Folder contents" : "Type");
        tvCLabel.setTextSize(12);
        tvCLabel.setTextColor(getSecondaryTextColor());
        contentsBlock.addView(tvCLabel);
        contentsBlock.addView(tvContentsVal);
        root.addView(contentsBlock);
        root.addView(createDividerLine());

        root.addView(createCleanInfoBlock("Location", entry.file.getAbsolutePath()));

        if (entry.isDirectory) {
            workerExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    final int[] counts = new int[2];
                    final long totalBytes = computeFolderStats(entry, counts);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            tvSubMeta.setText(formatSize(totalBytes) + " • " + dateUtilsRelative(entry.lastModifiedMs));
                            tvContentsVal.setText(counts[0] + " folders • " + counts[1] + " files");
                        }
                    });
                }
            });
        }

        sheet.setContentView(root);
        sheet.show();
    }

    private String dateUtilsRelative(long ms) {
        long diff = Math.max(0L, System.currentTimeMillis() - ms);
        long mins = diff / 60000L;
        if (mins < 1) return "Just now";
        if (mins < 60) return mins + " mins ago";
        long hrs = mins / 60L;
        if (hrs < 24) return hrs + " hours ago";
        long days = hrs / 24L;
        return days + " days ago";
    }

    private LinearLayout createCleanInfoBlock(String label, String val) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, 12, 0, 14);

        TextView tvL = new TextView(this);
        tvL.setText(label);
        tvL.setTextSize(12);
        tvL.setTextColor(getSecondaryTextColor());

        TextView tvV = new TextView(this);
        tvV.setText(val);
        tvV.setTextSize(14);
        tvV.setTextColor(getPrimaryTextColor());
        tvV.setPadding(0, 6, 0, 0);

        block.addView(tvL);
        block.addView(tvV);
        return block;
    }

    private View createDividerLine() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 2));
        v.setBackgroundColor(isNightMode ? Color.parseColor("#1E293B") : Color.parseColor("#E2E8F0"));
        return v;
    }

    private void collectFiles(File dir, List<File> out) {
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isDirectory()) collectFiles(f, out);
            else out.add(f);
        }
    }

    private void shareSelectedDirect() {
        if (selectedEntries.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<>();
        for (StorageEntry entry : selectedEntries) {
            if (!entry.isDirectory) {
                Uri u = getSafeUri(entry);
                if (u != null) uris.add(u);
            } else if (entry.docFile == null) {
                List<File> inner = new ArrayList<>();
                collectFiles(entry.file, inner);
                for (File f : inner) {
                    Uri u = getSafeUri(f);
                    if (u != null) uris.add(u);
                }
            }
        }
        if (uris.isEmpty()) {
            Toast.makeText(this, "Selected folder has no files to share", Toast.LENGTH_SHORT).show();
            return;
        }

        Intent shareIntent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        shareIntent.setType("*/*");
        shareIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        Intent quickShareIntent = new Intent(shareIntent);
        quickShareIntent.setPackage("com.google.android.gms");
        try {
            startActivity(quickShareIntent);
        } catch (Exception e) {
            startActivity(Intent.createChooser(shareIntent, "Quick Share"));
        }
    }

    private boolean deleteRecursively(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursively(c);
            }
        }
        return f.delete();
    }

    private Dialog createThemedDialog() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return dlg;
    }

    private LinearLayout createDialogBox(Dialog dlg, String title) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(isNightMode ? Color.parseColor("#182038") : Color.WHITE);
        card.setRadius(56f);
        card.setCardElevation(14f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 40);
        box.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(getPrimaryTextColor());
        box.addView(tvTitle);

        card.addView(box);
        dlg.setContentView(card);
        return box;
    }

    private int getPrimaryTextColor() {
        return isNightMode ? Color.parseColor("#F8FAFC") : Color.parseColor("#1F1F1F");
    }

    private int getSecondaryTextColor() {
        return isNightMode ? Color.parseColor("#CBD5E1") : Color.parseColor("#475569");
    }

    private void openStorageEntry(StorageEntry entry) {
        if (entry.isDirectory) {
            openDirectory(entry.file, true);
            return;
        }

        String lower = entry.displayName.toLowerCase(Locale.US);
        Uri safeUri = getSafeUri(entry);

        if (entry.docFile == null) {
            File f = entry.file;
            File parentDir = f.getParentFile() != null ? f.getParentFile() : currentDirectory;

            if (isVideoName(lower)) {
                List<VideoPlayerActivity.VideoItem> vidList = new ArrayList<>();
                int targetIdx = 0;
                for (StorageEntry s : displayedEntries) {
                    if (!s.isDirectory && s.docFile == null && isVideoName(s.displayName.toLowerCase(Locale.US))) {
                        if (s.file.getAbsolutePath().equals(f.getAbsolutePath())) targetIdx = vidList.size();
                        vidList.add(new VideoPlayerActivity.VideoItem(s.displayName, s.file.getAbsolutePath(), getSafeUri(s)));
                    }
                }
                VideoPlayerActivity.activePlaylist = vidList;
                VideoPlayerActivity.currentVideoIndex = targetIdx;
                VideoPlayerActivity.playlistSourceName = parentDir != null ? parentDir.getName() : tvStorageTitle.getText().toString();
                startActivity(new Intent(this, VideoPlayerActivity.class));
                return;
            }

            if (isAudioName(lower)) {
                startService(new Intent(this, Music2Service.class));
                List<Music2Service.TrackItem> audList = new ArrayList<>();
                int targetIdx = 0;
                for (StorageEntry s : displayedEntries) {
                    if (!s.isDirectory && s.docFile == null && isAudioName(s.displayName.toLowerCase(Locale.US))) {
                        if (s.file.getAbsolutePath().equals(f.getAbsolutePath())) targetIdx = audList.size();
                        String cleanTitle = s.displayName.replaceFirst("[.][^.]+$", "");
                        String albumName = s.file.getParentFile() != null ? s.file.getParentFile().getName() : parentDir.getName();
                        audList.add(new Music2Service.TrackItem(
                                cleanTitle, albumName,
                                s.file.getAbsolutePath(), getSafeUri(s), 0, s.sizeBytes
                        ));
                    }
                }
                Music2Service.queueList.clear();
                Music2Service.queueList.addAll(audList);
                Music2Service.currentIndex = targetIdx;
                Music2Service.sourceTitle = parentDir.getName().toUpperCase(Locale.US);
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

            if (isImageName(lower)) {
                List<ImageViewerActivity.ImageItem> imgList = new ArrayList<>();
                int targetIdx = 0;
                for (StorageEntry s : displayedEntries) {
                    if (!s.isDirectory && s.docFile == null && isImageName(s.displayName.toLowerCase(Locale.US))) {
                        if (s.file.getAbsolutePath().equals(f.getAbsolutePath())) targetIdx = imgList.size();
                        imgList.add(new ImageViewerActivity.ImageItem(
                                s.displayName, s.file.getAbsolutePath(), getSafeUri(s),
                                s.sizeBytes, s.lastModifiedMs
                        ));
                    }
                }
                ImageViewerActivity.activeImageList = imgList;
                ImageViewerActivity.currentImageIndex = targetIdx;
                ImageViewerActivity.imageSourceName = parentDir.getName();
                startActivity(new Intent(this, ImageViewerActivity.class));
                return;
            }

            if (lower.endsWith(".pdf")) {
                Intent intent = new Intent(this, PdfViewerActivity.class);
                intent.putExtra(PdfViewerActivity.EXTRA_FILE_PATH, f.getAbsolutePath());
                startActivity(intent);
                return;
            }

            if (lower.endsWith(".html") || lower.endsWith(".htm")) {
                Intent intent = new Intent(this, HtmlViewerActivity.class);
                intent.putExtra(HtmlViewerActivity.EXTRA_FILE_PATH, f.getAbsolutePath());
                startActivity(intent);
                return;
            }

            if (isCodeName(lower)) {
                Intent intent = new Intent(this, CodeEditorActivity.class);
                intent.putExtra(CodeEditorActivity.EXTRA_FILE_PATH, f.getAbsolutePath());
                startActivity(intent);
                return;
            }
        }

        if (lower.endsWith(".zip")) {
            showZipExtractAlertDialog(entry);
            return;
        }

        if (lower.endsWith(".apk")) {
            if (safeUri == null) {
                Toast.makeText(this, "Unable to open APK file", Toast.LENGTH_SHORT).show();
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(this, "Please allow 'Install unknown apps' permission", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                return;
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(safeUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return;
        }

        openFileWithExternalApp(entry);
    }

    private void toggleSelection(StorageEntry entry) {
        if (selectedEntries.contains(entry)) selectedEntries.remove(entry);
        else selectedEntries.add(entry);
        updateSelectionToolbar();
    }

    private void updateSelectionToolbar() {
        if (selectedEntries.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            layoutStorageNormalBar.setVisibility(View.GONE);
            layoutStorageSearchBar.setVisibility(View.GONE);
            layoutStorageSelectionBar.setVisibility(View.VISIBLE);
            tvStorageSelCount.setText(selectedEntries.size() + " selected");
            adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedEntries.clear();
        layoutStorageSelectionBar.setVisibility(View.GONE);
        layoutStorageNormalBar.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private boolean isVideoName(String lower) {
        return lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm");
    }

    private boolean isAudioName(String lower) {
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") || lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".flac");
    }

    private boolean isImageName(String lower) {
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif");
    }

    private boolean isCodeName(String lower) {
        return lower.endsWith(".java") || lower.endsWith(".xml") || lower.endsWith(".php") || lower.endsWith(".json") ||
                lower.endsWith(".txt") || lower.endsWith(".js") || lower.endsWith(".css") || lower.endsWith(".py");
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

    private String getThumbCacheKey(StorageEntry entry) {
        return entry.file.getAbsolutePath() + "_" + entry.sizeBytes + "_" + entry.lastModifiedMs;
    }

    private File getDiskThumbFile(String key) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(key.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return new File(diskThumbCacheDir, sb.toString() + ".jpg");
        } catch (Exception e) {
            return new File(diskThumbCacheDir, Integer.toHexString(key.hashCode()) + ".jpg");
        }
    }

    private Bitmap readDiskThumb(File diskFile) {
        if (diskFile == null || !diskFile.exists()) return null;
        try {
            return BitmapFactory.decodeFile(diskFile.getAbsolutePath());
        } catch (Exception e) {
            return null;
        }
    }

    private void writeDiskThumb(File diskFile, Bitmap bmp) {
        if (diskFile == null || bmp == null) return;
        try (FileOutputStream fos = new FileOutputStream(diskFile)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 75, fos);
        } catch (Exception ignored) {}
    }

    private void bindBitmapToThumb(ImageView iv, Bitmap bmp) {
        iv.clearColorFilter();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) iv.setImageTintList(null);
        iv.setPadding(0, 0, 0, 0);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageBitmap(bmp);
    }

    private void loadEntryThumb(final StorageEntry entry, final ImageView iv) {
        final String cacheKey = getThumbCacheKey(entry);
        final String path = entry.file.getAbsolutePath();
        final String lower = entry.displayName.toLowerCase(Locale.US);
        iv.setTag(cacheKey);

        Bitmap cached = thumbCache.get(cacheKey);
        if (cached != null) {
            bindBitmapToThumb(iv, cached);
            return;
        }

        int px = (int) (14 * getResources().getDisplayMetrics().density);
        iv.setPadding(px, px, px, px);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);

        if (entry.isDirectory) {
            iv.clearColorFilter();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) iv.setImageTintList(null);
            int pad = (int) (8 * getResources().getDisplayMetrics().density);
            iv.setPadding(pad, pad, pad, pad);
            iv.setImageResource(R.drawable.s_app);
            return;
        } else if (isVideoName(lower)) {
            iv.setImageResource(R.drawable.ic_video);
            iv.setColorFilter(Color.parseColor("#D93025"), PorterDuff.Mode.SRC_IN);
        } else if (isAudioName(lower)) {
            iv.setImageResource(R.drawable.ic_audio);
            iv.setColorFilter(COLOR_SECONDARY_ACCENT, PorterDuff.Mode.SRC_IN);
        } else if (isImageName(lower)) {
            iv.setImageResource(R.drawable.ic_image);
            iv.setColorFilter(getActiveAccentColor(), PorterDuff.Mode.SRC_IN);
        } else if (lower.endsWith(".apk")) {
            iv.setImageResource(R.drawable.ic_apps);
            iv.setColorFilter(Color.parseColor("#188038"), PorterDuff.Mode.SRC_IN);
        } else {
            iv.setImageResource(R.drawable.ic_file_doc);
            iv.setColorFilter(getActiveAccentColor(), PorterDuff.Mode.SRC_IN);
        }

        if (entry.docFile == null && (isVideoName(lower) || isImageName(lower) || isAudioName(lower) || lower.endsWith(".apk"))) {
            workerExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    final File diskFile = getDiskThumbFile(cacheKey);
                    Bitmap bmp = readDiskThumb(diskFile);

                    if (bmp == null) {
                        if (lower.endsWith(".apk")) {
                            bmp = extractApkIconBitmap(path);
                        } else if (isImageName(lower)) {
                            BitmapFactory.Options opts = new BitmapFactory.Options();
                            opts.inSampleSize = 4;
                            bmp = BitmapFactory.decodeFile(path, opts);
                        } else if (isVideoName(lower)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                try {
                                    bmp = ThumbnailUtils.createVideoThumbnail(entry.file, new Size(160, 160), null);
                                } catch (Exception ignored) {}
                            }
                            if (bmp == null) {
                                bmp = ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
                            }
                            if (bmp != null && (bmp.getWidth() > 240 || bmp.getHeight() > 240)) {
                                bmp = Bitmap.createScaledBitmap(bmp, 160, 160, true);
                            }
                        } else {
                            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                            try {
                                mmr.setDataSource(path);
                                byte[] art = mmr.getEmbeddedPicture();
                                if (art != null) {
                                    BitmapFactory.Options opts = new BitmapFactory.Options();
                                    opts.inSampleSize = 2;
                                    bmp = BitmapFactory.decodeByteArray(art, 0, art.length, opts);
                                }
                            } catch (Exception ignored) {
                            } finally {
                                try { mmr.release(); } catch (Exception ignored) {}
                            }
                        }

                        if (bmp != null) {
                            writeDiskThumb(diskFile, bmp);
                        }
                    }

                    if (bmp != null) {
                        thumbCache.put(cacheKey, bmp);
                        final Bitmap finalBmp = bmp;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (cacheKey.equals(iv.getTag())) {
                                    bindBitmapToThumb(iv, finalBmp);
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
        if (mb < 1024) return String.format(Locale.US, "%.0f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        workerExecutor.shutdownNow();
    }

    class StorageAdapter extends RecyclerView.Adapter<StorageAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            final StorageEntry entry = displayedEntries.get(position);
            holder.tvAudioTitle.setText(entry.displayName);
            holder.tvAudioTitle.setTextColor(getPrimaryTextColor());

            String dateStr = DateFormat.format("MMM dd", new Date(entry.lastModifiedMs)).toString();
            String baseMeta = entry.isDirectory ? dateStr : (formatSize(entry.sizeBytes) + " • " + dateStr);
            if (!searchQuery.isEmpty()) {
                String folderLoc = getRelativeFolderPath(entry.file);
                if (!folderLoc.isEmpty()) {
                    baseMeta = baseMeta + " • 📁 " + folderLoc;
                }
            }
            holder.tvAudioMeta.setText(baseMeta);
            holder.tvAudioMeta.setTextColor(getSecondaryTextColor());

            loadEntryThumb(entry, holder.ivAudioItemThumb);

            if (holder.ivAudioStarBadge != null) {
                boolean starred;
                synchronized (starredPaths) {
                    starred = starredPaths.contains(entry.file.getAbsolutePath());
                }
                holder.ivAudioStarBadge.setVisibility(starred ? View.VISIBLE : View.GONE);
            }

            boolean isSelected = selectedEntries.contains(entry);
            int normalCardBg;
            int selectedCardBg;
            int activeAccent = getActiveAccentColor();

            if (MODE_3D.equals(currentThemeMode)) {
                normalCardBg = Color.parseColor("#D90F2E28");
                selectedCardBg = Color.parseColor("#E6164E43");
                holder.cardAudioItem.setCardElevation(12f);
                holder.cardAudioItem.setStrokeWidth(2);
                holder.cardAudioItem.setStrokeColor(isSelected ? activeAccent : Color.parseColor("#1E4D44"));
            } else if (MODE_BUTTERFLY.equals(currentThemeMode)) {
                normalCardBg = Color.parseColor("#D9241442");
                selectedCardBg = Color.parseColor("#E63D1E6D");
                holder.cardAudioItem.setCardElevation(14f);
                holder.cardAudioItem.setStrokeWidth(2);
                holder.cardAudioItem.setStrokeColor(isSelected ? activeAccent : Color.parseColor("#4C2882"));
            } else if (MODE_CUSTOM.equals(currentThemeMode)) {
                normalCardBg = Color.parseColor("#B3111827");
                selectedCardBg = Color.parseColor("#D90F3443");
                holder.cardAudioItem.setCardElevation(4f);
                holder.cardAudioItem.setStrokeWidth(isSelected ? 2 : 1);
                holder.cardAudioItem.setStrokeColor(isSelected ? activeAccent : Color.parseColor("#33FFFFFF"));
            } else {
                normalCardBg = isNightMode ? Color.parseColor("#121826") : Color.WHITE;
                selectedCardBg = isNightMode ? Color.parseColor("#134E4A") : Color.parseColor("#CCFBF1");
                holder.cardAudioItem.setCardElevation(2f);
                holder.cardAudioItem.setStrokeWidth(0);
            }

            if (holder.ivAudioMore != null) {
                holder.ivAudioMore.setColorFilter(getSecondaryTextColor(), PorterDuff.Mode.SRC_IN);
            }

            if (isSelectionMode) {
                holder.ivAudioMore.setVisibility(View.GONE);
                holder.ivAudioCheck.setVisibility(View.VISIBLE);
                holder.cardAudioItem.setCardBackgroundColor(isSelected ? selectedCardBg : normalCardBg);
                holder.ivAudioCheck.setImageResource(isSelected ? R.drawable.ic_check_circle : R.drawable.ic_uncheck_circle);
                holder.ivAudioCheck.setColorFilter(isSelected ? activeAccent : getSecondaryTextColor(), PorterDuff.Mode.SRC_IN);
            } else {
                holder.cardAudioItem.setCardBackgroundColor(normalCardBg);
                holder.ivAudioMore.setVisibility(View.VISIBLE);
                holder.ivAudioCheck.setVisibility(View.GONE);
            }

            holder.cardAudioItem.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSelectionMode) toggleSelection(entry);
                    else openStorageEntry(entry);
                }
            });

            holder.cardAudioItem.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    toggleSelection(entry);
                    return true;
                }
            });

            holder.ivAudioMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String lowerName = entry.displayName.toLowerCase(Locale.US);
                    boolean isStarred;
                    synchronized (starredPaths) {
                        isStarred = starredPaths.contains(entry.file.getAbsolutePath());
                    }
                    PopupMenu popup = new PopupMenu(InternalStorageActivity.this, v);
                    popup.getMenu().add("Open");
                    popup.getMenu().add("Move to");
                    popup.getMenu().add("Copy to");
                    popup.getMenu().add("Compress");
                    if (!entry.isDirectory && lowerName.endsWith(".zip")) {
                        popup.getMenu().add("Unzip");
                    }
                    popup.getMenu().add("Rename");
                    popup.getMenu().add(isStarred ? "Remove from Starred" : "Add to Starred");
                    if (!entry.isDirectory) {
                        popup.getMenu().add("Move to Safe folder");
                        popup.getMenu().add("Share");
                        popup.getMenu().add("Open with");
                        if (entry.docFile == null && isAudioName(lowerName)) {
                            popup.getMenu().add("Set as ringtone");
                        }
                    }
                    popup.getMenu().add("File info");
                    popup.getMenu().add("Delete permanently");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem menuItem) {
                            String ch = menuItem.getTitle().toString();
                            List<StorageEntry> single = new ArrayList<>();
                            single.add(entry);

                            if (ch.equals("Open")) openStorageEntry(entry);
                            else if (ch.equals("Move to")) showConfirmActionDialog(single, "MOVE");
                            else if (ch.equals("Copy to")) showConfirmActionDialog(single, "COPY");
                            else if (ch.equals("Compress")) showCompressNameDialog(single);
                            else if (ch.equals("Unzip")) showZipExtractAlertDialog(entry);
                            else if (ch.equals("Rename")) showRenameDialog(entry);
                            else if (ch.contains("Starred")) toggleStarSingle(entry.file);
                            else if (ch.equals("Move to Safe folder")) moveSelectedFilesToSafeFolder(single);
                            else if (ch.equals("Share")) shareSingleFile(entry);
                            else if (ch.equals("Open with")) openFileWithExternalApp(entry);
                            else if (ch.equals("Set as ringtone")) setAudioAsRingtone(entry.file);
                            else if (ch.equals("File info")) showInfoSheet(entry);
                            else if (ch.equals("Delete permanently")) showConfirmActionDialog(single, "DELETE");
                            return true;
                        }
                    });
                    popup.show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return displayedEntries.size();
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
            onBackPressed();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "পিছনে যাওয়া হয়েছে।", speakResult);
            return true;
        }
        if ("scroll".equals(cmd)) {
            if (recyclerStorage != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerStorage.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedEntries.clear();
            selectedEntries.addAll(displayedEntries);
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedEntries.size() + "টি আইটেম সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedEntries.size());
            String itemName = intent != null ? intent.getStringExtra("item_name") : null;
            selectedEntries.clear();
            if (!idxs.isEmpty()) {
                for (int pos : idxs) selectedEntries.add(displayedEntries.get(pos));
            } else if (itemName != null && !itemName.trim().isEmpty()) {
                String q = itemName.trim().toLowerCase(Locale.US);
                for (StorageEntry e : displayedEntries) {
                    if (e.displayName != null && e.displayName.toLowerCase(Locale.US).contains(q)) {
                        selectedEntries.add(e);
                    }
                }
            }
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedEntries.size() + "টি আইটেম সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedEntries.size());
            StorageEntry target = null;
            if (!idxs.isEmpty()) {
                target = displayedEntries.get(idxs.get(0));
            } else if (intent != null && intent.getStringExtra("item_name") != null) {
                String q = intent.getStringExtra("item_name").trim().toLowerCase(Locale.US);
                for (StorageEntry e : displayedEntries) {
                    if (e.displayName != null && e.displayName.toLowerCase(Locale.US).contains(q)) {
                        target = e;
                        break;
                    }
                }
            }
            if (target != null) {
                openStorageEntry(target);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), target.displayName + " ওপেন করা হয়েছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("rename_item".equals(cmd)) {
            StorageEntry target = null;
            if (!selectedEntries.isEmpty()) {
                target = selectedEntries.iterator().next();
            } else {
                java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedEntries.size());
                if (!idxs.isEmpty()) target = displayedEntries.get(idxs.get(0));
            }
            if (target == null) return false;
            String newName = intent != null ? intent.getStringExtra("new_name") : null;
            if (newName != null && !newName.trim().isEmpty() && target.file != null) {
                String finalName = buildSafeRenamedFileName(newName.trim(), target.displayName, target.isDirectory);
                File dest = new File(target.file.getParentFile(), finalName);
                if (target.file.renameTo(dest)) {
                    exitSelectionMode();
                    refreshCurrentDirectoryLightly();
                    NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম সম্পন্ন হয়েছে: " + finalName, speakResult);
                    return true;
                }
            }
            showRenameDialog(target);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedEntries.isEmpty()) {
                java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedEntries.size());
                for (int pos : idxs) selectedEntries.add(displayedEntries.get(pos));
            }
            if (selectedEntries.isEmpty()) return false;
            runCalculatingThenDelete(new ArrayList<StorageEntry>(selectedEntries));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেক্ট করা ফাইল ডিলিট করা হচ্ছে।", speakResult);
            return true;
        }
        if ("share_selected".equals(cmd)) {
            if (selectedEntries.isEmpty()) {
                java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedEntries.size());
                for (int pos : idxs) selectedEntries.add(displayedEntries.get(pos));
            }
            if (selectedEntries.isEmpty()) return false;
            shareSelectedDirect();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "শেয়ার অপশন খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            if (selectedEntries.isEmpty()) {
                java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedEntries.size());
                for (int pos : idxs) selectedEntries.add(displayedEntries.get(pos));
            }
            if (selectedEntries.isEmpty()) return false;
            for (StorageEntry e : selectedEntries) {
                if (e.file != null) toggleStarSingle(e.file);
            }
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Starred আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (selectedEntries.isEmpty()) return false;
            moveSelectedFilesToSafeFolder(new ArrayList<StorageEntry>(selectedEntries));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ফাইল Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Internal Storage: মোট ").append(displayedEntries.size()).append("টি আইটেম");
        if (!selectedEntries.isEmpty()) sb.append(", সিলেক্টেড ").append(selectedEntries.size()).append("টি");
        sb.append("। তালিকা: ");
        int lim = Math.min(12, displayedEntries.size());
        for (int i = 0; i < lim; i++) {
            StorageEntry e = displayedEntries.get(i);
            sb.append(i + 1).append(". ").append(e.displayName).append(e.isDirectory ? " [Folder]" : "").append("; ");
        }
        return sb.toString();
    }

}