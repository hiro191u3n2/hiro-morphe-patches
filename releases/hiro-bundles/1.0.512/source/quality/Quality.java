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
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.widget.TextView;
import com.mxtech.media.FFPlayer;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Eligible local clips can use automatic or one-time correction. MX retains its holder and the original video layer.
 * EGL owns a separate hidden child. The child is shown only after a real swap.
 */
public final class Quality {
    private Quality() {}
    private static final AtomicBoolean probing = new AtomicBoolean();
    private static volatile Session live;
    private static Session switching;
    private static final String TITLE = "画質設定  ·  HW+";
    private static final String UNAVAILABLE = "この動画は直接出力を維持します。";
    private static final String RULE = "端末内の4K UHDまでの8bit SDR動画と、HEVC Main10のBT.2020／HLG（リミテッド）に対応。HLGは10bit出力が必要です。PQ・保護動画などは直接出力します。";

    private static final String PREF="hiro_mx_sdr";
    private static final String AUTO="automatic";
    private static final String ANIME="anime";
    private static final String MULTI_SR="multi_sr";
    private static final String AI_SR="ai_sr";
    private static final String BOOST="sr_strength";
    static final int COMPARE_ID=android.view.View.generateViewId();
    // Keep the choice across MX's temporary Surface replacements. A change
    // of player, screen or clip must never inherit the last comparison.
    private static WeakReference<ActivityScreen> compareHost=new WeakReference<>(null);
    private static WeakReference<FFPlayer> comparePlayer=new WeakReference<>(null);
    private static WeakReference<Uri> compareUri=new WeakReference<>(null);
    private static void rememberSplit(ActivityScreen s,FFPlayer f,boolean value) {
        compareHost=new WeakReference<>(value?s:null);
        comparePlayer=new WeakReference<>(value?f:null);
        compareUri=new WeakReference<>(value?f.N:null);
    }
    private static void forgetSplit(FFPlayer f) {
        if (comparePlayer.get()==f) {
            compareHost.clear();comparePlayer.clear();compareUri.clear();
        }
    }
    private static boolean comparing(ActivityScreen s,FFPlayer f) {
        return compareHost.get()==s && comparePlayer.get()==f && f!=null &&
                f.N!=null && f.N.equals(compareUri.get());
    }
    private static boolean mayResume(ActivityScreen s,FFPlayer f) {
        return automatic(s) || comparing(s,f);
    }
    static final int INFO_ID=android.view.View.generateViewId();
    // UI state is main-thread only. Neither history nor file identifiers are persisted.
    private static WeakReference<ActivityScreen> foreground=new WeakReference<>(null);
    private static WeakReference<FFPlayer> bypass=new WeakReference<>(null);
    private static WeakReference<Uri> bypassUri=new WeakReference<>(null);
    private static Auto pending;
    private static WeakReference<FFPlayer> lastOwner=new WeakReference<>(null);
    private static WeakReference<Uri> lastUri=new WeakReference<>(null);
    private static String reason;
    // Only short local labels, never media names, paths or exception messages.
    private static void note(FFPlayer f,String why) {
        lastOwner=new WeakReference<>(f);
        lastUri=new WeakReference<>(f==null?null:f.N);
        reason=why;
    }
    private static String detail(FFPlayer f) {
        return lastOwner.get()==f && f.N!=null && f.N.equals(lastUri.get()) ? reason : null;
    }
    private static final AtomicBoolean readingAuto=new AtomicBoolean();

    static boolean automatic(ActivityScreen s) {
        try { return s.getSharedPreferences(PREF,0).getBoolean(AUTO,true); }
        catch (RuntimeException e) { return false; }
    }
    private static void hold(FFPlayer f) {
        bypass=new WeakReference<>(f);
        bypassUri=new WeakReference<>(f==null?null:f.N);
    }
    static boolean held(FFPlayer f) {
        return f!=null && bypass.get()==f && f.N!=null && f.N.equals(bypassUri.get());
    }

    private static void toggle(ActivityScreen s,FFPlayer f,boolean enable) {
        if (s.isDestroyed() || s.isFinishing()) return;
        try { s.getSharedPreferences(PREF,0).edit().putBoolean(AUTO,enable).apply(); }
        catch (RuntimeException e) {toast(s,"自動補正の設定を保存できませんでした。");return;}
        cancel(s,null);
        if (enable) {
            if (held(f)) hold(null);
            request(s);
        } else {
            forgetSplit(f);
            hold(f);
            Session a=live;
            if (a!=null && a.s==s && a.f==f) a.restore(null);
        }
        toast(s,enable?"対応動画の自動補正をオンにしました":"自動補正をオフにしました");
    }
    static boolean anime(ActivityScreen s) {
        try { return s.getSharedPreferences(PREF,0).getBoolean(ANIME,false); }
        catch (RuntimeException e) { return false; }
    }

    private static final String HUD="playback_status";
    static boolean hudEnabled(ActivityScreen s) {
        try { return s.getSharedPreferences(PREF,0).getBoolean(HUD,true); }
        catch (RuntimeException ignored) { return false; }
    }

    private static boolean playing(ActivityScreen s,FFPlayer f) {
        return foreground.get()==s && f!=null && s.i0.X==5 && f.r &&
                !s.isInPictureInPictureMode() && s.U0!=null && s.U0.isShown();
    }

    // Read only the current player. Never retain a clip, old session or playback
    // view in the periodic callback. Stop metering whenever the HUD is hidden.
    static String snapshot(ActivityScreen s) {
        FFPlayer f=current(s);
        Session a=live;
        if (!playing(s,f)) {
            if (a!=null && a.s==s) a.gl.monitor(false);
            return null;
        }
        if (a!=null && a.s==s && a.f==f && !a.closed && !a.invalid && a.uri.equals(f.N)) {
            if (!a.shown) return "シャープネス　待機（準備中）\n補間　待機";
            return a.gl.hud(a.requestedMotion)+"\n"+a.sizeLabel();
        }
        if (pending!=null && pending.owner.get()==f && pending.uri.equals(f.N) && pending.cooling==null)
            return "シャープネス　待機（確認中）\n補間　待機";
        PowerManager pm=s.getSystemService(PowerManager.class);
        int level=pm==null?0:pm.getCurrentThermalStatus();
        boolean severe=level>=PowerManager.THERMAL_STATUS_SEVERE;
        boolean saving=pm!=null && pm.isPowerSaveMode();
        String why=saving ? "省電力モード" : severe ? "高温" : !automatic(s) ? "自動補正オフ" : "直接出力";
        String label="直接出力".equals(why) ? detail(f) : null;
        int w=f.c(), h=f.a();
        return "シャープネス　停止（"+why+"）\n補間　"+
                (motionSetting(s)==0?"オフ":"停止（直接出力）")+
                (label==null?"":"\n理由　"+label)+
                "\n"+QualityGl.thermalLabel(level)+
                (w>0 && h>0 ? "\n"+w+"×"+h : "");
    }

    private static void syncHud(ActivityScreen s,boolean allow) {
        if (Looper.myLooper()!=Looper.getMainLooper()) return;
        try {
            boolean show=allow && foreground.get()==s && playing(s,current(s)) && hudEnabled(s);
            Session a=live;
            if (a!=null && a.s==s) a.gl.monitor(show && !a.closed && !a.invalid);
            QualityHud.update(s,show,show?()->snapshot(s):null);
        } catch (RuntimeException | LinkageError ignored) { /* Optional diagnostics only. */ }
    }

    private static final String MOTION="interpolation_fps";
    static int motionSetting(ActivityScreen s) {
        try {
            int fps=s.getSharedPreferences(PREF,0).getInt(MOTION,0);
            return fps==60 || fps==120 ? fps : 0;
        } catch (RuntimeException invalid) {return 0;}
    }

    // Only use rates available at this resolution. A refresh-rate hint cannot
    // change the user's display preferences and never sets the decoder speed.
    static int motionCap(android.view.Display display,int requested) {
        if (display==null || (requested!=120 && requested!=60)) return 0;
        float max=0;
        try {
            float[] rates=display.getSupportedRefreshRates();
            if (rates!=null) for (float rate:rates) if (Float.isFinite(rate) && rate>max) max=rate;
        } catch (RuntimeException | LinkageError ignored) {}
        if (max<requested-1) {
            try {
                android.view.Display.Mode current=display.getMode();
                if (current!=null) {
                    float active=current.getRefreshRate();
                    if (Float.isFinite(active) && active>max) max=active;
                    for (float alt:current.getAlternativeRefreshRates())
                        if (Float.isFinite(alt) && alt>max) max=alt;
                    for (android.view.Display.Mode mode:display.getSupportedModes()) {
                        if (mode!=null && mode.getPhysicalWidth()==current.getPhysicalWidth()
                                && mode.getPhysicalHeight()==current.getPhysicalHeight()) {
                            float rate=mode.getRefreshRate();
                            if (Float.isFinite(rate) && rate>max) max=rate;
                        }
                    }
                }
            } catch (RuntimeException | LinkageError ignored) {}
        }
        if (max==0) {
            try {
                float current=display.getRefreshRate();
                if (Float.isFinite(current)) max=current;
            } catch (RuntimeException | LinkageError ignored) {}
        }
        return requested==120 && max>=119 ? 120 : max>=59 ? 60 : 0;
    }

    private static android.widget.RadioButton option(ActivityScreen s,android.widget.RadioGroup row,String text) {
        android.widget.RadioButton b=new android.widget.RadioButton(s);
        b.setId(android.view.View.generateViewId());
        b.setText(text);
        row.addView(b,new android.widget.RadioGroup.LayoutParams(0,-2,1f));
        return b;
    }

    private static boolean srSetting(ActivityScreen s,String key) {
        try { return s.getSharedPreferences(PREF,0).getBoolean(key,true); }
        catch (RuntimeException e) { return false; }
    }

    static int strength(ActivityScreen s) {
        try {
            int level=s.getSharedPreferences(PREF,0).getInt(BOOST,1);
            return level>=0 && level<=2 ? level : 0;
        } catch (RuntimeException e) { return 0; }
    }

    private static Session active(ActivityScreen s,FFPlayer f) {
        Session a=live;
        return a!=null && a.f==f && a.s==s && !a.closed && !a.invalid && a.uri.equals(f.N) ? a : null;
    }

    // A click on an already selected preset also restores its two switches.
    // Applying the preference batch first avoids submitting intermediate GL states.
    private static void preset(ActivityScreen s,FFPlayer f,int level,CheckBox multi,CheckBox ai) {
        if (current(s)!=f) return;
        try {
            if (level==0) s.getSharedPreferences(PREF,0).edit().putInt(BOOST,0).apply();
            else s.getSharedPreferences(PREF,0).edit().putInt(BOOST,level)
                .putBoolean(MULTI_SR,true).putBoolean(AI_SR,true).apply();
        } catch (RuntimeException e) {
            toast(s,"画質優先の設定を保存できませんでした。");
            return;
        }
        if (level>0) { multi.setChecked(true); ai.setChecked(true); }
        Session a=active(s,f);
        if (a!=null) a.configureSr();
    }

    private static CheckBox srOption(ActivityScreen s,FFPlayer f,String key,String label) {
        CheckBox box=new CheckBox(s);
        box.setText(label);
        box.setChecked(srSetting(s,key));
        box.setOnCheckedChangeListener((button,enabled)->{
            if (current(s)!=f || srSetting(s,key)==enabled) return;
            try { s.getSharedPreferences(PREF,0).edit().putBoolean(key,enabled).apply(); }
            catch (RuntimeException e) {
                box.setChecked(srSetting(s,key));
                toast(s,"超解像の設定を保存できませんでした。");
                return;
            }
            Session a=active(s,f);
            if (a!=null) a.configureSr();
        });
        return box;
    }

    private static CheckBox comparison(ActivityScreen s,FFPlayer f) {
        CheckBox box=new CheckBox(s);
        Session a=active(s,f);
        box.setId(COMPARE_ID);
        boolean available=a!=null && a.gl.detailEligible();
        box.setText(available ? "左右比較（左は元映像、右は補正後）" : "左右比較（対応するSDR動画で使えます）");
        box.setEnabled(available);
        box.setChecked(available && a.split);
        box.setOnCheckedChangeListener((button,enabled)->{
            if (a==null || current(s)!=f || a!=active(s,f) || !a.gl.detailEligible()) return;
            a.split=enabled;
            rememberSplit(s,f,enabled);
            a.gl.superDetail(strength(s),enabled);
            if (!f.r) a.gl.refreshComparison();
        });
        return box;
    }

    private static void detailControls(android.widget.LinearLayout panel,ActivityScreen s,FFPlayer f,int dp) {
        TextView label=new TextView(s);
        label.setText("画質優先（低解像度のSDR動画）");
        panel.addView(label);
        android.widget.RadioGroup levels=new android.widget.RadioGroup(s);
        levels.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        android.widget.RadioButton standard=option(s,levels,"標準");
        android.widget.RadioButton strong=option(s,levels,"強");
        android.widget.RadioButton max=option(s,levels,"最大");
        int level=strength(s);
        levels.check((level==2?max:level==1?strong:standard).getId());
        panel.addView(levels);
        CheckBox multi=srOption(s,f,MULTI_SR,"複数フレーム超解像");
        CheckBox ai=srOption(s,f,AI_SR,"AI超解像（試験版）");
        standard.setOnClickListener(v->preset(s,f,0,multi,ai));
        strong.setOnClickListener(v->preset(s,f,1,multi,ai));
        max.setOnClickListener(v->preset(s,f,2,multi,ai));
        TextView description=new TextView(s);
        description.setText("「強」「最大」は等倍から輪郭を補正します。短辺720・長辺1920ピクセル以下で1.25倍以上に拡大すると、対応時に両方の超解像も使えます。");
        panel.addView(description);
        panel.addView(multi);
        panel.addView(ai);
        panel.addView(comparison(s,f));
        TextView hint=new TextView(s);
        hint.setText("動きを滑らかにするには「60 fps」を選んでください。「強」「最大」または左右比較中の補間は最大60fpsです。");
        hint.setPadding(0,0,0,dp);
        panel.addView(hint);
    }

    private static boolean exportable(ActivityScreen s,Uri uri) {
        return uri!=null && (QualityMeta.path(uri)!=null || QualityMeta.media(uri))
            && (s.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)==0;
    }

    private static void exportControl(android.widget.LinearLayout panel,ActivityScreen s,FFPlayer f) {
        Uri uri=f.N;
        if (!exportable(s,uri)) return;
        android.widget.Button save=new android.widget.Button(s);
        save.setText("動画全体をAIで高画質化して別名保存（試験版）");
        save.setOnClickListener(v->{
            if (current(s)!=f || !uri.equals(f.N) || !exportable(s,uri)) return;
            try { QualityExport.start(s,uri); }
            catch (RuntimeException | LinkageError e) { toast(s,"高画質保存を開始できませんでした。"); }
        });
        panel.addView(save);
    }

    // A single scroll area keeps the description and all switches reachable
    // on short landscape screens. Dialog actions stay outside the scroller.
    private static ScrollView controls(ActivityScreen s,FFPlayer f,CheckBox anime,String message) {
        android.widget.LinearLayout panel=new android.widget.LinearLayout(s);
        panel.setOrientation(android.widget.LinearLayout.VERTICAL);
        int dp=Math.round(12*s.getResources().getDisplayMetrics().density);
        panel.setPadding(dp,dp,dp,dp);
        TextView info=new TextView(s);
        info.setId(INFO_ID);
        info.setText(message);
        info.setPadding(0,0,0,dp);
        panel.addView(info);
        detailControls(panel,s,f,dp);
        android.widget.TextView title=new android.widget.TextView(s);
        title.setText("フレーム補間（試験版・目標fps）");
        panel.addView(title);
        android.widget.RadioGroup row=new android.widget.RadioGroup(s);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        android.widget.RadioButton off=option(s,row,"オフ");
        android.widget.RadioButton normal=option(s,row,"60 fps");
        android.widget.RadioButton fast=option(s,row,"120 fps");
        int currentRate=motionSetting(s);
        row.check((currentRate==120?fast:currentRate==60?normal:off).getId());
        row.setOnCheckedChangeListener((group,id)->{
            if (id==-1 || s.isFinishing() || s.isDestroyed() || current(s)!=f) return;
            int rate=id==fast.getId()?120:id==normal.getId()?60:0;
            if (motionSetting(s)==rate) return;
            try {
                s.getSharedPreferences(PREF,0).edit().putInt(MOTION,rate).apply();
                Session a=active(s,f);
                if (a!=null) {
                    a.configureMotion(rate);
                    a.refresh();
                }
                if (rate!=0) {
                    if (a==null) toast(s,"補間は対応動画の画質補正中に使えます");
                    else if (a.gl.priorityRate(rate)<rate) toast(s,"設定を保存しました。現在の画質・比較設定では補間は最大60fpsです");
                    else if (a.motionLimit!=rate) toast(s,a.motionLimit==60 ?
                        "この画面では60fpsを上限にします":"この画面では補間を使用できません");
                    else if (cadence(f)>0 && cadence(f)*1.02>=rate)
                        toast(s,"入力が目標に近いため補間を省きます");
                    else toast(s,"補間の目標を"+rate+"fpsにしました。負荷に応じて調整します");
                } else toast(s,"フレーム補間をオフにしました");
            } catch (RuntimeException e) {toast(s,"フレーム補間の設定を保存できませんでした。");}
        });
        panel.addView(row);
        panel.addView(anime);
        exportControl(panel,s,f);
        CheckBox hud=new CheckBox(s);
        hud.setText("再生中に補正状態を表示");
        hud.setChecked(hudEnabled(s));
        hud.setOnCheckedChangeListener((button,enabled)->{
            if (s.isFinishing() || s.isDestroyed() || current(s)!=f) return;
            try {
                s.getSharedPreferences(PREF,0).edit().putBoolean(HUD,enabled).apply();
                syncHud(s,enabled);
            } catch (RuntimeException e) {toast(s,"表示設定を保存できませんでした。");}
        });
        panel.addView(hud);
        ScrollView scroll=new ScrollView(s);
        scroll.addView(panel);
        return scroll;
    }

    private static void updateInfo(AlertDialog dialog,String message) {
        TextView info=dialog.findViewById(INFO_ID);
        if (info!=null) info.setText(message);
    }

    private static AlertDialog.Builder settings(ActivityScreen s,FFPlayer f,String message) {
        boolean active=automatic(s);
        CheckBox box=new CheckBox(s);
        box.setText("アニメ向け補正（等倍・拡大時）");
        box.setChecked(anime(s));
        box.setOnCheckedChangeListener((button,enabled)->{
            if (s.isFinishing() || s.isDestroyed() || current(s)!=f) return;
            try {
                s.getSharedPreferences(PREF,0).edit().putBoolean(ANIME,enabled).apply();
                Session a=live;
                if (a!=null && a.f==f && a.s==s && !a.closed) a.gl.anime(enabled);
            } catch (RuntimeException e) {toast(s,"アニメ向け補正の設定を保存できませんでした。");}
        });
        return new AlertDialog.Builder(s).setTitle(TITLE).setView(controls(s,f,box,message))
                .setNeutralButton(active?"自動補正をオフ":"自動補正をオン",(d,w)->toggle(s,f,!active));
    }

    public static void resume(ActivityScreen s) {
        if (Build.VERSION.SDK_INT<36 || Build.MODEL==null || !Build.MODEL.startsWith("SM-S948")) return;
        foreground=new WeakReference<>(s);
        request(s);
    }
    public static void pause(ActivityScreen s) {
        syncHud(s,false);
        if (foreground.get()==s) foreground.clear();
        interruptStart(s);
    }
    private static void interruptStart(ActivityScreen s) {
        cancel(s,null);
        Session a=live;
        if (a!=null && a.s==s) {
            a.suspendWatch();
            if (a.automatic && !a.shown && a!=switching) a.restore(null);
        }
    }
    public static void playback(ActivityScreen s,int state) {
        if (state==5) request(s);
        else {syncHud(s,false); interruptStart(s);}
    }
    public static void focus(ActivityScreen s,boolean focused) {
        if (focused) request(s);
        else {syncHud(s,false); cancel(s,null);}
    }

    private static void cancel(ActivityScreen s,FFPlayer f) {
        Auto a=pending;
        if (a==null || (s!=null && a.screen.get()!=s) || (f!=null && a.owner.get()!=f)) return;
        pending=null;
        a.main.removeCallbacks(a);
        a.stopCooling();
    }

    public static void request(ActivityScreen s) {
        if (foreground.get()!=s || Looper.myLooper()!=Looper.getMainLooper()) return;
        syncHud(s,true);
        Session active=live;
        if (active!=null) {
            if (active.s==s && playing(s,current(s))) {
                if (active.suspended) active.resumeWatch();
                else if (active.shown) active.motionChanged(); // after MX changes the holder size
            }
            return;
        }
        try {
            FFPlayer f=current(s);
            if (compareHost.get()==s && f!=null && f.N!=null && !comparing(s,f))
                forgetSplit(comparePlayer.get());
            if (f==null || s.i0.X!=5 || f.N==null || held(f)) return;
            if (pending!=null && pending.screen.get()==s && pending.owner.get()==f && pending.uri.equals(f.N)
                    && (pending.cooling==null || hot(s))) return;
            cancel(null,null);
            note(f,null);
            pending=new Auto(s,f);
            // Defer until the view has had time to settle. All checks run again at attach.
            pending.main.postDelayed(pending,96);
        } catch (RuntimeException | LinkageError ignore) { cancel(s,null); }
    }

    // PowerManager dispatches this overload on the main thread. Clear both
    // owners before removal, even if a device refuses to unregister.
    private static final class ThermalWatch implements PowerManager.OnThermalStatusChangedListener {
        private PowerManager pm;
        private Session session;
        private Auto waiting;
        ThermalWatch(ActivityScreen s,Session active,Auto pendingStart) {
            session=active;
            waiting=pendingStart;
            try {
                pm=s.getSystemService(PowerManager.class);
                if (pm!=null) pm.addThermalStatusListener(this);
            } catch (RuntimeException | LinkageError unavailable) {
                close(); // The session and cooling watchdogs remain in effect.
            }
        }
        void close() {
            session=null;
            waiting=null;
            PowerManager old=pm;
            pm=null;
            try { if (old!=null) old.removeThermalStatusListener(this); }
            catch (RuntimeException | LinkageError ignored) {}
        }
        @Override public void onThermalStatusChanged(int status) {
            Session active=session;
            Auto retry=waiting;
            if (active!=null && active==live && !active.closed && !active.invalid && !active.suspended) {
                // Re-read the current status, since several events can queue
                // before the main thread is able to service them.
                active.thermalChanged();
            } else if (retry!=null && retry==pending && status<PowerManager.THERMAL_STATUS_SEVERE) {
                retry.main.removeCallbacks(retry);
                retry.run();
            }
        }
    }

    private static final class Auto implements Runnable {
        final Handler main=new Handler(Looper.getMainLooper());
        final WeakReference<ActivityScreen> screen;
        final WeakReference<FFPlayer> owner;
        final Uri uri;
        int retries, rebinds;
        QualityMeta scanned;
        ThermalWatch cooling;
        Auto(ActivityScreen s,FFPlayer f) {
            screen=new WeakReference<>(s); owner=new WeakReference<>(f); uri=f.N;
        }
        boolean ready(ActivityScreen s,FFPlayer f) {
            return s!=null && foreground.get()==s && f!=null && live==null &&
                   current(s)==f && uri.equals(f.N) && s.i0.X==5 && !held(f) && f.r &&
                   s.hasWindowFocus() && s.U0!=null && s.U0.isShown() && s.W0!=null &&
                   f.p==s.W0 && s.W0.getSurface().isValid() && !s.isInPictureInPictureMode();
        }
        private void retry(String why) {
            if (++retries<=4 && main.postDelayed(this,Math.min(800,80L<<retries))) return;
            FFPlayer f=owner.get();
            if (f!=null && uri.equals(f.N)) note(f,why);
            cancel(null,null);
        }
        void stopCooling() {
            if (cooling!=null) {cooling.close();cooling=null;}
        }
        private boolean waitForCooling(ActivityScreen s,FFPlayer f) {
            if (!hot(s)) return false;
            if (!ready(s,f) || !mayResume(s,f)) { cancel(s,f); return true; }
            if (cooling==null) cooling=new ThermalWatch(s,null,this);
            // Remain in direct output. Do not read the file or rebind surfaces
            // until conditions improve. The watchdog also catches power saver.
            if (!main.postDelayed(this,5000)) cancel(s,f);
            return true;
        }
        public void run() {
            if (pending!=this) return;
            ActivityScreen s=screen.get(); FFPlayer f=owner.get();
            try {
                if (s==null || f==null || foreground.get()!=s || current(s)!=f || !uri.equals(f.N)
                        || held(f) || !mayResume(s,f) || live!=null) {
                    cancel(null,null);return;
                }
                if ((s.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0) {
                    note(f,"保護された画面");cancel(null,null);return;
                }
                if (QualityMeta.path(uri)==null && !QualityMeta.media(uri)) {
                    note(f,"読み込み元が対象外");cancel(null,null);return;
                }
                if (waitForCooling(s,f)) return;
                stopCooling();
                // The first state notification can precede the first decoded size.
                // Wait for usable dimensions before starting the single background scan.
                if (!ready(s,f) || !f.isPrepared() || !f.hasVideoTrack()) {
                    retry("動画・出力先の準備待ち");return;
                }
                if (!f.isOMXVideoDecoderUsed()) {retry("HW+デコーダー未確認");return;}
                if (f.c()<=0 || f.a()<=0 ||
                    s.U0.getWidth()<=0 || s.U0.getHeight()<=0 ||
                    s.W0.getSurfaceFrame().width()<=0 || s.W0.getSurfaceFrame().height()<=0) {
                    retry("映像サイズ・表示の準備待ち"); return;
                }
                if (scanned!=null) {finish(scanned);return;}
                android.content.Context context=s.getApplicationContext();
                if (!readingAuto.compareAndSet(false,true)) {retry("映像情報の確認待ち");return;}
                try {
                    new Thread(()->{
                        QualityMeta m;
                        try { m=QualityMeta.read(uri,context); }
                        finally {readingAuto.set(false);}
                        main.post(()->finish(m));
                    },"MX video probe").start();
                } catch(RuntimeException | LinkageError e) {
                    readingAuto.set(false);pending=null;note(f,"映像情報の確認に失敗");
                }
            } catch(RuntimeException | LinkageError ignored) {
                if (f!=null && uri.equals(f.N)) note(f,"補正の準備に失敗");
                cancel(null,null);
            }
        }
        void finish(QualityMeta m) {
            if (pending!=this) return;
            pending=null;
            ActivityScreen s=screen.get(); FFPlayer f=owner.get();
            try {
                if (s==null || f==null || foreground.get()!=s || current(s)!=f || !uri.equals(f.N)
                        || held(f) || live!=null || s.i0.X!=5 || !mayResume(s,f)) return;
                if (m==null) {note(f,"映像情報を取得できません");return;}
                if (!m.eligible()) {note(f,m.exclusion());hold(f);return;}
                if (hot(s)) {request(s);return;}
                // A portrait layout may settle between reading the file and
                // binding. Retain only the result for this owner and URI.
                boolean ready=ready(s,f) && f.isPrepared() && f.hasVideoTrack();
                boolean aligned=ready && matches(f,m);
                if (!aligned || !layoutReady(s,f,m)) {
                    scanned=m;pending=this;
                    retry(ready && !aligned ? "回転・映像サイズの不一致":"表示サイズ・出力先の準備待ち");
                    return;
                }
                String why=reject(s,f,m);
                if (why!=null) {note(f,why);return;}
                Session session=new Session(s,f,uri,m);
                session.automatic=true;
                session.origin=this;
                session.begin();
            } catch(RuntimeException | LinkageError ignored) {
                if (f!=null && uri.equals(f.N)) note(f,"補正の準備に失敗");
                if (pending==this) cancel(null,null);
            }
        }
    }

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
        return pm!=null && (pm.isPowerSaveMode() || pm.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE);
    }

    private static boolean matches(FFPlayer f,QualityMeta m) {
        boolean quarter=m.rotation==90 || m.rotation==270;
        // Some decoders already report the presentation dimensions without
        // setting the swap flag. Never accept swapped coded dimensions alone.
        return (!f.y || quarter) && f.c()==m.displayWidth() && f.a()==m.displayHeight();
    }

    private static boolean layoutReady(ActivityScreen s,FFPlayer f,QualityMeta m) {
        if (s.U0==null || !s.U0.isAttachedToWindow() || !s.U0.isShown() || s.W0==null
                || s.W0!=f.p || s.U0.getHolder()!=s.W0 || !s.W0.getSurface().isValid()
                || s.U0.getDisplay()==null || s.isInPictureInPictureMode()) return false;
        Rect r=s.W0.getSurfaceFrame();
        return r.width()>0 && r.height()>0 && s.U0.getWidth()*6L>=m.displayWidth()
                && s.U0.getHeight()*6L>=m.displayHeight();
    }

    private static boolean canShowHlg(android.view.Display d) {
        if (d==null) return false;
        try {
            android.view.Display.Mode mode=d.getMode();
            if (mode!=null) for (int type:mode.getSupportedHdrTypes())
                if (type==android.view.Display.HdrCapabilities.HDR_TYPE_HLG) return true;
        } catch (RuntimeException | LinkageError ignored) {}
        return false;
    }

    static String reject(ActivityScreen s,FFPlayer f,QualityMeta meta) {
        return reject(s,f,meta,true);
    }

    private static String reject(ActivityScreen s,FFPlayer f,QualityMeta meta,boolean checkPower) {
        if (meta==null || !meta.eligible() || current(s)!=f) return UNAVAILABLE;
        try {
            if ((s.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0)
                return "保護された画面";
            if (!f.isPrepared() || !f.hasVideoTrack() || !f.isOMXVideoDecoderUsed()) return "HW+デコーダー未確認";
            if (f.isMXD() || f.isMXV()) return "非対応の動画形式";
            if (!matches(f,meta)) return "回転・映像サイズの不一致";
            int format=f.pixelFormat(), index=f.getVideoStreamIndex();
            // FFmpeg identifiers from MX 1.93.4. 167 is opaque MediaCodec.
            // An unknown layout still requires a verified SPS, EGL and per-frame dataspace.
            if (index<0 || !meta.codec().equalsIgnoreCase(f.getStreamCodec(index,0))) return "コーデックの不一致";
            if (meta.hlg()) {
                if (!meta.hevc()) return "HLGはHEVC Main10のみ";
                if (format!=-1 && format!=64 && format!=161 && format!=167)
                    return "10bit出力未確認（形式"+format+"）";
                if (s.U0==null || !canShowHlg(s.U0.getDisplay())) return "画面のHLG対応を確認できず";
            } else if (format!=-1 && format!=0 && format!=12 && format!=23 && format!=24 && format!=167)
                return "8bit出力未確認（形式"+format+"）";
            PowerManager pm=checkPower?s.getSystemService(PowerManager.class):null;
            if (pm!=null && pm.isPowerSaveMode()) return "省電力モードのため、直接出力を維持します。";
            if (pm!=null && pm.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE)
                return "温度制限（高温）のため、直接出力を維持します。";
            if (!validSpeed(f.frameTime(),f.P)) return "再生速度換算で120fpsを超える場合は直接出力します。";
            if (!layoutReady(s,f,meta)) return "表示サイズ・出力先が対象外";
            return null;
        } catch(RuntimeException | LinkageError ignored) {return UNAVAILABLE;}
    }

    static boolean validSpeed(int ns,double speed) {
        return ns>=0 && Double.isFinite(speed) && speed>0 && (ns==0 || speed*1e9/ns<=120.01);
    }

    // A missing interval is distinct from pause. Never send that sentinel to Surface.
    static double cadence(FFPlayer player) {
        if (!player.r) return 0;
        int ns=player.frameTime();
        return ns>0 ? player.P*1e9/ns : -1;
    }

    public static void show(Object host) {
        if (!supported(host)) return;
        ActivityScreen s=(ActivityScreen)host;
        FFPlayer f=current(s);
        cancel(s,null);
        try {
            Session old=live;
            if (old!=null && old.f==f) {
                s.C0(settings(s,f,old.sizeLabel()+"\n"+old.meta.summary()+"\n\n"+(old.shown?(old.automatic?"自動補正中・シャープネス":"画質補正中・シャープネス"):"画質補正の準備中")
                        +(old.shown?"\n"+(f.r?old.gl.stats():"一時停止中。補間の状態は再生中の表示で確認できます。"):""))
                    .setNegativeButton("直接出力…",(d,w)->confirmDirect(s,f,old))
                    .setPositiveButton("適用して閉じる",null).create());
                return;
            }
            if (old!=null) { toast(s,"別の画面で画質補正を使用中です。");return; }
            Uri uri=f.N;
            AlertDialog dialog=settings(s,f,"映像の色と形式を確認中…")
                .setNegativeButton("閉じる",null)
                .setPositiveButton("今回だけ補正",null).create();
            s.C0(dialog);
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
            if ((QualityMeta.path(uri)==null && !QualityMeta.media(uri)) || !probing.compareAndSet(false,true)) {
                updateInfo(dialog,UNAVAILABLE+"\n\n"+RULE);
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
            } catch (RuntimeException e) { probing.set(false);updateInfo(dialog,UNAVAILABLE); }
        } catch(RuntimeException | LinkageError e) { toast(s,UNAVAILABLE); }
    }

    private static void confirmDirect(ActivityScreen s,FFPlayer f,Session owner) {
        if (current(s)!=f || owner!=active(s,f)) return;
        s.C0(new AlertDialog.Builder(s).setTitle("直接出力に戻しますか？")
            .setMessage("この動画の画質補正、左右比較、フレーム補間を停止します。")
            .setNegativeButton("キャンセル",null)
            .setPositiveButton("直接出力に戻す",(d,w)->{
                if (current(s)!=f || owner!=active(s,f)) return;
                note(f,"手動で直接出力を選択");
                forgetSplit(f);
                hold(f);
                owner.restore(null);
            }).create());
    }

    private static void complete(AlertDialog dialog, ActivityScreen s, FFPlayer f,Uri uri,QualityMeta info) {
        if (dialog==null || !dialog.isShowing() || s==null || f==null) return;
        if (current(s)!=f || !uri.equals(f.N)) { dialog.dismiss(); return; }
        String status=reject(s,f,info);
        String summary=info==null?"映像情報を確認できませんでした。":info.displayWidth()+" × "+info.displayHeight()+"\n"+info.summary();
        String last=detail(f);
        if (status!=null) { updateInfo(dialog,summary+"\n\n"+status+"\n"+RULE);return; }
        if (last!=null) summary+="\n直接出力の理由　"+last;
        updateInfo(dialog,summary+"\n\n現在は直接出力です。\n元の解像度を保って補正します。補間は目標より低い入力fpsで動作し、映像が少し遅れる場合があります。\n\n「今回だけ補正」は自動補正の設定を変更しません。");
        CheckBox compare=dialog.findViewById(COMPARE_ID);
        if (compare!=null && !info.hlg()) {
            compare.setText("左右比較（左は元映像、右は補正後）");
            compare.setEnabled(true);
            compare.setOnCheckedChangeListener((button,on)->{
                if (dialog.isShowing()) dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                    .setText(on?"左右比較を開始":"今回だけ補正");
            });
        }
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
            dialog.dismiss();
            if (live!=null || current(s)!=f || !uri.equals(f.N) || reject(s,f,info)!=null) {toast(s,UNAVAILABLE);return;}
            try {
                cancel(s,null);
                boolean split=compare!=null && !info.hlg() && compare.isChecked();
                rememberSplit(s,f,split);
                if (split) { if (held(f)) hold(null); } else hold(f);
                Session session=new Session(s,f,uri,info);
                if (split) session.origin=new Auto(s,f);
                session.begin();
            }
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
        if (a==null || a.f!=f || (Looper.myLooper()==Looper.getMainLooper() && a==switching)) return;
        a.invalid=true;
        if (Looper.myLooper()==Looper.getMainLooper()) a.rebound();
        else a.main.post(a::rebound);
    }

    public static void closed(FFPlayer f) {
        if (Looper.myLooper()==Looper.getMainLooper()) { forgetSplit(f);cancel(null,f); }
        else new Handler(Looper.getMainLooper()).post(()->forgetSplit(f));
        Session a=live;
        if (a==null || a.f!=f) return;
        a.invalid=true;
        if (Looper.myLooper()==Looper.getMainLooper()) a.dispose();
        else a.main.post(a::dispose);
    }

    public static void stop(ActivityScreen s) {
        if (compareHost.get()==s) forgetSplit(comparePlayer.get());
        pause(s);
        Session a=live;
        if (a!=null && a.s==s) a.restore(null);
    }

    public static void seeking(FFPlayer f) {
        Session a=live;
        if (a!=null && a.f==f && !a.closed && !a.invalid) a.gl.resetHistory();
    }

    public static void state(FFPlayer f) {
        Session a=live;
        if (a!=null && a.f==f && !a.closed) {
            a.main.removeCallbacks(a.changed);
            a.main.post(a.changed);
        }
    }

    static double scaleFactor(int w,int h,int viewWidth,int viewHeight,boolean low) {
        double ceiling=low ? 3.0 : 2.0;
        double bounds=Math.min(3120.0/Math.max(w,h),1440.0/Math.min(w,h));
        double view=Math.min(viewWidth/(double)w,viewHeight/(double)h);
        return Math.max(1.0,Math.min(ceiling,Math.min(bounds,view)));
    }

    static int scaled(int src, int limit, double factor) {
        // The previous cap applies to upscaling only. The parent may be
        // smaller than the corrected image. Android fits it at composition.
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
        final HandlerThread thread=new HandlerThread("MX video GPU");
        final QualityGl gl=new QualityGl();
        final Runnable timeout=()->restore("画質補正を開始できなかったため、直接出力に戻しました。");
        final Runnable health=this::refresh;
        final Runnable changed=this::refresh;
        Surface input, output;
        Handler worker;
        SurfaceControl child;
        volatile boolean invalid,closed;
        boolean routed,shown,automatic,suspended,split;
        Auto origin;
        ThermalWatch watch;
        int outW,outH;
        int requestedMotion,motionLimit;
        float lastHint;
        int sw,sh;
        Session(ActivityScreen s,FFPlayer f,Uri uri,QualityMeta m) {
            this.s=s;this.f=f;this.uri=uri;meta=m;
            split=!m.hlg() && comparing(s,f);
            view=s.U0;holder=s.W0;original=holder.getSurface();parentControl=view.getSurfaceControl();
        }

        String sizeLabel() {
            return meta.displayWidth()+"×"+meta.displayHeight()+" → "+outW+"×"+outH+
                    (meta.rotation==0?"":"（"+meta.rotation+"°）")+(meta.hlg()?"　HLG 10bit":"");
        }

        boolean owns() {
            return !invalid && !closed && live==this && current(s)==f && uri.equals(f.N)
                && s.U0==view && s.W0==holder && f.p==holder && original.isValid()
                && holder.getSurface()==original && view.getSurfaceControl()==parentControl && parentControl!=null && parentControl.isValid();
        }

        // An ordinary l0 belongs to MX. Let it finish first. A delayed
        // retry rechecks player, URI, holder, security and playback state.
        void rebound() {
            if (closed || live!=this) return;
            dispose();
            retryLayout();
        }

        void retryLayout() {
            try {
                if (origin==null || pending!=null || live!=null || foreground.get()!=s
                        || current(s)!=f || !uri.equals(f.N) || s.i0.X!=5 || !f.r
                        || held(f) || !Quality.mayResume(s,f)) return;
                note(f,"出力先の切り替え");
                if (++origin.rebinds>3) return;
                origin.retries=0;
                origin.scanned=null; // verify the stream again after a real rebind
                pending=origin;
                if (!origin.main.postDelayed(origin,160)) cancel(s,f);
            } catch (RuntimeException | LinkageError ignored) { /* MX owns the new output. */ }
        }

        // Preserve both the decoder and the native-size correction buffer.
        // Only change how the child layer fits its still-owned parent.
        void fit(SurfaceControl.Transaction t) {
            Rect frame=holder.getSurfaceFrame();
            int w=frame.width(),h=frame.height();
            if (w<=0 || h<=0) throw new IllegalStateException();
            t.setScale(child,w/(float)outW,h/(float)outH);
            sw=w;sh=h;
        }

        boolean validLayout() {
            try {return owns() && layoutReady(s,f,meta);}
            catch (RuntimeException | LinkageError unavailable) {return false;}
        }

        void configureSr() {
            gl.superResolution(srSetting(s,MULTI_SR),srSetting(s,AI_SR));
            gl.superDetail(strength(s),split);
            if (shown && !f.r) gl.refreshComparison();
        }

        void configureMotion(int requested) {
            requestedMotion=requested;
            motionLimit=motionCap(view.getDisplay(),requested);
            gl.motion(motionLimit);
        }

        void motionChanged() {
            if (closed || invalid || live!=this) return;
            main.removeCallbacks(changed);
            main.post(changed);
        }

        void suspendWatch() {
            suspended=true;
            if (watch!=null) {watch.close();watch=null;}
            main.removeCallbacks(health);
        }

        void resumeWatch() {
            if (closed || invalid || live!=this) return;
            suspended=false;
            if (watch==null) watch=new ThermalWatch(s,this,null);
            thermalChanged();
        }

        void thermalChanged() {
            if (shown) {refresh();return;}
            try {checkTemperature();}
            catch (RuntimeException | LinkageError unavailable) {restore(null);}
        }

        boolean checkTemperature() {
            PowerManager pm=s.getSystemService(PowerManager.class);
            int level=pm==null?0:pm.getCurrentThermalStatus();
            gl.thermal(level);
            if (level<PowerManager.THERMAL_STATUS_SEVERE && (pm==null || !pm.isPowerSaveMode())) return true;
            boolean retry=automatic && foreground.get()==s && current(s)==f && uri.equals(f.N)
                    && !held(f) && Quality.mayResume(s,f) && playing(s,f);
            // Do not mark a temporary OS constraint as a permanent GL failure.
            restore(null);
            if (retry) request(s);
            return false;
        }

        void begin() {
            live=this;
            try {
                watch=new ThermalWatch(s,this,null);
                if (!checkTemperature()) return;
                gl.anime(anime(s));
                configureSr();
                gl.onMotionRateChanged(this::motionChanged);
                configureMotion(motionSetting(s));
                gl.cadence(cadence(f));
                sw=holder.getSurfaceFrame().width();
                sh=holder.getSurfaceFrame().height();
                int w=meta.displayWidth(),h=meta.displayHeight();
                double factor=scaleFactor(w,h,view.getWidth(),view.getHeight(),meta.restoration>0f);
                int x=scaled(w,3120,factor),y=scaled(h,3120,factor);
                outW=x; outH=y;
                SurfaceControl parent=view.getSurfaceControl();
                if (parent==null || !parent.isValid() || !owns()) { dispose();retryLayout();return; }
                child=new SurfaceControl.Builder().setParent(parent).setName(meta.hlg()?"MX HLG detail":"MX SDR detail")
                    .setHidden(true).setFormat(meta.hlg()?PixelFormat.RGBA_1010102:PixelFormat.RGBA_8888)
                    .setOpaque(true).setBufferSize(x,y).build();
                try (SurfaceControl.Transaction t=new SurfaceControl.Transaction()) {
                    t.setLayer(child,1).setScale(child,sw/(float)x,sh/(float)y).apply();
                }
                output=new Surface(child);
                thread.start();
                worker=new Handler(thread.getLooper());
                main.postDelayed(timeout,4500);
                if (!worker.post(this::open)) throw new IllegalStateException();
            } catch (RuntimeException | LinkageError e) {if (automatic || split) {note(f,"GPU出力の準備に失敗");forgetSplit(f);hold(f);}dispose();if (!automatic) toast(s,UNAVAILABLE);}
        }

        void open() {
            if (closed || invalid) return;
            try {
                gl.hlg(meta.hlg());
                gl.restoration(meta.restoration);
                gl.layout(meta.rotation,outW,outH);
                Surface prepared=gl.open(output,meta.width,meta.height,worker,
                        ()->main.post(()->restore(UNAVAILABLE)),()->main.post(this::first));
                main.post(()->attach(prepared));
            } catch (RuntimeException | LinkageError e) {main.post(timeout);}
        }

        boolean interrupted() {
            return automatic && (foreground.get()!=s || s.i0==null || s.i0.X!=5 ||
                !f.r || !s.hasWindowFocus() || !Quality.mayResume(s,f) || held(f));
        }
        void attach(Surface target) {
            if (closed) return;
            if (interrupted()) {dispose();return;}
            thermalChanged();
            if (closed) return;
            if (!validLayout()) {dispose();retryLayout();return;}
            String why=reject(s,f,meta,false);
            if (why!=null) {note(f,why);dispose();if (!automatic) toast(s,why);return;}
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
            thermalChanged();
            if (closed) return;
            if (interrupted()) {restore(null);return;}
            if (!validLayout()) {restore(null);retryLayout();return;}
            String why=reject(s,f,meta,false);
            if (why!=null) {note(f,why);restore(null);return;}
            try {
                if (!child.isValid()) {restore(null);retryLayout();return;}
                try(SurfaceControl.Transaction t=new SurfaceControl.Transaction()) {
                    fit(t);
                    t.setVisibility(child,true).apply();
                }
                shown=true;
                syncHud(s,true);
                main.removeCallbacks(timeout);
                refresh();
                if (!closed && !automatic) toast(s,"画質補正をオンにしました");
            } catch (RuntimeException | LinkageError e) {restore(UNAVAILABLE);}
        }

        void refresh() {
            if (!shown || closed || invalid) return;
            main.removeCallbacks(health);
            try {
                if (!checkTemperature()) return;
                if (!validLayout() || !child.isValid()) {
                    restore(null);retryLayout();return;
                }
                String why=reject(s,f,meta,false);
                if (why!=null) {restore(why);return;}
                Rect frame=holder.getSurfaceFrame();
                if (frame.width()!=sw || frame.height()!=sh) {
                    try (SurfaceControl.Transaction t=new SurfaceControl.Transaction()) {
                        fit(t);
                        t.apply();
                    }
                }
                syncHud(s,true);
                double hz=cadence(f);
                gl.cadence(hz);
                if (requestedMotion!=0) {
                    int limit=motionCap(view.getDisplay(),requestedMotion);
                    if (limit!=motionLimit) {motionLimit=limit;gl.motion(limit);}
                }
                int target=gl.motionRate();
                float voted=hz!=0 && target>0 && target>hz && target<=motionLimit ? target : (float)Math.max(0,hz);
                if (voted!=lastHint) {
                    try {
                        output.setFrameRate(voted,voted>0 ? Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE :
                                Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
                        lastHint=voted;
                    } catch (RuntimeException | LinkageError advisoryOnly) { /* Keep the next retry. */ }
                }
                if (f.r && !suspended) main.postDelayed(health,5000);
            } catch (RuntimeException | LinkageError e) {restore(UNAVAILABLE);}
        }

        void restore(String message) {
            if (closed || this!=live) return;
            if (message!=null && uri.equals(f.N)) {
                if (meta.hlg() && gl.hlgFailure()!=null) message=gl.hlgFailure();
                note(f,UNAVAILABLE.equals(message) ? "GPU処理の中断" :
                        message.startsWith("画質補正を開始") ? "GPUの開始失敗・時間切れ" :
                        message.startsWith("この動画は") ? "出力先の切り替え失敗" : message);
                if (automatic || split) { forgetSplit(f); hold(f); }
            }
            boolean reset=routed && !invalid && s.i0!=null && s.i0.U!=null && s.i0.U.e==f
                && f.p==holder && s.W0==holder && original.isValid();
            live=null;
            // MX itself handles a failed B0 rebind through its existing recovery path.
            try { if (reset) s.i0.B0(holder,view.getDisplay(),0); }
            catch (RuntimeException | LinkageError ignored) {
                try { if (s.i0!=null && s.i0.U!=null && s.i0.U.e==f && !f.l0(holder,view.getDisplay(),0x20)) throw new IllegalStateException(); }
                catch (RuntimeException | LinkageError unavailable) { message="画面を閉じて動画を開き直してください。"; }
            } finally { dispose(); }
            if (message!=null && (!automatic || message.startsWith("画面を閉じて"))) toast(s,message);
        }

        void dispose() {
            if (closed) return;
            closed=true;
            suspendWatch();
            gl.monitor(false);
            if (live==this) live=null;
            main.removeCallbacks(timeout);
            main.removeCallbacks(health);
            main.removeCallbacks(changed);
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
