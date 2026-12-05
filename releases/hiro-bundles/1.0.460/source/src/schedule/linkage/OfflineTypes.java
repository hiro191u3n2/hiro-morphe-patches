// Compile-only ABI of the native weather updater, Glance renderer, and WorkContinuation.
import android.content.Context;
import java.util.List;
class q66 { Context a; t66 e; native Object c(int[] ids, cu1 continuation); }
abstract class z75 {}
class t66 extends z75 {}
class ny { ny(int id) {} native int a(); }
abstract class hu1 { static native Object n(z75 widget, Context context, ny id, au1 continuation); }
class b3c { static b3c a; }
class a8d {
    a8d(l8d work, String name, v93 policy, List<?> requests, List<?> parents) {}
    native e08 a();
}

class i86 {}
class sh { static sh i; i86 a; }
class z72 { static native long s(i86 date); }
