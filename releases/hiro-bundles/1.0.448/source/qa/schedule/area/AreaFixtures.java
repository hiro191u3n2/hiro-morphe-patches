import android.content.Context;
/** Models Yahoo's Kotlin continuation ABI and the native location/geocoder boundary. */
interface au1 {sv1 getContext();void resumeWith(Object value);}
interface sv1 {}
abstract class sm0 implements au1 {
    final au1 completion;
    sm0(au1 completion){this.completion=completion;}
    public au1 getCompletion(){return completion;}
    public abstract Object invokeSuspend(Object result);
    public void resumeWith(Object value){
        Object result;
        try{result=invokeSuspend(value);}catch(Throwable thrown){result=new yx9(thrown);}
        if(result!=cw1.a&&completion!=null)completion.resumeWith(result);
    }
}
abstract class cu1 extends sm0 {cu1(au1 c){super(c);}public sv1 getContext(){return null;}}
class p66 extends cu1 {Object received;int resumes;p66(){super(null);}public Object invokeSuspend(Object v){received=v;resumes++;return v;}}
class CacheFrame extends cu1 {CacheFrame(au1 parent){super(parent);}public Object invokeSuspend(Object v){return v;}}
class r99 {Object a,c;}
class t0d extends CacheFrame {r99 b;t0d(au1 c,r99 resolver){super(c);b=resolver;}}
class b10 {final String jis;b10(String jis){this.jis=jis;}}
class x44 {final String jis;x44(String jis){this.jis=jis;}}
class f54 {}class yl4 {}class i12 {}
class kv9 {f54 a=new f54();yl4 b=new yl4();i12 c=new i12();}
class iv9 {
    static Object result;
    static int calls;
    static cu1 continuation;
    iv9(f54 location,yl4 geocoder,i12 store){}
    Object a(cu1 end){calls++;continuation=end;if(result instanceof RuntimeException)throw (RuntimeException)result;return result;}
}
class pt2 {Object value;Object get(){return value;}}
class cw1 {static final cw1 a=new cw1();}
class ey9 {Object a;ey9(Object value){a=value;}}
class yx9 {Throwable a;yx9(Throwable error){a=error;}}
class lyb {static b10 j0(x44 location){return new b10(location.jis);}}
class yb6 {static boolean permission=true;static boolean a(Context ctx){return permission;}}
