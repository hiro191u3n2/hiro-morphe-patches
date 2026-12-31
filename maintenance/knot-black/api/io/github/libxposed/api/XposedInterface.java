package io.github.libxposed.api;
import java.lang.reflect.Executable;
import java.util.List;
// Compile-only subset of libxposed. No API types are shipped in the extension.
public interface XposedInterface {
    HookBuilder hook(Executable method);
    interface HookBuilder { HookHandle intercept(Hooker hook); }
    interface HookHandle { void unhook(); }
    interface Hooker { Object intercept(Chain chain) throws Throwable; }
    interface Chain {
        Object getThisObject();
        Object getArg(int i);
        List<Object> getArgs();
        Object proceed() throws Throwable;
        Object proceed(Object[] args) throws Throwable;
    }
}
