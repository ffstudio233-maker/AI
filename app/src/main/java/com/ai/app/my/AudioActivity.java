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
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.SpannableString;
import android.text.TextWatcher;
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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class AudioActivity extends AppCompatActivity implements Music2Service.OnMusic2StateListener, NexFileCommandBus.DirectUiController {

    private static final int COLOR_DANGER_ACCENT = Color.parseColor("#E11D48");

    public static AudioActivity instance;
    public static AudioActivity activeInstance;
    private static final int REQ_DELETE_PERMISSION = 201;
    private static final int REQ_RENAME_PERMISSION = 202;

    private RelativeLayout rootAudioLayout;
    private FrameLayout audioBgEffectsLayer;
    private NexFileHomeActivity.Nature3DCanvasView nature3DView;
    private NexFileHomeActivity.Butterfly3DCanvasView butterfly3DView;
    private ImageView ivAudioCustomBg;

    private LinearLayout layoutAudioNormalBar, layoutAudioSelectionBar;
    private TextView tvAudioHeaderTitle, tvTotalSongsCount, tvAudioSelectedCount, tvBottomBanner;
    private ImageView ivAudioBack, ivCloseAudioSelection, ivAudioSelStar, ivAudioSelShare, ivAudioSelDelete, ivAudioSelMore, ivAudioSearchIcon;
    private MaterialCardView cardAudioSearch;
    private EditText etSearchAudio;
    private RecyclerView recyclerAudio;
    private MaterialCardView cardBottomBanner;

    // Mini Player Views
    private MaterialCardView miniPlayerCard, miniThumbCard, cardMiniPlayPause;
    private ImageView ivMiniThumb, ivMiniPrev, ivMiniPlayPause, ivMiniNext;
    private TextView tvMiniTitle, tvMiniArtist;

    private String currentMode = NexFileHomeActivity.MODE_DEFAULT;
    private NexFileHomeActivity.ThemePalette currentPalette = NexFileHomeActivity.getPaletteForMode(NexFileHomeActivity.MODE_DEFAULT);

    private List<AudioModel> allAudioList = new ArrayList<AudioModel>();
    private List<AudioModel> displayedAudioList = new ArrayList<AudioModel>();
    private Set<AudioModel> selectedAudios = new HashSet<AudioModel>();
    private Set<String> starredPaths = new HashSet<String>();
    private boolean isSelectionMode = false;
    private AudioAdapter adapter;

    private LruCache<Long, Bitmap> artCache = new LruCache<Long, Bitmap>(80);
    private ExecutorService artExecutor = Executors.newFixedThreadPool(4);
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private AudioModel pendingRenameAudio;
    private String pendingNewFileName;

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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;
        activeInstance = this;

        currentMode = readSavedMode();
        currentPalette = NexFileHomeActivity.getPaletteForMode(currentMode);

        setContentView(R.layout.audio);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        startService(new Intent(this, Music2Service.class));
        Music2Service.stateListener = this;

        loadStarredSet();
        initViews();
        setupBgEffectsLayer();
        attachBottomBanner();
        applyAudioTheme(currentMode);
        setupListeners();
        loadAllAudioFiles();
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        instance = this;
        activeInstance = this;
        Music2Service.stateListener = this;
        loadStarredSet();

        String savedMode = readSavedMode();
        if (!savedMode.equals(currentMode) || NexFileHomeActivity.MODE_AUTO.equals(savedMode)) {
            applyAudioTheme(savedMode);
        }

        syncMiniPlayerWithService();
        if (adapter != null) adapter.notifyDataSetChanged();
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
        if (audioBgEffectsLayer == null) return;
        audioBgEffectsLayer.removeAllViews();

        ivAudioCustomBg = new ImageView(this);
        ivAudioCustomBg.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        ivAudioCustomBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivAudioCustomBg.setAlpha(0.45f);
        ivAudioCustomBg.setVisibility(View.GONE);
        audioBgEffectsLayer.addView(ivAudioCustomBg);

        nature3DView = new NexFileHomeActivity.Nature3DCanvasView(this);
        nature3DView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        nature3DView.setVisibility(View.GONE);
        audioBgEffectsLayer.addView(nature3DView);

        butterfly3DView = new NexFileHomeActivity.Butterfly3DCanvasView(this);
        butterfly3DView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        butterfly3DView.setVisibility(View.GONE);
        audioBgEffectsLayer.addView(butterfly3DView);

        loadSavedCustomBg();
    }

    private void loadSavedCustomBg() {
        if (ivAudioCustomBg == null) return;
        String globalPath = getSharedPreferences(NexFileHomeActivity.STORAGE_THEME_PREFS, Context.MODE_PRIVATE)
                .getString(NexFileHomeActivity.KEY_GLOBAL_CUSTOM_BG_PATH, "");
        if (globalPath != null && !globalPath.isEmpty()) {
            File f = new File(globalPath);
            if (f.exists()) {
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bmp != null) {
                    ivAudioCustomBg.setImageBitmap(bmp);
                    return;
                }
            }
        }
        String uriStr = getSharedPreferences("AppSettings", Context.MODE_PRIVATE)
                .getString("custom_bg_image_uri", null);
        if (uriStr != null && !uriStr.isEmpty()) {
            try {
                ivAudioCustomBg.setImageURI(Uri.parse(uriStr));
            } catch (Exception ignored) {
            }
        }
    }

    private void applyAudioTheme(String mode) {
        currentMode = mode;
        currentPalette = NexFileHomeActivity.getPaletteForMode(mode);

        if (audioBgEffectsLayer != null) {
            boolean showAny = NexFileHomeActivity.MODE_3D_NATURE.equals(mode)
                    || NexFileHomeActivity.MODE_BUTTERFLY_3D.equals(mode)
                    || NexFileHomeActivity.MODE_CUSTOM.equals(mode);
            audioBgEffectsLayer.setVisibility(showAny ? View.VISIBLE : View.GONE);
        }
        if (nature3DView != null) {
            nature3DView.setVisibility(NexFileHomeActivity.MODE_3D_NATURE.equals(mode) ? View.VISIBLE : View.GONE);
        }
        if (butterfly3DView != null) {
            butterfly3DView.setVisibility(NexFileHomeActivity.MODE_BUTTERFLY_3D.equals(mode) ? View.VISIBLE : View.GONE);
        }
        if (ivAudioCustomBg != null) {
            ivAudioCustomBg.setVisibility(NexFileHomeActivity.MODE_CUSTOM.equals(mode) ? View.VISIBLE : View.GONE);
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

        if (rootAudioLayout != null) rootAudioLayout.setBackgroundColor(currentPalette.screenBg);
        if (layoutAudioSelectionBar != null) layoutAudioSelectionBar.setBackgroundColor(currentPalette.screenBg);

        if (tvAudioHeaderTitle != null) tvAudioHeaderTitle.setTextColor(currentPalette.textPrimary);
        if (tvTotalSongsCount != null) tvTotalSongsCount.setTextColor(currentPalette.textSecondary);
        if (tvAudioSelectedCount != null) tvAudioSelectedCount.setTextColor(currentPalette.textPrimary);

        if (ivAudioBack != null) ivAudioBack.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivCloseAudioSelection != null) ivCloseAudioSelection.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivAudioSelStar != null) ivAudioSelStar.setColorFilter(currentPalette.iconStarred, PorterDuff.Mode.SRC_IN);
        if (ivAudioSelShare != null) ivAudioSelShare.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
        if (ivAudioSelDelete != null) ivAudioSelDelete.setColorFilter(COLOR_DANGER_ACCENT, PorterDuff.Mode.SRC_IN);
        if (ivAudioSelMore != null) ivAudioSelMore.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivAudioSearchIcon != null) ivAudioSearchIcon.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);

        if (cardAudioSearch != null) {
            cardAudioSearch.setCardBackgroundColor(currentPalette.cardBg);
            cardAudioSearch.setStrokeWidth(currentPalette.isLightSurface ? 0 : 2);
            cardAudioSearch.setStrokeColor(currentPalette.strokePrimary);
        }
        if (etSearchAudio != null) {
            etSearchAudio.setTextColor(currentPalette.textPrimary);
            etSearchAudio.setHintTextColor(currentPalette.textSecondary);
        }

        if (miniPlayerCard != null) {
            miniPlayerCard.setCardBackgroundColor(currentPalette.pillBg);
            miniPlayerCard.setStrokeWidth(currentPalette.isLightSurface ? 0 : 2);
            miniPlayerCard.setStrokeColor(currentPalette.strokePrimary);
        }
        if (miniThumbCard != null) {
            miniThumbCard.setCardBackgroundColor(currentPalette.accentPrimary);
        }
        if (cardMiniPlayPause != null) {
            cardMiniPlayPause.setCardBackgroundColor(currentPalette.accentPrimary);
        }
        if (ivMiniPlayPause != null) {
            ivMiniPlayPause.setColorFilter(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg, PorterDuff.Mode.SRC_IN);
        }
        if (ivMiniPrev != null) ivMiniPrev.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (ivMiniNext != null) ivMiniNext.setColorFilter(currentPalette.textPrimary, PorterDuff.Mode.SRC_IN);
        if (tvMiniTitle != null) tvMiniTitle.setTextColor(currentPalette.textPrimary);
        if (tvMiniArtist != null) tvMiniArtist.setTextColor(currentPalette.textSecondary);

        if (adapter != null) adapter.notifyDataSetChanged();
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

    private void syncMiniPlayerWithService() {
        if (miniPlayerCard == null) return;
        if (Music2Service.mediaPlayer != null && Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
            Music2Service.TrackItem current = Music2Service.queueList.get(Music2Service.currentIndex);
            miniPlayerCard.setVisibility(View.VISIBLE);
            if (tvMiniTitle != null) tvMiniTitle.setText(current.title);
            if (tvMiniArtist != null) tvMiniArtist.setText(current.artist);
            if (ivMiniPlayPause != null) {
                ivMiniPlayPause.setImageResource(Music2Service.mediaPlayer.isPlaying() ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
            }
            if (ivMiniThumb != null) {
                loadTrackArtToMini(current, ivMiniThumb);
            }
        }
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
        rootAudioLayout = findViewById(R.id.rootAudioLayout);
        audioBgEffectsLayer = findViewById(R.id.audioBgEffectsLayer);

        layoutAudioNormalBar = findViewById(R.id.layoutAudioNormalBar);
        layoutAudioSelectionBar = findViewById(R.id.layoutAudioSelectionBar);
        tvAudioHeaderTitle = findViewById(R.id.tvAudioHeaderTitle);
        tvTotalSongsCount = findViewById(R.id.tvTotalSongsCount);
        tvAudioSelectedCount = findViewById(R.id.tvAudioSelectedCount);

        ivAudioBack = findViewById(R.id.ivAudioBack);
        ivCloseAudioSelection = findViewById(R.id.ivCloseAudioSelection);
        ivAudioSelStar = findViewById(R.id.ivAudioSelStar);
        ivAudioSelShare = findViewById(R.id.ivAudioSelShare);
        ivAudioSelDelete = findViewById(R.id.ivAudioSelDelete);
        ivAudioSelMore = findViewById(R.id.ivAudioSelMore);
        ivAudioSearchIcon = findViewById(R.id.ivAudioSearchIcon);

        cardAudioSearch = findViewById(R.id.cardAudioSearch);
        etSearchAudio = findViewById(R.id.etSearchAudio);
        recyclerAudio = findViewById(R.id.recyclerAudio);

        miniPlayerCard = findViewById(R.id.miniPlayerCard);
        miniThumbCard = findViewById(R.id.miniThumbCard);
        cardMiniPlayPause = findViewById(R.id.cardMiniPlayPause);
        ivMiniThumb = findViewById(R.id.ivMiniThumb);
        ivMiniPrev = findViewById(R.id.ivMiniPrev);
        ivMiniPlayPause = findViewById(R.id.ivMiniPlayPause);
        ivMiniNext = findViewById(R.id.ivMiniNext);
        tvMiniTitle = findViewById(R.id.tvMiniTitle);
        tvMiniArtist = findViewById(R.id.tvMiniArtist);

        if (tvMiniTitle != null) tvMiniTitle.setSelected(true);
        recyclerAudio.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AudioAdapter();
        recyclerAudio.setAdapter(adapter);
    }

    private void attachBottomBanner() {
        if (rootAudioLayout == null) return;

        cardBottomBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.setMargins(36, 0, 36, 160);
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

        rootAudioLayout.addView(cardBottomBanner);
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
        if (ivAudioBack != null) {
            ivAudioBack.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { finish(); }
            });
        }

        if (ivCloseAudioSelection != null) {
            ivCloseAudioSelection.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { exitSelectionMode(); }
            });
        }

        if (ivAudioSelStar != null) {
            ivAudioSelStar.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleStarSelectedAudios(); }
            });
        }

        if (ivAudioSelShare != null) {
            ivAudioSelShare.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { shareSelectedAudios(); }
            });
        }

        if (ivAudioSelDelete != null) {
            ivAudioSelDelete.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmAndDeleteSelected(); }
            });
        }

        if (ivAudioSelMore != null) {
            ivAudioSelMore.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showSelectionMoreOptions(v); }
            });
        }

        if (etSearchAudio != null) {
            etSearchAudio.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filterAudio(s.toString()); }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        if (cardMiniPlayPause != null) {
            cardMiniPlayPause.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { togglePlayPause(); }
            });
        }

        if (ivMiniNext != null) {
            ivMiniNext.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { playNextSong(); }
            });
        }

        if (ivMiniPrev != null) {
            ivMiniPrev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { playPrevSong(); }
            });
        }

        if (miniPlayerCard != null) {
            miniPlayerCard.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
                        startActivity(new Intent(AudioActivity.this, AudioPlayerActivity.class));
                    }
                }
            });
        }
    }

    private void loadAllAudioFiles() {
        if (artExecutor.isShutdown()) return;
        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<AudioModel> tempList = new ArrayList<AudioModel>();
                Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                String[] projection = {
                        MediaStore.Audio.Media._ID,
                        MediaStore.Audio.Media.TITLE,
                        MediaStore.Audio.Media.DISPLAY_NAME,
                        MediaStore.Audio.Media.ARTIST,
                        MediaStore.Audio.Media.DURATION,
                        MediaStore.Audio.Media.SIZE,
                        MediaStore.Audio.Media.DATA,
                        MediaStore.Audio.Media.ALBUM_ID
                };
                String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";
                String sortOrder = MediaStore.Audio.Media.DATE_ADDED + " DESC";

                try (Cursor cursor = getContentResolver().query(uri, projection, selection, null, sortOrder)) {
                    if (cursor != null) {
                        int idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                        int titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                        int dispCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME);
                        int artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
                        int durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                        int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE);
                        int dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA);
                        int albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID);

                        while (cursor.moveToNext()) {
                            long id = cursor.getLong(idCol);
                            String title = cursor.getString(titleCol);
                            String dispName = cursor.getString(dispCol);
                            String artist = cursor.getString(artistCol);
                            long duration = cursor.getLong(durationCol);
                            long size = cursor.getLong(sizeCol);
                            String path = cursor.getString(dataCol);
                            long albumId = cursor.getLong(albumIdCol);

                            Uri contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
                            tempList.add(new AudioModel(id, albumId, title, dispName, artist, duration, size, path, contentUri));
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        allAudioList.clear();
                        allAudioList.addAll(tempList);
                        displayedAudioList.clear();
                        displayedAudioList.addAll(allAudioList);
                        if (tvTotalSongsCount != null) {
                            tvTotalSongsCount.setText(displayedAudioList.size() + " tracks");
                        }
                        if (adapter != null) adapter.notifyDataSetChanged();
                        syncMiniPlayerWithService();
                    }
                });
            }
        });
    }

    private void loadAlbumArtSafe(final AudioModel audio, final ImageView imageView, final int fallbackPaddingDp, final boolean isWhiteFallback) {
        imageView.setTag(audio.id);
        Bitmap cached = artCache.get(audio.id);
        if (cached != null) {
            applyBitmapToView(imageView, cached);
            return;
        }

        applyFallbackIcon(imageView, fallbackPaddingDp, isWhiteFallback);

        if (artExecutor.isShutdown()) return;
        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bitmap = extractAlbumArt(audio);
                if (bitmap != null) {
                    artCache.put(audio.id, bitmap);
                    final Bitmap finalBmp = bitmap;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            Object tag = imageView.getTag();
                            if (tag != null && tag.equals(audio.id)) {
                                applyBitmapToView(imageView, finalBmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private void loadTrackArtToMini(final Music2Service.TrackItem track, final ImageView imageView) {
        if (track.path == null || artExecutor.isShutdown()) return;
        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(track.path);
                    byte[] bytes = mmr.getEmbeddedPicture();
                    if (bytes != null) {
                        final Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                        if (bmp != null) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!isFinishing() && !isDestroyed()) {
                                        applyBitmapToView(imageView, bmp);
                                    }
                                }
                            });
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    try { mmr.release(); } catch (Exception ignored) {}
                }
            }
        });
    }

    private Bitmap extractAlbumArt(AudioModel audio) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return getContentResolver().loadThumbnail(audio.uri, new Size(300, 300), null);
            } catch (Exception ignored) {}
        }
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, audio.uri);
            byte[] art = retriever.getEmbeddedPicture();
            if (art != null) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = 2;
                return BitmapFactory.decodeByteArray(art, 0, art.length, opts);
            }
        } catch (Exception ignored) {
        } finally {
            try { retriever.release(); } catch (Exception ignored) {}
        }
        try {
            Uri albumArtUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), audio.albumId);
            return BitmapFactory.decodeStream(getContentResolver().openInputStream(albumArtUri));
        } catch (Exception ignored) {}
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

    private void applyFallbackIcon(ImageView imageView, int paddingDp, boolean isWhiteFallback) {
        int px = (int) (paddingDp * getResources().getDisplayMetrics().density);
        imageView.setPadding(px, px, px, px);
        imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        imageView.setImageResource(R.drawable.ic_audio);
        int color = isWhiteFallback ? Color.WHITE : currentPalette.iconAudio;
        imageView.setColorFilter(color, PorterDuff.Mode.SRC_IN);
    }

    private void filterAudio(String query) {
        displayedAudioList.clear();
        String q = query.toLowerCase().trim();
        for (AudioModel item : allAudioList) {
            if (item.title.toLowerCase().contains(q) || item.artist.toLowerCase().contains(q)) {
                displayedAudioList.add(item);
            }
        }
        if (tvTotalSongsCount != null) {
            tvTotalSongsCount.setText(displayedAudioList.size() + " tracks");
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void playAudioFromList(int index) {
        if (index < 0 || index >= displayedAudioList.size()) return;
        startService(new Intent(this, Music2Service.class));

        List<Music2Service.TrackItem> tracks = new ArrayList<Music2Service.TrackItem>();
        for (AudioModel m : displayedAudioList) {
            tracks.add(new Music2Service.TrackItem(
                    m.title,
                    m.artist,
                    m.path,
                    m.uri,
                    m.duration,
                    m.size
            ));
        }

        Music2Service.queueList.clear();
        Music2Service.queueList.addAll(tracks);
        Music2Service.currentIndex = index;
        Music2Service.sourceTitle = "AUDIO";

        AudioModel clicked = displayedAudioList.get(index);
        if (miniPlayerCard != null) miniPlayerCard.setVisibility(View.VISIBLE);
        if (tvMiniTitle != null) tvMiniTitle.setText(clicked.title);
        if (tvMiniArtist != null) tvMiniArtist.setText(clicked.artist);
        if (ivMiniPlayPause != null) ivMiniPlayPause.setImageResource(R.drawable.ic_pause_modern);
        if (ivMiniThumb != null) loadAlbumArtSafe(clicked, ivMiniThumb, 10, true);
        if (adapter != null) adapter.notifyDataSetChanged();

        final int playIdx = index;
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (Music2Service.instance != null) {
                    Music2Service.instance.playAtIndex(playIdx);
                }
            }
        }, 150);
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
        syncMiniPlayerWithService();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    @Override
    public void onPlayStateChanged(boolean isPlaying) {
        if (ivMiniPlayPause != null) {
            ivMiniPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        }
    }

    @Override
    public void onSleepTick(long millisLeft) {}

    @Override
    public void onSleepFinished() {}

    private void moveFilesToSafeFolderWithDialog(final List<AudioModel> filesToMove) {
        if (filesToMove.isEmpty() || artExecutor.isShutdown()) return;

        long totalBytes = 0;
        for (AudioModel a : filesToMove) totalBytes += a.size;
        final long finalTotalBytes = Math.max(1L, totalBytes);

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progressDialog = createModernDialog();
        progressDialog.setCancelable(false);
        LinearLayout box = createModernDialogBox(progressDialog, "Moving to Safe folder...");

        final TextView tvDetails = new TextView(this);
        tvDetails.setText("Files: 0 / " + filesToMove.size() + " • Size: " + formatSize(finalTotalBytes));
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

        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                long movedBytes = 0;
                for (int i = 0; i < filesToMove.size(); i++) {
                    if (cancelled.get()) break;
                    final AudioModel audio = filesToMove.get(i);
                    final int currentCount = i + 1;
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

                            final int percent = Math.min(100, (int) ((movedBytes * 100L) / finalTotalBytes));
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    waveView.setProgressPercent(percent);
                                    tvDetails.setText("Files: " + currentCount + " / " + filesToMove.size() +
                                            " • Total: " + formatSize(finalTotalBytes) + " (" + percent + "%)");
                                }
                            });
                        }
                        if (in != null) in.close();
                        out.close();

                        if (!cancelled.get()) {
                            if (audio.path != null) {
                                File orig = new File(audio.path);
                                if (orig.exists()) orig.delete();
                                MediaScannerConnection.scanFile(AudioActivity.this, new String[]{audio.path}, null, null);
                                starredPaths.remove(audio.path);
                                saveStarredSet();
                            }
                            try { getContentResolver().delete(audio.uri, null, null); } catch (Exception ignored) {}

                            SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                            Set<String> vaultEntries = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                            vaultEntries.add(destFile.getAbsolutePath() + "|" + audio.title + "|" + audio.artist + "|" + audio.duration + "|" + audio.size);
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
                            allAudioList.removeAll(filesToMove);
                            displayedAudioList.removeAll(filesToMove);
                            if (tvTotalSongsCount != null) {
                                tvTotalSongsCount.setText(displayedAudioList.size() + " tracks");
                            }
                        }
                        exitSelectionMode();
                        showBottomBanner(cancelled.get() ? "Cancelled" : (filesToMove.size() + " file(s) secured in Safe folder!"));
                    }
                });
            }
        });
    }

    private void openWithExternalApp(AudioModel audio) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(audio.uri, "audio/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Open audio with"));
        } catch (Exception e) {
            Toast.makeText(this, "No external audio player found", Toast.LENGTH_SHORT).show();
        }
    }

    private void setAudioAsRingtone(AudioModel audio) {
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
            showBottomBanner("Ringtone set: " + audio.title);
        } catch (Exception e) {
            Toast.makeText(this, "Failed to set ringtone", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmAndDeleteSelected() {
        if (selectedAudios.isEmpty()) return;

        final Dialog dlg = createModernDialog();
        LinearLayout box = createModernDialogBox(dlg, "Delete " + selectedAudios.size() + " audio file(s)?");

        TextView tvMsg = new TextView(this);
        tvMsg.setText("These files will be permanently deleted from your device.");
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
                performScopedDelete(new ArrayList<AudioModel>(selectedAudios));
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnDel);
        box.addView(btnRow);

        dlg.show();
    }

    private void performScopedDelete(List<AudioModel> targets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                List<Uri> uris = new ArrayList<Uri>();
                for (AudioModel a : targets) uris.add(a.uri);
                PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
                startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE_PERMISSION, null, 0, 0, 0);
                return;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        for (AudioModel a : targets) {
            if (a.path != null) {
                File f = new File(a.path);
                if (f.exists()) f.delete();
                starredPaths.remove(a.path);
            }
            try { getContentResolver().delete(a.uri, null, null); } catch (Exception ignored) {}
        }
        saveStarredSet();
        onDeleteSuccess();
    }

    private void onDeleteSuccess() {
        for (AudioModel a : selectedAudios) {
            if (a.path != null) starredPaths.remove(a.path);
        }
        saveStarredSet();
        allAudioList.removeAll(selectedAudios);
        displayedAudioList.removeAll(selectedAudios);
        if (tvTotalSongsCount != null) {
            tvTotalSongsCount.setText(displayedAudioList.size() + " tracks");
        }
        exitSelectionMode();
        showBottomBanner("Deleted successfully.");
    }

    private void showRenameDialog(final AudioModel audio) {
        final Dialog dlg = createModernDialog();
        LinearLayout box = createModernDialogBox(dlg, "Rename audio");

        final TextView tvFloatingLabel = new TextView(this);
        tvFloatingLabel.setText("Name");
        tvFloatingLabel.setTextSize(12);
        tvFloatingLabel.setTypeface(null, Typeface.BOLD);
        tvFloatingLabel.setTextColor(currentPalette.accentSecondary);
        tvFloatingLabel.setPadding(12, 20, 0, 6);
        box.addView(tvFloatingLabel);

        final EditText et = new EditText(this);
        et.setText(audio.displayName);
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
        btnOk.setText("Rename");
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
                dlg.dismiss();
                performScopedRename(audio, newName);
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnOk);
        box.addView(btnRow);

        dlg.show();
    }

    private void performScopedRename(AudioModel audio, String newDisplayName) {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Audio.Media.DISPLAY_NAME, newDisplayName);
            values.put(MediaStore.Audio.Media.TITLE, newDisplayName.replaceFirst("[.][^.]+$", ""));
            int rows = getContentResolver().update(audio.uri, values, null, null);
            if (rows > 0) {
                audio.displayName = newDisplayName;
                audio.title = newDisplayName.replaceFirst("[.][^.]+$", "");
                if (adapter != null) adapter.notifyDataSetChanged();
                exitSelectionMode();
                showBottomBanner("Renamed successfully.");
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
        if (resultCode == Activity.RESULT_OK) {
            if (requestCode == REQ_DELETE_PERMISSION) {
                onDeleteSuccess();
            } else if (requestCode == REQ_RENAME_PERMISSION && pendingRenameAudio != null) {
                performScopedRename(pendingRenameAudio, pendingNewFileName);
                pendingRenameAudio = null;
            }
        }
    }

    private void toggleSelection(AudioModel audio) {
        if (selectedAudios.contains(audio)) {
            selectedAudios.remove(audio);
        } else {
            selectedAudios.add(audio);
        }

        if (selectedAudios.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            if (layoutAudioNormalBar != null) layoutAudioNormalBar.setVisibility(View.GONE);
            if (layoutAudioSelectionBar != null) layoutAudioSelectionBar.setVisibility(View.VISIBLE);
            if (tvAudioSelectedCount != null) tvAudioSelectedCount.setText(selectedAudios.size() + " selected");
            if (adapter != null) adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedAudios.clear();
        if (layoutAudioSelectionBar != null) layoutAudioSelectionBar.setVisibility(View.GONE);
        if (layoutAudioNormalBar != null) layoutAudioNormalBar.setVisibility(View.VISIBLE);
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void toggleStarSelectedAudios() {
        int addedCount = 0;
        for (AudioModel a : selectedAudios) {
            if (a.path != null) {
                if (starredPaths.contains(a.path)) {
                    starredPaths.remove(a.path);
                } else {
                    starredPaths.add(a.path);
                    addedCount++;
                }
            }
        }
        saveStarredSet();
        if (adapter != null) adapter.notifyDataSetChanged();
        showBottomBanner(addedCount > 0 ? "Added to Starred ★" : "Removed from Starred");
        exitSelectionMode();
    }

    private void playNextMultipleInQueue(List<AudioModel> targets) {
        if (targets == null || targets.isEmpty()) return;

        List<Music2Service.TrackItem> orderedTargets = new ArrayList<Music2Service.TrackItem>();
        for (AudioModel item : displayedAudioList) {
            if (targets.contains(item)) {
                orderedTargets.add(new Music2Service.TrackItem(
                        item.title, item.artist, item.path, item.uri, item.duration, item.size
                ));
            }
        }

        if (Music2Service.currentIndex >= 0 && Music2Service.currentIndex < Music2Service.queueList.size()) {
            Music2Service.TrackItem currentlyPlaying = Music2Service.queueList.get(Music2Service.currentIndex);
            orderedTargets.remove(currentlyPlaying);
            if (orderedTargets.isEmpty()) return;

            Music2Service.queueList.removeAll(orderedTargets);
            int updatedCurrentIndex = Music2Service.queueList.indexOf(currentlyPlaying);
            int insertPos = Math.min(updatedCurrentIndex + 1, Music2Service.queueList.size());

            Music2Service.queueList.addAll(insertPos, orderedTargets);
            Music2Service.currentIndex = updatedCurrentIndex;

            showBottomBanner(orderedTargets.size() + " track(s) added to Play Next");
        } else {
            int firstPos = displayedAudioList.indexOf(targets.get(0));
            playAudioFromList(firstPos);
        }
    }

    private void shareSelectedAudios() {
        if (selectedAudios.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (AudioModel a : selectedAudios) uris.add(a.uri);
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType("audio/*");
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(intent, "Share Audio"));
    }

    private void showSelectionMoreOptions(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);

        final boolean allSelected = !displayedAudioList.isEmpty() && selectedAudios.size() == displayedAudioList.size();
        popup.getMenu().add(allSelected ? "Unselect all" : "Select all");
        popup.getMenu().add("Play next");
        popup.getMenu().add("Move to Safe folder");

        if (selectedAudios.size() == 1) {
            popup.getMenu().add("Rename");
        }

        tintMenuDeleteItem(popup);

        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                String title = item.getTitle().toString();
                if (title.equals("Select all")) {
                    selectedAudios.clear();
                    selectedAudios.addAll(displayedAudioList);
                    if (tvAudioSelectedCount != null) {
                        tvAudioSelectedCount.setText(selectedAudios.size() + " selected");
                    }
                    if (adapter != null) adapter.notifyDataSetChanged();
                } else if (title.equals("Unselect all")) {
                    exitSelectionMode();
                } else if (title.equals("Play next") && !selectedAudios.isEmpty()) {
                    playNextMultipleInQueue(new ArrayList<AudioModel>(selectedAudios));
                    exitSelectionMode();
                } else if (title.equals("Move to Safe folder") && !selectedAudios.isEmpty()) {
                    moveFilesToSafeFolderWithDialog(new ArrayList<AudioModel>(selectedAudios));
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
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        instance = null;
        activeInstance = null;
        if (nature3DView != null) nature3DView.stopLoop();
        if (butterfly3DView != null) butterfly3DView.stopLoop();
        if (Music2Service.stateListener == this) Music2Service.stateListener = null;
        mainHandler.removeCallbacksAndMessages(null);
        artCache.evictAll();
        artExecutor.shutdownNow();
    }

    public static class AudioModel {
        public long id, albumId, duration, size;
        public String title, displayName, artist, path;
        public Uri uri;

        public AudioModel(long id, long albumId, String title, String displayName, String artist, long duration, long size, String path, Uri uri) {
            this.id = id;
            this.albumId = albumId;
            this.title = title != null ? title : "Unknown";
            this.displayName = displayName != null ? displayName : (this.title + ".mp3");
            this.artist = (artist != null && !artist.equals("<unknown>")) ? artist : "Unknown Artist";
            this.duration = duration;
            this.size = size;
            this.path = path;
            this.uri = uri;
        }
    }

    class AudioAdapter extends RecyclerView.Adapter<AudioAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, final int position) {
            final AudioModel audio = displayedAudioList.get(position);
            holder.tvAudioTitle.setText(audio.title);
            holder.tvAudioMeta.setText(audio.artist + " • " + formatDuration(audio.duration) + " • " + formatSize(audio.size));
            holder.tvAudioMeta.setTextColor(currentPalette.textSecondary);

            loadAlbumArtSafe(audio, holder.ivAudioItemThumb, 12, false);

            if (holder.ivAudioStarBadge != null) {
                holder.ivAudioStarBadge.setVisibility(audio.path != null && starredPaths.contains(audio.path) ? View.VISIBLE : View.GONE);
                holder.ivAudioStarBadge.setColorFilter(currentPalette.iconStarred, PorterDuff.Mode.SRC_IN);
            }
            if (holder.ivAudioMore != null) {
                holder.ivAudioMore.setColorFilter(currentPalette.textSecondary, PorterDuff.Mode.SRC_IN);
            }
            if (holder.ivAudioCheck != null) {
                holder.ivAudioCheck.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
            }

            boolean isSelected = selectedAudios.contains(audio);
            boolean isCurrentlyPlaying = (Music2Service.currentIndex >= 0 &&
                    Music2Service.currentIndex < Music2Service.queueList.size() &&
                    audio.path != null && audio.path.equals(Music2Service.queueList.get(Music2Service.currentIndex).path));

            holder.cardAudioItem.setStrokeWidth(currentPalette.isLightSurface ? 0 : 2);
            holder.cardAudioItem.setStrokeColor(isCurrentlyPlaying || isSelected ? currentPalette.accentPrimary : currentPalette.strokePrimary);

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
                holder.ivAudioMore.setVisibility(View.VISIBLE);
                holder.ivAudioCheck.setVisibility(View.GONE);
                if (isCurrentlyPlaying) {
                    holder.cardAudioItem.setCardBackgroundColor(currentPalette.pillBg);
                    holder.tvAudioTitle.setTextColor(currentPalette.accentPrimary);
                } else {
                    holder.cardAudioItem.setCardBackgroundColor(currentPalette.cardBg);
                    holder.tvAudioTitle.setTextColor(currentPalette.textPrimary);
                }
            }

            holder.cardAudioItem.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSelectionMode) {
                        toggleSelection(audio);
                    } else {
                        playAudioFromList(position);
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
                    PopupMenu popup = new PopupMenu(AudioActivity.this, v);
                    popup.getMenu().add("Play");
                    popup.getMenu().add("Play next");
                    popup.getMenu().add(audio.path != null && starredPaths.contains(audio.path) ? "Remove from Starred" : "Add to Starred");
                    popup.getMenu().add("Move to Safe folder");
                    popup.getMenu().add("Open with");
                    popup.getMenu().add("Set as ringtone");
                    popup.getMenu().add("Share");
                    popup.getMenu().add("Rename");
                    popup.getMenu().add("Delete");

                    tintMenuDeleteItem(popup);

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem item) {
                            String choice = item.getTitle().toString();
                            if (choice.equals("Play")) {
                                playAudioFromList(position);
                            } else if (choice.equals("Play next")) {
                                List<AudioModel> single = new ArrayList<AudioModel>();
                                single.add(audio);
                                playNextMultipleInQueue(single);
                            } else if (choice.contains("Starred")) {
                                selectedAudios.clear();
                                selectedAudios.add(audio);
                                toggleStarSelectedAudios();
                            } else if (choice.equals("Move to Safe folder")) {
                                List<AudioModel> list = new ArrayList<AudioModel>();
                                list.add(audio);
                                moveFilesToSafeFolderWithDialog(list);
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
            return displayedAudioList.size();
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
            if (recyclerAudio != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerAudio.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedAudios.clear();
            selectedAudios.addAll(displayedAudioList);
            isSelectionMode = !selectedAudios.isEmpty();
            if (layoutAudioNormalBar != null) layoutAudioNormalBar.setVisibility(View.GONE);
            if (layoutAudioSelectionBar != null) layoutAudioSelectionBar.setVisibility(View.VISIBLE);
            if (tvAudioSelectedCount != null) tvAudioSelectedCount.setText(selectedAudios.size() + " selected");
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedAudios.size() + "টি অডিও সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedAudioList.size());
            String itemName = intent != null ? intent.getStringExtra("item_name") : null;
            selectedAudios.clear();
            if (!idxs.isEmpty()) {
                for (int pos : idxs) selectedAudios.add(displayedAudioList.get(pos));
            } else if (itemName != null && !itemName.trim().isEmpty()) {
                String q = itemName.trim().toLowerCase(Locale.US);
                for (AudioModel a : displayedAudioList) {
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
                if (layoutAudioNormalBar != null) layoutAudioNormalBar.setVisibility(View.GONE);
                if (layoutAudioSelectionBar != null) layoutAudioSelectionBar.setVisibility(View.VISIBLE);
                if (tvAudioSelectedCount != null) tvAudioSelectedCount.setText(selectedAudios.size() + " selected");
                if (adapter != null) adapter.notifyDataSetChanged();
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedAudios.size() + "টি অডিও সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedAudioList.size());
            int hit = -1;
            if (!idxs.isEmpty()) {
                hit = idxs.get(0);
            } else if (intent != null && intent.getStringExtra("item_name") != null) {
                String q = intent.getStringExtra("item_name").trim().toLowerCase(Locale.US);
                for (int i = 0; i < displayedAudioList.size(); i++) {
                    AudioModel a = displayedAudioList.get(i);
                    if ((a.title != null && a.title.toLowerCase(Locale.US).contains(q))
                            || (a.displayName != null && a.displayName.toLowerCase(Locale.US).contains(q))) {
                        hit = i;
                        break;
                    }
                }
            }
            if (hit >= 0) {
                playAudioFromList(hit);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), displayedAudioList.get(hit).title + " চালানো হচ্ছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("rename_item".equals(cmd)) {
            AudioModel target = !selectedAudios.isEmpty() ? selectedAudios.iterator().next() : null;
            if (target == null) {
                java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, displayedAudioList.size());
                if (!idxs.isEmpty()) target = displayedAudioList.get(idxs.get(0));
            }
            if (target == null) return false;
            String newName = intent != null ? intent.getStringExtra("new_name") : null;
            if (newName != null && !newName.trim().isEmpty()) {
                performScopedRename(target, newName.trim());
                exitSelectionMode();
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম সম্পন্ন হয়েছে: " + newName.trim(), speakResult);
                return true;
            }
            showRenameDialog(target);
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "রিনেম ডায়ালগ খোলা হয়েছে।", speakResult);
            return true;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedAudios.isEmpty()) return false;
            confirmAndDeleteSelected();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "অডিও ডিলিট করা হচ্ছে।", speakResult);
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
            toggleStarSelectedAudios();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Starred আপডেট করা হয়েছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd) || "safe_folder_move".equals(cmd)) {
            if (selectedAudios.isEmpty()) return false;
            moveFilesToSafeFolderWithDialog(new ArrayList<AudioModel>(selectedAudios));
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "অডিও Safe Folder-এ সরানো হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Audio: মোট ").append(displayedAudioList.size()).append("টি গান");
        if (!selectedAudios.isEmpty()) sb.append(", সিলেক্টেড ").append(selectedAudios.size()).append("টি");
        sb.append("। তালিকা: ");
        int lim = Math.min(12, displayedAudioList.size());
        for (int i = 0; i < lim; i++) {
            sb.append(i + 1).append(". ").append(displayedAudioList.get(i).title).append("; ");
        }
        return sb.toString();
    }

}