package com.ai.app.my;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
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
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NexFileHomeActivity extends AppCompatActivity implements NexFileCommandBus.DirectUiController {

    private static final int PERMISSION_CODE = 101;
    private static final int MANAGE_STORAGE_CODE = 102;
    private static final int PICK_CUSTOM_BG_CODE = 205;

    private static final String PREFS_MAIN = "MainAppPrefs";
    private static final String KEY_WELCOME_DONE = "welcome_10s_completed";
    private static final String KEY_WELCOME_REM_MS = "welcome_remaining_ms";

    private static final String APP_SETTINGS_PREF = "AppSettings";
    private static final String KEY_FINGERPRINT_ENABLED = "isFingerprintEnabled";
    private static final String KEY_UI_MODE = "ui_display_mode";
    private static final String KEY_CUSTOM_IMAGE_URI = "custom_bg_image_uri";
    public static final String EXTRA_UNLOCKED = "extra_unlocked_session";

    public static final String STORAGE_THEME_PREFS = "StorageThemePrefs";
    public static final String KEY_GLOBAL_THEME_MODE = "theme_mode";
    public static final String KEY_GLOBAL_CUSTOM_BG_PATH = "custom_bg_path";

    public static final String MODE_DEFAULT = "DEFAULT_MODE";
    public static final String MODE_DARK = "DARK_MODE";
    public static final String MODE_AUTO = "AUTO_MODE";
    public static final String MODE_3D_NATURE = "3D_MODE";
    public static final String MODE_BUTTERFLY_3D = "BUTTERFLY_3D_MODE";
    public static final String MODE_CUSTOM = "CUSTOM_MODE";

    static class ThemePalette {
        final boolean isLightSurface;
        final int screenBg;
        final int drawerBg;
        final int cardBg;
        final int pillBg;
        final int accentPrimary;
        final int accentSecondary;
        final int iconAudio;
        final int iconVideos;
        final int iconImages;
        final int iconDownloads;
        final int iconSafeFolder;
        final int iconStarred;
        final int iconInternal;
        final int iconExtra;
        final int strokePrimary;
        final int strokeSecondary;
        final int textPrimary;
        final int textSecondary;

        ThemePalette(boolean isLightSurface, int screenBg, int drawerBg, int cardBg, int pillBg,
                     int accentPrimary, int accentSecondary,
                     int iconAudio, int iconVideos, int iconImages, int iconDownloads,
                     int iconSafeFolder, int iconStarred, int iconInternal, int iconExtra,
                     int strokePrimary, int strokeSecondary,
                     int textPrimary, int textSecondary) {
            this.isLightSurface = isLightSurface;
            this.screenBg = screenBg;
            this.drawerBg = drawerBg;
            this.cardBg = cardBg;
            this.pillBg = pillBg;
            this.accentPrimary = accentPrimary;
            this.accentSecondary = accentSecondary;
            this.iconAudio = iconAudio;
            this.iconVideos = iconVideos;
            this.iconImages = iconImages;
            this.iconDownloads = iconDownloads;
            this.iconSafeFolder = iconSafeFolder;
            this.iconStarred = iconStarred;
            this.iconInternal = iconInternal;
            this.iconExtra = iconExtra;
            this.strokePrimary = strokePrimary;
            this.strokeSecondary = strokeSecondary;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
        }
    }

    public static String resolveEffectiveMode(String selectedMode) {
        if (MODE_AUTO.equals(selectedMode)) {
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            boolean isDay = (hour >= 6 && hour < 18);
            return isDay ? MODE_DARK : MODE_DEFAULT;
        }
        return selectedMode;
    }

    public static ThemePalette getPaletteForMode(String mode) {
        String resolved = resolveEffectiveMode(mode);

        if (MODE_DARK.equals(resolved)) {
            return new ThemePalette(
                    true,
                    Color.parseColor("#FFFFFF"),
                    Color.parseColor("#F8FAFC"),
                    Color.parseColor("#F1F5F9"),
                    Color.parseColor("#E0F2FE"),
                    Color.parseColor("#0284C7"),
                    Color.parseColor("#059669"),
                    Color.parseColor("#E11D48"),
                    Color.parseColor("#7C3AED"),
                    Color.parseColor("#0284C7"),
                    Color.parseColor("#059669"),
                    Color.parseColor("#D97706"),
                    Color.parseColor("#EA580C"),
                    Color.parseColor("#2563EB"),
                    Color.parseColor("#0D9488"),
                    Color.parseColor("#94A3B8"),
                    Color.parseColor("#64748B"),
                    Color.parseColor("#0F172A"),
                    Color.parseColor("#334155")
            );
        }

        if (MODE_3D_NATURE.equals(resolved)) {
            return new ThemePalette(
                    false,
                    Color.parseColor("#06120E"),
                    Color.parseColor("#091A14"),
                    Color.parseColor("#59122A21"),
                    Color.parseColor("#66143528"),
                    Color.parseColor("#00F5D4"),
                    Color.parseColor("#4DFF4D"),
                    Color.parseColor("#7CFF5C"),
                    Color.parseColor("#00F5D4"),
                    Color.parseColor("#39FF14"),
                    Color.parseColor("#2EE6A8"),
                    Color.parseColor("#FFD166"),
                    Color.parseColor("#FF70A6"),
                    Color.parseColor("#4CC9F0"),
                    Color.parseColor("#9EF01A"),
                    Color.parseColor("#9900F5D4"),
                    Color.parseColor("#994DFF4D"),
                    Color.parseColor("#F4FFF9"),
                    Color.parseColor("#B5D9CC")
            );
        }

        if (MODE_BUTTERFLY_3D.equals(resolved)) {
            return new ThemePalette(
                    false,
                    Color.parseColor("#070B16"),
                    Color.parseColor("#0B1122"),
                    Color.parseColor("#54142038"),
                    Color.parseColor("#66172846"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#F472B6"),
                    Color.parseColor("#F472B6"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#A78BFA"),
                    Color.parseColor("#34D399"),
                    Color.parseColor("#FBBF24"),
                    Color.parseColor("#FB7185"),
                    Color.parseColor("#22D3EE"),
                    Color.parseColor("#4ADE80"),
                    Color.parseColor("#9938BDF8"),
                    Color.parseColor("#99F472B6"),
                    Color.parseColor("#F8FAFC"),
                    Color.parseColor("#B4C6DC")
            );
        }

        if (MODE_CUSTOM.equals(resolved)) {
            return new ThemePalette(
                    false,
                    Color.parseColor("#080D14"),
                    Color.parseColor("#0C131E"),
                    Color.parseColor("#66101C2B"),
                    Color.parseColor("#73132436"),
                    Color.parseColor("#00F5D4"),
                    Color.parseColor("#39FF14"),
                    Color.parseColor("#39FF14"),
                    Color.parseColor("#00F5D4"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#4ADE80"),
                    Color.parseColor("#FBBF24"),
                    Color.parseColor("#F472B6"),
                    Color.parseColor("#22D3EE"),
                    Color.parseColor("#A3E635"),
                    Color.parseColor("#9900F5D4"),
                    Color.parseColor("#9939FF14"),
                    Color.parseColor("#F8FCFF"),
                    Color.parseColor("#B8C9D9")
            );
        }

        return new ThemePalette(
                false,
                Color.parseColor("#070C14"),
                Color.parseColor("#091019"),
                Color.parseColor("#540E1D2B"),
                Color.parseColor("#660E2C29"),
                Color.parseColor("#00F5D4"),
                Color.parseColor("#39FF14"),
                Color.parseColor("#39FF14"),
                Color.parseColor("#00F5D4"),
                Color.parseColor("#00F5D4"),
                Color.parseColor("#39FF14"),
                Color.parseColor("#00F5D4"),
                Color.parseColor("#39FF14"),
                Color.parseColor("#00F5D4"),
                Color.parseColor("#39FF14"),
                Color.parseColor("#9900F5D4"),
                Color.parseColor("#9939FF14"),
                Color.parseColor("#F4FAFF"),
                Color.parseColor("#A8BDCE")
        );
    }

    private DrawerLayout drawerLayout;
    private LinearLayout leftDrawerPanel;
    private RelativeLayout rootMainContent;
    private FrameLayout nature3DLayer;
    private Nature3DCanvasView nature3DView;
    private Butterfly3DCanvasView butterfly3DView;
    private ImageView ivCustomBg;
    private MaterialCardView floatingNavPill;

    private TextView tvSectionRecents, tvSectionCategories, tvSectionCollections;
    private TextView tvLabelDownloads, tvLabelImages, tvLabelVideos, tvLabelAudio, tvLabelExtra, tvLabelInternalStorage;
    private TextView tvLabelStarred, tvLabelSafeFolder, tvLabelQuickShare;
    private TextView tvSizeDownloads, tvSizeImages, tvSizeVideos, tvSizeAudio, tvSizeExtra, tvSizeInternalStorage;
    private MaterialCardView cardCatDownloads, cardCatImages, cardCatVideos, cardCatAudio, cardCatExtra, cardCatInternalStorage;
    private ImageView ivCatDownloads, ivCatImages, ivCatVideos, ivCatAudio, ivCatExtra, ivCatInternalStorage;
    private ImageView ivColStarred, ivColSafeFolder;
    private MaterialCardView cardColStarred, cardColSafeFolder;
    private MaterialCardView cardSearchBar;
    private LinearLayout layoutRecentItems, btnQuickShareBottom;
    private ImageView ivMenu, ivSearchIcon, ivCollectionsMore, ivNavQuickShare;
    private TextView tvSeeAllRecents;
    private EditText etSearch;

    private Dialog welcomeLockDialog;
    private CountDownTimer welcomeCountDownTimer;
    private long welcomeRemainingMs = 10000L;
    private boolean isWelcomeFlowActive = false;

    private boolean isInitialLoadDone = false;
    private boolean hasPendingMediaChange = false;
    public static boolean unlockedInCurrentSession = false;

    private String currentMode = MODE_DEFAULT;
    private ThemePalette currentPalette = getPaletteForMode(MODE_DEFAULT);

    private List<RecentPreviewItem> recentCardsList = new ArrayList<>();
    private final ExecutorService bgExecutor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final LruCache<String, Bitmap> thumbCache = new LruCache<String, Bitmap>(24) {
        @Override
        protected int sizeOf(@NonNull String key, @NonNull Bitmap value) {
            return 1;
        }
    };

    private ContentObserver mediaContentObserver;

    static class RecentPreviewItem {
        File file;
        String name;
        String path;
        String type;
        long size;
        long lastMod;

        RecentPreviewItem(File f, String type) {
            this.file = f;
            this.name = f.getName();
            this.path = f.getAbsolutePath();
            this.type = type;
            this.size = f.length();
            this.lastMod = f.lastModified();
        }
    }

    static class Nature3DCanvasView extends View {
        private static class NatureParticle {
            float x, y, vx, vy;
            float size, depth, angle, vAngle, swayPhase;
            int kind;
            int primaryColor, veinColor;
            boolean landed;
            long landedAt;
        }

        private final List<NatureParticle> particles = new ArrayList<>();
        private final Random random = new Random();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint veinPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shapePath = new Path();
        private final Path veinPath = new Path();
        private ValueAnimator animator;

        private final int[] treeLeafColors = {
                Color.parseColor("#2EE66B"),
                Color.parseColor("#18A957"),
                Color.parseColor("#65F28A"),
                Color.parseColor("#D4A017")
        };
        private final int[] flowerPetalColors = {
                Color.parseColor("#FF4D88"),
                Color.parseColor("#FF9EBB"),
                Color.parseColor("#FFC857"),
                Color.parseColor("#FF758F")
        };
        private final int[] grassColors = {
                Color.parseColor("#52FF52"),
                Color.parseColor("#24C946"),
                Color.parseColor("#8CFF66")
        };

        Nature3DCanvasView(Context context) {
            super(context);
            veinPaint.setStyle(Paint.Style.STROKE);
            veinPaint.setStrokeCap(Paint.Cap.ROUND);
            initParticles();
            startLoop();
        }

        private void initParticles() {
            particles.clear();
            for (int i = 0; i < 30; i++) {
                particles.add(createParticle(true));
            }
        }

        private NatureParticle createParticle(boolean initialScatter) {
            NatureParticle p = new NatureParticle();
            int w = Math.max(getWidth(), 1080);
            int h = Math.max(getHeight(), 1920);
            p.kind = random.nextInt(3);
            p.depth = 0.6f + random.nextFloat() * 0.85f;
            p.size = (14f + random.nextFloat() * 14f) * p.depth;
            p.swayPhase = random.nextFloat() * 6.28f;
            p.angle = random.nextFloat() * 360f;
            p.vAngle = (random.nextFloat() - 0.5f) * 3.0f;

            if (p.kind == 1) {
                p.primaryColor = flowerPetalColors[random.nextInt(flowerPetalColors.length)];
                p.veinColor = Color.parseColor("#FFF0F5");
            } else if (p.kind == 2) {
                p.primaryColor = grassColors[random.nextInt(grassColors.length)];
                p.veinColor = Color.parseColor("#C8FFBE");
            } else {
                p.primaryColor = treeLeafColors[random.nextInt(treeLeafColors.length)];
                p.veinColor = Color.parseColor("#C8F7DC");
            }

            if (initialScatter && random.nextFloat() < 0.35f) {
                p.x = random.nextFloat() * w;
                p.y = h - dp(24f) - random.nextFloat() * dp(110f);
                p.vx = 0f;
                p.vy = 0f;
                p.landed = true;
                p.landedAt = System.currentTimeMillis() - random.nextInt(5000);
            } else {
                if (random.nextBoolean()) {
                    p.x = -p.size * 2f;
                    p.y = initialScatter ? random.nextFloat() * h * 0.7f : random.nextFloat() * h * 0.6f;
                    p.vx = (1.5f + random.nextFloat() * 2.1f) * p.depth;
                    p.vy = (0.9f + random.nextFloat() * 1.4f) * p.depth;
                } else {
                    p.x = initialScatter ? random.nextFloat() * w : (w * 0.25f + random.nextFloat() * w * 0.85f);
                    p.y = initialScatter ? random.nextFloat() * h * 0.65f : -p.size * 2f;
                    p.vx = (-0.9f - random.nextFloat() * 1.7f) * p.depth;
                    p.vy = (1.2f + random.nextFloat() * 1.7f) * p.depth;
                }
                p.landed = false;
            }
            return p;
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        private void startLoop() {
            if (animator != null) animator.cancel();
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(10000L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    if (getVisibility() == View.VISIBLE && isAttachedToWindow()) {
                        updatePhysics();
                        invalidate();
                    }
                }
            });
            animator.start();
        }

        private void updatePhysics() {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            long now = System.currentTimeMillis();
            float floorY = h - dp(28f);

            for (int i = 0; i < particles.size(); i++) {
                NatureParticle p = particles.get(i);
                p.swayPhase += 0.055f;

                if (!p.landed) {
                    float windSway = (float) Math.sin(p.swayPhase) * 1.2f * p.depth;
                    p.x += p.vx + windSway;
                    p.y += p.vy;
                    p.angle += p.vAngle;

                    if (p.y >= floorY) {
                        p.y = floorY - random.nextFloat() * dp(32f);
                        p.landed = true;
                        p.landedAt = now;
                        p.vx = 0f;
                        p.vy = 0f;
                    } else if (p.x > w + dp(70f) || p.x < -dp(70f) || p.y > h + dp(70f)) {
                        particles.set(i, createParticle(false));
                    }
                } else {
                    long heldMs = now - p.landedAt;
                    if (heldMs > 3000L + (i % 5) * 850L) {
                        p.x += (2.5f + random.nextFloat() * 2.4f) * p.depth;
                        p.y -= (1.0f + random.nextFloat() * 1.4f) * p.depth;
                        p.angle += 4.5f;

                        if (p.x > w + dp(80f) || p.y < -dp(80f)) {
                            particles.set(i, createParticle(false));
                        }
                    }
                }
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getVisibility() != View.VISIBLE) return;

            for (NatureParticle p : particles) {
                canvas.save();
                canvas.translate(p.x, p.y);
                float scaleX = (float) Math.cos(p.swayPhase * 0.65f);
                if (Math.abs(scaleX) < 0.28f) scaleX = scaleX >= 0 ? 0.28f : -0.28f;
                canvas.scale(scaleX, 1f);
                canvas.rotate(p.angle);

                int alpha = p.landed ? 185 : 230;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(alpha, Color.red(p.primaryColor), Color.green(p.primaryColor), Color.blue(p.primaryColor)));

                veinPaint.setStrokeWidth(Math.max(1.2f, p.size * 0.07f));
                veinPaint.setColor(Color.argb(alpha, Color.red(p.veinColor), Color.green(p.veinColor), Color.blue(p.veinColor)));

                float s = p.size;
                shapePath.reset();
                veinPath.reset();

                if (p.kind == 1) {
                    shapePath.moveTo(0f, -s * 0.65f);
                    shapePath.cubicTo(s * 0.72f, -s * 0.55f, s * 0.68f, s * 0.45f, 0f, s * 0.72f);
                    shapePath.cubicTo(-s * 0.68f, s * 0.45f, -s * 0.72f, -s * 0.55f, 0f, -s * 0.65f);
                    veinPath.moveTo(0f, -s * 0.35f);
                    veinPath.lineTo(0f, s * 0.55f);
                } else if (p.kind == 2) {
                    shapePath.moveTo(-s * 0.24f, s * 0.75f);
                    shapePath.quadTo(s * 0.36f, 0f, s * 0.08f, -s * 0.8f);
                    shapePath.quadTo(-s * 0.16f, -s * 0.1f, s * 0.14f, s * 0.75f);
                    veinPath.moveTo(-s * 0.05f, s * 0.65f);
                    veinPath.quadTo(s * 0.12f, 0f, s * 0.04f, -s * 0.55f);
                } else {
                    shapePath.moveTo(0f, -s * 0.8f);
                    shapePath.cubicTo(s * 0.72f, -s * 0.35f, s * 0.68f, s * 0.35f, 0f, s * 0.72f);
                    shapePath.cubicTo(-s * 0.68f, s * 0.35f, -s * 0.72f, -s * 0.35f, 0f, -s * 0.8f);
                    veinPath.moveTo(0f, -s * 0.62f);
                    veinPath.lineTo(0f, s * 0.92f);
                }

                canvas.drawPath(shapePath, paint);
                canvas.drawPath(veinPath, veinPaint);
                canvas.restore();
            }
        }

        void stopLoop() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }
    }

    static class Butterfly3DCanvasView extends View {
        private static class SwayLeaf {
            float offsetX, offsetY, radiusX, radiusY, phase;
            int color;
        }

        private static class Butterfly {
            float x, y, perchX, perchY, targetX, targetY;
            float wingPhase, scale;
            int bodyColor, outerWingColor, innerWingColor, spotColor;
            int behaviorState;
            long stateChangedAt;
            long stateDuration;
        }

        private final List<Butterfly> butterflies = new ArrayList<>();
        private final List<SwayLeaf> treeLeaves = new ArrayList<>();
        private final Random random = new Random();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shapePath = new Path();
        private ValueAnimator animator;

        private final int[][] butterflySpecies = {
                {Color.parseColor("#E85D04"), Color.parseColor("#FAA307"), Color.parseColor("#FFF3B0")},
                {Color.parseColor("#0077B6"), Color.parseColor("#48CAE4"), Color.parseColor("#CAF0F8")},
                {Color.parseColor("#D90429"), Color.parseColor("#FF758F"), Color.parseColor("#FFE5EC")},
                {Color.parseColor("#F4A261"), Color.parseColor("#E9C46A"), Color.parseColor("#FFFFFF")}
        };

        Butterfly3DCanvasView(Context context) {
            super(context);
            initTreeLeaves();
            initButterflies();
            startLoop();
        }

        private void initTreeLeaves() {
            treeLeaves.clear();
            float[][] leafSpecs = {
                    {0.24f, 0.36f, 34f, 18f, 0.0f, Color.parseColor("#2D936C")},
                    {0.31f, 0.31f, 30f, 16f, 0.8f, Color.parseColor("#43AA8B")},
                    {0.38f, 0.37f, 36f, 18f, 1.5f, Color.parseColor("#277DA1")},
                    {0.20f, 0.45f, 32f, 16f, 2.2f, Color.parseColor("#52B788")},
                    {0.34f, 0.46f, 38f, 19f, 3.0f, Color.parseColor("#40916C")},
                    {0.44f, 0.42f, 32f, 16f, 3.8f, Color.parseColor("#74C69D")},
                    {0.28f, 0.54f, 34f, 17f, 4.5f, Color.parseColor("#2D6A4F")}
            };
            for (float[] spec : leafSpecs) {
                SwayLeaf leaf = new SwayLeaf();
                leaf.offsetX = spec[0];
                leaf.offsetY = spec[1];
                leaf.radiusX = spec[2];
                leaf.radiusY = spec[3];
                leaf.phase = spec[4];
                leaf.color = (int) spec[5];
                treeLeaves.add(leaf);
            }
        }

        private void initButterflies() {
            butterflies.clear();
            for (int i = 0; i < 9; i++) {
                butterflies.add(createButterfly(i));
            }
        }

        private Butterfly createButterfly(int index) {
            Butterfly b = new Butterfly();
            int w = Math.max(getWidth(), 1080);
            int h = Math.max(getHeight(), 1920);
            int[] sp = butterflySpecies[index % butterflySpecies.length];
            b.outerWingColor = sp[0];
            b.innerWingColor = sp[1];
            b.spotColor = sp[2];
            b.bodyColor = Color.parseColor("#1E1B18");
            b.scale = 0.85f + random.nextFloat() * 0.45f;
            b.wingPhase = random.nextFloat() * 6.28f;

            b.perchX = w * (0.20f + random.nextFloat() * 0.28f);
            b.perchY = h * (0.31f + random.nextFloat() * 0.24f);

            int modePick = index % 3;
            if (modePick == 0) {
                b.x = b.perchX;
                b.y = b.perchY;
                b.behaviorState = 1;
                b.stateDuration = 2200L + random.nextInt(2400);
            } else if (modePick == 1) {
                b.x = w + dp(40f);
                b.y = h * (0.18f + random.nextFloat() * 0.45f);
                b.targetX = b.perchX;
                b.targetY = b.perchY;
                b.behaviorState = 0;
                b.stateDuration = 4000L;
            } else {
                b.x = w * (0.45f + random.nextFloat() * 0.45f);
                b.y = h * (0.20f + random.nextFloat() * 0.50f);
                b.targetX = random.nextBoolean() ? -dp(60f) : w + dp(60f);
                b.targetY = h * (0.15f + random.nextFloat() * 0.55f);
                b.behaviorState = 2;
                b.stateDuration = 4500L;
            }
            b.stateChangedAt = System.currentTimeMillis();
            return b;
        }

        private float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        private void startLoop() {
            if (animator != null) animator.cancel();
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(10000L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    if (getVisibility() == View.VISIBLE && isAttachedToWindow()) {
                        updateButterflies();
                        invalidate();
                    }
                }
            });
            animator.start();
        }

        private void updateButterflies() {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            long now = System.currentTimeMillis();
            for (int i = 0; i < butterflies.size(); i++) {
                Butterfly b = butterflies.get(i);

                if (b.behaviorState == 1) {
                    b.wingPhase += 0.14f;
                    if (now - b.stateChangedAt >= b.stateDuration) {
                        b.behaviorState = 2;
                        b.stateChangedAt = now;
                        b.targetX = random.nextBoolean() ? w + dp(80f) : w * (0.55f + random.nextFloat() * 0.35f);
                        b.targetY = h * (0.14f + random.nextFloat() * 0.52f);
                    }
                } else {
                    b.wingPhase += 0.42f;
                    float dx = b.targetX - b.x;
                    float dy = b.targetY - b.y;
                    float dist = (float) Math.hypot(dx, dy);

                    if (dist < dp(14f)) {
                        if (b.behaviorState == 0) {
                            b.x = b.perchX;
                            b.y = b.perchY;
                            b.behaviorState = 1;
                            b.stateChangedAt = now;
                            b.stateDuration = 2200L + random.nextInt(2600);
                        } else {
                            butterflies.set(i, createButterfly(i));
                        }
                    } else {
                        float speed = dp(3.8f);
                        b.x += (dx / dist) * speed;
                        b.y += (dy / dist) * speed + (float) Math.sin(b.wingPhase * 0.35f) * dp(1.2f);
                    }
                }
            }
        }

        private void drawCurvedTreeFromLeft(Canvas canvas, int w, int h, float t) {
            float sway = (float) Math.sin(t * 0.18f) * dp(8f);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);

            float startX = -dp(24f);
            float startY = h * 0.72f;
            float midX = w * 0.22f + sway * 0.5f;
            float midY = h * 0.56f;
            float tipX = w * 0.44f + sway;
            float tipY = h * 0.38f;

            shapePath.reset();
            shapePath.moveTo(startX, startY);
            shapePath.quadTo(midX, midY, tipX, tipY);

            paint.setStrokeWidth(dp(22f));
            paint.setColor(Color.argb(145, 78, 52, 34));
            canvas.drawPath(shapePath, paint);

            paint.setStrokeWidth(dp(10f));
            paint.setColor(Color.argb(120, 127, 85, 57));
            canvas.drawPath(shapePath, paint);

            paint.setStrokeWidth(dp(9f));
            paint.setColor(Color.argb(140, 78, 52, 34));
            canvas.drawLine(w * 0.16f, h * 0.60f, w * 0.25f + sway, h * 0.33f, paint);
            canvas.drawLine(w * 0.26f, h * 0.50f, w * 0.42f + sway, h * 0.46f, paint);

            paint.setStrokeWidth(dp(5f));
            paint.setColor(Color.argb(125, 92, 64, 42));
            canvas.drawLine(w * 0.25f + sway * 0.6f, h * 0.44f, w * 0.36f + sway, h * 0.28f, paint);

            paint.setStyle(Paint.Style.FILL);
            for (SwayLeaf leaf : treeLeaves) {
                float leafSway = (float) Math.sin(t * 0.25f + leaf.phase) * dp(5f);
                float lx = w * leaf.offsetX + leafSway;
                float ly = h * leaf.offsetY + (float) Math.cos(t * 0.22f + leaf.phase) * dp(3f);

                canvas.save();
                canvas.translate(lx, ly);
                canvas.rotate(-22f + (float) Math.sin(t * 0.25f + leaf.phase) * 9f);

                paint.setColor(Color.argb(175, Color.red(leaf.color), Color.green(leaf.color), Color.blue(leaf.color)));
                shapePath.reset();
                float rx = dp(leaf.radiusX * 0.55f);
                float ry = dp(leaf.radiusY * 0.55f);
                shapePath.moveTo(-rx, 0f);
                shapePath.quadTo(0f, -ry, rx, 0f);
                shapePath.quadTo(0f, ry, -rx, 0f);
                canvas.drawPath(shapePath, paint);

                canvas.restore();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (getVisibility() != View.VISIBLE) return;

            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float t = animator != null ? (float) animator.getAnimatedValue() * 62.83f : 0f;
            drawCurvedTreeFromLeft(canvas, w, h, t);

            for (Butterfly b : butterflies) {
                canvas.save();
                canvas.translate(b.x, b.y);
                canvas.scale(b.scale, b.scale);

                float flap = (b.behaviorState == 1)
                        ? (0.25f + 0.35f * Math.abs((float) Math.cos(b.wingPhase)))
                        : (0.25f + 0.75f * Math.abs((float) Math.cos(b.wingPhase)));
                float s = dp(16f);

                paint.setStyle(Paint.Style.FILL);

                canvas.save();
                canvas.scale(flap, 1f);
                paint.setColor(b.outerWingColor);
                shapePath.reset();
                shapePath.moveTo(0f, -s * 0.1f);
                shapePath.cubicTo(-s * 1.25f, -s * 1.15f, -s * 1.3f, s * 0.2f, 0f, s * 0.18f);
                shapePath.cubicTo(-s * 0.95f, s * 0.35f, -s * 0.75f, s * 1.05f, 0f, s * 0.55f);
                canvas.drawPath(shapePath, paint);

                paint.setColor(b.innerWingColor);
                canvas.drawCircle(-s * 0.55f, -s * 0.32f, s * 0.24f, paint);
                paint.setColor(b.spotColor);
                canvas.drawCircle(-s * 0.78f, -s * 0.45f, s * 0.08f, paint);
                canvas.drawCircle(-s * 0.48f, s * 0.42f, s * 0.08f, paint);
                canvas.restore();

                canvas.save();
                canvas.scale(flap, 1f);
                paint.setColor(b.outerWingColor);
                shapePath.reset();
                shapePath.moveTo(0f, -s * 0.1f);
                shapePath.cubicTo(s * 1.25f, -s * 1.15f, s * 1.3f, s * 0.2f, 0f, s * 0.18f);
                shapePath.cubicTo(s * 0.95f, s * 0.35f, s * 0.75f, s * 1.05f, 0f, s * 0.55f);
                canvas.drawPath(shapePath, paint);

                paint.setColor(b.innerWingColor);
                canvas.drawCircle(s * 0.55f, -s * 0.32f, s * 0.24f, paint);
                paint.setColor(b.spotColor);
                canvas.drawCircle(s * 0.78f, -s * 0.45f, s * 0.08f, paint);
                canvas.drawCircle(s * 0.48f, s * 0.42f, s * 0.08f, paint);
                canvas.restore();

                paint.setColor(b.bodyColor);
                canvas.drawRoundRect(-dp(1.8f), -s * 0.45f, dp(1.8f), s * 0.62f, dp(2f), dp(2f), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1.2f));
                canvas.drawLine(-dp(1f), -s * 0.45f, -s * 0.35f, -s * 0.85f, paint);
                canvas.drawLine(dp(1f), -s * 0.45f, s * 0.35f, -s * 0.85f, paint);

                canvas.restore();
            }
        }

        void stopLoop() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);

        SharedPreferences lockPrefs = getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE);
        boolean fpEnabled = lockPrefs.getBoolean(KEY_FINGERPRINT_ENABLED, false);
        boolean unlockedViaIntent = getIntent().getBooleanExtra(EXTRA_UNLOCKED, false)
                || NexFileCommandBus.isTrustedBridgeIntent(getIntent());

        if (unlockedViaIntent) {
            unlockedInCurrentSession = true;
        }

        if (fpEnabled && !unlockedInCurrentSession) {
            Intent lockIntent = new Intent(this, AppLockActivity.class);
            lockIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(lockIntent);
            finish();
            return;
        }

        currentMode = readSavedMode();
        currentPalette = getPaletteForMode(currentMode);

        setContentView(R.layout.activity_nexfile_home);
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }

        initViews();
        setupEffectsLayer();
        NexFileCommandBus.handleIncomingActivityIntent(this, getIntent());
        applyActiveModeTheme(currentMode);
        buildLeftDrawerContent();
        setupClickListeners();
        registerMediaChangeObserver();

        boolean startedWelcome = checkAndRunFirstInstallWelcomeTimer();
        if (!startedWelcome) {
            checkStoragePermissions();
        }
    }

    private String readSavedMode() {
        SharedPreferences appPrefs = getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE);
        SharedPreferences globalPrefs = getSharedPreferences(STORAGE_THEME_PREFS, Context.MODE_PRIVATE);

        if (appPrefs.contains(KEY_UI_MODE)) {
            return appPrefs.getString(KEY_UI_MODE, MODE_DEFAULT);
        }
        String globalTheme = globalPrefs.getString(KEY_GLOBAL_THEME_MODE, "DEFAULT");
        return mapGlobalThemeToMainMode(globalTheme);
    }

    private String mapGlobalThemeToMainMode(String globalTheme) {
        if (globalTheme == null) return MODE_DEFAULT;
        switch (globalTheme.toUpperCase(Locale.ROOT)) {
            case "DARK":
                return MODE_DARK;
            case "3D":
                return MODE_3D_NATURE;
            case "BUTTERFLY":
            case "BUTTERFLY_3D":
                return MODE_BUTTERFLY_3D;
            case "CUSTOM":
                return MODE_CUSTOM;
            default:
                return MODE_DEFAULT;
        }
    }

    private String mapMainModeToGlobalTheme(String mainMode) {
        String resolved = resolveEffectiveMode(mainMode);
        if (MODE_DARK.equals(resolved)) return "DARK";
        if (MODE_3D_NATURE.equals(resolved)) return "3D";
        if (MODE_BUTTERFLY_3D.equals(resolved)) return "BUTTERFLY_3D";
        if (MODE_CUSTOM.equals(resolved)) return "CUSTOM";
        return "DEFAULT";
    }

    private void syncGlobalThemePrefs(String mode, String bgPath) {
        SharedPreferences.Editor editor = getSharedPreferences(STORAGE_THEME_PREFS, Context.MODE_PRIVATE).edit();
        editor.putString(KEY_GLOBAL_THEME_MODE, mapMainModeToGlobalTheme(mode));
        if (bgPath != null) {
            editor.putString(KEY_GLOBAL_CUSTOM_BG_PATH, bgPath);
        }
        editor.apply();
    }

    private void setupEffectsLayer() {
        if (nature3DLayer == null) return;
        nature3DLayer.removeAllViews();

        ivCustomBg = new ImageView(this);
        ivCustomBg.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        ivCustomBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivCustomBg.setAlpha(0.45f);
        ivCustomBg.setVisibility(View.GONE);
        nature3DLayer.addView(ivCustomBg);

        nature3DView = new Nature3DCanvasView(this);
        nature3DView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        nature3DView.setVisibility(View.GONE);
        nature3DLayer.addView(nature3DView);

        butterfly3DView = new Butterfly3DCanvasView(this);
        butterfly3DView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        butterfly3DView.setVisibility(View.GONE);
        nature3DLayer.addView(butterfly3DView);

        loadSavedCustomBackground();
    }

    private int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;

        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    private Bitmap decodeSampledBitmapFromFile(String path, int reqWidth, int reqHeight) {
        if (path == null || path.isEmpty()) return null;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, options);
            if (options.outWidth <= 0 || options.outHeight <= 0) return null;

            options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
            options.inJustDecodeBounds = false;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(path, options);
        } catch (OutOfMemoryError | Exception ignored) {
            return null;
        }
    }

    private Bitmap decodeSampledBitmapFromUri(Uri uri, int reqWidth, int reqHeight) {
        if (uri == null) return null;
        try (InputStream boundsStream = getContentResolver().openInputStream(uri)) {
            if (boundsStream == null) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(boundsStream, null, options);
            if (options.outWidth <= 0 || options.outHeight <= 0) return null;

            options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight);
            options.inJustDecodeBounds = false;
            options.inPreferredConfig = Bitmap.Config.RGB_565;

            try (InputStream decodeStream = getContentResolver().openInputStream(uri)) {
                if (decodeStream == null) return null;
                return BitmapFactory.decodeStream(decodeStream, null, options);
            }
        } catch (OutOfMemoryError | Exception ignored) {
            return null;
        }
    }

    private void loadSavedCustomBackground() {
        if (ivCustomBg == null) return;
        String globalPath = getSharedPreferences(STORAGE_THEME_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_GLOBAL_CUSTOM_BG_PATH, "");
        if (globalPath != null && !globalPath.isEmpty()) {
            File f = new File(globalPath);
            if (f.exists()) {
                Bitmap bmp = decodeSampledBitmapFromFile(f.getAbsolutePath(), 1080, 1920);
                if (bmp != null) {
                    ivCustomBg.setImageBitmap(bmp);
                    return;
                }
            }
        }
        String uriStr = getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE)
                .getString(KEY_CUSTOM_IMAGE_URI, null);
        if (uriStr != null && !uriStr.isEmpty()) {
            Bitmap bmp = decodeSampledBitmapFromUri(Uri.parse(uriStr), 1080, 1920);
            if (bmp != null) {
                ivCustomBg.setImageBitmap(bmp);
            }
        }
    }

    private void applyActiveModeTheme(String mode) {
        currentMode = mode;
        currentPalette = getPaletteForMode(mode);

        getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_UI_MODE, mode)
                .apply();

        String savedBgPath = getSharedPreferences(STORAGE_THEME_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_GLOBAL_CUSTOM_BG_PATH, "");
        syncGlobalThemePrefs(mode, savedBgPath);

        if (nature3DLayer != null) {
            boolean showAnyEffect = MODE_3D_NATURE.equals(mode)
                    || MODE_BUTTERFLY_3D.equals(mode)
                    || MODE_CUSTOM.equals(mode);
            nature3DLayer.setVisibility(showAnyEffect ? View.VISIBLE : View.GONE);
        }
        if (nature3DView != null) {
            nature3DView.setVisibility(MODE_3D_NATURE.equals(mode) ? View.VISIBLE : View.GONE);
        }
        if (butterfly3DView != null) {
            butterfly3DView.setVisibility(MODE_BUTTERFLY_3D.equals(mode) ? View.VISIBLE : View.GONE);
        }
        if (ivCustomBg != null) {
            ivCustomBg.setVisibility(MODE_CUSTOM.equals(mode) ? View.VISIBLE : View.GONE);
            if (MODE_CUSTOM.equals(mode)) {
                loadSavedCustomBackground();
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

        if (drawerLayout != null) drawerLayout.setBackgroundColor(currentPalette.screenBg);
        if (rootMainContent != null) rootMainContent.setBackgroundColor(currentPalette.screenBg);

        if (cardSearchBar != null) {
            cardSearchBar.setCardBackgroundColor(currentPalette.cardBg);
            cardSearchBar.setCardElevation(0f);
            cardSearchBar.setStrokeWidth(dpToPx(1.5f));
            cardSearchBar.setStrokeColor(currentPalette.strokePrimary);
        }

        if (ivMenu != null) ivMenu.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
        if (ivSearchIcon != null) ivSearchIcon.setColorFilter(currentPalette.accentSecondary, PorterDuff.Mode.SRC_IN);
        if (tvSeeAllRecents != null) tvSeeAllRecents.setTextColor(currentPalette.accentPrimary);
        if (ivCollectionsMore != null) ivCollectionsMore.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);

        if (etSearch != null) {
            etSearch.setTextColor(currentPalette.textPrimary);
            etSearch.setHintTextColor(currentPalette.textSecondary);
        }

        TextView[] primaryTexts = {
                tvSectionRecents, tvSectionCategories, tvSectionCollections,
                tvLabelDownloads, tvLabelImages, tvLabelVideos, tvLabelAudio, tvLabelExtra, tvLabelInternalStorage,
                tvLabelStarred, tvLabelSafeFolder
        };
        for (TextView tv : primaryTexts) {
            if (tv != null) tv.setTextColor(currentPalette.textPrimary);
        }

        TextView[] secondaryTexts = {
                tvSizeDownloads, tvSizeImages, tvSizeVideos, tvSizeAudio, tvSizeExtra, tvSizeInternalStorage
        };
        for (TextView tv : secondaryTexts) {
            if (tv != null) tv.setTextColor(currentPalette.textSecondary);
        }

        if (tvLabelQuickShare != null) {
            tvLabelQuickShare.setTextColor(currentPalette.isLightSurface ? currentPalette.textPrimary : currentPalette.accentPrimary);
        }

        if (ivCatAudio != null) ivCatAudio.setColorFilter(currentPalette.iconAudio, PorterDuff.Mode.SRC_IN);
        if (ivCatVideos != null) ivCatVideos.setColorFilter(currentPalette.iconVideos, PorterDuff.Mode.SRC_IN);
        if (ivCatImages != null) ivCatImages.setColorFilter(currentPalette.iconImages, PorterDuff.Mode.SRC_IN);
        if (ivCatDownloads != null) ivCatDownloads.setColorFilter(currentPalette.iconDownloads, PorterDuff.Mode.SRC_IN);
        if (ivCatInternalStorage != null) ivCatInternalStorage.setColorFilter(currentPalette.iconInternal, PorterDuff.Mode.SRC_IN);
        if (ivCatExtra != null) ivCatExtra.setColorFilter(currentPalette.iconExtra, PorterDuff.Mode.SRC_IN);
        if (ivColSafeFolder != null) ivColSafeFolder.setColorFilter(currentPalette.iconSafeFolder, PorterDuff.Mode.SRC_IN);
        if (ivColStarred != null) ivColStarred.setColorFilter(currentPalette.iconStarred, PorterDuff.Mode.SRC_IN);

        MaterialCardView[] primaryCards = {
                cardCatImages, cardCatVideos, cardCatInternalStorage, cardColSafeFolder
        };
        for (MaterialCardView mc : primaryCards) {
            if (mc != null) {
                mc.setCardBackgroundColor(currentPalette.cardBg);
                mc.setCardElevation(0f);
                mc.setStrokeWidth(dpToPx(1.2f));
                mc.setStrokeColor(currentPalette.strokePrimary);
            }
        }

        MaterialCardView[] secondaryCards = {
                cardCatDownloads, cardCatAudio, cardCatExtra, cardColStarred
        };
        for (MaterialCardView mc : secondaryCards) {
            if (mc != null) {
                mc.setCardBackgroundColor(currentPalette.cardBg);
                mc.setCardElevation(0f);
                mc.setStrokeWidth(dpToPx(1.2f));
                mc.setStrokeColor(currentPalette.strokeSecondary);
            }
        }

        if (floatingNavPill != null) {
            floatingNavPill.setCardBackgroundColor(currentPalette.pillBg);
            floatingNavPill.setCardElevation(0f);
            floatingNavPill.setStrokeWidth(dpToPx(1.5f));
            floatingNavPill.setStrokeColor(currentPalette.strokePrimary);
        }
        if (ivNavQuickShare != null) {
            ivNavQuickShare.setColorFilter(currentPalette.accentSecondary, PorterDuff.Mode.SRC_IN);
        }

        if (leftDrawerPanel != null) {
            leftDrawerPanel.setBackgroundColor(currentPalette.drawerBg);
        }

        if (!recentCardsList.isEmpty()) {
            renderRecentCards();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        NexFileCommandBus.setActiveActivity(this);
        if (NexFileCommandBus.isTrustedBridgeIntent(intent)) {
            unlockedInCurrentSession = true;
        }
        NexFileCommandBus.handleIncomingActivityIntent(this, intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        if (etSearch != null) {
            etSearch.setText("");
        }

        String savedMode = readSavedMode();
        if (!savedMode.equals(currentMode) || MODE_AUTO.equals(savedMode)) {
            applyActiveModeTheme(savedMode);
        }

        if (!isWelcomeFlowActive && hasAllStorageAccess()) {
            if (!isInitialLoadDone) {
                isInitialLoadDone = true;
                hasPendingMediaChange = false;
                calculateAllStorageSizes();
                loadTopRecentFiles();
            } else if (hasPendingMediaChange) {
                hasPendingMediaChange = false;
                calculateAllStorageSizes();
                loadTopRecentFiles();
            } else {
                if (layoutRecentItems != null && layoutRecentItems.getChildCount() == 0 && !recentCardsList.isEmpty()) {
                    renderRecentCards();
                }
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveWelcomeCountdownState();
    }

    private void registerMediaChangeObserver() {
        if (mediaContentObserver != null) return;
        mediaContentObserver = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange) {
                super.onChange(selfChange);
                hasPendingMediaChange = true;
                if (!isFinishing() && !isDestroyed() && !isWelcomeFlowActive && hasAllStorageAccess()) {
                    hasPendingMediaChange = false;
                    calculateAllStorageSizes();
                    loadTopRecentFiles();
                }
            }
        };
        try {
            getContentResolver().registerContentObserver(
                    MediaStore.Files.getContentUri("external"),
                    true,
                    mediaContentObserver
            );
        } catch (Exception ignored) {
        }
    }

    private boolean isActivityAlive() {
        return !isFinishing() && !isDestroyed();
    }

    private boolean hasAllStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean checkAndRunFirstInstallWelcomeTimer() {
        SharedPreferences prefs = getSharedPreferences(PREFS_MAIN, MODE_PRIVATE);
        boolean completed = prefs.getBoolean(KEY_WELCOME_DONE, false);
        if (completed) {
            isWelcomeFlowActive = false;
            return false;
        }

        long savedRem = prefs.getLong(KEY_WELCOME_REM_MS, 10000L);
        if (savedRem <= 0L) {
            prefs.edit().putBoolean(KEY_WELCOME_DONE, true).putLong(KEY_WELCOME_REM_MS, 0L).apply();
            isWelcomeFlowActive = false;
            return false;
        }

        isWelcomeFlowActive = true;
        welcomeRemainingMs = savedRem;
        showNonCancelableWelcomeDialog(welcomeRemainingMs);
        return true;
    }

    private void saveWelcomeCountdownState() {
        if (welcomeCountDownTimer != null) {
            welcomeCountDownTimer.cancel();
            welcomeCountDownTimer = null;
        }
        if (welcomeLockDialog != null && welcomeLockDialog.isShowing()) {
            SharedPreferences prefs = getSharedPreferences(PREFS_MAIN, MODE_PRIVATE);
            if (!prefs.getBoolean(KEY_WELCOME_DONE, false)) {
                prefs.edit().putLong(KEY_WELCOME_REM_MS, Math.max(0L, welcomeRemainingMs)).apply();
            }
            try {
                welcomeLockDialog.dismiss();
            } catch (Exception ignored) {
            }
        }
    }

    private void showNonCancelableWelcomeDialog(long startMillis) {
        if (!isActivityAlive()) return;

        welcomeLockDialog = new Dialog(this);
        welcomeLockDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        welcomeLockDialog.setCancelable(false);
        welcomeLockDialog.setCanceledOnTouchOutside(false);
        if (welcomeLockDialog.getWindow() != null) {
            welcomeLockDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(currentPalette.pillBg);
        card.setRadius(dpToPx(28f));
        card.setCardElevation(0f);
        card.setStrokeWidth(dpToPx(1.5f));
        card.setStrokeColor(currentPalette.strokePrimary);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dpToPx(26), dpToPx(28), dpToPx(26), dpToPx(24));
        box.setMinimumWidth(dpToPx(310));

        MaterialCardView avatarCard = new MaterialCardView(this);
        avatarCard.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(104), dpToPx(104)));
        avatarCard.setRadius(dpToPx(52f));
        avatarCard.setCardElevation(0f);
        avatarCard.setStrokeWidth(dpToPx(2f));
        avatarCard.setStrokeColor(currentPalette.accentSecondary);
        avatarCard.setCardBackgroundColor(currentPalette.cardBg);

        ImageView ivAvatar = new ImageView(this);
        ivAvatar.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ivAvatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        try {
            ivAvatar.setImageResource(R.drawable.my2_png);
        } catch (Exception e) {
            ivAvatar.setImageResource(R.drawable.ic_apps);
        }
        avatarCard.addView(ivAvatar);
        box.addView(avatarCard);

        TextView tvName = new TextView(this);
        tvName.setText("SAYEM_6T9");
        tvName.setTextSize(20);
        tvName.setTypeface(null, Typeface.BOLD);
        tvName.setTextColor(currentPalette.textPrimary);
        tvName.setPadding(0, dpToPx(14), 0, dpToPx(6));
        box.addView(tvName);

        TextView tvRole = new TextView(this);
        tvRole.setText("Developer • Media & File Suite");
        tvRole.setTextSize(12);
        tvRole.setTypeface(null, Typeface.BOLD);
        tvRole.setTextColor(currentPalette.accentPrimary);
        box.addView(tvRole);

        TextView tvInfo = new TextView(this);
        tvInfo.setText("Welcome to SAYEM_6T9 Media & File Manager.\n\n"
                + "• Manage Videos, Audio, Images, APKs & ZIPs smoothly\n"
                + "• Protect private files inside Biometric Safe Folder\n"
                + "• Built-in Code Editor, PDF & HTML Viewer");
        tvInfo.setTextSize(13);
        tvInfo.setTextColor(currentPalette.textSecondary);
        tvInfo.setGravity(Gravity.CENTER);
        tvInfo.setPadding(0, dpToPx(16), 0, dpToPx(20));
        box.addView(tvInfo);

        final TextView tvTimerBadge = new TextView(this);
        long initSec = Math.max(1L, (startMillis + 999L) / 1000L);
        tvTimerBadge.setText("Please wait " + initSec + "s...");
        tvTimerBadge.setTextSize(13);
        tvTimerBadge.setTypeface(null, Typeface.BOLD);
        tvTimerBadge.setTextColor(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg);
        tvTimerBadge.setPadding(dpToPx(20), dpToPx(10), dpToPx(20), dpToPx(10));
        GradientDrawable badgeBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{currentPalette.accentPrimary, currentPalette.accentSecondary}
        );
        badgeBg.setCornerRadius(dpToPx(24f));
        tvTimerBadge.setBackground(badgeBg);
        box.addView(tvTimerBadge);

        card.addView(box);
        welcomeLockDialog.setContentView(card);
        welcomeLockDialog.show();

        if (welcomeCountDownTimer != null) {
            welcomeCountDownTimer.cancel();
        }

        welcomeCountDownTimer = new CountDownTimer(startMillis, 250) {
            @Override
            public void onTick(long millisUntilFinished) {
                welcomeRemainingMs = millisUntilFinished;
                long secLeft = Math.max(1L, (millisUntilFinished + 999L) / 1000L);
                tvTimerBadge.setText("Please wait " + secLeft + "s...");
            }

            @Override
            public void onFinish() {
                welcomeRemainingMs = 0L;
                isWelcomeFlowActive = false;
                getSharedPreferences(PREFS_MAIN, MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_WELCOME_DONE, true)
                        .putLong(KEY_WELCOME_REM_MS, 0L)
                        .apply();
                if (welcomeLockDialog != null && welcomeLockDialog.isShowing()) {
                    try {
                        welcomeLockDialog.dismiss();
                    } catch (Exception ignored) {
                    }
                }
                if (isActivityAlive()) {
                    showStylishPermissionPrompt();
                }
            }
        }.start();
    }

    private void showStylishPermissionPrompt() {
        if (!isActivityAlive()) return;
        if (hasAllStorageAccess()) {
            checkStoragePermissions();
            return;
        }

        final Dialog permDialog = new Dialog(this);
        permDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        permDialog.setCancelable(false);
        if (permDialog.getWindow() != null) {
            permDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(currentPalette.pillBg);
        card.setRadius(dpToPx(26f));
        card.setCardElevation(0f);
        card.setStrokeWidth(dpToPx(1.5f));
        card.setStrokeColor(currentPalette.strokeSecondary);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dpToPx(24), dpToPx(26), dpToPx(24), dpToPx(22));
        box.setMinimumWidth(dpToPx(300));

        MaterialCardView badge = new MaterialCardView(this);
        badge.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(64), dpToPx(64)));
        badge.setRadius(dpToPx(32f));
        badge.setCardElevation(0f);
        badge.setStrokeWidth(dpToPx(1f));
        badge.setStrokeColor(currentPalette.accentPrimary);
        badge.setCardBackgroundColor(currentPalette.cardBg);

        ImageView ivShield = new ImageView(this);
        ivShield.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ivShield.setImageResource(R.drawable.ic_storage_internal);
        ivShield.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);
        ivShield.setPadding(dpToPx(16), dpToPx(16), dpToPx(16), dpToPx(16));
        badge.addView(ivShield);
        box.addView(badge);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Storage & Media Access");
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);
        tvTitle.setPadding(0, dpToPx(14), 0, dpToPx(8));
        box.addView(tvTitle);

        TextView tvDesc = new TextView(this);
        tvDesc.setText("Grant storage permission so SAYEM_6T9 Media & File Manager can browse, organize, and play your files smoothly.");
        tvDesc.setTextSize(13);
        tvDesc.setTextColor(currentPalette.textSecondary);
        tvDesc.setGravity(Gravity.CENTER);
        tvDesc.setPadding(0, 0, 0, dpToPx(22));
        box.addView(tvDesc);

        MaterialButton btnAllow = new MaterialButton(this);
        btnAllow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(48)));
        btnAllow.setText("Allow Permissions");
        btnAllow.setBackgroundTintList(android.content.res.ColorStateList.valueOf(currentPalette.accentPrimary));
        btnAllow.setTextColor(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg);
        btnAllow.setTypeface(null, Typeface.BOLD);
        btnAllow.setCornerRadius(dpToPx(24f));
        btnAllow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                permDialog.dismiss();
                checkStoragePermissions();
            }
        });
        box.addView(btnAllow);

        card.addView(box);
        permDialog.setContentView(card);
        permDialog.show();
    }

    private int resolveDrawableByNameOrFallback(String drawableName, int fallbackResId) {
        try {
            int resId = getResources().getIdentifier(drawableName, "drawable", getPackageName());
            if (resId != 0) return resId;
        } catch (Exception ignored) {
        }
        return fallbackResId;
    }

    private void buildLeftDrawerContent() {
        if (leftDrawerPanel == null) return;
        leftDrawerPanel.removeAllViews();
        leftDrawerPanel.setBackgroundColor(currentPalette.drawerBg);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        MaterialCardView profileCard = new MaterialCardView(this);
        profileCard.setCardBackgroundColor(currentPalette.cardBg);
        profileCard.setRadius(dpToPx(22f));
        profileCard.setCardElevation(0f);
        profileCard.setStrokeWidth(dpToPx(1.2f));
        profileCard.setStrokeColor(currentPalette.strokePrimary);

        LinearLayout profRow = new LinearLayout(this);
        profRow.setOrientation(LinearLayout.HORIZONTAL);
        profRow.setGravity(Gravity.CENTER_VERTICAL);
        profRow.setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(14));

        MaterialCardView avatarWrap = new MaterialCardView(this);
        avatarWrap.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(60), dpToPx(60)));
        avatarWrap.setRadius(dpToPx(30f));
        avatarWrap.setCardElevation(0f);
        avatarWrap.setStrokeWidth(dpToPx(1.5f));
        avatarWrap.setStrokeColor(currentPalette.accentSecondary);
        avatarWrap.setCardBackgroundColor(currentPalette.pillBg);

        ImageView ivProf = new ImageView(this);
        ivProf.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ivProf.setScaleType(ImageView.ScaleType.CENTER_CROP);
        try {
            ivProf.setImageResource(R.drawable.my_png);
        } catch (Exception e) {
            ivProf.setImageResource(R.drawable.ic_apps);
        }
        avatarWrap.addView(ivProf);

        LinearLayout infoBox = new LinearLayout(this);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.setMarginStart(dpToPx(12));
        infoBox.setLayoutParams(infoLp);
        infoBox.setOrientation(LinearLayout.VERTICAL);

        TextView tvProfileName = new TextView(this);
        tvProfileName.setText("SAYEM_6T9");
        tvProfileName.setTextSize(17);
        tvProfileName.setTypeface(null, Typeface.BOLD);
        tvProfileName.setTextColor(currentPalette.textPrimary);

        TextView tvProfileTag = new TextView(this);
        tvProfileTag.setText("Developer • Android & Web");
        tvProfileTag.setTextSize(12);
        tvProfileTag.setTypeface(null, Typeface.BOLD);
        tvProfileTag.setTextColor(currentPalette.accentSecondary);

        TextView tvProfileBio = new TextView(this);
        tvProfileBio.setText("NexFile Pro Suite");
        tvProfileBio.setTextSize(11);
        tvProfileBio.setTextColor(currentPalette.textSecondary);

        infoBox.addView(tvProfileName);
        infoBox.addView(tvProfileTag);
        infoBox.addView(tvProfileBio);

        profRow.addView(avatarWrap);
        profRow.addView(infoBox);
        profileCard.addView(profRow);
        col.addView(profileCard);

        TextView tvModeHead = new TextView(this);
        tvModeHead.setText("DISPLAY MODES");
        tvModeHead.setTextSize(11);
        tvModeHead.setTypeface(null, Typeface.BOLD);
        tvModeHead.setTextColor(currentPalette.accentPrimary);
        tvModeHead.setPadding(dpToPx(4), dpToPx(18), 0, dpToPx(8));
        col.addView(tvModeHead);

        col.addView(createModeOptionCard(
                MODE_DEFAULT,
                "Default Mode",
                "Neon Cyan & Green Dark Glass",
                resolveDrawableByNameOrFallback("ic_mode_default", android.R.drawable.ic_menu_view)
        ));
        col.addView(createModeOptionCard(
                MODE_DARK,
                "Dark Mode",
                "High-contrast clean surface",
                resolveDrawableByNameOrFallback("ic_mode_dark", android.R.drawable.ic_menu_day)
        ));
        col.addView(createModeOptionCard(
                MODE_AUTO,
                "Auto Mode",
                "Day: Dark Mode • Night: Default Mode",
                resolveDrawableByNameOrFallback("ic_mode_auto", android.R.drawable.ic_menu_recent_history)
        ));
        col.addView(createModeOptionCard(
                MODE_3D_NATURE,
                "3D Mode",
                "Tree leaves, flower petals & grass",
                resolveDrawableByNameOrFallback("ic_mode_3d", android.R.drawable.ic_menu_compass)
        ));
        col.addView(createModeOptionCard(
                MODE_BUTTERFLY_3D,
                "Butterfly 3D Mode",
                "Curved tree with real butterflies",
                resolveDrawableByNameOrFallback("ic_mode_butterfly", android.R.drawable.ic_menu_gallery)
        ));
        col.addView(createModeOptionCard(
                MODE_CUSTOM,
                "Custom Mode",
                "Pick your own background photo",
                resolveDrawableByNameOrFallback("ic_mode_custom", android.R.drawable.ic_menu_crop)
        ));

        TextView tvSettingsHead = new TextView(this);
        tvSettingsHead.setText("PRIVACY & INFO");
        tvSettingsHead.setTextSize(11);
        tvSettingsHead.setTypeface(null, Typeface.BOLD);
        tvSettingsHead.setTextColor(currentPalette.accentPrimary);
        tvSettingsHead.setPadding(dpToPx(4), dpToPx(18), 0, dpToPx(8));
        col.addView(tvSettingsHead);

        col.addView(createPrivacyToggleRow());
        col.addView(createAboutOptionCard());

        sv.addView(col);
        leftDrawerPanel.addView(sv);
    }

    private View createModeOptionCard(final String modeKey, final String title, String subtitle, int iconRes) {
        final boolean selected = modeKey.equals(currentMode);

        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpToPx(7));
        card.setLayoutParams(lp);
        card.setRadius(dpToPx(18f));
        card.setCardElevation(0f);
        card.setCardBackgroundColor(selected ? currentPalette.pillBg : currentPalette.cardBg);
        card.setStrokeWidth(dpToPx(selected ? 1.8f : 1f));
        card.setStrokeColor(selected ? currentPalette.accentSecondary : currentPalette.strokePrimary);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpToPx(14), dpToPx(11), dpToPx(14), dpToPx(11));

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(22), dpToPx(22)));
        iv.setImageResource(iconRes);
        iv.setColorFilter(selected ? currentPalette.accentSecondary : currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);

        LinearLayout textBox = new LinearLayout(this);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginStart(dpToPx(12));
        textBox.setLayoutParams(tLp);
        textBox.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextSize(11);
        tvSub.setTextColor(currentPalette.textSecondary);

        textBox.addView(tvTitle);
        textBox.addView(tvSub);

        TextView tvBadge = new TextView(this);
        tvBadge.setText(selected ? "ACTIVE" : (MODE_CUSTOM.equals(modeKey) ? "PICK" : "SET"));
        tvBadge.setTextSize(10);
        tvBadge.setTypeface(null, Typeface.BOLD);
        tvBadge.setTextColor(selected
                ? (currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg)
                : currentPalette.accentPrimary);
        tvBadge.setPadding(dpToPx(8), dpToPx(4), dpToPx(8), dpToPx(4));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dpToPx(10f));
        badgeBg.setColor(selected ? currentPalette.accentSecondary : Color.TRANSPARENT);
        if (!selected) {
            badgeBg.setStroke(dpToPx(1f), currentPalette.strokePrimary);
        }
        tvBadge.setBackground(badgeBg);

        row.addView(iv);
        row.addView(textBox);
        row.addView(tvBadge);
        card.addView(row);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (MODE_CUSTOM.equals(modeKey)) {
                    applyActiveModeTheme(MODE_CUSTOM);
                    buildLeftDrawerContent();
                    if (drawerLayout != null) {
                        drawerLayout.closeDrawer(Gravity.START);
                    }
                    openCustomPhotoPicker();
                    return;
                }

                applyActiveModeTheme(modeKey);
                buildLeftDrawerContent();
                if (drawerLayout != null) {
                    drawerLayout.closeDrawer(Gravity.START);
                }
                Toast.makeText(NexFileHomeActivity.this, title + " activated", Toast.LENGTH_SHORT).show();
            }
        });

        return card;
    }

    private void openCustomPhotoPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            intent.setType("image/*");
            startActivityForResult(intent, PICK_CUSTOM_BG_CODE);
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open gallery", Toast.LENGTH_SHORT).show();
        }
    }

    private View createAboutOptionCard() {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpToPx(12));
        card.setLayoutParams(lp);
        card.setRadius(dpToPx(18f));
        card.setCardElevation(0f);
        card.setCardBackgroundColor(currentPalette.cardBg);
        card.setStrokeWidth(dpToPx(1f));
        card.setStrokeColor(currentPalette.strokePrimary);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpToPx(14), dpToPx(13), dpToPx(14), dpToPx(13));

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(22), dpToPx(22)));
        iv.setImageResource(resolveDrawableByNameOrFallback("ic_info_about", android.R.drawable.ic_dialog_info));
        iv.setColorFilter(currentPalette.accentPrimary, PorterDuff.Mode.SRC_IN);

        LinearLayout textBox = new LinearLayout(this);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginStart(dpToPx(12));
        textBox.setLayoutParams(tLp);
        textBox.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("About / Version Info");
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);

        TextView tvSub = new TextView(this);
        tvSub.setText("NexFile Pro • v1.0 • SAYEM_6T9");
        tvSub.setTextSize(11);
        tvSub.setTextColor(currentPalette.textSecondary);

        textBox.addView(tvTitle);
        textBox.addView(tvSub);

        row.addView(iv);
        row.addView(textBox);
        card.addView(row);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAboutVersionDialog();
            }
        });

        return card;
    }

    private void showAboutVersionDialog() {
        if (!isActivityAlive()) return;
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(currentPalette.pillBg);
        card.setRadius(dpToPx(24f));
        card.setCardElevation(0f);
        card.setStrokeWidth(dpToPx(1.5f));
        card.setStrokeColor(currentPalette.strokePrimary);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dpToPx(24), dpToPx(24), dpToPx(24), dpToPx(22));
        box.setMinimumWidth(dpToPx(300));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("About / Version Info");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);
        box.addView(tvTitle);

        TextView tvDetails = new TextView(this);
        tvDetails.setText("App Name: NexFile Media & File Manager\n"
                + "Package: com.ai.app.my\n"
                + "Version: 1.0 (Pro Build)\n"
                + "Developer: SAYEM_6T9\n"
                + "Active Mode: " + currentMode);
        tvDetails.setTextSize(13);
        tvDetails.setTextColor(currentPalette.textSecondary);
        tvDetails.setGravity(Gravity.CENTER);
        tvDetails.setPadding(0, dpToPx(14), 0, dpToPx(20));
        box.addView(tvDetails);

        MaterialButton btnOk = new MaterialButton(this);
        btnOk.setText("Close");
        btnOk.setBackgroundTintList(android.content.res.ColorStateList.valueOf(currentPalette.accentPrimary));
        btnOk.setTextColor(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg);
        btnOk.setTypeface(null, Typeface.BOLD);
        btnOk.setCornerRadius(dpToPx(20f));
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        box.addView(btnOk);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private View createPrivacyToggleRow() {
        MaterialCardView itemCard = new MaterialCardView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 0, dpToPx(8));
        itemCard.setLayoutParams(lp);
        itemCard.setCardBackgroundColor(currentPalette.cardBg);
        itemCard.setRadius(dpToPx(18f));
        itemCard.setCardElevation(0f);
        itemCard.setStrokeWidth(dpToPx(1f));
        itemCard.setStrokeColor(currentPalette.strokeSecondary);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(14));

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(22), dpToPx(22)));
        iv.setImageResource(android.R.drawable.ic_lock_lock);
        iv.setColorFilter(currentPalette.accentSecondary, PorterDuff.Mode.SRC_IN);

        LinearLayout textColBox = new LinearLayout(this);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginStart(dpToPx(12));
        textColBox.setLayoutParams(tLp);
        textColBox.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Privacy");
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);

        TextView tvSub = new TextView(this);
        tvSub.setText("Fingerprint lock on app launch");
        tvSub.setTextSize(11);
        tvSub.setTextColor(currentPalette.textSecondary);

        textColBox.addView(tvTitle);
        textColBox.addView(tvSub);

        final Switch swPrivacy = new Switch(this);
        SharedPreferences prefs = getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE);
        swPrivacy.setChecked(prefs.getBoolean(KEY_FINGERPRINT_ENABLED, false));

        swPrivacy.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_FINGERPRINT_ENABLED, isChecked)
                        .apply();
                unlockedInCurrentSession = !isChecked;
                Toast.makeText(
                        NexFileHomeActivity.this,
                        isChecked ? "Privacy Lock ON" : "Privacy Lock OFF",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        row.addView(iv);
        row.addView(textColBox);
        row.addView(swPrivacy);
        itemCard.addView(row);
        return itemCard;
    }

    private void openDirectQuickShare() {
        try {
            Intent qsIntent = new Intent();
            qsIntent.setClassName("com.google.android.gms", "com.google.android.gms.nearby.sharing.ReceiveSurfaceActivity");
            qsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(qsIntent);
            return;
        } catch (Exception ignored) {
        }

        try {
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("*/*");
            startActivity(Intent.createChooser(shareIntent, "Quick Share"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open Quick Share", Toast.LENGTH_SHORT).show();
        }
    }

    private ImageView findFirstImageViewInside(ViewGroup parent) {
        if (parent == null) return null;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof ImageView) return (ImageView) child;
            if (child instanceof ViewGroup) {
                ImageView found = findFirstImageViewInside((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void initViews() {
        drawerLayout = findViewById(R.id.drawerLayoutMain);
        leftDrawerPanel = findViewById(R.id.leftDrawerPanel);
        rootMainContent = findViewById(R.id.rootMainContent);
        nature3DLayer = findViewById(R.id.nature3DLayer);
        floatingNavPill = findViewById(R.id.floatingNavPill);

        tvSectionRecents = findViewById(R.id.tvSectionRecents);
        tvSectionCategories = findViewById(R.id.tvSectionCategories);
        tvSectionCollections = findViewById(R.id.tvSectionCollections);

        tvLabelDownloads = findViewById(R.id.tvLabelDownloads);
        tvLabelImages = findViewById(R.id.tvLabelImages);
        tvLabelVideos = findViewById(R.id.tvLabelVideos);
        tvLabelAudio = findViewById(R.id.tvLabelAudio);
        tvLabelExtra = findViewById(R.id.tvLabelExtra);
        tvLabelInternalStorage = findViewById(R.id.tvLabelInternalStorage);
        tvLabelStarred = findViewById(R.id.tvLabelStarred);
        tvLabelSafeFolder = findViewById(R.id.tvLabelSafeFolder);
        tvLabelQuickShare = findViewById(R.id.tvLabelQuickShare);

        tvSizeDownloads = findViewById(R.id.tvSizeDownloads);
        tvSizeImages = findViewById(R.id.tvSizeImages);
        tvSizeVideos = findViewById(R.id.tvSizeVideos);
        tvSizeAudio = findViewById(R.id.tvSizeAudio);
        tvSizeExtra = findViewById(R.id.tvSizeExtra);
        tvSizeInternalStorage = findViewById(R.id.tvSizeInternalStorage);

        cardCatDownloads = findViewById(R.id.cardCatDownloads);
        cardCatImages = findViewById(R.id.cardCatImages);
        cardCatVideos = findViewById(R.id.cardCatVideos);
        cardCatAudio = findViewById(R.id.cardCatAudio);
        cardCatExtra = findViewById(R.id.cardCatExtra);
        cardCatInternalStorage = findViewById(R.id.cardCatInternalStorage);

        ivCatDownloads = findFirstImageViewInside(cardCatDownloads);
        ivCatImages = findFirstImageViewInside(cardCatImages);
        ivCatVideos = findFirstImageViewInside(cardCatVideos);
        ivCatAudio = findFirstImageViewInside(cardCatAudio);
        ivCatExtra = findFirstImageViewInside(cardCatExtra);
        ivCatInternalStorage = findFirstImageViewInside(cardCatInternalStorage);

        cardColStarred = findViewById(R.id.cardColStarred);
        cardColSafeFolder = findViewById(R.id.cardColSafeFolder);

        ivColStarred = findFirstImageViewInside(cardColStarred);
        ivColSafeFolder = findFirstImageViewInside(cardColSafeFolder);

        cardSearchBar = findViewById(R.id.cardSearchBar);
        layoutRecentItems = findViewById(R.id.layoutRecentItems);
        btnQuickShareBottom = findViewById(R.id.btnQuickShareBottom);
        ivMenu = findViewById(R.id.ivMenu);
        ivSearchIcon = findViewById(R.id.ivSearchIcon);
        ivCollectionsMore = findViewById(R.id.ivCollectionsMore);
        ivNavQuickShare = findViewById(R.id.ivNavQuickShare);
        tvSeeAllRecents = findViewById(R.id.tvSeeAllRecents);
        etSearch = findViewById(R.id.etSearch);
    }

    private void openSearchWithQuery(String queryText) {
        Intent intent = new Intent(NexFileHomeActivity.this, SearchActivity.class);
        intent.putExtra("category", "Search");
        if (queryText != null && !queryText.trim().isEmpty()) {
            intent.putExtra("query", queryText.trim());
        }
        startActivity(intent);
    }

    private void setDynamicClick(View view, final String activityName, final String title) {
        if (view != null) {
            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openDynamicActivity(activityName, title);
                }
            });
        }
    }

    private void setupClickListeners() {
        setDynamicClick(cardCatVideos, "VideosActivity", "Videos");
        setDynamicClick(cardCatAudio, "AudioActivity", "Audio");
        setDynamicClick(cardCatImages, "ImagesActivity", "Images");
        setDynamicClick(cardCatDownloads, "DownloadsActivity", "Downloads");
        setDynamicClick(cardCatExtra, "ExtraActivity", "Extra");
        setDynamicClick(cardCatInternalStorage, "InternalStorageActivity", "Internal Storage");

        setDynamicClick(cardColStarred, "StarredActivity", "Starred");
        setDynamicClick(cardColSafeFolder, "SafeFolderActivity", "Safe Folder");
        setDynamicClick(tvSeeAllRecents, "RecentsActivity", "Recents");

        if (ivMenu != null) {
            ivMenu.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (drawerLayout != null && leftDrawerPanel != null) {
                        buildLeftDrawerContent();
                        drawerLayout.openDrawer(Gravity.START);
                    } else {
                        openDynamicActivity("MenuActivity", "Menu");
                    }
                }
            });
        }

        View.OnClickListener goSearchListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String q = etSearch != null ? etSearch.getText().toString() : "";
                openSearchWithQuery(q);
            }
        };

        if (cardSearchBar != null) cardSearchBar.setOnClickListener(goSearchListener);
        if (etSearch != null) {
            etSearch.setOnClickListener(goSearchListener);
            etSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                    if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                        openSearchWithQuery(v.getText().toString());
                        return true;
                    }
                    return false;
                }
            });
        }
        if (ivSearchIcon != null) ivSearchIcon.setOnClickListener(goSearchListener);

        View.OnClickListener quickShareClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDirectQuickShare();
            }
        };
        if (btnQuickShareBottom != null) btnQuickShareBottom.setOnClickListener(quickShareClick);
        if (ivNavQuickShare != null) ivNavQuickShare.setOnClickListener(quickShareClick);

        if (ivCollectionsMore != null) {
            ivCollectionsMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(NexFileHomeActivity.this, v);
                    popup.getMenu().add("Refresh storage");
                    popup.getMenu().add("Open Safe Folder");
                    popup.getMenu().add("Open Starred");
                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem item) {
                            String t = item.getTitle().toString();
                            if ("Refresh storage".equals(t)) {
                                calculateAllStorageSizes();
                                loadTopRecentFiles();
                                Toast.makeText(NexFileHomeActivity.this, "Refreshed", Toast.LENGTH_SHORT).show();
                            } else if ("Open Safe Folder".equals(t)) {
                                openDynamicActivity("SafeFolderActivity", "Safe Folder");
                            } else if ("Open Starred".equals(t)) {
                                openDynamicActivity("StarredActivity", "Starred");
                            }
                            return true;
                        }
                    });
                    popup.show();
                }
            });
        }
    }

    private void loadTopRecentFiles() {
        if (bgExecutor.isShutdown()) return;
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final List<RecentPreviewItem> found = new ArrayList<>();
                Set<String> seen = new HashSet<>();

                try {
                    Uri uri = MediaStore.Files.getContentUri("external");
                    String[] proj = {MediaStore.Files.FileColumns.DATA};
                    String sort = MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC";

                    try (Cursor c = getContentResolver().query(uri, proj, null, null, sort)) {
                        if (c != null) {
                            int dCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA);
                            while (c.moveToNext() && found.size() < 8) {
                                String p = c.getString(dCol);
                                if (p != null && !seen.contains(p)) {
                                    File f = new File(p);
                                    if (f.exists() && f.isFile() && !f.isHidden() && !isIgnoredCacheOrConfigPath(p)) {
                                        String detected = detectAllowedRecentType(f.getName());
                                        if (detected != null) {
                                            seen.add(p);
                                            found.add(new RecentPreviewItem(f, detected));
                                        }
                                    }
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {
                }

                Collections.sort(found, new Comparator<RecentPreviewItem>() {
                    @Override
                    public int compare(RecentPreviewItem o1, RecentPreviewItem o2) {
                        return Long.compare(o2.lastMod, o1.lastMod);
                    }
                });

                final List<RecentPreviewItem> topEight = new ArrayList<>(found.subList(0, Math.min(8, found.size())));

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isActivityAlive()) return;
                        recentCardsList = topEight;
                        renderRecentCards();
                    }
                });
            }
        });
    }

    private boolean isIgnoredCacheOrConfigPath(String path) {
        String lower = path.toLowerCase(Locale.US);
        return lower.contains("/cache/")
                || lower.contains("/.cache/")
                || lower.contains("/config/")
                || lower.contains("/.config/")
                || lower.contains("/android/data/");
    }

    private String detectAllowedRecentType(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm")) {
            return "Video";
        }
        if (lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".wav") || lower.endsWith(".aac") || lower.endsWith(".ogg")) {
            return "Audio";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif")) {
            return "Image";
        }
        if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            return "HTML";
        }
        if (lower.endsWith(".java")) {
            return "Java";
        }
        return null;
    }

    private void renderRecentCards() {
        if (layoutRecentItems == null || !isActivityAlive()) return;
        layoutRecentItems.removeAllViews();

        int idx = 0;
        for (final RecentPreviewItem item : recentCardsList) {
            boolean useSecondary = (idx % 2 == 0);
            int accent = useSecondary ? currentPalette.accentSecondary : currentPalette.accentPrimary;
            int stroke = useSecondary ? currentPalette.strokeSecondary : currentPalette.strokePrimary;

            MaterialCardView card = new MaterialCardView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dpToPx(165), dpToPx(205));
            lp.setMarginEnd(dpToPx(12));
            card.setLayoutParams(lp);
            card.setRadius(dpToPx(22f));
            card.setCardBackgroundColor(currentPalette.cardBg);
            card.setCardElevation(0f);
            card.setStrokeWidth(dpToPx(1.2f));
            card.setStrokeColor(stroke);
            card.setClickable(true);
            card.setFocusable(true);

            RelativeLayout rel = new RelativeLayout(this);
            rel.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            final ImageView ivThumb = new ImageView(this);
            ivThumb.setLayoutParams(new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ivThumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            ivThumb.setPadding(dpToPx(36), dpToPx(36), dpToPx(36), dpToPx(36));

            if ("Video".equals(item.type)) {
                ivThumb.setImageResource(R.drawable.ic_video);
                ivThumb.setColorFilter(currentPalette.iconVideos, PorterDuff.Mode.SRC_IN);
            } else if ("Audio".equals(item.type)) {
                ivThumb.setImageResource(R.drawable.ic_audio);
                ivThumb.setColorFilter(currentPalette.iconAudio, PorterDuff.Mode.SRC_IN);
            } else if ("Image".equals(item.type)) {
                ivThumb.setImageResource(R.drawable.ic_image);
                ivThumb.setColorFilter(currentPalette.iconImages, PorterDuff.Mode.SRC_IN);
            } else {
                ivThumb.setImageResource(R.drawable.ic_file_doc);
                ivThumb.setColorFilter(currentPalette.iconExtra, PorterDuff.Mode.SRC_IN);
            }

            loadRecentCardThumb(item, ivThumb);

            ImageView ivMore = new ImageView(this);
            RelativeLayout.LayoutParams moreLp = new RelativeLayout.LayoutParams(dpToPx(34), dpToPx(34));
            moreLp.addRule(RelativeLayout.ALIGN_PARENT_END);
            moreLp.setMargins(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8));
            ivMore.setLayoutParams(moreLp);
            ivMore.setPadding(dpToPx(6), dpToPx(6), dpToPx(6), dpToPx(6));
            ivMore.setImageResource(R.drawable.ic_more_vert);
            ivMore.setColorFilter(accent, PorterDuff.Mode.SRC_IN);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(currentPalette.pillBg);
            badgeBg.setCornerRadius(dpToPx(17f));
            badgeBg.setStroke(dpToPx(1f), stroke);
            ivMore.setBackground(badgeBg);

            ivMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(NexFileHomeActivity.this, v);
                    popup.getMenu().add("Rename");
                    popup.getMenu().add("Move to Safe folder");
                    popup.getMenu().add("Delete");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem menuItem) {
                            String ch = menuItem.getTitle().toString();
                            if (ch.equals("Rename")) {
                                showRecentRenameDialog(item);
                            } else if (ch.equals("Move to Safe folder")) {
                                moveRecentToSafe(item);
                            } else if (ch.equals("Delete")) {
                                showRecentDeleteDialog(item);
                            }
                            return true;
                        }
                    });
                    popup.show();
                }
            });

            LinearLayout bottomBar = new LinearLayout(this);
            RelativeLayout.LayoutParams botLp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            botLp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            bottomBar.setLayoutParams(botLp);
            bottomBar.setOrientation(LinearLayout.VERTICAL);
            bottomBar.setBackgroundColor(currentPalette.drawerBg);
            bottomBar.setPadding(dpToPx(10), dpToPx(8), dpToPx(10), dpToPx(8));

            TextView tvTitle = new TextView(this);
            tvTitle.setText(item.name);
            tvTitle.setTextColor(currentPalette.textPrimary);
            tvTitle.setTextSize(12);
            tvTitle.setTypeface(null, Typeface.BOLD);
            tvTitle.setMaxLines(1);
            tvTitle.setEllipsize(TextUtils.TruncateAt.END);

            TextView tvSub = new TextView(this);
            tvSub.setText(item.type + " • " + formatFileSize(item.size));
            tvSub.setTextColor(accent);
            tvSub.setTextSize(10);

            bottomBar.addView(tvTitle);
            bottomBar.addView(tvSub);

            rel.addView(ivThumb);
            rel.addView(ivMore);
            rel.addView(bottomBar);
            card.addView(rel);

            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openRecentCardItem(item);
                }
            });

            layoutRecentItems.addView(card);
            idx++;
        }
    }

    private void loadRecentCardThumb(final RecentPreviewItem item, final ImageView iv) {
        if (!"Image".equals(item.type) && !"Video".equals(item.type)) return;

        Bitmap cached = thumbCache.get(item.path);
        if (cached != null && !cached.isRecycled()) {
            iv.clearColorFilter();
            iv.setPadding(0, 0, 0, 0);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(cached);
            return;
        }

        if (bgExecutor.isShutdown()) return;
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                if ("Image".equals(item.type)) {
                    bmp = decodeSampledBitmapFromFile(item.path, 320, 320);
                } else if ("Video".equals(item.type)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        try {
                            bmp = ThumbnailUtils.createVideoThumbnail(item.file, new Size(240, 240), null);
                        } catch (Exception ignored) {
                        }
                    }
                    if (bmp == null) {
                        bmp = ThumbnailUtils.createVideoThumbnail(item.path, MediaStore.Video.Thumbnails.MINI_KIND);
                    }
                }
                if (bmp != null) {
                    thumbCache.put(item.path, bmp);
                    final Bitmap finalBmp = bmp;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isActivityAlive()) return;
                            iv.clearColorFilter();
                            iv.setPadding(0, 0, 0, 0);
                            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            iv.setImageBitmap(finalBmp);
                        }
                    });
                }
            }
        });
    }

    private Uri getSafeContentUri(File file) {
        try {
            return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
        } catch (Exception e) {
            return Uri.fromFile(file);
        }
    }

    private void openRecentCardItem(RecentPreviewItem item) {
        Uri safeUri = getSafeContentUri(item.file);

        if ("Video".equals(item.type)) {
            List<VideoPlayerActivity.VideoItem> list = new ArrayList<>();
            list.add(new VideoPlayerActivity.VideoItem(item.name, item.path, safeUri));
            VideoPlayerActivity.activePlaylist = list;
            VideoPlayerActivity.currentVideoIndex = 0;
            VideoPlayerActivity.playlistSourceName = "Recents";
            startActivity(new Intent(this, VideoPlayerActivity.class));
            return;
        }

        if ("Audio".equals(item.type)) {
            startService(new Intent(this, Music2Service.class));
            List<Music2Service.TrackItem> tracks = new ArrayList<>();
            int targetIdx = 0;
            for (RecentPreviewItem r : recentCardsList) {
                if ("Audio".equals(r.type)) {
                    if (r.path.equals(item.path)) targetIdx = tracks.size();
                    String cleanTitle = r.name.replaceFirst("[.][^.]+$", "");
                    tracks.add(new Music2Service.TrackItem(cleanTitle, "Recents", r.path, getSafeContentUri(r.file), 0, r.size));
                }
            }
            if (tracks.isEmpty()) {
                String cleanTitle = item.name.replaceFirst("[.][^.]+$", "");
                tracks.add(new Music2Service.TrackItem(cleanTitle, "Recents", item.path, safeUri, 0, item.size));
                targetIdx = 0;
            }
            Music2Service.queueList.clear();
            Music2Service.queueList.addAll(tracks);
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

        if ("Image".equals(item.type)) {
            List<ImageViewerActivity.ImageItem> list = new ArrayList<>();
            list.add(new ImageViewerActivity.ImageItem(item.name, item.path, safeUri, item.size, item.lastMod));
            ImageViewerActivity.activeImageList = list;
            ImageViewerActivity.currentImageIndex = 0;
            ImageViewerActivity.imageSourceName = "Recents";
            startActivity(new Intent(this, ImageViewerActivity.class));
            return;
        }

        try {
            Intent in = new Intent(Intent.ACTION_VIEW);
            in.setDataAndType(safeUri, "*/*");
            in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(Intent.createChooser(in, "Open file"));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open file", Toast.LENGTH_SHORT).show();
        }
    }

    private void showRecentRenameDialog(final RecentPreviewItem item) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(currentPalette.pillBg);
        card.setRadius(dpToPx(22f));
        card.setCardElevation(0f);
        card.setStrokeWidth(dpToPx(1.2f));
        card.setStrokeColor(currentPalette.strokePrimary);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpToPx(20), dpToPx(18), dpToPx(20), dpToPx(18));
        box.setMinimumWidth(dpToPx(300));

        TextView tv = new TextView(this);
        tv.setText("Rename File");
        tv.setTextSize(17);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(currentPalette.textPrimary);
        box.addView(tv);

        final EditText et = new EditText(this);
        et.setText(item.name);
        et.setTextColor(currentPalette.accentPrimary);
        et.setPadding(dpToPx(10), dpToPx(8), dpToPx(10), dpToPx(8));
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.setMargins(0, dpToPx(8), 0, dpToPx(12));
        et.setLayoutParams(etLp);
        box.addView(et);

        MaterialButton btnSave = new MaterialButton(this);
        btnSave.setText("Rename");
        btnSave.setBackgroundTintList(android.content.res.ColorStateList.valueOf(currentPalette.accentPrimary));
        btnSave.setTextColor(currentPalette.isLightSurface ? Color.WHITE : currentPalette.screenBg);
        btnSave.setTypeface(null, Typeface.BOLD);
        btnSave.setCornerRadius(dpToPx(16f));
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String newName = et.getText().toString().trim();
                if (!newName.isEmpty() && item.file.getParentFile() != null) {
                    File dest = new File(item.file.getParentFile(), newName);
                    if (item.file.renameTo(dest)) {
                        thumbCache.remove(item.path);
                        MediaScannerConnection.scanFile(NexFileHomeActivity.this, new String[]{item.path, dest.getAbsolutePath()}, null, null);
                        dlg.dismiss();
                        loadTopRecentFiles();
                        Toast.makeText(NexFileHomeActivity.this, "Renamed!", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        box.addView(btnSave);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private void moveRecentToSafe(final RecentPreviewItem item) {
        if (bgExecutor.isShutdown()) return;
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    File safeDir = new File(getFilesDir(), ".SafeVault");
                    if (!safeDir.exists()) safeDir.mkdirs();
                    File dest = new File(safeDir, System.currentTimeMillis() + "_" + item.name);

                    try (InputStream in = new FileInputStream(item.file);
                         OutputStream out = new FileOutputStream(dest)) {
                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                    }

                    item.file.delete();
                    thumbCache.remove(item.path);
                    MediaScannerConnection.scanFile(NexFileHomeActivity.this, new String[]{item.path}, null, null);

                    SharedPreferences vp = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                    Set<String> set = new HashSet<>(vp.getStringSet("vault_items", new HashSet<String>()));
                    set.add(dest.getAbsolutePath() + "|" + item.name + "|" + item.type + "|0|" + item.size);
                    vp.edit().putStringSet("vault_items", set).apply();

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isActivityAlive()) return;
                            loadTopRecentFiles();
                            calculateAllStorageSizes();
                            Toast.makeText(NexFileHomeActivity.this, "Moved to Safe folder!", Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void showRecentDeleteDialog(final RecentPreviewItem item) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(currentPalette.pillBg);
        card.setRadius(dpToPx(22f));
        card.setCardElevation(0f);
        card.setStrokeWidth(dpToPx(1.2f));
        card.setStrokeColor(Color.parseColor("#FF3B5C"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dpToPx(20), dpToPx(18), dpToPx(20), dpToPx(18));
        box.setMinimumWidth(dpToPx(300));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Delete Permanently?");
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(currentPalette.textPrimary);
        box.addView(tvTitle);

        TextView tvMsg = new TextView(this);
        tvMsg.setText(item.name + "\n\nThis file will be permanently deleted.");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(currentPalette.textSecondary);
        tvMsg.setPadding(0, dpToPx(8), 0, dpToPx(12));
        box.addView(tvMsg);

        MaterialButton btnDel = new MaterialButton(this);
        btnDel.setText("Delete");
        btnDel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#FF3B5C")));
        btnDel.setTextColor(Color.WHITE);
        btnDel.setTypeface(null, Typeface.BOLD);
        btnDel.setCornerRadius(dpToPx(16f));
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (item.file.delete()) {
                    thumbCache.remove(item.path);
                    MediaScannerConnection.scanFile(NexFileHomeActivity.this, new String[]{item.path}, null, null);
                    dlg.dismiss();
                    loadTopRecentFiles();
                    calculateAllStorageSizes();
                    Toast.makeText(NexFileHomeActivity.this, "Deleted!", Toast.LENGTH_SHORT).show();
                }
            }
        });
        box.addView(btnDel);

        card.addView(box);
        dlg.setContentView(card);
        dlg.show();
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private int dpToPx(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void openDynamicActivity(String activityClassName, String title) {
        try {
            String fullClassName = getPackageName() + "." + activityClassName;
            Class<?> targetClass = Class.forName(fullClassName);
            Intent intent = new Intent(NexFileHomeActivity.this, targetClass);
            intent.putExtra("category", title);
            startActivity(intent);
        } catch (ClassNotFoundException e) {
            Toast.makeText(this, title + " screen is not created yet", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open " + title, Toast.LENGTH_SHORT).show();
        }
    }

    private void checkStoragePermissions() {
        List<String> permissions = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED)
                permissions.add(Manifest.permission.READ_MEDIA_VIDEO);
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED)
                permissions.add(Manifest.permission.READ_MEDIA_AUDIO);
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED)
                permissions.add(Manifest.permission.READ_MEDIA_IMAGES);
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }

        if (!permissions.isEmpty()) {
            ActivityCompat.requestPermissions(this, permissions.toArray(new String[0]), PERMISSION_CODE);
        } else {
            requestManageAllFilesIfNeeded();
        }
    }

    private void requestManageAllFilesIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                Toast.makeText(this, "Allow 'Manage all files' for full file access", Toast.LENGTH_LONG).show();
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivityForResult(intent, MANAGE_STORAGE_CODE);
                return;
            } catch (Exception ignored) {
            }
        }
        isInitialLoadDone = true;
        calculateAllStorageSizes();
        loadTopRecentFiles();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_CODE) {
            requestManageAllFilesIfNeeded();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_CUSTOM_BG_CODE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri pickedUri = data.getData();
            String savedLocalPath = copyPickedUriToLocalBg(pickedUri);
            getSharedPreferences(APP_SETTINGS_PREF, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CUSTOM_IMAGE_URI, pickedUri.toString())
                    .putString(KEY_UI_MODE, MODE_CUSTOM)
                    .apply();
            syncGlobalThemePrefs(MODE_CUSTOM, savedLocalPath);
            if (ivCustomBg != null) {
                Bitmap sampled = savedLocalPath != null && !savedLocalPath.isEmpty()
                        ? decodeSampledBitmapFromFile(savedLocalPath, 1080, 1920)
                        : decodeSampledBitmapFromUri(pickedUri, 1080, 1920);
                if (sampled != null) {
                    ivCustomBg.setImageBitmap(sampled);
                }
            }
            applyActiveModeTheme(MODE_CUSTOM);
            buildLeftDrawerContent();
            Toast.makeText(this, "Custom background applied!", Toast.LENGTH_SHORT).show();
            return;
        }

        if (requestCode == MANAGE_STORAGE_CODE) {
            isInitialLoadDone = true;
            calculateAllStorageSizes();
            loadTopRecentFiles();
        }
    }

    private String copyPickedUriToLocalBg(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return "";
            File outFile = new File(getFilesDir(), "custom_theme_bg.jpg");
            try (OutputStream out = new FileOutputStream(outFile)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
            }
            return outFile.getAbsolutePath();
        } catch (Exception ignored) {
            return "";
        }
    }

    private void calculateAllStorageSizes() {
        if (bgExecutor.isShutdown()) return;
        bgExecutor.execute(new Runnable() {
            @Override
            public void run() {
                final long videoBytes = getMediaStoreSize(MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
                final long audioBytes = getMediaStoreSize(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
                final long imageBytes = getMediaStoreSize(MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                final long downloadBytes = getFolderSize(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
                final String freeStorageText = getFreeInternalStorageText();

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isActivityAlive()) return;
                        if (tvSizeVideos != null) tvSizeVideos.setText(formatFileSize(videoBytes));
                        if (tvSizeAudio != null) tvSizeAudio.setText(formatFileSize(audioBytes));
                        if (tvSizeImages != null) tvSizeImages.setText(formatFileSize(imageBytes));
                        if (tvSizeDownloads != null) tvSizeDownloads.setText(formatFileSize(downloadBytes));
                        if (tvSizeExtra != null) tvSizeExtra.setText("Tools & More");
                        if (tvSizeInternalStorage != null) tvSizeInternalStorage.setText(freeStorageText);
                    }
                });
            }
        });
    }

    private String getFreeInternalStorageText() {
        try {
            File path = Environment.getExternalStorageDirectory();
            StatFs statFs = new StatFs(path.getPath());
            long availableBytes;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
                availableBytes = statFs.getAvailableBytes();
            } else {
                availableBytes = (long) statFs.getAvailableBlocks() * (long) statFs.getBlockSize();
            }
            return formatFileSize(availableBytes) + " free";
        } catch (Exception e) {
            return "Free storage";
        }
    }

    private long getMediaStoreSize(Uri uri) {
        long totalSize = 0;
        String[] projection = {MediaStore.MediaColumns.SIZE};
        try (Cursor cursor = getContentResolver().query(uri, projection, null, null, null)) {
            if (cursor != null) {
                int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
                while (cursor.moveToNext()) {
                    totalSize += cursor.getLong(sizeCol);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return totalSize;
    }

    private long getFolderSize(File folder) {
        long length = 0;
        if (folder != null && folder.exists() && folder.isDirectory()) {
            File[] files = folder.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isFile()) {
                        length += file.length();
                    } else {
                        length += getFolderSize(file);
                    }
                }
            }
        }
        return length;
    }

    private String formatFileSize(long size) {
        if (size <= 0) return "0 MB";
        double kb = size / 1024.0;
        double mb = kb / 1024.0;
        double gb = mb / 1024.0;
        if (gb >= 1.0) {
            return String.format(Locale.getDefault(), "%.2f GB", gb);
        } else {
            return String.format(Locale.getDefault(), "%.1f MB", mb);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        saveWelcomeCountdownState();
        if (nature3DView != null) {
            nature3DView.stopLoop();
        }
        if (butterfly3DView != null) {
            butterfly3DView.stopLoop();
        }
        if (mediaContentObserver != null) {
            try {
                getContentResolver().unregisterContentObserver(mediaContentObserver);
            } catch (Exception ignored) {
            }
        }
        thumbCache.evictAll();
        mainHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
    }


    @Override
    public boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult) {
        if ("back".equals(cmd)) {
            finish();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Liya Baby-তে ফিরে আসা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            String name = intent != null ? intent.getStringExtra("item_name") : "";
            String lower = name != null ? name.toLowerCase(Locale.US) : "";
            Class<?> target = null;
            if (lower.contains("download")) target = DownloadsActivity.class;
            else if (lower.contains("audio") || lower.contains("music")) target = AudioActivity.class;
            else if (lower.contains("video")) target = VideosActivity.class;
            else if (lower.contains("image") || lower.contains("photo")) target = ImagesActivity.class;
            else if (lower.contains("star") || lower.contains("fav")) target = StarredActivity.class;
            else if (lower.contains("safe") || lower.contains("vault")) target = SafeFolderActivity.class;
            else if (lower.contains("recent")) target = RecentsActivity.class;
            else if (lower.contains("internal") || lower.contains("storage")) target = InternalStorageActivity.class;
            else if (lower.contains("share") || lower.contains("extra")) target = ExtraActivity.class;
            if (target != null) {
                startActivity(new Intent(this, target));
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), name + " খোলা হয়েছে।", speakResult);
                return true;
            }
        }
        if ("scroll".equals(cmd)) {
            View root = findViewById(android.R.id.content);
            if (root != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                int dy = "up".equalsIgnoreCase(dir) ? -500 : 500;
                root.scrollBy(0, dy);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        return "বর্তমানে NexFile হোম ড্যাশবোর্ড খোলা আছে। এখানে Downloads, Images, Videos, Audio, Internal Storage, Starred, Recents, Safe Folder এবং Quick Share সেকশন রয়েছে।";
    }

}