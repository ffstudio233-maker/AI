package com.ai.app.my;

import android.Manifest;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import java.util.Random;

public class AuroraGlassVisualizerView extends View {

    private static final int POINTS = 120;
    private static final int PARTICLES = 42;
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float HALF_PI = (float) (Math.PI * 0.5);

    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveInner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ribbon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ribbonCore = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint note = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noteFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint underlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reflection = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path wavePath = new Path();
    private final Path innerPath = new Path();
    private final Path ribbonPath = new Path();
    private final Path musicPath = new Path();

    private final RectF oval = new RectF();

    private final float[] amplitudes = new float[POINTS];
    private final float[] particleAngle = new float[PARTICLES];
    private final float[] particleSpeed = new float[PARTICLES];
    private final float[] particleDistance = new float[PARTICLES];
    private final float[] particleSize = new float[PARTICLES];
    private final int[] particleColors = new int[PARTICLES];

    private final Random random = new Random();

    private String brandName = "SAYEM6T9";

    private volatile float rawBass = 0.05f;
    private volatile float rawMid = 0.05f;
    private volatile float rawTreble = 0.05f;

    private float smoothBass = 0.05f;
    private float smoothMid = 0.05f;
    private float smoothTreble = 0.05f;

    // Beat / transient tracking
    private float bassEnergyAvg = 0.05f;
    private float beatPunch = 0f;
    private long lastBeatTimeMs = 0L;

    private float phase = 0f;
    private float active = 0f;
    private float switchBoost = 0f;
    private float pulseProgress = 0f;

    private long lastFrameTimeNs = 0L;

    private boolean isPlaying = false;
    private boolean isNightMode = true;
    private boolean visualizerReady = false;

    private Visualizer audioVisualizer;
    private int currentSessionId = 0;
    private int lastSamplingRate = 44100;

    private ValueAnimator frameAnimator;
    private ValueAnimator stateAnimator;
    private ValueAnimator switchAnimator;

    private RadialGradient ambientShader;
    private RadialGradient outerGlowShader;
    private RadialGradient coreAuraShader;
    private RadialGradient coreShader;
    private LinearGradient highlightShader;
    private LinearGradient waveShader;
    private LinearGradient ribbonShader;
    private LinearGradient underlineShader;

    private float cachedWidth = -1f;
    private float cachedHeight = -1f;
    private float cachedRadius = -1f;
    private float cachedWaveRadius = -1f;

    public AuroraGlassVisualizerView(Context context) {
        super(context);
        init();
    }

    public AuroraGlassVisualizerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AuroraGlassVisualizerView(Context context,
                                     AttributeSet attrs,
                                     int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    // ==========================================
    // INITIALIZATION
    // ==========================================

    private void init() {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);

        glow.setStyle(Paint.Style.FILL);
        core.setStyle(Paint.Style.FILL);
        highlightPaint.setStyle(Paint.Style.FILL);

        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeCap(Paint.Cap.ROUND);
        rim.setStrokeWidth(2.5f);

        wave.setStyle(Paint.Style.STROKE);
        wave.setStrokeWidth(4.5f);
        wave.setStrokeCap(Paint.Cap.ROUND);
        wave.setStrokeJoin(Paint.Join.ROUND);
        wave.setMaskFilter(new BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL));

        waveInner.setStyle(Paint.Style.STROKE);
        waveInner.setStrokeWidth(2.1f);
        waveInner.setStrokeCap(Paint.Cap.ROUND);

        ribbon.setStyle(Paint.Style.STROKE);
        ribbon.setStrokeWidth(2.6f);
        ribbon.setStrokeCap(Paint.Cap.ROUND);
        ribbon.setStrokeJoin(Paint.Join.ROUND);
        ribbon.setMaskFilter(new BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL));

        ribbonCore.setStyle(Paint.Style.STROKE);
        ribbonCore.setStrokeWidth(1.3f);
        ribbonCore.setStrokeCap(Paint.Cap.ROUND);
        ribbonCore.setStrokeJoin(Paint.Join.ROUND);

        particle.setStyle(Paint.Style.FILL);
        particle.setMaskFilter(new BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL));

        orbit.setStyle(Paint.Style.STROKE);
        orbit.setStrokeWidth(1.5f);

        note.setStyle(Paint.Style.STROKE);
        note.setStrokeWidth(6f);
        note.setStrokeCap(Paint.Cap.ROUND);
        note.setStrokeJoin(Paint.Join.ROUND);

        noteFill.setStyle(Paint.Style.FILL);
        noteFill.setColor(Color.parseColor("#F0ABFC"));

        text.setStyle(Paint.Style.FILL);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));

        underlinePaint.setStyle(Paint.Style.STROKE);
        underlinePaint.setStrokeWidth(1.4f);

        reflection.setStyle(Paint.Style.FILL);
        reflection.setMaskFilter(new BlurMaskFilter(13f, BlurMaskFilter.Blur.NORMAL));

        musicPath.moveTo(12f, -10f);
        musicPath.lineTo(12f, -38f);
        musicPath.lineTo(42f, -45f);
        musicPath.lineTo(42f, -17f);

        initializeParticles();
        initializeAnimator();
    }

    private void initializeParticles() {
        int[] palette = new int[]{
                Color.parseColor("#38BDF8"),
                Color.parseColor("#E879F9"),
                Color.parseColor("#FACC15")
        };

        for (int i = 0; i < PARTICLES; i++) {
            particleAngle[i] = random.nextFloat() * TWO_PI;
            particleSpeed[i] = 0.003f + random.nextFloat() * 0.012f;
            particleDistance[i] = 0.45f + random.nextFloat() * 1.15f;
            particleSize[i] = 1.3f + random.nextFloat() * 3.5f;
            particleColors[i] = palette[i % palette.length];
        }
    }

    private void initializeAnimator() {
        frameAnimator = ValueAnimator.ofFloat(0f, 1f);
        frameAnimator.setDuration(1000);
        frameAnimator.setRepeatCount(ValueAnimator.INFINITE);
        frameAnimator.setInterpolator(new LinearInterpolator());

        frameAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                long nowNs = System.nanoTime();
                float dt;
                if (lastFrameTimeNs == 0L) {
                    dt = 1f / 60f;
                } else {
                    dt = (nowNs - lastFrameTimeNs) / 1_000_000_000f;
                    // Clamp delta time to avoid jumps across backgrounding or frame drops
                    dt = Math.max(0.001f, Math.min(dt, 0.05f));
                }
                lastFrameTimeNs = nowNs;

                stepSimulation(dt);
                invalidate();
            }
        });
    }

    // ==========================================
    // PUBLIC API
    // ==========================================

    public void setBrandName(String name) {
        if (name != null && !name.trim().isEmpty()) {
            brandName = name.trim();
            invalidate();
        }
    }

    public void setNightMode(boolean nightMode) {
        if (isNightMode == nightMode) return;

        isNightMode = nightMode;
        invalidateShaders();
        invalidate();
    }

    public void setPlayingState(boolean playing) {
        if (isPlaying == playing) return;

        isPlaying = playing;

        if (playing) {
            if (!visualizerReady && hasRecordPermission()) {
                attachAudioSession(currentSessionId);
            }

            if (audioVisualizer != null) {
                try {
                    audioVisualizer.setEnabled(true);
                } catch (Exception ignored) {
                }
            }

            lastFrameTimeNs = System.nanoTime();
            if (frameAnimator != null && !frameAnimator.isStarted()) {
                frameAnimator.start();
            }
        } else {
            if (audioVisualizer != null) {
                try {
                    audioVisualizer.setEnabled(false);
                } catch (Exception ignored) {
                }
            }

            if (frameAnimator != null) {
                frameAnimator.cancel();
            }
            lastFrameTimeNs = 0L;
        }

        animateActiveState(playing);
        invalidate();
    }

    private void animateActiveState(boolean playing) {
        if (stateAnimator != null) {
            stateAnimator.cancel();
        }

        stateAnimator = ValueAnimator.ofFloat(active, playing ? 1f : 0f);
        stateAnimator.setDuration(420);
        stateAnimator.setInterpolator(new AccelerateDecelerateInterpolator());

        stateAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                active = (float) animation.getAnimatedValue();
                invalidate();
            }
        });

        stateAnimator.start();
    }

    public void triggerTrackChangeAction() {
        switchBoost = 1f;
        beatPunch = 1f;
        pulseProgress = 0.04f;
        lastBeatTimeMs = android.os.SystemClock.elapsedRealtime();

        rawBass = clamp(rawBass + 0.45f);
        rawTreble = clamp(rawTreble + 0.35f);

        if (switchAnimator != null) {
            switchAnimator.cancel();
        }

        switchAnimator = ValueAnimator.ofFloat(1f, 0f);
        switchAnimator.setDuration(650);
        switchAnimator.setInterpolator(new AccelerateDecelerateInterpolator());

        switchAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                switchBoost = (float) animation.getAnimatedValue();
                invalidate();
            }
        });

        switchAnimator.start();
        invalidate();
    }

    // ==========================================
    // AUDIO VISUALIZER & FFT EXTRACTION
    // ==========================================

    private boolean hasRecordPermission() {
        if (Build.VERSION.SDK_INT >= 23) {
            return getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public void attachAudioSession(int sessionId) {
        int safeId = Math.max(0, sessionId);

        if (!hasRecordPermission()) {
            releaseVisualizer();
            return;
        }

        if (audioVisualizer != null
                && currentSessionId == safeId
                && visualizerReady) {
            return;
        }

        releaseVisualizer();
        currentSessionId = safeId;

        try {
            audioVisualizer = new Visualizer(safeId);

            int[] range = Visualizer.getCaptureSizeRange();
            int captureSize = 512;
            if (range != null && range.length >= 2) {
                captureSize = Math.max(range[0], Math.min(range[1], 1024));
            }
            audioVisualizer.setCaptureSize(captureSize);

            audioVisualizer.setDataCaptureListener(
                    new Visualizer.OnDataCaptureListener() {
                        @Override
                        public void onWaveFormDataCapture(
                                Visualizer visualizer,
                                byte[] waveform,
                                int samplingRate) {
                            if (!isPlaying || waveform == null || waveform.length == 0) {
                                return;
                            }

                            float sumSq = 0f;
                            for (int i = 0; i < waveform.length; i++) {
                                float sample = ((waveform[i] & 0xFF) - 128) / 128f;
                                sumSq += sample * sample;
                            }

                            float rms = (float) Math.sqrt(sumSq / waveform.length);
                            float wavePunch = clamp((rms - 0.02f) * 4.2f);
                            rawBass = Math.max(rawBass * 0.72f, wavePunch);
                        }

                        @Override
                        public void onFftDataCapture(
                                Visualizer visualizer,
                                byte[] fft,
                                int samplingRate) {
                            if (!isPlaying || fft == null || fft.length < 8) {
                                return;
                            }

                            if (samplingRate > 0) {
                                lastSamplingRate = samplingRate;
                            }

                            // Android Visualizer FFT layout:
                            // fft[0] = DC, fft[1] = Nyquist
                            // fft[2k] = Re(k), fft[2k+1] = Im(k) for k = 1 .. (fft.length/2 - 1)
                            int numBins = fft.length / 2;
                            float nyquistHz = lastSamplingRate / 2000f; // samplingRate is in milli-Hz
                            float binHz = nyquistHz / Math.max(1, numBins);

                            int bassStart = Math.max(1, (int) Math.ceil(20f / binHz));
                            int bassEnd = Math.max(bassStart + 1, Math.min(numBins, (int) (160f / binHz)));

                            int midStart = bassEnd;
                            int midEnd = Math.max(midStart + 1, Math.min(numBins, (int) (3200f / binHz)));

                            int trebleStart = midEnd;
                            int trebleEnd = Math.max(trebleStart + 1, Math.min(numBins, (int) (14000f / binHz)));

                            float lowEnergy = getWeightedBandEnergy(fft, bassStart, bassEnd, true);
                            float midEnergy = getWeightedBandEnergy(fft, midStart, midEnd, false);
                            float highEnergy = getWeightedBandEnergy(fft, trebleStart, trebleEnd, false);

                            float normBass = normalizeBand(lowEnergy, 18f, 1.15f);
                            float normMid = normalizeBand(midEnergy, 14f, 1.05f);
                            float normTreble = normalizeBand(highEnergy, 10f, 1.10f);

                            rawBass = Math.max(rawBass * 0.68f, normBass);
                            rawMid = Math.max(rawMid * 0.72f, normMid);
                            rawTreble = Math.max(rawTreble * 0.65f, normTreble);
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    true,
                    true);

            audioVisualizer.setEnabled(isPlaying);
            visualizerReady = true;

        } catch (Exception e) {
            audioVisualizer = null;
            visualizerReady = false;
        }
    }

    private float getWeightedBandEnergy(byte[] fft, int startBin, int endBin, boolean emphasizeSubKick) {
        int maxBin = fft.length / 2;
        int safeEnd = Math.min(endBin, maxBin);
        float weightedSum = 0f;
        float weightTotal = 0f;

        for (int k = Math.max(1, startBin); k < safeEnd; k++) {
            int idx = k * 2;
            if (idx + 1 >= fft.length) break;

            // Signed bytes (-128..127) represent real and imaginary components
            float re = fft[idx];
            float im = fft[idx + 1];
            float mag = (float) Math.hypot(re, im);

            // Emphasize kick fundamental (~45-110 Hz) while suppressing noisy high bins slightly
            float weight = emphasizeSubKick ? (1.25f - (k / (float) Math.max(1, safeEnd)) * 0.35f) : 1.0f;
            weightedSum += mag * weight;
            weightTotal += weight;
        }

        return weightTotal > 0f ? weightedSum / weightTotal : 0f;
    }

    private float normalizeBand(float energy, float scaleRef, float gain) {
        if (energy <= 0.001f) return 0f;
        float mapped = (float) (Math.log1p(energy) / Math.log1p(scaleRef)) * gain;
        return clamp(mapped);
    }

    private float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    public void releaseVisualizer() {
        if (audioVisualizer != null) {
            try {
                audioVisualizer.setEnabled(false);
                audioVisualizer.release();
            } catch (Exception ignored) {
            }
            audioVisualizer = null;
        }
        visualizerReady = false;
    }

    // ==========================================
    // BEAT DETECTION & FRAME-SYNCED SIMULATION
    // ==========================================

    private void stepSimulation(float dt) {
        float frameScale = dt * 60f;

        if (!isPlaying) {
            rawBass *= (float) Math.pow(0.84f, frameScale);
            rawMid *= (float) Math.pow(0.84f, frameScale);
            rawTreble *= (float) Math.pow(0.84f, frameScale);
        } else if (!visualizerReady) {
            // Fallback rhythmic envelope when Visualizer permission or session is unavailable
            float beatWave = (float) Math.pow(Math.max(0f, Math.sin(phase * 2.2f)), 3.0);
            rawBass = 0.16f + 0.68f * beatWave;
            rawMid = 0.18f + 0.38f * (0.5f + 0.5f * (float) Math.sin(phase * 1.45f));
            rawTreble = 0.12f + 0.42f * (0.5f + 0.5f * (float) Math.cos(phase * 5.2f));
        }

        float targetBass = clamp(rawBass + switchBoost * 0.30f);
        float targetMid = clamp(rawMid);
        float targetTreble = clamp(rawTreble + switchBoost * 0.30f);

        // Beat transient detection: compare current bass against rolling baseline
        float avgAlpha = 1f - (float) Math.pow(0.92f, frameScale);
        bassEnergyAvg += (targetBass - bassEnergyAvg) * avgAlpha;

        float flux = targetBass - bassEnergyAvg;
        long nowMs = android.os.SystemClock.elapsedRealtime();
        boolean minIntervalPassed = (nowMs - lastBeatTimeMs) > 150L;

        if (isPlaying && flux > 0.13f && targetBass > 0.28f && minIntervalPassed) {
            lastBeatTimeMs = nowMs;
            beatPunch = clamp(0.55f + flux * 1.8f);
            if (pulseProgress <= 0.02f) {
                pulseProgress = 0.03f;
            }
        }

        beatPunch *= (float) Math.pow(0.86f, frameScale);

        float bassAlpha = 1f - (float) Math.pow(1f - 0.46f, frameScale);
        float midAlpha = 1f - (float) Math.pow(1f - 0.34f, frameScale);
        float trebleAlpha = 1f - (float) Math.pow(1f - 0.52f, frameScale);

        smoothBass += (clamp(targetBass + beatPunch * 0.22f) - smoothBass) * bassAlpha;
        smoothMid += (targetMid - smoothMid) * midAlpha;
        smoothTreble += (targetTreble - smoothTreble) * trebleAlpha;

        phase += (0.032f + smoothBass * 0.055f + smoothTreble * 0.025f) * frameScale;
        if (phase > 100000f) {
            phase %= TWO_PI;
        }

        if (pulseProgress > 0f) {
            pulseProgress += 0.045f * frameScale;
            if (pulseProgress >= 1f) {
                pulseProgress = 0f;
            }
        }

        // Smooth shaped wave harmonics (preserves signed wave structure rather than squaring/folding)
        for (int i = 0; i < POINTS; i++) {
            float angle = (i / (float) POINTS) * TWO_PI;

            float lowHarmonic = (float) Math.sin(angle * 3f + phase * 2f);
            float midHarmonic = (float) Math.cos(angle * 7f - phase * 3f);
            float highHarmonic = (float) Math.sin(angle * 13f + phase * 6f);

            float lowShape = 0.35f + 0.65f * Math.abs(lowHarmonic);
            float midShape = 0.25f + 0.75f * (0.5f + 0.5f * midHarmonic);
            float highShape = 0.20f + 0.80f * Math.abs(highHarmonic);

            float target = clamp(
                    lowShape * smoothBass * 0.68f
                            + midShape * smoothMid * 0.44f
                            + highShape * smoothTreble * 0.34f);

            float baseRate = target > amplitudes[i] ? 0.48f : 0.24f;
            float rate = 1f - (float) Math.pow(1f - baseRate, frameScale);
            amplitudes[i] += (target - amplitudes[i]) * rate;
        }

        float orbitMotionScale = (0.5f + smoothTreble * 2.5f) * (isPlaying ? 1f : 0.12f) * frameScale;
        for (int i = 0; i < PARTICLES; i++) {
            particleAngle[i] += particleSpeed[i] * orbitMotionScale;
            if (particleAngle[i] > TWO_PI) {
                particleAngle[i] %= TWO_PI;
            }
        }
    }

    // ==========================================
    // CACHED SHADER CREATION
    // ==========================================

    private void invalidateShaders() {
        ambientShader = null;
        outerGlowShader = null;
        coreAuraShader = null;
        coreShader = null;
        highlightShader = null;
        waveShader = null;
        ribbonShader = null;
        underlineShader = null;
    }

    private void ensureShaders(float cx, float cy, float coreRadius, float waveRadius, float min, float brandY) {
        float w = getWidth();
        float h = getHeight();

        if (w != cachedWidth
                || h != cachedHeight
                || Math.abs(coreRadius - cachedRadius) > 1.5f
                || Math.abs(waveRadius - cachedWaveRadius) > 1.5f) {
            cachedWidth = w;
            cachedHeight = h;
            cachedRadius = coreRadius;
            cachedWaveRadius = waveRadius;
            invalidateShaders();
        }

        if (ambientShader == null) {
            ambientShader = new RadialGradient(
                    cx, cy,
                    min * 0.58f,
                    new int[]{
                            Color.parseColor("#5538BDF8"),
                            Color.parseColor("#332D00A8"),
                            Color.TRANSPARENT
                    },
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP);
        }

        if (outerGlowShader == null) {
            outerGlowShader = new RadialGradient(
                    cx, cy,
                    Math.max(1f, coreRadius * 2.5f),
                    new int[]{
                            Color.parseColor("#6638BDF8"),
                            Color.parseColor("#227E22CE"),
                            Color.TRANSPARENT
                    },
                    null,
                    Shader.TileMode.CLAMP);
        }

        if (coreAuraShader == null) {
            coreAuraShader = new RadialGradient(
                    cx, cy,
                    Math.max(1f, coreRadius * 1.5f),
                    new int[]{
                            Color.parseColor("#7738BDF8"),
                            Color.parseColor("#443B82F6"),
                            Color.TRANSPARENT
                    },
                    null,
                    Shader.TileMode.CLAMP);
        }

        if (coreShader == null) {
            coreShader = new RadialGradient(
                    cx - coreRadius * 0.32f,
                    cy - coreRadius * 0.40f,
                    Math.max(1f, coreRadius * 1.8f),
                    new int[]{
                            Color.parseColor("#CC60DFFF"),
                            Color.parseColor("#663A2E83"),
                            Color.parseColor("#DD080E25"),
                            Color.parseColor("#EE020817")
                    },
                    null,
                    Shader.TileMode.CLAMP);
        }

        if (highlightShader == null) {
            highlightShader = new LinearGradient(
                    cx - coreRadius,
                    cy - coreRadius,
                    cx + coreRadius,
                    cy + coreRadius,
                    new int[]{
                            Color.parseColor("#66FFFFFF"),
                            Color.TRANSPARENT,
                            Color.parseColor("#2238BDF8")
                    },
                    null,
                    Shader.TileMode.CLAMP);
        }

        if (waveShader == null) {
            waveShader = new LinearGradient(
                    cx - waveRadius,
                    cy - waveRadius,
                    cx + waveRadius,
                    cy + waveRadius,
                    new int[]{
                            Color.parseColor("#38BDF8"),
                            Color.parseColor("#A855F7"),
                            Color.parseColor("#EC4899"),
                            Color.parseColor("#FACC15"),
                            Color.parseColor("#38BDF8")
                    },
                    null,
                    Shader.TileMode.CLAMP);
        }

        if (ribbonShader == null) {
            ribbonShader = new LinearGradient(
                    0f, cy - waveRadius,
                    w, cy + waveRadius,
                    new int[]{
                            Color.parseColor("#00D9FF"),
                            Color.parseColor("#8B5CF6"),
                            Color.parseColor("#F472B6"),
                            Color.parseColor("#38BDF8")
                    },
                    null,
                    Shader.TileMode.CLAMP);
        }

        if (underlineShader == null) {
            underlineShader = new LinearGradient(
                    cx - min * 0.32f, brandY,
                    cx + min * 0.32f, brandY,
                    new int[]{
                            Color.TRANSPARENT,
                            Color.parseColor("#38BDF8"),
                            Color.parseColor("#C084FC"),
                            Color.TRANSPARENT
                    },
                    null,
                    Shader.TileMode.CLAMP);
        }
    }

    // ==========================================
    // MAIN DRAWING ENGINE
    // ==========================================

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float min = Math.min(w, h);
        float cx = w * 0.5f;
        float cy = h * 0.43f;

        float radius = min * 0.145f * (1f + (smoothBass * 0.12f + beatPunch * 0.06f) * active);
        float waveRadius = radius + min * 0.22f * (0.25f + active * 0.75f);

        float brandSize = Math.max(18f, min * 0.043f);
        float brandY = Math.min(h - brandSize * 0.8f, cy + radius + waveRadius + brandSize * 1.45f);

        ensureShaders(cx, cy, radius, waveRadius, min, brandY);

        // 1. DEEP SPACE AMBIENT
        glow.setShader(ambientShader);
        glow.setAlpha((int) ((100 + smoothBass * 100) * (0.3f + active * 0.7f)));
        canvas.drawRect(0f, 0f, w, h, glow);
        glow.setShader(null);

        // 2. AURORA BACKGROUND RIBBONS
        drawAuroraRibbons(canvas, cy, min, w);

        // 3. PERSPECTIVE ORBIT RINGS
        drawOrbitRings(canvas, cx, cy, min);

        // 4. EXPANDING BEAT PULSE
        if (pulseProgress > 0f && active > 0.05f) {
            float pulseRadius = radius + pulseProgress * min * 0.34f;
            rim.setColor(Color.parseColor("#38BDF8"));
            rim.setStrokeWidth(2f + beatPunch * 1.2f);
            rim.setAlpha((int) ((1f - pulseProgress) * 195f * active));
            canvas.drawCircle(cx, cy, pulseRadius, rim);
        }

        // 5. NEBULA WAVE RING
        drawWaveRing(canvas, cx, cy, radius, waveRadius);

        // 6. OUTER GLOW
        glow.setShader(outerGlowShader);
        glow.setAlpha((int) (160 * active));
        canvas.drawCircle(cx, cy, radius * 2.5f, glow);
        glow.setShader(null);

        // 7. 3D GLASS CORE
        drawGlassCore(canvas, cx, cy, radius);

        // 8. FLOATING GLASS PARTICLES
        drawParticles(canvas, cx, cy, radius, min);

        // 9. CENTER MUSIC NOTE
        drawMusicNote(canvas, cx, cy, radius);

        // 10. REFLECTION LIGHT
        drawReflection(canvas, cx, cy, radius);

        // 11. BRANDING
        drawBrand(canvas, cx, min, brandSize, brandY);
    }

    // ==========================================
    // LAYER RENDERERS
    // ==========================================

    private void drawAuroraRibbons(Canvas canvas, float cy, float min, float width) {
        if (active <= 0.01f) return;

        ribbonPath.reset();
        for (int i = 0; i <= POINTS; i++) {
            float t = i / (float) POINTS;
            float x = t * width;
            float y = cy
                    + (float) Math.sin(t * 8f + phase * 0.65f) * min * 0.19f
                    + (float) Math.cos(t * 15f - phase) * min * 0.035f;

            if (i == 0) {
                ribbonPath.moveTo(x, y);
            } else {
                ribbonPath.lineTo(x, y);
            }
        }

        ribbon.setShader(ribbonShader);
        ribbon.setAlpha((int) (active * 100));
        canvas.drawPath(ribbonPath, ribbon);

        ribbonCore.setShader(ribbonShader);
        ribbonCore.setAlpha((int) (active * 190));
        canvas.drawPath(ribbonPath, ribbonCore);
    }

    private void drawOrbitRings(Canvas canvas, float cx, float cy, float min) {
        if (active <= 0.01f) return;

        float orbitY = cy + min * 0.08f;
        canvas.save();
        canvas.rotate(-12f + smoothTreble * 8f, cx, orbitY);

        for (int i = 0; i < 4; i++) {
            float r = min * (0.25f + i * 0.085f);
            oval.set(cx - r, orbitY - r * 0.32f, cx + r, orbitY + r * 0.32f);

            orbit.setColor(i % 2 == 0
                    ? Color.parseColor("#6638BDF8")
                    : Color.parseColor("#66C084FC"));
            orbit.setAlpha((int) ((40 + smoothTreble * 110) * active));
            orbit.setStrokeWidth(i == 0 ? 2f : 1f);
            canvas.drawOval(oval, orbit);
        }

        canvas.restore();
    }

    private void drawWaveRing(Canvas canvas, float cx, float cy, float radius, float waveRadius) {
        wavePath.reset();
        innerPath.reset();

        float base = radius + 10f;
        float visibilityScale = 0.25f + active * 0.75f;

        for (int i = 0; i <= POINTS; i++) {
            int index = i % POINTS;
            float angle = (i / (float) POINTS) * TWO_PI - HALF_PI;
            float amp = amplitudes[index];

            float outerR = base + amp * waveRadius;
            float innerR = base * 0.88f + amp * waveRadius * 0.42f;

            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);

            float x1 = cx + cos * outerR;
            float y1 = cy + sin * outerR;
            float x2 = cx + cos * innerR;
            float y2 = cy + sin * innerR;

            if (i == 0) {
                wavePath.moveTo(x1, y1);
                innerPath.moveTo(x2, y2);
            } else {
                wavePath.lineTo(x1, y1);
                innerPath.lineTo(x2, y2);
            }
        }

        wavePath.close();
        innerPath.close();

        wave.setShader(waveShader);
        wave.setAlpha((int) ((90 + smoothBass * 160) * visibilityScale));
        canvas.drawPath(wavePath, wave);

        waveInner.setColor(Color.parseColor("#C084FC"));
        waveInner.setAlpha((int) ((80 + smoothMid * 130) * visibilityScale));
        canvas.drawPath(innerPath, waveInner);
    }

    private void drawGlassCore(Canvas canvas, float cx, float cy, float radius) {
        // Core aura
        glow.setShader(coreAuraShader);
        glow.setAlpha(255);
        canvas.drawCircle(cx, cy, radius * 1.5f, glow);
        glow.setShader(null);

        // Glass body
        core.setShader(coreShader);
        core.setAlpha(255);
        canvas.drawCircle(cx, cy, radius, core);
        core.setShader(null);

        // Outer glass border
        rim.setColor(Color.parseColor("#BBDDFBFF"));
        rim.setStrokeWidth(2.4f);
        rim.setAlpha((int) (150 + smoothBass * 100));
        canvas.drawCircle(cx, cy, radius, rim);

        // Inner glass border
        rim.setColor(Color.parseColor("#8860A5FA"));
        rim.setStrokeWidth(1.2f);
        rim.setAlpha(180);
        canvas.drawCircle(cx, cy, radius * 0.91f, rim);

        // Specular highlight across glass body
        highlightPaint.setShader(highlightShader);
        highlightPaint.setAlpha(255);
        canvas.drawCircle(cx, cy, radius * 0.96f, highlightPaint);
        highlightPaint.setShader(null);

        // Top reflection arc
        reflection.setColor(Color.WHITE);
        reflection.setAlpha((int) (35 + smoothTreble * 60));
        oval.set(cx - radius * 0.60f,
                cy - radius * 0.82f,
                cx + radius * 0.30f,
                cy - radius * 0.48f);
        canvas.drawOval(oval, reflection);
    }

    private void drawParticles(Canvas canvas, float cx, float cy, float radius, float min) {
        if (active <= 0.01f) return;

        for (int i = 0; i < PARTICLES; i++) {
            float distance = radius + 15f + particleDistance[i] * min * 0.22f;
            float x = cx + (float) Math.cos(particleAngle[i]) * distance;
            float y = cy + (float) Math.sin(particleAngle[i]) * distance;

            particle.setColor(particleColors[i]);
            particle.setAlpha((int) ((45 + smoothTreble * 180) * active));

            float size = particleSize[i] * (0.7f + smoothTreble * 0.8f);
            canvas.drawCircle(x, y, size, particle);
        }
    }

    private void drawMusicNote(Canvas canvas, float cx, float cy, float radius) {
        float scale = radius * 0.50f * (1f + smoothBass * 0.08f);

        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(scale / 50f, scale / 50f);

        note.setColor(Color.WHITE);
        note.setAlpha((int) (150 + active * 105));
        canvas.drawPath(musicPath, note);

        core.setAlpha(255);
        canvas.drawCircle(-3f, 17f, 11f, core);
        canvas.drawCircle(27f, 10f, 11f, core);

        canvas.drawCircle(-3f, 17f, 9f, noteFill);
        canvas.drawCircle(27f, 10f, 9f, noteFill);

        canvas.restore();
    }

    private void drawReflection(Canvas canvas, float cx, float cy, float radius) {
        if (active <= 0.01f) return;

        float y = cy + radius * 2.3f;
        reflection.setColor(Color.parseColor("#38BDF8"));
        reflection.setAlpha((int) (45 * active));
        oval.set(cx - radius * 1.4f, y - 3f, cx + radius * 1.4f, y + 3f);
        canvas.drawOval(oval, reflection);
    }

    private void drawBrand(Canvas canvas, float cx, float min, float size, float y) {
        text.setTextSize(size);
        text.setColor(isNightMode
                ? Color.parseColor("#F1F5F9")
                : Color.parseColor("#0F172A"));
        text.setAlpha((int) (165 + smoothBass * 90));
        canvas.drawText(brandName, cx, y, text);

        underlinePaint.setShader(underlineShader);
        underlinePaint.setAlpha(220);
        canvas.drawLine(
                cx - min * 0.32f,
                y + size * 0.55f,
                cx + min * 0.32f,
                y + size * 0.55f,
                underlinePaint);
    }

    // ==========================================
    // CLEANUP
    // ==========================================

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        releaseVisualizer();

        if (frameAnimator != null) {
            frameAnimator.cancel();
        }
        if (stateAnimator != null) {
            stateAnimator.cancel();
        }
        if (switchAnimator != null) {
            switchAnimator.cancel();
        }
    }
}
