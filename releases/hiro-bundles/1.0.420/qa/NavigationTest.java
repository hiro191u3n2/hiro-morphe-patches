package app.zipper.knot;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import io.github.libxposed.api.XposedInterface;
import java.util.*;
import java.lang.reflect.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class NavigationTest {
    @Test public void onlyNeutralIconLaunchesOverrideLastTab(){
        Intent icon=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        assertTrue(ChatNavigation.fromIcon(icon));
        assertFalse(ChatNavigation.fromIcon(new Intent(icon).putExtra("chatId","a")));
        assertFalse(ChatNavigation.fromIcon(new Intent(icon).putExtra("TAB_ID","HOME")));
        assertFalse(ChatNavigation.fromIcon(new Intent(icon).setData(Uri.parse("line://ti/p/sample"))));
        assertFalse(ChatNavigation.fromIcon(new Intent(Intent.ACTION_VIEW)));
        assertFalse(ChatNavigation.fromIcon(new Intent(Intent.ACTION_SEND)));
        assertFalse(ChatNavigation.fromIcon(new Intent().putExtra("notification",true)));
        assertTrue(ChatNavigation.fromIcon(new Intent().putExtra("CUSTOM_APP_ICON_LAUNCH",true)));
    }
    @Test public void existingHomePositionIsBypassedOnceAndUnrelatedSavedStateSurvives(){
        Intent outbound=new Intent().putExtra("TAB_ID","HOME26").putExtra("else",42);
        ChatNavigation.selectChats(outbound);
        assertEquals("CHAT",outbound.getStringExtra("TAB_ID"));assertTrue(outbound.getBooleanExtra("SwitchToChatSubTab",false));
        assertEquals(42,outbound.getIntExtra("else",0));
        Intent replay=new Intent(outbound); Bundle saved=new Bundle();
        String position="MainActivityTabManager.currentPosition";saved.putInt(position,0);saved.putInt("other",44);
        ChatNavigation.consume(outbound,saved);assertFalse(saved.containsKey(position));assertEquals(44,saved.getInt("other"));
        saved.putInt(position,1);ChatNavigation.consume(replay,saved);assertEquals(1,saved.getInt(position));
    }
    public enum Tab { CHATS,FRIENDS }
    public enum Reason { GnB,ChatTabHeader,Unknown }
    public static class Request {Tab a;Reason b;Request(Tab t,Reason r){a=t;b=r;}}
    public static class VM {public void w(Request req){}}
    public static class Event {public void t(Reason reason){}}
    public static class Compose {public Object invokeSuspend(Object arg){return null;}}
    public static class ListPage {public Object invoke(Object arg){return null;}}
    @Test public void blocksOnlyBottomBarFriendsInBothChatListImplementations() throws Throwable {
        Map<String,Class<?>> types=Map.of("d81.a",Request.class,"d81.b",Reason.class,"d81.c",Tab.class,
            "com.linecorp.line.chattab.ChatTabViewModel",VM.class,"com.linecorp.line.chattab.chatsubtab.ChatsSubTabEventViewModel",Event.class,
            "m82.f0$f",Compose.class,"y62.l0",ListPage.class);
        ClassLoader cl=new ClassLoader(getClass().getClassLoader()) {
            @Override public Class<?> loadClass(String n)throws ClassNotFoundException {Class<?> c=types.get(n);return c==null?super.loadClass(n):c;}
        };
        Map<String,XposedInterface.Hooker> hooks=new HashMap<>();
        Knot.module=(XposedInterface)Proxy.newProxyInstance(cl,new Class[]{XposedInterface.class},(p,m,a)->{
            if(m.getName().equals("deoptimize"))return true;
            String name=((Method)a[0]).getName();
            return Proxy.newProxyInstance(cl,new Class[]{XposedInterface.HookBuilder.class},(v,k,args)->{hooks.put(name,(XposedInterface.Hooker)args[0]);return null;});
        });
        try {
            ChatNavigation.forVersion("26.19.1").installReselection(cl);
            for(Tab t:Tab.values())for(Reason s:Reason.values()) {
                int[] called={0}; Request r=new Request(t,s);
                XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(cl,new Class[]{XposedInterface.Chain.class},(p,m,a)->{
                    if(m.getName().equals("getArg"))return r;called[0]++;return null;
                });
                hooks.get("w").intercept(chain);assertEquals(t==Tab.FRIENDS&&s==Reason.GnB?0:1,called[0]);
            }
            for(Reason s:Reason.values()) {
                int[] called={0};XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(cl,new Class[]{XposedInterface.Chain.class},(p,m,a)->{
                    if(m.getName().equals("getArg"))return s;called[0]++;return null;
                });
                hooks.get("t").intercept(chain);assertEquals(s==Reason.GnB?0:1,called[0]);
            }
        }finally{Knot.module=null;}
    }
}
