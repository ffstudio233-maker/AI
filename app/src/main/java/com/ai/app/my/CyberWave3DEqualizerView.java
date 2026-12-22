package com.ai.app.my;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.audiofx.Visualizer;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.Random;

public class CyberWave3DEqualizerView extends View {

    private static final int BAR_COUNT = 36;
    private static final int PARTICLE_COUNT = 22;

    private final Paint bgGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbitRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] barLevels = new float[BAR_COUNT];
    private final float[] barTargets = new float[BAR_COUNT];
    private final float[] particleAngles = new float[PARTICLE_COUNT];
    private final float[] particleRadii = new float[PARTICLE_COUNT];
    private final float[] particleSpeeds = new float[PARTICLE_COUNT];
    private final float[] particleSizes = new float[PARTICLE_COUNT];

    private final RectF orbitRect = new RectF();
    private final Random random = new Random();

    private Visualizer visualizer;
    private int attachedSessionId = -1;
    private boolean isPlaying = false;
    private boolean isNightMode = true;
    private float phase = 0f;
    private float beatEnergy = 0.25f;

    private final ValueAnimator tickerAnimator;

    public CyberWave3DEqualizerView(Context context) {
        super(context);
        tickerAnimator = createTicker();
        init();
    }

    public CyberWave3DEqualizerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        tickerAnimator = createTicker();
        init();
    }

    private ValueAnimator createTicker() {
        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1000L);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                stepFrame();
                invalidate();
            }
        });
        return anim;
    }

    private void init() {
        orbitRingPaint.setStyle(Paint.Style.STROKE);
        orbitRingPaint.setStrokeCap(Paint.Cap.ROUND);

        barPaint.setStyle(Paint.Style.FILL);
        barPaint.setStrokeCap(Paint.Cap.ROUND);

        corePaint.setStyle(Paint.Style.FILL);
        particlePaint.setStyle(Paint.Style.FILL);
        badgePaint.setStyle(Paint.Style.FILL);

        badgeTextPaint.setTextAlign(Paint.Align.CENTER);
        badgeTextPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));

        for (int i = 0; i < BAR_COUNT; i++) {
            barLevels[i] = 0.15f + (i % 5) * 0.06f;
            barTargets[i] = barLevels[i];
        }

        for (int i = 0; i < PARTICLE_COUNT; i++) {
            particleAngles[i] = (float) ((i * 2.0 * Math.PI) / PARTICLE_COUNT);
            particleRadii[i] = 0.62f + (i % 4) * 0.10f;
            particleSpeeds[i] = 0.015f + (i % 5) * 0.004f;
            particleSizes[i] = 3.5f + (i % 3) * 1.8f;
        }
    }

    public void setNightMode(boolean nightMode) {
        this.isNightMode = nightMode;
        invalidate();
    }

    public void setPlayingState(boolean playing) {
        this.isPlaying = playing;
        if (playing) {
            if (!tickerAnimator.isStarted()) {
                tickerAnimator.start();
            }
        } else {
            beatEnergy = 0.18f;
        }
        invalidate();
    }

    public void triggerTrackChangeAction() {
        beatEnergy = 1.0f;
        for (int i = 0; i < BAR_COUNT; i++) {
            barTargets[i] = Math.min(1.0f, 0.55f + random.nextFloat() * 0.45f);
        }
        invalidate();
    }

    public void attachAudioSession(int audioSessionId) {
        if (audioSessionId <= 0) return;
        if (visualizer != null && attachedSessionId == audioSessionId) return;

        releaseVisualizer();
        try {
            Visualizer viz = new Visualizer(audioSessionId);
            viz.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);
            viz.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer v, byte[] waveform, int samplingRate) {
                    if (!isPlaying || waveform == null || waveform.length == 0) return;
                    float sum = 0f;
                    int step = Math.max(1, waveform.length / BAR_COUNT);
                    for (int i = 0; i < BAR_COUNT; i++) {
                        int idx = Math.min(waveform.length - 1, i * step);
                        float amp = Math.abs((waveform[idx] & 0xFF) - 128) / 128f;
                        barTargets[i] = Math.min(1.0f, amp * 1.55f + 0.08f);
                        sum += amp;
                    }
                    float avg = sum / BAR_COUNT;
                    beatEnergy = Math.max(beatEnergy * 0.85f, Math.min(1.0f, avg * 2.2f));
                }

                @Override
                public void onFftDataCapture(Visualizer v, byte[] fft, int samplingRate) {
                }
            }, Visualizer.getMaxCaptureRate() / 2, true, false);
            viz.setEnabled(true);
            visualizer = viz;
            attachedSessionId = audioSessionId;
        } catch (Exception ignored) {
        }
    }

    public void releaseVisualizer() {
        if (visualizer != null) {
            try {
                visualizer.setEnabled(false);
                visualizer.release();
            } catch (Exception ignored) {
            }
            visualizer = null;
            attachedSessionId = -1;
        }
    }

    private void stepFrame() {
        float speedFactor = isPlaying ? 1.0f : 0.22f;
        phase += 0.045f * speedFactor;

        if (isPlaying) {
            beatEnergy = Math.max(0.24f, beatEnergy * 0.94f);
            for (int i = 0; i < BAR_COUNT; i++) {
                if (visualizer == null || random.nextInt(5) == 0) {
                    double wave = Math.sin(phase * 2.1 + i * 0.42);
                    float synth = (float) ((wave * 0.5 + 0.5) * (0.35 + beatEnergy * 0.65));
                    barTargets[i] = Math.max(barTargets[i] * 0.78f, synth);
                }
                barLevels[i] += (barTargets[i] - barLevels[i]) * 0.28f;
            }
        } else {
            for (int i = 0; i < BAR_COUNT; i++) {
                float idleTarget = 0.10f + 0.04f * (float) Math.sin(phase + i * 0.35);
                barLevels[i] += (idleTarget - barLevels[i]) * 0.12f;
            }
        }

        for (int i = 0; i < PARTICLE_COUNT; i++) {
            particleAngles[i] += particleSpeeds[i] * (0.4f + beatEnergy * 1.4f) * speedFactor;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        releaseVisualizer();
        tickerAnimator.cancel();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float minDim = Math.min(w, h);
        float baseRadius = minDim * 0.22f;

        int cCyan = isNightMode ? Color.parseColor("#22D3EE") : Color.parseColor("#0284C7");
        int cLime = isNightMode ? Color.parseColor("#4ADE80") : Color.parseColor("#16A34A");
        int cGold = isNightMode ? Color.parseColor("#FBBF24") : Color.parseColor("#D97706");

        // ব্যাকগ্রাউন্ড রেডিয়াল গ্লো
        float glowR = minDim * (0.42f + beatEnergy * 0.12f);
        bgGlowPaint.setShader(new RadialGradient(
                cx, cy, glowR,
                new int[]{
                        Color.argb(isNightMode ? 72 : 42, Color.red(cCyan), Color.green(cCyan), Color.blue(cCyan)),
                        Color.argb(24, Color.red(cLime), Color.green(cLime), Color.blue(cLime)),
                        Color.TRANSPARENT
                },
                new float[]{0f, 0.58f, 1f},
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0f, 0f, w, h, bgGlowPaint);

        // ৩ডি টিল্টেড অরবিট রিং
        float rx = minDim * 0.41f;
        float ry = rx * (0.42f + 0.06f * (float) Math.cos(phase * 0.7f));
        orbitRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
        orbitRingPaint.setStrokeWidth(3.5f);
        orbitRingPaint.setColor(Color.argb(125, Color.red(cCyan), Color.green(cCyan), Color.blue(cCyan)));
        canvas.save();
        canvas.rotate(-18f, cx, cy);
        canvas.drawOval(orbitRect, orbitRingPaint);
        canvas.restore();

        // রেডিয়াল স্পেকট্রাম বার
        float strokeW = Math.max(5f, (2f * (float) Math.PI * baseRadius / BAR_COUNT) * 0.56f);
        barPaint.setStrokeWidth(strokeW);
        barPaint.setShader(new LinearGradient(
                cx - rx, cy - ry, cx + rx, cy + ry,
                new int[]{cCyan, cLime, cGold},
                null,
                Shader.TileMode.CLAMP
        ));

        float maxBarExtend = minDim * 0.19f;
        for (int i = 0; i < BAR_COUNT; i++) {
            double angle = (i * 2.0 * Math.PI / BAR_COUNT) + phase * 0.35;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);

            float startR = baseRadius + 4f;
            float endR = startR + 8f + barLevels[i] * maxBarExtend;

            float x1 = cx + cos * startR;
            float y1 = cy + sin * startR;
            float x2 = cx + cos * endR;
            float y2 = cy + sin * endR;

            canvas.drawLine(x1, y1, x2, y2, barPaint);
        }

        // অরবিটিং পার্টিক্যাল
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            float r = baseRadius * particleRadii[i] * 1.18f;
            float px = cx + (float) Math.cos(particleAngles[i]) * r;
            float py = cy + (float) Math.sin(particleAngles[i]) * r * 0.72f;
            particlePaint.setColor(i % 3 == 0 ? cGold : (i % 2 == 0 ? cLime : cCyan));
            particlePaint.setAlpha(isPlaying ? 225 : 110);
            canvas.drawCircle(px, py, particleSizes[i] * (0.85f + beatEnergy * 0.35f), particlePaint);
        }

        // সেন্ট্রাল বিট কোর
        float coreR = baseRadius * (0.58f + beatEnergy * 0.14f);
        corePaint.setColor(isNightMode ? Color.parseColor("#0B1120") : Color.WHITE);
        canvas.drawCircle(cx, cy, coreR, corePaint);

        orbitRingPaint.setStrokeWidth(4f);
        orbitRingPaint.setColor(cCyan);
        canvas.drawCircle(cx, cy, coreR, orbitRingPaint);

        // নিচের ব্যাজ
        String tag = "CYBER 3D";
        badgeTextPaint.setTextSize(Math.max(18f, minDim * 0.044f));
        float textW = badgeTextPaint.measureText(tag);
        float pillW = textW + 34f;
        float pillH = badgeTextPaint.getTextSize() + 14f;
        float pillTop = h - pillH - 16f;
        RectF pillRect = new RectF(cx - pillW * 0.5f, pillTop, cx + pillW * 0.5f, pillTop + pillH);

        badgePaint.setColor(isNightMode ? Color.parseColor("#CC0F172A") : Color.parseColor("#E6FFFFFF"));
        canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, badgePaint);

        badgeTextPaint.setColor(isNightMode ? cLime : cCyan);
        float textBaseline = pillRect.centerY() - ((badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f);
        canvas.drawText(tag, cx, textBaseline, badgeTextPaint);
    }
}
