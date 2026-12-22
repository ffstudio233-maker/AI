package com.ai.app.my;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;

public class RadarScanView extends View {

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float angle = 0f;
    private final Handler animHandler = new Handler(Looper.getMainLooper());
    private boolean isAnimating = false;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isAnimating) return;
            angle = (angle + 4f) % 360f;
            invalidate();
            animHandler.postDelayed(this, 25L);
        }
    };

    public RadarScanView(Context context) {
        super(context);
        init();
    }

    public RadarScanView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(3f);
        ringPaint.setColor(Color.parseColor("#1E3A5F"));
        sweepPaint.setStyle(Paint.Style.FILL);
        startAnimationLoop();
    }

    private void startAnimationLoop() {
        if (!isAnimating) {
            isAnimating = true;
            animHandler.removeCallbacks(tickRunnable);
            animHandler.post(tickRunnable);
        }
    }

    private void stopAnimationLoop() {
        isAnimating = false;
        animHandler.removeCallbacks(tickRunnable);
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && getWindowToken() != null) {
            startAnimationLoop();
        } else {
            stopAnimationLoop();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) {
            startAnimationLoop();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int cx = getWidth() / 2;
        int cy = getHeight() / 2;
        int radius = Math.max(20, Math.min(cx, cy) - 12);

        canvas.drawCircle(cx, cy, radius, ringPaint);
        canvas.drawCircle(cx, cy, radius * 0.66f, ringPaint);
        canvas.drawCircle(cx, cy, radius * 0.33f, ringPaint);

        canvas.save();
        canvas.rotate(angle, cx, cy);
        SweepGradient grad = new SweepGradient(
                cx, cy,
                new int[]{Color.TRANSPARENT, Color.parseColor("#662DD4BF")},
                new float[]{0.75f, 1.0f}
        );
        sweepPaint.setShader(grad);
        canvas.drawCircle(cx, cy, radius, sweepPaint);
        sweepPaint.setShader(null);
        canvas.restore();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimationLoop();
        super.onDetachedFromWindow();
    }
}
