package app.zipper.knot;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

public class RoomControlsTest {
    public static class Assist extends View { public Assist(Context context) {} }
    public enum Slot { INNER_RIGHT }
    public enum Action { CALENDAR_BUTTON, SEARCH_BUTTON, CALL_BUTTON }
    public static class Button extends View { public void setButtonVisibility(int v) { setVisibility(v); } }
    public static class Helper { Button button = new Button(); public Button get(Slot slot) { return button; } }
    public static class Header { Helper helper = new Helper(); public void bind(Slot s, Action a, int id, int icon) { helper.button.setVisibility(View.VISIBLE); } }
    public interface State {}
    public static class Record implements State {}
    public static class Send implements State {}
    public static class Input { View icon = new View(); public void bind(State state) {} }
    static Map<Executable, XposedInterface.Hooker> hooks = new HashMap<>();
    static <T> T proxy(Class<T> type, InvocationHandler h) { return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},h)); }
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    static void call(Executable m,Object receiver,Object... args) throws Throwable {
        hooks.get(m).intercept(proxy(XposedInterface.Chain.class,(p,k,a)->{
            switch(k.getName()) {
                case "proceed": if (m instanceof Method) ((Method)m).invoke(receiver,args); return null;
                case "getThisObject": return receiver;
                case "getArg": return args[(Integer)a[0]];
                default: throw new AssertionError(k);
            }
        }));
    }
    public static void main(String[] args) throws Throwable {
        List<KnotConfig.Item> items = new ArrayList<>(); RoomOptions.register(items);
        check(items.size()==3 && new HashSet<>(Arrays.asList(items.get(0).key,items.get(1).key,items.get(2).key)).size()==3);
        for(KnotConfig.Item item:items) {
            check(!item.enabled && !item.defaultEnabled() && item.category==KnotConfig.Category.CHAT && item.sectionRes==R.string.sec_chat_room);
            check(RoomOptions.customText(item.labelRes).endsWith("非表示") && RoomOptions.customText(item.descriptionRes).contains("再起動"));
        }
        check(RoomOptions.customText(-41201)==null && RoomOptions.customText(R.string.sec_chat_room)==null);
        Knot.module=proxy(XposedInterface.class,(p,m,a)->proxy(XposedInterface.HookBuilder.class,(pp,mm,aa)->{ hooks.put((Executable)a[0],(XposedInterface.Hooker)aa[0]); return null; }));
        RoomControls controls=new RoomControls(RoomControlsTest.class.getClassLoader(),new RoomBindings(Assist.class.getName(),Header.class.getName(),"bind",Slot.class.getName(),Action.class.getName(),"helper","get",Input.class.getName(),"bind",State.class.getName(),"icon",Record.class.getName()));
        RoomOptions.install(new LoadParam(RoomControlsTest.class.getClassLoader(),"line","line")); check(hooks.isEmpty());
        for(int mask=0; mask<8; mask++) {
            hooks.clear(); if((mask&1)!=0)controls.hookAssist(); if((mask&2)!=0)controls.hookCalendar(); if((mask&4)!=0)controls.hookMicrophone();
            check(hooks.size()==Integer.bitCount(mask));
            if((mask&1)!=0) {
                Assist row=new Assist(null); call(Assist.class.getConstructor(Context.class),row,(Object)null);
                row.setLayoutParams(new ViewGroup.LayoutParams(90)); row.attach(); check(row.getVisibility()==View.GONE && row.getLayoutParams().height==0 && row.getImportantForAccessibility()==4);
                row.setVisibility(View.VISIBLE); check(row.getLayoutParams().height==0);
            }
            if((mask&2)!=0) {
                Header header=new Header(); Method bind=Header.class.getMethod("bind",Slot.class,Action.class,int.class,int.class);
                for(Action action:new Action[]{Action.SEARCH_BUTTON,Action.CALENDAR_BUTTON,Action.CALL_BUTTON,Action.CALENDAR_BUTTON}) {
                    call(bind,header,Slot.INNER_RIGHT,action,3,4); check(header.helper.button.getVisibility()==(action==Action.CALENDAR_BUTTON?View.GONE:View.VISIBLE));
                }
            }
            if((mask&4)!=0) {
                Input input=new Input(); Method bind=Input.class.getMethod("bind",State.class);
                for(State state:new State[]{new Record(),new Record(),new Send(),new Record(),new Send()}) {
                    call(bind,input,state); check(input.icon.getVisibility()==(state instanceof Record?View.GONE:View.VISIBLE));
                }
                input.icon.setVisibility(View.INVISIBLE); call(bind,input,new Record()); call(bind,input,new Send()); check(input.icon.getVisibility()==View.INVISIBLE);
            }
        }
        System.out.println("All 8 combinations and control transitions passed.");
    }
}
