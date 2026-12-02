package app.zipper.knot;

import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import static org.junit.Assert.*;
import org.junit.Test;

public class FriendsSlotTest {
    public interface Mod { final class a implements Mod { public static final a a = new a(); } }
    public static class Composer { int nodes; }
    public static class Unit { public static final Unit a = new Unit(); }
    public static class Box {
        public static void a(Mod m, Composer c, int flags) {
            assertSame(Mod.a.a, m);
            assertEquals(0, flags);
            c.nodes++;
        }
    }
    public static class Friend {
        public Object render(Object scope,Object composer,Object flags) { throw new AssertionError(); }
    }

    @Test public void selectedAndUnselectedFriendsSlotsEmitEmptyNodes() throws Throwable {
        ClassLoader cl=getClass().getClassLoader();
        XposedInterface.Hooker[] hook = new XposedInterface.Hooker[1];
        Knot.module=(XposedInterface)Proxy.newProxyInstance(cl,new Class<?>[]{XposedInterface.class},(p,m,a)->{
            assertEquals("hook", m.getName());
            assertEquals(Friend.class.getDeclaredMethod("render",Object.class,Object.class,Object.class), a[0]);
            return Proxy.newProxyInstance(cl,new Class<?>[]{XposedInterface.HookBuilder.class},(b,register,args)->{
                assertEquals("intercept", register.getName());
                hook[0]=(XposedInterface.Hooker)args[0];
                return null;
            });
        });
        try {
            Method bind=FriendsTab.class.getDeclaredMethod("bind",ClassLoader.class,String.class,String.class,
                    String.class,String.class,String.class,String.class);
            bind.setAccessible(true);
            bind.invoke(null,cl,Friend.class.getName(),"render",Mod.class.getName(),
                    Composer.class.getName(),Box.class.getName(),Unit.class.getName());
            Composer composer=new Composer();
            for (boolean selected : new boolean[]{true,false}) {
                Object[] args={selected,composer,0};
                XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(cl,
                    new Class<?>[]{XposedInterface.Chain.class},(p,m,a)->{
                        assertEquals("getArg",m.getName()); return args[(int)a[0]];
                    });
                assertSame(Unit.a,hook[0].intercept(chain));
            }
            assertEquals(2,composer.nodes);
        } finally { Knot.module=null; }
    }
}
