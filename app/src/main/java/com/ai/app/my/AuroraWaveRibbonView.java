package com.ai.app.my;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.audiofx.Visualizer;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.Random;

public class AuroraWaveRibbonView extends View {

    private static final int SPARK_COUNT = 18;

    private final Paint waveFillPaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveStrokePaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveStrokePaint2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path wavePath1 = new Path();
    private final Path waveFillPath1 = new Path();
    private final Path wavePath2 = new Path();

    private final float[] sparkX = new float[SPARK_COUNT];
    private final float[] sparkY = new float[SPARK_COUNT];
    private final float[] sparkSpeed = new float[SPARK_COUNT];
    private final float[] sparkRadius = new float[SPARK_COUNT];
    private final Random random = new Random();

    private Visualizer visualizer;
    private int attachedSessionId = -1;
    private boolean isPlaying = false;
    private boolean isNightMode = true;
    private float phase = 0f;
    private float energy = 0.25f;
    private float targetEnergy = 0.25f;

    private final ValueAnimator animator = createLoop();

    public AuroraWaveRibbonView(Context context) {
        super(context);
        init();
    }

    public AuroraWaveRibbonView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private ValueAnimator createLoop() {
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(1000L);
        va.setRepeatCount(ValueAnimator.INFINITE);
        va.setInterpolator(new LinearInterpolator());
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                step();
                invalidate();
            }
        });
        return va;
    }

    private void init() {
        waveFillPaint1.setStyle(Paint.Style.FILL);
        waveStrokePaint1.setStyle(Paint.Style.STROKE);
        waveStrokePaint1.setStrokeWidth(4.5f);
        waveStrokePaint1.setStrokeCap(Paint.Cap.ROUND);

        waveStrokePaint2.setStyle(Paint.Style.STROKE);
        waveStrokePaint2.setStrokeWidth(3f);
        waveStrokePaint2.setStrokeCap(Paint.Cap.ROUND);

        sparkPaint.setStyle(Paint.Style.FILL);
        tagBgPaint.setStyle(Paint.Style.FILL);

        tagTextPaint.setTextAlign(Paint.Align.CENTER);
        tagTextPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        for (int i = 0; i < SPARK_COUNT; i++) {
            sparkX[i] = random.nextFloat();
            sparkY[i] = 0.2f + random.nextFloat() * 0.6f;
            sparkSpeed[i] = 0.004f + random.nextFloat() * 0.007f;
            sparkRadius[i] = 2.2f + random.nextFloat() * 2.5f;
        }
    }

    public void setNightMode(boolean nightMode) {
        this.isNightMode = nightMode;
        invalidate();
    }

    public void setPlayingState(boolean playing) {
        this.isPlaying = playing;
        if (playing) {
            if (!animator.isStarted()) animator.start();
        } else {
            targetEnergy = 0.14f;
        }
        invalidate();
    }

    public void triggerTrackChangeAction() {
        targetEnergy = 0.95f;
        energy = 0.9f;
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
                    for (int i = 0; i < waveform.length; i += 8) {
                        sum += Math.abs((waveform[i] & 0xFF) - 128) / 128f;
                    }
                    float avg = sum / Math.max(1f, waveform.length / 8f);
                    targetEnergy = Math.min(1.0f, 0.18f + avg * 2.4f);
                }

                @Override
                public void onFftDataCapture(Visualizer v, byte[] fft, int samplingRate) {}
            }, Visualizer.getMaxCaptureRate() / 2, true, false);
            viz.setEnabled(true);
            visualizer = viz;
            attachedSessionId = audioSessionId;
        } catch (Exception ignored) {}
    }

    public void releaseVisualizer() {
        if (visualizer != null) {
            try {
                visualizer.setEnabled(false);
                visualizer.release();
            } catch (Exception ignored) {}
            visualizer = null;
            attachedSessionId = -1;
        }
    }

    private void step() {
        float mult = isPlaying ? 1.0f : 0.25f;
        phase += 0.055f * mult;
        if (isPlaying && visualizer == null) {
            targetEnergy = 0.35f + 0.30f * (float) Math.sin(phase * 1.7f) + 0.18f * (float) Math.cos(phase * 3.1f);
        }
        energy += (targetEnergy - energy) * 0.16f;

        for (int i = 0; i < SPARK_COUNT; i++) {
            sparkY[i] -= sparkSpeed[i] * (0.5f + energy * 1.3f) * mult;
            if (sparkY[i] < 0.15f) {
                sparkY[i] = 0.85f;
                sparkX[i] = 0.12f + random.nextFloat() * 0.76f;
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        releaseVisualizer();
        animator.cancel();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float midY = h * 0.50f;
        float amp1 = h * (0.08f + energy * 0.20f);
        float amp2 = h * (0.06f + energy * 0.15f);

        int c1 = isNightMode ? Color.parseColor("#38BDF8") : Color.parseColor("#0284C7");
        int c2 = isNightMode ? Color.parseColor("#A855F7") : Color.parseColor("#7C3AED");
        int c3 = isNightMode ? Color.parseColor("#2DD4BF") : Color.parseColor("#0D9488");

        waveStrokePaint1.setShader(new LinearGradient(0f, midY, w, midY, new int[]{c1, c2, c3}, null, Shader.TileMode.CLAMP));
        waveStrokePaint2.setShader(new LinearGradient(0f, midY, w, midY, new int[]{c3, c1, c2}, null, Shader.TileMode.CLAMP));
        waveFillPaint1.setShader(new LinearGradient(
                0f, midY - amp1, 0f, midY + amp1,
                new int[]{Color.argb(65, Color.red(c1), Color.green(c1), Color.blue(c1)), Color.TRANSPARENT},
                null, Shader.TileMode.CLAMP
        ));

        wavePath1.reset();
        waveFillPath1.reset();
        wavePath2.reset();

        int steps = 48;
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            float x = t * w;
            float env = (float) Math.sin(t * Math.PI);
            float y1 = midY + (float) Math.sin(t * Math.PI * 3.0 + phase) * amp1 * env;
            float y2 = midY + (float) Math.cos(t * Math.PI * 4.0 - phase * 1.25) * amp2 * env;

            if (i == 0) {
                wavePath1.moveTo(x, y1);
                waveFillPath1.moveTo(x, midY);
                waveFillPath1.lineTo(x, y1);
                wavePath2.moveTo(x, y2);
            } else {
                wavePath1.lineTo(x, y1);
                waveFillPath1.lineTo(x, y1);
                wavePath2.lineTo(x, y2);
            }
        }
        waveFillPath1.lineTo(w, midY);
        waveFillPath1.close();

        canvas.drawPath(waveFillPath1, waveFillPaint1);
        canvas.drawPath(wavePath2, waveStrokePaint2);
        canvas.drawPath(wavePath1, waveStrokePaint1);

        for (int i = 0; i < SPARK_COUNT; i++) {
            float px = sparkX[i] * w;
            float py = sparkY[i] * h;
            sparkPaint.setColor(i % 2 == 0 ? c1 : c2);
            sparkPaint.setAlpha(isPlaying ? 190 : 85);
            canvas.drawCircle(px, py, sparkRadius[i], sparkPaint);
        }

        String label = "AURORA WAVE";
        tagTextPaint.setTextSize(Math.max(17f, Math.min(w, h) * 0.042f));
        float tw = tagTextPaint.measureText(label);
        float pw = tw + 32f;
        float ph = tagTextPaint.getTextSize() + 12f;
        RectF pill = new RectF((w - pw) * 0.5f, h - ph - 16f, (w + pw) * 0.5f, h - 16f);
        tagBgPaint.setColor(isNightMode ? Color.parseColor("#CC0F172A") : Color.parseColor("#E6FFFFFF"));
        canvas.drawRoundRect(pill, ph * 0.5f, ph * 0.5f, tagBgPaint);

        tagTextPaint.setColor(c1);
        float ty = pill.centerY() - ((tagTextPaint.descent() + tagTextPaint.ascent()) * 0.5f);
        canvas.drawText(label, w * 0.5f, ty, tagTextPaint);
    }
}
