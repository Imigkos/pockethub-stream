package com.limelight.binding.video;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import com.limelight.LimeLog;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * PocketHub Stream: GPU upscaling of the decoded stream, with Snapdragon Game Super Resolution (SGSR v1, BSD-3-Clause,
 * shader in assets/sgsr) or AMD FidelityFX Super Resolution 1 (EASU then RCAS sharpening, MIT, shaders in assets/fsr).
 * The decoder renders into {@link #getInputSurface()}, a SurfaceTexture; every new frame is copied to an RGBA texture
 * at stream size, then drawn to the window at its own size: SGSR in one pass, or FSR's EASU into a texture at the
 * window's size and RCAS from there to the window.
 * <p>
 * Latency: frames are drawn as soon as they arrive, only the newest of any that queued up, and the window swaps
 * with interval 0, so Android keeps only the newest buffer for the next vsync (no extra queued frame).
 * <p>
 * Fallback: {@link #start} returns false when GL can't be set up (the caller then renders straight to the window);
 * if the chosen shaders fail to build or error while drawing, a plain bilinear pass is used instead.
 */
public class StreamUpscaler implements SurfaceTexture.OnFrameAvailableListener {
    private static final int EGL_OPENGL_ES3_BIT = 0x40;

    /** Which upscaler: the saved names PocketHub writes to {@code Game.PREF_UPSCALER}. */
    public enum Mode { SGSR, FSR }

    private static final String COPY_VS =
            "#version 300 es\n" +
            "layout(location=0) in vec2 aPos;\n" +
            "uniform mat4 uTex;\n" +
            "out vec2 vUv;\n" +
            "void main() {\n" +
            "  vec2 uv = aPos * 0.5 + 0.5;\n" +
            // Stored top row first, as SGSR (written for Vulkan) expects.
            "  vUv = (uTex * vec4(uv.x, 1.0 - uv.y, 0.0, 1.0)).xy;\n" +
            "  gl_Position = vec4(aPos, 0.0, 1.0);\n" +
            "}\n";
    private static final String COPY_FS =
            "#version 300 es\n" +
            "#extension GL_OES_EGL_image_external_essl3 : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES uSrc;\n" +
            "in vec2 vUv;\n" +
            "out vec4 outColor;\n" +
            "void main() { outColor = vec4(texture(uSrc, vUv).rgb, 1.0); }\n";
    private static final String SGSR_VS =
            "#version 310 es\n" +
            "layout(location=0) in vec2 aPos;\n" +
            "layout(location=0) out highp vec4 in_TEXCOORD0;\n" +
            "void main() {\n" +
            "  vec2 uv = aPos * 0.5 + 0.5;\n" +
            "  in_TEXCOORD0 = vec4(uv.x, 1.0 - uv.y, 0.0, 0.0);\n" +
            "  gl_Position = vec4(aPos, 0.0, 1.0);\n" +
            "}\n";
    private static final String PLAIN_VS =
            "#version 300 es\n" +
            "layout(location=0) in vec2 aPos;\n" +
            "out vec2 vUv;\n" +
            "void main() {\n" +
            "  vec2 uv = aPos * 0.5 + 0.5;\n" +
            "  vUv = vec2(uv.x, 1.0 - uv.y);\n" +
            "  gl_Position = vec4(aPos, 0.0, 1.0);\n" +
            "}\n";
    private static final String PLAIN_FS =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "uniform sampler2D ps0;\n" +
            "in vec2 vUv;\n" +
            "out vec4 outColor;\n" +
            "void main() { outColor = vec4(texture(ps0, vUv).rgb, 1.0); }\n";

    private final Context context;
    private final int inWidth, inHeight;
    private final Mode mode;
    /** RCAS sharpness as FSR's linear amount (1 strongest, 0 none). */
    private final float fsrSharpness;
    private final int sharpnessSetting;
    private final HandlerThread thread = new HandlerThread("Stream upscaler", android.os.Process.THREAD_PRIORITY_DISPLAY);
    private Handler handler;

    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext eglContext = EGL14.EGL_NO_CONTEXT;
    private EGLSurface windowSurface = EGL14.EGL_NO_SURFACE;
    private EGLSurface pbuffer = EGL14.EGL_NO_SURFACE;

    private int oesTexture, frameTexture, framebuffer, quadBuffer;
    private int copyProgram, sgsrProgram, plainProgram, easuProgram, rcasProgram;
    private int copyTexMatrix, copySampler, sgsrViewport, sgsrSampler, plainSampler;
    private int easuSampler, easuOut, rcasSampler, rcasSharp;
    /** FSR: EASU's output at the window's size, which RCAS reads; 0 until the first FSR frame. */
    private int fsrTexture, fsrFramebuffer, fsrWidth, fsrHeight;
    private SurfaceTexture surfaceTexture;
    private Surface inputSurface;
    private final float[] texMatrix = new float[16];

    private final AtomicBoolean drawPosted = new AtomicBoolean();
    private final AtomicInteger pendingFrames = new AtomicInteger();
    private volatile boolean useSgsr, useFsr;
    private int errorFrames;
    private volatile boolean released;
    private volatile int outWidth, outHeight;
    private volatile boolean windowGone;

    /**
     * [sharpness] is the Settings value, 0 (none) to 10 (FSR's strongest, 0 stops), used by FSR only: each step
     * below 10 is 0.2 stops less.
     */
    public StreamUpscaler(Context context, int streamWidth, int streamHeight, Mode mode, int sharpness) {
        this.context = context.getApplicationContext();
        this.inWidth = streamWidth;
        this.inHeight = streamHeight;
        this.mode = mode;
        this.sharpnessSetting = Math.max(0, Math.min(10, sharpness));
        this.fsrSharpness = sharpnessSetting == 0 ? 0f : (float) Math.pow(2.0, -0.2 * (10 - sharpnessSetting));
    }

    /** The saved upscaler name, or null for off (or anything unknown). */
    public static Mode parseMode(String name) {
        if ("SGSR".equals(name)) return Mode.SGSR;
        if ("FSR".equals(name)) return Mode.FSR;
        return null;
    }

    /** Sets up GL on [window]; false (with everything released) when it can't, so the caller renders directly. */
    public boolean start(Surface window) {
        thread.start();
        handler = new Handler(thread.getLooper());
        final boolean[] ok = {false};
        CountDownLatch done = new CountDownLatch(1);
        handler.post(() -> {
            try {
                setUp(window);
                ok[0] = true;
            } catch (Throwable t) {
                LimeLog.warning("Upscaler: setup failed, streaming without upscaling: " + t);
                tearDown();
            }
            done.countDown();
        });
        try {
            if (!done.await(3, TimeUnit.SECONDS)) {
                LimeLog.warning("Upscaler: setup timed out, streaming without upscaling");
                release();
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            release();
            return false;
        }
        if (!ok[0]) thread.quitSafely();
        return ok[0];
    }

    /** A short line for the stats overlay, such as "FSR 1280x720→1920x1080 · sharpness 8", or what it fell back to. */
    public String status() {
        if (windowGone) return "Upscale: stopped";
        String size = inWidth + "x" + inHeight + (outWidth == 0 ? "" : "→" + outWidth + "x" + outHeight);
        if (useFsr) return "FSR " + size + " · sharpness " + sharpnessSetting;
        return (useSgsr ? "SGSR " : "Upscale: bilinear fallback ") + size;
    }

    /** The surface the decoder renders into. */
    public Surface getInputSurface() {
        return inputSurface;
    }

    /** The window is going away: stop drawing to it now (the decoder may still send frames until it stops). */
    public void detachWindow() {
        runAndWait(() -> {
            if (windowSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(display, pbuffer, pbuffer, eglContext);
                EGL14.eglDestroySurface(display, windowSurface);
                windowSurface = EGL14.EGL_NO_SURFACE;
            }
        });
    }

    /** Frees everything; safe to call more than once and from any thread. */
    public synchronized void release() {
        if (released) return;
        released = true;
        if (handler != null) {
            runAndWait(this::tearDown);
            thread.quitSafely();
        }
    }

    private void runAndWait(Runnable r) {
        if (handler == null || !thread.isAlive()) return;
        if (Thread.currentThread() == thread) { r.run(); return; }
        CountDownLatch done = new CountDownLatch(1);
        if (!handler.post(() -> { try { r.run(); } finally { done.countDown(); } })) return;
        try { done.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    @Override
    public void onFrameAvailable(SurfaceTexture st) {
        // One draw per burst: it latches every frame that queued up and shows the newest.
        pendingFrames.incrementAndGet();
        if (drawPosted.compareAndSet(false, true)) handler.post(this::drawFrame);
    }

    private void setUp(Surface window) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) throw new IllegalStateException("eglInitialize");
        int[] attribs = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE };
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) throw new IllegalStateException("eglChooseConfig");
        eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[] { EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE }, 0);
        if (eglContext == EGL14.EGL_NO_CONTEXT) throw new IllegalStateException("eglCreateContext");
        windowSurface = EGL14.eglCreateWindowSurface(display, configs[0], window, new int[] { EGL14.EGL_NONE }, 0);
        if (windowSurface == EGL14.EGL_NO_SURFACE) throw new IllegalStateException("eglCreateWindowSurface");
        pbuffer = EGL14.eglCreatePbufferSurface(display, configs[0], new int[] { EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE }, 0);
        if (!EGL14.eglMakeCurrent(display, windowSurface, windowSurface, eglContext)) throw new IllegalStateException("eglMakeCurrent");
        // Swap without waiting for vsync: Android then keeps only the newest buffer for the next refresh.
        EGL14.eglSwapInterval(display, 0);

        int[] ids = new int[2];
        GLES30.glGenTextures(2, ids, 0);
        oesTexture = ids[0];
        frameTexture = ids[1];
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexture);
        setFilters(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frameTexture);
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, inWidth, inHeight);
        setFilters(GLES30.GL_TEXTURE_2D);

        GLES30.glGenFramebuffers(1, ids, 0);
        framebuffer = ids[0];
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer);
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, frameTexture, 0);
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("framebuffer");
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);

        float[] quad = { -1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f };
        FloatBuffer fb = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(quad).position(0);
        GLES30.glGenBuffers(1, ids, 0);
        quadBuffer = ids[0];
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadBuffer);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.length * 4, fb, GLES30.GL_STATIC_DRAW);

        copyProgram = program(COPY_VS, COPY_FS);
        plainProgram = program(PLAIN_VS, PLAIN_FS);
        if (copyProgram == 0 || plainProgram == 0) throw new IllegalStateException("copy shaders");
        copyTexMatrix = GLES30.glGetUniformLocation(copyProgram, "uTex");
        copySampler = GLES30.glGetUniformLocation(copyProgram, "uSrc");
        plainSampler = GLES30.glGetUniformLocation(plainProgram, "ps0");
        if (mode == Mode.FSR) {
            try {
                easuProgram = program(PLAIN_VS, asset("fsr/easu.frag"));
                rcasProgram = program(PLAIN_VS, asset("fsr/rcas.frag"));
            } catch (Throwable t) {
                LimeLog.warning("FSR: shaders unavailable: " + t);
            }
            useFsr = easuProgram != 0 && rcasProgram != 0;
            if (useFsr) {
                easuSampler = GLES30.glGetUniformLocation(easuProgram, "uSrc");
                easuOut = GLES30.glGetUniformLocation(easuProgram, "uOut");
                rcasSampler = GLES30.glGetUniformLocation(rcasProgram, "uSrc");
                rcasSharp = GLES30.glGetUniformLocation(rcasProgram, "uSharp");
            } else {
                LimeLog.warning("FSR: shaders did not build, using bilinear upscaling");
            }
        } else {
            try {
                sgsrProgram = program(SGSR_VS, asset("sgsr/sgsr1_shader_mobile.frag"));
            } catch (Throwable t) {
                LimeLog.warning("SGSR: shader unavailable: " + t);
                sgsrProgram = 0;
            }
            useSgsr = sgsrProgram != 0;
            if (useSgsr) {
                sgsrViewport = GLES30.glGetUniformLocation(sgsrProgram, "ViewportInfo");
                sgsrSampler = GLES30.glGetUniformLocation(sgsrProgram, "ps0");
            } else {
                LimeLog.warning("SGSR: shader did not build, using bilinear upscaling");
            }
        }

        surfaceTexture = new SurfaceTexture(oesTexture);
        surfaceTexture.setDefaultBufferSize(inWidth, inHeight);
        surfaceTexture.setOnFrameAvailableListener(this, handler);
        inputSurface = new Surface(surfaceTexture);
        LimeLog.info("Upscaler: " + (useFsr ? "FSR" : useSgsr ? "SGSR" : "bilinear") + " from " + inWidth + "x" + inHeight
                + " to the window, EGL " + version[0] + "." + version[1]);
    }

    private static void setFilters(int target) {
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
    }

    private void drawFrame() {
        drawPosted.set(false);
        if (released || surfaceTexture == null) return;
        try {
            // Latch every frame that queued up, so the newest is the one shown and none wait for a later draw.
            int frames = Math.max(1, pendingFrames.getAndSet(0));
            for (int i = 0; i < frames; i++) surfaceTexture.updateTexImage();
            if (windowSurface == EGL14.EGL_NO_SURFACE) return;
            surfaceTexture.getTransformMatrix(texMatrix);

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadBuffer);
            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0);

            // 1. Decoder frame (external OES, which SGSR's textureGather can't read) to an RGBA texture at stream size.
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer);
            GLES30.glViewport(0, 0, inWidth, inHeight);
            GLES30.glUseProgram(copyProgram);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexture);
            GLES30.glUniform1i(copySampler, 0);
            GLES30.glUniformMatrix4fv(copyTexMatrix, 1, false, texMatrix, 0);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);

            // 2. SGSR, FSR (EASU, then RCAS) or bilinear to the window at its own size.
            int[] size = new int[2];
            EGL14.eglQuerySurface(display, windowSurface, EGL14.EGL_WIDTH, size, 0);
            EGL14.eglQuerySurface(display, windowSurface, EGL14.EGL_HEIGHT, size, 1);
            outWidth = size[0];
            outHeight = size[1];
            if (useFsr && fsrTarget(size[0], size[1])) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fsrFramebuffer);
                GLES30.glViewport(0, 0, size[0], size[1]);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frameTexture);
                GLES30.glUseProgram(easuProgram);
                GLES30.glUniform1i(easuSampler, 0);
                GLES30.glUniform2f(easuOut, size[0], size[1]);
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fsrTexture);
                GLES30.glUseProgram(rcasProgram);
                GLES30.glUniform1i(rcasSampler, 0);
                GLES30.glUniform1f(rcasSharp, fsrSharpness);
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
            } else {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
                GLES30.glViewport(0, 0, size[0], size[1]);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frameTexture);
                if (useSgsr) {
                    GLES30.glUseProgram(sgsrProgram);
                    GLES30.glUniform1i(sgsrSampler, 0);
                    GLES30.glUniform4f(sgsrViewport, 1f / inWidth, 1f / inHeight, inWidth, inHeight);
                } else {
                    GLES30.glUseProgram(plainProgram);
                    GLES30.glUniform1i(plainSampler, 0);
                }
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4);
            }

            int error = GLES30.glGetError();
            if (error != GLES30.GL_NO_ERROR && (useSgsr || useFsr) && ++errorFrames >= 3) {
                LimeLog.warning("Upscaler: GL error " + error + " while upscaling, using bilinear upscaling");
                useSgsr = false;
                useFsr = false;
            }
            if (!EGL14.eglSwapBuffers(display, windowSurface)) {
                LimeLog.warning("Upscaler: swap failed (" + EGL14.eglGetError() + "), the window is gone");
                EGL14.eglMakeCurrent(display, pbuffer, pbuffer, eglContext);
                EGL14.eglDestroySurface(display, windowSurface);
                windowSurface = EGL14.EGL_NO_SURFACE;
                windowGone = true;
            }
        } catch (Throwable t) {
            LimeLog.warning("Upscaler: frame failed: " + t);
        }
    }

    /** FSR's intermediate texture at [w]x[h], made or remade when the window's size changes; false if it can't be. */
    private boolean fsrTarget(int w, int h) {
        if (fsrTexture != 0 && w == fsrWidth && h == fsrHeight) return true;
        deleteFsrTarget();
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        fsrTexture = ids[0];
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fsrTexture);
        GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w, h);
        setFilters(GLES30.GL_TEXTURE_2D);
        GLES30.glGenFramebuffers(1, ids, 0);
        fsrFramebuffer = ids[0];
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fsrFramebuffer);
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, fsrTexture, 0);
        boolean ok = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE;
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
        if (!ok) {
            LimeLog.warning("FSR: no " + w + "x" + h + " target, using bilinear upscaling");
            deleteFsrTarget();
            useFsr = false;
            return false;
        }
        fsrWidth = w;
        fsrHeight = h;
        return true;
    }

    private void deleteFsrTarget() {
        if (fsrFramebuffer != 0) GLES30.glDeleteFramebuffers(1, new int[] { fsrFramebuffer }, 0);
        if (fsrTexture != 0) GLES30.glDeleteTextures(1, new int[] { fsrTexture }, 0);
        fsrFramebuffer = fsrTexture = fsrWidth = fsrHeight = 0;
    }

    private void tearDown() {
        if (inputSurface != null) { inputSurface.release(); inputSurface = null; }
        if (surfaceTexture != null) { surfaceTexture.release(); surfaceTexture = null; }
        if (display != EGL14.EGL_NO_DISPLAY) {
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGLSurface current = windowSurface != EGL14.EGL_NO_SURFACE ? windowSurface : pbuffer;
                if (current != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, current, current, eglContext)) {
                    GLES30.glDeleteTextures(2, new int[] { oesTexture, frameTexture }, 0);
                    GLES30.glDeleteFramebuffers(1, new int[] { framebuffer }, 0);
                    GLES30.glDeleteBuffers(1, new int[] { quadBuffer }, 0);
                    deleteFsrTarget();
                    for (int p : new int[] { copyProgram, sgsrProgram, plainProgram, easuProgram, rcasProgram }) if (p != 0) GLES30.glDeleteProgram(p);
                }
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                EGL14.eglDestroyContext(display, eglContext);
                eglContext = EGL14.EGL_NO_CONTEXT;
            }
            if (windowSurface != EGL14.EGL_NO_SURFACE) { EGL14.eglDestroySurface(display, windowSurface); windowSurface = EGL14.EGL_NO_SURFACE; }
            if (pbuffer != EGL14.EGL_NO_SURFACE) { EGL14.eglDestroySurface(display, pbuffer); pbuffer = EGL14.EGL_NO_SURFACE; }
            EGL14.eglReleaseThread();
            display = EGL14.EGL_NO_DISPLAY;
        }
    }

    private String asset(String name) throws java.io.IOException {
        try (InputStream in = context.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static int program(String vs, String fs) {
        int v = shader(GLES30.GL_VERTEX_SHADER, vs), f = shader(GLES30.GL_FRAGMENT_SHADER, fs);
        if (v == 0 || f == 0) return 0;
        int p = GLES30.glCreateProgram();
        GLES30.glAttachShader(p, v);
        GLES30.glAttachShader(p, f);
        GLES30.glLinkProgram(p);
        GLES30.glDeleteShader(v);
        GLES30.glDeleteShader(f);
        int[] status = new int[1];
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            LimeLog.warning("Upscaler: link failed: " + GLES30.glGetProgramInfoLog(p));
            GLES30.glDeleteProgram(p);
            return 0;
        }
        return p;
    }

    private static int shader(int type, String source) {
        int s = GLES30.glCreateShader(type);
        GLES30.glShaderSource(s, source);
        GLES30.glCompileShader(s);
        int[] status = new int[1];
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            LimeLog.warning("Upscaler: compile failed: " + GLES30.glGetShaderInfoLog(s));
            GLES30.glDeleteShader(s);
            return 0;
        }
        return s;
    }
}
