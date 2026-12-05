// Compile-only ABI for Yahoo!天気 11.39.0. Never package these definitions.
import android.content.Context;
import android.net.NetworkRequest;
import java.util.Set;
class w42 { w42(byte marker) {} native void c(String key, Object value); native x42 a(); }
class x42 { native boolean a(String key); native String f(String key); native double c(String key); native int[] e(); }
class ma6 { Object b; ma6(Class<?> type) {} native ma6 f(x42 data); native ma6 e(long delay, java.util.concurrent.TimeUnit unit); native w8d b(); }
class py7 extends ma6 { py7(Class<?> type) { super(type); } }
class w8d {}
class qy7 extends w8d {}
class a9d { wr1 j; boolean q; c18 r; }
class c18 { static c18 a; }
class wr1 {
    wr1(cl7 request, il7 network, boolean charging, boolean idle, boolean batteryNotLow,
        boolean storageNotLow, long updateDelay, long maxDelay, Set<?> triggers) {}
}
class cl7 { cl7(NetworkRequest request) {} }
class il7 { static il7 b; }
class v93 { static v93 a, b; }
class l8d {
    static native l8d f(Context context);
    native e08 e(String name, v93 policy, qy7 work);
    native e08 b(String name);
}
class e08 { Object a; }
interface w46 extends java.util.concurrent.Future<Object> {
    void a(Runnable listener, java.util.concurrent.Executor executor);
}
