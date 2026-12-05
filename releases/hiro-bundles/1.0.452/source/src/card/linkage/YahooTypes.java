// Compile-only ABI of the Android 11.39.0 (11390001) Glance widget integration.
// This file and its generated classes are deliberately excluded from the runtime extension.
import android.graphics.Bitmap;
import java.time.LocalDateTime;

class ja7 {
    String a, b, c, i;
    h66 d;
    u0d e;
    vh g;
    int h;
    long j;
}
class vh { static vh i; long a; Float d, e, f; Integer g, h; }
class h66 { static h66 b, c, d, e, f, g; }
class u0d { static u0d c, e; }
interface tg1 { long a(android.content.Context context); }
abstract class k92 implements tg1 { long a, b; }
class di3 implements tg1 { di3(long resolvedColor) {} public native long a(android.content.Context context); }
class u66 { tg1 c; }
interface o7 {}
class sya implements o7 {}
class oo8 {}
class nx2 extends oo8 {}
class sf4 { static nx2 a; }
class wn1 { static nx2 b; }
class bu2 {
    long a;
    static native float b(long size);
    static native float a(long size);
}
class e34 { native Object j(oo8 key); }
class h38 { Object a, b; }
class wi1 { static native h38 a0(vh observation, h66 metric, e34 composer); }
class g86 {}
class i86 { static g86 Companion; LocalDateTime a; }
class z72 { static native i86 c(g86 companion, long timestamp); }
class yoc { static native int d(int code, boolean night, boolean extended); }
interface nf4 { nf4 d(nf4 other); }
interface mf4 extends nf4 {}
abstract class lf4 implements nf4 { static lf4 a; }
abstract class ky implements mf4 { static ky a; }
class li6 { static native nf4 z(nf4 modifier); }
class mu1 { static native nf4 q(nf4 modifier, tg1 background); }
class ju6 { static native nf4 x(nf4 modifier, o7 clickAction); }
interface ix4 {}
class gq0 implements ix4 { gq0(Bitmap bitmap) {} }
class mg1 {}
class pm1 {
    static native nf4 t(nf4 modifier);
    static native void f(ix4 image, String description, nf4 modifier, int scale, mg1 filter,
                         e34 composer, int changed, int defaults);
}

// Resolved widget area and daily forecasts returned by the stock live widget worker.
class b10 { String a, b, c; }
class mr3 { java.util.List<gq3> c; }
class gq3 { y76 a; i86 b; q96 r; }
class y76 { java.time.LocalDate a; }
class q96 { java.time.LocalTime a; }

// Successful observation result from the stock AMeDAS widget repository.
class sh {}
