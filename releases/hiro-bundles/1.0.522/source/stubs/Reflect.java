package app.zipper.knot;
public class Reflect {
    public static Object getObjectField(Object o,String name) throws Throwable {
        java.lang.reflect.Field f=o.getClass().getDeclaredField(name);
        f.setAccessible(true); return f.get(o);
    }
}
