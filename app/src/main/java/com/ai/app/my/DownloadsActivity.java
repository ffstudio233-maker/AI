package com.ai.app.my;

import android.animation.ObjectAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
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
import android.widget.RadioButton;
import android.widget.RadioGroup;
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
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class DownloadsActivity extends AppCompatActivity implements NexFileCommandBus.DirectUiController {

    private static final int COLOR_DANGER_ACCENT = Color.parseColor("#E11D48");

    private RelativeLayout rootDownloadsLayout;
    private FrameLayout dlBgEffectsLayer;
    private NexFileHomeActivity.Nature3DCanvasView nature3DView;
    private NexFileHomeActivity.Butterfly3DCanvasView butterfly3DView;
    private ImageView ivDlCustomBg;

    private LinearLayout layoutDlNormalBar, layoutDlSearchBar, layoutDlSelectionBar, layoutEmptyDownloads;
    private HorizontalScrollView dlTabScroll;
    private View dlDivider;
    private TextView tvDlHeaderTitle, tvEmptyDlTitle, tvEmptyDlSub, tvDlSelectedCount, tvDlSelectedSize, tvBottomBanner;
    private ImageView ivDlBack, ivDlSearch, ivDlNormalMore, ivCloseDlSearch, ivClearDlSearch, ivEmptyDlIcon;
    private ImageView ivCloseDlSelection, ivDlSelStar, ivDlSelShare, ivDlSelDelete, ivDlSelMore;
    private TextView tabDlAll, tabDlApk, tabDlDocs, tabDlZip, tabDlMedia;
    private EditText etDlSearch;
    private RecyclerView recyclerDownloads;
    private MaterialCardView cardBottomBanner;

    private String currentMode = NexFileHomeActivity.MODE_DEFAULT;
    private NexFileHomeActivity.ThemePalette currentPalette = NexFileHomeActivity.getPaletteForMode(NexFileHomeActivity.MODE_DEFAULT);

    private final List<DownloadItem> allDownloads = new ArrayList<>();
    private final List<DownloadItem> displayedDownloads = new ArrayList<>();
    private final Set<DownloadItem> selectedItems = new HashSet<>();
    private Set<String> starredPaths = new HashSet<>();

    private boolean isSelectionMode = false;
    private boolean isFirstResume = true;
    private volatile boolean isScanning = false;
    private String currentTab = "All";
    private String searchQuery = "";
    private int sortMode = 0;

    private DownloadsAdapter adapter;
    private final LruCache<String, Bitmap> thumbCache = new LruCache<>(100);
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbExecutor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Runnable hideBannerRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardBottomBanner != null) cardBottomBanner.setVisibility(View.GONE);
        }
    };

    static class WaveProgressView extends View {
        private int progressPercent = 0;
        private int activeColor = Color.parseColor("#0D9488");
        private int trackColor = Color.parseColor("#CBD5E1");
        private float phase = 0f;
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wavePath = new Path();
        private final Handler animHandler = new Handler(Looper.getMainLooper());
        private boolean isRunning = false;

        private final Runnable animRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isRunning) return;
                phase += 0.25f;
                invalidate();
                animHandler.postDelayed(this, 50);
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
            isRunning = true;
            animHandler.removeCallbacks(animRunnable);
            animHandler.postDelayed(animRunnable, 50);
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            isRunning = false;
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

        currentMode = readSavedMode();
        currentPalette = NexFileHomeActivity.getPaletteForMode(currentMode);

        setContentView(R.layout.downloads);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        loadStarredSet();
        initViews();
        setupBgEffectsLayer();
        attachBottomBanner();
        applyDownloadsTheme(currentMode);
        setupListeners();

        recyclerDownloads.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing() && !isDestroyed()) {
                    scanDownloadFolder();
                }
            }
        }, 60);
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);

        String savedMode = readSavedMode();
        if (!savedMode.equals(currentMode) || NexFileHomeActivity.MODE_AUTO.equals(savedMode)) {
            applyDownloadsTheme(savedMode);
        }

        Set<String> latestStarred = getStarredSetFromPrefs();
        boolean starredChanged = !latestStarred.equals(starredPaths);
        starredPaths = latestStarred;

        if (!isFirstResume && starredChanged && adapter != null) {
            adapter.notifyDataSetChanged();
        }
        isFirstResume = false;
    }

    private String readSavedMode() {
        SharedPreferences appPrefs = getSharedPreferences("AppSettings", Context.MODE_PRIVATE);
        SharedPreferences globalPrefs = getSharedPreferences(NexFileHomeActivity.STORAGE_THEME_PREFS, Context.MODE_PRIVATE);

        if (appPrefs.contains("ui_display_mode")) {
            return appPrefs.getString("ui_display_mode", NexFileHomeActivity.MODE_DEFAULT);
        }
        String globalTheme = globalPrefs.getString(NexFileHomeActivity.KEY_GLOBAL_THEME_MODE, "DEFAULT");
        if (globalTheme == null) return NexFileHomeActivity.MODE_DEFAULT;
        switch (globalTheme.toUpperCase(Locale.ROOT)) {
            case "DARK":
                return NexFileHomeActivity.MODE_DARK;
            case "3D":
                return NexFileHomeActivity.MODE_3D_NATURE;
            case "BUTTERFLY":
            case "BUTTERFLY_3D":
                return NexFileHomeActivity.MODE_BUTTERFLY_3D;
            case "CUSTOM":
                return NexFileHomeActivity.MODE_CUSTOM;
            default:
                return NexFileHomeActivity.MODE_DEFAULT;
        }
    }

    private void setupBgEffectsLayer() {
        if (dlBgEffectsLayer == null) return;
        dlBgEffectsLayer.removeAllViews();

        ivDlCustomBg = new ImageView(this);
        ivDlCustomBg.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        ivDlCustomBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivDlCustomBg.setAlpha(0.45f);
        ivDlCustomBg.setVisibility(View.GONE);
        dlBgEffectsLayer.addView(ivDlCustomBg);

        nature3DView = new NexFileHomeActivity.Nature3DCanvasView(this);
        nature3DView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        nature3DView.setVisibility(View.GONE);
        dlBgEffectsLayer.addView(nature3DView);

        butterfly3DView = new NexFileHomeActivity.Butterfly3DCanvasView(this);
        butterfly3DView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        butterfly3DView.setVisibility(View.GONE);
        dlBgEffectsLayer.addView(butterfly3DView);

        loadSavedCustomBg();
    }

    private void loadSavedCustomBg() {
        if (ivDlCustomBg == null) return;
        String globalPath = getSharedPreferences(NexFileHomeActivity.STORAGE_THEME_PREFS, Context.MODE_PRIVATE)
                .getString(NexFileHomeActivity.KEY_GLOBAL_CUSTOM_BG_PATH, "");
        if (globalPath != null && !globalPath.isEmpty()) {
            File f = new File(globalPath);
            if (f.exists()) {
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bmp != null) {
                    ivDlCustomBg.setImageBitmap(bmp);
                    return;
                }
            }
        }
        String uriStr = getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
                .getString("custom_bg_image_uri", null);
        if (uriStr != null && !uriStr.isEmpty()) {
            try {
                ivDlCustomBg.setImageURI(Uri.parse(uriStr));
            } catch (Exception ignored) {
            }
        }
    }

    private void applyDownloadsTheme(String mode) {
        currentMode = mode;
        currentPalette = NexFileHomeActivity.getPaletteForMode(mode);

        if (dlBgEffectsLayer != null) {
            boolean showAny = NexFileHomeActivity.MODE_3D_NATURE.equals(mode)
                    || NexFileHomeActivity.MODE_BUTTERFLY_3D.equals(mode)
                    || NexFileHomeActivity.MODE_CUSTOM.equals(mode);
            dlBgEffectsLayer.setVisibility(showAny ? View.VISIBLE : View.GONE);
        }
        if (nature3DView != null) {
            nature3DView.setVisibility(NexFileHomeActivity.MODE_3D_NATURE.equals(mode) ? View.VISIBLE : View.GONE);
        }
        if (butterfly3DView != null) {
            butterfly3DView.setVisibility(NexFileHomeActivity.MODE_BUTTERFLY_3D.equals(mode) ? View.VISIBLE : View.GONE);
        }
        if (ivDlCustomBg != null) {
            ivDlCustomBg.setVisibility(NexFileHomeActivity.MODE_CUSTOM.equals(mode) ? View.VISIBLE : View.GONE);
            if (NexFileHomeActivity.MODE_CUSTOM.equals(mode)) {
                loadSavedCustomBg();
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(currentPalette.screenBg);
            window.setNavigationBarColor(currentPalette.screenBg);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                int flags = window.getDecorView().getSystemUiVisibility();
                if (currentPalette.isLightSurface) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                } else {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    }
                }
                window.getDecorView().setSystemUiVisibility(flags);
            }
        }

        if (rootDownloadsLayout != null) rootDownloadsLayout.setBackgroundColor(currentPalette.screenBg);
        if (layoutDlSearchBar != null) layoutDlSearchBar.setBackgroundColor(currentPalette.screenBg);
        if (layoutDlSelectionBar != null) layoutDlSelectionBar.setBackgroundColor(currentPalette.screenBg);
        if (dlDivider != null) dlDivider.setBackgroundColor(currentPalette.strokePrimary);

        if (tvDlHeaderTitle != null) tvDlHeaderTitle.setTextColor(currentPalette.textPrimary);
        if (tvDlSelectedCount != null) tvDlSelectedCount.setTextColor(currentPalette.textPrimary);
        if (tvDlSelectedSize != null) tvDlSelectedSize.setTextColor(currentPalette.textSecondary);
        if (tvEmptyDlTitle != null) tvEmptyDlTitle.setTextColor(currentPalette.textPrimary);
        if (tvEmptyDlSub != null) tvEmptyDlSub.setTextColor(currentPalette.textSecondary);
        if (ivEmptyDlIcon != null) ivEmptyDlIcon.setColorFilter(currentPalette.textSecondary, PorterDuff.Mode.SRC_IN);

        if (ivDlBack != null) ivDlBack.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivDlSearch != null) ivDlSearch.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivDlNormalMore != null) ivDlNormalMore.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivCloseDlSearch != null) ivCloseDlSearch.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivClearDlSearch != null) ivClearDlSearch.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivCloseDlSelection != null) ivCloseDlSelection.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivDlSelStar != null) ivDlSelStar.setColorFilter(currentPalette.iconStarred, PorterDuff.Mode.SRC_IN);
        if (ivDlSelShare != null) ivDlSelShare.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
        if (ivDlSelDelete != null) ivDlSelDelete.setColorFilter(COLOR_DANGER_ACCENT, PorterDuff.Mode.SRC_IN);
        if (ivDlSelMore != null) ivDlSelMore.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);

        if (etDlSearch != null) {
            etDlSearch.setTextColor(currentPalette.textPrimary);
            etDlSearch.setHintTextColor(currentPalette.textSecondary);
        }

        updateTabColors();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void updateTabColors() {
        TextView[] tabs = {tabDlAll, tabDlApk, tabDlDocs, tabDlZip, tabDlMedia};
        String[] names = {"All", "APK", "Documents", "Archives", "Media"};
        for (int i = 0; i < tabs.length; i++) {
            TextView tv = tabs[i];
            if (tv != null) {
                boolean active = currentTab.equals(names[i]);
                tv.setTextColor(active ? currentPalette.accentPrimary : currentPalette.textSecondary);
                tv.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
            }
        }
    }

    private void tintMenuDeleteItem(PopupMenu popup) {
        Menu menu = popup.getMenu();
        for (int i = 0; i < menu.size(); i++) {
            MenuItem mi = menu.getItem(i);
            String label = mi.getTitle() != null ? mi.getTitle().toString() : "";
            if (label.equalsIgnoreCase("Delete")) {
                SpannableString span = new SpannableString(label);
                span.setSpan(new ForegroundColorSpan(COLOR_DANGER_ACCENT), 0, span.length(), 0);
                mi.setTitle(span);
            }
        }
    }

    private Set<String> getStarredSetFromPrefs() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        return new HashSet<>(prefs.getStringSet("starred_list", new HashSet<String>()));
    }

    private void loadStarredSet() {
        starredPaths = getStarredSetFromPrefs();
    }

    private void saveStarredSet() {
        SharedPreferences prefs = getSharedPreferences("StarredMedia", MODE_PRIVATE);
        prefs.edit().putStringSet("starred_list", starredPaths).apply();
    }

    private void initViews() {
        rootDownloadsLayout = findViewById(R.id.rootDownloadsLayout);
        dlBgEffectsLayer = findViewById(R.id.dlBgEffectsLayer);

        layoutDlNormalBar = findViewById(R.id.layoutDlNormalBar);
        layoutDlSearchBar = findViewById(R.id.layoutDlSearchBar);
        layoutDlSelectionBar = findViewById(R.id.layoutDlSelectionBar);
        layoutEmptyDownloads = findViewById(R.id.layoutEmptyDownloads);
        dlTabScroll = findViewById(R.id.dlTabScroll);
        dlDivider = findViewById(R.id.dlDivider);

        tvDlHeaderTitle = findViewById(R.id.tvDlHeaderTitle);
        tvEmptyDlTitle = findViewById(R.id.tvEmptyDlTitle);
        tvEmptyDlSub = findViewById(R.id.tvEmptyDlSub);
        ivEmptyDlIcon = findViewById(R.id.ivEmptyDlIcon);

        ivDlBack = findViewById(R.id.ivDlBack);
        ivDlSearch = findViewById(R.id.ivDlSearch);
        ivDlNormalMore = findViewById(R.id.ivDlNormalMore);
        ivCloseDlSearch = findViewById(R.id.ivCloseDlSearch);
        ivClearDlSearch = findViewById(R.id.ivClearDlSearch);
        ivCloseDlSelection = findViewById(R.id.ivCloseDlSelection);
        ivDlSelStar = findViewById(R.id.ivDlSelStar);
        ivDlSelShare = findViewById(R.id.ivDlSelShare);
        ivDlSelDelete = findViewById(R.id.ivDlSelDelete);
        ivDlSelMore = findViewById(R.id.ivDlSelMore);

        tvDlSelectedCount = findViewById(R.id.tvDlSelectedCount);
        tvDlSelectedSize = findViewById(R.id.tvDlSelectedSize);
        etDlSearch = findViewById(R.id.etDlSearch);

        tabDlAll = findViewById(R.id.tabDlAll);
        tabDlApk = findViewById(R.id.tabDlApk);
        tabDlDocs = findViewById(R.id.tabDlDocs);
        tabDlZip = findViewById(R.id.tabDlZip);
        tabDlMedia = findViewById(R.id.tabDlMedia);

        recyclerDownloads = findViewById(R.id.recyclerDownloads);
        recyclerDownloads.setHasFixedSize(true);
        recyclerDownloads.setItemViewCacheSize(16);
        recyclerDownloads.setLayoutManager(new LinearLayoutManager(this));
        adapter = new DownloadsAdapter();
        recyclerDownloads.setAdapter(adapter);
    }

    private void attachBottomBanner() {
        if (rootDownloadsLayout == null) return;

        cardBottomBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.setMargins(36, 0, 36, 44);
        cardBottomBanner.setLayoutParams(lp);
        cardBottomBanner.setRadius(24f);
        cardBottomBanner.setCardElevation(8f);
        cardBottomBanner.setCardBackgroundColor(currentPalette.pillBg);
        cardBottomBanner.setStrokeWidth(2);
        cardBottomBanner.setStrokeColor(currentPalette.strokePrimary);
        cardBottomBanner.setVisibility(View.GONE);

        tvBottomBanner = new TextView(this);
        tvBottomBanner.setTextColor(currentPalette.textPrimary);
        tvBottomBanner.setTextSize(13);
        tvBottomBanner.setTypeface(null, Typeface.BOLD);
        tvBottomBanner.setPadding(36, 22, 36, 22);
        cardBottomBanner.addView(tvBottomBanner);

        rootDownloadsLayout.addView(cardBottomBanner);
    }

    private void showBottomBanner(String text) {
        if (cardBottomBanner == null || tvBottomBanner == null) {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            return;
        }
        cardBottomBanner.setCardBackgroundColor(currentPalette.pillBg);
        cardBottomBanner.setStrokeColor(currentPalette.strokePrimary);
        tvBottomBanner.setTextColor(currentPalette.textPrimary);
        tvBottomBanner.setText(text);
        cardBottomBanner.setVisibility(View.VISIBLE);
        cardBottomBanner.removeCallbacks(hideBannerRunnable);
        cardBottomBanner.postDelayed(hideBannerRunnable, 2800);
    }

    private void triggerInputErrorShake(final EditText editText, final TextView labelView, final int defaultBorderColor) {
        if (editText == null) return;

        GradientDrawable errBg = new GradientDrawable();
        errBg.setColor(currentPalette.isLightSurface ? Color.parseColor("#FFF1F2") : Color.parseColor("#2B1118"));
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
                normalBg.setColor(currentPalette.cardBg);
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
        card.setCardBackgroundColor(currentPalette.pillBg);
        card.setRadius(52f);
        card.setCardElevation(14f);
        card.setStrokeWidth(2);
        card.setStrokeColor(currentPalette.strokePrimary);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 40);
        box.setMinimumWidth(840);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);
        box.addView(tvTitle);

        card.addView(box);
        dlg.setContentView(card);
        return box;
    }

    private void setupListeners() {
        if (ivDlBack != null) {
            ivDlBack.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { finish(); }
            });
        }

        if (ivDlSearch != null) {
            ivDlSearch.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    layoutDlNormalBar.setVisibility(View.GONE);
                    layoutDlSearchBar.setVisibility(View.VISIBLE);
                    etDlSearch.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(etDlSearch, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }

        if (ivCloseDlSearch != null) {
            ivCloseDlSearch.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeSearchBar(); }
            });
        }

        if (ivClearDlSearch != null) {
            ivClearDlSearch.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeSearchBar(); }
            });
        }

        if (etDlSearch != null) {
            etDlSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    searchQuery = s.toString().toLowerCase(Locale.US).trim();
                    applyFilterAndSort();
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        if (ivDlNormalMore != null) {
            ivDlNormalMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(DownloadsActivity.this, v);
                    popup.getMenu().add("Select all");
                    popup.getMenu().add("Sort by");
                    popup.getMenu().add("Refresh");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem item) {
                            String title = item.getTitle().toString();
                            if (title.equals("Select all")) {
                                selectedItems.clear();
                                selectedItems.addAll(displayedDownloads);
                                updateSelectionToolbar();
                            } else if (title.equals("Sort by")) {
                                showSortBottomSheet();
                            } else if (title.equals("Refresh")) {
                                scanDownloadFolder();
                            }
                            return true;
                        }
                    });
                    popup.show();
                }
            });
        }

        if (ivCloseDlSelection != null) {
            ivCloseDlSelection.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { exitSelectionMode(); }
            });
        }

        if (ivDlSelStar != null) {
            ivDlSelStar.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleStarSelected(); }
            });
        }

        if (ivDlSelShare != null) {
            ivDlSelShare.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { shareSelectedItems(); }
            });
        }

        if (ivDlSelDelete != null) {
            ivDlSelDelete.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { deleteSelectedItems(); }
            });
        }

        if (ivDlSelMore != null) {
            ivDlSelMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(DownloadsActivity.this, v);
                    final boolean allSel = !displayedDownloads.isEmpty() && selectedItems.size() == displayedDownloads.size();
                    popup.getMenu().add(allSel ? "Deselect all" : "Select all");
                    popup.getMenu().add("Create ZIP");
                    popup.getMenu().add("Move to Safe folder");
                    if (selectedItems.size() == 1) {
                        DownloadItem singleItem = selectedItems.iterator().next();
                        if (singleItem.fileName.toLowerCase(Locale.US).endsWith(".zip")) {
                            popup.getMenu().add("Unzip");
                        }
                        popup.getMenu().add("Rename");
                    }

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem item) {
                            String title = item.getTitle().toString();
                            if (title.equals("Select all")) {
                                selectedItems.clear();
                                selectedItems.addAll(displayedDownloads);
                                updateSelectionToolbar();
                            } else if (title.equals("Deselect all")) {
                                exitSelectionMode();
                            } else if (title.equals("Create ZIP")) {
                                showCreateZipWithOptionalPasswordDialog(new ArrayList<>(selectedItems));
                            } else if (title.equals("Unzip") && selectedItems.size() == 1) {
                                File zFile = selectedItems.iterator().next().file;
                                exitSelectionMode();
                                showUnzipDialog(zFile);
                            } else if (title.equals("Move to Safe folder")) {
                                moveFilesToSafeFolder(new ArrayList<>(selectedItems));
                            } else if (title.equals("Rename") && selectedItems.size() == 1) {
                                showRenameDialog(selectedItems.iterator().next());
                            }
                            return true;
                        }
                    });
                    popup.show();
                }
            });
        }

        setupTabClick(tabDlAll, "All");
        setupTabClick(tabDlApk, "APK");
        setupTabClick(tabDlDocs, "Documents");
        setupTabClick(tabDlZip, "Archives");
        setupTabClick(tabDlMedia, "Media");
    }

    private void setupTabClick(final TextView tab, final String tabName) {
        if (tab == null) return;
        tab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentTab = tabName;
                updateTabColors();
                applyFilterAndSort();
            }
        });
    }

    private void closeSearchBar() {
        searchQuery = "";
        etDlSearch.setText("");
        layoutDlSearchBar.setVisibility(View.GONE);
        layoutDlNormalBar.setVisibility(View.VISIBLE);
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etDlSearch.getWindowToken(), 0);
        applyFilterAndSort();
    }

    private void scanDownloadFolder() {
        if (isScanning || ioExecutor.isShutdown()) return;
        isScanning = true;

        ioExecutor.execute(new Runnable() {
            @Override
            public void run() {
                List<DownloadItem> scannedList = new ArrayList<>();
                Set<String> seenPaths = new HashSet<>();

                File downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                collectFilesRecursively(downloadDir, seenPaths, scannedList);

                try {
                    Uri filesUri = MediaStore.Files.getContentUri("external");
                    String[] proj = {MediaStore.Files.FileColumns.DATA};
                    String dlPathPrefix = downloadDir.getAbsolutePath();
                    String sel = MediaStore.Files.FileColumns.DATA + " LIKE ?";
                    String[] args = {dlPathPrefix + "%"};

                    try (Cursor c = getContentResolver().query(filesUri, proj, sel, args, null)) {
                        if (c != null) {
                            int dataCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA);
                            while (c.moveToNext()) {
                                String p = c.getString(dataCol);
                                if (p != null && !seenPaths.contains(p)) {
                                    File f = new File(p);
                                    if (f.exists() && f.isFile() && !f.isHidden()) {
                                        seenPaths.add(p);
                                        scannedList.add(new DownloadItem(f, detectCategory(f.getName())));
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {}

                final List<DownloadItem> finalScanned = scannedList;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        isScanning = false;
                        if (isFinishing() || isDestroyed()) return;
                        allDownloads.clear();
                        allDownloads.addAll(finalScanned);
                        applyFilterAndSort();
                    }
                });
            }
        });
    }

    private void collectFilesRecursively(File dir, Set<String> seenPaths, List<DownloadItem> outList) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File f : files) {
            if (f.isHidden()) continue;
            if (f.isDirectory()) {
                collectFilesRecursively(f, seenPaths, outList);
            } else if (f.isFile()) {
                String p = f.getAbsolutePath();
                if (!seenPaths.contains(p)) {
                    seenPaths.add(p);
                    outList.add(new DownloadItem(f, detectCategory(f.getName())));
                }
            }
        }
    }

    private String detectCategory(String fileName) {
        String lower = fileName.toLowerCase(Locale.US);
        if (lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".xapk")) {
            return "APK";
        } else if (lower.endsWith(".pdf") || lower.endsWith(".doc") || lower.endsWith(".docx") ||
                lower.endsWith(".txt") || lower.endsWith(".xls") || lower.endsWith(".xlsx") || lower.endsWith(".ppt") ||
                lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".php") ||
                lower.endsWith(".json") || lower.endsWith(".java") || lower.endsWith(".xml") ||
                lower.endsWith(".js") || lower.endsWith(".css")) {
            return "Documents";
        } else if (lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z") || lower.endsWith(".tar")) {
            return "Archives";
        } else if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") ||
                lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm") ||
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")) {
            return "Media";
        }
        return "Other";
    }

    private void applyFilterAndSort() {
        displayedDownloads.clear();
        for (DownloadItem item : allDownloads) {
            boolean matchesTab = currentTab.equals("All") || currentTab.equals(item.category);
            boolean matchesSearch = searchQuery.isEmpty() || item.fileName.toLowerCase(Locale.US).contains(searchQuery);
            if (matchesTab && matchesSearch) {
                displayedDownloads.add(item);
            }
        }

        Collections.sort(displayedDownloads, new Comparator<DownloadItem>() {
            @Override
            public int compare(DownloadItem o1, DownloadItem o2) {
                switch (sortMode) {
                    case 1: return Long.compare(o1.lastModified, o2.lastModified);
                    case 2: return Long.compare(o2.fileSize, o1.fileSize);
                    case 3: return Long.compare(o1.fileSize, o2.fileSize);
                    case 4: return o1.fileName.compareToIgnoreCase(o2.fileName);
                    default: return Long.compare(o2.lastModified, o1.lastModified);
                }
            }
        });

        layoutEmptyDownloads.setVisibility(displayedDownloads.isEmpty() ? View.VISIBLE : View.GONE);
        recyclerDownloads.setVisibility(displayedDownloads.isEmpty() ? View.GONE : View.VISIBLE);
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void showSortBottomSheet() {
        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 36, 48, 48);
        root.setBackgroundColor(currentPalette.pillBg);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Sort by");
        tvTitle.setTextSize(16);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textSecondary);
        tvTitle.setPadding(0, 0, 0, 24);
        root.addView(tvTitle);

        String[] options = {"Newest date first", "Oldest date first", "Largest first", "Smallest first", "Name A → Z"};
        RadioGroup radioGroup = new RadioGroup(this);

        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            RadioButton rb = new RadioButton(this);
            rb.setText(options[i]);
            rb.setTextSize(16);
            rb.setTextColor(sortMode == i ? currentPalette.accentPrimary : currentPalette.textPrimary);
            rb.setButtonTintList(ColorStateList.valueOf(currentPalette.accentPrimary));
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

    private boolean isAudioFileName(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") ||
                lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".flac");
    }

    private boolean isVideoFileName(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm");
    }

    private boolean isImageFileName(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif");
    }

    private boolean isCodeOrTextFileName(String name) {
        String lower = name.toLowerCase(Locale.US);
        return lower.endsWith(".java") || lower.endsWith(".xml") || lower.endsWith(".php") ||
                lower.endsWith(".json") || lower.endsWith(".txt") || lower.endsWith(".js") ||
                lower.endsWith(".css") || lower.endsWith(".py") || lower.endsWith(".c") || lower.endsWith(".cpp");
    }

    private void openDownloadedFile(DownloadItem item) {
        String lower = item.fileName.toLowerCase(Locale.US);

        if (isAudioFileName(lower)) {
            startService(new Intent(this, Music2Service.class));
            List<Music2Service.TrackItem> trackList = new ArrayList<>();
            int targetIdx = 0;
            for (DownloadItem dl : displayedDownloads) {
                if (isAudioFileName(dl.fileName)) {
                    if (dl.filePath.equals(item.filePath)) {
                        targetIdx = trackList.size();
                    }
                    String cleanTitle = dl.fileName.replaceFirst("[.][^.]+$", "");
                    trackList.add(new Music2Service.TrackItem(
                            cleanTitle, "Downloads", dl.filePath, Uri.fromFile(dl.file), 0, dl.fileSize
                    ));
                }
            }
            Music2Service.queueList.clear();
            Music2Service.queueList.addAll(trackList);
            Music2Service.currentIndex = targetIdx;
            Music2Service.sourceTitle = "DOWNLOADS";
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

        if (isVideoFileName(lower)) {
            List<VideoPlayerActivity.VideoItem> downloadVideosOnly = new ArrayList<>();
            int targetIdx = 0;
            for (DownloadItem dl : displayedDownloads) {
                if (isVideoFileName(dl.fileName)) {
                    if (dl.filePath.equals(item.filePath)) {
                        targetIdx = downloadVideosOnly.size();
                    }
                    downloadVideosOnly.add(new VideoPlayerActivity.VideoItem(
                            dl.fileName, dl.filePath, Uri.fromFile(dl.file)
                    ));
                }
            }
            VideoPlayerActivity.activePlaylist = downloadVideosOnly;
            VideoPlayerActivity.currentVideoIndex = targetIdx;
            VideoPlayerActivity.playlistSourceName = "Downloads";
            startActivity(new Intent(this, VideoPlayerActivity.class));
            return;
        }

        if (isImageFileName(lower)) {
            List<ImageViewerActivity.ImageItem> downloadImagesOnly = new ArrayList<>();
            int targetIdx = 0;
            for (DownloadItem dl : displayedDownloads) {
                if (isImageFileName(dl.fileName)) {
                    if (dl.filePath.equals(item.filePath)) {
                        targetIdx = downloadImagesOnly.size();
                    }
                    downloadImagesOnly.add(new ImageViewerActivity.ImageItem(
                            dl.fileName, dl.filePath, Uri.fromFile(dl.file),
                            dl.fileSize, dl.lastModified
                    ));
                }
            }
            ImageViewerActivity.activeImageList = downloadImagesOnly;
            ImageViewerActivity.currentImageIndex = targetIdx;
            ImageViewerActivity.imageSourceName = "Downloads";
            startActivity(new Intent(this, ImageViewerActivity.class));
            return;
        }

        if (lower.endsWith(".apk")) {
            installApkFile(item.file);
            return;
        }

        if (lower.endsWith(".zip")) {
            showUnzipDialog(item.file);
            return;
        }

        if (lower.endsWith(".pdf")) {
            Intent intent = new Intent(this, PdfViewerActivity.class);
            intent.putExtra(PdfViewerActivity.EXTRA_FILE_PATH, item.filePath);
            startActivity(intent);
            return;
        }

        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            Intent intent = new Intent(this, HtmlViewerActivity.class);
            intent.putExtra(HtmlViewerActivity.EXTRA_FILE_PATH, item.filePath);
            startActivity(intent);
            return;
        }

        if (isCodeOrTextFileName(lower)) {
            Intent intent = new Intent(this, CodeEditorActivity.class);
            intent.putExtra(CodeEditorActivity.EXTRA_FILE_PATH, item.filePath);
            startActivity(intent);
            return;
        }

        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", item.file);
            String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(item.file).toString());
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase(Locale.US));
            if (mime == null) mime = "*/*";

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(Intent.createChooser(intent, "Open with"));
        } catch (Exception e) {
            Toast.makeText(this, "No app found to open this file", Toast.LENGTH_SHORT).show();
        }
    }

    private void installApkFile(File apkFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(this, "Please allow 'Install unknown apps' permission", Toast.LENGTH_LONG).show();
                Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()));
                startActivity(permIntent);
                return;
            }
        }
        try {
            Uri apkUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", apkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open APK installer", Toast.LENGTH_SHORT).show();
        }
    }

    private void showUnzipDialog(final File zipFile) {
        String zipComment = "";
        StringBuilder entriesPreview = new StringBuilder();
        int entryCount = 0;

        try (ZipFile zf = new ZipFile(zipFile)) {
            if (zf.getComment() != null) {
                zipComment = zf.getComment();
            }
        } catch (Exception ignored) {}

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount <= 8) {
                    entriesPreview.append("• ").append(ze.getName()).append("\n");
                }
                zis.closeEntry();
            }
            if (entryCount > 8) {
                entriesPreview.append("...and ").append(entryCount - 8).append(" more file(s)");
            }
        } catch (Exception e) {
            entriesPreview.append("Unable to preview archive contents.");
        }

        final boolean isLockedZip = zipComment.startsWith("LOCKED_SHA256:");
        final String expectedHash = isLockedZip ? zipComment.substring("LOCKED_SHA256:".length()).trim() : "";

        final Dialog zipDialog = createModernDialog();
        LinearLayout root = createModernDialogBox(zipDialog, isLockedZip ? "Protected ZIP Archive" : "Extract ZIP Archive");

        TextView tvSub = new TextView(this);
        tvSub.setText(zipFile.getName() + " (" + formatSize(zipFile.length()) + ")");
        tvSub.setTextSize(13);
        tvSub.setTextColor(currentPalette.accentPrimary);
        tvSub.setPadding(0, 8, 0, 18);
        root.addView(tvSub);

        TextView tvEntries = new TextView(this);
        tvEntries.setText(entriesPreview.toString().trim());
        tvEntries.setTextSize(12);
        tvEntries.setTextColor(currentPalette.textPrimary);
        tvEntries.setPadding(24, 20, 24, 20);
        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setColor(currentPalette.cardBg);
        boxBg.setCornerRadius(24f);
        boxBg.setStroke(2, currentPalette.strokePrimary);
        tvEntries.setBackground(boxBg);
        root.addView(tvEntries);

        final TextView tvPwdLabel = new TextView(this);
        final EditText etUnlockPwd = new EditText(this);
        if (isLockedZip) {
            tvPwdLabel.setText("Password");
            tvPwdLabel.setTextSize(12);
            tvPwdLabel.setTypeface(null, Typeface.BOLD);
            tvPwdLabel.setTextColor(currentPalette.accentPrimary);
            tvPwdLabel.setPadding(12, 20, 0, 6);
            root.addView(tvPwdLabel);

            etUnlockPwd.setHint("Enter ZIP password to extract");
            etUnlockPwd.setSingleLine(true);
            etUnlockPwd.setTextColor(currentPalette.textPrimary);
            etUnlockPwd.setHintTextColor(currentPalette.textSecondary);
            etUnlockPwd.setPadding(28, 24, 28, 24);
            GradientDrawable inputBg = new GradientDrawable();
            inputBg.setColor(currentPalette.cardBg);
            inputBg.setCornerRadius(20f);
            inputBg.setStroke(3, currentPalette.accentPrimary);
            etUnlockPwd.setBackground(inputBg);
            root.addView(etUnlockPwd);
        }

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, 32, 0, 0);
        btnRow.setLayoutParams(rowLp);

        MaterialButton btnCancel = new MaterialButton(this);
        btnCancel.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnCancel.setText("Cancel");
        btnCancel.setBackgroundTintList(ColorStateList.valueOf(currentPalette.cardBg));
        btnCancel.setTextColor(currentPalette.textPrimary);
        btnCancel.setCornerRadius(36);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { zipDialog.dismiss(); }
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(24, 1));

        MaterialButton btnUnzip = new MaterialButton(this);
        btnUnzip.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnUnzip.setText("Unzip Here");
        btnUnzip.setBackgroundTintList(ColorStateList.valueOf(currentPalette.accentPrimary));
        btnUnzip.setTextColor(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg);
        btnUnzip.setCornerRadius(36);
        btnUnzip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isLockedZip) {
                    String entered = etUnlockPwd.getText().toString();
                    if (entered.isEmpty() || !sha256Hex(entered).equals(expectedHash)) {
                        triggerInputErrorShake(etUnlockPwd, tvPwdLabel, currentPalette.accentPrimary);
                        showBottomBanner(entered.isEmpty() ? "Enter password!" : "Incorrect ZIP password!");
                        return;
                    }
                }
                zipDialog.dismiss();
                extractZipFileWithProgress(zipFile);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnUnzip);
        root.addView(btnRow);

        zipDialog.show();
    }

    private void extractZipFileWithProgress(final File zipFile) {
        if (ioExecutor.isShutdown()) return;
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progDialog = createModernDialog();
        progDialog.setCancelable(false);
        LinearLayout box = createModernDialogBox(progDialog, "Extracting ZIP Archive...");

        final TextView tvPercentMain = new TextView(this);
        tvPercentMain.setText("Done: 0% • Remaining: 100%");
        tvPercentMain.setTextSize(14);
        tvPercentMain.setTypeface(null, Typeface.BOLD);
        tvPercentMain.setTextColor(currentPalette.accentPrimary);
        tvPercentMain.setPadding(0, 18, 0, 8);
        box.addView(tvPercentMain);

        final TextView tvMbDetail = new TextView(this);
        tvMbDetail.setText("0.00 MB / " + formatSize(zipFile.length()));
        tvMbDetail.setTextSize(12);
        tvMbDetail.setTextColor(currentPalette.textSecondary);
        tvMbDetail.setPadding(0, 0, 0, 12);
        box.addView(tvMbDetail);

        final WaveProgressView waveView = new WaveProgressView(this);
        waveView.setColors(currentPalette.accentPrimary, currentPalette.strokePrimary);
        box.addView(waveView);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(currentPalette.accentPrimary);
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

        ioExecutor.execute(new Runnable() {
            @Override
            public void run() {
                String folderName = zipFile.getName().replaceFirst("[.][^.]+$", "");
                final File destDir = new File(zipFile.getParent(), folderName);
                if (!destDir.exists()) destDir.mkdirs();

                int extractedCount = 0;
                long extractedBytes = 0;
                final long totalZipBytes = Math.max(1L, zipFile.length());

                try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
                    ZipEntry ze;
                    byte[] buffer = new byte[8192];
                    String canonicalDestPath = destDir.getCanonicalPath();

                    while (!cancelled.get() && (ze = zis.getNextEntry()) != null) {
                        File outFile = new File(destDir, ze.getName());
                        if (!outFile.getCanonicalPath().startsWith(canonicalDestPath)) {
                            continue;
                        }
                        if (ze.isDirectory()) {
                            outFile.mkdirs();
                        } else {
                            if (outFile.getParentFile() != null && !outFile.getParentFile().exists()) {
                                outFile.getParentFile().mkdirs();
                            }
                            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                int len;
                                while (!cancelled.get() && (len = zis.read(buffer)) > 0) {
                                    fos.write(buffer, 0, len);
                                    extractedBytes += len;
                                    final long curEx = extractedBytes;
                                    final int pctDone = Math.min(100, (int) ((curEx * 100L) / totalZipBytes));
                                    final int pctRem = Math.max(0, 100 - pctDone);
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            waveView.setProgressPercent(pctDone);
                                            tvPercentMain.setText("Done: " + pctDone + "% • Remaining: " + pctRem + "%");
                                            tvMbDetail.setText("Extracted: " + formatSize(curEx));
                                        }
                                    });
                                }
                            }
                            extractedCount++;
                        }
                        zis.closeEntry();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }

                final int finalCount = extractedCount;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (progDialog.isShowing()) progDialog.dismiss();
                        scanDownloadFolder();
                        if (cancelled.get()) {
                            showBottomBanner("Extraction cancelled");
                        } else {
                            showBottomBanner("Unzipped " + finalCount + " file(s) to " + destDir.getName() + "/");
                        }
                    }
                });
            }
        });
    }

    private void showCreateZipWithOptionalPasswordDialog(final List<DownloadItem> targets) {
        if (targets.isEmpty()) return;

        final Dialog zipDialog = createModernDialog();
        LinearLayout root = createModernDialogBox(zipDialog, "Create ZIP (" + targets.size() + " file(s))");

        TextView tvSub = new TextView(this);
        tvSub.setText("Password is optional. Leave empty for normal ZIP.");
        tvSub.setTextSize(12);
        tvSub.setTextColor(currentPalette.textSecondary);
        tvSub.setPadding(0, 6, 0, 16);
        root.addView(tvSub);

        final TextView tvZipLabel = new TextView(this);
        tvZipLabel.setText("ZIP file name");
        tvZipLabel.setTextSize(12);
        tvZipLabel.setTypeface(null, Typeface.BOLD);
        tvZipLabel.setTextColor(currentPalette.accentPrimary);
        tvZipLabel.setPadding(12, 0, 0, 6);
        root.addView(tvZipLabel);

        final EditText etZipName = new EditText(this);
        etZipName.setText("Archive_" + System.currentTimeMillis() + ".zip");
        etZipName.setSingleLine(true);
        etZipName.setTextColor(currentPalette.textPrimary);
        etZipName.setTextSize(14);
        etZipName.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(currentPalette.cardBg);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, currentPalette.accentPrimary);
        etZipName.setBackground(inputBg);
        root.addView(etZipName);

        TextView tvOptPwdLabel = new TextView(this);
        tvOptPwdLabel.setText("Optional password");
        tvOptPwdLabel.setTextSize(12);
        tvOptPwdLabel.setTextColor(currentPalette.textSecondary);
        tvOptPwdLabel.setPadding(12, 18, 0, 6);
        root.addView(tvOptPwdLabel);

        final EditText etPassword = new EditText(this);
        etPassword.setHint("Leave blank if none");
        etPassword.setSingleLine(true);
        etPassword.setTextColor(currentPalette.textPrimary);
        etPassword.setHintTextColor(currentPalette.textSecondary);
        etPassword.setTextSize(14);
        etPassword.setPadding(28, 24, 28, 24);
        GradientDrawable optBg = new GradientDrawable();
        optBg.setColor(currentPalette.cardBg);
        optBg.setCornerRadius(20f);
        optBg.setStroke(2, currentPalette.strokePrimary);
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
        btnCancel.setBackgroundTintList(ColorStateList.valueOf(currentPalette.cardBg));
        btnCancel.setTextColor(currentPalette.textPrimary);
        btnCancel.setCornerRadius(36);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { zipDialog.dismiss(); }
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(24, 1));

        MaterialButton btnCreate = new MaterialButton(this);
        btnCreate.setLayoutParams(new LinearLayout.LayoutParams(0, 108, 1f));
        btnCreate.setText("Create ZIP");
        btnCreate.setBackgroundTintList(ColorStateList.valueOf(currentPalette.accentPrimary));
        btnCreate.setTextColor(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg);
        btnCreate.setCornerRadius(36);
        btnCreate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String zName = etZipName.getText().toString().trim();
                if (zName.isEmpty()) {
                    triggerInputErrorShake(etZipName, tvZipLabel, currentPalette.accentPrimary);
                    return;
                }
                if (!zName.toLowerCase(Locale.US).endsWith(".zip")) zName += ".zip";
                String pwd = etPassword.getText().toString();
                zipDialog.dismiss();
                runModernZipProgress(targets, zName, pwd);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(spacer);
        btnRow.addView(btnCreate);
        root.addView(btnRow);

        zipDialog.show();
    }

    private void runModernZipProgress(final List<DownloadItem> targets, final String zipName, final String password) {
        if (ioExecutor.isShutdown()) return;
        long totalBytes = 0;
        for (DownloadItem item : targets) totalBytes += item.fileSize;
        final long finalTotalBytes = Math.max(1L, totalBytes);
        final boolean hasPassword = password != null && !password.isEmpty();

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progDialog = createModernDialog();
        progDialog.setCancelable(false);
        LinearLayout box = createModernDialogBox(progDialog, hasPassword ? "Creating Protected ZIP..." : "Creating ZIP Archive...");

        final TextView tvPercentMain = new TextView(this);
        tvPercentMain.setText("Done: 0% • Remaining: 100%");
        tvPercentMain.setTextSize(14);
        tvPercentMain.setTypeface(null, Typeface.BOLD);
        tvPercentMain.setTextColor(currentPalette.accentPrimary);
        tvPercentMain.setPadding(0, 18, 0, 8);
        box.addView(tvPercentMain);

        final TextView tvMbDetail = new TextView(this);
        tvMbDetail.setText("0.00 MB / " + formatSize(finalTotalBytes));
        tvMbDetail.setTextSize(12);
        tvMbDetail.setTextColor(currentPalette.textSecondary);
        tvMbDetail.setPadding(0, 0, 0, 12);
        box.addView(tvMbDetail);

        final WaveProgressView waveView = new WaveProgressView(this);
        waveView.setColors(currentPalette.accentPrimary, currentPalette.strokePrimary);
        box.addView(waveView);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(currentPalette.accentPrimary);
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

        ioExecutor.execute(new Runnable() {
            @Override
            public void run() {
                File dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dlDir.exists()) dlDir.mkdirs();
                final File outZip = new File(dlDir, zipName);

                long doneBytes = 0;
                try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outZip))) {
                    if (hasPassword) {
                        String keyHash = sha256Hex(password);
                        zos.setComment("LOCKED_SHA256:" + keyHash);
                    }

                    byte[] buffer = new byte[8192];
                    for (DownloadItem item : targets) {
                        if (cancelled.get()) break;
                        try (InputStream in = new FileInputStream(item.file)) {
                            zos.putNextEntry(new ZipEntry(item.fileName));
                            int len;
                            while (!cancelled.get() && (len = in.read(buffer)) > 0) {
                                zos.write(buffer, 0, len);
                                doneBytes += len;

                                final long curDone = doneBytes;
                                final int pctDone = Math.min(100, (int) ((curDone * 100L) / finalTotalBytes));
                                final int pctRem = Math.max(0, 100 - pctDone);

                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        waveView.setProgressPercent(pctDone);
                                        tvPercentMain.setText("Done: " + pctDone + "% • Remaining: " + pctRem + "%");
                                        tvMbDetail.setText(formatSize(curDone) + " / " + formatSize(finalTotalBytes));
                                    }
                                });
                            }
                            zos.closeEntry();
                        }
                    }
                    if (!cancelled.get()) {
                        MediaScannerConnection.scanFile(DownloadsActivity.this, new String[]{outZip.getAbsolutePath()}, null, null);
                    } else if (outZip.exists()) {
                        outZip.delete();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (progDialog.isShowing()) progDialog.dismiss();
                        exitSelectionMode();
                        scanDownloadFolder();
                        showBottomBanner(cancelled.get() ? "Cancelled" : ("ZIP created: " + zipName));
                    }
                });
            }
        });
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format(Locale.US, "%02x", b));
            }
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

    private void loadDownloadThumbnail(final DownloadItem item, final ImageView iv) {
        final String path = item.filePath;
        final String lower = item.fileName.toLowerCase(Locale.US);
        iv.setTag(path);

        Bitmap cached = thumbCache.get(path);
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

        if (item.category.equals("APK") || lower.endsWith(".apk")) {
            iv.setImageResource(R.drawable.ic_apps);
            iv.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
        } else if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav")) {
            iv.setImageResource(R.drawable.ic_audio);
            iv.setColorFilter(currentPalette.accentSecondary, PorterDuff.Mode.SRC_IN);
        } else if (isVideoFileName(lower)) {
            iv.setImageResource(R.drawable.ic_video);
            iv.setColorFilter(currentPalette.accentSecondary, PorterDuff.Mode.SRC_IN);
        } else if (isImageFileName(lower)) {
            iv.setImageResource(R.drawable.ic_image);
            iv.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
        } else {
            iv.setImageResource(R.drawable.ic_file_doc);
            iv.setColorFilter(currentPalette.accentSecondary, PorterDuff.Mode.SRC_IN);
        }

        if ((item.category.equals("Media") || lower.endsWith(".apk")) && !thumbExecutor.isShutdown()) {
            thumbExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    Bitmap bmp = null;
                    if (lower.endsWith(".apk")) {
                        bmp = extractApkIconBitmap(path);
                    } else if (isImageFileName(lower)) {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inSampleSize = 4;
                        bmp = BitmapFactory.decodeFile(path, opts);
                    } else if (isVideoFileName(lower)) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            try { bmp = ThumbnailUtils.createVideoThumbnail(item.file, new Size(200, 200), null); } catch (Exception ignored) {}
                        }
                        if (bmp == null) bmp = ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
                    } else {
                        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                        try {
                            mmr.setDataSource(path);
                            byte[] art = mmr.getEmbeddedPicture();
                            if (art != null) bmp = BitmapFactory.decodeByteArray(art, 0, art.length);
                        } catch (Exception ignored) {
                        } finally {
                            try { mmr.release(); } catch (Exception ignored) {}
                        }
                    }

                    if (bmp != null) {
                        thumbCache.put(path, bmp);
                        final Bitmap finalBmp = bmp;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isFinishing() && !isDestroyed() && path.equals(iv.getTag())) {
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

    private void moveFilesToSafeFolder(final List<DownloadItem> targets) {
        if (targets.isEmpty() || ioExecutor.isShutdown()) return;

        long totalBytes = 0;
        for (DownloadItem item : targets) totalBytes += item.fileSize;
        final long finalTotalBytes = Math.max(1L, totalBytes);

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progressDialog = createModernDialog();
        progressDialog.setCancelable(false);
        LinearLayout box = createModernDialogBox(progressDialog, "Moving to Safe folder...");

        final TextView tvDetails = new TextView(this);
        tvDetails.setText("Files: 0 / " + targets.size() + " • Size: " + formatSize(finalTotalBytes));
        tvDetails.setTextSize(13);
        tvDetails.setTextColor(currentPalette.textSecondary);
        tvDetails.setPadding(0, 16, 0, 12);
        box.addView(tvDetails);

        final WaveProgressView waveView = new WaveProgressView(this);
        waveView.setColors(currentPalette.accentPrimary, currentPalette.strokePrimary);
        box.addView(waveView);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(currentPalette.accentPrimary);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.gravity = Gravity.END;
        cLp.topMargin = 16;
        btnCancel.setLayoutParams(cLp);
        btnCancel.setPadding(24, 12, 12, 8);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelled.set(true);
                progressDialog.dismiss();
            }
        });
        box.addView(btnCancel);

        progressDialog.show();

        final File safeDir = new File(getFilesDir(), ".SafeVault");
        if (!safeDir.exists()) safeDir.mkdirs();

        ioExecutor.execute(new Runnable() {
            @Override
            public void run() {
                long movedBytes = 0;
                for (int i = 0; i < targets.size(); i++) {
                    if (cancelled.get()) break;
                    final DownloadItem item = targets.get(i);
                    final int count = i + 1;
                    try {
                        File destFile = new File(safeDir, System.currentTimeMillis() + "_" + item.fileName);
                        InputStream in = new FileInputStream(item.file);
                        OutputStream out = new FileOutputStream(destFile);

                        byte[] buf = new byte[8192];
                        int len;
                        while (!cancelled.get() && (len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                            movedBytes += len;
                            final int percent = Math.min(100, (int) ((movedBytes * 100L) / finalTotalBytes));
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    waveView.setProgressPercent(percent);
                                    tvDetails.setText("Files: " + count + " / " + targets.size() + " • " + percent + "%");
                                }
                            });
                        }
                        in.close();
                        out.close();

                        if (!cancelled.get()) {
                            String oldPath = item.filePath;
                            long fileSize = item.fileSize;
                            item.file.delete();
                            MediaScannerConnection.scanFile(DownloadsActivity.this, new String[]{oldPath}, null, null);

                            SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                            Set<String> vaultEntries = new HashSet<>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                            vaultEntries.add(destFile.getAbsolutePath() + "|" + item.fileName + "|" + item.category + "|0|" + fileSize);
                            vaultPrefs.edit().putStringSet("vault_items", vaultEntries).apply();
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (progressDialog.isShowing()) progressDialog.dismiss();
                        if (!cancelled.get()) {
                            allDownloads.removeAll(targets);
                        }
                        exitSelectionMode();
                        applyFilterAndSort();
                        showBottomBanner(cancelled.get() ? "Cancelled" : (targets.size() + " file(s) moved to Safe folder!"));
                    }
                });
            }
        });
    }

    private void showFileInfoSheet(DownloadItem item) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 36, 48, 48);
        root.setBackgroundColor(currentPalette.pillBg);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(item.fileName);
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);
        root.addView(tvTitle);

        String dateStr = DateFormat.format("EEE, MMM dd, yyyy • hh:mm a", new Date(item.lastModified)).toString();
        TextView tvInfo = new TextView(this);
        tvInfo.setText("\nSize: " + formatSize(item.fileSize) +
                "\nCategory: " + item.category +
                "\nModified: " + dateStr +
                "\n\nPath:\n" + item.filePath);
        tvInfo.setTextSize(14);
        tvInfo.setTextColor(currentPalette.textSecondary);
        root.addView(tvInfo);

        sheet.setContentView(root);
        sheet.show();
    }

    private void showRenameDialog(final DownloadItem item) {
        final Dialog dlg = createModernDialog();
        LinearLayout box = createModernDialogBox(dlg, "Rename file");

        final TextView tvFloatingLabel = new TextView(this);
        tvFloatingLabel.setText("Name");
        tvFloatingLabel.setTextSize(12);
        tvFloatingLabel.setTypeface(null, Typeface.BOLD);
        tvFloatingLabel.setTextColor(currentPalette.accentSecondary);
        tvFloatingLabel.setPadding(12, 20, 0, 6);
        box.addView(tvFloatingLabel);

        final EditText et = new EditText(this);
        et.setText(item.fileName);
        et.setSelection(0, et.getText().length());
        et.setSingleLine(true);
        et.setTextColor(currentPalette.textPrimary);
        et.setTextSize(15);
        et.setPadding(28, 24, 28, 24);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(currentPalette.cardBg);
        inputBg.setCornerRadius(20f);
        inputBg.setStroke(3, currentPalette.accentSecondary);
        et.setBackground(inputBg);
        box.addView(et);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = 28;
        btnRow.setLayoutParams(rLp);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(currentPalette.accentSecondary);
        btnCancel.setPadding(28, 20, 40, 20);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        MaterialButton btnOk = new MaterialButton(this);
        btnOk.setText("OK");
        btnOk.setBackgroundTintList(ColorStateList.valueOf(currentPalette.accentSecondary));
        btnOk.setTextColor(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg);
        btnOk.setCornerRadius(36);
        btnOk.setPadding(44, 0, 44, 0);
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String newName = et.getText().toString().trim();
                if (newName.isEmpty()) {
                    triggerInputErrorShake(et, tvFloatingLabel, currentPalette.accentSecondary);
                    return;
                }
                String oldPath = item.filePath;
                File newFile = new File(item.file.getParent(), newName);
                if (item.file.renameTo(newFile)) {
                    item.updateFile(newFile, detectCategory(newName));
                    MediaScannerConnection.scanFile(DownloadsActivity.this, new String[]{oldPath, newFile.getAbsolutePath()}, null, null);
                    dlg.dismiss();
                    exitSelectionMode();
                    applyFilterAndSort();
                    showBottomBanner("Renamed successfully.");
                } else {
                    triggerInputErrorShake(et, tvFloatingLabel, currentPalette.accentSecondary);
                }
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnOk);
        box.addView(btnRow);

        dlg.show();
    }

    private void deleteSelectedItems() {
        if (selectedItems.isEmpty()) return;

        final Dialog dlg = createModernDialog();
        LinearLayout box = createModernDialogBox(dlg, "Delete " + selectedItems.size() + " file(s)?");

        TextView tvMsg = new TextView(this);
        tvMsg.setText("Are you sure you want to permanently delete the selected downloaded files?");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(currentPalette.textSecondary);
        tvMsg.setPadding(0, 14, 0, 28);
        box.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(currentPalette.accentPrimary);
        btnCancel.setPadding(28, 18, 40, 18);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });

        TextView btnDel = new TextView(this);
        btnDel.setText("Delete");
        btnDel.setTextSize(14);
        btnDel.setTypeface(null, Typeface.BOLD);
        btnDel.setTextColor(COLOR_DANGER_ACCENT);
        btnDel.setPadding(28, 18, 16, 18);
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                List<String> deletedPaths = new ArrayList<>();
                for (DownloadItem item : selectedItems) {
                    String p = item.filePath;
                    if (item.file.delete()) {
                        deletedPaths.add(p);
                    }
                }
                if (!deletedPaths.isEmpty()) {
                    MediaScannerConnection.scanFile(DownloadsActivity.this, deletedPaths.toArray(new String[0]), null, null);
                }
                allDownloads.removeAll(selectedItems);
                exitSelectionMode();
                applyFilterAndSort();
                showBottomBanner("Deleted successfully.");
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnDel);
        box.addView(btnRow);

        dlg.show();
    }

    private void toggleSelection(DownloadItem item) {
        if (selectedItems.contains(item)) selectedItems.remove(item);
        else selectedItems.add(item);
        updateSelectionToolbar();
    }

    private void updateSelectionToolbar() {
        if (selectedItems.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            layoutDlNormalBar.setVisibility(View.GONE);
            layoutDlSearchBar.setVisibility(View.GONE);
            layoutDlSelectionBar.setVisibility(View.VISIBLE);
            tvDlSelectedCount.setText(selectedItems.size() + " selected");

            long total = 0;
            for (DownloadItem item : selectedItems) total += item.fileSize;
            tvDlSelectedSize.setText(formatSize(total));
            if (adapter != null) adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedItems.clear();
        layoutDlSelectionBar.setVisibility(View.GONE);
        layoutDlNormalBar.setVisibility(View.VISIBLE);
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void toggleStarSelected() {
        int added = 0;
        for (DownloadItem item : selectedItems) {
            String p = item.filePath;
            if (starredPaths.contains(p)) starredPaths.remove(p);
            else {
                starredPaths.add(p);
                added++;
            }
        }
        saveStarredSet();
        showBottomBanner(added > 0 ? "Added to Starred ★" : "Removed from Starred");
        exitSelectionMode();
    }

    private void shareSelectedItems() {
        if (selectedItems.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<>();
        for (DownloadItem item : selectedItems) {
            uris.add(FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", item.file));
        }
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType("*/*");
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Share Files"));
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
        } else if (layoutDlSearchBar.getVisibility() == View.VISIBLE) {
            closeSearchBar();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (nature3DView != null) nature3DView.stopLoop();
        if (butterfly3DView != null) butterfly3DView.stopLoop();
        mainHandler.removeCallbacksAndMessages(null);
        thumbCache.evictAll();
        ioExecutor.shutdownNow();
        thumbExecutor.shutdownNow();
    }

    static class DownloadItem {
        File file;
        String filePath;
        String fileName;
        long fileSize;
        long lastModified;
        String formattedDate;
        String category;

        DownloadItem(File file, String category) {
            updateFile(file, category);
        }

        void updateFile(File file, String category) {
            this.file = file;
            this.filePath = file.getAbsolutePath();
            this.fileName = file.getName();
            this.fileSize = file.length();
            this.lastModified = file.lastModified();
            this.formattedDate = DateFormat.format("MMM dd, yyyy", new Date(this.lastModified)).toString();
            this.category = category;
        }
    }

    class DownloadsAdapter extends RecyclerView.Adapter<DownloadsAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            final DownloadItem item = displayedDownloads.get(position);
            holder.tvAudioTitle.setText(item.fileName);
            holder.tvAudioMeta.setText(item.category + " • " + formatSize(item.fileSize) + " • " + item.formattedDate);
            holder.tvAudioMeta.setTextColor(currentPalette.textSecondary);

            loadDownloadThumbnail(item, holder.ivAudioItemThumb);

            if (holder.ivAudioStarBadge != null) {
                holder.ivAudioStarBadge.setVisibility(starredPaths.contains(item.filePath) ? View.VISIBLE : View.GONE);
                holder.ivAudioStarBadge.setColorFilter(currentPalette.iconStarred, PorterDuff.Mode.SRC_IN);
            }
            if (holder.ivAudioMore != null) {
                holder.ivAudioMore.setColorFilter(currentPalette.textSecondary, PorterDuff.Mode.SRC_IN);
            }
            if (holder.ivAudioCheck != null) {
                holder.ivAudioCheck.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
            }

            boolean isSelected = selectedItems.contains(item);
            holder.cardAudioItem.setStrokeWidth(currentPalette.isLightSurface ? 0 : 2);
            holder.cardAudioItem.setStrokeColor(isSelected ? currentPalette.accentPrimary : currentPalette.strokePrimary);

            if (isSelectionMode) {
                holder.ivAudioMore.setVisibility(View.GONE);
                holder.ivAudioCheck.setVisibility(View.VISIBLE);
                if (isSelected) {
                    holder.cardAudioItem.setCardBackgroundColor(currentPalette.pillBg);
                    holder.ivAudioCheck.setImageResource(R.drawable.ic_check_circle);
                    holder.tvAudioTitle.setTextColor(currentPalette.accentPrimary);
                } else {
                    holder.cardAudioItem.setCardBackgroundColor(currentPalette.cardBg);
                    holder.ivAudioCheck.setImageResource(R.drawable.ic_uncheck_circle);
                    holder.tvAudioTitle.setTextColor(currentPalette.textPrimary);
                }
            } else {
                holder.cardAudioItem.setCardBackgroundColor(currentPalette.cardBg);
                holder.tvAudioTitle.setTextColor(currentPalette.textPrimary);
                holder.ivAudioMore.setVisibility(View.VISIBLE);
                holder.ivAudioCheck.setVisibility(View.GONE);
            }

            holder.cardAudioItem.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSelectionMode) toggleSelection(item);
                    else openDownloadedFile(item);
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
                    final String lower = item.fileName.toLowerCase(Locale.US);
                    PopupMenu popup = new PopupMenu(DownloadsActivity.this, v);

                    if (lower.endsWith(".apk")) popup.getMenu().add("Install APK");
                    else if (lower.endsWith(".zip")) popup.getMenu().add("Unzip");
                    else if (lower.endsWith(".pdf")) popup.getMenu().add("Read PDF");
                    else if (lower.endsWith(".html") || lower.endsWith(".htm")) {
                        popup.getMenu().add("Preview HTML");
                        popup.getMenu().add("Edit Code");
                    } else if (isCodeOrTextFileName(lower)) {
                        popup.getMenu().add("View / Edit Code");
                    } else if (isVideoFileName(lower)) {
                        popup.getMenu().add("Play Video");
                    } else if (isAudioFileName(lower)) {
                        popup.getMenu().add("Play Audio");
                    } else {
                        popup.getMenu().add("Open");
                    }

                    popup.getMenu().add("Create ZIP");
                    popup.getMenu().add(starredPaths.contains(item.filePath) ? "Remove from Starred" : "Add to Starred");
                    popup.getMenu().add("Move to Safe folder");
                    popup.getMenu().add("File info");
                    popup.getMenu().add("Share");
                    popup.getMenu().add("Rename");
                    popup.getMenu().add("Delete");

                    tintMenuDeleteItem(popup);

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem menuItem) {
                            String choice = menuItem.getTitle().toString();
                            if (choice.equals("Edit Code")) {
                                Intent intent = new Intent(DownloadsActivity.this, CodeEditorActivity.class);
                                intent.putExtra(CodeEditorActivity.EXTRA_FILE_PATH, item.filePath);
                                startActivity(intent);
                            } else if (choice.equals("Create ZIP")) {
                                List<DownloadItem> single = new ArrayList<>();
                                single.add(item);
                                showCreateZipWithOptionalPasswordDialog(single);
                            } else if (choice.equals("Install APK") || choice.equals("Unzip") || choice.equals("Read PDF")
                                    || choice.equals("Preview HTML") || choice.equals("View / Edit Code")
                                    || choice.equals("Play Video") || choice.equals("Play Audio") || choice.equals("Open")) {
                                openDownloadedFile(item);
                            } else if (choice.contains("Starred")) {
                                selectedItems.clear();
                                selectedItems.add(item);
                                toggleStarSelected();
                            } else if (choice.equals("Move to Safe folder")) {
                                List<DownloadItem> single = new ArrayList<>();
                                single.add(item);
                                moveFilesToSafeFolder(single);
                            } else if (choice.equals("File info")) {
                                showFileInfoSheet(item);
                            } else if (choice.equals("Share")) {
                                selectedItems.clear();
                                selectedItems.add(item);
                                shareSelectedItems();
                                selectedItems.clear();
                            } else if (choice.equals("Rename")) {
                                showRenameDialog(item);
                            } else if (choice.equals("Delete")) {
                                selectedItems.clear();
                                selectedItems.add(item);
                                deleteSelectedItems();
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
            return displayedDownloads.size();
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
            if (recyclerDownloads != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerDownloads.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedItems.clear();
            selectedItems.addAll(displayedDownloads);
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedItems.size() + "টি ফাইল সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedDownloads.size());
            String itemName = intent != null ? intent.getStringExtra("item_name") : null;
            selectedItems.clear();
            if (!idxs.isEmpty()) {
                for (int pos : idxs) selectedItems.add(displayedDownloads.get(pos));
            } else if (itemName != null && !itemName.trim().isEmpty()) {
                String q = itemName.trim().toLowerCase(Locale.US);
                for (DownloadItem d : displayedDownloads) {
                    if (d.fileName != null && d.fileName.toLowerCase(Locale.US).contains(q)) {
                        selectedItems.add(d);
                    }
                }
            }
            updateSelectionToolbar();
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedItems.size() + "টি ফাইল সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedDownloads.size());
            DownloadItem target = null;
            if (!idxs.isEmpty()) {
                target = displayedDownloads.get(idxs.get(0));
            } else if (intent != null && intent.getStringExtra("item_name") != null) {
                String q = intent.getStringExtra("item_name").trim().toLowerCase(Locale.US);
                for (DownloadItem d : displayedDownloads) {
                    if (d.fileName != null && d.fileName.toLowerCase(Locale.US).contains(q)) {
                        target = d;
                        break;
                    }
                }
            }
            if (target != null) {
                openDownloadedFile(target);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), target.fileName + " ওপেন করা হয়েছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("rename_item".equals(cmd)) {
            DownloadItem target = !selectedItems.isEmpty() ? selectedItems.iterator().next() : null;
            if (target == null) {
                java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedDownloads.size());
                if (!idxs.isEmpty()) target = displayedDownloads.get(idxs.get(0));
            }
            if (target == null) return false;
            String newName = intent != null ? intent.getStringExtra("new_name") : null;
            if (newName != null && !newName.trim().isEmpty() && target.file != null) {
                File dest = new File(target.file.getParentFile(), newName.trim());
                if (target.file.renameTo(dest)) {
                    target.updateFile(dest, target.category);
                    exitSelectionMode();
                    if (adapter != null) adapter.notifyDataSetChanged();
                    NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম সম্পন্ন হয়েছে: " + dest.getName(), speakResult);
                    return true;
                }
            }
            showRenameDialog(target);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            deleteSelectedItems();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেক্ট করা ফাইল ডিলিট করা হচ্ছে।", speakResult);
            return true;
        }
        if ("share_selected".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            shareSelectedItems();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "শেয়ার অপশন খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("star_selected".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            toggleStarSelected();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Starred আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (selectedItems.isEmpty()) return false;
            moveFilesToSafeFolder(new ArrayList<DownloadItem>(selectedItems));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ফাইল Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Downloads: মোট ").append(displayedDownloads.size()).append("টি ফাইল");
        if (!selectedItems.isEmpty()) sb.append(", সিলেক্টেড ").append(selectedItems.size()).append("টি");
        sb.append("। তালিকা: ");
        int lim = Math.min(12, displayedDownloads.size());
        for (int i = 0; i < lim; i++) {
            sb.append(i + 1).append(". ").append(displayedDownloads.get(i).fileName).append("; ");
        }
        return sb.toString();
    }

}