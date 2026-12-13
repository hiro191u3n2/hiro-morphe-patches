package app.hiro.mxplay;

import android.graphics.SurfaceTexture;
import android.hardware.DataSpace;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

/**
 * A single-use relay on a dedicated GL HandlerThread. The caller owns the output
 * Surface and the handler. This class owns the decoder input, texture and EGL state.
 * Open and close on that same thread. No locks, readbacks, timers or glFinish.
 */
public final class QualityGl implements SurfaceTexture.OnFrameAvailableListener, Runnable {
    private static final int EXT = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
    private static final String VERTEX =
        "#version 300 es\n" +
        "precision highp float;\n" +
        "out highp vec2 vUv;\n" +
        "uniform mat4 uTransform;\n" +
        "void main(){\n" +
        "    vec2 uv = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));\n" +
        "    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);\n" +
        "    vUv = (uTransform * vec4(uv, 0.0, 1.0)).xy;\n" +
        "}\n";

    private EGLDisplay display;
    private EGLContext context;
    private EGLSurface window;
    private Handler handler;
    private Surface input;
    private SurfaceTexture frames;
    private Runnable failure, firstFrame;
    private boolean initialized, current, timed, queued, failed, closed, coalesced;
    private int width, height, outputWidth, outputHeight, transform, texel, bounds, ratio, strength;
    private int slow, pressure;
    private long previousEnd, previousCost;
    private final int[] scratch = new int[2];
    private final float[] matrix = new float[16];

    public Surface open(Surface output, int width, int height, Handler handler,
                        Runnable failure, Runnable firstFrame) {
        require(!closed && this.handler == null && handler != null &&
                handler.getLooper() == Looper.myLooper(), "GL thread");
        this.handler = handler;
        this.failure = failure;
        this.firstFrame = firstFrame;
        this.width = width;
        this.height = height;
        try {
            require(output != null && output.isValid() && width > 0 && height > 0
                    && failure != null && firstFrame != null, "GL target");
            setup(output);
            return input;
        } catch (RuntimeException | LinkageError e) {
            close();
            throw new IllegalStateException("Quality setup", e);
        }
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException(reason);
    }

    private void setup(Surface output) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        require(display != null && !EGL14.EGL_NO_DISPLAY.equals(display), "EGL display");
        initialized = EGL14.eglInitialize(display, scratch, 0, scratch, 1);
        require(initialized && EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API), "EGL init");
        int[] attributes = {
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 0, EGL14.EGL_STENCIL_SIZE, 0, EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        require(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, scratch, 0)
                && scratch[0] == 1 && configs[0] != null, "RGB8 ES3 config");
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
        require(context != null && !EGL14.EGL_NO_CONTEXT.equals(context), "EGL context");
        window = EGL14.eglCreateWindowSurface(display, configs[0], output,
                new int[]{EGL14.EGL_NONE}, 0);
        require(window != null && !EGL14.EGL_NO_SURFACE.equals(window), "EGL output");
        current = EGL14.eglMakeCurrent(display, window, window, context);
        require(current, "EGL bind");
        String extensions = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS);
        timed = extensions != null && (" " + extensions + " ").contains(" EGL_ANDROID_presentation_time ");
        require(EGL14.eglQuerySurface(display, window, EGL14.EGL_WIDTH, scratch, 0)
                && EGL14.eglQuerySurface(display, window, EGL14.EGL_HEIGHT, scratch, 1)
                && scratch[0] > 0 && scratch[1] > 0, "EGL buffer size");
        outputWidth = scratch[0];
        outputHeight = scratch[1];
        GLES30.glViewport(0, 0, outputWidth, outputHeight);
        // Use the shader's stable sub-code dither only, without stacking driver noise.
        GLES30.glDisable(GLES30.GL_DITHER);

        int program = GLES30.glCreateProgram();
        require(program != 0, "GL program");
        attach(program, GLES30.GL_VERTEX_SHADER, VERTEX);
        attach(program, GLES30.GL_FRAGMENT_SHADER, QualityShader.FRAGMENT);
        GLES30.glLinkProgram(program);
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, scratch, 0);
        require(scratch[0] == GLES30.GL_TRUE, "GL link");
        GLES30.glUseProgram(program);
        transform = uniform(program, "uTransform");
        bounds = uniform(program, "uBounds");
        texel = uniform(program, "uTexel");
        ratio = uniform(program, "uRatio");
        strength = uniform(program, "uStrength");
        GLES30.glUniform1i(uniform(program, "uVideo"), 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glGenTextures(1, scratch, 0);
        int id = scratch[0];
        require(id != 0, "OES texture");
        GLES30.glBindTexture(EXT, id);
        GLES30.glTexParameteri(EXT, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(EXT, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(EXT, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(EXT, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        require(GLES30.glGetError() == GLES30.GL_NO_ERROR, "OES setup");
        frames = new SurfaceTexture(id);
        frames.setDefaultBufferSize(width, height);
        frames.setOnFrameAvailableListener(this, handler);
        input = new Surface(frames);
        require(input.isValid(), "OES input");
    }

    private void attach(int program, int type, String source) {
        int shader = GLES30.glCreateShader(type);
        require(shader != 0, "GL shader");
        GLES30.glShaderSource(shader, source);
        GLES30.glCompileShader(shader);
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, scratch, 0);
        require(scratch[0] == GLES30.GL_TRUE, "GL compile");
        GLES30.glAttachShader(program, shader);
        GLES30.glDeleteShader(shader);
    }

    private static int uniform(int program, String name) {
        int location = GLES30.glGetUniformLocation(program, name);
        require(location >= 0, name);
        return location;
    }

    @Override public void onFrameAvailable(SurfaceTexture source) {
        if (closed || failed || source != frames) return;
        if (queued) {
            coalesced = true;
            return;
        }
        queued = true;
        if (!handler.post(this)) fail();
    }

    // Only pre-screened BT.709 SDR clips enter this worker. Some producers omit tags.
    static boolean sdr(int dataSpace) {
        int standard = DataSpace.getStandard(dataSpace);
        int transfer = DataSpace.getTransfer(dataSpace);
        int range = DataSpace.getRange(dataSpace);
        return (standard == DataSpace.STANDARD_UNSPECIFIED || standard == DataSpace.STANDARD_BT709)
            && (transfer == DataSpace.TRANSFER_UNSPECIFIED || transfer == DataSpace.TRANSFER_SMPTE_170M
                || transfer == DataSpace.TRANSFER_SRGB || transfer == DataSpace.TRANSFER_GAMMA2_2)
            && (range == DataSpace.RANGE_UNSPECIFIED || range == DataSpace.RANGE_LIMITED
                || range == DataSpace.RANGE_FULL);
    }

    // Forward only plausible monotonic release times. Media-relative PTS, old frames
    // and arbitrary timestamps after a seek must not block the compositor.
    static long presentation(long timestamp, long now) {
        return timestamp > now && timestamp <= now + 100_000_000L ? timestamp : now;
    }

    // The shader also varies its gain locally. Limit the maximum at native
    // resolution, ramp up to 4/3 and 2x, and use a milder gain after minification.
    static float gain(float sourcePerPixel) {
        if (sourcePerPixel >= 1f)
            return 0.35f + Math.min(0.05f, 0.10f * (sourcePerPixel - 1f));
        float scale = 1f / sourcePerPixel;
        return Math.min(1f, Math.min(0.35f + 1.35f * (scale - 1f),
                                    0.80f + 0.30f * (scale - 4f / 3f)));
    }

    private void transform() {
        frames.getTransformMatrix(matrix);
        float a = matrix[0], b = matrix[4], c = matrix[1], d = matrix[5];
        float x = matrix[12], y = matrix[13];
        float dx = Math.abs(a) / width + Math.abs(b) / height;
        float dy = Math.abs(c) / width + Math.abs(d) / height;
        float x0 = x + Math.min(0f, a) + Math.min(0f, b) + 0.5f * dx;
        float y0 = y + Math.min(0f, c) + Math.min(0f, d) + 0.5f * dy;
        float x1 = x + Math.max(0f, a) + Math.max(0f, b) - 0.5f * dx;
        float y1 = y + Math.max(0f, c) + Math.max(0f, d) - 0.5f * dy;
        require(x0 >= -0.0001f && x1 <= 1.0001f && y0 >= -0.0001f && y1 <= 1.0001f
                && x1 > x0 && y1 > y0 && dx > 0 && dy > 0, "OES crop");
        // One output step in UV, divided by one visible input texel in UV.
        // Crop margins cancel and swapped or mirrored axes follow the sampler.
        float rx = (Math.abs(a) / outputWidth + Math.abs(b) / outputHeight) / dx;
        float ry = (Math.abs(c) / outputWidth + Math.abs(d) / outputHeight) / dy;
        GLES30.glUniformMatrix4fv(transform, 1, false, matrix, 0);
        GLES30.glUniform2f(texel, dx, dy);
        GLES30.glUniform2f(ratio, rx, ry);
        GLES30.glUniform1f(strength, gain(Math.max(rx, ry)));
        GLES30.glUniform4f(bounds, x0, y0, x1, y1);
    }

    // Producer PTS can jump or be media-relative. Count only actual callback
    // bursts following a busy draw, or repeated stalls *before* the swap.
    // VSync waits alone, idle gaps and isolated bursts do not trigger fallback.
    private void checkLoad(long start, long submitted, long end, boolean burst) {
        long idle = start - previousEnd;
        boolean busy = previousEnd != 0 && idle >= 0 && idle <= 8_000_000L;
        if (!busy) pressure = 0;
        else if (burst && previousCost >= 22_000_000L) pressure += 3;
        else if (pressure > 0) pressure--;
        slow = busy && submitted - start >= 67_000_000L ? slow + 1 : 0;
        previousEnd = end;
        previousCost = end - start;
        require(pressure < 30 && slow < 6, "Sustained render backlog");
    }

    @Override public void run() {
        queued = false;
        if (closed || failed) return;
        boolean burst = coalesced;
        coalesced = false;
        long start = System.nanoTime();
        try {
            frames.updateTexImage();
            require(sdr(frames.getDataSpace()), "Incompatible color space");
            transform();
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3);
            require(GLES30.glGetError() == GLES30.GL_NO_ERROR, "GL draw");
            long submitted = System.nanoTime();
            if (timed) {
                long target = presentation(frames.getTimestamp(), submitted);
                require(EGLExt.eglPresentationTimeANDROID(display, window, target), "EGL timestamp");
            }
            require(EGL14.eglSwapBuffers(display, window), "EGL swap");
            checkLoad(start, submitted, System.nanoTime(), burst);
            if (firstFrame != null) {
                Runnable ready = firstFrame;
                firstFrame = null;
                ready.run();
            }
        } catch (RuntimeException | LinkageError e) {
            fail();
        }
    }

    private void fail() {
        if (closed || failed) return;
        failed = true;
        Runnable callback = failure;
        firstFrame = failure = null;
        if (callback != null) callback.run();
    }

    /** This non-shared context owns all texture, program and shader objects. */
    public void close() {
        if (closed) return;
        closed = true;
        failure = firstFrame = null;
        if (handler != null) handler.removeCallbacks(this);
        handler = null;
        if (frames != null) {
            try { frames.setOnFrameAvailableListener(null); } catch (RuntimeException ignored) { }
        }
        if (input != null) {
            try { input.release(); } catch (RuntimeException ignored) { }
            input = null;
        }
        if (frames != null) {
            try { frames.release(); } catch (RuntimeException ignored) { }
            frames = null;
        }
        if (current) {
            try { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); }
            catch (RuntimeException ignored) { }
        }
        if (window != null && !EGL14.EGL_NO_SURFACE.equals(window)) {
            try { EGL14.eglDestroySurface(display, window); } catch (RuntimeException ignored) { }
        }
        if (context != null && !EGL14.EGL_NO_CONTEXT.equals(context)) {
            try { EGL14.eglDestroyContext(display, context); } catch (RuntimeException ignored) { }
        }
        if (initialized) {
            try { EGL14.eglReleaseThread(); } catch (RuntimeException ignored) { }
            try { EGL14.eglTerminate(display); } catch (RuntimeException ignored) { }
        }
    }
}
