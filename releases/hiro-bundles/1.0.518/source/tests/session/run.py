#!/usr/bin/env python3
"""Exercise the real Quality.Session state machine with deterministic Android and GL stand-ins.
Usage: python3 run.py path/to/Quality.java
Requires a JDK with javac --release 8. No Android installation or network needed.
"""
import subprocess
import sys
import tempfile
from pathlib import Path

stubs = {
"android.content.Context":"""public class Context {public int setting;public Integer boost;
    public Context putInt(String k,int n){if(k.equals("sr_strength"))boost=n;else setting=n;return this;}
    public int getInt(String k,int d){return k.equals("sr_strength") ? (boost==null?d:boost) : setting;}
    public float density=3.5f;
    public Context getResources(){return this;}
    public Context getDisplayMetrics(){return this;}
    public boolean status=true,enabled=true,anime;
    private final java.util.Map<String,Boolean> options=new java.util.HashMap<>();
    public Context getApplicationContext(){return this;}
    public Context getSharedPreferences(String k,int m){return this;}
    public boolean getBoolean(String k,boolean b){
        return k.equals("playback_status")?status:k.equals("anime")?anime:k.equals("automatic")?enabled:options.getOrDefault(k,b);
    }
    public Context edit(){return this;}
    public Context putBoolean(String k,boolean v){
        if(k.equals("playback_status"))status=v;
        else if(k.equals("anime"))anime=v;
        else if(k.equals("automatic"))enabled=v;
        else options.put(k,v);
        return this;
    }
    public void apply(){}}""",
"android.view.View":"public class View {public static int generateViewId(){return 1;}}",
"android.widget.LinearLayout":"""
public class LinearLayout {
    public LinearLayout(Object context){}
    public static int VERTICAL=1,HORIZONTAL=0;
    public void setOrientation(int v){}
    public void setPadding(int a,int b,int c,int d){}
    public Object last;
    public void addView(Object v,Object... params){last=v;}
}""",
"android.widget.RadioGroup":"""
public class RadioGroup extends LinearLayout {
    public static class LayoutParams {public LayoutParams(int w,int h,float weight){}}
    public RadioGroup(Object context){super(context);}
    public void check(int id){}
    public void setOnCheckedChangeListener(java.util.function.BiConsumer<Object,Integer> action){}
}""",
"android.widget.TextView":"public class TextView {public TextView(Object c){} public void setText(String t){} public void setId(int id){} public void setPadding(int a,int b,int c,int d){}}",
"android.widget.ScrollView":"public class ScrollView {public ScrollView(Object c){} public void addView(Object v){}}",
"android.widget.Button":"""
public class Button extends TextView {
    private java.util.function.Consumer<Object> listener;
    public Button(Object context){super(context);}
    public void setOnClickListener(java.util.function.Consumer<Object> handler){listener=handler;}
    public void click(){listener.accept(this);}
}""",
"android.widget.RadioButton":"""
public class RadioButton extends Button {
    public RadioButton(Object context){super(context);}
    public void setId(int id){}
    public int getId(){return 1;}
}""",
"android.widget.CheckBox": """
public class CheckBox extends TextView {
    private java.util.function.BiConsumer<Object,Boolean> listener;
    public boolean checked,enabled=true;
    public void setEnabled(boolean enabled){this.enabled=enabled;}
    public CheckBox(Object context){super(context);}
    public boolean isChecked(){return checked;}
    public void setText(String text){}
    public void setChecked(boolean v){if(checked==v)return;checked=v;if(listener!=null)listener.accept(this,v);}
    public void setOnCheckedChangeListener(java.util.function.BiConsumer<Object,Boolean> handler){listener=handler;}
}""",
"android.app.AlertDialog": """
public class AlertDialog {
    public static class Builder {
        public Builder(Object s){}
        public Builder setView(Object box){return this;}
        public Builder setTitle(String s){return this;}
        public Builder setMessage(String s){return this;}
        public Builder setNeutralButton(String s,android.content.DialogInterface.OnClickListener c){return this;}
        public Builder setPositiveButton(String s,android.content.DialogInterface.OnClickListener c){return this;}
        public Builder setNegativeButton(String s,android.content.DialogInterface.OnClickListener c){return this;}
        public AlertDialog create(){return new AlertDialog();}
    }
    public boolean isShowing(){return true;}
    public <T extends android.widget.TextView> T findViewById(int i){return null;}
    public void setText(String value){}
    public void setMessage(String s){}
    public void dismiss(){}
    public AlertDialog getButton(int i){return this;}
    public void setEnabled(boolean b){}
    public void setOnClickListener(java.util.function.Consumer<Object> c){}
}""",
"android.content.DialogInterface": """
public interface DialogInterface {
    int BUTTON_POSITIVE=-1;
    interface OnClickListener { void onClick(DialogInterface dialog, int which); }
}""",
"android.graphics.PixelFormat":"public class PixelFormat {public static final int RGBA_8888=1,RGBA_1010102=43;}",
"android.graphics.Rect":"""
public class Rect {
    public int w=1280,h=720;
    public int width(){return w;}
    public int height(){return h;}
}""",
"android.net.Uri":"public class Uri {}",
"android.os.Build":"""
public class Build {
    public static String MODEL="SM-S948Q";
    public static class VERSION {public static int SDK_INT=37;}
}""",
"android.os.Looper":"""
import java.util.*;
public class Looper {
    public static final Looper MAIN=new Looper();
    static Looper current=MAIN;
    public static Looper myLooper(){return current;}
    public static Looper getMainLooper(){return MAIN;}
    public boolean quit;
    final LinkedList<Runnable> tasks=new LinkedList<>();
    final List<Runnable> delayed=new ArrayList<>();
    public void drain(){
        Looper old=current;
        current=this;
        int guard=50;
        try {
            while(!tasks.isEmpty()){
                if (--guard<0) throw new AssertionError("runaway tasks");
                tasks.removeFirst().run();
            }
        } finally {current=old;}
    }
    public void fire(){
        if(delayed.size()!=1) throw new AssertionError("expected one scheduled callback, got "+delayed.size());
        tasks.add(delayed.remove(0));
        drain();
    }
    public int waiting(){return tasks.size()+delayed.size();}
}""",
"android.os.Handler":"""
public class Handler {
    final Looper q;
    public Handler(Looper q){this.q=q;}
    public static volatile java.util.concurrent.CountDownLatch posted;
    public boolean post(Runnable task){if(q.quit)return false;q.tasks.add(task);
        java.util.concurrent.CountDownLatch latch=posted; if(latch!=null)latch.countDown();return true;}
    public static long lastDelay;
    public boolean postDelayed(Runnable task,long delay){lastDelay=delay;q.delayed.add(task);return true;}
    public void removeCallbacks(Runnable task){
        q.tasks.removeIf(t->t==task);
        q.delayed.removeIf(t->t==task);
    }
    public Looper getLooper(){return q;}
}""",
"android.os.HandlerThread":"""
public class HandlerThread {
    final Looper looper=new Looper();
    public HandlerThread(String name){}
    public void start(){}
    public Looper getLooper(){return looper;}
    public boolean quitSafely(){looper.quit=true;return true;}
}""",
"android.os.PowerManager":"""
public class PowerManager {
    public static final int THERMAL_STATUS_MODERATE=2, THERMAL_STATUS_SEVERE=3;
    public interface OnThermalStatusChangedListener {void onThermalStatusChanged(int status);}
    public OnThermalStatusChangedListener listener;
    public int added,removed;
    public boolean unavailable,failRemoval;
    public void addThermalStatusListener(OnThermalStatusChangedListener next) {
        if(Looper.myLooper()!=Looper.MAIN||listener!=null)throw new AssertionError("invalid listener registration");
        if(unavailable)throw new IllegalStateException();
        listener=next;added++;
    }
    public void removeThermalStatusListener(OnThermalStatusChangedListener old) {
        if(Looper.myLooper()!=Looper.MAIN || listener!=old)throw new IllegalArgumentException();
        if(failRemoval)throw new IllegalStateException();
        listener=null;removed++;
    }
    public void send(int value) {
        thermal=value;
        OnThermalStatusChangedListener callback=listener;
        if(callback!=null)new Handler(Looper.MAIN).post(()->callback.onThermalStatusChanged(value));
    }
    public boolean saving;
    public int thermal;
    public boolean isPowerSaveMode(){return saving;}
    public int getCurrentThermalStatus(){return thermal;}
}""",
"android.view.Surface":"""
public class Surface {
    public static final int FRAME_RATE_COMPATIBILITY_FIXED_SOURCE=1, FRAME_RATE_COMPATIBILITY_DEFAULT=0;
    public boolean valid=true;
    public int releases,hints; public boolean failVote;
    public float fps;
    public Surface(){}
    public Surface(SurfaceControl control){}
    public boolean isValid(){return valid;}
    public void release(){valid=false;releases++;}
    public void setFrameRate(float f,int compatibility){
        if(!valid) throw new AssertionError("vote on released output");
        if(failVote) throw new IllegalStateException();
        fps=f;hints++;
    }
}""",
"android.view.SurfaceControl":"""
public class SurfaceControl {
    public int shows,releases,format; public float sx,sy;
    public boolean visible,valid=true;
    public int width,height;
    public SurfaceControl parent;
    public boolean isValid(){return valid;}
    public void release(){releases++;valid=false;}
    public static class Builder {
        SurfaceControl c=new SurfaceControl();
        public Builder setParent(SurfaceControl p){c.parent=p;return this;}
        public Builder setName(String s){return this;}
        public Builder setHidden(boolean hidden){c.visible=!hidden;return this;}
        public Builder setFormat(int fmt){c.format=fmt;return this;}
        public Builder setOpaque(boolean opaque){return this;}
        public Builder setBufferSize(int w,int h){c.width=w;c.height=h;return this;}
        public SurfaceControl build(){return c;}
    }
    public static class Transaction implements AutoCloseable {
        public void close(){}
        public void apply(){}
        public Transaction setLayer(SurfaceControl c,int layer){return this;}
        public Transaction setScale(SurfaceControl c,float x,float y){c.sx=x;c.sy=y;return this;}
        public Transaction setVisibility(SurfaceControl c, boolean b){
            if(!c.valid)throw new AssertionError("invalid child");
            if(b)c.shows++;c.visible=b;return this;
        }
        public Transaction reparent(SurfaceControl c,SurfaceControl parent){c.parent=parent;return this;}
    }
}""",
"android.view.Display":"""
public class Display {
    public static class HdrCapabilities {public static final int HDR_TYPE_HLG=3;}
    public static class Mode {
        public int[] hdr={};
        public int[] getSupportedHdrTypes(){return hdr;}
        public int w=3120,h=1440;
        public float rate;
        public float[] alt={};
        public Mode(float hz){rate=hz;}
        public float getRefreshRate(){return rate;}
        public float[] getAlternativeRefreshRates(){return alt;}
        public int getPhysicalWidth(){return w;}
        public int getPhysicalHeight(){return h;}
    }
    public Mode mode=new Mode(60);
    public float[] rates={60,120};
    public Mode[] modes={mode};
    public Mode getMode(){return mode;}
    public Mode[] getSupportedModes(){return modes;}
    public float getRefreshRate(){return mode.rate;}
    public float[] getSupportedRefreshRates(){return rates;}
}""",
"android.view.SurfaceHolder":"""
public class SurfaceHolder {
    public final android.graphics.Rect frame=new android.graphics.Rect();
    public Surface surface=new Surface();
    public Surface getSurface(){return surface;}
    public android.graphics.Rect getSurfaceFrame(){return frame;}
}""",
"android.view.SurfaceView":"""
public class SurfaceView {
    public SurfaceControl parent=new SurfaceControl();
    public SurfaceHolder holder=new SurfaceHolder();
    public Display display=new Display();
    public boolean isAttachedToWindow(){return true;}
    public boolean isShown(){return true;}
    public SurfaceControl getSurfaceControl(){return parent;}
    public SurfaceHolder getHolder(){return holder;}
    public int shownWidth=2560; public int getWidth(){return shownWidth;}
    public int shownHeight=1440; public int getHeight(){return shownHeight;}
    public Display getDisplay(){return display;}
}""",
"android.view.WindowManager":"""
public class WindowManager {
    public static class LayoutParams {public static final int FLAG_SECURE=8192; public int flags;}
    public final LayoutParams attrs=new LayoutParams();
    public LayoutParams getAttributes(){return attrs;}
}""",
"android.widget.Toast":"""
public class Toast {
    public static final int LENGTH_SHORT=0;
    public static Toast makeText(Object a,String s,int i){return new Toast();}
    public void show(){}
}""",
"com.mxtech.media.FFPlayer":"""
import android.view.*;
import app.hiro.mxplay.Quality;
public class FFPlayer {
    public SurfaceHolder p;
    public Surface connected;
    public android.net.Uri N=new android.net.Uri();
    public double P=1;
    public boolean y,r=true,accept=true;
    public int bindings;
    public boolean l0(SurfaceHolder h, Display d, int flags) {
        // Mirror the patched FFPlayer.l0 entry, native argument selection and m0 notification.
        Quality.binding(this);
        Surface chosen=h==null?null:Quality.select(this,h.getSurface());
        bindings++;
        if(accept) connected=chosen;
        p=h;
        Quality.state(this);
        return accept;
    }
    public boolean isPrepared(){return true;}
    public boolean hasVideoTrack(){return true;}
    public boolean isOMXVideoDecoderUsed(){return true;}
    public boolean isMXD(){return false;}
    public boolean isMXV(){return false;}
    public int width=1280,height=720; public int a(){return height;}
    public int c(){return width;}
    public int format=0; public int pixelFormat(){return format;}
    public int getVideoStreamIndex(){return 0;}
    public String codec="h264"; public String getStreamCodec(int index,int flags){return codec;}
    public int interval=33333333; public int frameTime(){return interval;}
}""",
"com.mxtech.videoplayer.ActivityScreen":"""
import android.view.*;
import android.os.PowerManager;
public class ActivityScreen extends android.content.Context {
    public SurfaceView U0=new SurfaceView();
    public SurfaceHolder W0=U0.holder;
    public l i0=new l();
    public WindowManager window=new WindowManager();
    public PowerManager pm=new PowerManager();
    public boolean pip,focus=true;
    public boolean hasWindowFocus(){return focus;}
    public boolean isInPictureInPictureMode(){return pip;}
    public boolean isFinishing(){return false;}
    public boolean isDestroyed(){return false;}
    public WindowManager getWindow(){return window;}
    public <T> T getSystemService(Class<T> type){return type.cast(pm);}
    public void C0(android.app.AlertDialog d){}
}""",
"com.mxtech.videoplayer.l":"""
import android.view.*;
public class l {
    public static class Joint {public Object e;}
    public Joint U=new Joint();
    public int R=4,X=3,resets;
    public boolean fail;
    public void B0(SurfaceHolder h,Display d,int flags){
        resets++;
        if(fail)throw new IllegalStateException();
        ((com.mxtech.media.FFPlayer)U.e).l0(h,d,flags|32);
    }
}""",
"app.hiro.mxplay.QualityHud":"""
import com.mxtech.videoplayer.ActivityScreen;
public final class QualityHud {
    public static ActivityScreen screen; public static java.util.concurrent.Callable<String> source;
    public static void update(ActivityScreen s,boolean enabled,java.util.concurrent.Callable<String> reader){
        if(enabled){screen=s;source=reader;}else if(screen==s){screen=null;source=null;}
    }
}""",
"app.hiro.mxplay.QualityMeta":"""
public class QualityMeta {
    public int width=1280,height=720;
    public int rotation;
    public int displayWidth(){return rotation%180==0?width:height;}
    public int displayHeight(){return rotation%180==0?height:width;}
    public String reason;
    public boolean eligible(){return reason==null;}
    String exclusion(){return reason;}
    public boolean hlg;
    public float restoration;
    public boolean hlg(){return hlg;}
    public boolean hevc(){return hevc;} public boolean hevc; public String video="h264"; public String codec(){return hevc?"hevc":video;}
    public String summary(){return "";}
    public static String path(android.net.Uri u){return "/local";}
    public static QualityMeta read(android.net.Uri u){return null;}
    public static boolean media(android.net.Uri u){return false;}
    public static int reads; public static QualityMeta next; public static QualityMeta read(android.net.Uri u,android.content.Context c){reads++;return next;}
}""",
"app.hiro.mxplay.QualityExport":"""
public class QualityExport {
    public static int starts;
    public static void start(android.content.Context activity,android.net.Uri uri) { starts++; }
}""",
"app.hiro.mxplay.QualityGl":"""
import android.view.Surface;
import android.os.Handler;
public class QualityGl {
    public boolean failOpen, anime, watch,hlg;
    public boolean multi,ai,split,eligible=true;
    public int level=-1;
    public void superDetail(int boost,boolean compare){level=boost;split=compare;}
    public boolean detailEligible(){return eligible;}
    public int refreshes; public void refreshComparison(){refreshes++;}
    public int priorityRate(int rate){return rate;}
    public int srChanges;
    public void superResolution(boolean m,boolean a){multi=m;ai=a;srChanges++;}
    public String error;
    public void hlg(boolean value){hlg=value;}
    public String hlgFailure(){return error;}
    public float amount;
    public void restoration(float v){amount=v;}
    public int rotation, outW, outH, encodedW, encodedH;
    public void layout(int turn,int w,int h){rotation=turn;outW=w;outH=h;}
    public void monitor(boolean enabled){watch=enabled;}
    public String hud(int requested){if(!watch)throw new AssertionError("no monitoring"); return "シャープネス　有効\\n補間　動作中 "+requested+"fps目標";}
    public int resets, heat;
    public double fps;
    public int requested,effective;
    public Runnable notify;
    public void motion(int target){requested=target;}
    public int motionRate(){return effective;}
    public void onMotionRateChanged(Runnable r){notify=r;}
    public void report(int n){effective=n;notify.run();}
    public void resetHistory(){resets++;}
    public void thermal(int level){heat=level;}
    static String thermalLabel(int level){
        return "温度制限　"+(level>=3?"高温":level==2?"中程度":level==1?"軽度":"なし");
    }
    public void cadence(double hz){fps=hz;}
    public void anime(boolean on){anime=on;}
    public String stats(){return "GPU出力 30 fps";}
    public int tier(){return heat;}
    public int closes;
    public Surface input,output;
    public Runnable failed,first;
    public Surface open(Surface out,int w,int h,Handler handler,Runnable failure,Runnable ready){
        if(srChanges==0)throw new AssertionError("super-resolution options missing at open");
        if(handler.getLooper()!=android.os.Looper.myLooper())throw new AssertionError("wrong GL thread");
        if(failOpen)throw new IllegalStateException();
        encodedW=w;encodedH=h;first=ready;failed=failure;output=out;input=new Surface();
        return input;
    }
    public void close(){
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("GL closed on UI thread");
        if(input!=null)input.release();
        closes++;
    }
}""",
}
if len(sys.argv)!=2:
    sys.exit(__doc__)
with tempfile.TemporaryDirectory() as temp:
    base=Path(temp)
    files=[Path(sys.argv[1]), Path(__file__).with_name("SessionTest.java")]
    for classname, content in stubs.items():
        package, simple = classname.rsplit('.',1)
        folder = base.joinpath(*package.split('.'))
        folder.mkdir(parents=True,exist_ok=True)
        f = folder/(simple+'.java')
        f.write_text('package '+package+';\n'+content,encoding='utf-8')
        files.append(f)
    subprocess.run(['javac','--release','8','-proc:none','-encoding','UTF-8','-d',str(base),*map(str,files)],check=True)
    subprocess.run(['java','-ea','-cp',str(base),'app.hiro.mxplay.SessionTest'],check=True)
