import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import java.util.*;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowConnectivityManager;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class,shadows=OfflineDrawTest.NetworkState.class)
public class OfflineDrawTest {
    static final String LIVE="jp.co.yahoo.android.weather.feature.widget.LiveWidgetReceiver";
    static final String OTHER="jp.co.yahoo.android.weather.feature.widget.ForecastWidgetReceiver";
    static final String ONLINE="hiro.live-weather.interactive.update", LOCAL="hiro.live-weather.offline.redraw";
    @Implements(ConnectivityManager.class)
    public static class NetworkState extends ShadowConnectivityManager {
        static Network current;static NetworkCapabilities caps;static boolean throwsException;
        @Implementation protected Network getActiveNetwork(){
            if(throwsException)throw new SecurityException("network visibility unavailable");return current;
        }
        @Implementation protected NetworkCapabilities getNetworkCapabilities(Network network){return caps;}
    }
    Context context;q66 updater;cu1 continuation;
    @Before public void setup(){
        context=RuntimeEnvironment.getApplication();updater=new q66();updater.a=context;
        continuation=new cu1();HiroLiveSchedule.screen=true;
        l8d.state.clear();l8d.state.put(ONLINE,Collections.emptyList());
        hu1.ids.clear();hu1.last=null;hu1.returns=b3c.a;
        NetworkState.current=null;NetworkState.caps=null;NetworkState.throwsException=false;
    }
    void net(boolean internet,boolean valid){
        NetworkState.current=ShadowNetwork.newInstance(100);
        NetworkState.caps=ShadowNetworkCapabilities.newInstance();
        var s=Shadows.shadowOf(NetworkState.caps);s.clearCapabilities();
        if(internet)s.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        if(valid)s.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
    void bind(int id,String provider){
        AppWidgetProviderInfo info=new AppWidgetProviderInfo();info.provider=new ComponentName(context.getPackageName(),provider);
        Shadows.shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(id,info);
    }
    Object run(qy7 request){return HiroLiveOfflineDraw.dispatch(updater,request.data.ids(),continuation,request.data);}
    void submit(boolean replace,int... ids) {
        // Older controls have a two-argument bridge, which always selected REPLACE.
        try {
            HiroLiveOfflineDraw.class.getMethod("enqueueIfNeeded",Context.class,int[].class,boolean.class)
                    .invoke(null,context,ids,replace);
        } catch (NoSuchMethodException oldControl) {
            try { HiroLiveOfflineDraw.class.getMethod("enqueueIfNeeded",Context.class,int[].class)
                        .invoke(null,context,ids); }
            catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    @Test public void repeatedOfflineTicksRetainTheUnfinishedBatchAndRenewCompletedWork() {
        bind(41,LIVE);bind(60,LIVE);
        submit(true,41,60);
        List<qy7> original=l8d.state.get(LOCAL);
        for(int tick=0;tick<6;tick++) {
            submit(false,41,60);
            assertSame("a deferred batch must retain its WorkManager identity",original,l8d.state.get(LOCAL));
        }
        for(qy7 work:original) assertSame(b3c.a,run(work));
        assertEquals(Arrays.asList(41,60),hu1.ids);
        l8d.state.remove(LOCAL); // WorkManager retains no unfinished jobs after completion.
        submit(false,41,60);
        assertNotSame(original,l8d.state.get(LOCAL));
        var prior=l8d.state.get(LOCAL);
        submit(true,60,72);
        var changed=l8d.state.get(LOCAL);
        assertNotSame(prior,changed);
        assertArrayEquals(new int[]{60},changed.get(0).data.ids());
        assertArrayEquals(new int[]{72},changed.get(1).data.ids());
    }
    @Test public void allPlacedWidgetsRedrawAndTheWaitingNetworkJobKeepsItsIdentity(){
        bind(41,LIVE);bind(60,LIVE);bind(75,OTHER);
        List<qy7> queued=l8d.state.get(ONLINE);
        submit(true,new int[]{41,60});
        List<qy7> cached=l8d.state.get(LOCAL);
        assertEquals(2,cached.size());for(qy7 work:cached){
            assertTrue(work.data.a("hiro.live.redraw-only"));assertFalse(work.data.a("hiro.live.scheduled"));
            assertSame(b3c.a,run(work));
        }
        assertEquals(Arrays.asList(41,60),hu1.ids);assertEquals(0,updater.network);
        assertSame(queued,l8d.state.get(ONLINE));
        HiroLiveOfflineDraw.cancel(context);assertFalse(l8d.state.containsKey(LOCAL));
        assertSame(queued,l8d.state.get(ONLINE));
    }
    @Test public void unknownAndUnvalidatedNetworkUseLocalOnlyAndReconnectionUsesOneNetworkPath(){
        bind(41,LIVE);
        for(int i=0;i<3;i++){
            net(i!=0,false);
            if(i==1)NetworkState.caps=null;
            NetworkState.throwsException=i==2;
            submit(true,new int[]{41});
            assertSame(b3c.a,run(l8d.state.get(LOCAL).get(0)));
        }
        assertEquals(3,hu1.ids.size());assertEquals(0,updater.network);
        var delayed=l8d.state.get(LOCAL).get(0);
        NetworkState.throwsException=false;net(true,true);l8d.state.remove(LOCAL);
        assertSame(b3c.a,run(delayed));assertEquals(3,hu1.ids.size());
        submit(true,new int[]{41});assertFalse(l8d.state.containsKey(LOCAL));
        x42 online=new x42();online.data.put("hiro.live.scheduled",true);
        assertSame(q66.RESULT,HiroLiveOfflineDraw.dispatch(updater,new int[]{41},continuation,online));
        assertEquals(1,updater.network);assertEquals(3,hu1.ids.size());assertTrue(l8d.state.containsKey(ONLINE));
    }
    @Test public void removalChangedMembershipAndSleepCancelOnlyLocalPaint(){
        bind(41,LIVE);submit(true,new int[]{41});
        var previous=l8d.state.get(LOCAL).get(0);bind(41,OTHER);bind(60,LIVE);
        submit(true,new int[]{60});
        var replacement=l8d.state.get(LOCAL).get(0);
        assertArrayEquals(new int[]{60},replacement.data.ids());assertSame(b3c.a,run(previous));
        assertTrue(hu1.ids.isEmpty());HiroLiveSchedule.screen=false;assertSame(b3c.a,run(replacement));
        assertTrue(hu1.ids.isEmpty());HiroLiveOfflineDraw.cancel(context);
        submit(true,new int[]{60});assertFalse(l8d.state.containsKey(LOCAL));
        HiroLiveSchedule.screen=true;submit(true);assertFalse(l8d.state.containsKey(LOCAL));
        assertTrue(l8d.state.containsKey(ONLINE));assertEquals(0,updater.network);
    }
    @Test public void glanceSuspensionAndRealWorkerContinuationAreForwardedWithoutBlocking(){
        bind(41,LIVE);submit(true,new int[]{41});
        var request=l8d.state.get(LOCAL).get(0);Object suspended=new Object();
        hu1.returns=suspended;assertSame(suspended,run(request));
        assertSame(continuation,hu1.last);assertNull(continuation.completed);
        hu1.last.resumeWith(b3c.a);assertSame(b3c.a,continuation.completed);
        assertEquals(0,updater.network);
    }
}
class HiroLiveSchedule {static boolean screen; static boolean interactive(Context c){return screen;}}
class w42 {final x42 data=new x42();w42(byte ignored){}void c(String key,Object value){data.data.put(key,value);} x42 a(){return data;}}
class x42 {Map<String,Object> data=new HashMap<>();boolean a(String key){return Boolean.TRUE.equals(data.get(key));}int[] ids(){return(int[])data.get("KEY_APP_WIDGET_IDS");}}
class ma6 {qy7 work=new qy7();ma6 f(x42 data){work.data=data;return this;}Object b(){return work;}}
class py7 extends ma6 {py7(Class<?> type){assertEquals("jp.co.yahoo.android.weather.feature.widget.impl.live.LiveWorker",type.getName());}}
class qy7 {x42 data;}
class v93 {static final v93 a=new v93(), b=new v93();}
class l8d {static final Map<String,List<qy7>> state=new HashMap<>();static l8d f(Context ctx){return new l8d();}Object b(String name){return state.remove(name);}}
class a8d {String name;List<qy7> work;v93 policy;a8d(l8d manager,String name,v93 policy,List<qy7> work,List<?> previous){
    assertTrue(policy==v93.a || policy==v93.b);assertNull(previous);this.name=name;this.work=work;this.policy=policy;
}Object a(){if(policy==v93.a || !l8d.state.containsKey(name)) l8d.state.put(name,work);return new Object();}}
class cu1 {Object completed; void resumeWith(Object result){completed=result;}}
class q66 {Context a;t66 e=new t66();static final Object RESULT=new Object();int network;Object c(int[] ids,cu1 continuation){network++;return RESULT;}}
class t66 {}
class ny {int id;ny(int id){this.id=id;}}
class hu1 {static final List<Integer> ids=new ArrayList<>();static Object returns;static cu1 last;
    static Object n(t66 widget,Context context,ny id,cu1 cont){ids.add(id.id);last=cont;return returns;}}
class b3c {static final b3c a=new b3c();}
