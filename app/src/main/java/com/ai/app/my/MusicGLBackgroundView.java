
package com.ai.app.my;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.opengl.GLES20;
import android.graphics.PixelFormat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class MusicGLBackgroundView extends GLSurfaceView {

    private final MusicRenderer renderer;

    public MusicGLBackgroundView(Context context) {
        super(context);

        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);

        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        setZOrderMediaOverlay(false);

        renderer = new MusicRenderer();
        setRenderer(renderer);

        setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
    }

    public void setMusicPlaying(boolean playing) {
        renderer.setPlaying(playing);
    }

    public void setMusicNightMode(boolean night) {
        renderer.setNightMode(night);
    }

    public void pauseGL() {
        onPause();
    }

    public void resumeGL() {
        onResume();
    }

    private static class MusicRenderer implements GLSurfaceView.Renderer {

        private static final int COUNT = 100;

        private FloatBuffer particleBuffer;
        private float[] particles = new float[COUNT * 4];

        private int program;
        private int positionHandle;
        private int timeHandle;
        private int playingHandle;
        private int nightHandle;

        private volatile boolean playing = false;
        private volatile boolean night = true;

        private long startTime;

        private final String vertexShader =
            "attribute vec2 aPosition;" +
            "attribute float aSize;" +
            "uniform float uTime;" +
            "varying float vAlpha;" +
            "void main() {" +
            "float wave = sin(uTime + aPosition.x * 5.0) * 0.025;" +
            "gl_Position = vec4(aPosition.x, aPosition.y + wave, 0.0, 1.0);" +
            "gl_PointSize = aSize;" +
            "vAlpha = 0.35 + 0.35 * sin(uTime + aPosition.y * 4.0);" +
            "}";

        private final String fragmentShader =
            "precision mediump float;" +
            "uniform float uPlaying;" +
            "uniform float uNight;" +
            "varying float vAlpha;" +
            "void main() {" +
            "vec2 p = gl_PointCoord - vec2(0.5);" +
            "float d = length(p);" +
            "float glow = smoothstep(0.5, 0.0, d);" +
            "vec3 cyan = vec3(0.10, 0.75, 1.0);" +
            "vec3 color = mix(vec3(0.20,0.65,0.85), cyan, uPlaying);" +
            "float alpha = glow * vAlpha * 0.65;" +
            "gl_FragColor = vec4(color, alpha);" +
            "}";

        MusicRenderer() {
            createParticles();
        }

        private void createParticles() {
            Random random = new Random(69);

            for (int i = 0; i < COUNT; i++) {
                int index = i * 4;

                particles[index] =
                    random.nextFloat() * 2f - 1f;

                particles[index + 1] =
                    random.nextFloat() * 2f - 1f;

                particles[index + 2] =
                    3f + random.nextFloat() * 9f;

                particles[index + 3] =
                    random.nextFloat();
            }

            ByteBuffer bb = ByteBuffer.allocateDirect(
                particles.length * 4
            );

            bb.order(ByteOrder.nativeOrder());

            particleBuffer = bb.asFloatBuffer();
            particleBuffer.put(particles);
            particleBuffer.position(0);
        }

        public void setPlaying(boolean value) {
            playing = value;
        }

        public void setNightMode(boolean value) {
            night = value;
        }

        private int loadShader(int type, String source) {
            int shader = GLES20.glCreateShader(type);

            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);

            return shader;
        }

        @Override
        public void onSurfaceCreated(
            GL10 gl, EGLConfig config
        ) {
            GLES20.glClearColor(0f, 0f, 0f, 0f);

            GLES20.glEnable(GLES20.GL_BLEND);

            GLES20.glBlendFunc(
                GLES20.GL_SRC_ALPHA,
                GLES20.GL_ONE_MINUS_SRC_ALPHA
            );

            int vs = loadShader(
                GLES20.GL_VERTEX_SHADER,
                vertexShader
            );

            int fs = loadShader(
                GLES20.GL_FRAGMENT_SHADER,
                fragmentShader
            );

            program = GLES20.glCreateProgram();

            GLES20.glAttachShader(program, vs);
            GLES20.glAttachShader(program, fs);

            GLES20.glLinkProgram(program);

            positionHandle =
                GLES20.glGetAttribLocation(
                    program, "aPosition"
                );

            timeHandle =
                GLES20.glGetUniformLocation(
                    program, "uTime"
                );

            playingHandle =
                GLES20.glGetUniformLocation(
                    program, "uPlaying"
                );

            nightHandle =
                GLES20.glGetUniformLocation(
                    program, "uNight"
                );

            startTime = System.currentTimeMillis();
        }

        @Override
        public void onSurfaceChanged(
            GL10 gl, int width, int height
        ) {
            GLES20.glViewport(0, 0, width, height);
        }

        @Override
        public void onDrawFrame(GL10 gl) {

            GLES20.glClear(
                GLES20.GL_COLOR_BUFFER_BIT
            );

            if (program == 0) return;

            GLES20.glUseProgram(program);

            float time = (System.currentTimeMillis()
                - startTime) / 1000f;

            GLES20.glUniform1f(timeHandle, time);

            GLES20.glUniform1f(
                playingHandle,
                playing ? 1f : 0f
            );

            GLES20.glUniform1f(
                nightHandle,
                night ? 1f : 0f
            );

            particleBuffer.position(0);

            GLES20.glEnableVertexAttribArray(
                positionHandle
            );

            GLES20.glVertexAttribPointer(
                positionHandle,
                2,
                GLES20.GL_FLOAT,
                false,
                16,
                particleBuffer
            );

            GLES20.glDrawArrays(
                GLES20.GL_POINTS,
                0,
                COUNT
            );

            GLES20.glDisableVertexAttribArray(
                positionHandle
            );
        }
    }
}
