package com.ai.app.my;

import android.Manifest;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.audiofx.Visualizer;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

public class HologramBeatVisualizerView extends View {

    private static final int BAR_COUNT = 68;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint brandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] barLevels = new float[BAR_COUNT];
    private final float[] barTargets = new float[BAR_COUNT];

    private String brandName = "🤩_SAYEM_🥰";

    private float beatLevel = 0.06f;
    private float echoLevel = 0.06f;
    private float sizzleLevel = 0.06f;
    private float prevLowEnergy = 0f;
    private float kickPunch = 0f;

    private float smoothBeat = 0.06f;
    private float smoothEcho = 0.06f;
    private float smoothSizzle = 0.06f;

    private float timePhase = 0f;
    private float activeLerp = 0f;
    private float switchBoost = 0f;

    private boolean isPlaying = false;
    private boolean isNightMode = true;
    private boolean visualizerReady = false;

    private Visualizer audioVisualizer;
    private int currentSessionId = 0;
    private int lastSamplingRate = 44100;

    private ValueAnimator frameAnimator;
    private ValueAnimator stateAnimator;
    private ValueAnimator switchAnimator;

    public HologramBeatVisualizerView(Context context) {
        super(context);
        init();
    }

    public HologramBeatVisualizerView(Context context, AttributeSet attrs) {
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

        bgPaint.setStyle(Paint.Style.FILL);

        barPaint.setStyle(Paint.Style.FILL);

        glowBarPaint.setStyle(Paint.Style.FILL);
        glowBarPaint.setMaskFilter(new BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL));

        brandPaint.setStyle(Paint.Style.FILL);
        brandPaint.setTextAlign(Paint.Align.CENTER);
        brandPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        brandPaint.setLetterSpacing(0.08f);

        frameAnimator = ValueAnimator.ofFloat(0f, 1f);
        frameAnimator.setDuration(1000);
        frameAnimator.setRepeatCount(ValueAnimator.INFINITE);
        frameAnimator.setInterpolator(new LinearInterpolator());
        frameAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                timePhase += isPlaying ? (0.055f + smoothBeat * 0.085f + smoothSizzle * 0.045f) : 0.008f;
                updateAudioAndBars();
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
                    float peak = 0f;
                    for (int i = 0; i < waveform.length; i++) {
                        float sample = Math.abs(((waveform[i] & 0xFF) - 128) / 128f);
                        if (sample > peak) peak = sample;
                        sumSq += sample * sample;
                    }
                    float rms = (float) Math.sqrt(sumSq / waveform.length);
                    float rawBeat = clamp01((rms * 0.65f + peak * 0.55f) * 2.4f);

                    if (rawBeat - prevLowEnergy > 0.14f) {
                        kickPunch = Math.max(kickPunch, clamp01((rawBeat - prevLowEnergy) * 2.2f));
                    }
                    prevLowEnergy = rawBeat;
                    beatLevel = Math.max(beatLevel * 0.55f, rawBeat);
                }

                @Override
                public void onFftDataCapture(Visualizer visualizer, byte[] fft, int samplingRate) {
                    if (!isPlaying || fft == null || fft.length < 6) return;
                    if (samplingRate > 0) lastSamplingRate = samplingRate;

                    int numBins = fft.length / 2;
                    float nyquistHz = (lastSamplingRate / 2000f) * 0.5f;
                    float binWidthHz = nyquistHz / Math.max(1, numBins);

                    int lowStart = 1;
                    int lowEnd = Math.max(lowStart + 1, Math.min(numBins - 1, (int) (260f / binWidthHz)));
                    int midEnd = Math.max(lowEnd + 2, Math.min(numBins - 1, (int) (4200f / binWidthHz)));
                    int highEnd = Math.min(numBins, (int) (15000f / binWidthHz));
                    if (highEnd <= midEnd) highEnd = numBins;

                    float lowMag = averageBandMagnitude(fft, lowStart, lowEnd);
                    float midMag = averageBandMagnitude(fft, lowEnd, midEnd);
                    float highMag = averageBandMagnitude(fft, midEnd, highEnd);

                    float rawLow = clamp01((float) Math.log1p(lowMag * 0.36f) * 0.74f);
                    float rawMid = clamp01((float) Math.log1p(midMag * 0.38f) * 0.72f);
                    float rawHigh = clamp01((float) Math.log1p(highMag * 0.55f) * 0.82f);

                    if (rawLow - prevLowEnergy > 0.13f) {
                        kickPunch = Math.max(kickPunch, clamp01((rawLow - prevLowEnergy) * 2.4f));
                    }
                    prevLowEnergy = rawLow;

                    beatLevel = Math.max(beatLevel * 0.56f, rawLow);
                    echoLevel = Math.max(echoLevel * 0.62f, rawMid);
                    sizzleLevel = Math.max(sizzleLevel * 0.50f, rawHigh);

                    int span = Math.max(1, numBins - 1);
                    for (int i = 0; i < BAR_COUNT; i++) {
                        float t = i / (float) Math.max(1, BAR_COUNT - 1);
                        int binIdx = 1 + (int) (Math.pow(t, 1.3f) * (span - 1));
                        int fftIdx = binIdx * 2;
                        if (fftIdx + 1 < fft.length) {
                            float mag = (float) Math.hypot(fft[fftIdx], fft[fftIdx + 1]);
                            float binVal = clamp01((float) Math.log1p(mag * 0.34f) * 0.82f);
                            barTargets[i] = Math.max(barTargets[i] * 0.50f, binVal);
                        }
                    }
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
            float weight = 1f + (k / (float) Math.max(1, endBin)) * 0.75f;
            sum += mag * weight;
            count++;
        }
        return count > 0 ? (sum / count) : 0f;
    }

    private float clamp01(float v) {
        return v < 0f ? 0f : Math.min(1f, v);
    }

    public void releaseVisualizer() {
        if (audioVisualizer != null) {
            try {
                audioVisualizer.setEnabled(false);
                audioVisualizer.release();
            } catch (Exception ignored) {}
            audioVisualizer = null;
        }
        visualizerReady = false;
    }

    private void updateAudioAndBars() {
        if (!isPlaying) {
            beatLevel *= 0.80f;
            echoLevel *= 0.80f;
            sizzleLevel *= 0.80f;
            kickPunch *= 0.75f;
            for (int i = 0; i < BAR_COUNT; i++) {
                barTargets[i] *= 0.78f;
            }
        } else if (!visualizerReady) {
            float beatWave = (float) Math.pow(Math.abs(Math.sin(timePhase * 2.5f)), 2.2);
            beatLevel = 0.16f + 0.64f * beatWave;
            echoLevel = 0.16f + 0.50f * (float) Math.abs(Math.cos(timePhase * 1.7f));
            sizzleLevel = 0.14f + 0.58f * (float) Math.abs(Math.sin(timePhase * 6.4f));
            if (beatWave > 0.88f && kickPunch < 0.35f) {
                kickPunch = 0.65f;
            }
            for (int i = 0; i < BAR_COUNT; i++) {
                float pNorm = i / (float) Math.max(1, BAR_COUNT - 1);
                float env = (float) Math.pow(1f - pNorm, 1.35f);
                float wave = 0.45f + 0.55f * (float) Math.abs(Math.sin(timePhase * 4.2f - i * 0.45f));
                barTargets[i] = clamp01(beatLevel * (0.25f + 0.75f * env) * wave);
            }
        } else {
            beatLevel *= 0.88f;
            echoLevel *= 0.88f;
            sizzleLevel *= 0.86f;
            kickPunch *= 0.82f;
            for (int i = 0; i < BAR_COUNT; i++) {
                barTargets[i] *= 0.86f;
            }
        }

        float targetBeat = clamp01(beatLevel + kickPunch * 0.45f + switchBoost * 0.42f);
        float targetEcho = clamp01(echoLevel + kickPunch * 0.20f);
        float targetSizzle = clamp01(sizzleLevel + kickPunch * 0.25f + switchBoost * 0.35f);

        smoothBeat += (targetBeat - smoothBeat) * 0.62f;
        smoothEcho += (targetEcho - smoothEcho) * 0.46f;
        smoothSizzle += (targetSizzle - smoothSizzle) * 0.64f;

        for (int i = 0; i < BAR_COUNT; i++) {
            float posNorm = i / (float) Math.max(1, BAR_COUNT - 1);
            // ডানদিকে ধীরে ধীরে ছোট ও ডট-আকারে মিলিয়ে যাওয়ার প্রোফাইল
            float tailFade = (float) Math.pow(1f - posNorm * 0.82f, 1.45f);
            float bandEnergy = (posNorm < 0.33f) ? smoothBeat : ((posNorm < 0.66f) ? smoothEcho : smoothSizzle);
            float ripple = 0.55f + 0.45f * (float) Math.abs(Math.sin(timePhase * 5.0f - i * 0.48f));
            float combinedTarget = clamp01((Math.max(barTargets[i] * 1.18f, bandEnergy * ripple) + kickPunch * 0.25f) * tailFade);

            float speed = combinedTarget > barLevels[i] ? 0.68f : 0.30f;
            barLevels[i] += (combinedTarget - barLevels[i]) * speed;
        }
    }

    public void setNightMode(boolean nightMode) {
        if (this.isNightMode == nightMode) return;
        this.isNightMode = nightMode;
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
        stateAnimator.setDuration(300);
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
        switchBoost = 1f;
        kickPunch = 0.85f;
        beatLevel = clamp01(beatLevel + 0.50f);
        sizzleLevel = clamp01(sizzleLevel + 0.45f);
        if (switchAnimator != null) switchAnimator.cancel();
        switchAnimator = ValueAnimator.ofFloat(1f, 0f);
        switchAnimator.setDuration(450);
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

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        // গাঢ় ব্যাকগ্রাউন্ড (নাইট মোডে কালো/খুব গাঢ়, ডে মোডে হালকা নীলচে)
        bgPaint.setColor(isNightMode ? Color.parseColor("#000000") : Color.parseColor("#EEF4FF"));
        canvas.drawRect(0f, 0f, w, h, bgPaint);

        float centerY = h * 0.46f;
        float horizontalPad = w * 0.08f;
        float usableW = Math.max(60f, w - horizontalPad * 2f);
        float stepX = usableW / (float) Math.max(1, BAR_COUNT - 1);
        float barThickness = Math.max(3f, Math.min(stepX * 0.46f, w * 0.0065f));
        float maxHalfHeight = h * 0.30f * (0.25f + 0.75f * activeLerp);

        int activeBlue = isNightMode ? Color.parseColor("#2563EB") : Color.parseColor("#1D4ED8");
        int brightBlue = isNightMode ? Color.parseColor("#3B82F6") : Color.parseColor("#2563EB");

        for (int i = 0; i < BAR_COUNT; i++) {
            float posNorm = i / (float) Math.max(1, BAR_COUNT - 1);
            float x = horizontalPad + i * stepX;

            float level = barLevels[i];
            float halfH;

            if (posNorm > 0.62f && level < 0.16f) {
                // ডানদিকের সূক্ষ্ম ডট/ক্ষুদ্র পালস
                halfH = barThickness * (0.55f + level * 2.2f);
            } else {
                halfH = Math.max(barThickness * 0.65f, level * maxHalfHeight);
            }

            float top = centerY - halfH;
            float bottom = centerY + halfH;
            float cornerR = barThickness * 0.5f;

            // বাম দিকের হাই-এনার্জি বারে হালকা ব্লু গ্লো
            if (level > 0.35f && activeLerp > 0.05f) {
                glowBarPaint.setColor(brightBlue);
                glowBarPaint.setAlpha((int) Math.min(170, level * 165 * activeLerp));
                canvas.drawRoundRect(x - barThickness * 0.65f, top, x + barThickness * 0.65f, bottom, cornerR, cornerR, glowBarPaint);
            }

            barPaint.setColor(posNorm < 0.35f ? brightBlue : activeBlue);
            int alpha = (int) Math.min(255, Math.max(95, (140 + level * 115) * (0.4f + 0.6f * activeLerp)));
            barPaint.setAlpha(alpha);
            canvas.drawRoundRect(x - barThickness * 0.5f, top, x + barThickness * 0.5f, bottom, cornerR, cornerR, barPaint);
        }

        // নিচে ব্র্যান্ড নেম: 🤩_SAYEM_🥰
        float minDim = Math.min(w, h);
        float textSize = Math.max(20f, minDim * 0.042f);
        brandPaint.setTextSize(textSize);
        brandPaint.setColor(isNightMode ? Color.parseColor("#E2E8F0") : Color.parseColor("#0F172A"));
        brandPaint.setAlpha((int) Math.min(255, 185 + smoothBeat * 70));
        float brandY = Math.min(h - (textSize * 0.85f), centerY + maxHalfHeight + (textSize * 1.55f));
        canvas.drawText(brandName, w * 0.5f, brandY, brandPaint);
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
