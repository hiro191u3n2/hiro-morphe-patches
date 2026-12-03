package app.zipper.knot;

import android.app.Activity;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

public final class FirstUse {
    private static final String PHOTO_FACTORY = "jp.naver.line.android.util.c1";
    private static final String HIGH = "zj8.a$b$a", MEDIUM = "zj8.a$b$b";
    private static final class Marker {}
    private static volatile ClassLoader cameraLoader;
    private static volatile ClassLoader editLoader;
    private static volatile String editName;

    /** All four consumers obtain the profile from this single factory before reading its two integers. */
    public static boolean photo(ClassLoader loader) {
        if (!ColdStartHost.active()) return false;
        try {
            Method factory = Class.forName(PHOTO_FACTORY,false,loader).getDeclaredMethod("a");
            PhotoProfiles cache = new PhotoProfiles();
            Knot.module.hook(factory).intercept(chain -> cache.quality(chain.proceed()));
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }
    static final class PhotoProfiles {
        private Object high, medium;
        synchronized Object quality(Object original) throws ReflectiveOperationException {
            if (original == null) return null;
            Class<?> type = original.getClass();
            boolean isHigh = HIGH.equals(type.getName());
            if (!isHigh && !MEDIUM.equals(type.getName())) return original;
            Object cached = isHigh ? high : medium;
            if (cached != null) return cached;
            Constructor<?> constructor = type.getDeclaredConstructor(int.class,int.class);
            Object result = constructor.newInstance(99999,100);
            if (isHigh) high=result; else medium=result;
            return result;
        }
    }

    public static Class<?> chooser(String name, ClassLoader loader) {
        if (!ColdStartHost.active()) return Reflect.findClass(name,loader);
        cameraLoader=loader;
        return Marker.class;
    }

    public static Object newChoice(Class<?> type, Object[] args) {
        if (type == Marker.class) type=Reflect.findClass(LineVersion.get().camera.captureChoiceClass,cameraLoader);
        return Reflect.newInstance(type,args);
    }

    public static Object showChoice(Class<?> type,String name,Object[] args) {
        if (type == Marker.class) type=Reflect.findClass(LineVersion.get().camera.captureChooserClass,cameraLoader);
        return Reflect.callStaticMethod(type,name,args);
    }

    public static List<Method> launchMethods(String owner,ClassLoader loader,String name) {
        if (ColdStartHost.active()) {
            try {
                LineVersion.Config.Camera c=LineVersion.get().camera;
                Method method=Reflect.findClass(owner,loader).getDeclaredMethod(name,Activity.class,
                        Reflect.findClass(c.launchCallbackClass,loader),Reflect.findClass(c.launchSourceClass,loader));
                return Collections.singletonList(method);
            } catch (ReflectiveOperationException | RuntimeException e) { /* use Knot's regular lookup */ }
        }
        return Reflect.findMethodsByName(owner,loader,name);
    }

    public static Class<?> edit(String name,ClassLoader loader) {
        if (!ColdStartHost.active()) return Reflect.findClass(name,loader);
        editName=name;
        editLoader=loader;
        return Marker.class;
    }
    public static Class<?> editing(Class<?> current) {
        return current == Marker.class ? Reflect.findClass(editName,editLoader) : current;
    }
    public static boolean skipLayout(int id) {
        return ColdStartHost.active() && id != 0x7f0e011f;
    }
}
