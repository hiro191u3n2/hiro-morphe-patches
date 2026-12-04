import android.animation.*;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
import app.hiro.yahooforecastexpand.runtime.HourlyState;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,application=Application.class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public class HourlyPlatformTest {
    static final int FRAME=0x7f0904cf, BUTTON=0x7f090275, HINT=0x7f0906ad;
    static final int SHORT=0x7f0704d9, LONG=0x7f0704db, UP=0x7f08020f, DOWN=0x7f08020e;
    static class Button extends ImageButton {
        int image;
        Button(Context c){ super(c); }
        @Override public void setImageResource(int resId){super.setImageResource(resId);image=resId;}
    }
    static class Card {
        final FrameLayout root, hourly;
        final Button button;
        final View hint;
        final int shortHeight, longHeight;
        int automaticClicks, animationStarts;
        Card(Context c){
            this.root=new FrameLayout(c); this.hourly=new FrameLayout(c);this.button=new Button(c);
            hint=new LinearLayout(c);hint.setId(HINT);hourly.setId(FRAME);button.setId(BUTTON);
            shortHeight=c.getResources().getDimensionPixelSize(SHORT);
            longHeight=c.getResources().getDimensionPixelSize(LONG);
            root.addView(hourly,new FrameLayout.LayoutParams(300,shortHeight));
            root.addView(button,new FrameLayout.LayoutParams(24,24));
            root.addView(hint,new FrameLayout.LayoutParams(80,20));
            button.setImageResource(DOWN);button.setOnClickListener(v->automaticClicks++);
            assertTrue(longHeight>shortHeight);
        }
        void snapshot(boolean expanded){
            root.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.AT_MOST));
            root.layout(0,0,400,900);
            assertEquals(expanded?longHeight:shortHeight,hourly.getLayoutParams().height);
            assertEquals(expanded?longHeight:shortHeight,hourly.getHeight());
            assertEquals(expanded?UP:DOWN,button.image);
            if(expanded)assertEquals(View.GONE,hint.getVisibility());
            assertEquals(0,automaticClicks);
        }
        ValueAnimator beginToggle(boolean expanded){
            int target=expanded?longHeight:shortHeight;
            ValueAnimator anim=ValueAnimator.ofInt(hourly.getLayoutParams().height,target);
            anim.setDuration(210);
            anim.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationStart(Animator ignored){animationStarts++;}
            });
            anim.addUpdateListener(value->{
                ViewGroup.LayoutParams lp=hourly.getLayoutParams();lp.height=(Integer)value.getAnimatedValue();hourly.setLayoutParams(lp);
            });
            button.setImageResource(expanded?UP:DOWN);hint.setVisibility(View.GONE);
            if(expanded)HourlyState.open(anim,root);else HourlyState.close(anim,root);
            return anim;
        }
        void userToggle(boolean expanded){beginToggle(expanded).end();}
    }
    Context c(){return RuntimeEnvironment.getApplication();}
    @Test public void coldLaunchAndReturnFromBackgroundAfterManualCollapse(){
        Object a=new Object();Card card=new Card(c());
        HourlyState.attach(a,card.root);card.snapshot(true);
        card.userToggle(false);card.snapshot(false);
        HourlyState.attach(a,card.root);card.snapshot(false);
        HourlyState.resume(a);card.snapshot(true);
        card.userToggle(false);card.userToggle(true);card.snapshot(true);
        assertEquals(3,card.animationStarts);
    }
    @Test public void prefetchAndSwitchBetweenRetainedTabs(){
        Object a=new Object(),b=new Object();Card one=new Card(c()),two=new Card(c());
        HourlyState.attach(a,one.root);HourlyState.attach(b,two.root);
        one.userToggle(false);one.snapshot(false);two.snapshot(true);
        HourlyState.resume(b);two.snapshot(true);one.snapshot(false);
        two.userToggle(false);two.snapshot(false);one.snapshot(false);
        HourlyState.resume(a);one.snapshot(true);two.snapshot(false);
        HourlyState.resume(b);two.snapshot(true);
    }
    @Test public void recreatedHoldersNeverInheritAnEarlierLocationAndOnResumeBeforeData(){
        Object a=new Object(),b=new Object();Card old=new Card(c()),newCard=new Card(c());
        HourlyState.resume(a);HourlyState.attach(a,old.root);old.snapshot(true);
        old.userToggle(false);old.snapshot(false);
        HourlyState.attach(a,newCard.root);newCard.snapshot(false);
        HourlyState.attach(b,old.root);old.snapshot(true);
        HourlyState.resume(a);newCard.snapshot(true);
    }
    @Test public void resourceDimensionIsDeviceSpecific(){
        for(int dpi:new int[]{160,320,480}){
            Context app=c();Configuration config=new Configuration(app.getResources().getConfiguration());
            config.densityDpi=dpi;config.fontScale=1.3f;
            Context device=app.createConfigurationContext(config);
            Card card=new Card(device);HourlyState.attach(new Object(),card.root);card.snapshot(true);
            assertEquals(Math.round(200*device.getResources().getDisplayMetrics().density),card.longHeight);
        }
    }
    @Test public void returnFromGameCancelsAnInFlightCollapse(){
        Object adapter=new Object();Card card=new Card(c());HourlyState.attach(adapter,card.root);
        ValueAnimator pending=card.beginToggle(false);
        pending.setCurrentPlayTime(80);
        assertTrue(pending.isStarted());
        assertTrue(card.hourly.getLayoutParams().height<card.longHeight);
        HourlyState.resume(adapter);card.snapshot(true);
        assertFalse(pending.isStarted());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
        card.snapshot(true);
    }
    @Test public void previouslyBoundScreenCannotMutateCardReassignedByRecycler(){
        Object a=new Object(),b=new Object();Card shared=new Card(c());
        HourlyState.attach(a,shared.root);
        ValueAnimator pending=shared.beginToggle(false);pending.setCurrentPlayTime(75);
        HourlyState.attach(b,shared.root);assertFalse(pending.isStarted());shared.snapshot(true);
        shared.userToggle(false);
        HourlyState.resume(a);shared.snapshot(false);
        HourlyState.resume(b);shared.snapshot(true);
    }
}
