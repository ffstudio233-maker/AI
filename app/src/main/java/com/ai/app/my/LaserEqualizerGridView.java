package com.ai.app.my;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.audiofx.Visualizer;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.Random;

public class LaserEqualizerGridView extends View {

    private static final int COLS = 24;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint peakPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint floorLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tagTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float[] values = new float[COLS];
    private final float[] targets = new float[COLS];
    private final float[] peaks = new float[COLS];
    private final RectF barRect = new RectF();
    private final Random random = new Random();

    private Visualizer visualizer;
    private int attachedSessionId = -1;
    private boolean isPlaying = false;
    private boolean isNightMode = true;
    private float tick = 0f;

    private final ValueAnimator animator = createLoop();

    public LaserEqualizerGridView(Context context) {
        super(context);
        init();
    }

    public LaserEqualizerGridView(Context context, AttributeSet attrs) {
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
        barPaint.setStyle(Paint.Style.FILL);
        peakPaint.setStyle(Paint.Style.FILL);
        floorLinePaint.setStyle(Paint.Style.STROKE);
        floorLinePaint.setStrokeWidth(2.5f);
        tagBgPaint.setStyle(Paint.Style.FILL);

        tagTextPaint.setTextAlign(Paint.Align.CENTER);
        tagTextPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));

        for (int i = 0; i < COLS; i++) {
            values[i] = 0.12f;
            targets[i] = 0.12f;
            peaks[i] = 0.16f;
        }
    }

    public void setNightMode(boolean nightMode) {
        this.isNightMode = nightMode;
        invalidate();
    }

    public void setPlayingState(boolean playing) {
        this.isPlaying = playing;
        if (playing && !animator.isStarted()) {
            animator.start();
        }
        invalidate();
    }

    public void triggerTrackChangeAction() {
        for (int i = 0; i < COLS; i++) {
            targets[i] = 0.55f + random.nextFloat() * 0.45f;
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
                    int step = Math.max(1, waveform.length / COLS);
                    for (int i = 0; i < COLS; i++) {
                        int idx = Math.min(waveform.length - 1, i * step);
                        float amp = Math.abs((waveform[idx] & 0xFF) - 128) / 128f;
                        targets[i] = Math.min(1.0f, 0.08f + amp * 1.65f);
                    }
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
        float speed = isPlaying ? 1.0f : 0.25f;
        tick += 0.09f * speed;

        for (int i = 0; i < COLS; i++) {
            if (isPlaying) {
                if (visualizer == null || random.nextInt(4) == 0) {
                    float wave = (float) Math.abs(Math.sin(tick + i * 0.38f));
                    targets[i] = Math.max(targets[i] * 0.72f, 0.14f + wave * 0.82f * random.nextFloat());
                }
                values[i] += (targets[i] - values[i]) * 0.30f;
            } else {
                float idle = 0.08f + 0.03f * (float) Math.abs(Math.sin(tick + i * 0.3f));
                values[i] += (idle - values[i]) * 0.14f;
            }

            if (values[i] >= peaks[i]) {
                peaks[i] = values[i];
            } else {
                peaks[i] = Math.max(values[i], peaks[i] - 0.015f);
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

        int topCol = isNightMode ? Color.parseColor("#F43F5E") : Color.parseColor("#E11D48");
        int midCol = isNightMode ? Color.parseColor("#22D3EE") : Color.parseColor("#0284C7");
        int botCol = isNightMode ? Color.parseColor("#4ADE80") : Color.parseColor("#16A34A");

        float padX = w * 0.10f;
        float usableW = w - padX * 2f;
        float slotW = usableW / COLS;
        float barW = Math.max(4f, slotW * 0.58f);
        float floorY = h * 0.74f;
        float maxBarH = h * 0.48f;

        barPaint.setShader(new LinearGradient(
                0f, floorY - maxBarH, 0f, floorY,
                new int[]{topCol, midCol, botCol},
                null, Shader.TileMode.CLAMP
        ));
        peakPaint.setColor(isNightMode ? Color.WHITE : Color.parseColor("#0F172A"));
        floorLinePaint.setColor(Color.argb(110, Color.red(midCol), Color.green(midCol), Color.blue(midCol)));

        canvas.drawLine(padX, floorY + 4f, w - padX, floorY + 4f, floorLinePaint);

        for (int i = 0; i < COLS; i++) {
            float left = padX + i * slotW + (slotW - barW) * 0.5f;
            float right = left + barW;
            float bh = Math.max(6f, values[i] * maxBarH);
            barRect.set(left, floorY - bh, right, floorY);
            canvas.drawRoundRect(barRect, 6f, 6f, barPaint);

            float peakY = floorY - Math.max(10f, peaks[i] * maxBarH) - 6f;
            canvas.drawCircle(left + barW * 0.5f, peakY, Math.max(2.2f, barW * 0.28f), peakPaint);
        }

        String label = "LASER EQ";
        tagTextPaint.setTextSize(Math.max(17f, Math.min(w, h) * 0.042f));
        float tw = tagTextPaint.measureText(label);
        float pw = tw + 32f;
        float ph = tagTextPaint.getTextSize() + 12f;
        RectF pill = new RectF((w - pw) * 0.5f, h - ph - 16f, (w + pw) * 0.5f, h - 16f);
        tagBgPaint.setColor(isNightMode ? Color.parseColor("#CC0F172A") : Color.parseColor("#E6FFFFFF"));
        canvas.drawRoundRect(pill, ph * 0.5f, ph * 0.5f, tagBgPaint);

        tagTextPaint.setColor(topCol);
        float ty = pill.centerY() - ((tagTextPaint.descent() + tagTextPaint.ascent()) * 0.5f);
        canvas.drawText(label, w * 0.5f, ty, tagTextPaint);
    }
}
