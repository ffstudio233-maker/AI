package com.ai.app.my;

import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.MediaScannerConnection;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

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

public class SafeFolderActivity extends AppCompatActivity implements NexFileCommandBus.DirectUiController {

    private static final int INTENT_AUTHENTICATE_REQUEST_CODE = 2001;
    private static final int COLOR_VAULT_ACCENT = Color.parseColor("#38BDF8");
    private static final int COLOR_VAULT_DANGER = Color.parseColor("#F87171");

    // Biometric / Device Credential Lock Views
    private RelativeLayout layoutBiometricLockScreen, layoutVaultContent;
    private TextView txtStatus;

    private CancellationSignal cancellationSignal;
    private boolean isPromptShowing = false;
    private boolean isAuthenticating = false;
    private boolean isVaultUnlocked = false;

    private boolean doubleBackToExitPressedOnce = false;
    private final Handler backHandler = new Handler(Looper.getMainLooper());
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService artExecutor = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> artCache = new LruCache<String, Bitmap>(60);

    // Vault Content Views
    private LinearLayout layoutVaultNormalBar, layoutVaultSelectionBar, layoutEmptyVault;
    private TextView tvVaultCount, tvVaultSelectedCount, tvVaultBanner;
    private RecyclerView recyclerVault;
    private MaterialCardView cardVaultBanner;

    // Mini Player Views (Video)
    private MaterialCardView vaultMiniPlayerCard, cardVaultMiniPlayPause;
    private ImageView ivVaultMiniThumb, ivVaultMiniPrev, ivVaultMiniPlayPause, ivVaultMiniNext;
    private TextView tvVaultMiniTitle, tvVaultMiniSubtitle;

    private List<VaultItem> vaultList = new ArrayList<VaultItem>();
    private List<VaultItem> playableMediaList = new ArrayList<VaultItem>();
    private Set<VaultItem> selectedVaultItems = new HashSet<VaultItem>();
    private boolean isSelectionMode = false;
    private VaultAdapter adapter;

    private MediaPlayer vaultMediaPlayer;
    private int currentPlayableIndex = -1;

    // Full Screen Video Player Controls
    private SeekBar fullMediaSeekBar;
    private TextView tvFullMediaCurTime, tvFullMediaTotTime;
    private ImageView ivFullMediaPlayPause;

    private final Runnable hideVaultBannerRunnable = new Runnable() {
        @Override
        public void run() {
            if (cardVaultBanner != null) cardVaultBanner.setVisibility(View.GONE);
        }
    };

    static class WaveProgressView extends View {
        private int progressPercent = 0;
        private int activeColor = COLOR_VAULT_ACCENT;
        private int trackColor = Color.parseColor("#334155");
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
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);

        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.parseColor("#020617"));
        }

        setContentView(R.layout.safe_folder);
        if (getSupportActionBar() != null) getSupportActionBar().hide();

        startService(new Intent(this, Music2Service.class));
        initLockViews();
        initVaultViews();
        attachVaultBanner();
    }

    private void attachVaultBanner() {
        ViewGroup contentParent = (ViewGroup) findViewById(android.R.id.content);
        if (contentParent == null || contentParent.getChildCount() == 0) return;
        View rootChild = contentParent.getChildAt(0);
        if (!(rootChild instanceof RelativeLayout)) return;
        RelativeLayout relRoot = (RelativeLayout) rootChild;

        cardVaultBanner = new MaterialCardView(this);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.setMargins(36, 0, 36, 44);
        cardVaultBanner.setLayoutParams(lp);
        cardVaultBanner.setRadius(24f);
        cardVaultBanner.setCardElevation(8f);
        cardVaultBanner.setCardBackgroundColor(Color.parseColor("#1E293B"));
        cardVaultBanner.setVisibility(View.GONE);

        tvVaultBanner = new TextView(this);
        tvVaultBanner.setTextColor(Color.WHITE);
        tvVaultBanner.setTextSize(13);
        tvVaultBanner.setTypeface(null, Typeface.BOLD);
        tvVaultBanner.setPadding(36, 22, 36, 22);
        cardVaultBanner.addView(tvVaultBanner);

        relRoot.addView(cardVaultBanner);
    }

    private void showVaultBanner(String text) {
        if (cardVaultBanner == null || tvVaultBanner == null) {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            return;
        }
        tvVaultBanner.setText(text);
        cardVaultBanner.setVisibility(View.VISIBLE);
        cardVaultBanner.removeCallbacks(hideVaultBannerRunnable);
        cardVaultBanner.postDelayed(hideVaultBannerRunnable, 2800);
    }

    private Dialog createDarkVaultDialog() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        return dlg;
    }

    private LinearLayout createDarkVaultDialogBox(Dialog dlg, String title) {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.parseColor("#181C2E"));
        card.setRadius(52f);
        card.setCardElevation(14f);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(52, 44, 52, 40);
        box.setMinimumWidth(820);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.WHITE);
        box.addView(tvTitle);

        card.addView(box);
        dlg.setContentView(card);
        return box;
    }

    private void initLockViews() {
        layoutBiometricLockScreen = findViewById(R.id.layoutBiometricLockScreen);
        layoutVaultContent = findViewById(R.id.layoutVaultContent);
        txtStatus = findViewById(R.id.txtStatus);

        View iconContainer = findViewById(R.id.iconContainer);
        if (iconContainer != null) {
            startPulseAnimation(iconContainer);
        }

        View rootLayout = findViewById(R.id.rootLayout);
        if (rootLayout != null) {
            rootLayout.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!isVaultUnlocked && !isPromptShowing && !isAuthenticating) {
                        showBiometricPromptNative();
                    }
                }
            });
        }

        findViewById(R.id.btnTapToUnlock).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isVaultUnlocked && !isPromptShowing && !isAuthenticating) {
                    showBiometricPromptNative();
                }
            }
        });

        findViewById(R.id.ivLockBack).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lockVaultAndExit();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        NexFileCommandBus.ensureRegistered(this);
        NexFileCommandBus.setActiveActivity(this);
        if (!isVaultUnlocked && !isAuthenticating) {
            showBiometricPromptNative();
        } else if (isVaultUnlocked) {
            loadVaultFiles();
        }
    }

    private void showBiometricPromptNative() {
        if (isPromptShowing || isVaultUnlocked) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            cancellationSignal = new CancellationSignal();
            BiometricPrompt biometricPrompt = new BiometricPrompt.Builder(this)
                    .setTitle("Safe Folder Lock")
                    .setSubtitle("Authenticate using Fingerprint or Phone Credentials")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build();

            isPromptShowing = true;
            if (txtStatus != null) txtStatus.setText("Confirm fingerprint or PIN/Pattern to continue");

            biometricPrompt.authenticate(cancellationSignal, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    isPromptShowing = false;
                    showVaultBanner("Unlocked Successfully!");
                    proceedToVault();
                }

                @Override
                public void onAuthenticationFailed() {
                    super.onAuthenticationFailed();
                    if (txtStatus != null) txtStatus.setText("Authentication Failed! Tap screen to retry");
                    Toast.makeText(SafeFolderActivity.this, "Authentication Failed!", Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    super.onAuthenticationError(errorCode, errString);
                    isPromptShowing = false;
                    if (txtStatus != null) txtStatus.setText("Tap anywhere on screen to authenticate");
                }
            });

        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cancellationSignal = new CancellationSignal();
            BiometricPrompt biometricPrompt = new BiometricPrompt.Builder(this)
                    .setTitle("Safe Folder Lock")
                    .setSubtitle("Confirm fingerprint to continue")
                    .setNegativeButton("Use Pattern/PIN", getMainExecutor(), new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            isPromptShowing = false;
                            openDeviceCredentials();
                        }
                    })
                    .build();

            isPromptShowing = true;
            biometricPrompt.authenticate(cancellationSignal, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    super.onAuthenticationSucceeded(result);
                    isPromptShowing = false;
                    showVaultBanner("Unlocked Successfully!");
                    proceedToVault();
                }

                @Override
                public void onAuthenticationFailed() {
                    super.onAuthenticationFailed();
                    Toast.makeText(SafeFolderActivity.this, "Fingerprint Not Recognized!", Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    super.onAuthenticationError(errorCode, errString);
                    isPromptShowing = false;
                }
            });
        } else {
            openDeviceCredentials();
        }
    }

    private void openDeviceCredentials() {
        KeyguardManager keyguardManager = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (keyguardManager != null && keyguardManager.isKeyguardSecure()) {
            Intent intent = keyguardManager.createConfirmDeviceCredentialIntent("Safe Folder Lock", "Confirm your PIN/Pattern to unlock");
            if (intent != null) {
                isAuthenticating = true;
                startActivityForResult(intent, INTENT_AUTHENTICATE_REQUEST_CODE);
            } else {
                proceedToVault();
            }
        } else {
            proceedToVault();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == INTENT_AUTHENTICATE_REQUEST_CODE) {
            isAuthenticating = false;
            if (resultCode == RESULT_OK) {
                showVaultBanner("Unlocked Successfully!");
                proceedToVault();
            } else if (txtStatus != null) {
                txtStatus.setText("Tap anywhere on screen to authenticate");
            }
        }
    }

    private void startPulseAnimation(View view) {
        ScaleAnimation animation = new ScaleAnimation(
                1.0f, 1.08f, 1.0f, 1.08f,
                Animation.RELATIVE_TO_SELF, 0.5f,
                Animation.RELATIVE_TO_SELF, 0.5f
        );
        animation.setDuration(1000);
        animation.setRepeatCount(Animation.INFINITE);
        animation.setRepeatMode(Animation.REVERSE);
        view.startAnimation(animation);
    }

    private void proceedToVault() {
        isVaultUnlocked = true;
        layoutBiometricLockScreen.setVisibility(View.GONE);
        layoutVaultContent.setVisibility(View.VISIBLE);
        loadVaultFiles();
    }

    private void lockVaultScreen() {
        stopVaultPlayer();
        if (Music2Service.mediaPlayer != null && Music2Service.mediaPlayer.isPlaying() && Music2Service.instance != null) {
            Music2Service.instance.togglePlayPause();
        }
        exitSelectionMode();
        isVaultUnlocked = false;
        layoutVaultContent.setVisibility(View.GONE);
        layoutBiometricLockScreen.setVisibility(View.VISIBLE);
        if (txtStatus != null) txtStatus.setText("Tap anywhere on screen to authenticate");
    }

    private void lockVaultAndExit() {
        lockVaultScreen();
        finish();
    }

    private void initVaultViews() {
        layoutVaultNormalBar = findViewById(R.id.layoutVaultNormalBar);
        layoutVaultSelectionBar = findViewById(R.id.layoutVaultSelectionBar);
        layoutEmptyVault = findViewById(R.id.layoutEmptyVault);

        tvVaultCount = findViewById(R.id.tvVaultCount);
        tvVaultSelectedCount = findViewById(R.id.tvVaultSelectedCount);

        vaultMiniPlayerCard = findViewById(R.id.vaultMiniPlayerCard);
        cardVaultMiniPlayPause = findViewById(R.id.cardVaultMiniPlayPause);
        ivVaultMiniThumb = findViewById(R.id.ivVaultMiniThumb);
        ivVaultMiniPrev = findViewById(R.id.ivVaultMiniPrev);
        ivVaultMiniPlayPause = findViewById(R.id.ivVaultMiniPlayPause);
        ivVaultMiniNext = findViewById(R.id.ivVaultMiniNext);
        tvVaultMiniTitle = findViewById(R.id.tvVaultMiniTitle);
        tvVaultMiniSubtitle = findViewById(R.id.tvVaultMiniSubtitle);
        tvVaultMiniTitle.setSelected(true);

        recyclerVault = findViewById(R.id.recyclerVault);
        recyclerVault.setLayoutManager(new LinearLayoutManager(this));
        adapter = new VaultAdapter();
        recyclerVault.setAdapter(adapter);

        findViewById(R.id.ivVaultBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { lockVaultAndExit(); }
        });

        findViewById(R.id.ivVaultLockNow).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                lockVaultScreen();
                showBiometricPromptNative();
            }
        });

        findViewById(R.id.ivCloseVaultSelection).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exitSelectionMode(); }
        });

        findViewById(R.id.btnVaultMoveOut).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { moveOutSelectedItems(); }
        });

        findViewById(R.id.ivVaultSelDelete).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { deleteSelectedVaultItems(); }
        });

        cardVaultMiniPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleVaultPlayPause(); }
        });

        ivVaultMiniNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playNextVaultMedia(); }
        });

        ivVaultMiniPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { playPrevVaultMedia(); }
        });

        vaultMiniPlayerCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPlayableIndex >= 0 && currentPlayableIndex < playableMediaList.size()) {
                    openFullScreenMediaDialog(playableMediaList.get(currentPlayableIndex));
                }
            }
        });
    }

    private void loadVaultFiles() {
        vaultList.clear();
        playableMediaList.clear();

        SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
        Set<String> entries = vaultPrefs.getStringSet("vault_items", new HashSet<String>());

        for (String entry : entries) {
            String[] parts = entry.split("\\|");
            if (parts.length >= 5) {
                File f = new File(parts[0]);
                if (f.exists()) {
                    String type = detectMediaType(f.getName());
                    VaultItem item = new VaultItem(entry, f, parts[1], parts[2], Long.parseLong(parts[3]), Long.parseLong(parts[4]), type);
                    vaultList.add(item);
                    if (type.equals("Video")) {
                        playableMediaList.add(item);
                    }
                }
            }
        }

        File safeDir = new File(getFilesDir(), ".SafeVault");
        if (safeDir.exists() && safeDir.listFiles() != null) {
            for (File f : safeDir.listFiles()) {
                boolean alreadyAdded = false;
                for (VaultItem item : vaultList) {
                    if (item.file.getAbsolutePath().equals(f.getAbsolutePath())) {
                        alreadyAdded = true;
                        break;
                    }
                }
                if (!alreadyAdded && f.isFile()) {
                    String cleanName = f.getName().replaceFirst("^[0-9]+_", "");
                    String type = detectMediaType(cleanName);
                    VaultItem item = new VaultItem("", f, cleanName, "Private Media", 0, f.length(), type);
                    vaultList.add(item);
                    if (type.equals("Video")) {
                        playableMediaList.add(item);
                    }
                }
            }
        }

        updateVaultUI();
    }

    private String detectMediaType(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".3gp") || lower.endsWith(".avi") || lower.endsWith(".webm")) {
            return "Video";
        } else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")) {
            return "Image";
        }
        return "Audio";
    }

    private void updateVaultUI() {
        tvVaultCount.setText(vaultList.size() + " secured items");
        layoutEmptyVault.setVisibility(vaultList.isEmpty() ? View.VISIBLE : View.GONE);
        recyclerVault.setVisibility(vaultList.isEmpty() ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private void handleVaultItemClick(VaultItem item) {
        if (item.mediaType.equals("Image")) {
            openFullScreenImageSlider(item);
        } else if (item.mediaType.equals("Audio")) {
            playVaultAudioWithMusic2Service(item);
        } else {
            int playableIdx = playableMediaList.indexOf(item);
            if (playableIdx >= 0) {
                playVaultMediaAt(playableIdx);
            }
        }
    }

    private void playVaultAudioWithMusic2Service(VaultItem clickedAudio) {
        startService(new Intent(this, Music2Service.class));
        List<Music2Service.TrackItem> tracks = new ArrayList<Music2Service.TrackItem>();
        int targetIdx = 0;

        for (VaultItem v : vaultList) {
            if ("Audio".equals(v.mediaType)) {
                if (v == clickedAudio) {
                    targetIdx = tracks.size();
                }
                String cleanTitle = v.title.replaceFirst("[.][^.]+$", "");
                tracks.add(new Music2Service.TrackItem(
                        cleanTitle,
                        v.artist != null && !v.artist.isEmpty() ? v.artist : "Safe Folder",
                        v.file.getAbsolutePath(),
                        Uri.fromFile(v.file),
                        v.duration,
                        v.size
                ));
            }
        }

        if (tracks.isEmpty()) return;

        Music2Service.queueList.clear();
        Music2Service.queueList.addAll(tracks);
        Music2Service.currentIndex = targetIdx;
        Music2Service.sourceTitle = "SAFE FOLDER";

        final int playIdx = targetIdx;
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (Music2Service.instance != null) {
                    Music2Service.instance.playAtIndex(playIdx);
                }
            }
        }, 200);

        startActivity(new Intent(this, AudioPlayerActivity.class));
    }

    private void playVaultMediaAt(int playableIdx) {
        if (playableIdx < 0 || playableIdx >= playableMediaList.size()) return;
        currentPlayableIndex = playableIdx;
        VaultItem item = playableMediaList.get(currentPlayableIndex);

        try {
            if (vaultMediaPlayer != null) {
                vaultMediaPlayer.stop();
                vaultMediaPlayer.release();
            }
            vaultMediaPlayer = new MediaPlayer();
            vaultMediaPlayer.setDataSource(item.file.getAbsolutePath());
            vaultMediaPlayer.prepare();
            vaultMediaPlayer.start();

            vaultMediaPlayer.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mp) {
                    playNextVaultMedia();
                }
            });

            vaultMiniPlayerCard.setVisibility(View.VISIBLE);
            tvVaultMiniTitle.setText(item.title);
            tvVaultMiniSubtitle.setText(item.mediaType + " • " + item.artist);
            ivVaultMiniPlayPause.setImageResource(R.drawable.ic_pause_modern);
            loadVaultThumbnail(item, ivVaultMiniThumb, true);

            adapter.notifyDataSetChanged();
            startSeekUpdater();

        } catch (Exception e) {
            Toast.makeText(this, "Cannot play this media file", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleVaultPlayPause() {
        if (vaultMediaPlayer == null) return;
        if (vaultMediaPlayer.isPlaying()) {
            vaultMediaPlayer.pause();
            ivVaultMiniPlayPause.setImageResource(R.drawable.ic_play_modern);
            if (ivFullMediaPlayPause != null) ivFullMediaPlayPause.setImageResource(R.drawable.ic_play_modern);
        } else {
            vaultMediaPlayer.start();
            ivVaultMiniPlayPause.setImageResource(R.drawable.ic_pause_modern);
            if (ivFullMediaPlayPause != null) ivFullMediaPlayPause.setImageResource(R.drawable.ic_pause_modern);
            startSeekUpdater();
        }
    }

    private void playNextVaultMedia() {
        if (playableMediaList.isEmpty()) return;
        currentPlayableIndex = (currentPlayableIndex + 1) % playableMediaList.size();
        playVaultMediaAt(currentPlayableIndex);
    }

    private void playPrevVaultMedia() {
        if (playableMediaList.isEmpty()) return;
        currentPlayableIndex = (currentPlayableIndex - 1 + playableMediaList.size()) % playableMediaList.size();
        playVaultMediaAt(currentPlayableIndex);
    }

    private void stopVaultPlayer() {
        if (vaultMediaPlayer != null) {
            try {
                vaultMediaPlayer.stop();
                vaultMediaPlayer.release();
            } catch (Exception ignored) {}
            vaultMediaPlayer = null;
        }
        currentPlayableIndex = -1;
        vaultMiniPlayerCard.setVisibility(View.GONE);
    }

    private void startSeekUpdater() {
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (vaultMediaPlayer != null && vaultMediaPlayer.isPlaying()) {
                    if (fullMediaSeekBar != null && tvFullMediaCurTime != null) {
                        int pos = vaultMediaPlayer.getCurrentPosition();
                        fullMediaSeekBar.setProgress(pos);
                        tvFullMediaCurTime.setText(formatDuration(pos));
                    }
                    mainHandler.postDelayed(this, 500);
                }
            }
        }, 500);
    }

    private void openFullScreenImageSlider(VaultItem clickedImage) {
        final List<VaultItem> imageItems = new ArrayList<VaultItem>();
        int startPos = 0;
        for (VaultItem item : vaultList) {
            if (item.mediaType.equals("Image")) {
                if (item == clickedImage) startPos = imageItems.size();
                imageItems.add(item);
            }
        }
        if (imageItems.isEmpty()) return;

        final Dialog imgDialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        RelativeLayout root = new RelativeLayout(this);
        root.setBackgroundColor(Color.BLACK);

        ViewPager2 viewPager = new ViewPager2(this);
        viewPager.setLayoutParams(new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView tvCounter = new TextView(this);
        RelativeLayout.LayoutParams countParams = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        countParams.addRule(RelativeLayout.CENTER_HORIZONTAL);
        countParams.setMargins(0, 48, 0, 0);
        tvCounter.setLayoutParams(countParams);
        tvCounter.setTextColor(Color.WHITE);
        tvCounter.setTextSize(16);
        tvCounter.setText((startPos + 1) + " / " + imageItems.size());

        ImageView ivClose = new ImageView(this);
        RelativeLayout.LayoutParams closeParams = new RelativeLayout.LayoutParams(96, 96);
        closeParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        closeParams.addRule(RelativeLayout.ALIGN_PARENT_START);
        closeParams.setMargins(24, 32, 0, 0);
        ivClose.setLayoutParams(closeParams);
        ivClose.setPadding(20, 20, 20, 20);
        ivClose.setImageResource(R.drawable.ic_back_modern);
        ivClose.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { imgDialog.dismiss(); }
        });

        viewPager.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                ImageView iv = new ImageView(parent.getContext());
                iv.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                return new RecyclerView.ViewHolder(iv) {};
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                ImageView iv = (ImageView) holder.itemView;
                Bitmap bmp = BitmapFactory.decodeFile(imageItems.get(position).file.getAbsolutePath());
                iv.setImageBitmap(bmp);
            }

            @Override
            public int getItemCount() {
                return imageItems.size();
            }
        });

        viewPager.setCurrentItem(startPos, false);
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                tvCounter.setText((position + 1) + " / " + imageItems.size());
            }
        });

        root.addView(viewPager);
        root.addView(tvCounter);
        root.addView(ivClose);

        imgDialog.setContentView(root);
        imgDialog.show();
    }

    private void openFullScreenMediaDialog(final VaultItem item) {
        final Dialog mediaDialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#090D1A"));
        root.setPadding(36, 32, 36, 48);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView ivDown = new ImageView(this);
        ivDown.setImageResource(R.drawable.ic_back_modern);
        ivDown.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivDown.setRotation(-90f);
        ivDown.setPadding(16, 16, 16, 16);
        ivDown.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (vaultMediaPlayer != null) {
                    try { vaultMediaPlayer.setDisplay(null); } catch (Exception ignored) {}
                }
                mediaDialog.dismiss();
            }
        });

        TextView tvHeader = new TextView(this);
        tvHeader.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvHeader.setText("SAFE VIDEO PLAYER");
        tvHeader.setGravity(Gravity.CENTER);
        tvHeader.setTextColor(COLOR_VAULT_ACCENT);
        tvHeader.setTextSize(13);

        topBar.addView(ivDown);
        topBar.addView(tvHeader);
        root.addView(topBar);

        FrameLayout displayBox = new FrameLayout(this);
        displayBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        SurfaceView surfaceView = new SurfaceView(this);
        surfaceView.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        surfaceView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
                if (vaultMediaPlayer != null) {
                    vaultMediaPlayer.setDisplay(holder);
                }
            }
            @Override public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {}
            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                if (vaultMediaPlayer != null) {
                    try { vaultMediaPlayer.setDisplay(null); } catch (Exception ignored) {}
                }
            }
        });
        displayBox.addView(surfaceView);
        root.addView(displayBox);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(item.title);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(18);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setPadding(0, 16, 0, 24);
        root.addView(tvTitle);

        fullMediaSeekBar = new SeekBar(this);
        fullMediaSeekBar.getProgressDrawable().setColorFilter(COLOR_VAULT_ACCENT, PorterDuff.Mode.SRC_IN);
        fullMediaSeekBar.getThumb().setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        if (vaultMediaPlayer != null) {
            fullMediaSeekBar.setMax(vaultMediaPlayer.getDuration());
            fullMediaSeekBar.setProgress(vaultMediaPlayer.getCurrentPosition());
        }
        fullMediaSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && vaultMediaPlayer != null) {
                    vaultMediaPlayer.seekTo(progress);
                    tvFullMediaCurTime.setText(formatDuration(progress));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        root.addView(fullMediaSeekBar);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setPadding(16, 8, 16, 32);
        tvFullMediaCurTime = new TextView(this);
        tvFullMediaCurTime.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvFullMediaCurTime.setTextColor(Color.parseColor("#94A3B8"));
        tvFullMediaCurTime.setText(vaultMediaPlayer != null ? formatDuration(vaultMediaPlayer.getCurrentPosition()) : "00:00");

        tvFullMediaTotTime = new TextView(this);
        tvFullMediaTotTime.setTextColor(Color.parseColor("#94A3B8"));
        tvFullMediaTotTime.setText(vaultMediaPlayer != null ? formatDuration(vaultMediaPlayer.getDuration()) : "00:00");
        timeRow.addView(tvFullMediaCurTime);
        timeRow.addView(tvFullMediaTotTime);
        root.addView(timeRow);

        LinearLayout ctrlRow = new LinearLayout(this);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER);

        ImageView ivPrev = new ImageView(this);
        ivPrev.setImageResource(R.drawable.ic_prev_modern);
        ivPrev.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivPrev.setPadding(36, 24, 36, 24);
        ivPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playPrevVaultMedia();
                mediaDialog.dismiss();
                openFullScreenMediaDialog(playableMediaList.get(currentPlayableIndex));
            }
        });

        MaterialCardView playCard = new MaterialCardView(this);
        playCard.setCardBackgroundColor(COLOR_VAULT_ACCENT);
        playCard.setRadius(56f);
        ivFullMediaPlayPause = new ImageView(this);
        ivFullMediaPlayPause.setImageResource(vaultMediaPlayer != null && vaultMediaPlayer.isPlaying() ? R.drawable.ic_pause_modern : R.drawable.ic_play_modern);
        ivFullMediaPlayPause.setColorFilter(Color.parseColor("#090D1A"), PorterDuff.Mode.SRC_IN);
        ivFullMediaPlayPause.setPadding(40, 40, 40, 40);
        playCard.addView(ivFullMediaPlayPause);
        playCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleVaultPlayPause();
                ivFullMediaPlayPause.setColorFilter(Color.parseColor("#090D1A"), PorterDuff.Mode.SRC_IN);
            }
        });

        ImageView ivNext = new ImageView(this);
        ivNext.setImageResource(R.drawable.ic_next_modern);
        ivNext.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        ivNext.setPadding(36, 24, 36, 24);
        ivNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playNextVaultMedia();
                mediaDialog.dismiss();
                openFullScreenMediaDialog(playableMediaList.get(currentPlayableIndex));
            }
        });

        ctrlRow.addView(ivPrev);
        ctrlRow.addView(playCard);
        ctrlRow.addView(ivNext);
        root.addView(ctrlRow);

        mediaDialog.setContentView(root);
        mediaDialog.show();
    }

    private void loadVaultThumbnail(final VaultItem item, final ImageView imageView, final boolean isWhiteFallback) {
        final String path = item.file.getAbsolutePath();
        imageView.setTag(path);

        Bitmap cached = artCache.get(path);
        if (cached != null) {
            imageView.clearColorFilter();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) imageView.setImageTintList(null);
            imageView.setPadding(0, 0, 0, 0);
            imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            imageView.setImageBitmap(cached);
            return;
        }

        int px = (int) (12 * getResources().getDisplayMetrics().density);
        imageView.setPadding(px, px, px, px);
        imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        if (item.mediaType.equals("Video")) imageView.setImageResource(R.drawable.ic_video);
        else if (item.mediaType.equals("Image")) imageView.setImageResource(R.drawable.ic_image);
        else imageView.setImageResource(R.drawable.ic_audio);

        imageView.setColorFilter(isWhiteFallback ? Color.WHITE : COLOR_VAULT_ACCENT, PorterDuff.Mode.SRC_IN);

        artExecutor.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                if (item.mediaType.equals("Image")) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = 4;
                    bmp = BitmapFactory.decodeFile(path, opts);
                } else if (item.mediaType.equals("Video")) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        try { bmp = ThumbnailUtils.createVideoThumbnail(item.file, new Size(250, 250), null); } catch (Exception ignored) {}
                    } else {
                        bmp = ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
                    }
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
                    artCache.put(path, bmp);
                    final Bitmap finalBmp = bmp;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (path.equals(imageView.getTag())) {
                                imageView.clearColorFilter();
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) imageView.setImageTintList(null);
                                imageView.setPadding(0, 0, 0, 0);
                                imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                                imageView.setImageBitmap(finalBmp);
                            }
                        }
                    });
                }
            }
        });
    }

    private void moveOutSelectedItems() {
        if (selectedVaultItems.isEmpty()) return;
        final List<VaultItem> toRestore = new ArrayList<VaultItem>(selectedVaultItems);

        long totalBytes = 0;
        for (VaultItem item : toRestore) totalBytes += Math.max(1L, item.size);
        final long finalTotalBytes = totalBytes;

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final Dialog progDialog = createDarkVaultDialog();
        progDialog.setCancelable(false);
        LinearLayout box = createDarkVaultDialogBox(progDialog, "Moving out of Safe folder...");

        final TextView tvPercent = new TextView(this);
        tvPercent.setText("Done: 0% • Remaining: 100%");
        tvPercent.setTextSize(13);
        tvPercent.setTypeface(null, Typeface.BOLD);
        tvPercent.setTextColor(COLOR_VAULT_ACCENT);
        tvPercent.setPadding(0, 16, 0, 8);
        box.addView(tvPercent);

        final TextView tvSub = new TextView(this);
        tvSub.setText("Files: 0 / " + toRestore.size() + " • " + formatSize(finalTotalBytes));
        tvSub.setTextSize(12);
        tvSub.setTextColor(Color.parseColor("#94A3B8"));
        tvSub.setPadding(0, 0, 0, 12);
        box.addView(tvSub);

        final WaveProgressView waveView = new WaveProgressView(this);
        box.addView(waveView);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextSize(14);
        btnCancel.setTypeface(null, Typeface.BOLD);
        btnCancel.setTextColor(COLOR_VAULT_ACCENT);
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

        Executors.newSingleThreadExecutor().execute(new Runnable() {
            @Override
            public void run() {
                SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                Set<String> entries = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));
                List<String> restoredPaths = new ArrayList<String>();
                long movedBytes = 0;

                for (int i = 0; i < toRestore.size(); i++) {
                    if (cancelled.get()) break;
                    VaultItem item = toRestore.get(i);
                    final int count = i + 1;
                    try {
                        String dirType = Environment.DIRECTORY_MUSIC;
                        if (item.mediaType.equals("Video")) dirType = Environment.DIRECTORY_MOVIES;
                        else if (item.mediaType.equals("Image")) dirType = Environment.DIRECTORY_PICTURES;

                        File destDir = Environment.getExternalStoragePublicDirectory(dirType);
                        if (!destDir.exists()) destDir.mkdirs();

                        String cleanName = item.file.getName().replaceFirst("^[0-9]+_", "");
                        File destFile = new File(destDir, cleanName);

                        InputStream in = new FileInputStream(item.file);
                        OutputStream out = new FileOutputStream(destFile);
                        byte[] buf = new byte[8192];
                        int len;
                        while (!cancelled.get() && (len = in.read(buf)) > 0) {
                            out.write(buf, 0, len);
                            movedBytes += len;
                            final int pctDone = Math.min(100, (int) ((movedBytes * 100L) / finalTotalBytes));
                            final int pctRem = Math.max(0, 100 - pctDone);
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    waveView.setProgressPercent(pctDone);
                                    tvPercent.setText("Done: " + pctDone + "% • Remaining: " + pctRem + "%");
                                    tvSub.setText("Files: " + count + " / " + toRestore.size());
                                }
                            });
                        }
                        in.close();
                        out.close();

                        if (!cancelled.get()) {
                            item.file.delete();
                            if (!item.rawEntry.isEmpty()) entries.remove(item.rawEntry);
                            restoredPaths.add(destFile.getAbsolutePath());
                        } else if (destFile.exists()) {
                            destFile.delete();
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                vaultPrefs.edit().putStringSet("vault_items", entries).apply();

                if (!restoredPaths.isEmpty()) {
                    MediaScannerConnection.scanFile(SafeFolderActivity.this, restoredPaths.toArray(new String[0]), null, null);
                }

                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        progDialog.dismiss();
                        stopVaultPlayer();
                        if (!cancelled.get()) {
                            vaultList.removeAll(toRestore);
                            playableMediaList.removeAll(toRestore);
                        }
                        exitSelectionMode();
                        updateVaultUI();
                        showVaultBanner(cancelled.get() ? "Cancelled" : (toRestore.size() + " file(s) moved out safely"));
                    }
                });
            }
        });
    }

    private void deleteSelectedVaultItems() {
        if (selectedVaultItems.isEmpty()) return;
        final Dialog delDialog = createDarkVaultDialog();
        LinearLayout box = createDarkVaultDialogBox(delDialog, "Permanently delete " + selectedVaultItems.size() + " file(s)?");

        TextView tvMsg = new TextView(this);
        tvMsg.setText("Files deleted from Safe folder cannot be recovered.");
        tvMsg.setTextSize(13);
        tvMsg.setTextColor(Color.parseColor("#94A3B8"));
        tvMsg.setPadding(0, 14, 0, 28);
        box.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView btnCancel = new TextView(this);
        btnCancel.setText("Cancel");
        btnCancel.setTextColor(Color.parseColor("#94A3B8"));
        btnCancel.setTextSize(14);
        btnCancel.setPadding(24, 16, 36, 16);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { delDialog.dismiss(); }
        });

        TextView btnDel = new TextView(this);
        btnDel.setText("Delete");
        btnDel.setTextColor(COLOR_VAULT_DANGER);
        btnDel.setTextSize(14);
        btnDel.setTypeface(null, Typeface.BOLD);
        btnDel.setPadding(24, 16, 12, 16);
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                delDialog.dismiss();
                stopVaultPlayer();
                SharedPreferences vaultPrefs = getSharedPreferences("SafeVaultPrefs", MODE_PRIVATE);
                Set<String> entries = new HashSet<String>(vaultPrefs.getStringSet("vault_items", new HashSet<String>()));

                for (VaultItem item : selectedVaultItems) {
                    if (item.file.exists()) item.file.delete();
                    if (!item.rawEntry.isEmpty()) entries.remove(item.rawEntry);
                }
                vaultPrefs.edit().putStringSet("vault_items", entries).apply();

                vaultList.removeAll(selectedVaultItems);
                playableMediaList.removeAll(selectedVaultItems);
                exitSelectionMode();
                updateVaultUI();
                showVaultBanner("Permanently deleted");
            }
        });

        btnRow.addView(btnCancel);
        btnRow.addView(btnDel);
        box.addView(btnRow);

        delDialog.show();
    }

    private void toggleSelection(VaultItem item) {
        if (selectedVaultItems.contains(item)) selectedVaultItems.remove(item);
        else selectedVaultItems.add(item);

        if (selectedVaultItems.isEmpty()) {
            exitSelectionMode();
        } else {
            isSelectionMode = true;
            layoutVaultNormalBar.setVisibility(View.GONE);
            layoutVaultSelectionBar.setVisibility(View.VISIBLE);
            tvVaultSelectedCount.setText(selectedVaultItems.size() + " selected");
            adapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        isSelectionMode = false;
        selectedVaultItems.clear();
        layoutVaultSelectionBar.setVisibility(View.GONE);
        layoutVaultNormalBar.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private String formatDuration(long millis) {
        if (millis <= 0) return "00:00";
        long totalSec = millis / 1000;
        return String.format(Locale.getDefault(), "%02d:%02d", totalSec / 60, totalSec % 60);
    }

    private String formatSize(long bytes) {
        double mb = bytes / (1024.0 * 1024.0);
        return String.format(Locale.US, "%.2f MB", mb);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (cancellationSignal != null && !cancellationSignal.isCanceled()) {
            cancellationSignal.cancel();
            isPromptShowing = false;
        }
        if (isVaultUnlocked && !isAuthenticating) {
            lockVaultScreen();
        }
    }

    @Override
    public void onBackPressed() {
        if (isSelectionMode) {
            exitSelectionMode();
        } else if (doubleBackToExitPressedOnce) {
            lockVaultAndExit();
        } else {
            doubleBackToExitPressedOnce = true;
            showVaultBanner("Press back again to exit");
            backHandler.postDelayed(new Runnable() {
                @Override public void run() { doubleBackToExitPressedOnce = false; }
            }, 1000);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        backHandler.removeCallbacksAndMessages(null);
        mainHandler.removeCallbacksAndMessages(null);
        stopVaultPlayer();
        artExecutor.shutdownNow();
    }

    static class VaultItem {
        String rawEntry, title, artist, mediaType;
        File file;
        long duration, size;

        VaultItem(String rawEntry, File file, String title, String artist, long duration, long size, String mediaType) {
            this.rawEntry = rawEntry;
            this.file = file;
            this.title = title;
            this.artist = artist;
            this.duration = duration;
            this.size = size;
            this.mediaType = mediaType;
        }
    }

    class VaultAdapter extends RecyclerView.Adapter<VaultAdapter.ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_audio_file, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull final ViewHolder holder, final int position) {
            final VaultItem item = vaultList.get(position);
            holder.tvAudioTitle.setText(item.title);
            holder.tvAudioTitle.setTextColor(Color.WHITE);
            holder.tvAudioMeta.setText(item.mediaType + " • " + formatSize(item.size));
            holder.tvAudioMeta.setTextColor(Color.parseColor("#94A3B8"));

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(32f);
            cardBg.setStroke(2, Color.parseColor("#1E293B"));

            loadVaultThumbnail(item, holder.ivAudioItemThumb, false);

            boolean isSelected = selectedVaultItems.contains(item);
            boolean isCurrentlyPlaying = (currentPlayableIndex >= 0 &&
                    currentPlayableIndex < playableMediaList.size() &&
                    playableMediaList.get(currentPlayableIndex) == item);

            if (isSelectionMode) {
                holder.ivAudioMore.setVisibility(View.GONE);
                holder.ivAudioCheck.setVisibility(View.VISIBLE);
                if (isSelected) {
                    cardBg.setColor(Color.parseColor("#172554"));
                    cardBg.setStroke(3, COLOR_VAULT_ACCENT);
                    holder.cardAudioItem.setBackground(cardBg);
                    holder.ivAudioCheck.setImageResource(R.drawable.ic_check_circle);
                } else {
                    cardBg.setColor(Color.parseColor("#0F1528"));
                    holder.cardAudioItem.setBackground(cardBg);
                    holder.ivAudioCheck.setImageResource(R.drawable.ic_uncheck_circle);
                }
            } else {
                holder.ivAudioMore.setVisibility(View.VISIBLE);
                holder.ivAudioMore.setColorFilter(COLOR_VAULT_ACCENT, PorterDuff.Mode.SRC_IN);
                holder.ivAudioCheck.setVisibility(View.GONE);
                if (isCurrentlyPlaying) {
                    cardBg.setColor(Color.parseColor("#172554"));
                    cardBg.setStroke(3, COLOR_VAULT_ACCENT);
                    holder.cardAudioItem.setBackground(cardBg);
                    holder.tvAudioTitle.setTextColor(COLOR_VAULT_ACCENT);
                } else {
                    cardBg.setColor(Color.parseColor("#0F1528"));
                    holder.cardAudioItem.setBackground(cardBg);
                    holder.tvAudioTitle.setTextColor(Color.WHITE);
                }
            }

            holder.cardAudioItem.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (isSelectionMode) toggleSelection(item);
                    else handleVaultItemClick(item);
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
                    PopupMenu popup = new PopupMenu(SafeFolderActivity.this, v);
                    popup.getMenu().add(item.mediaType.equals("Image") ? "View Full Screen" : "Play");
                    popup.getMenu().add("Move out of Safe folder");
                    popup.getMenu().add("Delete permanently");

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        @Override
                        public boolean onMenuItemClick(MenuItem menuItem) {
                            String choice = menuItem.getTitle().toString();
                            if (choice.equals("View Full Screen") || choice.equals("Play")) {
                                handleVaultItemClick(item);
                            } else if (choice.equals("Move out of Safe folder")) {
                                selectedVaultItems.clear();
                                selectedVaultItems.add(item);
                                moveOutSelectedItems();
                            } else if (choice.equals("Delete permanently")) {
                                selectedVaultItems.clear();
                                selectedVaultItems.add(item);
                                deleteSelectedVaultItems();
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
            return vaultList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            MaterialCardView cardAudioItem;
            ImageView ivAudioItemThumb, ivAudioMore, ivAudioCheck;
            TextView tvAudioTitle, tvAudioMeta;

            ViewHolder(View itemView) {
                super(itemView);
                cardAudioItem = itemView.findViewById(R.id.cardAudioItem);
                ivAudioItemThumb = itemView.findViewById(R.id.ivAudioItemThumb);
                tvAudioTitle = itemView.findViewById(R.id.tvAudioTitle);
                tvAudioMeta = itemView.findViewById(R.id.tvAudioMeta);
                ivAudioMore = itemView.findViewById(R.id.ivAudioMore);
                ivAudioCheck = itemView.findViewById(R.id.ivAudioCheck);
            }
        }
    }


    @Override
    public boolean onDirectUiCommand(String cmd, Intent intent, boolean speakResult) {
        if ("lock_safe_folder".equals(cmd)) {
            lockVaultAndExit();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "Safe Folder লক করা হয়েছে।", speakResult);
            return true;
        }
        if ("back".equals(cmd)) {
            finish();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "পিছনে যাওয়া হয়েছে।", speakResult);
            return true;
        }
        if ("scroll".equals(cmd)) {
            if (recyclerVault != null) {
                String dir = intent != null ? intent.getStringExtra("direction") : "down";
                recyclerVault.smoothScrollBy(0, "up".equalsIgnoreCase(dir) ? -900 : 900);
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "স্ক্রল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_all".equals(cmd)) {
            selectedVaultItems.clear();
            selectedVaultItems.addAll(vaultList);
            isSelectionMode = !selectedVaultItems.isEmpty();
            if (layoutVaultNormalBar != null) layoutVaultNormalBar.setVisibility(View.GONE);
            if (layoutVaultSelectionBar != null) layoutVaultSelectionBar.setVisibility(View.VISIBLE);
            if (tvVaultSelectedCount != null) tvVaultSelectedCount.setText(selectedVaultItems.size() + " selected");
            if (adapter != null) adapter.notifyDataSetChanged();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সব " + selectedVaultItems.size() + "টি ভল্ট ফাইল সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("clear_selection".equals(cmd)) {
            exitSelectionMode();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "সিলেকশন বাতিল করা হয়েছে।", speakResult);
            return true;
        }
        if ("select_items".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, vaultList.size());
            selectedVaultItems.clear();
            for (int pos : idxs) selectedVaultItems.add(vaultList.get(pos));
            if (selectedVaultItems.isEmpty()) exitSelectionMode();
            else {
                isSelectionMode = true;
                if (layoutVaultNormalBar != null) layoutVaultNormalBar.setVisibility(View.GONE);
                if (layoutVaultSelectionBar != null) layoutVaultSelectionBar.setVisibility(View.VISIBLE);
                if (tvVaultSelectedCount != null) tvVaultSelectedCount.setText(selectedVaultItems.size() + " selected");
                if (adapter != null) adapter.notifyDataSetChanged();
            }
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), selectedVaultItems.size() + "টি ভল্ট ফাইল সিলেক্ট করা হয়েছে।", speakResult);
            return true;
        }
        if ("open_item".equals(cmd) || "click_item".equals(cmd)) {
            java.util.List<Integer> idxs = NexFileCommandBus.resolveCommandIndices(intent, vaultList.size());
            if (!idxs.isEmpty()) {
                VaultItem v = vaultList.get(idxs.get(0));
                handleVaultItemClick(v);
                NexFileCommandBus.sendResultToLiya(getApplicationContext(), v.title + " ওপেন করা হয়েছে।", speakResult);
                return true;
            }
            return false;
        }
        if ("delete_selected".equals(cmd)) {
            if (selectedVaultItems.isEmpty()) return false;
            deleteSelectedVaultItems();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ভল্ট থেকে ফাইল ডিলিট করা হচ্ছে।", speakResult);
            return true;
        }
        if ("move_to_safe_folder".equals(cmd)) {
            if (selectedVaultItems.isEmpty()) return false;
            moveOutSelectedItems();
            NexFileCommandBus.sendResultToLiya(getApplicationContext(), "ফাইল ভল্ট থেকে বাইরে বের করা হচ্ছে।", speakResult);
            return true;
        }
        return false;
    }

    @Override
    public String getDirectScreenSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Safe Folder: মোট ").append(vaultList.size()).append("টি গোপন ফাইল");
        int lim = Math.min(10, vaultList.size());
        if (lim > 0) sb.append("। তালিকা: ");
        for (int i = 0; i < lim; i++) {
            sb.append(i + 1).append(". ").append(vaultList.get(i).title).append("; ");
        }
        return sb.toString();
    }

}