package com.ai.app.my;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

public class MusicCharacter3DView extends View {

    private static final float BASE_SIZE = 450f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Reusable paths & rects
    private final Path trunkPath = new Path();
    private final Path leftShinPath = new Path();
    private final Path rightShinPath = new Path();
    private final Path bodyPath = new Path();
    private final Path hairBackPath = new Path();
    private final Path frontLockPath = new Path();
    private final Path armPath = new Path();

    private final RectF groundRect = new RectF();
    private final RectF shadowRect = new RectF();
    private final RectF leftThighRect = new RectF();
    private final RectF rightThighRect = new RectF();
    private final RectF leftSandalRect = new RectF();
    private final RectF rightSandalRect = new RectF();
    private final RectF neckRect = new RectF();
    private final RectF placketRect = new RectF();
    private final RectF collarArcRect = new RectF();
    private final RectF buttonRect = new RectF();
    private final RectF leftEarRect = new RectF();
    private final RectF rightEarRect = new RectF();
    private final RectF faceRect = new RectF();
    private final RectF leftEyeArcRect = new RectF();
    private final RectF rightEyeArcRect = new RectF();
    private final RectF leftEyeWhiteRect = new RectF();
    private final RectF rightEyeWhiteRect = new RectF();
    private final RectF noseRect = new RectF();
    private final RectF smileArcRect = new RectF();
    private final RectF headBandRect = new RectF();
    private final RectF earCupOuterRect = new RectF();
    private final RectF earCupInnerRect = new RectF();

    // Cached shaders
    private Shader envGlowShader;
    private Shader trunkShader;
    private Shader foliageBackShader;
    private Shader foliageFrontShader;
    private Shader groundShader;
    private Shader pajamaShader;
    private Shader sandalShader;
    private Shader neckShader;
    private Shader bodyShader;
    private Shader goldTrimShader;
    private Shader faceShader;
    private Shader hairBackShader;
    private Shader frontLockShader;
    private Shader headBandShader;
    private Shader earCupOuterShader;
    private Shader earCupInnerShader;

    private float cachedCx = Float.NaN;
    private float cachedCy = Float.NaN;
    private boolean cachedNightMode;
    private boolean shadersDirty = true;

    private boolean isPlaying = false;
    private boolean isNightMode = true;

    private float beatPhase = 0f;
    private float headphoneLerp = 0f; // 0f = কোলে, 1f = কানে পরা
    private float switchPulse = 0f;

    private ValueAnimator beatAnimator;
    private ValueAnimator headphoneAnimator;
    private ValueAnimator switchAnimator;

    public MusicCharacter3DView(Context context) {
        super(context);
        init();
    }

    public MusicCharacter3DView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeCap(Paint.Cap.ROUND);
        rimPaint.setStrokeJoin(Paint.Join.ROUND);
        rimPaint.setStrokeWidth(1.6f);

        beatAnimator = ValueAnimator.ofFloat(0f, 1f);
        beatAnimator.setDuration(1050);
        beatAnimator.setRepeatCount(ValueAnimator.INFINITE);
        beatAnimator.setInterpolator(new LinearInterpolator());
        beatAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float progress = (float) animation.getAnimatedValue();
                beatPhase = progress * (float) (Math.PI * 2);
                invalidate();
            }
        });
    }

    public void setNightMode(boolean nightMode) {
        if (this.isNightMode == nightMode) return;
        this.isNightMode = nightMode;
        shadersDirty = true;
        invalidate();
    }

    public void setPlayingState(boolean playing) {
        if (this.isPlaying == playing) return;
        this.isPlaying = playing;

        if (headphoneAnimator != null) headphoneAnimator.cancel();
        headphoneAnimator = ValueAnimator.ofFloat(headphoneLerp, playing ? 1f : 0f);
        headphoneAnimator.setDuration(650);
        headphoneAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        headphoneAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                headphoneLerp = (float) animation.getAnimatedValue();
                invalidate();
            }
        });
        headphoneAnimator.start();

        if (playing) {
            if (!beatAnimator.isStarted()) beatAnimator.start();
        } else {
            beatAnimator.cancel();
            beatPhase = 0f;
            invalidate();
        }
    }

    public void triggerTrackChangeAction() {
        if (switchAnimator != null) switchAnimator.cancel();
        switchAnimator = ValueAnimator.ofFloat(1f, 0f);
        switchAnimator.setDuration(450);
        switchAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        switchAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                switchPulse = (float) animation.getAnimatedValue();
                invalidate();
            }
        });
        switchAnimator.start();
    }

    private void ensureGeometryAndShaders(float cx, float cy) {
        if (!shadersDirty
                && Float.compare(cachedCx, cx) == 0
                && Float.compare(cachedCy, cy) == 0
                && cachedNightMode == isNightMode) {
            return;
        }

        cachedCx = cx;
        cachedCy = cy;
        cachedNightMode = isNightMode;
        shadersDirty = false;

        trunkPath.reset();
        trunkPath.moveTo(cx - 60, cy + 132);
        trunkPath.cubicTo(cx - 42, cy + 45, cx - 40, cy - 55, cx - 55, cy - 135);
        trunkPath.lineTo(cx - 32, cy - 135);
        trunkPath.lineTo(cx - 22, cy - 75);
        trunkPath.lineTo(cx + 22, cy - 75);
        trunkPath.lineTo(cx + 32, cy - 135);
        trunkPath.lineTo(cx + 55, cy - 135);
        trunkPath.cubicTo(cx + 40, cy - 55, cx + 42, cy + 45, cx + 60, cy + 132);
        trunkPath.close();

        groundRect.set(cx - 185, cy + 114, cx + 185, cy + 178);
        shadowRect.set(cx - 95, cy + 125, cx + 95, cy + 154);

        leftThighRect.set(cx - 64, cy + 84, cx - 6, cy + 122);
        rightThighRect.set(cx + 6, cy + 84, cx + 64, cy + 122);

        leftShinPath.reset();
        leftShinPath.moveTo(cx - 58, cy + 106);
        leftShinPath.lineTo(cx - 92, cy + 138);
        leftShinPath.lineTo(cx - 70, cy + 148);
        leftShinPath.lineTo(cx - 34, cy + 118);
        leftShinPath.close();

        rightShinPath.reset();
        rightShinPath.moveTo(cx + 58, cy + 106);
        rightShinPath.lineTo(cx + 92, cy + 138);
        rightShinPath.lineTo(cx + 70, cy + 148);
        rightShinPath.lineTo(cx + 34, cy + 118);
        rightShinPath.close();

        leftSandalRect.set(cx - 104, cy + 133, cx - 66, cy + 151);
        rightSandalRect.set(cx + 66, cy + 133, cx + 104, cy + 151);

        leftEarRect.set(cx - 56, -8f, cx - 40, 16f);
        rightEarRect.set(cx + 40, -8f, cx + 56, 16f);
        faceRect.set(cx - 46, -45f, cx + 46, 47f);
        leftEyeArcRect.set(cx - 28, -11f, cx - 10, 4f);
        rightEyeArcRect.set(cx + 10, -11f, cx + 28, 4f);
        leftEyeWhiteRect.set(cx - 29, -13f, cx - 10, 3f);
        rightEyeWhiteRect.set(cx + 10, -13f, cx + 29, 3f);
        noseRect.set(cx - 6, -1f, cx + 6, 9f);
        smileArcRect.set(cx - 15, 10f, cx + 15, 25f);

        hairBackPath.reset();
        hairBackPath.moveTo(cx - 47, -8f);
        hairBackPath.cubicTo(cx - 56, -58f, cx - 10, -72f, cx + 12, -62f);
        hairBackPath.cubicTo(cx + 38, -68f, cx + 55, -45f, cx + 47, -8f);
        hairBackPath.cubicTo(cx + 42, -28f, cx + 22, -32f, cx + 6, -26f);
        hairBackPath.cubicTo(cx - 12, -18f, cx - 35, -24f, cx - 47, -8f);
        hairBackPath.close();

        frontLockPath.reset();
        frontLockPath.moveTo(cx - 12, -58f);
        frontLockPath.cubicTo(cx + 15, -65f, cx + 46, -48f, cx + 45, -16f);
        frontLockPath.cubicTo(cx + 32, -34f, cx + 10, -36f, cx - 8, -24f);
        frontLockPath.close();

        int glowColor = isNightMode ? Color.parseColor("#3338BDF8") : Color.parseColor("#4438BDF8");
        envGlowShader = new RadialGradient(cx, cy - 40, 210, glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP);

        trunkShader = new LinearGradient(cx - 55, cy, cx + 55, cy,
                Color.parseColor("#8D6E63"), Color.parseColor("#3E2723"), Shader.TileMode.CLAMP);

        foliageBackShader = new RadialGradient(cx - 20, cy - 165, 135,
                Color.parseColor("#2E7D32"), Color.parseColor("#1B5E20"), Shader.TileMode.CLAMP);

        foliageFrontShader = new RadialGradient(cx - 25, cy - 175, 115,
                Color.parseColor("#66BB6A"), Color.parseColor("#2E7D32"), Shader.TileMode.CLAMP);

        groundShader = new LinearGradient(cx, cy + 114, cx, cy + 178,
                isNightMode ? Color.parseColor("#2E7D32") : Color.parseColor("#81C784"),
                isNightMode ? Color.parseColor("#14532D") : Color.parseColor("#388E3C"),
                Shader.TileMode.CLAMP);

        pajamaShader = new LinearGradient(cx, cy + 84, cx, cy + 148,
                Color.parseColor("#F5E6CA"), Color.parseColor("#C8B28E"), Shader.TileMode.CLAMP);

        sandalShader = new LinearGradient(cx, cy + 132, cx, cy + 152,
                Color.parseColor("#8D6E63"), Color.parseColor("#4E342E"), Shader.TileMode.CLAMP);

        faceShader = new RadialGradient(cx - 12, -18f, 78,
                new int[]{Color.parseColor("#FFE4D1"), Color.parseColor("#F5C2A3"), Color.parseColor("#CE8E6B")},
                new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP);

        hairBackShader = new LinearGradient(cx - 45, -68f, cx + 45, -10f,
                Color.parseColor("#5D4037"), Color.parseColor("#231510"), Shader.TileMode.CLAMP);

        frontLockShader = new LinearGradient(cx, -62f, cx + 40, -20f,
                Color.parseColor("#795548"), Color.parseColor("#3E2723"), Shader.TileMode.CLAMP);

        headBandShader = new LinearGradient(-60f, -68f, 60f, 20f,
                Color.parseColor("#7DD3FC"), Color.parseColor("#0284C7"), Shader.TileMode.CLAMP);

        earCupOuterShader = new LinearGradient(-12f, -19f, 12f, 19f,
                Color.parseColor("#7DD3FC"), Color.parseColor("#0284C7"), Shader.TileMode.CLAMP);

        earCupInnerShader = new LinearGradient(-6f, -12f, 6f, 12f,
                Color.parseColor("#334155"), Color.parseColor("#0F172A"), Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w / 2f;
        float cy = h / 2f + 16f;
        float scale = Math.min(w, h) / BASE_SIZE;

        ensureGeometryAndShaders(cx, cy);

        canvas.save();
        canvas.scale(scale, scale, cx, cy);

        float bobY = isPlaying ? (float) Math.sin(beatPhase * 2) * 4.5f : 0f;
        float headTilt = (isPlaying ? (float) Math.sin(beatPhase) * 5.5f : 0f) + (switchPulse * 7f);
        float djBounce = switchPulse * 10f;

        int accentColor = isNightMode ? Color.parseColor("#38BDF8") : Color.parseColor("#0284C7");

        draw3DEnvironment(canvas, cx, cy);

        if (isPlaying) {
            float wave1 = beatPhase / (float) (Math.PI * 2);
            float wave2 = (wave1 + 0.5f) % 1f;

            strokePaint.setStrokeWidth(3f);
            strokePaint.setColor(accentColor);

            strokePaint.setAlpha((int) ((1f - wave1) * 140));
            canvas.drawCircle(cx, cy - 48 + bobY, 78 + (wave1 * 76), strokePaint);

            strokePaint.setAlpha((int) ((1f - wave2) * 95));
            canvas.drawCircle(cx, cy - 48 + bobY, 78 + (wave2 * 76), strokePaint);
            strokePaint.setAlpha(255);
        }

        draw3DPajamaLegs(canvas);

        float bodyTopY = cy + 14 + bobY * 0.4f;
        draw3DPanjabiBody(canvas, cx, cy, bodyTopY);

        float headY = cy - 46 + bobY;
        draw3DHead(canvas, cx, headY, headTilt);

        float lapY = cy + 92f;
        float earY = headY + 2f;
        float currentHpY = lapY + (earY - lapY) * headphoneLerp;

        float lapSpread = 32f;
        float earSpread = 53f;
        float currentSpread = lapSpread + (earSpread - lapSpread) * headphoneLerp;
        float hpScale = 0.78f + (0.22f * headphoneLerp);

        canvas.save();
        canvas.translate(cx, currentHpY);
        if (isPlaying) {
            canvas.rotate(headTilt * headphoneLerp);
        }
        canvas.scale(hpScale, hpScale);

        headBandRect.set(-currentSpread - 2, -(50f + 18f * headphoneLerp), currentSpread + 2, 20f);
        strokePaint.setStrokeWidth(9f);
        strokePaint.setShader(headBandShader);
        canvas.drawArc(headBandRect, 185, 170, false, strokePaint);
        strokePaint.setShader(null);

        rimPaint.setColor(Color.parseColor("#66E0F2FE"));
        canvas.drawArc(headBandRect, 195, 150, false, rimPaint);

        draw3DEarCup(canvas, -currentSpread, 0);
        draw3DEarCup(canvas, currentSpread, 0);
        canvas.restore();

        float restHandX = 48f;
        float restHandY = cy + 82f - djBounce;
        float activeHandX = currentSpread + 6f;
        float activeHandY = currentHpY;

        float handX = restHandX + (activeHandX - restHandX) * headphoneLerp;
        float handY = restHandY + (activeHandY - restHandY) * headphoneLerp;

        draw3DArmAndHand(canvas, cx - 42, bodyTopY + 18, cx - handX, handY, -1f);
        draw3DArmAndHand(canvas, cx + 42, bodyTopY + 18, cx + handX, handY, 1f);

        canvas.restore();
    }

    private void draw3DEnvironment(Canvas canvas, float cx, float cy) {
        paint.setShader(envGlowShader);
        canvas.drawCircle(cx, cy - 40, 210, paint);
        paint.setShader(null);

        paint.setShader(trunkShader);
        canvas.drawPath(trunkPath, paint);
        paint.setShader(null);

        paint.setShader(foliageBackShader);
        canvas.drawCircle(cx - 65, cy - 135, 58, paint);
        canvas.drawCircle(cx + 65, cy - 135, 58, paint);
        canvas.drawCircle(cx, cy - 165, 72, paint);

        paint.setShader(foliageFrontShader);
        canvas.drawCircle(cx - 42, cy - 148, 50, paint);
        canvas.drawCircle(cx + 42, cy - 148, 50, paint);
        canvas.drawCircle(cx, cy - 175, 58, paint);
        paint.setShader(null);

        paint.setShader(groundShader);
        canvas.drawOval(groundRect, paint);
        paint.setShader(null);

        paint.setColor(isNightMode ? Color.parseColor("#55000000") : Color.parseColor("#38000000"));
        canvas.drawOval(shadowRect, paint);
    }

    private void draw3DPajamaLegs(Canvas canvas) {
        paint.setShader(pajamaShader);
        canvas.drawRoundRect(leftThighRect, 20f, 20f, paint);
        canvas.drawRoundRect(rightThighRect, 20f, 20f, paint);
        canvas.drawPath(leftShinPath, paint);
        canvas.drawPath(rightShinPath, paint);
        paint.setShader(null);

        paint.setShader(sandalShader);
        canvas.drawRoundRect(leftSandalRect, 9f, 9f, paint);
        canvas.drawRoundRect(rightSandalRect, 9f, 9f, paint);
        paint.setShader(null);
    }

    private void draw3DPanjabiBody(Canvas canvas, float cx, float cy, float bodyTopY) {
        neckShader = new LinearGradient(cx, bodyTopY - 18, cx, bodyTopY + 8,
                Color.parseColor("#D99B78"), Color.parseColor("#F5C3A6"), Shader.TileMode.CLAMP);
        neckRect.set(cx - 14, bodyTopY - 18, cx + 14, bodyTopY + 10);
        paint.setShader(neckShader);
        canvas.drawRoundRect(neckRect, 10f, 10f, paint);
        paint.setShader(null);

        bodyPath.reset();
        bodyPath.moveTo(cx - 56, cy + 94);
        bodyPath.cubicTo(cx - 60, bodyTopY + 12, cx - 42, bodyTopY + 2, cx - 20, bodyTopY);
        bodyPath.lineTo(cx + 20, bodyTopY);
        bodyPath.cubicTo(cx + 42, bodyTopY + 2, cx + 60, bodyTopY + 12, cx + 56, cy + 94);
        bodyPath.close();

        bodyShader = new LinearGradient(cx - 55, bodyTopY, cx + 55, cy + 94,
                Color.parseColor("#4DB6AC"), Color.parseColor("#00695C"), Shader.TileMode.CLAMP);
        paint.setShader(bodyShader);
        canvas.drawPath(bodyPath, paint);
        paint.setShader(null);

        rimPaint.setColor(Color.parseColor("#55E0F2F1"));
        canvas.drawPath(bodyPath, rimPaint);

        goldTrimShader = new LinearGradient(cx - 8, bodyTopY, cx + 8, cy + 94,
                Color.parseColor("#FDE047"), Color.parseColor("#B45309"), Shader.TileMode.CLAMP);
        placketRect.set(cx - 7, bodyTopY + 2, cx + 7, cy + 94);
        paint.setShader(goldTrimShader);
        canvas.drawRoundRect(placketRect, 4f, 4f, paint);
        paint.setShader(null);

        collarArcRect.set(cx - 20, bodyTopY - 6, cx + 20, bodyTopY + 14);
        strokePaint.setStrokeWidth(3.5f);
        strokePaint.setShader(goldTrimShader);
        canvas.drawArc(collarArcRect, 0, 180, false, strokePaint);
        strokePaint.setShader(null);

        paint.setColor(Color.parseColor("#92400E"));
        for (int i = 0; i < 3; i++) {
            float by = bodyTopY + 22 + (i * 20);
            buttonRect.set(cx - 14, by - 3, cx + 14, by + 3);
            canvas.drawRoundRect(buttonRect, 3f, 3f, paint);
        }
    }

    private void draw3DHead(Canvas canvas, float cx, float headY, float headTilt) {
        canvas.save();
        canvas.translate(0f, headY);
        canvas.rotate(headTilt, cx, 14f);

        paint.setColor(Color.parseColor("#E6A987"));
        canvas.drawOval(leftEarRect, paint);
        canvas.drawOval(rightEarRect, paint);

        paint.setShadowLayer(12f, 0f, 6f, Color.parseColor("#44000000"));
        paint.setShader(faceShader);
        canvas.drawRoundRect(faceRect, 44f, 44f, paint);
        paint.setShader(null);
        paint.clearShadowLayer();

        paint.setColor(Color.parseColor("#33F43F5E"));
        canvas.drawCircle(cx - 28, 10f, 15f, paint);
        canvas.drawCircle(cx + 28, 10f, 15f, paint);

        strokePaint.setStrokeWidth(4.5f);
        strokePaint.setColor(Color.parseColor("#2D1B14"));
        canvas.drawLine(cx - 29, -15f, cx - 12, -19f, strokePaint);
        canvas.drawLine(cx + 12, -19f, cx + 29, -15f, strokePaint);

        if (isPlaying) {
            strokePaint.setStrokeWidth(3.5f);
            strokePaint.setColor(Color.parseColor("#3E2723"));
            canvas.drawArc(leftEyeArcRect, 195, 150, false, strokePaint);
            canvas.drawArc(rightEyeArcRect, 195, 150, false, strokePaint);
        } else {
            paint.setColor(Color.WHITE);
            canvas.drawOval(leftEyeWhiteRect, paint);
            canvas.drawOval(rightEyeWhiteRect, paint);

            paint.setColor(Color.parseColor("#3E2723"));
            canvas.drawCircle(cx - 19.5f, -5f, 6.5f, paint);
            canvas.drawCircle(cx + 19.5f, -5f, 6.5f, paint);

            paint.setColor(Color.parseColor("#111111"));
            canvas.drawCircle(cx - 19.5f, -5f, 3.5f, paint);
            canvas.drawCircle(cx + 19.5f, -5f, 3.5f, paint);

            paint.setColor(Color.WHITE);
            canvas.drawCircle(cx - 21.5f, -7.5f, 2.2f, paint);
            canvas.drawCircle(cx + 17.5f, -7.5f, 2.2f, paint);
        }

        paint.setColor(Color.parseColor("#E3A482"));
        canvas.drawOval(noseRect, paint);

        strokePaint.setStrokeWidth(3f);
        strokePaint.setColor(Color.parseColor("#8D493A"));
        canvas.drawArc(smileArcRect, 18, 144, false, strokePaint);

        paint.setShadowLayer(8f, 0f, 4f, Color.parseColor("#55000000"));
        paint.setShader(hairBackShader);
        canvas.drawPath(hairBackPath, paint);

        paint.setShader(frontLockShader);
        canvas.drawPath(frontLockPath, paint);
        paint.setShader(null);
        paint.clearShadowLayer();

        rimPaint.setColor(Color.parseColor("#44A1887F"));
        canvas.drawPath(frontLockPath, rimPaint);

        canvas.restore();
    }

    private void draw3DArmAndHand(Canvas canvas, float startX, float startY, float endX, float endY, float dir) {
        float midX = (startX + endX) * 0.5f + (dir * 8f);
        float midY = (startY + endY) * 0.5f + 6f;

        armPath.reset();
        armPath.moveTo(startX, startY);
        armPath.quadTo(midX, midY, endX, endY);

        strokePaint.setStrokeWidth(18f);
        strokePaint.setColor(Color.parseColor("#00796B"));
        canvas.drawPath(armPath, strokePaint);

        float dx = endX - midX;
        float dy = endY - midY;
        float len = (float) Math.hypot(dx, dy);
        if (len > 1f) {
            float cuffStartX = endX - (dx / len) * 10f;
            float cuffStartY = endY - (dy / len) * 10f;
            strokePaint.setStrokeWidth(19f);
            strokePaint.setColor(Color.parseColor("#D97706"));
            canvas.drawLine(cuffStartX, cuffStartY, endX, endY, strokePaint);
        }

        paint.setColor(Color.parseColor("#F5C2A3"));
        canvas.drawCircle(endX, endY, 10.5f, paint);
        paint.setColor(Color.parseColor("#E3A482"));
        canvas.drawCircle(endX - (dir * 6f), endY - 5f, 4.5f, paint);
    }

    private void draw3DEarCup(Canvas canvas, float x, float y) {
        earCupOuterRect.set(x - 12, y - 19, x + 12, y + 19);
        paint.setShader(earCupOuterShader);
        canvas.drawRoundRect(earCupOuterRect, 11f, 11f, paint);
        paint.setShader(null);

        rimPaint.setColor(Color.parseColor("#66E0F2FE"));
        canvas.drawRoundRect(earCupOuterRect, 11f, 11f, rimPaint);

        earCupInnerRect.set(x - 6, y - 12, x + 6, y + 12);
        paint.setShader(earCupInnerShader);
        canvas.drawRoundRect(earCupInnerRect, 6f, 6f, paint);
        paint.setShader(null);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (beatAnimator != null) beatAnimator.cancel();
        if (headphoneAnimator != null) headphoneAnimator.cancel();
        if (switchAnimator != null) switchAnimator.cancel();
    }
}
