// Compile-only signatures of the app's cached current-area lookup and its own location preparer.
interface au1 { sv1 getContext(); void resumeWith(Object value); }
interface sv1 {}
abstract class sm0 implements au1 {
    sm0(au1 completion) {}
    public native au1 getCompletion();
    public native void resumeWith(Object value);
    public abstract Object invokeSuspend(Object result);
}
abstract class cu1 extends sm0 {
    cu1(au1 completion) { super(completion); }
    public native sv1 getContext();
}
abstract class p66 extends cu1 { p66(au1 c) { super(c); } }
class r99 { Object a, c; }
abstract class t0d extends cu1 { r99 b; t0d(au1 c) { super(c); } }
class b10 {}
class x44 {}
class f54 {}
class yl4 {}
class i12 {}
class kv9 { f54 a; yl4 b; i12 c; }
class iv9 { iv9(f54 geo, yl4 geocoder, i12 store) {} native Object a(cu1 completion); }
class pt2 { native Object get(); }
class cw1 { static cw1 a; }
class ey9 { Object a; }
class yx9 { Throwable a; }
class lyb { static native b10 j0(x44 location); }
class yb6 { static native boolean a(android.content.Context context); }
