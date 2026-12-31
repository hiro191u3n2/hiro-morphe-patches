package app.zipper.knot.hooks;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.StateListDrawable;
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
    // These IDs are scoped to LINE 26.20.0. The directory root uses a generic ID,
    // so only the two verified directory row layouts can opt into selector handling.
    private static final int HEADER=0x7f0b1019, BOTTOM=0x7f0b0352, COMPOSER=0x7f0b0686;
    private static final int SCHEDULED=0x7f0b1456, DIRECTORY=0x7f0e03c7, DIRECTORY_OLD=0x7f0e0309;
    private static final int GREY=0xff111111, BLACK=0xff000000;

    // The clock sits above a separate status strip inside ChatHistoryHeader.
    // Other screens use the same strip ID, so never match the strip alone.
    private static final int ROOM=0x7f0e012c, CHAT_HEADER=0x7f0b067e, STATUS=0x7f0b205a;
    private static final String STRIP="jp.naver.line.android.common.view.header.BottomAlignedImageView";

    // The two backgroundColor animators can rewrite even an initially black
    // strip. View.setBackgroundColor reuses a mutable ColorDrawable. Filter
    // only this private instance, keeping both animator lifecycles intact.
    private static final class ChatStatusColor extends ColorDrawable {
        ChatStatusColor(){super(BLACK);}
        @Override public void setColor(int value){
            super.setColor(value==GREY && enabled() ? BLACK : value);
        }
    }
    private static void correctChatStatus(View header){
        if(header==null || header.getId()!=CHAT_HEADER || !(header instanceof ViewGroup))return;
        View bar=header.findViewById(STATUS);
        if(bar==null || !STRIP.equals(bar.getClass().getName()) || bar.getBackgroundTintList()!=null)return;
        Drawable d=bar.getBackground();
        if(d==null || d.isStateful() || d.getColorFilter()!=null)return;
        if(d instanceof ChatStatusColor){
            if(((ChatStatusColor)d).getColor()==GREY)((ChatStatusColor)d).setColor(BLACK);
        }else if(d.getClass()==ColorDrawable.class){
            int value=((ColorDrawable)d).getColor();
            if(value==GREY || value==BLACK)bar.setBackground(new ChatStatusColor());
        }
    }
    private static void installChat(ClassLoader cl){
        // Final chat-specific paint. This also covers later header changes.
        try{
            Method bind=Class.forName("bn1.q",false,cl).getDeclaredMethod("a",
                    Class.forName("jp.naver.line.android.activity.chathistory.ChatHistoryActivity",false,cl),
                    Class.forName("la1.c",false,cl),Class.forName("pc1.b",false,cl),
                    Class.forName("com.linecorp.line.chat.ui.impl.header.a",false,cl),
                    Class.forName("ol6.b",false,cl));
            if(bind.getReturnType()==void.class)Knot.module.hook(bind).intercept(chain->{
                Object result=chain.proceed();
                try{
                    if(enabled()){
                        android.app.Activity room=(android.app.Activity)chain.getArg(0);
                        if(room!=null)correctChatStatus(room.findViewById(CHAT_HEADER));
                    }
                }catch(RuntimeException | LinkageError ignored){}
                return result;
            });
        }catch(Throwable unavailable){}
        // Shared header binding may run before the activity has attached its
        // view hierarchy. Read only its own header, never retain an Activity.
        try{
            Class<?> painter=Class.forName("of8.g",false,cl);
            Method paint=painter.getDeclaredMethod("d",boolean.class);
            java.lang.reflect.Field header=painter.getDeclaredField("a");
            header.setAccessible(true);
            if(paint.getReturnType()==void.class && View.class.isAssignableFrom(header.getType()))
                Knot.module.hook(paint).intercept(chain->{
                    Object result=chain.proceed();
                    try{
                        if(enabled())correctChatStatus((View)header.get(chain.getThisObject()));
                    }catch(IllegalAccessException | RuntimeException | LinkageError ignored){}
                    return result;
                });
        }catch(Throwable unavailable){}
    }
    private static boolean flat(Drawable d){
        return d!=null && d.getClass()==ColorDrawable.class && !d.isStateful()
                && d.getColorFilter()==null && ((ColorDrawable)d).getColor()==GREY;
    }

    // This is the background of bnb_background_image, never its content. The stock
    // dark asset has a transparent upper band, then a shadow and an opaque base.
    private static boolean darkBar(Bitmap bitmap){
        if(bitmap==null || bitmap.isRecycled())return false;
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        if(w<12 || h<6 || w<4L*h || w>6L*h || (long)w*h>4000000L)return false;
        boolean hardware=android.os.Build.VERSION.SDK_INT>=26 && bitmap.getConfig()==Bitmap.Config.HARDWARE;
        Bitmap pixels=hardware ? bitmap.copy(Bitmap.Config.ARGB_8888,false) : bitmap;
        if(pixels==null)return false;
        try{
            if((pixels.getPixel(w/2,0)>>>24)!=0)return false;
            for(int i=1;i<=3;i++){
                int c=pixels.getPixel(w*i/4,h*3/4);
                if((c>>>24)!=255)return false;
                for(int shift=0;shift<=16;shift+=8)
                    if(Math.abs(((c>>>shift)&255)-17)>2)return false;
            }
            return true;
        }finally{
            if(hardware && pixels!=bitmap)pixels.recycle();
        }
    }
    private static void correct(View v) {
        if(v==null || v.getBackgroundTintList()!=null)return;
        int id=v.getId();
        boolean bar=id==BOTTOM && v instanceof android.widget.ImageView;
        if(!(v instanceof ViewGroup) && !(id==HEADER && v.getClass()==View.class) && !bar)return;
        Drawable d=v.getBackground();
        if(flat(d)){
            v.setBackgroundColor(BLACK);
        }else if(bar && d instanceof BitmapDrawable && d.getColorFilter()==null &&
                darkBar(((BitmapDrawable)d).getBitmap())){
            d.mutate().setColorFilter(BLACK,android.graphics.PorterDuff.Mode.SRC_IN);
        }
    }
    private static void correctDirectory(View v){
        if(!(v instanceof ViewGroup) || v.getBackgroundTintList()!=null)return;
        Drawable d=v.getBackground();
        if(flat(d)){correct(v);return;}
        if(!(d instanceof StateListDrawable) || d.getColorFilter()!=null ||
                android.os.Build.VERSION.SDK_INT<29)return;
        StateListDrawable selector=(StateListDrawable)d;
        for(int i=0;i<selector.getStateCount();i++){
            if(selector.getStateSet(i).length!=0)continue;
            if(!flat(selector.getStateDrawable(i)))return;
            // Leave pressed, selected, disabled and hover colors and their order intact.
            selector.mutate();
            Drawable normal=selector.getStateDrawable(i);
            if(flat(normal)){
                ((ColorDrawable)normal).setColor(BLACK);
                selector.invalidateSelf();
            }
            return;
        }
    }
    private static void apply(View root,int[] ids,int layout){
        try{
            if(!enabled() || root==null)return;
            if(layout==ROOM)correctChatStatus(root.findViewById(CHAT_HEADER));
            for(int id:ids){
                View v=id==0 ? root : root.findViewById(id);
                if(id==0 && (layout==DIRECTORY || layout==DIRECTORY_OLD))correctDirectory(v);
                else correct(v);
            }
        }catch(RuntimeException | LinkageError ignored){}
    }
    private static int[] include(int layout,int[] ids){
        // LayoutInflater resolves <include> internally without a second inflate(int,...) call.
        int extra;
        switch(layout){
            case 0x7f0e03a9: case 0x7f0e03a7: extra=HEADER;break;
            case 0x7f0e00b1: case 0x7f0e00b0: extra=BOTTOM;break;
            case 0x7f0e012c: case 0x7f0e0062: extra=COMPOSER;break;
            case 0x7f0e01c2: extra=SCHEDULED;break;
            case 0x7f0e012d: case DIRECTORY: case DIRECTORY_OLD: extra=0;break;
            default:return ids;
        }
        for(int id:ids)if(id==extra)return ids;
        int[] result=Arrays.copyOf(ids,ids.length+1);
        result[ids.length]=extra;
        return result;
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
            result=include(layout,result);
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
                                final int source=layout;
                                apply(root,ids,source);
                                root.post(()->apply(root,ids,source));
                            }
                        }
                    }catch(RuntimeException | LinkageError ignored){}
                }
                return result;
            });
            installed=true;
        }catch(Throwable unavailable){return;}
        installChat(param.classLoader);
        // LINE can replace the bar image and the header after inflation on tab/theme changes.
        try{
            ClassLoader cl=param.classLoader;
            Method paint=Class.forName("wl6.g",false,cl).getDeclaredMethod("e",
                    View.class,java.util.Set.class,Class.forName("ul6.f",false,cl));
            if(paint.getReturnType()==boolean.class)Knot.module.hook(paint).intercept(chain->{
                Object result=chain.proceed();
                try{
                    View v=(View)chain.getArg(0);
                    if(v!=null){
                        int id=v.getId();
                        if((id==BOTTOM || id==HEADER || id==COMPOSER || id==SCHEDULED) && enabled())correct(v);
                    }
                }catch(RuntimeException | LinkageError ignored){}
                return result;
            });
        }catch(Throwable unavailable){}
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
                    if(root!=null && root.getId()==ROOT)apply(root,SETTINGS_IDS,SETTINGS);
                }catch(RuntimeException | LinkageError ignored){}
                return result;
            });
        }catch(Throwable unavailable){}
    }
}
