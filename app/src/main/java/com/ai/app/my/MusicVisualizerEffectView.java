package com.ai.app.my;

import android.Manifest;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import java.util.Random;

public class MusicVisualizerEffectView extends View {

    private static final int RADIAL_BARS = 60;
    private static final int SPARK_COUNT = 34;

    private final Paint bgGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shockwavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint radialBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint brandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] barLevels = new float[RADIAL_BARS];
    private final float[] sparkAngle = new float[SPARK_COUNT];
    private final float[] sparkSpeed = new float[SPARK_COUNT];
    private final float[] sparkRadius = new float[SPARK_COUNT];
    private final float[] sparkOrbitSeed = new float[SPARK_COUNT];

    private final Random random = new Random();

    private String brandName = "SAYEM6T9";

    // রিয়েল অডিও ব্যান্ড লেভেল (0f .. 1f)
    private float beatLevel = 0.05f;
    private float echoLevel = 0.05f;
    private float sizzleLevel = 0.05f;

    private float smoothBeat = 0.05f;
    private float smoothEcho = 0.05f;
    private float smoothSizzle = 0.05f;
    private float shockwaveProgress = 0f;

    private float timePhase = 0f;
    private float activeLerp = 0f;
    private float switchPulse = 0f;

    private boolean isPlaying = false;
    private boolean isNightMode = true;
    private boolean visualizerReady = false;

    private Visualizer audioVisualizer;
    private int currentSessionId = 0;
    private int lastSamplingRate = 44100;

    private RadialGradient cachedBgShader;
    private float cachedCx = -1f;
    private float cachedCy = -1f;
    private float cachedRadius = -1f;
    private boolean cachedNightMode = true;

    private ValueAnimator frameAnimator;
    private ValueAnimator stateAnimator;
    private ValueAnimator switchAnimator;

    public MusicVisualizerEffectView(Context context) {
        super(context);
        init();
    }

    public MusicVisualizerEffectView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public void setBrandName(String brandName) {
        if (brandName != null && !brandName.trim().isEmpty()) {
            this.brandName = brandName.trim();
            invalidate();
        }
    }

    private void init() {
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        outerRingPaint.setStyle(Paint.Style.STROKE);
        outerRingPaint.setStrokeWidth(5f);
        outerRingPaint.setMaskFilter(new BlurMaskFilter(14f, BlurMaskFilter.Blur.NORMAL));

        innerRingPaint.setStyle(Paint.Style.STROKE);
        innerRingPaint.setStrokeWidth(2.5f);

        shockwavePaint.setStyle(Paint.Style.STROKE);
        shockwavePaint.setStrokeWidth(3f);
        shockwavePaint.setMaskFilter(new BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL));

        radialBarPaint.setStyle(Paint.Style.STROKE);
        radialBarPaint.setStrokeCap(Paint.Cap.ROUND);

        sparkPaint.setStyle(Paint.Style.FILL);
        sparkPaint.setMaskFilter(new BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL));

        brandPaint.setStyle(Paint.Style.FILL);
        brandPaint.setTextAlign(Paint.Align.CENTER);
        brandPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        brandPaint.setLetterSpacing(0.14f);

        for (int i = 0; i < SPARK_COUNT; i++) {
            sparkAngle[i] = random.nextFloat() * (float) (Math.PI * 2);
            sparkSpeed[i] = 0.015f + random.nextFloat() * 0.035f;
            sparkRadius[i] = 2.2f + random.nextFloat() * 4.2f;
            sparkOrbitSeed[i] = random.nextFloat();
        }

        frameAnimator = ValueAnimator.ofFloat(0f, 1f);
        frameAnimator.setDuration(1000);
        frameAnimator.setRepeatCount(ValueAnimator.INFINITE);
        frameAnimator.setInterpolator(new LinearInterpolator());
        frameAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                timePhase += isPlaying ? (0.045f + smoothBeat * 0.06f + smoothSizzle * 0.03f) : 0.01f;
                updateLevelsAndVisuals();
                invalidate();
            }
        });
    }

    private boolean hasRecordAudioPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public void attachAudioSession(int audioSessionId) {
        int safeSession = Math.max(0, audioSessionId);
        if (!hasRecordAudioPermission()) {
            releaseVisualizer();
            visualizerReady = false;
            return;
        }

        if (audioVisualizer != null && currentSessionId == safeSession && visualizerReady) {
            return;
        }

        currentSessionId = safeSession;
        releaseVisualizer();
        visualizerReady = false;

        try {
            audioVisualizer = new Visualizer(currentSessionId);
            int[] range = Visualizer.getCaptureSizeRange();
            // বড় capture size (যেমন 512 বা 1024) নিলে লো-ফ্রিকোয়েন্সি বেজ বিনগুলো আরও পরিষ্কার ধরা পড়ে
            int capSize = 512;
            if (range != null && range.length > 1) {
                capSize = Math.min(range[1], Math.max(range[0], 512));
            }
            audioVisualizer.setCaptureSize(capSize);

            audioVisualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform, int samplingRate) {
                    if (!isPlaying || waveform == null || waveform.length == 0) return;
                    if (samplingRate > 0) lastSamplingRate = samplingRate;

                    float sumSq = 0f;
                    for (int i = 0; i < waveform.length; i++) {
                        float sample = ((waveform[i] & 0xFF) - 128) / 128f;
                        sumSq += sample * sample;
                    }
                    float rms = (float) Math.sqrt(sumSq / waveform.length);
                    // RMS থ্রেশহোল্ড দিয়ে নীরবতা বা হালকা নয়েজ ফিল্টার করা হয়েছে
                    float rawBeat = clamp01((rms - 0.02f) * 3.8f);
                    beatLevel = Math.max(beatLevel * 0.65f, rawBeat);
                }

                @Override
                public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
                    if (!isPlaying || fft == null || fft.length < 6) return;
                    if (samplingRate > 0) lastSamplingRate = samplingRate;

                    // Android FFT format:
                    // fft[0] = DC, fft[1] = Nyquist
                    // bin k (k = 1 .. n/2 - 1) -> real = fft[2*k], imag = fft[2*k + 1]
                    int numBins = fft.length / 2;
                    float nyquistHz = (lastSamplingRate / 2000f) * 0.5f; // mHz -> Hz
                    float binWidthHz = nyquistHz / Math.max(1, numBins);

                    int lowStart = 1;
                    int lowEnd = Math.max(lowStart + 1, Math.min(numBins - 1, (int) (250f / binWidthHz)));
                    int midEnd = Math.max(lowEnd + 2, Math.min(numBins - 1, (int) (4000f / binWidthHz)));
                    int highEnd = Math.min(numBins, (int) (14000f / binWidthHz));
                    if (highEnd <= midEnd) highEnd = numBins;

                    float lowMag = averageBandMagnitude(fft, lowStart, lowEnd);
                    float midMag = averageBandMagnitude(fft, lowEnd, midEnd);
                    float highMag = averageBandMagnitude(fft, midEnd, highEnd);

                    // লগারিদমিক-ঘেঁষা সেন্সিটিভিটি স্কেলিং যাতে নরম বেজ ও হাই-হ্যাট দুটোই স্পষ্ট বোঝা যায়
                    float rawLow = clamp01((float) Math.log1p(lowMag * 0.25f) * 0.58f);
                    float rawMid = clamp01((float) Math.log1p(midMag * 0.30f) * 0.62f);
                    float rawHigh = clamp01((float) Math.log1p(highMag * 0.45f) * 0.72f);

                    beatLevel = Math.max(beatLevel * 0.64f, Math.max(beatLevel * 0.3f, rawLow));
                    echoLevel = Math.max(echoLevel * 0.68f, rawMid);
                    sizzleLevel = Math.max(sizzleLevel * 0.56f, rawHigh);
                }
            }, Visualizer.getMaxCaptureRate() / 2, true, true);

            audioVisualizer.setEnabled(isPlaying);
            visualizerReady = true;
        } catch (Exception ignored) {
            audioVisualizer = null;
            visualizerReady = false;
        }
    }

    private float averageBandMagnitude(byte[] fft, int startBin, int endBin) {
        if (endBin <= startBin) return 0f;
        float sum = 0f;
        int count = 0;
        for (int k = startBin; k < endBin; k++) {
            int idx = k * 2;
            if (idx + 1 >= fft.length) break;
            float re = fft[idx];
            float im = fft[idx + 1];
            float mag = (float) Math.hypot(re, im);
            // উচ্চ ফ্রিকোয়েন্সিতে স্বাভাবিক রোল-অফ পুষিয়ে দিতে সামান্য ওয়েট
            float weight = 1f + (k / (float) Math.max(1, endBin)) * 0.65f;
            sum += mag * weight;
            count++;
        }
        return count > 0 ? (sum / count) : 0f;
    }

    private float clamp01(float value) {
        if (value < 0f) return 0f;
        if (value > 1f) return 1f;
        return value;
    }

    private void releaseVisualizer() {
        if (audioVisualizer != null) {
            try {
                audioVisualizer.setEnabled(false);
                audioVisualizer.release();
            } catch (Exception ignored) {}
            audioVisualizer = null;
        }
    }

    private void updateLevelsAndVisuals() {
        if (!isPlaying) {
            beatLevel *= 0.82f;
            echoLevel *= 0.82f;
            sizzleLevel *= 0.82f;
            shockwaveProgress = 0f;
        } else if (!visualizerReady) {
            // পারমিশন না থাকলে বা সেশন না পেলে নরম সিমুলেশন ফলব্যাক
            beatLevel = 0.16f + 0.45f * (float) Math.pow(Math.abs(Math.sin(timePhase * 2.2f)), 2.0);
            echoLevel = 0.16f + 0.38f * (float) Math.abs(Math.cos(timePhase * 1.5f));
            sizzleLevel = 0.12f + 0.42f * (float) Math.abs(Math.sin(timePhase * 5.8f));
        } else {
            // রিয়েল অডিও মোডে নয়েজ ফ্লোর কমাতে হালকা ক্ষয়
            beatLevel *= 0.92f;
            echoLevel *= 0.92f;
            sizzleLevel *= 0.90f;
        }

        float targetBeat = clamp01(beatLevel + switchPulse * 0.38f);
        float targetEcho = clamp01(echoLevel);
        float targetSizzle = clamp01(sizzleLevel + switchPulse * 0.32f);

        smoothBeat += (targetBeat - smoothBeat) * 0.50f;
        smoothEcho += (targetEcho - smoothEcho) * 0.38f;
        smoothSizzle += (targetSizzle - smoothSizzle) * 0.56f;

        if (isPlaying && smoothBeat > 0.52f && shockwaveProgress <= 0.05f) {
            shockwaveProgress = 0.06f;
        }
        if (shockwaveProgress > 0f) {
            shockwaveProgress += 0.055f;
            if (shockwaveProgress >= 1f) {
                shockwaveProgress = 0f;
            }
        }

        for (int i = 0; i < RADIAL_BARS; i++) {
            float posNorm = i / (float) RADIAL_BARS;
            float bandEnergy;
            float waveMod;

            if (posNorm < 0.34f) {
                // Beat zone (Low / Bass)
                bandEnergy = smoothBeat;
                waveMod = visualizerReady
                        ? (0.78f + 0.22f * (float) Math.abs(Math.sin(timePhase * 2.4f + i * 0.35f)))
                        : (0.55f + 0.45f * (float) Math.abs(Math.sin(timePhase * 2.6f + i * 0.4f)));
            } else if (posNorm < 0.67f) {
                // Echo zone (Mid / Vocal & Harmony)
                bandEnergy = smoothEcho;
                waveMod = visualizerReady
                        ? (0.75f + 0.25f * (float) Math.abs(Math.sin(timePhase * 1.8f - i * 0.3f)))
                        : (0.50f + 0.50f * (float) Math.abs(Math.sin(timePhase * 1.9f - i * 0.35f)));
            } else {
                // Chin-Chin / Sizzle zone (High / Treble)
                bandEnergy = smoothSizzle;
                waveMod = visualizerReady
                        ? (0.70f + 0.30f * (float) Math.abs(Math.cos(timePhase * 6.5f + i * 0.75f)))
                        : (0.35f + 0.65f * (float) Math.abs(Math.cos(timePhase * 7.2f + i * 0.85f)));
            }

            float targetBar = clamp01(bandEnergy * waveMod * 1.12f);
            float speed = targetBar > barLevels[i] ? 0.58f : 0.26f;
            barLevels[i] += (targetBar - barLevels[i]) * speed;
        }

        for (int i = 0; i < SPARK_COUNT; i++) {
            sparkAngle[i] += sparkSpeed[i] * (0.5f + smoothSizzle * 3.0f) * (isPlaying ? 1f : 0.12f);
        }
    }

    public void setNightMode(boolean nightMode) {
        if (this.isNightMode == nightMode) return;
        this.isNightMode = nightMode;
        cachedBgShader = null;
        invalidate();
    }

    public void setPlayingState(boolean playing) {
        if (this.isPlaying == playing) return;
        this.isPlaying = playing;

        if (playing && !visualizerReady && hasRecordAudioPermission()) {
            attachAudioSession(currentSessionId);
        } else if (audioVisualizer != null) {
            try {
                audioVisualizer.setEnabled(playing);
            } catch (Exception ignored) {}
        }

        if (stateAnimator != null) stateAnimator.cancel();
        stateAnimator = ValueAnimator.ofFloat(activeLerp, playing ? 1f : 0f);
        stateAnimator.setDuration(350);
        stateAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        stateAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                activeLerp = (float) animation.getAnimatedValue();
                invalidate();
            }
        });
        stateAnimator.start();

        if (playing) {
            if (!frameAnimator.isStarted()) frameAnimator.start();
        } else {
            frameAnimator.cancel();
            invalidate();
        }
    }

    public void triggerTrackChangeAction() {
        switchPulse = 1f;
        shockwaveProgress = 0.08f;
        beatLevel = clamp01(beatLevel + 0.45f);
        sizzleLevel = clamp01(sizzleLevel + 0.40f);
        if (switchAnimator != null) switchAnimator.cancel();
        switchAnimator = ValueAnimator.ofFloat(1f, 0f);
        switchAnimator.setDuration(480);
        switchAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        switchAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                switchPulse = (float) animation.getAnimatedValue();
                invalidate();
            }
        });
        switchAnimator.start();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w * 0.5f;
        float cy = h * 0.47f;
        float minDim = Math.min(w, h);
        float baseRadius = minDim * 0.14f;
        float glowRadius = minDim * (0.52f + smoothBeat * 0.24f);

        // ১. ডায়নামিক নিয়ন অরা ব্যাকগ্রাউন্ড (প্রয়োজনে ক্যাশ রিফ্রেশ)
        if (cachedBgShader == null
                || Math.abs(cx - cachedCx) > 1f
                || Math.abs(cy - cachedCy) > 1f
                || Math.abs(glowRadius - cachedRadius) > 8f
                || cachedNightMode != isNightMode) {
            int aura1 = isNightMode ? Color.parseColor("#7700E5FF") : Color.parseColor("#330284C7");
            int aura2 = isNightMode ? Color.parseColor("#55C026D3") : Color.parseColor("#229333EA");
            cachedBgShader = new RadialGradient(
                    cx, cy, glowRadius,
                    new int[]{aura1, aura2, Color.TRANSPARENT},
                    new float[]{0f, 0.56f, 1f},
                    Shader.TileMode.CLAMP
            );
            cachedCx = cx;
            cachedCy = cy;
            cachedRadius = glowRadius;
            cachedNightMode = isNightMode;
        }
        bgGlowPaint.setShader(cachedBgShader);
        bgGlowPaint.setAlpha((int) Math.min(255, (75 + smoothBeat * 155) * (0.3f + 0.7f * activeLerp)));
        canvas.drawRect(0f, 0f, w, h, bgGlowPaint);
        bgGlowPaint.setShader(null);

        // ২. বিট শকওয়েভ রিং
        if (shockwaveProgress > 0f && activeLerp > 0.05f) {
            float waveRadius = baseRadius + shockwaveProgress * (minDim * 0.34f);
            shockwavePaint.setColor(Color.parseColor("#22D3EE"));
            shockwavePaint.setAlpha((int) ((1f - shockwaveProgress) * 180 * activeLerp));
            canvas.drawCircle(cx, cy, waveRadius, shockwavePaint);
        }

        // ৩. ৩-জোন রেডিয়াল স্পেকট্রাম বার (Beat • Echo • Chin-Chin)
        float maxSpikeLen = minDim * 0.25f * (0.2f + 0.8f * activeLerp);
        float strokeW = Math.max(4.5f, minDim * 0.011f);
        radialBarPaint.setStrokeWidth(strokeW);

        for (int i = 0; i < RADIAL_BARS; i++) {
            float posNorm = i / (float) RADIAL_BARS;
            double theta = (posNorm * Math.PI * 2.0) - (Math.PI / 2.0);
            float level = barLevels[i];
            float barLen = 5f + level * maxSpikeLen;

            float innerR = baseRadius + 8f + (smoothBeat * 6f * activeLerp);
            float startX = cx + (float) Math.cos(theta) * innerR;
            float startY = cy + (float) Math.sin(theta) * innerR;
            float endX = cx + (float) Math.cos(theta) * (innerR + barLen);
            float endY = cy + (float) Math.sin(theta) * (innerR + barLen);

            if (posNorm < 0.34f) {
                radialBarPaint.setColor(Color.parseColor("#00F0FF")); // Beat: নিয়ন সায়ান
            } else if (posNorm < 0.67f) {
                radialBarPaint.setColor(Color.parseColor("#D946EF")); // Echo: ইলেকট্রিক ম্যাজেন্টা
            } else {
                radialBarPaint.setColor(Color.parseColor("#FACC15")); // Chin-Chin: নিয়ন গোল্ড
            }

            radialBarPaint.setAlpha((int) Math.min(255, (105 + level * 150) * (0.3f + 0.7f * activeLerp)));
            canvas.drawLine(startX, startY, endX, endY, radialBarPaint);
        }

        // ৪. পালসিং নিয়ন ডুয়াল রিং
        float beatScale = 1f + smoothBeat * 0.24f * activeLerp;
        outerRingPaint.setColor(isNightMode ? Color.parseColor("#22D3EE") : Color.parseColor("#0284C7"));
        outerRingPaint.setAlpha((int) Math.min(255, (130 + smoothBeat * 125) * (0.35f + 0.65f * activeLerp)));
        canvas.drawCircle(cx, cy, baseRadius * beatScale, outerRingPaint);

        innerRingPaint.setColor(isNightMode ? Color.parseColor("#F472B6") : Color.parseColor("#9333EA"));
        innerRingPaint.setAlpha((int) Math.min(255, (120 + smoothEcho * 135) * (0.35f + 0.65f * activeLerp)));
        canvas.drawCircle(cx, cy, baseRadius * 0.74f * (1f + smoothEcho * 0.14f * activeLerp), innerRingPaint);

        // ৫. চিন-চিন ফ্লোটিং পার্টিকেল
        float orbitSpan = minDim * (0.22f + smoothSizzle * 0.18f);
        for (int i = 0; i < SPARK_COUNT; i++) {
            float orbitDist = baseRadius + 14f + (sparkOrbitSeed[i] * orbitSpan);
            float sx = cx + (float) Math.cos(sparkAngle[i]) * orbitDist;
            float sy = cy + (float) Math.sin(sparkAngle[i]) * orbitDist;

            sparkPaint.setColor(i % 3 == 0
                    ? Color.parseColor("#FACC15")
                    : (i % 3 == 1 ? Color.parseColor("#22D3EE") : Color.parseColor("#F472B6")));
            sparkPaint.setAlpha((int) Math.min(255, (75 + smoothSizzle * 180) * activeLerp));
            canvas.drawCircle(sx, sy, sparkRadius[i] * (0.65f + smoothSizzle * 0.95f), sparkPaint);
        }

        // ৬. ব্র্যান্ড নেম: SAYEM6T9
        float textSize = Math.max(22f, minDim * 0.044f);
        brandPaint.setTextSize(textSize);
        brandPaint.setColor(isNightMode ? Color.parseColor("#E2E8F0") : Color.parseColor("#0F172A"));
        brandPaint.setAlpha((int) Math.min(255, 165 + smoothBeat * 75));
        float brandY = Math.min(h - (textSize * 0.9f), cy + baseRadius * beatScale + maxSpikeLen + (textSize * 1.45f));
        canvas.drawText(brandName, cx, brandY, brandPaint);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        releaseVisualizer();
        if (frameAnimator != null) frameAnimator.cancel();
        if (stateAnimator != null) stateAnimator.cancel();
        if (switchAnimator != null) switchAnimator.cancel();
    }
}
