package app.hiro.mxplay;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.res.AssetFileDescriptor;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.view.Surface;
import android.view.WindowManager;
import android.widget.Toast;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Explicit, foreground-only export. Independent extractors leave the playhead alone.
 * A row stays pending until the muxer closes and the saved tracks pass validation.
 */
final class QualityExport {
    private static final AtomicBoolean busy=new AtomicBoolean();
    private static final long MAX_US=600000000L;
    private static final String RULE="端末内の10分以内の8bit SDR動画に対応します。短辺64～720px、長辺1536px以下、最大60fps、音声はAAC 1本または無音です。";
    private static final String CANCELLED="高画質保存を中止しました。";
    private static final String UNSUPPORTED="この動画は高画質保存の対象外です。";
    private static final String FAILED="保存できませんでした。空き容量と動画形式をご確認ください。";
    private final Activity host;
    private final ContentResolver resolver;
    private final Uri original;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final PowerManager power;
    private AlertDialog progress;
    private volatile boolean cancelled;
    private long lastCheck;

    static void start(Activity activity,Uri uri) {
        if (activity==null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            if (busy.get()) { info(activity,"動画の保存中です。"); return; }
            if (uri==null || (!QualityMeta.media(uri) && QualityMeta.path(uri)==null)
                    || (activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0) {
                info(activity,UNSUPPORTED);
                return;
            }
            new AlertDialog.Builder(activity)
                .setTitle("AI高画質保存（試験版）")
                .setMessage("この動画全体を「最大」で補正し、Movies/Hiro に新しいMP4として保存します。元の動画はそのまま残ります。\n\n"
                        +RULE+" 字幕は保存しません。\n\n処理中はこの画面を開いたままにしてください。端末が高温になると中止します。")
                .setPositiveButton("保存する",(d,w)->new QualityExport(activity,uri).launch())
                .setNegativeButton("キャンセル",null).show();
        } catch (RuntimeException | LinkageError e) { info(activity,FAILED); }
    }

    private static void info(Activity a,String message) {
        if (!a.isDestroyed() && !a.isFinishing())
            Toast.makeText(a,message,Toast.LENGTH_LONG).show();
    }
    private QualityExport(Activity a,Uri uri) {
        host=a;
        resolver=a.getContentResolver();
        power=a.getSystemService(PowerManager.class);
        original=uri;
    }
    private void launch() {
        if (host.isDestroyed() || host.isFinishing()
                || (host.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0
                || !busy.compareAndSet(false,true)) return;
        try {
            progress=new AlertDialog.Builder(host).setTitle("AI高画質保存")
                    .setMessage("動画を確認中…").setNegativeButton("中止",(d,w)->cancelled=true)
                    .setOnCancelListener(d->cancelled=true).create();
            progress.setCanceledOnTouchOutside(false);
            progress.show();
            progress.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            new Thread(this::execute,"MX AI export").start();
        } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
            busy.set(false);
            finish(FAILED);
        }
    }
    private void finish(String result) {
        try {
            if (progress!=null && progress.isShowing()) progress.dismiss();
            info(host,result);
        } catch (RuntimeException ignored) {}
    }
    private static final class Stop extends Exception {
        Stop(String message) {super(message);}
    }
    private void check() throws Stop {
        if (cancelled || host.isFinishing() || host.isDestroyed()) throw new Stop(CANCELLED);
        long now=SystemClock.elapsedRealtime();
        if (lastCheck==0 || now-lastCheck>=500) {
            lastCheck=now;
            if (power!=null && (!power.isInteractive() || power.isPowerSaveMode()
                    || power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE))
                throw new Stop("画面消灯・省電力モード・高温のため保存を中止しました。");
        }
    }

    private void execute() {
        String result=FAILED;
        Uri pending=null;
        try {
            check();
            int[] size;
            try (Engine engine=new Engine()) {
                size=engine.prepare();
                check();
                ContentValues row=new ContentValues();
                row.put(MediaStore.MediaColumns.DISPLAY_NAME,"MX_AI_"+System.currentTimeMillis()+".mp4");
                row.put(MediaStore.MediaColumns.MIME_TYPE,"video/mp4");
                row.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/Hiro/");
                row.put(MediaStore.MediaColumns.IS_PENDING,1);
                pending=resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),row);
                require(pending!=null);
                try (ParcelFileDescriptor output=resolver.openFileDescriptor(pending,"rw")) {
                    require(output!=null);
                    engine.convert(output.getFileDescriptor());
                    Os.fsync(output.getFileDescriptor());
                    engine.verify(output.getFileDescriptor());
                }
            }
            check();
            ContentValues ready=new ContentValues();
            ready.put(MediaStore.MediaColumns.IS_PENDING,0);
            require(resolver.update(pending,ready,null,null)==1);
            pending=null;
            result="Movies/Hiro に保存しました（"+size[0]+"×"+size[1]+"）。";
        } catch (Stop e) {
            result=e.getMessage();
        } catch (Exception | LinkageError | OutOfMemoryError ignored) {
            if (cancelled) result=CANCELLED;
        } finally {
            // Only the newly inserted URI can ever be removed. If the provider is
            // unavailable, the still-pending row is subject to MediaStore expiry.
            if (pending!=null) try { resolver.delete(pending,null,null); } catch (RuntimeException ignored) {}
            busy.set(false);
            final String message=result;
            ui.post(()->finish(message));
        }
    }

    // Coded dimensions; rotation is copied as MP4 metadata exactly once.
    static int[] outputSize(int w,int h) {
        int small=Math.min(w,h),large=Math.max(w,h);
        if (small<64 || small>720 || large>1920 || ((w|h)&1)!=0) return null;
        double scale=Math.min(3.0,Math.min(1080.0/small,1920.0/large));
        if (scale<1.25) return null;
        return new int[]{2*(int)Math.round(w*scale*.5),2*(int)Math.round(h*scale*.5)};
    }
    static int targetBitrate(int w,int h,int fps) {
        return (int)Math.min(24000000L,Math.max(4000000L, (long)w*h*fps/5));
    }
    private static void require(boolean ok) {
        if (!ok) throw new IllegalStateException();
    }
    private static void eligible(boolean valid) throws Stop {
        if (!valid) throw new Stop(UNSUPPORTED);
    }

    private final class Engine implements AutoCloseable {
        private final MediaExtractor video=new MediaExtractor();
        private MediaExtractor audio;
        private MediaCodec decoder,encoder;
        private MediaMuxer mux;
        private final Renderer gpu=new Renderer();
        private final MediaCodec.BufferInfo decoded=new MediaCodec.BufferInfo();
        private final MediaCodec.BufferInfo encoded=new MediaCodec.BufferInfo();
        private final MediaCodec.BufferInfo sound=new MediaCodec.BufferInfo();
        private final ByteBuffer aac=ByteBuffer.allocateDirect(65536);
        private MediaFormat videoFormat,audioFormat;
        private int videoOut=-1,audioOut=-1,rotation,width,height,rate;
        private long duration,videoPts=-1,audioPts=-1,prior=-1;
        private int fed,drawn,written,percent=-1;
        private boolean finished;

        private void source(MediaExtractor target) throws Exception {
            String path=QualityMeta.path(original);
            if (path!=null) {
                FileDescriptor fd=Os.open(path,OsConstants.O_RDONLY|OsConstants.O_CLOEXEC|OsConstants.O_NONBLOCK|OsConstants.O_NOFOLLOW,0);
                try { bind(target,fd,0,-1); } finally { Os.close(fd); }
            } else {
                eligible(QualityMeta.media(original));
                try (AssetFileDescriptor file=resolver.openAssetFileDescriptor(original,"r")) {
                    eligible(file!=null);
                    bind(target,file.getFileDescriptor(),file.getStartOffset(),file.getDeclaredLength());
                }
            }
            eligible(target.getDrmInitData()==null && (target.getPsshInfo()==null || target.getPsshInfo().isEmpty()));
        }
        private void bind(MediaExtractor target,FileDescriptor fd,long offset,long length) throws Exception {
            StructStat stat=Os.fstat(fd);
            eligible(OsConstants.S_ISREG(stat.st_mode) && offset>=0 && offset<stat.st_size);
            if (length==-1) length=stat.st_size-offset;
            eligible(length>0 && length<=stat.st_size-offset);
            target.setDataSource(fd,offset,length);
        }

        int[] prepare() throws Exception {
            source(video);
            int count=video.getTrackCount();
            eligible(count>0 && count<=64);
            for (int i=0;i<count;i++) {
                eligible(video.getCasInfo(i)==null);
                MediaFormat format=video.getTrackFormat(i);
                String mime=format.getString(MediaFormat.KEY_MIME);
                eligible(mime!=null);
                if (mime.startsWith("video/")) {
                    eligible(videoFormat==null);
                    videoFormat=format;
                    video.selectTrack(i);
                } else if (mime.startsWith("audio/")) {
                    if (audio!=null || !"audio/mp4a-latm".equals(mime))
                        throw new Stop("音声はAAC 1本または無音の動画に対応します。");
                    audioFormat=format;
                    audio=new MediaExtractor();
                    source(audio);
                    eligible(mime.equals(audio.getTrackFormat(i).getString(MediaFormat.KEY_MIME)));
                    audio.selectTrack(i);
                }
            }
            eligible(videoFormat!=null && video.getSampleTrackIndex()>=0);
            requireClear(video);
            // Inspect the actual opened file, without resolving a second video path.
            QualityMeta meta=QualityMeta.inspect(videoFormat,true);
            if (meta==null || !meta.eligible()) {
                long length=video.getSampleSize();
                eligible(length>0 && length<=4194304 && (video.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0);
                ByteBuffer first=ByteBuffer.allocateDirect((int)length);
                eligible(video.readSampleData(first,0)==length);
                first.position(0); first.limit((int)length);
                meta=QualityMeta.inspect(videoFormat,true,first);
            }
            eligible(meta!=null && meta.eligible() && !meta.hlg() && meta.restoration>0);
            int[] size=outputSize(meta.width,meta.height);
            eligible(size!=null);
            width=size[0]; height=size[1]; rotation=meta.rotation;
            duration=videoFormat.getLong(MediaFormat.KEY_DURATION,-1L);
            Number fps=videoFormat.getNumber(MediaFormat.KEY_FRAME_RATE);
            float hz=fps==null?30f:fps.floatValue();
            if (duration<=0 || duration>MAX_US || !(hz>0 && hz<=60.1f)) throw new Stop(RULE);
            rate=Math.max(1,Math.min(60,Math.round(hz)));
            long reserve=(long)(targetBitrate(width,height,rate)*1.4*duration/8000000.0)+67108864L;
            long free=Environment.getExternalStorageDirectory().getUsableSpace();
            if (free>0 && free<reserve) throw new Stop("保存用の空き容量が不足しています。");
            videoFormat.setInteger(MediaFormat.KEY_ROTATION,0);
            return rotation==90 || rotation==270?new int[]{height,width}:size;
        }

        private void requireClear(MediaExtractor ex) throws Stop {
            eligible((ex.getSampleFlags()&(MediaExtractor.SAMPLE_FLAG_ENCRYPTED|MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME))==0);
        }
        private boolean feed() throws Exception {
            int index=decoder.dequeueInputBuffer(1000);
            if (index<0) return false;
            if (video.getSampleTrackIndex()<0) {
                decoder.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                return true;
            }
            requireClear(video);
            ByteBuffer buf=decoder.getInputBuffer(index);
            require(buf!=null);
            buf.clear();
            long size=video.getSampleSize(),pts=video.getSampleTime();
            eligible(size>0 && size<=buf.capacity() && pts>=0 && pts<=MAX_US && fed<36060);
            require(video.readSampleData(buf,0)==size);
            decoder.queueInputBuffer(index,0,(int)size,pts,0);
            fed++;
            video.advance();
            return false;
        }

        private void copyAudio(long until) throws Exception {
            while (audio!=null && audio.getSampleTrackIndex()>=0 && audio.getSampleTime()<=until) {
                check();
                requireClear(audio);
                long pts=audio.getSampleTime(),size=audio.getSampleSize();
                if (pts>=0) {
                    eligible(pts>audioPts && pts<=MAX_US+1000000L && size>0 && size<=aac.capacity());
                    aac.clear();
                    require(audio.readSampleData(aac,0)==size);
                    sound.set(0,(int)size,pts,MediaCodec.BUFFER_FLAG_KEY_FRAME);
                    mux.writeSampleData(audioOut,aac,sound);
                    audioPts=pts;
                }
                audio.advance();
            }
        }

        private void drain(long timeout) throws Exception {
            while (!finished) {
                check();
                int index=encoder.dequeueOutputBuffer(encoded,timeout);
                if (index==MediaCodec.INFO_TRY_AGAIN_LATER) return;
                timeout=0;
                if (index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    require(videoOut<0);
                    videoOut=mux.addTrack(encoder.getOutputFormat());
                    if (audioFormat!=null) audioOut=mux.addTrack(audioFormat);
                    mux.start();
                } else if (index>=0) {
                    try {
                        if (encoded.size>0 && (encoded.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0) {
                            long pts=encoded.presentationTimeUs;
                            require(videoOut>=0 && pts>videoPts);
                            copyAudio(pts);
                            ByteBuffer data=encoder.getOutputBuffer(index);
                            require(data!=null);
                            mux.writeSampleData(videoOut,data,encoded);
                            videoPts=pts;
                            written++;
                            int fraction=(int)Math.min(99,pts*100/duration);
                            if (percent!=fraction) {
                                percent=fraction;
                                ui.post(()->{
                                    if (progress.isShowing()) progress.setMessage("高画質化中　"+fraction+"%\nこの画面を開いたままにしてください。");
                                });
                            }
                        }
                        finished=(encoded.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    } finally { encoder.releaseOutputBuffer(index,false); }
                }
            }
        }

        // Some devices list software and hardware encoders in a different order.
        // Try another compatible AVC encoder before consuming any input, never
        // change resolution silently or retry an interrupted write.
        private Surface encoderInput(MediaFormat format) throws Exception {
            MediaCodecList codecs=new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            String preferred=codecs.findEncoderForFormat(format);
            java.util.LinkedHashSet<String> choices=new java.util.LinkedHashSet<>();
            if (preferred!=null) choices.add(preferred);
            for (MediaCodecInfo info:codecs.getCodecInfos()) {
                if (!info.isEncoder() || info.isAlias()) continue;
                try {
                    if (info.getCapabilitiesForType("video/avc").isFormatSupported(format))
                        choices.add(info.getName());
                } catch (IllegalArgumentException notAvc) {}
            }
            // An incomplete codec capability table can still accept the
            // requested configuration through the platform default.
            if (choices.isEmpty()) choices.add(null);
            for (String name:choices) {
                check();
                try {
                    encoder=name==null?MediaCodec.createEncoderByType("video/avc"):MediaCodec.createByCodecName(name);
                    encoder.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
                    return encoder.createInputSurface();
                } catch (java.io.IOException | RuntimeException unavailable) {
                    if (encoder!=null) try { encoder.release(); } catch (RuntimeException ignored) {}
                    encoder=null;
                }
            }
            throw new Stop("このサイズでのH.264動画の保存に対応していません。");
        }

        void convert(FileDescriptor out) throws Exception {
            MediaFormat target=MediaFormat.createVideoFormat("video/avc",width,height);
            target.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            target.setInteger(MediaFormat.KEY_BIT_RATE,targetBitrate(width,height,rate));
            target.setInteger(MediaFormat.KEY_FRAME_RATE,rate);
            target.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,2);
            target.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
            target.setInteger(MediaFormat.KEY_COLOR_STANDARD,MediaFormat.COLOR_STANDARD_BT709);
            target.setInteger(MediaFormat.KEY_COLOR_RANGE,MediaFormat.COLOR_RANGE_LIMITED);
            target.setInteger(MediaFormat.KEY_COLOR_TRANSFER,MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            gpu.open(encoderInput(target),videoFormat,width,height,rotation);
            encoder.start();
            decoder=MediaCodec.createDecoderByType(videoFormat.getString(MediaFormat.KEY_MIME));
            decoder.configure(videoFormat,gpu.input,null,0);
            decoder.start();
            mux=new MediaMuxer(out,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            mux.setOrientationHint(rotation);

            boolean inputEnd=false,decodeEnd=false;
            long watchdog=SystemClock.elapsedRealtime();
            while (!decodeEnd) {
                check();
                drain(0);
                if (!inputEnd) inputEnd=feed();
                int index=decoder.dequeueOutputBuffer(decoded,5000);
                if (index>=0) {
                    decodeEnd=(decoded.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    boolean render=decoded.size>0 && (decoded.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0;
                    decoder.releaseOutputBuffer(index,render);
                    if (render) {
                        long pts=decoded.presentationTimeUs;
                        eligible(pts>prior && pts<=MAX_US);
                        drain(0);
                        gpu.render(pts,prior);
                        prior=pts;
                        drawn++;
                        watchdog=SystemClock.elapsedRealtime();
                    }
                } else if (index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFormat=decoder.getOutputFormat();
                    int w=outFormat.getInteger("crop-right",outFormat.getInteger("width")-1)
                            -outFormat.getInteger("crop-left",0)+1;
                    int h=outFormat.getInteger("crop-bottom",outFormat.getInteger("height")-1)
                            -outFormat.getInteger("crop-top",0)+1;
                    eligible(w==gpu.srcW && h==gpu.srcH);
                }
                require(SystemClock.elapsedRealtime()-watchdog<20000L);
            }
            require(inputEnd && drawn>0 && fed==drawn);
            encoder.signalEndOfInputStream();
            watchdog=SystemClock.elapsedRealtime();
            while (!finished) {
                drain(10000);
                require(SystemClock.elapsedRealtime()-watchdog<20000L);
            }
            require(written==drawn && Math.abs(videoPts-prior)<5000L);
            copyAudio(Long.MAX_VALUE);
            require(audio==null || audioPts>=0);
            mux.stop();
            mux.release();
            mux=null;
        }

        void verify(FileDescriptor fd) throws Exception {
            MediaExtractor verify=new MediaExtractor();
            try {
                verify.setDataSource(fd,0,Os.fstat(fd).st_size);
                require(verify.getTrackCount()==(audio==null?1:2));
                boolean picture=false,soundOk=audio==null;
                for (int i=0;i<verify.getTrackCount();i++) {
                    MediaFormat f=verify.getTrackFormat(i);
                    String mime=f.getString(MediaFormat.KEY_MIME);
                    if ("video/avc".equals(mime)) {
                        require(f.getInteger(MediaFormat.KEY_WIDTH)==width && f.getInteger(MediaFormat.KEY_HEIGHT)==height);
                        require(f.getInteger(MediaFormat.KEY_ROTATION,0)==rotation);
                        require(f.getLong(MediaFormat.KEY_DURATION,0)>0);
                        verify.selectTrack(i);
                        picture=verify.getSampleSize()>0;
                    } else if ("audio/mp4a-latm".equals(mime)) {
                        soundOk=f.getLong(MediaFormat.KEY_DURATION,0)>0;
                    }
                }
                require(picture && soundOk);
            } finally { verify.release(); }
        }

        @Override public void close() {
            if (decoder!=null) try { decoder.release(); } catch (RuntimeException ignored) {}
            gpu.close();
            if (encoder!=null) try { encoder.release(); } catch (RuntimeException ignored) {}
            if (mux!=null) try { mux.release(); } catch (RuntimeException ignored) {}
            if (audio!=null) try { audio.release(); } catch (RuntimeException ignored) {}
            try { video.release(); } catch (RuntimeException ignored) {}
        }
    }

    private static final String VERTEX="#version 300 es\n"+
            "precision highp float;\nout highp vec2 vUv;\nuniform mat4 uTransform;\n"+
            "void main(){vec2 uv=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));"+
            "gl_Position=vec4(uv*2.0-1.0,0.0,1.0);vUv=(uTransform*vec4(uv,0.0,1.0)).xy;}";
    private static final int OES=GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
    private static final int TEX=GLES30.GL_TEXTURE_2D;
    private static final int RECORDABLE=0x3142;
    private static final class Renderer {
        final int[] state=new int[5],textures=new int[5];
        final float[] matrix=new float[16],previous=new float[16];
        final Semaphore arrived=new Semaphore(0);
        Surface input,output;
        SurfaceTexture surfaceTexture;
        EGLDisplay display;
        EGLContext context;
        EGLSurface window;
        boolean initialized;
        int program,srcW,srcH,width,height,slot,count;
        int transform,texel,bounds,history,past,faceUniform;
        QualityPortrait portrait;
        float[] face;
        long portraitStart;
        boolean portraitDisabled;

        int uniform(String name) {
            int id=GLES30.glGetUniformLocation(program,name);
            require(id!=-1);
            return id;
        }
        void attach(int kind,String text) {
            int shader=GLES30.glCreateShader(kind);
            GLES30.glShaderSource(shader,text);
            GLES30.glCompileShader(shader);
            GLES30.glGetShaderiv(shader,GLES30.GL_COMPILE_STATUS,state,0);
            require(state[0]!=0);
            GLES30.glAttachShader(program,shader);
            GLES30.glDeleteShader(shader);
        }
        void open(Surface output,MediaFormat src,int w,int h,int rotation) {
            this.output=output;
            width=w; height=h;
            srcW=src.getInteger(MediaFormat.KEY_WIDTH);
            srcH=src.getInteger(MediaFormat.KEY_HEIGHT);
            display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            initialized=EGL14.eglInitialize(display,state,0,state,1);
            require(initialized && EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API));
            int[] attributes={EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RENDERABLE_TYPE,EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                    EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,
                    RECORDABLE,1,EGL14.EGL_NONE};
            EGLConfig[] configs=new EGLConfig[1];
            require(EGL14.eglChooseConfig(display,attributes,0,configs,0,1,state,0) && state[0]>0);
            context=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE},0);
            require(context!=null && !context.equals(EGL14.EGL_NO_CONTEXT));
            window=EGL14.eglCreateWindowSurface(display,configs[0],output,new int[]{EGL14.EGL_NONE},0);
            require(window!=null && !window.equals(EGL14.EGL_NO_SURFACE));
            require(EGL14.eglMakeCurrent(display,window,window,context));
            require(EGL14.eglQuerySurface(display,window,EGL14.EGL_WIDTH,state,0) && state[0]==width
                    && EGL14.eglQuerySurface(display,window,EGL14.EGL_HEIGHT,state,0) && state[0]==height);
            GLES30.glViewport(0,0,width,height);
            program=GLES30.glCreateProgram();
            attach(GLES30.GL_VERTEX_SHADER,VERTEX);
            attach(GLES30.GL_FRAGMENT_SHADER,QualityShader.fragment(false,true));
            GLES30.glLinkProgram(program);
            GLES30.glGetProgramiv(program,GLES30.GL_LINK_STATUS,state,0);
            require(state[0]!=0);
            GLES30.glUseProgram(program);
            transform=uniform("uTransform"); texel=uniform("uTexel"); bounds=uniform("uBounds");
            history=uniform("uUseHistory"); past=uniform("uPastCount");
            // A stored rotation flag means the encoder sees a sideways face.
            // Leave region weighting off then; full-frame AI still runs.
            if (rotation==0) {
                portrait=new QualityPortrait();
                faceUniform=uniform("uFace");
            }
            GLES30.glUniform2f(uniform("uRatio"),srcW/(float)width,srcH/(float)height);
            GLES30.glUniform1f(uniform("uStrength"),1f);
            GLES30.glUniform1f(uniform("uRestore"),1f);
            GLES30.glUniform1i(uniform("uBoost"),2);
            GLES30.glUniform1i(uniform("uAiSr"),1);
            GLES30.glUniform1i(uniform("uMultiSr"),1);
            GLES30.glUniform1i(uniform("uVideo"),0);
            GLES30.glGenTextures(5,textures,0);
            for (int i=4;i>=0;i--) {
                int target=i==0 ? OES : TEX;
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0+i);
                GLES30.glBindTexture(target,textures[i]);
                int filter=i==0?GLES30.GL_LINEAR:GLES30.GL_NEAREST;
                GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_MIN_FILTER,filter);
                GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_MAG_FILTER,filter);
                GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_CLAMP_TO_EDGE);
                GLES30.glTexParameteri(target,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_CLAMP_TO_EDGE);
                if (i>0) {
                    GLES30.glUniform1i(uniform(i==1?"uHistory":"uPast"+i),i);
                    GLES30.glTexStorage2D(TEX,1,GLES30.GL_RGB8,width,height);
                }
            }
            require(GLES30.glGetError()==GLES30.GL_NO_ERROR);
            surfaceTexture=new SurfaceTexture(textures[0]);
            surfaceTexture.setDefaultBufferSize(srcW,srcH);
            surfaceTexture.setOnFrameAvailableListener(t->arrived.release(),new Handler(Looper.getMainLooper()));
            input=new Surface(surfaceTexture);
        }

        // Handshake one decoded frame at a time; no wall-clock playback, no skipped frames.
        void render(long pts,long prior) throws Exception {
            require(arrived.tryAcquire(5,TimeUnit.SECONDS));
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            surfaceTexture.updateTexImage();
            eligible(QualityGl.sdr(surfaceTexture.getDataSpace()));
            surfaceTexture.getTransformMatrix(matrix);
            if (pts-prior>200000L || !java.util.Arrays.equals(matrix,previous)) {
                count=0;
                if (portrait!=null) portrait.reset();
                face=null;
            }
            // Limit detector age in video time too. Offline rendering can run
            // significantly faster than wall time.
            if (portrait!=null) {
                if (face!=null && pts-portraitStart<=300000L)
                    GLES30.glUniform4f(faceUniform,face[0],face[1],face[2],face[3]);
                else GLES30.glUniform4f(faceUniform,0,0,0,0);
            }
            System.arraycopy(matrix,0,previous,0,16);
            float x=matrix[12],y=matrix[13],a=matrix[0],b=matrix[5];
            eligible(a!=0 && b!=0 && matrix[1]==0 && matrix[4]==0);
            float dx=Math.abs(a)/srcW,dy=Math.abs(b)/srcH;
            GLES30.glUniformMatrix4fv(transform,1,false,matrix,0);
            GLES30.glUniform2f(texel,dx,dy);
            GLES30.glUniform4f(bounds,x+Math.min(a,0f)+.5f*dx,y+Math.min(b,0f)+.5f*dy,
                    x+Math.max(a,0f)-.5f*dx,y+Math.max(b,0f)-.5f*dy);
            GLES30.glUniform1i(history,count>0?1:0);
            GLES30.glUniform1i(past,count);
            for (int i=1;i<=4;i++) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0+i);
                GLES30.glBindTexture(TEX,textures[1+((slot+4-i)&3)]);
            }
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
            // Unit four is now the oldest sample, safe to recycle after the draw.
            GLES30.glCopyTexSubImage2D(TEX,0,0,0,0,0,width,height);
            require(GLES30.glGetError()==GLES30.GL_NO_ERROR);
            if (portrait!=null && !portraitDisabled) {
                try {
                    float[] found=portrait.sample(width,height);
                    if (found!=face) portraitStart=pts;
                    face=found;
                } catch (RuntimeException | LinkageError | OutOfMemoryError ignored) {
                    face=null;
                    portraitDisabled=true;
                }
            }
            require(EGLExt.eglPresentationTimeANDROID(display,window,pts*1000L));
            require(EGL14.eglSwapBuffers(display,window));
            count=Math.min(4,count+1);
            slot=(slot+1)&3;
        }

        void close() {
            if (portrait!=null) try {portrait.close();} catch (RuntimeException | LinkageError ignored) {}
            if (input!=null) try {input.release();} catch (RuntimeException ignored) {}
            if (surfaceTexture!=null) try {surfaceTexture.release();} catch (RuntimeException ignored) {}
            if (initialized) {
                try { EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT); } catch (RuntimeException ignored) {}
                if (window!=null && !EGL14.EGL_NO_SURFACE.equals(window))
                    try { EGL14.eglDestroySurface(display,window); } catch (RuntimeException ignored) {}
                if (context!=null && !EGL14.EGL_NO_CONTEXT.equals(context))
                    try { EGL14.eglDestroyContext(display,context); } catch (RuntimeException ignored) {}
                try { EGL14.eglReleaseThread(); } catch (RuntimeException ignored) {}
                try { EGL14.eglTerminate(display); } catch (RuntimeException ignored) {}
            }
            if (output!=null) try { output.release(); } catch (RuntimeException ignored) {}
        }
    }
}
