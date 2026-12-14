package app.hiro.mxplay;

import android.graphics.PixelFormat;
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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A single-use relay on a dedicated GL HandlerThread. The caller owns the output
 * Surface and the handler. This class owns the decoder input, texture and EGL state.
 * Open and close on that same thread. No busy waits or glFinish. Portrait sampling is optional.
 */
public final class QualityGl implements SurfaceTexture.OnFrameAvailableListener, Runnable {
    private static final int EXT = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
    // The Android EGL14 bindings omit these Khronos extension tokens.
    private static final int EGL_GL_COLORSPACE_KHR = 0x309D;
    private static final int EGL_GL_COLORSPACE_BT2020_HLG_EXT = 0x3540;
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
    private boolean initialized, current, timed, queued, failed, closed;
    private boolean hlg;
    private volatile String hlgError;
    private int width, height, outputWidth, outputHeight, transform, texel, bounds, ratio, strength;
    private int rotation, expectedWidth, expectedHeight;
    private final QualityClock clock = new QualityClock();
    private final QualityMotion motion = new QualityMotion();
    private final Runnable delayed = this::phase;
    private volatile Runnable rateChanged;
    // The HUD reads completed swaps. Turning it off drops its history immediately.
    private volatile QualityMeter monitor;
    private volatile int drawnTier;
    private int restoreLocation=-1;
    private float restoreBase, sentRestore=-1f;
    private volatile float drawnRestore=-1f;
    private boolean reuseMotionHistory;
    private static final int MULTI=1, AI=2;
    private volatile int srChoice=MULTI;
    private volatile int drawnSr;
    private int srMultiLocation=-1,srAiLocation=-1,sentSr=-1,frameSr;
    private boolean srEligible,srScale;
    private boolean sourcePending;
    // UI preferences are packed so a single frame never mixes two different
    // quality policies. The requested display cadence remains untouched.
    private static final int SPLIT=4;
    private volatile int detailChoice, drawnDetail, drawnCount;
    private volatile boolean supportsDetail, supportsBoost;
    private volatile boolean pausedPreview;
    private final Runnable preview=this::redrawPreview;
    private int frameDetail, frameCount, priorDetail=-1, priorChoice=-1;
    private boolean newTransform;
    private int boostLocation=-1, splitLocation=-1, faceLocation, countLocation;
    private final int[] pastLocations=new int[3];
    // Unit 1 is the immediately preceding real image. Units 2..4 belong
    // to the motion pair and its vector grid. Units 5..7 hold ages 2..4.
    private final int[] older=new int[3];
    private int validOlder;
    private boolean motionRing, ringUnavailable;
    private final QualityPortrait portrait=new QualityPortrait();
    private float[] face;
    private boolean hasPortrait, portraitUnavailable, frameFace;
    private volatile boolean drawnFace;


    void monitor(boolean enabled) {
        if (!enabled) monitor=null;
        else if (monitor==null) monitor=new QualityMeter();
    }

    private void clearMonitor() {
        QualityMeter m=monitor;
        if (m!=null) m.reset();
    }

    String hud(int requested) {
        QualityMeter m=monitor;
        long now=System.nanoTime();
        int tier=drawnTier;
        String label=tier==0 ? "高画質" : tier==1 ? "バランス" : "軽量";
        String sharp=pausedPreview ? "有効（静止画）" :
                m!=null && m.recent(now) ? "有効（"+label+"）" : "待機";
        int heat=thermalStatus;
        int hz=heat>=3 ? 0 : effective;
        String why=stopReason(requested,heat);
        String state=m!=null ? m.summary(now,requested,hz,why) : "補間　待機\n入力 計測中　GPU 計測中";
        String detail="";
        if (pausedPreview) state="一時停止中";
        else if (requested>0 && m!=null && m.recent(now)) {
            if (hz>0) {
                int effort=drawnEffort;
                String analysis=effort==2 ? "最軽量" : effort==1 ? "軽量" : "標準";
                String reason=hz==60 && requested>60 && drawnDetail!=0 ?
                    ((drawnDetail&SPLIT)!=0?"左右比較":"画質優先") :
                    hz<requested && targetHz==hz ?
                    "画面の上限" : clock.warming() ? "開始調整中" :
                    clock.recovering() ? "復帰判定中" : load.tier()>0 ? "描画負荷" :
                    clock.throttled() ? "処理遅延" : "";
                detail="\n動き検出 "+analysis+(reason.isEmpty() ? "" : "・"+reason);
            } else if (!motionFault && targetHz>0 && heat<3 &&
                    fps>=10 && fps*1.02<targetHz && load.tier()<2 && clock.recovering()) {
                detail="\n補間の復帰判定中";
            }
        }
        float applied=drawnRestore;
        if ((applied>=0f || drawnDetail!=0) && (pausedPreview || m!=null && m.recent(now)))
            detail+="\n"+restoreLabel(applied,tier);
        return "シャープネス　"+sharp+"\n"+state+detail+"\n"+thermalLabel(heat);
    }

    // Android supplies a throttling level, not a temperature in degrees.
    static String thermalLabel(int heat) {
        return heat>=3 ? "温度制限　高温" : heat==2 ? "温度制限　中程度" :
                heat==1 ? "温度制限　軽度" : "温度制限　なし";
    }

    // Report actual constraints. A reduced effective rate does not measure GPU use.
    private String stopReason(int requested,int heat) {
        if (heat>=3) return "高温";
        if (drawnDetail!=0 && fps*1.02>=60 && requested>60) return "入力が60fps以上・同等";
        if (detailHold) return "画質優先・処理遅延";
        if (motionFault) return memoryFault ? "メモリ不足" : "GPUエラー";
        int cap=targetHz;
        double input=fps;
        if (cap==0) return "画面の上限";
        if (requestedFps<0 && input==0) return "入力を計測中";
        if (requestedFps==0) return "再生待ち";
        if (input<10 || input>120.01) return "入力範囲外";
        if (input*1.02>=cap) return requested>cap ? "画面の上限" : "入力が目標以上・同等";
        if (load.tier()>=2) return "描画負荷";
        if (clock.throttled()) return "処理遅延";
        return "切替中";
    }

    private volatile int targetHz, effective, drawnEffort;
    private volatile boolean motionFault, memoryFault, detailHold;
    private boolean sourceSettled;
    private long stableStart, lastSource;
    private long keepUntil;
    private int activeEffort, coalescedForFrame;
    private int program, slot, count;
    private final QualityLoad load = new QualityLoad();
    private int coalesced, tierLocation, animeLocation, useHistoryLocation;
    private int sentTier = -1, sentAnime = -1, sentHistory = -1;
    private int historyTexture, historyEpoch, resetEpoch, previousColor;
    private boolean historyUnavailable, hasHistory, transformed;
    private long previousPts, previousDraw;
    private volatile boolean animeEnabled;
    private volatile int thermalStatus;
    // Zero is paused. A missing nominal frame period is a separate state:
    // only the render thread may estimate that rate from real input arrivals.
    private volatile double requestedFps, fps;
    private double candidate;
    private long sampleTime, shortest, longest;
    private int samples;
    private final AtomicInteger discontinuity = new AtomicInteger();
    private final AtomicInteger seeks = new AtomicInteger();
    private final float[] previousTransform = new float[16];
    private final int[] scratch = new int[2];
    private final float[] matrix = new float[16];

    /** UI setters never touch GL state. Only the render thread accesses EGL. */
    public void onMotionRateChanged(Runnable callback) { rateChanged = callback; }
    public void motion(int target) {
        int hz = target==60 || target==120 ? target : 0;
        if (targetHz!=hz) {
            targetHz=hz;
            discontinuity.incrementAndGet();
        }
    }
    public int motionRate() { return effective; }
    public void anime(boolean enable) {
        if (animeEnabled!=enable) {
            animeEnabled=enable;
            discontinuity.incrementAndGet();
        }
    }
    public void superResolution(boolean multi,boolean ai) {
        int flags=(multi ? MULTI : 0) | (ai ? AI : 0);
        if (srChoice!=flags) {
            srChoice=flags;
            // A preference change also invalidates motion and history. Never
            // let turning off the learned model feed its result to the next SR pass.
            discontinuity.incrementAndGet();
        }
    }
    public void superDetail(int boost,boolean split) {
        int flags=(boost>=1 && boost<=2 ? boost : 0) | (split ? SPLIT : 0);
        if (detailChoice!=flags) {
            detailChoice=flags;
            discontinuity.incrementAndGet();
        }
    }

    public boolean detailEligible() { return supportsDetail; }

    private int selectedDetail() {
        int flags=detailChoice;
        return (supportsDetail ? flags&SPLIT : 0) | (supportsBoost ? flags&3 : 0);
    }

    private static int cap(int desired,int flags) {
        return flags==0 ? desired : Math.min(60,desired);
    }

    public int priorityRate(int desired) {
        return cap(desired,selectedDetail());
    }

    // The caller requests a preview only for paused media. Reuse the latched
    // OES frame once, without asking the decoder to seek or emit another frame.
    public void refreshComparison() {
        Handler owner=handler;
        if (!supportsDetail || owner==null) return;
        owner.removeCallbacks(preview);
        owner.post(preview);
    }

    private void redrawPreview() {
        if (closed || failed || !transformed || !supportsDetail || firstFrame!=null ||
                queued || thermalStatus>=3 || resetEpoch!=seeks.get()) return;
        try {
            cancelPhase();
            motion.clearPair();
            hasHistory=false;
            frameDetail=selectedDetail();
            long now=System.nanoTime();
            // A preview is neither a new real frame nor a motion endpoint.
            // Zero PTS prevents any sampling or insertion of previous images.
            beginFrame(0,now,previousColor,0,false);
            srHistory(false);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
            if (GLES30.glGetError()!=GLES30.GL_NO_ERROR) return;
            if (timed && !EGLExt.eglPresentationTimeANDROID(display,window,now)) return;
            if (!EGL14.eglSwapBuffers(display,window)) return;
            publishDetail();
            pausedPreview=true;
            clearMonitor();
        } catch (RuntimeException | LinkageError ignored) {
            // A failed optional preview must not tear down playback. The next
            // decoder frame still follows the ordinary validated render path.
        }
    }

    public void resetHistory() {
        discontinuity.incrementAndGet();
        seeks.incrementAndGet();
    }
    public void cadence(double rate) {
        double next = rate == -1 || (rate > 0 && rate <= 120.01) ? rate : 0;
        if ((next==0)!=(requestedFps==0) || Math.abs(next-requestedFps)>0.0001) {
            requestedFps = next;
            discontinuity.incrementAndGet();
        }
    }

    // Estimate wall cadence, not media speed. A timestamp can be in media
    // time even when playback is sped up. Exclude duplicates, seek boundaries,
    // stalls and coalesced inputs. Synthetic swaps never enter this method.
    private double observedRate(long now, long pts, int burst, double nominal) {
        long gap = now - previousDraw;
        if (historyEpoch!=discontinuity.get() || pts<=0 || previousPts<=0 ||
                pts<=previousPts || gap<=0 || gap>150_000_000L) {
            samples=0;
            candidate=0;
            return nominal;
        }
        if (burst!=0 || gap<4_000_000L) {
            // Let the normal missed-frame controller account for transient
            // pressure instead of restarting the motion pass after every miss.
            samples=0;
            candidate=0;
            return fps;
        }
        if (samples==0) {
            shortest=longest=gap;
            sampleTime=0;
        }
        shortest=Math.min(shortest,gap);
        longest=Math.max(longest,gap);
        sampleTime+=gap;
        if (++samples<8) return fps;
        samples=0;
        long mean=sampleTime/8;
        double measured=8e9/sampleTime;
        if (shortest<mean/2 || longest>mean+mean/2 || measured<9.9 || measured>121.2) {
            candidate=0;
            return nominal;
        }
        measured=Math.max(10,Math.min(120,measured));
        // MX can report a default 40 ms frame period. Keep genuine 25p
        // intact. Override only after two consecutive, matching windows
        // disagree substantially with that nominal rate.
        if (nominal>0) {
            if (Math.abs(measured-nominal)<=nominal*0.12) {
                candidate=0;
                return nominal;
            }
            if (Math.abs(candidate-measured)>measured*0.035) {
                candidate=measured;
                return fps;
            }
            candidate=measured;
        }
        // Stabilize small variations to avoid repeatedly resetting the
        // fractional output schedule. Never retain a lock across a mode change.
        if (Math.abs(measured-fps)<fps*0.035 &&
                (fps*1.02<60)==(measured*1.02<60) &&
                (fps*1.02<120)==(measured*1.02<120)) return fps;
        return measured;
    }

    private void inputRate(long now, long pts, int burst) {
        double next=requestedFps;
        if (next<0 || next==25) next=observedRate(now,pts,burst,Math.max(0,next));
        else {
            samples=0;
            candidate=0;
        }
        if (next!=fps) {
            fps=next;
            hasHistory=false;
            load.cadence(next);
        }
    }
    public void thermal(int level) {
        int next = Math.max(0, Math.min(3, level));
        int before = thermalStatus;
        if (next == before) return;
        thermalStatus=next;
        // LIGHT and MODERATE change the effort at the next source boundary.
        // Repeated thermal changes must not invalidate the measured cadence
        // or discard the queued endpoint of the current pair. SEVERE must.
        if (next>=3 || before>=3) discontinuity.incrementAndGet();
    }
    private String restoreLabel(float applied,int tier) {
        int mode=drawnDetail;
        String split=(mode&SPLIT)!=0 ? "\n左右比較　左 元映像　右 補正" : "";
        int boost=mode&3;
        if (boost>0 && (tier>0 || drawnSr==-1 || srMultiLocation<0))
            return "画質優先　"+(boost==1?"強":"最大")+
                    (thermalStatus>=3?"・負荷軽減中":"・輪郭のみ")+split;
        if (applied<0f) return split.isEmpty()?"標準補正":split.substring(1);
        if (applied==0f) return "低画質補正　負荷軽減中"+split;
        String label="低画質補正　"+(tier>0?"軽量":applied>=.84f?"強め":applied>=.55f?"標準":"弱め");
        int sr=drawnSr;
        if (boost>0 && tier==0) {
            label="画質優先　"+(boost==1?"強":"最大");
            if (drawnFace) label+="・顔補正";
            if (sr>0 && (sr&MULTI)!=0) label+="・"+drawnCount+"枚";
        }
        label+=split;
        if (sr==-1) return label+"・超解像非対応";
        if (sr==-2) return label+"・超解像待機";
        if (sr==-3) return label+"・超解像休止";
        if (sr==(MULTI|AI)) return label+"・複数フレーム＋AI超解像";
        if (sr==MULTI) return label+"・複数フレーム超解像";
        if (sr==AI) return label+"・AI超解像";
        return label;
    }

    public String stats() {
        int heat=thermalStatus;
        float applied=drawnRestore;
        String label=(applied>=0f || drawnDetail!=0?"\n"+restoreLabel(applied,drawnTier):"")+"\n"+thermalLabel(heat);
        if (targetHz==0) return load.stats()+label;
        if (heat>=3) return load.stats()+"\n補間なし（高温）"+label;
        if (effective>0) return clock.stats()+label;
        if (detailHold || cap(targetHz,drawnDetail)==0)
            return load.stats()+"\n補間なし（"+stopReason(targetHz,heat)+"）"+label;
        if (!motionFault && requestedFps<0 && fps==0) return load.stats()+"\n補間待機中（入力fpsを確認中）"+label;
        return load.stats()+"\n"+(motionFault ? "補間を使用できません（"+stopReason(targetHz,heat)+"）" : clock.stats())+label;
    }
    public int tier() { return Math.max(load.tier(), Math.min(2,thermalStatus)); }

    void hlg(boolean enabled) {
        require(handler==null && !closed, "Video color mode");
        hlg=enabled;
    }

    void restoration(float base) {
        require(handler==null && !closed,"Video restoration");
        restoreBase=Float.isFinite(base) && base>0f ? Math.min(1f,base) : 0f;
    }

    String hlgFailure() { return hlgError; }

    private void requireHlg(boolean ok, String reason) {
        if (!ok) {
            hlgError=reason;
            throw new IllegalStateException(reason);
        }
    }

    // Requested intermediate size, in display orientation. The decoder
    // SurfaceTexture always uses the encoded dimensions passed to open().
    void layout(int rotation, int outWidth, int outHeight) {
        require(handler==null && !closed && outWidth>0 && outHeight>0 &&
                (rotation==0 || rotation==90 || rotation==180 || rotation==270), "Video layout");
        this.rotation=rotation;
        expectedWidth=outWidth;
        expectedHeight=outHeight;
    }

    private boolean quarterTurn() { return rotation==90 || rotation==270; }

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
            if (hlg && hlgError==null) hlgError="HLG初期化エラー";
            close();
            throw new IllegalStateException("Quality setup", e);
        }
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException(reason);
    }

    private boolean configIs(EGLConfig config, int key, int value) {
        return EGL14.eglGetConfigAttrib(display,config,key,scratch,0) && scratch[0]==value;
    }

    private boolean channelIs(int key, int bits) {
        GLES30.glGetIntegerv(key,scratch,0);
        return scratch[0]==bits;
    }

    private EGLConfig chooseConfig() {
        int rgb=hlg?10:8;
        int[] attributes = {
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_RED_SIZE, rgb, EGL14.EGL_GREEN_SIZE, rgb, EGL14.EGL_BLUE_SIZE, rgb,
            EGL14.EGL_ALPHA_SIZE, hlg?2:0,
            EGL14.EGL_DEPTH_SIZE, 0, EGL14.EGL_STENCIL_SIZE, 0, EGL14.EGL_NONE
        };
        // EGL color component sizes are minimums. FP16 may precede the
        // packed RGB10_A2 config requested by the SurfaceControl.
        EGLConfig[] configs = new EGLConfig[hlg?64:1];
        int count=EGL14.eglChooseConfig(display,attributes,0,configs,0,configs.length,scratch,0) ? scratch[0] : 0;
        for (int i=0;i<count;i++) {
            EGLConfig c=configs[i];
            if (c==null) continue;
            if (!hlg || (configIs(c,EGL14.EGL_NATIVE_VISUAL_ID,PixelFormat.RGBA_1010102) &&
                    configIs(c,EGL14.EGL_RED_SIZE,10) && configIs(c,EGL14.EGL_GREEN_SIZE,10) &&
                    configIs(c,EGL14.EGL_BLUE_SIZE,10) && configIs(c,EGL14.EGL_ALPHA_SIZE,2))) return c;
        }
        if (hlg) hlgError="10bit出力非対応";
        throw new IllegalStateException("ES3 window config");
    }

    private void setup(Surface output) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        require(display != null && !EGL14.EGL_NO_DISPLAY.equals(display), "EGL display");
        initialized = EGL14.eglInitialize(display, scratch, 0, scratch, 1);
        require(initialized && EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API), "EGL init");
        String extensions = " " + EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS) + " ";
        timed = extensions.contains(" EGL_ANDROID_presentation_time ");
        if (hlg) requireHlg(extensions.contains(" EGL_EXT_gl_colorspace_bt2020_hlg "), "HLG出力非対応");
        EGLConfig config=chooseConfig();
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
        require(context != null && !EGL14.EGL_NO_CONTEXT.equals(context), "EGL context");
        // Android's EGL wrapper tags buffers on the actual producer queue.
        // A layer-wide hint alone cannot establish the per-buffer dataspace.
        int[] windowAttrs=hlg ? new int[]{EGL_GL_COLORSPACE_KHR,EGL_GL_COLORSPACE_BT2020_HLG_EXT,EGL14.EGL_NONE}
                              : new int[]{EGL14.EGL_NONE};
        window = EGL14.eglCreateWindowSurface(display, config, output, windowAttrs, 0);
        boolean valid=window != null && !EGL14.EGL_NO_SURFACE.equals(window);
        if (hlg) requireHlg(valid && EGL14.eglQuerySurface(display,window,EGL_GL_COLORSPACE_KHR,scratch,0) &&
                scratch[0]==EGL_GL_COLORSPACE_BT2020_HLG_EXT, "HLG出力を確認できず");
        require(valid, "EGL output");
        current = EGL14.eglMakeCurrent(display, window, window, context);
        require(current, "EGL bind");
        if (hlg) requireHlg(channelIs(GLES30.GL_RED_BITS,10) && channelIs(GLES30.GL_GREEN_BITS,10)
                && channelIs(GLES30.GL_BLUE_BITS,10) && channelIs(GLES30.GL_ALPHA_BITS,2)
                && GLES30.glGetError()==GLES30.GL_NO_ERROR, "10bit出力を確認できず");
        require(EGL14.eglQuerySurface(display, window, EGL14.EGL_WIDTH, scratch, 0)
                && EGL14.eglQuerySurface(display, window, EGL14.EGL_HEIGHT, scratch, 1)
                && scratch[0] > 0 && scratch[1] > 0, "EGL buffer size");
        outputWidth = scratch[0];
        outputHeight = scratch[1];
        if (expectedWidth!=0) {
            // Check the actual EGL target before any decoder redirection.
            // A failed check leaves MX on its original direct surface.
            require(outputWidth==expectedWidth && outputHeight==expectedHeight &&
                    outputWidth>=(quarterTurn()?height:width) &&
                    outputHeight>=(quarterTurn()?width:height), "Unexpected video target");
        }
        GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE,scratch,0);
        require(scratch[0]>=Math.max(Math.max(width,height),Math.max(outputWidth,outputHeight)),
                "Texture dimensions");
        GLES30.glGetIntegerv(GLES30.GL_MAX_VIEWPORT_DIMS,scratch,0);
        require(scratch[0]>=outputWidth && scratch[1]>=outputHeight &&
                GLES30.glGetError()==GLES30.GL_NO_ERROR,"Viewport dimensions");
        GLES30.glViewport(0, 0, outputWidth, outputHeight);
        // Use the shader's stable sub-code dither only, without stacking driver noise.
        GLES30.glDisable(GLES30.GL_DITHER);

        boolean low=!hlg && restoreBase>0 && Math.min(width,height)<=720 && Math.max(width,height)<=1920;
        srEligible=low && outputWidth*4>=(quarterTurn()?height:width)*5 &&
                outputHeight*4>=(quarterTurn()?width:height)*5;
        try {
            linkSpatial(srEligible);
        } catch (IllegalStateException unsupported) {
            if (!srEligible) throw unsupported;
            // Some drivers reject a longer fragment program. Preserve the
            // tested spatial path when optional SR cannot compile or link.
            if (program!=0) GLES30.glDeleteProgram(program);
            srMultiLocation=srAiLocation=-1;
            for (int n=0;n<8 && GLES30.glGetError()!=GLES30.GL_NO_ERROR;n++) {}
            linkSpatial(false);
        }
        GLES30.glUseProgram(program);
        transform = uniform(program, "uTransform");
        bounds = uniform(program, "uBounds");
        texel = uniform(program, "uTexel");
        ratio = uniform(program, "uRatio");
        strength = uniform(program, "uStrength");
        if (low)
            restoreLocation=uniform(program,"uRestore");
        tierLocation = uniform(program, "uTier");
        animeLocation = uniform(program, "uAnime");
        useHistoryLocation = uniform(program, "uUseHistory");
        GLES30.glUniform1i(uniform(program, "uHistory"), 1);
        GLES30.glUniform1i(uniform(program, "uVideo"), 0);
        if (!hlg) {
            // Comparison belongs to the basic pass too. No SR eligibility,
            // extra history allocation or learned shader is needed to split.
            splitLocation=GLES30.glGetUniformLocation(program,"uCompareX");
            boostLocation=GLES30.glGetUniformLocation(program,"uBoost");
            supportsDetail=splitLocation>=0;
            supportsBoost=boostLocation>=0 && Math.min(width,height)<=1080 &&
                    Math.max(width,height)<=1920 && outputWidth>=(quarterTurn()?height:width) &&
                    outputHeight>=(quarterTurn()?width:height);
        }
        if (srMultiLocation>=0) {
            // All active sampler types must refer to distinct texture units,
            // even before history exists and even if uPastCount is zero.
            for (int i=0;i<3;i++) GLES30.glUniform1i(pastLocations[i],5+i);
        }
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

    private void linkSpatial(boolean enhanced) {
        program = GLES30.glCreateProgram();
        require(program != 0, "GL program");
        attach(program, GLES30.GL_VERTEX_SHADER, VERTEX);
        attach(program, GLES30.GL_FRAGMENT_SHADER, QualityShader.fragment(hlg,enhanced));
        GLES30.glLinkProgram(program);
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, scratch, 0);
        require(scratch[0] == GLES30.GL_TRUE, "GL link");
        if (enhanced) {
            srMultiLocation=uniform(program,"uMultiSr");
            srAiLocation=uniform(program,"uAiSr");
            faceLocation=uniform(program,"uFace");
            countLocation=uniform(program,"uPastCount");
            for (int i=0;i<3;i++) pastLocations[i]=uniform(program,"uPast"+(i+2));
        }
    }

    private void attach(int program, int type, String source) {
        int shader = GLES30.glCreateShader(type);
        require(shader != 0, "GL shader");
        try {
            GLES30.glShaderSource(shader, source);
            GLES30.glCompileShader(shader);
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, scratch, 0);
            require(scratch[0] == GLES30.GL_TRUE, "GL compile");
            GLES30.glAttachShader(program, shader);
        } finally { GLES30.glDeleteShader(shader); }
    }

    private static int uniform(int program, String name) {
        int location = GLES30.glGetUniformLocation(program, name);
        require(location >= 0, name);
        return location;
    }

    @Override public void onFrameAvailable(SurfaceTexture source) {
        if (closed || failed || source != frames) return;
        if (queued) {
            if (coalesced < 65535) coalesced++;
            return;
        }
        if (slot<count && fresh()) clock.lateEndpoint();
        cancelPhase();
        queued = true;
        if (!handler.post(this)) fail();
    }

    // Validate every decoded buffer even for SD and untagged local clips.
    static boolean hlgInput(int dataSpace) {
        int range=DataSpace.getRange(dataSpace);
        return DataSpace.getStandard(dataSpace)==DataSpace.STANDARD_BT2020 &&
                DataSpace.getTransfer(dataSpace)==DataSpace.TRANSFER_HLG &&
                (range==DataSpace.RANGE_LIMITED || range==DataSpace.RANGE_FULL);
    }

    static boolean sdr(int dataSpace) {
        int standard = DataSpace.getStandard(dataSpace);
        int transfer = DataSpace.getTransfer(dataSpace);
        int range = DataSpace.getRange(dataSpace);
        return (standard == DataSpace.STANDARD_UNSPECIFIED || standard == DataSpace.STANDARD_BT709
                || standard == DataSpace.STANDARD_BT601_525 || standard == DataSpace.STANDARD_BT601_625
                || standard == DataSpace.STANDARD_BT601_525_UNADJUSTED
                || standard == DataSpace.STANDARD_BT601_625_UNADJUSTED)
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

    // Compose a missing turn on the right of the producer's crop and flip.
    // GL uses bottom-left UV. For a clockwise picture turn of 90 degrees
    // the output sample (s,t) comes from (1-t,s) in the source image.
    private void orient() {
        if (rotation==0) return;
        float a=matrix[0], b=matrix[4], c=matrix[1], d=matrix[5];
        if (quarterTurn() && a==0 && d==0 && b!=0 && c!=0) return;
        require(b==0 && c==0 && a!=0 && d!=0, "Unsupported video transform");
        if (rotation==180 && a<0 && d>0) return; // Already turned, including OES Y inversion.
        if (rotation==90) {
            matrix[0]=matrix[5]=0;
            matrix[4]=-a; matrix[1]=d;
            matrix[12]+=a;
        } else if (rotation==270) {
            matrix[0]=matrix[5]=0;
            matrix[4]=a; matrix[1]=-d;
            matrix[13]+=d;
        } else {
            matrix[0]=-a; matrix[5]=-d;
            matrix[12]+=a; matrix[13]+=d;
        }
    }

    private void transform() {
        frames.getTransformMatrix(matrix);
        if (quarterTurn()) {
            // Discard float roundoff on the unused axes before comparing
            // transforms, so a stable quarter turn also keeps its history.
            final float epsilon=1e-6f;
            if (Math.abs(matrix[0])<=epsilon && Math.abs(matrix[5])<=epsilon) matrix[0]=matrix[5]=0;
            if (Math.abs(matrix[1])<=epsilon && Math.abs(matrix[4])<=epsilon) matrix[1]=matrix[4]=0;
        }
        boolean changed = !transformed;
        for (int i = 0; i < 16; i++) {
            if (matrix[i] != previousTransform[i]) {
                changed = true;
                previousTransform[i] = matrix[i];
            }
        }
        newTransform=changed;
        if (!changed) return;
        hasHistory = false;
        transformed = true;
        clock.reset();
        orient();
        float a = matrix[0], b = matrix[4], c = matrix[1], d = matrix[5];
        float x = matrix[12], y = matrix[13];
        int cols=quarterTurn()?height:width, rows=quarterTurn()?width:height;
        float dx = Math.abs(a) / cols + Math.abs(b) / rows;
        float dy = Math.abs(c) / cols + Math.abs(d) / rows;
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
        srScale=srEligible && Math.max(rx,ry)<=.800001f;
        GLES30.glUniform2f(ratio, rx, ry);
        GLES30.glUniform1f(strength, gain(Math.max(rx, ry)));
        GLES30.glUniform4f(bounds, x0, y0, x1, y1);
    }

    // The history image is the preceding real output in window coordinates.
    // One storage allocation at standard strength, four in extended mode.
    private void releaseHistory() {
        releaseOlder();
        hasHistory = false;
        if (historyTexture == 0) return;
        scratch[0] = historyTexture;
        historyTexture = 0;
        GLES30.glDeleteTextures(1, scratch, 0);
    }

    private void disableHistory() {
        releaseHistory();
        historyUnavailable = true;
        // Missing optional spatial history must not limit interpolation.
    }

    private void allocateHistory() {
        int target = GLES30.GL_TEXTURE_2D;
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        try {
            scratch[0] = 0;
            GLES30.glGenTextures(1, scratch, 0);
            historyTexture = scratch[0];
            if (historyTexture != 0) {
                GLES30.glBindTexture(target, historyTexture);
                GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
                GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
                GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexStorage2D(target, 1, hlg?GLES30.GL_RGB10_A2:GLES30.GL_RGB8, outputWidth, outputHeight);
            }
            if (GLES30.glGetError() != GLES30.GL_NO_ERROR || historyTexture == 0) disableHistory();
        } finally {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }
    }

    private void releaseOlder() {
        validOlder=0;
        if (older[0]==0 && older[1]==0 && older[2]==0) return;
        GLES30.glDeleteTextures(3,older,0);
        older[0]=older[1]=older[2]=0;
    }

    private void dropOlder() {
        ringUnavailable=true;
        releaseOlder();
        for (int i=0;i<8 && GLES30.glGetError()!=GLES30.GL_NO_ERROR;i++) {}
    }

    private boolean allocateOlder(boolean moving) {
        // 5 full-size RGBA textures (including the motion write target)
        // must fit in 96 MiB before allowing the optional three extras.
        if (ringUnavailable || (long)outputWidth*outputHeight*20L>96L*1024*1024) return false;
        if (older[0]!=0 && moving!=motionRing) releaseOlder();
        if (older[0]!=0) return true;
        require(GLES30.glGetError()==GLES30.GL_NO_ERROR,"GL before history");
        motionRing=moving;
        int tex=GLES30.GL_TEXTURE_2D;
        int filter=moving ? GLES30.GL_LINEAR : GLES30.GL_NEAREST;
        try {
            GLES30.glGenTextures(3,older,0);
            for (int i=0;i<3;i++) {
                if (older[i]==0) { dropOlder(); return false; }
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0+5+i);
                GLES30.glBindTexture(tex,older[i]);
                GLES30.glTexParameteri(tex,GLES30.GL_TEXTURE_MIN_FILTER,filter);
                GLES30.glTexParameteri(tex,GLES30.GL_TEXTURE_MAG_FILTER,filter);
                GLES30.glTexParameteri(tex,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexParameteri(tex,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexStorage2D(tex,1,moving?GLES30.GL_RGBA8:GLES30.GL_RGB8,outputWidth,outputHeight);
                if (GLES30.glGetError()!=GLES30.GL_NO_ERROR) { dropOlder(); return false; }
            }
            return true;
        } catch (RuntimeException | OutOfMemoryError ex) {
            dropOlder();
            return false;
        } finally { GLES30.glActiveTexture(GLES30.GL_TEXTURE0); }
    }

    private void shiftOlder(int latest) {
        older[2]=older[1];
        older[1]=older[0];
        older[0]=latest;
    }

    // The next spatial image overwrites the oldest texture once. With
    // interpolation, swap that texture into the destination FBO instead.
    // Its former attachment contains age 2. Synthetic images are never stored.
    private void bindPrior(boolean use,boolean moving) {
        if (srMultiLocation<0) return;
        if (!use) validOlder=0;
        boolean more=use && (frameDetail&3)>0 && (sentSr&MULTI)!=0 && allocateOlder(moving);
        if (more && moving && validOlder>0) {
            int previous=motion.replaceDestination(older[2]);
            if (previous==0) {
                dropOlder();
                more=false;
            } else shiftOlder(previous);
        }
        if (more) {
            for (int i=0;i<3;i++) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0+5+i);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,older[i]);
            }
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        } else validOlder=0;
        int priors=use ? 1+validOlder : 0;
        GLES30.glUniform1i(countLocation,priors);
        frameCount=priors+1;
        if (more && moving) validOlder=Math.min(3,validOlder+1);
    }

    private void samplePortrait(boolean moving) {
        if (!hasPortrait || portraitUnavailable) return;
        // Never attribute a prior draw or framebuffer error to the
        // optional portrait detector. Fail over via the normal GL path.
        if (moving) {
            motion.bindSource();
            require(GLES30.glGetError()==GLES30.GL_NO_ERROR,"Motion source");
        }
        try {
            face=portrait.sample(outputWidth,outputHeight);
        } catch (RuntimeException | LinkageError | OutOfMemoryError failure) {
            face=null;
            portraitUnavailable=true;
        } finally {
            if (moving) GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0);
        }
    }

    private void beginFrame(long pts, long start, int color, int burst, boolean interpolate) {
        int reset = seeks.get();
        if (resetEpoch != reset) {
            resetEpoch = reset;
            load.reset();
        }
        int epoch = discontinuity.get();
        int cartoon = animeEnabled ? 1 : 0;
        double rate = fps;
        int choice=srChoice;
        boolean changed=newTransform || historyEpoch!=epoch || previousColor!=color ||
                sentAnime!=cartoon || frameDetail!=priorDetail || choice!=priorChoice;
        priorDetail=frameDetail;
        priorChoice=choice;
        if (changed) {
            stableStart=lastSource=0;
            clock.reset();
            clearMonitor();
        }
        // The motion clock lowers search effort before it lowers target Hz.
        // Lighten the optional spatial work at the same source boundary.
        int tier=tier();
        if (restoreLocation>=0 && clock.throttled()) tier=Math.max(tier,clock.effort());
        if (detailHold && !sourceSettled) tier=Math.max(tier,1);
        // No third full-size buffer while a motion pair awaits a quick retry.
        boolean eligible = !interpolate && !motion.allocated() && tier==0 &&
                !historyUnavailable && !memoryFault && rate>0 && pts>0;
        if (eligible && historyTexture == 0) allocateHistory();
        if (!interpolate && (historyUnavailable || memoryFault)) tier=Math.max(1,tier);
        if (restoreLocation>=0) {
            float amount=tier==0 ? restoreBase : tier==1 ? .55f*restoreBase : 0f;
            if (amount!=sentRestore) GLES30.glUniform1f(restoreLocation,sentRestore=amount);
        }
        long limit = (long) Math.min(250_000_000, Math.max(65_000_000, 2_500_000_000d / Math.max(1, rate)));
        boolean continuous=!changed &&
                burst==0 && pts>previousPts && pts-previousPts<=limit &&
                start>=previousDraw && start-previousDraw<=limit;
        int use=hasHistory && eligible && tier==0 && historyTexture!=0 && continuous ? 1 : 0;
        reuseMotionHistory=interpolate && restoreLocation>=0 && sentRestore>0f &&
                tier==0 && sentTier==0 && continuous && previousPts>0 && rate>0;
        hasHistory = false;
        historyEpoch = epoch;
        previousColor = color;
        previousPts = pts;
        previousDraw = start;
        int sr=srScale && tier==0 && srMultiLocation>=0 ? choice : 0;
        if (sr!=sentSr && srMultiLocation>=0) {
            GLES30.glUniform1i(srMultiLocation,sr & MULTI);
            GLES30.glUniform1i(srAiLocation,(sr & AI)!=0 ? 1 : 0);
            sentSr=sr;
        }
        frameSr=sr;
        if (srScale && choice!=0 && sr==0) frameSr=srMultiLocation<0 ? -1 : -3;
        if (sentTier != tier) GLES30.glUniform1i(tierLocation, sentTier = tier);
        if (sentAnime != cartoon) GLES30.glUniform1i(animeLocation, sentAnime = cartoon);
        if (sentHistory != use) GLES30.glUniform1i(useHistoryLocation, sentHistory = use);
        // Reduced tiers and the ordinary program have their own bounded
        // outline path. Never turn on AI or temporal work for those paths.
        int boost=thermalStatus>=3 ? 0 : frameDetail&3;
        if (boostLocation>=0) GLES30.glUniform1i(boostLocation,boost);
        if (splitLocation>=0) GLES30.glUniform1f(splitLocation,divider());
        if (srMultiLocation>=0) {
            boolean full=boost>0 && tier==0 && srScale;
            if (!full || (sr&MULTI)==0) releaseOlder();
            if (!continuous || !full) {
                if (hasPortrait) portrait.reset();
                face=null;
            }
            hasPortrait=full && !portraitUnavailable;
            if (face!=null) GLES30.glUniform4f(faceLocation,face[0],face[1],face[2],face[3]);
            else GLES30.glUniform4f(faceLocation,0f,0f,0f,0f);
            frameFace=face!=null;
            if (!interpolate) bindPrior(use==1,false);
        }
    }

    private void saveHistory() {
        if (sentTier != 0 || historyTexture == 0 || previousPts <= 0 || fps <= 0 ||
                historyEpoch != discontinuity.get()) return;
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        try {
            if (sentHistory==1 && older[0]!=0 && !motionRing) {
                int destination=older[2];
                shiftOlder(historyTexture);
                historyTexture=destination;
                validOlder=Math.min(3,validOlder+1);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,destination);
            } else validOlder=0;
            GLES30.glCopyTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 0, 0, outputWidth, outputHeight);
            if (GLES30.glGetError() == GLES30.GL_NO_ERROR) hasHistory = true;
            else disableHistory();
        } finally {
            // updateTexImage implicitly binds the external texture on the active unit.
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }
    }

    private void setRate(int target) {
        if (effective==target) return;
        effective=target;
        clearMonitor();
        Runnable callback=rateChanged;
        if(callback!=null) {
            try { callback.run(); } catch (RuntimeException ignored) {}
        }
    }

    private void cancelPhase() {
        if (slot>=count) return;
        if (handler!=null) handler.removeCallbacks(delayed);
        // The final slot is the current unmodified frame, never a generated frame.
        if (count-slot>1) clock.missed(count-slot-1);
        slot=count=0;
    }

    private void disableMotion(Throwable cause) {
        cancelPhase();
        memoryFault=cause instanceof OutOfMemoryError;
        motionFault=true;
        releaseOlder();
        if (srMultiLocation>=0) GLES30.glUniform1i(countLocation,0);
        setRate(0);
        motion.release();
        clock.reset();
    }

    private int divider() { return (frameDetail&SPLIT)!=0 ? outputWidth/2 : 0; }

    private int chooseRate(long now) {
        frameDetail=selectedDetail();
        int requested=motionFault ? 0 : cap(targetHz,frameDetail);
        // With quality priority, persistent synthesis misses used to force the
        // source pass to minimum quality while the motion clock recovered.
        // Suspend synthesis first. This never relaxes a load or thermal tier.
        boolean prefer=frameDetail!=0 && requested>0 && fps>=10 && fps*1.02<requested;
        if (!prefer) detailHold=false;
        int rate=clock.configure(detailHold?0:requested,fps,thermalStatus,load.tier());
        if (prefer && !detailHold && clock.throttled() && clock.effort()>=2 &&
                thermalStatus==0 && load.tier()==0) {
            sourceSettled=false;
            stableStart=lastSource=0;
            detailHold=true;
            rate=clock.configure(0,fps,thermalStatus,load.tier());
        }
        setRate(rate);
        if (rate==0) {
            if (motion.allocated()) {
                if (motionRing) releaseOlder();
                // Avoid recompiling shaders or reallocating two full-size images on
                // the normal 2.5 second retry. Invalidate stale images immediately.
                motion.clearPair();
                if (detailHold || requested==0 || thermalStatus>=3 || load.tier()>=2 ||
                        fps*1.02>=requested || now-keepUntil>=0) motion.release();
            }
            return 0;
        }
        keepUntil=now+4_000_000_000L;
        // The motion pair contains spatially filtered source frames, never a
        // previously interpolated output. Only one of the two histories exists.
        if (historyTexture!=0) releaseHistory();
        return rate;
    }

    // Rebuild quality in two stages based on successful source swaps.
    // A seek, long gap, late draw or thermal limit cannot earn recovery time.
    private void observeSource(long start,long submitted,long end,int burst) {
        long period=Math.round(1e9/Math.max(1,fps)), gap=end-lastSource;
        lastSource=end;
        if (thermalStatus!=0 || load.tier()!=0 || burst!=0 || gap<period/2 ||
                gap>period*3/2 || start<end-gap || submitted<start ||
                submitted-start>period*2/3 || historyEpoch!=discontinuity.get()) {
            stableStart=0;
            return;
        }
        if (stableStart==0) stableStart=end;
        long elapsed=end-stableStart;
        if (!sourceSettled && elapsed>=750_000_000L) {
            sourceSettled=true;
            stableStart=0;
        } else if (sourceSettled && elapsed>=6_000_000_000L) {
            detailHold=false;
        }
    }

    private void present(long start,long due,int burst,boolean blended,boolean usingMotion) {
        long submitted=System.nanoTime();
        if (timed) {
            require(EGLExt.eglPresentationTimeANDROID(display,window,presentation(due,submitted)), "EGL timestamp");
        }
        require(EGL14.eglSwapBuffers(display,window),"EGL swap");
        long end=System.nanoTime();
        pausedPreview=false;
        publishDetail();
        recordSwap(start,submitted,end,burst,blended,usingMotion);
    }

    private void publishDetail() {
        drawnTier=sentTier;
        drawnSr=frameSr;
        drawnDetail=frameDetail;
        drawnCount=frameCount;
        drawnFace=frameFace;
        drawnRestore=sentRestore;
    }

    private void recordSwap(long start,long submitted,long end,int burst,boolean blended,boolean usingMotion) {
        QualityMeter m=monitor;
        if (m!=null) {
            drawnEffort=activeEffort;
            m.record(end,sourcePending,blended);
        }
        boolean firstSwap=sourcePending;
        sourcePending=false;
        boolean requested=cap(targetHz,frameDetail)!=0 && !motionFault && !detailHold;
        if (requested) {
            if (!usingMotion && burst>0) clock.lateEndpoint();
            clock.record(start,submitted,end,blended);
        }
        if (usingMotion && firstSwap) {
            load.motionDraw(start,submitted,end,coalescedForFrame,clock.throttled());
        } else if (!usingMotion && !load.record(start,submitted,end,burst,requested)) {
            fail();
            return;
        }
        if (detailHold) observeSource(start,submitted,end,burst);
        if (firstFrame!=null) {
            Runnable ready=firstFrame;
            firstFrame=null;
            ready.run();
        }
    }

    // Advertise a temporal pass only when a valid preceding real texture
    // was actually bound. Per-pixel confidence can still reject the match.
    private void srHistory(boolean read) {
        if (!read && frameSr>0 && (frameSr & MULTI)!=0)
            frameSr=(frameSr & AI)!=0 ? AI : -2;
    }

    private void spatial(long start,long timestamp,int burst) {
        srHistory(sentHistory==1);
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
        require(GLES30.glGetError()==GLES30.GL_NO_ERROR,"GL draw");
        samplePortrait(false);
        saveHistory();
        present(start,timestamp,burst,false,false);
    }

    private boolean fresh() {
        return !closed && !failed && !queued && effective!=0 && fps>0 &&
                historyEpoch==discontinuity.get() && thermalStatus<3 && targetHz>0;
    }

    private void emit(long start) {
        if (!fresh()) { cancelPhase(); return; }
        long now=System.nanoTime();
        // Catch up to the newest due position instead of queueing a burst.
        int first=slot;
        while (slot+1<count && clock.due(slot+1)<=now) slot++;
        if (slot>first) clock.missed(slot-first);
        long due=clock.due(slot);
        float phase=clock.phase(slot++);
        try {
            motion.draw(phase);
        } catch (RuntimeException | LinkageError | OutOfMemoryError ex) {
            disableMotion(ex);
            spatial(start,start,0);
            return;
        }
        if (!fresh()) { cancelPhase(); return; }
        present(start,due,0,phase<1f,true);
        if (slot<count && fresh()) {
            long remaining=clock.due(slot)-System.nanoTime();
            // Handler rounds to milliseconds. Post a little early and let EGL
            // honor the exact monotonic nanosecond deadline when available.
            long ms=remaining/1_000_000L;
            if(!handler.postDelayed(delayed,Math.max(0,ms))) {
                disableMotion(null);
            }
        }
    }

    private void phase() {
        if (slot>=count) return;
        try { emit(System.nanoTime()); }
        catch (RuntimeException | LinkageError e) { fail(); }
    }

    @Override public void run() {
        queued=false;
        if (closed || failed) return;
        int burst=coalesced;
        coalesced=0;
        sourcePending=true;
        long start=System.nanoTime();
        try {
            cancelPhase();
            frames.updateTexImage();
            int color=frames.getDataSpace();
            if (hlg) {
                if (!hlgInput(color)) requireHlg(false, sdr(color) && DataSpace.getTransfer(color)!=DataSpace.TRANSFER_UNSPECIFIED
                        ? "デコーダー出力がSDR" : "HLG入力を確認できず");
            } else require(sdr(color),"Incompatible color space");
            long timestamp=frames.getTimestamp();
            transform();
            inputRate(start,timestamp,burst);
            int rate=chooseRate(start);
            coalescedForFrame=burst;
            beginFrame(timestamp,start,color,burst,rate>0);
            if (rate==0) {
                spatial(start,timestamp,burst);
                return;
            }
            slot=0;
            count=clock.plan(start,timestamp,burst);
            try {
                activeEffort=clock.effort();
                motion.prepare(program,outputWidth,outputHeight,activeEffort,hlg);
                motion.comparison(divider());
                boolean prior=count>0 && reuseMotionHistory && motion.hasSource();
                bindPrior(prior,true);
                srHistory(motion.capture(count>1,prior));
                samplePortrait(true);
            } catch (RuntimeException | LinkageError | OutOfMemoryError ex) {
                disableMotion(ex);
                spatial(start,timestamp,burst);
                return;
            }
            if (count==0) {
                // Prime the first image, or re-anchor a discontinuity.
                if (!fresh()) return;
                try { motion.draw(1f); }
                catch (RuntimeException | LinkageError | OutOfMemoryError ex) {
                    disableMotion(ex);
                    spatial(start,timestamp,burst);
                    return;
                }
                if (fresh()) present(start,start,burst,false,true);
            } else emit(start);
        } catch (RuntimeException | LinkageError e) {
            fail();
        }
    }

    private void fail() {
        if (closed || failed) return;
        if (hlg && hlgError==null) hlgError="HLG描画エラー";
        failed = true;
        cancelPhase();
        Runnable callback = failure;
        firstFrame = failure = null;
        if (callback != null) callback.run();
    }

    /** This non-shared context owns all texture, program and shader objects. */
    public void close() {
        if (closed) return;
        closed = true;
        supportsDetail=supportsBoost=false;
        if (handler!=null) handler.removeCallbacks(preview);
        try { portrait.close(); } catch (RuntimeException | LinkageError ignored) {}
        cancelPhase();
        rateChanged = null;
        effective = 0;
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
            try { motion.release(); } catch (RuntimeException ignored) {}
            try { releaseHistory(); } catch (RuntimeException ignored) { }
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
