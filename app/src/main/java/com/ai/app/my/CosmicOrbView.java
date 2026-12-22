package com.ai.app.my;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

public class CosmicOrbView extends View {

    private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spherePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ribbonPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path ribbonPath = new Path();

    private float t = 0f;
    private String orbState = "idle";
    private float speed = 0.015f, targetSpeed = 0.015f;
    private float glow = 1.0f, targetGlow = 1.0f;
    private float micLevel = 0f, targetMicLevel = 0f;
    private float aiLevel = 0f, targetAiLevel = 0f;

    private float cachedW = -1f, cachedH = -1f;
    private String cachedShaderState = "";
    private RadialGradient cachedSphereGrad;
    private LinearGradient cachedRimGrad;
    private boolean isAttached = false;

    public CosmicOrbView(Context context) {
        super(context);
        init();
    }

    public CosmicOrbView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public CosmicOrbView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        ribbonPaint.setStyle(Paint.Style.STROKE);
        ribbonPaint.setStrokeCap(Paint.Cap.ROUND);
        ribbonPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        rimPaint.setStyle(Paint.Style.STROKE);
    }

    public void setOrbState(String state) {
        if (state == null) state = "idle";
        this.orbState = state;
        if ("listening".equals(state)) {
            targetSpeed = 0.032f;
            targetGlow = 1.40f;
            targetAiLevel = 0f;
        } else if ("thinking".equals(state)) {
            targetSpeed = 0.056f;
            targetGlow = 1.65f;
            targetMicLevel = 0f;
            targetAiLevel = 0f;
        } else if ("speaking".equals(state)) {
            targetSpeed = 0.044f;
            targetGlow = 1.75f;
            targetMicLevel = 0f;
        } else {
            targetSpeed = 0.015f;
            targetGlow = 1.0f;
            targetMicLevel = 0f;
            targetAiLevel = 0f;
        }
    }

    public void setMicLevel(float level) {
        this.targetMicLevel = Math.max(0f, Math.min(1f, level));
    }

    public void setAiAudioLevel(float level) {
        this.targetAiLevel = Math.max(0f, Math.min(1f, level));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        isAttached = true;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        isAttached = false;
        super.onDetachedFromWindow();
    }

    private int[] getPalette() {
        if ("listening".equals(orbState)) {
            return new int[]{
                    Color.argb(135, 0, 245, 160),
                    Color.argb(175, 0, 245, 160),
                    Color.argb(185, 110, 255, 220),
                    Color.argb(150, 0, 217, 245),
                    Color.argb(200, 220, 255, 245),
                    Color.parseColor("#00F5A0")
            };
        } else if ("speaking".equals(orbState)) {
            return new int[]{
                    Color.argb(145, 0, 225, 255),
                    Color.argb(190, 0, 230, 255),
                    Color.argb(200, 155, 245, 255),
                    Color.argb(155, 165, 130, 255),
                    Color.argb(215, 240, 252, 255),
                    Color.parseColor("#00D9F5")
            };
        } else if ("thinking".equals(orbState)) {
            return new int[]{
                    Color.argb(140, 135, 110, 255),
                    Color.argb(175, 145, 110, 255),
                    Color.argb(185, 95, 225, 255),
                    Color.argb(140, 215, 120, 255),
                    Color.argb(200, 220, 240, 255),
                    Color.parseColor("#A78BFA")
            };
        }
        return new int[]{
                Color.argb(115, 25, 130, 255),
                Color.argb(165, 0, 175, 255),
                Color.argb(185, 95, 225, 255),
                Color.argb(130, 145, 110, 255),
                Color.argb(195, 200, 245, 255),
                Color.parseColor("#38BDF8")
        };
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        micLevel += (targetMicLevel - micLevel) * 0.28f;
        targetMicLevel *= 0.90f;
        aiLevel += (targetAiLevel - aiLevel) * 0.28f;
        targetAiLevel *= 0.90f;

        float energy = Math.max(micLevel, aiLevel);
        speed += ((targetSpeed + energy * 0.045f) - speed) * 0.12f;
        glow += ((targetGlow + energy * 0.65f) - glow) * 0.12f;
        t += speed;

        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float baseR = Math.min(w, h) * 0.34f;
        float r = baseR * (1f + energy * 0.095f + (float) Math.sin(t * 1.3f) * 0.015f);

        int[] pal = getPalette();

        if (Math.abs(w - cachedW) > 1f || Math.abs(h - cachedH) > 1f || !orbState.equals(cachedShaderState)) {
            cachedW = w;
            cachedH = h;
            cachedShaderState = orbState;
            cachedSphereGrad = new RadialGradient(
                    cx - baseR * 0.25f, cy - baseR * 0.25f, baseR,
                    new int[]{Color.parseColor("#0A1D3D"), Color.parseColor("#030816"), Color.parseColor("#082454")},
                    new float[]{0f, 0.65f, 1f},
                    Shader.TileMode.CLAMP);
            cachedRimGrad = new LinearGradient(
                    cx - baseR, cy - baseR, cx + baseR, cy + baseR,
                    pal[5], Color.parseColor("#E0F7FF"), Shader.TileMode.CLAMP);
        }

        float haloRadius = r * (1.44f + energy * 0.22f);
        haloPaint.setShader(new RadialGradient(cx, cy, haloRadius,
                new int[]{pal[0], Color.TRANSPARENT}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, haloRadius, haloPaint);

        canvas.save();
        clipPath.reset();
        clipPath.addCircle(cx, cy, r, Path.Direction.CW);
        canvas.clipPath(clipPath);

        spherePaint.setShader(cachedSphereGrad);
        canvas.drawCircle(cx, cy, r, spherePaint);

        float ampBoost = 1f + energy * 0.55f;
        float[] phases = new float[]{0f, 1.8f, 3.4f, 4.9f};
        float[] lws = new float[]{0.21f, 0.12f, 0.17f, 0.06f};
        float[] amps = new float[]{0.42f, 0.36f, 0.48f, 0.30f};
        int[] rColors = new int[]{pal[1], pal[2], pal[3], pal[4]};

        for (int i = 0; i < 4; i++) {
            float ph = phases[i];
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate((float) Math.toDegrees(Math.sin(t * 0.4f + ph) * 0.72f + i * 0.45f));
            ribbonPaint.setColor(rColors[i]);
            ribbonPaint.setStrokeWidth(Math.max(2f, r * lws[i] * (1f + energy * 0.22f)));
            ribbonPath.reset();
            float yOff = (float) Math.sin(t + ph) * r * 0.28f;
            float cp1 = (float) Math.cos(t * 1.1f + ph) * r * amps[i] * ampBoost;
            float cp2 = (float) Math.sin(t * 0.9f - ph) * r * amps[i] * ampBoost;
            ribbonPath.moveTo(-r * 1.15f, yOff);
            ribbonPath.cubicTo(-r * 0.35f, cp1, r * 0.35f, cp2, r * 1.15f, -yOff * 0.7f);
            canvas.drawPath(ribbonPath, ribbonPaint);
            canvas.restore();
        }

        rimPaint.setShader(cachedRimGrad);
        rimPaint.setStrokeWidth(Math.max(2f, r * (0.05f + energy * 0.015f)));
        canvas.drawCircle(cx, cy, r - 1f, rimPaint);
        canvas.restore();

        if (isAttached) {
            postInvalidateOnAnimation();
        }
    }
}
