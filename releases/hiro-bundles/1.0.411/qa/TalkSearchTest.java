package app.zipper.knot;

import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;

public class TalkSearchTest {
    public enum Tab { CHATS, FRIENDS; public Tab toChatTabSubTabType(){return this;} }
    public static class Page { public Tab selected; Page(Tab tab){selected=tab;} }
    public interface Snapshot {Object getValue();}
    public static class Flow implements Snapshot {Page page=new Page(Tab.CHATS);public Object getValue(){return page;}}
    public static class Model { public Flow flow(){return flow;} final Flow flow=new Flow(); }
    public static class Callback { Model model=new Model(); public Object getBoundReceiver(){return model;} }
    public static class Composer {int reads; int fields; int emptyBoxes; int measuredHeight;}
    public static class Layout { }
    public static class Host {
        public static void parent(Object a,Object b,Object c,Object d,boolean e,boolean f,Object g,Layout h,Composer i,int k){}
        public static void row(int a, Callback b, Callback c, Callback d, Layout layout,Composer composer,boolean e,boolean f){}
        public static Snapshot collect(Flow flow,Composer c,int flags){c.reads++;return flow;}
        public static void box(Layout layout,Composer c,int flags){c.emptyBoxes++;c.measuredHeight=0;}
    }
    static final Map<Executable,XposedInterface.Hooker> hooks=new HashMap<>();
    static <T> T proxy(Class<T> t,InvocationHandler handler) {
        return t.cast(Proxy.newProxyInstance(t.getClassLoader(),new Class<?>[]{t},handler));
    }
    static void require(boolean value){if(!value)throw new AssertionError();}
    interface Action { Object run() throws Throwable; }
    static Object call(Executable method,Object[] args,Action original)throws Throwable {
        XposedInterface.Chain chain=proxy(XposedInterface.Chain.class,(p,m,a)->{
            switch(m.getName()){case "getArg":return args[(Integer)a[0]];case "proceed":return original.run();case "getArgs":return Arrays.asList(args);default:throw new AssertionError(m);}
        });
        return hooks.get(method).intercept(chain);
    }
    public static void main(String[] args)throws Throwable {
        List<KnotConfig.Item> registry=new ArrayList<>();
        TalkSearchOption.register(registry);
        KnotConfig.Item option=registry.get(0);
        require(registry.size()==1 && !option.enabled && !option.defaultEnabled() && option.category==KnotConfig.Category.DISPLAY);
        require(option.sectionRes==R.string.sec_header_btn && TalkSearchOption.text(option.labelRes).equals("トークリストの検索バーを非表示"));
        require(TalkSearchOption.text(option.descriptionRes).contains("QR") && TalkSearchOption.text(123).equals("123"));
        for(String version:args) require(SearchBindings.forVersion(version)!=null);
        require(SearchBindings.forVersion("unknown")==null);
        Knot.module=proxy(XposedInterface.class,(p,m,a)->{
            if(m.getName().equals("deoptimize"))return true;
            if(!m.getName().equals("hook"))throw new AssertionError(m);
            Executable target=(Executable)a[0];
            return proxy(XposedInterface.HookBuilder.class,(pp,mm,aa)->{hooks.put(target,(XposedInterface.Hooker)aa[0]);return null;});
        });
        TalkSearchOption.install(new LoadParam(TalkSearchTest.class.getClassLoader(),"line","line"));
        require(hooks.isEmpty());
        ClassLoader loader=TalkSearchTest.class.getClassLoader();
        Constructor<?> ctor=SearchBindings.class.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        SearchBindings b=(SearchBindings)ctor.newInstance(Host.class.getName(),"parent","row",Model.class.getName(),
                "flow",Host.class.getName(),"collect",Snapshot.class.getName(),Page.class.getName(),"selected",
                Host.class.getName(),"box",1,4,5,Callback.class.getName(),"toChatTabSubTabType");
        new TalkSearchRow(loader,b).install();require(hooks.size()==2);
        Executable parent=null,row=null;
        for(Executable x:hooks.keySet())if(x.getName().equals("parent"))parent=x;else row=x;
        final Executable field=row;
        Callback cb=new Callback(); Composer composer=new Composer(); Layout layout=new Layout();
        Object[] inputs={0,cb,cb,cb,layout,composer,false,false};
        Action draw=()->call(field,inputs,()->{composer.fields++;composer.measuredHeight=44;return null;});
        call(parent,null,draw);require(composer.emptyBoxes==1 && composer.measuredHeight==0 && composer.fields==0);
        cb.model.flow.page.selected=Tab.FRIENDS;
        call(parent,null,draw);require(composer.fields==1 && composer.measuredHeight==44);
        cb.model.flow.page.selected=Tab.CHATS;
        call(parent,null,draw);require(composer.emptyBoxes==2 && composer.measuredHeight==0);
        require(composer.reads==3);
        draw.run();require(composer.fields==2 && composer.reads==3);
        try {call(parent,null,()->{throw new IllegalArgumentException("host");});throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        draw.run();require(composer.fields==3 && composer.reads==3);
        System.out.println("Passed option defaults, localization, inactive path, known version lookup, chat/friends/chat, measurement, independent restart, exception cleanup.");
    }
}
