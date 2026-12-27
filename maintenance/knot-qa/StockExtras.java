package app.zipper.knot;

import android.hardware.*;
import android.os.Build;
import android.view.*;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Local helpers used by the optional v3.3.1 performance patch. */
public final class StockExtras {
    private StockExtras() {}

    // Only used inside Reflect's read-only method walks. Avoid pinning entire class loaders.
    private static final class Reflection {
        static final Map<Class<?>,WeakReference<Method[]>> classes=new WeakHashMap<>();
    }
    public static Method[] declared(Class<?> type){
        synchronized(Reflection.classes){
            WeakReference<Method[]> ref=Reflection.classes.get(type);
            Method[] cached=ref==null?null:ref.get();
            if(cached!=null)return cached;
        }
        Method[] methods=type.getDeclaredMethods();
        synchronized(Reflection.classes){
            if(Reflection.classes.size()>=96&&!Reflection.classes.containsKey(type)){
                // Prefer expired snapshots. Keep the other live weak entries.
                Iterator<WeakReference<Method[]>> values=Reflection.classes.values().iterator();
                while(values.hasNext())if(values.next().get()==null)values.remove();
                if(Reflection.classes.size()>=96){
                    values=Reflection.classes.values().iterator();
                    if(values.hasNext()){values.next();values.remove();}
                }
            }
            Reflection.classes.put(type,new WeakReference<>(methods));
        }
        return methods;
    }

    // Keep positions, not the option objects. A refreshed slot must return its current item.
    private static final class Index {
        final WeakReference<KnotConfig$Item[]> source;
        final Map<String,Integer> positions;
        Index(KnotConfig$Item[] items){
            source=new WeakReference<>(items);
            positions=new HashMap<>(items.length*4/3+1);
            for(int n=0;n<items.length;n++){
                KnotConfig$Item item=items[n];
                if(item!=null)positions.putIfAbsent(item.key,n);
            }
        }
    }
    private static volatile Index recent;
    public static KnotConfig$Item find(KnotConfig config,String key){
        KnotConfig$Item[] items=config.items;
        if(items==null||key==null)return null;
        Index i=recent;
        if(i==null||i.source.get()!=items){i=new Index(items);recent=i;}
        Integer position=i.positions.get(key);
        if(position==null)return null; // stock find() handles misses
        KnotConfig$Item value=items[position];
        if(value!=null&&key.equals(value.key))return value;
        // Reordering invalidates this snapshot. Let the caller scan on this lookup.
        if(recent==i)recent=null;
        return null;
    }

    // Preserve a separate snapshot for rollback. Delegate unusual JSON types to the original round trip.
    public static JSONObject snapshot(JSONObject source)throws JSONException{
        JSONObject copy=new JSONObject();
        for(Iterator<String> it=source.keys();it.hasNext();){
            String key=it.next();
            Object val=source.get(key);
            if(!(val instanceof Boolean||val instanceof String||val instanceof Integer||val instanceof Long))
                return new JSONObject(source.toString());
            copy.put(key,val);
        }
        return copy;
    }
    private static final class UnicodeClock {
        static final Pattern hhmm=Pattern.compile("\\d{1,2}:\\d{2}");
    }
    private static final class Time {
        static final String[] suffixes=new String[60];
        static {
            for(int i=0;i<60;i++)suffixes[i]=i<10?":0"+i:":"+i;
        }
    }
    private static int clockEnd(String s){
        // Match the end of the first H:mm or HH:mm. The original expression
        // also accepts the trailing digits in a longer numeric prefix.
        for(int i=1;i+2<s.length();i++){
            if(s.charAt(i)!=':')continue;
            int a=s.charAt(i-1),b=s.charAt(i+1),c=s.charAt(i+2);
            if((a|b|c)>127){
                Matcher m=UnicodeClock.hhmm.matcher(s);
                return m.find()?m.end():-1;
            }
            if(a>='0'&&a<='9'&&b>='0'&&b<='9'&&c>='0'&&c<='9')return i+3;
        }
        return -1;
    }
    public static String seconds(String base,long millis){
        if(base==null||base.isEmpty())return null;
        int end=clockEnd(base);
        if(end<0)return null;
        // A recycled or explicitly refreshed timestamp may already include seconds.
        // Let setText keep the original CharSequence, including any attached spans.
        if(base.length()>=end+3&&base.charAt(end)==':'&&Character.isDigit(base.charAt(end+1))
                &&Character.isDigit(base.charAt(end+2)))return null;
        // Include historical offsets that were not multiples of a minute.
        long local=(millis%60000L)+TimeZone.getDefault().getOffset(millis);
        int second=(int)Math.floorMod(local,60000L)/1000;
        if(end==base.length())return base+Time.suffixes[second];
        return new StringBuilder(base.length()+3).append(base,0,end)
                .append(Time.suffixes[second]).append(base,end,base.length()).toString();
    }
    public static void fontPadding(TextView v,boolean on){
        if(v.getIncludeFontPadding()!=on)v.setIncludeFontPadding(on);
    }
    public static void padding(TextView v,int l,int t,int r,int b){
        if(v.isPaddingRelative()||v.getPaddingLeft()!=l||v.getPaddingTop()!=t||v.getPaddingRight()!=r||v.getPaddingBottom()!=b)
            v.setPadding(l,t,r,b);
    }
    public static Object spacing(Object target,String method,Object[] args){
        if(Build.VERSION.SDK_INT>=28&&target instanceof TextView&&"setFallbackLineSpacing".equals(method)
                &&args!=null&&args.length==1&&Boolean.FALSE.equals(args[0])){
            TextView v=(TextView)target;
            if(v.isFallbackLineSpacing())v.setFallbackLineSpacing(false);
            return null;
        }
        return Reflect.callMethod(target,method,args);
    }
    public static void width(View view,ViewGroup.LayoutParams params,int desired){
        if(params.width!=desired){params.width=desired;view.setLayoutParams(params);}
    }
    public static void visibility(View v,int value){if(v.getVisibility()!=value)v.setVisibility(value);}
    public static void translation(View v,float y){if(v.getTranslationY()!=y)v.setTranslationY(y);}

    // Only the DebugMenu listener uses these calls. Failed registrations are always retried.
    private static final class Debug {
        static SensorManager manager;
        static Sensor sensor;
        static SensorEventListener listener;
        static int period;
    }
    public static boolean register(SensorManager sm,SensorEventListener listener,Sensor sensor,int period){
        synchronized(Debug.class){
            if(sm==Debug.manager&&listener==Debug.listener&&sensor==Debug.sensor&&period==Debug.period)return true;
            if(!sm.registerListener(listener,sensor,period))return false;
            Debug.manager=sm;Debug.listener=listener;Debug.sensor=sensor;Debug.period=period;
            return true;
        }
    }
    public static void unregister(SensorManager sm,SensorEventListener listener){
        synchronized(Debug.class){
            if(Debug.manager==null)return;
            sm.unregisterListener(listener);
            if(sm==Debug.manager&&listener==Debug.listener){
                Debug.manager=null;Debug.sensor=null;Debug.listener=null;
            }
        }
    }
}
