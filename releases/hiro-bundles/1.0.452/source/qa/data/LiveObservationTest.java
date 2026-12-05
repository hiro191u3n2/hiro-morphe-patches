import android.app.Application;
import android.content.Context;
import java.time.Instant;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={36,37},application=Application.class)
public class LiveObservationTest {
    private final long now=Instant.parse("2026-12-05T15:05:00Z").toEpochMilli();
    private static final long MIN=60_000L;
    private final b10 site=new b10();
    private final ja7 state=new ja7(),request=new ja7();
    private Context context;
    @Before public void setUp(){
        context=RuntimeEnvironment.getApplication();
        vh.i=new vh();h66.b=new h66();h66.c=new h66();
        site.a="90001";site.b="90001";site.c="テスト市";
        state.a=request.a="90001";state.b=site.c;state.c=request.c=site.b;state.d=request.d=h66.b;
        seed(now-6*MIN,now-12*MIN,180);
    }
    private void seed(long observation,long condition,int direction){
        state.g=new vh();state.g.a=observation;state.g.g=direction;
        state.h=10;state.i="晴れ";state.j=condition;
    }
    // Apply the native failure branch's assignments confirmed by replay-stock-expiry.py.
    private void nativeClears(){state.g=vh.i;state.h=0;state.i="";state.j=0;}
    @Test public void ordinaryNetworkErrorRetainsSameSiteUntilOneHourIncludingAcrossMidnight(){
        vh valid=state.g;long ref=state.j;
        for(long t:new long[]{now,valid.a+60*MIN,valid.a+60*MIN+1}){
            HiroLiveObservations tx=HiroLiveObservations.begin(state,request,site,new Object());
            nativeClears();tx.finishAt(state,t);
            if(t<=valid.a+60*MIN){assertSame(valid,state.g);assertEquals(now-6*MIN,state.g.a);}
            else assertSame(vh.i,state.g);
            if(t<=ref+60*MIN){assertEquals("晴れ",state.i);assertEquals(ref,state.j);}
            else assertEquals(0,state.h);
        }
    }
    @Test public void bothSourcesAreIndependentAndSuccessfulMissingIndividualMetricsAreNotBackfilled(){
        HiroLiveObservations tx=HiroLiveObservations.begin(state,request,site,new sh());
        vh fresh=new vh();fresh.a=now;fresh.g=null;
        nativeClears();state.g=fresh;tx.finishAt(state,now);
        assertSame(fresh,state.g);assertNull(state.g.g);assertEquals("晴れ",state.i);
        tx=HiroLiveObservations.begin(state,request,site,new Object());
        nativeClears();state.h=20;state.i="曇り";state.j=now-3*60*MIN;
        tx.conditionApplied();tx.finishAt(state,now+MIN);
        assertSame(fresh,state.g);
        // A strictly older successful forecast cannot supersede a still-valid newer cached one.
        assertEquals("晴れ",state.i);
        seed(now-10*MIN,now-4*60*MIN,90);
        tx=HiroLiveObservations.begin(state,request,site,new Object());
        nativeClears();state.h=20;state.i="曇り";state.j=now-3*60*MIN;
        tx.conditionApplied();tx.finishAt(state,now);
        assertEquals("曇り",state.i);
    }
    @Test public void delayedSuccessfulObservationsDoNotRegressWhileAnOlderCacheExpires(){
        vh fresh=state.g;
        HiroLiveObservations tx=HiroLiveObservations.begin(state,request,site,new sh());
        seed(now-8*MIN,now-14*MIN,90);tx.conditionApplied();tx.finishAt(state,now);
        assertSame(fresh,state.g);assertEquals(now-12*MIN,state.j);
        tx=HiroLiveObservations.begin(state,request,site,new sh());
        seed(now+MIN,now+MIN,90);tx.conditionApplied();tx.finishAt(state,now);
        assertSame(fresh,state.g);assertEquals(now-12*MIN,state.j);
        seed(now-61*MIN,now-61*MIN,90);
        tx=HiroLiveObservations.begin(state,request,site,new sh());
        seed(now-62*MIN,now+MIN,90);tx.conditionApplied();tx.finishAt(state,now);
        assertSame(vh.i,state.g);assertEquals(0,state.h);
    }
    @Test public void sameNamedMunicipalitiesNeverMixAndAStaleGpsRequestCannotMoveWidgetBack(){
        state.a=request.a=site.a="current";
        HiroSunset.select(context,site);
        b10 next=new b10();next.a="current";next.b="90002";next.c=site.c;
        HiroSunset.select(context,next);
        assertNull(HiroLiveObservations.begin(state,request,site,new Object()));
        HiroLiveObservations tx=HiroLiveObservations.begin(state,request,next,new Object());
        // The stock 30-second rule initially keeps very recent old-area fields on error.
        tx.finishAt(state,now);
        assertSame(vh.i,state.g);assertEquals(0,state.h);assertEquals("90002",state.c);
        tx=HiroLiveObservations.begin(state,request,next,new sh());
        seed(now,now,180);tx.conditionApplied();tx.finishAt(state,now);
        assertEquals("90002",state.c);assertEquals(now,state.g.a);
    }
    @Test public void changingRegisteredLocationDiscardsThePendingTransaction(){
        state.a="90002";state.c="90002";
        assertNull(HiroLiveObservations.begin(state,request,site,new Object()));
        state.a=request.a;
        assertNull(HiroLiveObservations.begin(state,request,site,new Object()));
        assertNull(HiroLiveObservations.begin(state,request,null,new Object()));
    }
    @Test public void locationSwitchDuringNativeMergeRollsBackAllPartialChanges(){
        state.a=request.a=site.a="current";
        HiroSunset.select(context,site);
        vh old=state.g;long reference=state.j;
        HiroLiveObservations tx=HiroLiveObservations.begin(state,request,site,new sh());
        b10 other=new b10();other.a="current";other.b="90003";other.c="別地区";
        HiroSunset.select(context,other);
        nativeClears();seed(now,now,0);state.c="changed";state.b="changed";
        tx.conditionApplied();tx.finishAt(state,now);
        assertSame(old,state.g);assertEquals(reference,state.j);
        assertEquals("テスト市",state.b);assertEquals("90001",state.c);
    }
    @Test public void otherMainItemsRetainTheNativeTransactionUnmodified(){
        state.d=h66.c;
        HiroLiveObservations tx=HiroLiveObservations.begin(state,request,null,new Object());
        assertNotNull(tx);nativeClears();tx.conditionApplied();tx.finishAt(state,now);
        assertSame(vh.i,state.g);assertEquals(0,state.h);
    }
}
