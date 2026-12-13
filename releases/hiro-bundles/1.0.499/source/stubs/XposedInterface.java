package io.github.libxposed.api;
public interface XposedInterface {
    interface Chain {
        Object getArg(int index);
        Object proceed() throws Throwable;
        Object proceed(Object[] args) throws Throwable;
    }
}
