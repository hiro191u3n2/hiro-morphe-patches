package app.zipper.knot;

import android.content.Context;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

final class CallAudioBridge {
    private static final ConcurrentHashMap<Object,CallAudioSession> calls=new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Object,CallAudioSession> endpoints=new ConcurrentHashMap<>();
    private static final ThreadLocal<CallAudioSession> opening=new ThreadLocal<>();
    private static volatile boolean ready;

    static void install(Context context,ClassLoader cl,String version) throws ReflectiveOperationException {
        String[] names;
        switch(version==null?"":version) {
            case "26.19.2":
                names = new String[]{"xr7.f", "u", "t", "C2", "a"}; break;
            case "26.19.1": case "26.19.0": names=new String[]{"xr7.d","u","t","C2","a"}; break;
            case "26.18.2": names=new String[]{"sz7.f","v","u","T3","a"}; break;
            case "26.17.1": names=new String[]{"xz7.e","t","s","Y3","d"}; break;
            case "26.15.1": names=new String[]{"vu7.e","r","q","f3","d"}; break;
            default: return;
        }
        String and="com.linecorp.andromeda.", voip="com.linecorp.voip2.";
        Class<?> owner=cl.loadClass(names[0]), info=cl.loadClass(voip+"access.connect.VoIPFreeCallConnectInfo");
        Class<?> incoming=cl.loadClass(voip+"access.connect.VoIPFreeCallIncomingConnectInfo");
        Class<?> outgoing=cl.loadClass(voip+"access.connect.VoIPFreeCallOutgoingConnectInfo");
        Method media=info.getDeclaredMethod(names[1]), peerIn=incoming.getDeclaredMethod(names[2]), peerOut=outgoing.getDeclaredMethod(names[2]);
        media.setAccessible(true); peerIn.setAccessible(true); peerOut.setAccessible(true);
        Method engine=owner.getDeclaredMethod("g"); engine.setAccessible(true);
        Field controller=field(cl.loadClass(and+"core."+names[4]),"i");
        Field stream=field(cl.loadClass(and+"audio.c"),"b");
        Field holder=field(cl.loadClass(and+"core.session.a"),"a");
        Field address=field(holder.getType(),"a");
        Class<?> attrs=cl.loadClass(and+"audio.AudioAttributes");
        Constructor<?> copy=attrs.getDeclaredConstructor(int.class,int.class,int.class,int.class,int.class,int.class,boolean.class,boolean.class);
        copy.setAccessible(true);
        Field driver=field(attrs,"drv"), rst=field(attrs,"rst"), tst=field(attrs,"tst"), spr=field(attrs,"spr"),
                mod=field(attrs,"mod"), fla=field(attrs,"fla"), acm=field(attrs,"acm"), acr=field(attrs,"acr");
        Class<?> voice=cl.loadClass(voip+"service.freecall.voice.FreeCallVoiceFragment");
        Method sessionForView=cl.loadClass(voip+"service.freecall.FreeCallFragment").getDeclaredMethod(names[3]);
        sessionForView.setAccessible(true);
        Method open=cl.loadClass(and+"jni.AudioJNIImpl").getDeclaredMethod("nAudioControlAudioOpen",long.class,long.class,attrs);
        if (controller.getType()!=stream.getDeclaringClass() || stream.getType()!=cl.loadClass(and+"core.session.AudioStream") ||
                address.getType()!=long.class || !media.getReturnType().isEnum() || peerIn.getReturnType()!=String.class || peerOut.getReturnType()!=String.class)
            throw new NoSuchMethodException("Knot call audio host layout");
        Knot.module.hook(owner.getDeclaredConstructor(Context.class,info)).intercept(chain->{
            Object result=chain.proceed();
            if (!ready) return result;
            try {
                Object parcel=chain.getArg(1);
                if ("AUDIO".equals(((Enum<?>)media.invoke(parcel)).name())) {
                    Object instance=chain.getThisObject();
                    Method peer=incoming.isInstance(parcel)?peerIn:outgoing.isInstance(parcel)?peerOut:null;
                    calls.put(instance,new CallAudioSession(context,instance,peer==null?null:(String)peer.invoke(parcel)));
                }
            } catch (ReflectiveOperationException | RuntimeException e) { Knot.log("Knot: call audio scope",e); }
            return result;
        });
        Knot.module.hook(owner.getDeclaredMethod("q")).intercept(chain->{
            CallAudioSession s=calls.remove(chain.getThisObject());
            if (s!=null) {
                s.close();
                for (java.util.Map.Entry<Object,CallAudioSession> e:endpoints.entrySet())
                    if (e.getValue()==s) endpoints.remove(e.getKey(),s);
            }
            return chain.proceed();
        });
        // Only compare LINE's handles; never store or dereference a native pointer.
        Knot.module.hook(open).intercept(chain->{
            long target=(long)chain.getArg(1);
            CallAudioSession match=null;
            if (target!=0) for (CallAudioSession s:calls.values()) {
                try {
                    Object ctrl=controller.get(engine.invoke(s.owner));
                    Object h=holder.get(stream.get(ctrl));
                    if (s.alive && address.getLong(h)==target) { match=s; break; }
                } catch (ReflectiveOperationException | RuntimeException ignored) {}
            }
            if (match==null) return chain.proceed();
            Object[] args=chain.getArgs().toArray();
            int mode, format;
            try {
                Object a=args[2]; mode=driver.getInt(a); format=fla.getInt(a);
                // LINE's JNI workers read/write byte[]; the same format field configures
                // their frame converter. Always negotiate PCM16 on both ends of this driver.
                if ((mode==1 || mode==0) && (format==1 || (mode==1 && format==0)))
                    args[2]=copy.newInstance(0,rst.getInt(a),tst.getInt(a),spr.getInt(a),
                            mod.getInt(a),0,acm.getBoolean(a),acr.getBoolean(a));
            } catch (ReflectiveOperationException | IllegalArgumentException e) { return chain.proceed(); }
            if ((mode!=0 && mode!=1) || (format!=0 && format!=1)) {
                match.unavailable=true; match.schedule();
                return chain.proceed();
            }
            match.unavailable=false;
            CallAudioSession previous=opening.get();
            opening.set(match);
            try { return chain.proceed(args); }
            finally { if (previous==null) opening.remove(); else opening.set(previous); }
        });
        tag(AudioRecord.class.getDeclaredConstructor(int.class,int.class,int.class,int.class,int.class));
        tag(AudioTrack.class.getDeclaredConstructor(int.class,int.class,int.class,int.class,int.class,int.class));
        for (Class<?> c:new Class<?>[]{AudioTrack.class,AudioRecord.class}) {
            Knot.module.hook(c.getDeclaredMethod("release")).intercept(chain->{
                Object d=chain.getThisObject();
                CallAudioSession s=endpoints.remove(d);
                if (s!=null) s.detached(d);
                return chain.proceed();
            });
        }
        Knot.module.hook(AudioRecord.class.getDeclaredMethod("read",byte[].class,int.class,int.class)).intercept(chain->{
            Object d=chain.getThisObject(); CallAudioSession s=endpoints.get(d);
            int n=(int)chain.proceed();
            if (s!=null && s.alive && n>0) {
                VoiceEndpoint ep=s.mic;
                if (ep!=null && ep.device==d) ep.captured((byte[])chain.getArg(0),(int)chain.getArg(1),n,s.profile.tuning,s.hardwareNoise);
            }
            return n;
        });
        Knot.module.hook(AudioTrack.class.getDeclaredMethod("write",byte[].class,int.class,int.class)).intercept(chain->{
            Object d=chain.getThisObject(); CallAudioSession s=endpoints.get(d);
            if (s!=null && s.alive) {
                VoiceEndpoint ep=s.playback;
                if (ep!=null && ep.device==d) return ep.playback(chain,s.profile.tuning);
            }
            return chain.proceed();
        });
        Knot.module.hook(voice.getDeclaredMethod("onCreateView",LayoutInflater.class,ViewGroup.class,Bundle.class)).intercept(chain->{
            Object result=chain.proceed(), fragment=chain.getThisObject();
            if (result instanceof ViewGroup) {
                ViewGroup root=(ViewGroup)result;
                root.post(()->{
                    try {
                        CallAudioSession s=calls.get(sessionForView.invoke(fragment));
                        if (s!=null && s.alive && root.isAttachedToWindow()) CallAudioPanel.add(root,s);
                    } catch (ReflectiveOperationException | RuntimeException e) { Knot.log("Knot: call audio controls",e); }
                });
            }
            return result;
        });
        ready=true;
    }
    private static Field field(Class<?> c,String name) throws NoSuchFieldException {
        Field f=c.getDeclaredField(name); f.setAccessible(true); return f;
    }
    private static void tag(Constructor<?> ctor) {
        Knot.module.hook(ctor).intercept(chain->{
            Object result=chain.proceed();
            CallAudioSession s=opening.get();
            if (s!=null && s.alive) {
                Object d=chain.getThisObject();
                try {
                    s.attach(d);
                    endpoints.put(d,s);
                    if (!s.alive) endpoints.remove(d,s);
                }
                catch (RuntimeException e) { Knot.log("Knot: call audio endpoint",e); }
            }
            return result;
        });
    }
}
