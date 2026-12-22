package com.ai.app.my;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

public class BatteryGaugeIconView extends View {

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bodyRect = new RectF();
    private final RectF capRect = new RectF();
    private final RectF fillRect = new RectF();

    private int percentage = 80;
    private boolean isNightMode = true;

    public BatteryGaugeIconView(Context context) {
        super(context);
        init();
    }

    public BatteryGaugeIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        bodyPaint.setStyle(Paint.Style.STROKE);
        bodyPaint.setStrokeWidth(3.5f);

        fillPaint.setStyle(Paint.Style.FILL);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    public void setPercentage(int pct) {
        this.percentage = Math.max(0, Math.min(100, pct));
        invalidate();
    }

    public void setNightMode(boolean nightMode) {
        this.isNightMode = nightMode;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float capW = w * 0.08f;
        float bodyW = w - capW - 8f;
        float bodyH = h * 0.68f;
        float left = 4f;
        float top = (h - bodyH) * 0.5f;
        float right = left + bodyW;
        float bottom = top + bodyH;

        bodyRect.set(left, top, right, bottom);
        capRect.set(right + 2f, top + bodyH * 0.28f, right + 2f + capW, bottom - bodyH * 0.28f);

        int outlineColor = isNightMode ? Color.parseColor("#CBD5E1") : Color.parseColor("#334155");
        bodyPaint.setColor(outlineColor);
        canvas.drawRoundRect(bodyRect, 12f, 12f, bodyPaint);

        fillPaint.setColor(outlineColor);
        canvas.drawRoundRect(capRect, 5f, 5f, fillPaint);

        int levelColor;
        if (percentage <= 20) {
            levelColor = Color.parseColor("#EF4444");
        } else if (percentage <= 45) {
            levelColor = Color.parseColor("#F59E0B");
        } else {
            levelColor = isNightMode ? Color.parseColor("#22D3EE") : Color.parseColor("#0284C7");
        }

        float pad = 5f;
        float innerLeft = left + pad;
        float innerRight = right - pad;
        float innerTop = top + pad;
        float innerBottom = bottom - pad;
        float maxFillW = Math.max(0f, innerRight - innerLeft);
        float curFillW = maxFillW * (percentage / 100f);

        fillRect.set(innerLeft, innerTop, innerLeft + curFillW, innerBottom);
        fillPaint.setColor(levelColor);
        canvas.drawRoundRect(fillRect, 8f, 8f, fillPaint);

        String label = percentage >= 0 ? (percentage + "%") : "--%";
        textPaint.setTextSize(Math.max(14f, bodyH * 0.42f));
        textPaint.setColor(isNightMode ? Color.WHITE : Color.parseColor("#0F172A"));
        float textY = (top + bottom) * 0.5f - ((textPaint.descent() + textPaint.ascent()) * 0.5f);
        canvas.drawText(label, (left + right) * 0.5f, textY, textPaint);
    }
}
