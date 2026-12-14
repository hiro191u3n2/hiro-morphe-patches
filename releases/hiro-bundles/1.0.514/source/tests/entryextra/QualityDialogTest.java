package app.hiro.mxplay;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Looper;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ScrollView;
import android.widget.TextView;
import com.mxtech.media.FFPlayer;
import com.mxtech.media.b;
import com.mxtech.videoplayer.ActivityScreen;
import com.mxtech.videoplayer.l;
import java.lang.reflect.Method;
import java.util.ArrayList;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowSurfaceView;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Android dialogs and buttons, simulated MX registration and player. No video or GPU emulation. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk={36,37})
@LooperMode(LooperMode.Mode.PAUSED)
public class QualityDialogTest {
    private static final int YES=DialogInterface.BUTTON_POSITIVE;
    private static final int NO=DialogInterface.BUTTON_NEGATIVE;
    private ActivityController<Host> controller;
    private Host s;
    private Video f;
    private Surface surface;

    public static class Host extends ActivityScreen {
        final ArrayList<Dialog> dialogs=new ArrayList<>();
        int resumes;
        @Override public Dialog C0(Dialog d) {
            dialogs.add(d);
            d.setOnDismissListener(removed->{
                dialogs.remove(removed);
                if (dialogs.isEmpty()) resumes++;
            });
            return super.C0(d);
        }
    }
    public static class Video extends FFPlayer {
        public boolean hw=true, prepared=true, video=true;
        int format=0;
        public boolean hasVideoTrack() { return video; }
        public boolean isPrepared() { return prepared; }
        public boolean isOMXVideoDecoderUsed() { return hw; }
        public boolean isMXD() { return false; }
        public boolean isMXV() { return false; }
        public int pixelFormat() { return format; }
        public int getVideoStreamIndex() { return 0; }
        public String getStreamCodec(int i,int j) { return "h264"; }
        public int frameTime() { return 41_708_333; }
        public int c() { return y ? 720 : 1280; }
        public int a() { return y ? 1280 : 720; }
    }
    private void drain() { shadowOf(Looper.getMainLooper()).idle(); }
    @Before public void setup() {
        ShadowBuild.setModel("SM-S948Q");
        controller=Robolectric.buildActivity(Host.class).setup();
        s=controller.get();
        s.i0=new l(); s.i0.R=4; s.i0.X=4; s.i0.U=new b();
        f=new Video(); f.P=1; f.r=false; f.N=Uri.parse("https://example.invalid/sample.mp4");
        s.i0.U.e=f;
    }
    @After public void teardown() {
        for(Dialog d:new ArrayList<>(s.dialogs)) d.dismiss();
        drain();
        if (!s.isDestroyed()) controller.pause().stop().destroy();
        if (surface!=null) surface.release();
    }
    private AlertDialog open() {
        int old=s.dialogs.size();
        Quality.show(s);
        assertEquals(old+1,s.dialogs.size());
        AlertDialog d=(AlertDialog)s.dialogs.get(old);
        assertTrue(d.isShowing());
        assertFalse(d.getButton(YES).isEnabled());
        return d;
    }
    private String message(AlertDialog d) {
        return ((TextView)d.findViewById(Quality.INFO_ID)).getText().toString();
    }
    @Test public void entryChecksHostPlayerModelAndState() {
        assertFalse(Quality.supported(null));
        assertFalse(Quality.supported(new Object()));
        assertTrue(Quality.supported(s));
        for (byte decoder:new byte[]{0,1,2}) {
            s.i0.R=decoder; assertFalse(Quality.supported(s)); Quality.show(s);
        }
        s.i0.R=4; s.i0.X=2; assertFalse(Quality.supported(s)); Quality.show(s);
        s.i0.X=3; assertTrue(Quality.supported(s));
        s.i0.U.e=null; assertFalse(Quality.supported(s)); Quality.show(s);
        s.i0.U.e=f;
        ShadowBuild.setModel("SM-S938Q"); assertFalse(Quality.supported(s)); Quality.show(s);
        ShadowBuild.setModel("SM-S948Q"); s.finish(); assertFalse(Quality.supported(s)); Quality.show(s);
        assertTrue(s.dialogs.isEmpty());
    }
    @Test public void noDialogAfterDestroy() {
        controller.pause().stop().destroy();
        assertTrue(s.isDestroyed()); assertFalse(Quality.supported(s)); Quality.show(s);
        assertTrue(s.dialogs.isEmpty());
    }
    @Test public void unsupportedAndRemoteSourcesKeepDirectOutput() {
        for (Uri uri:new Uri[]{null,f.N,Uri.parse("content://example.invalid/external/video/media/1")}) {
            f.N=uri;
            AlertDialog d=open();
            assertTrue(message(d),message(d).contains("直接出力"));
            assertTrue(d.getButton(NO).performClick());
            drain();
            assertFalse(d.isShowing()); assertTrue(s.dialogs.isEmpty());
        }
    }
    @Test public void chooserToSettingsDoesNotResumeBetweenDialogs() {
        AlertDialog decoder=new AlertDialog.Builder(s).setTitle("HW+")
            .setNeutralButton("画質設定",(d,w)->Quality.show(s)).create();
        s.C0(decoder);
        assertTrue(decoder.getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
        drain();
        assertFalse(decoder.isShowing());
        assertEquals(0,s.resumes); assertEquals(1,s.dialogs.size());
        AlertDialog settings=(AlertDialog)s.dialogs.get(0);
        assertTrue(settings.isShowing()); assertFalse(settings.getButton(YES).isEnabled());
        settings.cancel(); drain();
        assertEquals(1,s.resumes); assertTrue(s.dialogs.isEmpty());
    }
    private void complete(AlertDialog d,Uri uri,QualityMeta meta) throws Exception {
        Method m=Quality.class.getDeclaredMethod("complete",AlertDialog.class,ActivityScreen.class,FFPlayer.class,Uri.class,QualityMeta.class);
        m.setAccessible(true); m.invoke(null,d,s,f,uri,meta);
    }
    @Test public void staleCallbacksCannotEnableCorrection() throws Exception {
        AlertDialog d=open();
        Uri first=f.N; f.N=Uri.parse("file:///different.mp4");
        complete(d,first,null); drain();
        assertFalse(d.isShowing()); assertTrue(s.dialogs.isEmpty());
        f.N=first; d=open();
        s.i0.U.e=new Video();
        complete(d,first,null); drain();
        assertFalse(d.isShowing()); assertTrue(s.dialogs.isEmpty());
        s.i0.U.e=f; d=open();
        complete(d,first,null);
        assertFalse(d.getButton(YES).isEnabled());
    }
    private void output() {
        surface=new Surface(){ @Override public boolean isValid(){return true;} };
        s.W0=new ShadowSurfaceView.FakeSurfaceHolder() {
            @Override public Surface getSurface() { return surface; }
            @Override public Rect getSurfaceFrame() { return new Rect(0,0,1600,900); }
        };
        s.U0=new SurfaceView(s) { @Override public SurfaceHolder getHolder(){return s.W0;} };
        f.p=s.W0;
        s.setContentView(s.U0); drain();
        s.U0.layout(0,0,1600,900);
    }
    @Test public void untaggedAvc720pEnablesCorrectionInDialog() throws Exception {
        output();
        android.media.MediaFormat video=QualityMetaTest.avc(1280,720,
                "6764001facd9405005bb011000003e90000ea600f1831960"+
                "0000000168ebe3cb22c0");
        video.setInteger("android._is-hdr",0);
        QualityMeta q=QualityMetaTest.inspect(video);
        assertTrue(q.summary(),q.eligible());assertFalse(q.hlg());
        AlertDialog d=open();f.N=Uri.parse("file:///test-avc-720p.mp4");
        assertNull(Quality.reject(s,f,q));
        complete(d,f.N,q);
        assertTrue(message(d),message(d).contains("色規格未指定"));
        assertTrue(message(d),message(d).contains("補正対象（AVC 8bit）"));
        assertTrue(d.getButton(YES).isEnabled());
        video.setInteger("color-transfer",6);
        assertNotNull(Quality.reject(s,f,QualityMetaTest.inspect(video)));
    }

    @Test public void directVideoCanChooseComparisonAfterProbe() throws Exception {
        output();
        QualityMeta q=QualityMetaTest.inspect(QualityMetaTest.bt709(QualityMetaTest.HIGH));
        AlertDialog d=open();
        CheckBox box=d.findViewById(Quality.COMPARE_ID);
        assertFalse(box.isEnabled());
        f.N=Uri.parse("file:///test-split.mp4");
        complete(d,f.N,q);
        assertTrue(box.isEnabled());
        box.performClick();drain();
        assertEquals("左右比較を開始",d.getButton(YES).getText().toString());
        box.performClick();drain();
        assertEquals("今回だけ補正",d.getButton(YES).getText().toString());
        box.performClick();drain();
        s.i0.R=1;
        d.getButton(YES).performClick();drain();
        assertFalse(Quality.held(f));assertSame(surface,Quality.select(f,surface));
    }
    private java.lang.reflect.Field activeDialogSession() throws Exception {
        output();
        f.N=Uri.parse("file:///test-active.mp4");
        QualityMeta q=QualityMetaTest.inspect(QualityMetaTest.bt709(QualityMetaTest.HIGH));
        Class<?> session=Class.forName("app.hiro.mxplay.Quality$Session");
        java.lang.reflect.Constructor<?> ctor=session.getDeclaredConstructor(
            ActivityScreen.class,FFPlayer.class,Uri.class,QualityMeta.class);
        ctor.setAccessible(true);
        Object owner=ctor.newInstance(s,f,f.N,q);
        java.lang.reflect.Field live=Quality.class.getDeclaredField("live"), renderer=session.getDeclaredField("gl");
        java.lang.reflect.Field eligible=QualityGl.class.getDeclaredField("supportsDetail");
        live.setAccessible(true); renderer.setAccessible(true);eligible.setAccessible(true);
        eligible.setBoolean(renderer.get(owner),true);
        java.lang.reflect.Field boost=QualityGl.class.getDeclaredField("supportsBoost");
        boost.setAccessible(true);
        boost.setBoolean(renderer.get(owner),true);
        live.set(null,owner);
        return live;
    }
    @Test public void closingActiveComparisonKeepsCorrectionAndDirectRequiresConfirmation() throws Exception {
        java.lang.reflect.Field live=activeDialogSession();
        Object owner=live.get(null);
        try {
            Quality.show(s);drain();
            AlertDialog d=(AlertDialog)s.dialogs.get(0);
            assertEquals("適用して閉じる",d.getButton(YES).getText().toString());
            CheckBox split=d.findViewById(Quality.COMPARE_ID);
            assertTrue(split.isEnabled());
            split.performClick();drain();
            assertTrue(split.isChecked());
            d.getButton(YES).performClick();drain();
            assertFalse(Quality.held(f));assertSame(owner,live.get(null));
            Quality.show(s);drain();
            d=(AlertDialog)s.dialogs.get(0);
            assertTrue(((CheckBox)d.findViewById(Quality.COMPARE_ID)).isChecked());
            d.getButton(NO).performClick();drain();
            AlertDialog confirm=(AlertDialog)s.dialogs.get(0);
            assertEquals("直接出力に戻す",confirm.getButton(YES).getText().toString());
            confirm.getButton(NO).performClick();drain();
            assertFalse(Quality.held(f));assertSame(owner,live.get(null));
            Quality.show(s);drain();
            ((AlertDialog)s.dialogs.get(0)).getButton(NO).performClick();drain();
            ((AlertDialog)s.dialogs.get(0)).getButton(YES).performClick();drain();
            assertTrue(Quality.held(f));assertNull(live.get(null));
        } finally { live.set(null,null); Quality.closed(f); }
    }
    @Test public void onlyEligibleMetadataEnablesTryAndClickRechecksPlayer() throws Exception {
        output();
        QualityMeta q=QualityMetaTest.inspect(QualityMetaTest.bt709(QualityMetaTest.HIGH));
        assertTrue(q.eligible());
        AlertDialog d=open();
        f.N=Uri.parse("file:///test-source.mp4");
        assertNull(Quality.reject(s,f,q));
        complete(d,f.N,q);
        assertTrue(message(d),message(d).contains("BT.709"));
        assertTrue(d.getButton(YES).isEnabled());
        s.i0.R=1;
        assertTrue(d.getButton(YES).performClick());
        drain(); assertTrue(s.dialogs.isEmpty());
        assertSame(surface,Quality.select(f,surface));
    }
    @Test public void disabledForUnsafeRendererConditions() {
        output();
        QualityMeta q=QualityMetaTest.inspect(QualityMetaTest.bt709(QualityMetaTest.HIGH));
        assertNull(Quality.reject(s,f,q));
        f.hw=false; assertNotNull(Quality.reject(s,f,q)); f.hw=true;
        f.video=false; assertNotNull(Quality.reject(s,f,q)); f.video=true;
        f.format=100; assertNotNull(Quality.reject(s,f,q)); f.format=0;
        f.y=true; assertNotNull(Quality.reject(s,f,q)); f.y=false;
        f.P=3; assertNull(Quality.reject(s,f,q));
        f.P=6; assertNotNull(Quality.reject(s,f,q)); f.P=1;
        s.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        assertNotNull(Quality.reject(s,f,q));
        s.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        s.U0.layout(0,0,640,360); assertNull(Quality.reject(s,f,q)); // 2x downsampling
        s.U0.layout(0,0,320,180); assertNull(Quality.reject(s,f,q)); // native rendering, final composition scales to view
        s.U0.layout(0,0,200,110); assertNotNull(Quality.reject(s,f,q));
    }
    private static TextView findText(View view,String prefix) {
        if (view instanceof TextView && ((TextView)view).getText().toString().startsWith(prefix)) return (TextView)view;
        if (view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for (int i=0;i<group.getChildCount();i++) {
                TextView result=findText(group.getChildAt(i),prefix);
                if (result!=null) return result;
            }
        }
        return null;
    }
    private CheckBox checkbox(View view) { return (CheckBox)findText(view,"アニメ向け補正"); }
    @Test public void animeIndependentFromAutomaticAndDefaultOff() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().commit();
        assertFalse(Quality.anime(s));
        AlertDialog d=open();
        android.widget.CheckBox b=checkbox(d.getWindow().getDecorView());
        assertNotNull(b);
        assertTrue(b.getText().toString().contains("等倍・拡大時"));
        assertFalse(b.isChecked());
        b.performClick();drain();
        assertTrue(d.isShowing());
        assertTrue(Quality.anime(s));
        assertTrue(Quality.automatic(s));
        d.dismiss(); drain();
        d=open();
        b=checkbox(d.getWindow().getDecorView());
        assertTrue(b.isChecked());
        b.performClick();drain();
        assertFalse(Quality.anime(s));
    }
    @Test public void automaticPreferencePersistsAndIsReversible() {
        int mode=DialogInterface.BUTTON_NEUTRAL;
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().commit();
        assertTrue(Quality.automatic(s));
        AlertDialog d=open();
        assertEquals("自動補正をオフ",d.getButton(mode).getText().toString());
        assertTrue(d.getButton(mode).performClick()); drain();
        assertFalse(Quality.automatic(s));
        assertTrue(Quality.held(f));
        d=open();
        assertEquals("自動補正をオン",d.getButton(mode).getText().toString());
        assertTrue(d.getButton(mode).performClick()); drain();
        assertTrue(Quality.automatic(s));
        assertFalse(Quality.held(f));
    }
    private android.widget.RadioGroup rates(View view) {
        return (android.widget.RadioGroup)findText(view,"120 fps").getParent();
    }
    private android.widget.RadioGroup strength(AlertDialog d) {
        return (android.widget.RadioGroup)findText(d.getWindow().getDecorView(),"標準").getParent();
    }
    @Test public void motionDefaultsOffAndPersistsWithoutTogglingOtherControls() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().commit();
        for(int n:new int[]{2,1,0}) {
            AlertDialog d=open();
            android.widget.RadioGroup r=rates(d.getWindow().getDecorView());
            assertNotNull(r);assertEquals(3,r.getChildCount());
            assertEquals(r.getChildAt((n+1)%3).getId(),r.getCheckedRadioButtonId());
            r.getChildAt(n).performClick();drain();assertEquals(r.getChildAt(n).getId(),r.getCheckedRadioButtonId());
            assertEquals(60*n,Quality.motionSetting(s));
            assertTrue(d.isShowing());assertTrue(Quality.automatic(s));assertFalse(Quality.anime(s));
            d.dismiss();drain();
        }
    }
    @Test public void fastMotionKeepsTargetAcrossPresetsAndComparisonDespiteDisplayLimit() throws Exception {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().commit();
        java.lang.reflect.Field live=activeDialogSession();
        try {
            java.lang.reflect.Field renderer=live.getType().getDeclaredField("gl");
            java.lang.reflect.Field target=QualityGl.class.getDeclaredField("targetHz");
            renderer.setAccessible(true);target.setAccessible(true);
            Object gl=renderer.get(live.get(null));
            Display display=s.U0.getDisplay();
            Display.Mode current=display.getMode();
            int w=current.getPhysicalWidth(), h=current.getPhysicalHeight(), id=current.getModeId();
            Display.Mode slow=new Display.Mode(id,w,h,60f), fast=new Display.Mode(id+1,w,h,120f);
            for (int limit:new int[]{60,120}) {
                org.robolectric.shadows.ShadowDisplayManager.setSupportedModes(display.getDisplayId(),
                    limit==120 ? new Display.Mode[]{slow,fast} : new Display.Mode[]{slow});
                drain();
                assertEquals(limit,Quality.motionCap(display,120));
                assertEquals(60,Quality.motionCap(display,60));
                Quality.show(s);drain();
                AlertDialog d=(AlertDialog)s.dialogs.get(0);
                View view=d.getWindow().getDecorView();
                android.widget.RadioGroup r=rates(view);
                assertNotNull(findText(view,"「強」「最大」や左右比較中も"));
                assertEquals(r.getChildAt(limit==60?0:2).getId(),r.getCheckedRadioButtonId());
                CheckBox split=d.findViewById(Quality.COMPARE_ID);
                assertTrue(split.isEnabled());
                if (!split.isChecked()) split.performClick();
                assertTrue(split.isChecked());
                strength(d).getChildAt(2).performClick();
                r.getChildAt(1).performClick();drain();
                assertEquals(60,Quality.motionSetting(s));
                assertEquals(60,target.getInt(gl));
                r.getChildAt(2).performClick();drain();
                String toast=org.robolectric.shadows.ShadowToast.getTextOfLatestToast().toString();
                assertTrue(toast,toast.contains(limit==60?"この画面では60 fps":"目標を120fps"));
                for (int choice:new int[]{1,2}) {
                    strength(d).getChildAt(choice).performClick();
                    split.performClick();drain();
                    assertEquals(choice==2,split.isChecked());
                    assertEquals(choice,Quality.strength(s));
                    assertEquals(limit,target.getInt(gl));
                    assertTrue(sr(d,true).isChecked() && sr(d,false).isChecked());
                    assertEquals(120,Quality.motionSetting(s));
                    assertEquals(r.getChildAt(2).getId(),r.getCheckedRadioButtonId());
                }
                d.getButton(YES).performClick();drain();
            }
        } finally { live.set(null,null); Quality.closed(f); }
    }
    @Test public void staleMotionSelectionAndInvalidSettings() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().putInt("interpolation_fps",240).commit();
        assertEquals(0,Quality.motionSetting(s));
        AlertDialog d=open();android.widget.RadioGroup r=rates(d.getWindow().getDecorView());
        assertEquals(r.getChildAt(0).getId(),r.getCheckedRadioButtonId());
        s.i0.U.e=new Video();r.getChildAt(2).performClick();drain();
        assertEquals(0,Quality.motionSetting(s));
    }
    @Test public void timingBounds() {
        assertTrue(Quality.validSpeed(0,1));
        assertTrue(Quality.validSpeed(8_333_333,1));
        assertTrue(Quality.validSpeed(33_333_333,4));
        assertFalse(Quality.validSpeed(8_000_000,1));
        assertFalse(Quality.validSpeed(-1,1));
        assertFalse(Quality.validSpeed(0,Double.NaN));
        assertFalse(Quality.validSpeed(0,Double.POSITIVE_INFINITY));
        assertFalse(Quality.validSpeed(0,0));
    }
    private android.widget.CheckBox hudBox(AlertDialog d) {
        android.widget.RadioGroup r=rates(d.getWindow().getDecorView());
        android.view.ViewGroup group=(android.view.ViewGroup)r.getParent();
        android.widget.CheckBox b=(android.widget.CheckBox)group.getChildAt(group.getChildCount()-1);
        assertEquals("再生中に補正状態を表示",b.getText().toString());
        return b;
    }
    private CheckBox sr(AlertDialog d,boolean ai) {
        CheckBox box=(CheckBox)findText(d.getWindow().getDecorView(),ai?"AI超解像":"複数フレーム超解像");
        assertEquals(ai?"AI超解像（試験版）":"複数フレーム超解像",box.getText().toString());
        return box;
    }
    @Test public void superResolutionDefaultsAndIndependentTogglesPersist() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().commit();
        AlertDialog d=open();
        assertTrue(sr(d,false).isChecked());assertTrue(sr(d,true).isChecked());
        for(int mask:new int[]{3,2,0,1}) {
            boolean multi=(mask&1)!=0,ai=(mask&2)!=0;
            if(sr(d,false).isChecked()!=multi) sr(d,false).performClick();
            if(sr(d,true).isChecked()!=ai) sr(d,true).performClick();
            drain();
            assertTrue(d.isShowing());
            d.dismiss();drain();d=open();
            assertEquals(multi,sr(d,false).isChecked());
            assertEquals(ai,sr(d,true).isChecked());
            assertTrue(Quality.automatic(s));assertTrue(Quality.hudEnabled(s));
            assertFalse(Quality.anime(s));assertEquals(0,Quality.motionSetting(s));
        }
    }
    @Test public void strengthPreservesManualChoicesUntilPresetClick() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().putBoolean("ai_sr",false)
            .putInt("interpolation_fps",120).commit();
        AlertDialog d=open();
        assertEquals(1,Quality.strength(s));
        assertFalse(sr(d,true).isChecked());
        assertTrue(sr(d,false).isChecked());
        assertFalse(findText(d.getWindow().getDecorView(),"左右比較").isEnabled());
        for (int choice:new int[]{1,2,0,2}) {
            android.widget.RadioGroup row=strength(d);
            assertTrue(row.getChildAt(choice).performClick()); drain();
            assertEquals(choice,Quality.strength(s));
            assertEquals(120,Quality.motionSetting(s));
            assertEquals(choice!=0,sr(d,true).isChecked());
            assertEquals(choice!=0,sr(d,false).isChecked());
            if(choice!=0) {
                sr(d,true).performClick(); sr(d,false).performClick(); drain();
                assertTrue(d.isShowing());
            }
            d.dismiss();drain();d=open();
            assertFalse(sr(d,true).isChecked());assertFalse(sr(d,false).isChecked());
            assertEquals(choice,Quality.strength(s));
            assertEquals(strength(d).getChildAt(choice).getId(),strength(d).getCheckedRadioButtonId());
        }
        s.i0.U.e=new Video();
        strength(d).getChildAt(1).performClick();drain();
        assertEquals(2,Quality.strength(s));
        d.dismiss();drain();s.i0.U.e=f;d=open();
        assertFalse(sr(d,true).isChecked());assertFalse(sr(d,false).isChecked());
    }

    @Test public void invalidStrengthRevertsToStandardAndExportOnlyForLocalFiles() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().putInt("sr_strength",99).commit();
        AlertDialog d=open();
        assertEquals(0,Quality.strength(s));
        assertEquals(strength(d).getChildAt(0).getId(),strength(d).getCheckedRadioButtonId());
        assertNull(findText(d.getWindow().getDecorView(),"動画全体をAI"));
        d.dismiss();drain();
        s.getSharedPreferences("hiro_mx_sdr",0).edit().putString("sr_strength","2").commit();
        assertEquals(0,Quality.strength(s));
        f.N=Uri.parse("file:///local.mp4");
        d=open();
        assertNotNull(findText(d.getWindow().getDecorView(),"動画全体をAI"));
        d.dismiss();drain();
        s.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d=open();
        assertNull(findText(d.getWindow().getDecorView(),"動画全体をAI"));
    }

    @Test public void invalidAiSettingAndObsoletePlayerCannotEnableInference() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().putInt("ai_sr",1).commit();
        AlertDialog d=open();
        assertFalse(sr(d,true).isChecked()); assertTrue(sr(d,false).isChecked());
        s.i0.U.e=new Video();sr(d,true).performClick();sr(d,false).performClick();drain();
        d.dismiss();drain();s.i0.U.e=f;d=open();
        assertFalse(sr(d,true).isChecked());assertTrue(sr(d,false).isChecked());
    }
    @Config(qualifiers="w640dp-h288dp-land-mdpi")
    @Test public void landscapeScrollerReachesBottomWithoutMovingCloseButton() {
        AlertDialog d=open();drain();
        ViewGroup panel=(ViewGroup)sr(d,true).getParent();
        assertSame(panel,d.findViewById(Quality.INFO_ID).getParent());
        assertSame(panel,rates(d.getWindow().getDecorView()).getParent());
        assertTrue(panel.getParent() instanceof ScrollView);
        ScrollView scroll=(ScrollView)panel.getParent();
        float density=s.getResources().getDisplayMetrics().density;
        int w=Math.round(640*density),h=Math.round(288*density);
        d.getWindow().setLayout(w,h);drain();
        Rect before=new Rect(),after=new Rect();
        assertTrue(d.getButton(NO).getGlobalVisibleRect(before));
        assertTrue(scroll.getHeight()>0 && panel.getHeight()>scroll.getHeight());
        for(View box:new View[]{strength(d),sr(d,false),sr(d,true),findText(d.getWindow().getDecorView(),"左右比較")}) {
            scroll.scrollTo(0,box.getTop());
            Rect shown=new Rect();
            assertTrue(box.getGlobalVisibleRect(shown));
            assertEquals(box.getHeight(),shown.height());
        }
        scroll.scrollTo(0,panel.getHeight());
        assertTrue(scroll.getScrollY()>0);
        assertTrue(hudBox(d).getBottom()<=scroll.getScrollY()+scroll.getHeight());
        assertTrue(d.getButton(NO).getGlobalVisibleRect(after));
        assertEquals(before,after);
        assertTrue(d.getButton(NO).performClick());drain();assertFalse(d.isShowing());
    }
    @Test public void hudEnabledOnFirstUseIsIndependentAndRemembered() {
        s.getSharedPreferences("hiro_mx_sdr",0).edit().clear().commit();
        AlertDialog d=open();
        assertTrue(hudBox(d).isChecked());
        hudBox(d).performClick(); drain();
        assertFalse(Quality.hudEnabled(s));
        assertTrue(d.isShowing()); assertTrue(Quality.automatic(s));
        assertEquals(0,Quality.motionSetting(s)); assertFalse(Quality.anime(s));
        d.dismiss();drain();d=open();assertFalse(hudBox(d).isChecked());
        hudBox(d).performClick();drain();assertTrue(Quality.hudEnabled(s));
    }
    @Test public void rejectWrongOrientationEvenWithCompatibleCodec() {
        output();
        android.media.MediaFormat video=QualityMetaTest.bt709(QualityMetaTest.HIGH);
        for(int angle:new int[]{0,90,180,270}) {
            video.setInteger("rotation-degrees",angle);
            QualityMeta m=QualityMetaTest.inspect(video);
            assertTrue(m.eligible());
            f.y=angle==90 || angle==270;
            assertNull(Quality.reject(s,f,m));
            f.y=!f.y;
            assertNotNull(Quality.reject(s,f,m));
        }
    }
    @Test public void landscapeOutputDimensions() {
        assertEquals(3840,Quality.scaled(3840,3120,1080d/3840));
        assertEquals(2160,Quality.scaled(2160,3120,1080d/3840));
        assertEquals(1282,Quality.scaled(1282,3120,.25));
        assertEquals(3840,Quality.scaled(3840,3120,2d/3));
        assertEquals(2160,Quality.scaled(2160,3120,2d/3));
        assertEquals(2560,Quality.scaled(1920,3120,4d/3));
        assertEquals(1440,Quality.scaled(1080,3120,4d/3));
    }
}
