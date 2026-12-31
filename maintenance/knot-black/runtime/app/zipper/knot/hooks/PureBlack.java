package app.zipper.knot.hooks;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import app.zipper.knot.Knot;
import app.zipper.knot.LineVersion;
import app.zipper.knot.LoadParam;
import app.zipper.knot.Main;
import app.zipper.knot.SettingsStore;
import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/** Theme-specific handling for compiled LINE layout backgrounds. No display or drawing hooks. */
public final class PureBlack {
    private static final String LINE="jp.naver.line.android";
    private static final String ANDROID="http://schemas.android.com/apk/res/android";
    private static final int SETTINGS=0x7f0e048f, ROOT=0x7f0b1e82, COVER=0x7f0b1e26;
    private static final int[] SETTINGS_IDS={0,COVER};
    private static final int[] NONE={};
    private static final int PRIMARY=0x7f061023;
    private static volatile Cache cache;
    private static boolean installed;
    private PureBlack(){}

    public static Object normalize(Object path) {
        if (!(path instanceof String)) return path;
        String s=(String)path;
        if (s.isEmpty() || (s.charAt(0)=='/' && !s.endsWith("/"))) return path;
        return new File(s);
    }
    private static boolean enabled(){
        return Main.options!=null && Main.options.useAmoledTheme.enabled;
    }
    private static void correct(View v) {
        if (!(v instanceof ViewGroup) || v.getBackgroundTintList()!=null) return;
        Drawable d=v.getBackground();
        if(d==null || d.getClass()!=ColorDrawable.class || d.isStateful() ||
                d.getColorFilter()!=null || ((ColorDrawable)d).getColor()!=0xff111111) return;
        v.setBackgroundColor(0xff000000);
    }
    private static void apply(View root,int[] ids){
        try{
            if(!enabled() || root==null)return;
            for(int id:ids)correct(id==0 ? root : root.findViewById(id));
        }catch(RuntimeException | LinkageError ignored){}
    }

    // The first use of each compiled layout collects only android:background color references.
    // Reuse the result until Android changes resources. Zero denotes the root, never a wildcard.
    private static final class Cache {
        final Configuration config;
        final int surface;
        final ConcurrentHashMap<Integer,int[]> ids=new ConcurrentHashMap<>();
        Cache(Resources res){
            config=new Configuration(res.getConfiguration());
            surface=res.getIdentifier("primarySurface","color",LINE);
        }
        int[] read(Resources res,int layout) {
            int[] found=ids.get(layout);
            if(found!=null)return found;
            int[] result=NONE;
            try(XmlResourceParser p=res.getLayout(layout)){
                int count=0;
                int kind;
                while((kind=p.next())!=XmlResourceParser.END_DOCUMENT){
                    if(kind!=XmlResourceParser.START_TAG)continue;
                    int bg=p.getAttributeResourceValue(ANDROID,"background",0);
                    if(bg==0 || (bg!=PRIMARY && bg!=surface))continue;
                    if("merge".equals(p.getName()) || "include".equals(p.getName()))continue;
                    int id=p.getDepth()==1 ? 0 : p.getAttributeResourceValue(ANDROID,"id",0);
                    if(id==0 && p.getDepth()!=1)continue;
                    if(count==result.length)result=Arrays.copyOf(result,count+4);
                    result[count++]=id;
                }
                if(count!=0)result=Arrays.copyOf(result,count);
            }catch(Exception | LinkageError invalid){result=NONE;}
            ids.put(layout,result);
            return result;
        }
    }
    private static int[] targets(View root,int layout){
        if(layout==SETTINGS && root.getId()==ROOT)return SETTINGS_IDS;
        Resources res=root.getResources();
        Cache c=cache;
        if(c==null || !c.config.equals(res.getConfiguration())){
            c=new Cache(res);
            cache=c;
        }
        return c.read(res,layout);
    }
    public static synchronized void install(LoadParam param){
        if(installed || param==null || Knot.module==null || !LINE.equals(param.packageName)
                || (param.processName!=null && !LINE.equals(param.processName)) || param.classLoader==null)return;
        try{
            Context context=SettingsStore.getContext();
            if(!enabled() || context==null || !LINE.equals(context.getPackageName()) ||
                    !"26.20.0".equals(LineVersion.getVersionName(context)))return;
            Method inflate=LayoutInflater.class.getDeclaredMethod("inflate",int.class,ViewGroup.class,boolean.class);
            Knot.module.hook(inflate).intercept(chain->{
                int layout=0, before=-1;
                ViewGroup parent=null;
                try{
                    int id=(Integer)chain.getArg(0);
                    if((id>>>16)==0x7f0e && enabled()){
                        if(Boolean.TRUE.equals(chain.getArg(2))){
                            parent=(ViewGroup)chain.getArg(1);
                            if(parent!=null)before=parent.getChildCount();
                        }
                        layout=id;
                    }
                }catch(RuntimeException | LinkageError ignored){}
                Object result=chain.proceed();
                if(layout!=0 && result instanceof ViewGroup){
                    try{
                        View root=before<0 ? (View)result :
                            result==parent && parent.getChildCount()==before+1 ? parent.getChildAt(before) : null;
                        if(root instanceof ViewGroup && LINE.equals(root.getContext().getPackageName())){
                            int[] ids=targets(root,layout);
                            if(ids.length>0){
                                apply(root,ids);
                                root.post(()->apply(root,ids));
                            }
                        }
                    }catch(RuntimeException | LinkageError ignored){}
                }
                return result;
            });
            installed=true;
        }catch(Throwable unavailable){return;}
        // LINE's settings fragment may set its backgrounds again in onViewCreated.
        try{
            ClassLoader cl=param.classLoader;
            Class<?> spec=Array.newInstance(Class.forName("ul6.i",false,cl),0).getClass();
            Method set=Class.forName("wl6.g",false,cl).getDeclaredMethod("g",View.class,spec);
            if(set.getReturnType()!=boolean.class)return;
            Knot.module.hook(set).intercept(chain->{
                Object result=chain.proceed();
                try{
                    View root=(View)chain.getArg(0);
                    if(root!=null && root.getId()==ROOT)apply(root,SETTINGS_IDS);
                }catch(RuntimeException | LinkageError ignored){}
                return result;
            });
        }catch(Throwable unavailable){}
    }
}
