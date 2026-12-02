package app.zipper.knot;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.LayoutInflater;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class CallScopeTest {
    enum Media { AUDIO, VIDEO }
    public static class Info { public Media u(){return Media.AUDIO;} }
    public static class In extends Info { public String t(){return "u"+"a".repeat(32);} }
    public static class Out extends Info { public String t(){return "u"+"b".repeat(32);} }
    public static class Video extends Out { public Media u(){return Media.VIDEO;} }
    public static class Holder { long a=1234; }
    public static class BaseStream { Holder a=new Holder(); }
    public static class Stream extends BaseStream {}
    public static class Controller { Stream b=new Stream(); }
    public static class Engine { Controller i=new Controller(); }
    public static class Owner {
        Engine engine=new Engine();
        public Owner(Context ctx,Info info){}
        public Engine g(){return engine;}
        public void q(){}
    }
    public static class Attributes {
        int drv,rst,tst,spr,mod,fla;boolean acm,acr;
        public Attributes(int d,int r,int t,int s,int m,int f,boolean acm,boolean acr){
            this.drv=d;rst=r;tst=t;spr=s;mod=m;fla=f;this.acm=acm;this.acr=acr;
        }
    }
    public static class Fragment { public Owner C2(){return null;} }
    public static class Voice extends Fragment { public View onCreateView(LayoutInflater i,ViewGroup c,Bundle b){return null;} }
    public static class Jni { static void nAudioControlAudioOpen(long control,long stream,Attributes attrs){} }

    final Map<Executable,XposedInterface.Hooker> hooks=new HashMap<>();
    interface Body { Object run(Object[] args); }
    Object invoke(Executable m,Object self,Object[] args,Body body) throws Throwable {
        XposedInterface.Chain chain=(XposedInterface.Chain)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{XposedInterface.Chain.class},(p,k,v)->{
            switch(k.getName()){
                case "getThisObject": return self;
                case "getArgs": return Arrays.asList(args);
                case "getArg": return args[(int)v[0]];
                case "proceed":return body.run(v==null?args:(Object[])v[0]);
                default: throw new AssertionError(k);
            }
        });
        return hooks.get(m).intercept(chain);
    }
    @Test public void exactOneToOneHandleCopyAndTeardown() throws Throwable {
        Map<String,Class<?>> types=new HashMap<>();
        String and="com.linecorp.andromeda.", v="com.linecorp.voip2.";
        types.put("xr7.d",Owner.class);types.put(v+"access.connect.VoIPFreeCallConnectInfo",Info.class);
        types.put(v+"access.connect.VoIPFreeCallIncomingConnectInfo",In.class);
        types.put(v+"access.connect.VoIPFreeCallOutgoingConnectInfo",Out.class);
        types.put(and+"core.a",Engine.class);types.put(and+"audio.c",Controller.class);
        types.put(and+"core.session.AudioStream",Stream.class);types.put(and+"core.session.a",BaseStream.class);
        types.put(and+"audio.AudioAttributes",Attributes.class);types.put(and+"jni.AudioJNIImpl",Jni.class);
        types.put(v+"service.freecall.FreeCallFragment",Fragment.class);
        types.put(v+"service.freecall.voice.FreeCallVoiceFragment",Voice.class);
        ClassLoader cl=new ClassLoader(getClass().getClassLoader()){
            @Override public Class<?> loadClass(String name)throws ClassNotFoundException{return types.containsKey(name)?types.get(name):super.loadClass(name);}
        };
        Knot.module=(XposedInterface)Proxy.newProxyInstance(cl,new Class[]{XposedInterface.class},(p,m,a)->
            Proxy.newProxyInstance(cl,new Class[]{XposedInterface.HookBuilder.class},(b,k,c)->{
                hooks.put((Executable)a[0],(XposedInterface.Hooker)c[0]);return null;
            }));
        Context ctx=RuntimeEnvironment.getApplication();
        CallAudioBridge.install(ctx,cl,"26.19.1");
        Method open=Jni.class.getDeclaredMethods()[0], close=Owner.class.getMethod("q");
        Constructor<?> make=Owner.class.getConstructors()[0];
        for(Info info:new Info[]{new In(),new Out(),new Video()}){
            Owner owner=new Owner(ctx,info);
            invoke(make,owner,new Object[]{ctx,info},a->null);
            for(int drv:new int[]{0,1,2})for(int format:new int[]{0,1,9})for(long stream:new long[]{0,120,1234}){
                Attributes orig=new Attributes(drv,0,7,48000,3,format,true,false);
                invoke(open,null,new Object[]{444L,stream,orig},args->{
                    Attributes a=(Attributes)args[2];
                    boolean active=info.u()==Media.AUDIO && drv<=1 && format<=1 && stream==1234;
                    assertEquals(active?0:drv,a.drv);assertEquals(active?0:format,a.fla);
                    assertEquals(drv,orig.drv);assertEquals(format,orig.fla);assertEquals(48000,a.spr);
                    assertTrue(a.acm);assertFalse(a.acr);
                    if(!active)assertSame(orig,a);
                    return null;
                });
            }
            invoke(close,owner,new Object[0],a->null);
            Attributes orig=new Attributes(1,0,7,16000,3,0,true,true);
            invoke(open,null,new Object[]{444L,1234L,orig},args->{assertSame(orig,args[2]);return null;});
        }
        Knot.module=null;
    }
}
