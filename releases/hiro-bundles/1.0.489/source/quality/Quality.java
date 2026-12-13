package app.hiro.mxplay;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.Toast;
import com.mxtech.media.FFPlayer;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Per-playback opt-in only. MX retains its holder and the original video layer.
 * EGL owns a separate hidden child. The child is shown only after a real swap.
 */
public final class Quality {
    private Quality() {}
    private static final AtomicBoolean probing = new AtomicBoolean();
    private static volatile Session live;
    private static Session switching;
    private static final String TITLE = "画質設定  ·  HW+";
    private static final String UNAVAILABLE = "この動画は直接出力を維持します。";
    private static final String RULE = "端末内の拡大再生向けです。H.264・8bit・BT.709のSDR動画で、フルHDまで対応します。";

    private static FFPlayer current(ActivityScreen s) {
        l c = s.i0;
        if (s.isFinishing() || s.isDestroyed() || c==null || c.R!=4 || c.X<3 || c.U==null
                || !(c.U.e instanceof FFPlayer)) return null;
        return (FFPlayer)c.U.e;
    }

    public static boolean supported(Object host) {
        return Build.VERSION.SDK_INT>=36 && Build.MODEL!=null && Build.MODEL.startsWith("SM-S948")
            && host instanceof ActivityScreen && current((ActivityScreen)host)!=null;
    }

    private static void toast(ActivityScreen s,String text) {
        if (s!=null && !s.isFinishing() && !s.isDestroyed())
            Toast.makeText(s,text,Toast.LENGTH_SHORT).show();
    }

    private static boolean hot(ActivityScreen s) {
        PowerManager pm=s.getSystemService(PowerManager.class);
        return pm!=null && (pm.isPowerSaveMode() || pm.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_MODERATE);
    }

    static String reject(ActivityScreen s,FFPlayer f,QualityMeta meta) {
        if (meta==null || !meta.eligible() || current(s)!=f) return UNAVAILABLE;
        try {
            if ((s.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0
                    || !f.isPrepared() || !f.hasVideoTrack() || !f.isOMXVideoDecoderUsed()
                    || f.y || f.isMXD() || f.isMXV() || f.c()!=meta.width || f.a()!=meta.height)
                return UNAVAILABLE;
            int format=f.pixelFormat(), index=f.getVideoStreamIndex();
            if ((format!=-1 && format!=0 && format!=12 && format!=23) || index<0 ||
                    !"h264".equalsIgnoreCase(f.getStreamCodec(index,0))) return UNAVAILABLE;
            if (hot(s)) return "省電力モードまたは端末の温度により、直接出力を維持します。";
            if (!validSpeed(f.frameTime(),f.P)) return "負荷を抑えるため、再生速度換算で60fpsまで対応します。";
            if (s.U0==null || !s.U0.isAttachedToWindow() || !s.U0.isShown() || s.W0==null
                    || s.W0!=f.p || s.U0.getHolder()!=s.W0 || !s.W0.getSurface().isValid()
                    || s.U0.getDisplay()==null || s.isInPictureInPictureMode()) return UNAVAILABLE;
            Rect r=s.W0.getSurfaceFrame();
            if (r.width()<=0 || r.height()<=0 || s.U0.getWidth()<=0 || s.U0.getHeight()<=0) return UNAVAILABLE;
            if (s.U0.getWidth()<meta.width || s.U0.getHeight()<meta.height)
                return "縮小表示では直接出力を使います。横画面や全画面でお試しください。";
            return null;
        } catch(RuntimeException | LinkageError ignored) {return UNAVAILABLE;}
    }

    static boolean validSpeed(int ns,double speed) {
        return ns>0 && speed>0 && speed*1e9/ns<=60.001;
    }

    public static void show(Object host) {
        if (!supported(host)) return;
        ActivityScreen s=(ActivityScreen)host;
        FFPlayer f=current(s);
        try {
            Session old=live;
            if (old!=null && old.f==f) {
                s.C0(new AlertDialog.Builder(s).setTitle(TITLE)
                    .setMessage(old.meta.summary()+"\n\n"+(old.shown?"輪郭補正中":"輪郭補正の準備中")
                        +"\n元の映像を比較するには直接出力に戻してください。")
                    .setNegativeButton("閉じる",null)
                    .setPositiveButton("直接出力に戻す",(d,w)->old.restore(null)).create());
                return;
            }
            if (old!=null) { toast(s,"別の画面で輪郭補正を使用中です。");return; }
            Uri uri=f.N;
            AlertDialog dialog=new AlertDialog.Builder(s).setTitle(TITLE)
                .setMessage("映像の色と形式を確認中…")
                .setNegativeButton("閉じる",null)
                .setPositiveButton("輪郭補正を試す",null).create();
            s.C0(dialog);
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
            if ((QualityMeta.path(uri)==null && !QualityMeta.media(uri)) || !probing.compareAndSet(false,true)) {
                dialog.setMessage(UNAVAILABLE+"\n\n"+RULE);
                return;
            }
            WeakReference<AlertDialog> weak=new WeakReference<>(dialog);
            WeakReference<ActivityScreen> activity=new WeakReference<>(s);
            WeakReference<FFPlayer> owner=new WeakReference<>(f);
            android.content.Context context=s.getApplicationContext();
            Handler main=new Handler(Looper.getMainLooper());
            try {
                new Thread(()->{
                    QualityMeta info;
                    try { info=QualityMeta.read(uri,context); }
                    finally { probing.set(false); }
                    main.post(()->complete(weak.get(),activity.get(),owner.get(),uri,info));
                },"MX color check").start();
            } catch (RuntimeException e) { probing.set(false);dialog.setMessage(UNAVAILABLE); }
        } catch(RuntimeException | LinkageError e) { toast(s,UNAVAILABLE); }
    }

    private static void complete(AlertDialog dialog, ActivityScreen s, FFPlayer f,Uri uri,QualityMeta info) {
        if (dialog==null || !dialog.isShowing() || s==null || f==null) return;
        if (current(s)!=f || !uri.equals(f.N)) { dialog.dismiss(); return; }
        String status=reject(s,f,info);
        String summary=info==null?"映像情報を確認できませんでした。":info.width+" × "+info.height+"\n"+info.summary();
        if (status!=null) { dialog.setMessage(summary+"\n\n"+status+"\n"+RULE);return; }
        dialog.setMessage(summary+"\n\n現在は直接出力です。\n輪郭のぼやけを抑え、明暗の境目を軽く強調します。処理負荷が増えます。\n\n今回の再生だけ有効です。画面の切り替えや停止で解除します。");
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            dialog.dismiss();
            if (live!=null || current(s)!=f || !uri.equals(f.N) || reject(s,f,info)!=null) {toast(s,UNAVAILABLE);return;}
            try { new Session(s,f,uri,info).begin(); }
            catch (RuntimeException | LinkageError e) { toast(s,UNAVAILABLE); }
        });
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
    }

    // Only a deliberate l0 call initiated below may redirect its Surface argument.
    public static Surface select(FFPlayer f,Surface original) {
        if (Looper.myLooper()!=Looper.getMainLooper()) return original;
        Session a=switching;
        if (a==null || a!=live || a.f!=f || a.original!=original || a.invalid || a.closed
                || a.input==null || !a.input.isValid()) return original;
        a.routed=true;
        return a.input;
    }

    public static void binding(FFPlayer f) {
        Session a=live;
        if (a!=null && a.f==f && !(Looper.myLooper()==Looper.getMainLooper() && a==switching)) closed(f);
    }

    public static void closed(FFPlayer f) {
        Session a=live;
        if (a==null || a.f!=f) return;
        a.invalid=true;
        if (Looper.myLooper()==Looper.getMainLooper()) a.dispose();
        else a.main.post(a::dispose);
    }

    public static void stop(ActivityScreen s) {
        Session a=live;
        if (a!=null && a.s==s) a.restore(null);
    }

    public static void state(FFPlayer f) {
        Session a=live;
        if (a!=null && a.f==f) a.main.post(a::refresh);
    }

    static int scaled(int src, int limit, double factor) {
        return Math.max(src,Math.min(limit,(int)Math.round(src*factor)));
    }

    private static final class Session {
        final ActivityScreen s;
        final FFPlayer f;
        final Uri uri;
        final QualityMeta meta;
        final SurfaceView view;
        final SurfaceHolder holder;
        final Surface original;
        final SurfaceControl parentControl;
        final Handler main=new Handler(Looper.getMainLooper());
        final HandlerThread thread=new HandlerThread("MX SDR GPU");
        final QualityGl gl=new QualityGl();
        final Runnable timeout=()->restore("輪郭補正を開始できなかったため、直接出力に戻しました。");
        final Runnable health=this::refresh;
        Surface input, output;
        Handler worker;
        SurfaceControl child;
        volatile boolean invalid,closed;
        boolean routed,shown;
        float lastHint;
        int sw,sh;
        Session(ActivityScreen s,FFPlayer f,Uri uri,QualityMeta m) {
            this.s=s;this.f=f;this.uri=uri;meta=m;
            view=s.U0;holder=s.W0;original=holder.getSurface();parentControl=view.getSurfaceControl();
        }

        boolean owns() {
            return !invalid && !closed && live==this && current(s)==f && uri.equals(f.N)
                && s.U0==view && s.W0==holder && f.p==holder && original.isValid()
                && holder.getSurface()==original && view.getSurfaceControl()==parentControl && parentControl!=null && parentControl.isValid();
        }

        void begin() {
            live=this;
            try {
                sw=holder.getSurfaceFrame().width();
                sh=holder.getSurfaceFrame().height();
                int w=meta.width,h=meta.height;
                double bound=Math.min(2.0,Math.min(3120.0/Math.max(w,h),1440.0/Math.min(w,h)));
                double factor=Math.min(bound,Math.min(view.getWidth()/(double)w,view.getHeight()/(double)h));
                int x=scaled(w,3120,factor),y=scaled(h,3120,factor);
                SurfaceControl parent=view.getSurfaceControl();
                if (parent==null || !parent.isValid() || !owns()) { dispose();return; }
                child=new SurfaceControl.Builder().setParent(parent).setName("MX SDR detail")
                    .setHidden(true).setFormat(PixelFormat.RGBA_8888).setOpaque(true).setBufferSize(x,y).build();
                try (SurfaceControl.Transaction t=new SurfaceControl.Transaction()) {
                    t.setLayer(child,1).setScale(child,sw/(float)x,sh/(float)y).apply();
                }
                output=new Surface(child);
                thread.start();
                worker=new Handler(thread.getLooper());
                main.postDelayed(timeout,4500);
                if (!worker.post(this::open)) throw new IllegalStateException();
            } catch (RuntimeException | LinkageError e) {dispose();toast(s,UNAVAILABLE);}
        }

        void open() {
            if (closed || invalid) return;
            try {
                Surface prepared=gl.open(output,meta.width,meta.height,worker,
                        ()->main.post(()->restore(UNAVAILABLE)),()->main.post(this::first));
                main.post(()->attach(prepared));
            } catch (RuntimeException | LinkageError e) {main.post(timeout);}
        }

        void attach(Surface target) {
            if (closed) return;
            if (!owns() || reject(s,f,meta)!=null) { dispose();toast(s,UNAVAILABLE);return; }
            input=target;
            boolean accepted=false;
            try {
                switching=this;
                accepted=f.l0(holder,view.getDisplay(),0x20);
            } catch(RuntimeException | LinkageError ignored) {
            } finally {switching=null;}
            if (!accepted || !routed) {restore("この動画は直接出力で再生します。");return;}
            main.removeCallbacks(timeout);
            main.postDelayed(timeout,3500);
        }

        void first() {
            if (closed || !routed || shown) return;
            if (!owns() || reject(s,f,meta)!=null) {restore(null);return;}
            try {
                if (!child.isValid()) {restore(null);return;}
                try(SurfaceControl.Transaction t=new SurfaceControl.Transaction()) {
                    t.setVisibility(child,true).apply();
                }
                shown=true;
                main.removeCallbacks(timeout);
                refresh();
                if (!closed) toast(s,"輪郭補正をオンにしました");
            } catch (RuntimeException | LinkageError e) {restore(UNAVAILABLE);}
        }

        void refresh() {
            if (!shown || closed || invalid) return;
            main.removeCallbacks(health);
            try {
                if (!owns() || reject(s,f,meta)!=null || !child.isValid() ||
                    holder.getSurfaceFrame().width()!=sw || holder.getSurfaceFrame().height()!=sh) {
                    restore("直接出力に戻しました。");return;
                }
                float hz=f.r?(float)(f.P*1e9/f.frameTime()):0;
                if (hz!=lastHint) {
                    output.setFrameRate(hz,Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
                    lastHint=hz;
                }
                if (f.r) main.postDelayed(health,5000);
            } catch (RuntimeException | LinkageError e) {restore(UNAVAILABLE);}
        }

        void restore(String message) {
            if (closed || this!=live) return;
            boolean reset=routed && !invalid && s.i0!=null && s.i0.U!=null && s.i0.U.e==f
                && f.p==holder && s.W0==holder && original.isValid();
            live=null;
            // MX itself handles a failed B0 rebind through its existing recovery path.
            try { if (reset) s.i0.B0(holder,view.getDisplay(),0); }
            catch (RuntimeException | LinkageError ignored) {
                try { if (s.i0!=null && s.i0.U!=null && s.i0.U.e==f && !f.l0(holder,view.getDisplay(),0x20)) throw new IllegalStateException(); }
                catch (RuntimeException | LinkageError unavailable) { message="画面を閉じて動画を開き直してください。"; }
            } finally { dispose(); }
            if (message!=null) toast(s,message);
        }

        void dispose() {
            if (closed) return;
            closed=true;
            if (live==this) live=null;
            main.removeCallbacks(timeout);
            main.removeCallbacks(health);
            if (child!=null) {
                try (SurfaceControl.Transaction t=new SurfaceControl.Transaction()) {
                    if (child.isValid()) t.setVisibility(child,false).reparent(child,null).apply();
                } catch (RuntimeException | LinkageError ignored) {}
                child.release();
            }
            if (worker==null || !worker.post(()->{
                try {gl.close();} finally {if(output!=null) output.release();thread.quitSafely();}
            })) {
                if (output!=null) output.release();
                thread.quitSafely();
            }
        }
    }
}
