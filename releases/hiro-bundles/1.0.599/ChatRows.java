package app.zipper.knot;
import android.graphics.Rect;
import android.view.*;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;

/** One set of LINE hooks and one pre-draw callback for either or both optional indicators. */
final class ChatRows {
    interface Layer {
        void bind(View row,String id);
        void placed(String id,Object coords);
        void position();
    }
    static final Layer[] layers=new Layer[2];
    private static final WeakReference<View>[] hosts=new WeakReference[2];
    private static boolean wired;
    // FIFO jobs and a single worker, including on idle retirement and restart.
    static final class Serial extends java.util.concurrent.ThreadPoolExecutor {
        Serial(String name){
            super(1,1,45,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.LinkedBlockingQueue<>(),
                job->new Thread(()->{
                    try{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);}catch(Exception ignored){}
                    job.run();
                },name));
            allowCoreThreadTimeOut(true);
        }
    }
    // Identity semantics are required. Compose may reuse an object or override equals().
    static final class Index<T> {
        private static final class Key extends WeakReference<Object> {
            final int hash;
            Key(Object c){super(c);hash=System.identityHashCode(c);}
            public int hashCode(){return hash;}
            public boolean equals(Object o){
                if(this==o)return true;
                Object mine=get();
                return mine!=null&&(o instanceof Key?mine==((Key)o).get():o instanceof Probe&&mine==((Probe)o).value);
            }
        }
        final Map<Key,T> byCoordinate=new HashMap<>();
        final IdentityHashMap<T,Key> byEntry=new IdentityHashMap<>();
        // The UI owns the row index. A lookup never inserts its temporary key.
        // Avoid a fresh weak reference per rebind, even on misses.
        private static final class Probe {
            Object value;
            public int hashCode(){return System.identityHashCode(value);}
            public boolean equals(Object o){
                return this==o || (value!=null && o instanceof Key && value==((Key)o).get());
            }
        }
        private final Probe probe=new Probe();
        T get(Object c){
            if(c==null)return null;
            synchronized(probe){
                probe.value=c;
                try{return byCoordinate.get(probe);}
                finally{probe.value=null;}
            }
        }
        void put(Object c,T m){
            forget(m);
            Key key=new Key(c);
            T previous=byCoordinate.put(key,m);
            if(previous!=null)byEntry.remove(previous);
            byEntry.put(m,key);
        }
        void forget(T m){Key key=byEntry.remove(m);if(key!=null)byCoordinate.remove(key);}
        void clear(){byCoordinate.clear();byEntry.clear();}
    }
    // Overlay state lives in each layer. Size and visibility calculations are shared.
    static final class Placement {
        long pos,size;
        float scale;
        boolean same(Geometry g){
            if(pos==g.pos&&size==g.dimensions&&scale==g.scale)return true;
            pos=g.pos;size=g.dimensions;scale=g.scale;return false;
        }
    }
    private static final boolean[] wanted=new boolean[2];
    private static WeakReference<View> drawing=new WeakReference<>(null);
    // A hidden, attached classic row may become visible again without a bind
    // callback. Observe structural changes only while such rows are dormant.
    private static final boolean[] dormant=new boolean[2];
    private static WeakReference<View> wakeRoot=new WeakReference<>(null);
    private static final ViewTreeObserver.OnGlobalLayoutListener wake=()->dispatch(true);
    private static boolean listening;
    private static final ArrayList<Runnable> cleaners=new ArrayList<>(2);
    static synchronized void memory(android.app.Application app,Runnable clean){
        if(app==null)return;
        cleaners.add(clean);
        if(listening)return;
        app.registerComponentCallbacks(new android.content.ComponentCallbacks2(){
            public void onConfigurationChanged(android.content.res.Configuration cfg){}
            public void onLowMemory(){trim();}
            public void onTrimMemory(int level){if(level>=TRIM_MEMORY_RUNNING_LOW)trim();}
        });
        listening=true;
    }
    static synchronized void trim(){
        callbacks.clear();
        if(depth==0){pool.clear();measured.clear();bounds.clear();framePool.clear();}
        for(Runnable r:cleaners)try{r.run();}catch(Throwable ignored){}
    }
    private static final ViewTreeObserver.OnPreDrawListener frame=()->{dispatch();return true;};
    private static final IdentityHashMap<Object,Geometry> measured=new IdentityHashMap<>();
    private static final ArrayList<Geometry> pool=new ArrayList<>();
    private static int depth;
    private static final Geometry scratch=new Geometry();
    // Reuse the resolved avatar across ordinary frames. Resample both layers
    // together after layout, or immediately if the avatar moved in-place.
    private static int layoutEpoch;
    private static final ViewTreeObserver.OnGlobalLayoutListener resized=()->layoutEpoch++;
    static final class Anchor {
        WeakReference<View> target;
        int epoch,left,top,width,height,rowHeight;
        final int[] current=new int[2],origin=new int[2];
        boolean shown;
        void offset(View row,View icon){
            icon.getLocationInWindow(current);
            row.getLocationInWindow(origin);
            current[0]-=origin[0];current[1]-=origin[1];
        }
        boolean changed(View row){
            if(epoch!=layoutEpoch||rowHeight!=row.getHeight())return true;
            if(target==null)return false;
            View icon=target.get();
            if(icon==null||!icon.isAttachedToWindow()||icon.isShown()!=shown||icon.getWidth()!=width||icon.getHeight()!=height)return true;
            offset(row,icon);
            return current[0]!=left||current[1]!=top;
        }
        void sample(View row,Geometry g){
            epoch=layoutEpoch;
            rowHeight=row.getHeight();
            target=g.found?g.target:null;
            View icon=target==null?null:target.get();
            if(icon!=null){
                offset(row,icon);left=current[0];top=current[1];width=icon.getWidth();height=icon.getHeight();
                shown=icon.isShown();g.avatar.offsetTo(left,top);
            }
        }
    }
    // The Android overlay belongs to the window. Compose clips the row itself,
    // not that overlay. Read the list/viewport bounds anew each drawing pass.
    // Coordinate method names are obfuscated in LINE. Both parent accessors have
    // the LayoutCoordinates -> LayoutCoordinates signature.
    private static Class<?> coordinateType;
    private static Method[] parentMethods=new Method[0];
    private static final IdentityHashMap<Object,Frame> bounds=new IdentityHashMap<>();
    private static final ArrayList<Frame> framePool=new ArrayList<>();
    // Reflection otherwise boxes a 0L argument and builds new argument arrays
    // for every coordinate and parent on every frame.
    private static final Object[] ORIGIN={0L}, EMPTY_ARGS={};
    private static View insetHost;
    private static int insetTop,insetBottom;
    // Each parent accessor describes a separate path. Keep only the last
    // complete intersection per path and per dispatch. Never reuse partial
    // walks, or a clip from a differently sized row or remaining depth.
    static final class Clip {
        Object key;
        int rowHeight,level;
        float left,top,right,bottom;
        void apply(Geometry g){
            if(left>g.clipLeft)g.clipLeft=left;
            if(top>g.clipTop)g.clipTop=top;
            if(right<g.clipRight)g.clipRight=right;
            if(bottom<g.clipBottom)g.clipBottom=bottom;
        }
    }
    private static final Clip[] clips={new Clip(),new Clip()};
    static final class Frame {
        float x,y,r,b;
        boolean valid(){return Float.isFinite(x)&&Float.isFinite(y)&&r>x&&b>y;}
        void read(Object node) throws Exception{
            long pos=(Long)localToWindow.invoke(node,ORIGIN);
            long dim=(Long)size.invoke(node,EMPTY_ARGS);
            x=Float.intBitsToFloat((int)(pos>>>32));y=Float.intBitsToFloat((int)pos);
            r=x+(int)(dim>>>32);b=y+(int)dim;
        }
    }
    private static Frame frameOf(Object node)throws Exception{
        Frame f=bounds.get(node);
        if(f!=null)return f;
        if(depth==0||bounds.size()>=64){f=new Frame();f.read(node);return f;}
        int n=bounds.size();
        if(framePool.size()==n)framePool.add(new Frame());
        f=framePool.get(n);f.read(node);bounds.put(node,f);return f;
    }
    private static void viewport(Geometry g,Object node,Method source){
        g.clipLeft=g.clipTop=Float.NEGATIVE_INFINITY;
        g.clipRight=g.clipBottom=Float.POSITIVE_INFINITY;
        g.invalidParent=false;
        if(source!=localToWindow)return;
        Class<?> type=source.getDeclaringClass();
        if(coordinateType!=type){
            clips[0].key=clips[1].key=null;
            coordinateType=type;
            ArrayList<Method> accessors=new ArrayList<>();
            try{for(Method m:type.getMethods()){
                if(m.getParameterCount()==0&&m.getReturnType()==type&&!Modifier.isStatic(m.getModifiers())){
                    m.setAccessible(true);accessors.add(m);
                }
            }}catch(Throwable ignored){}
            parentMethods=accessors.toArray(new Method[0]);
        }
        for(int i=0;i<parentMethods.length;i++){
            try{walk(g,node,parentMethods[i],i<clips.length&&depth>0?clips[i]:null);}
            catch(InvocationTargetException detached){g.invalidParent=true;}
            catch(Exception unavailable){}
            if(g.invalidParent)return;
        }
    }
    // Usually only the row and its wrapper precede the same scrolling list.
    private static void walk(Geometry g,Object node,Method parent,Clip memo)throws Exception{
        Object child=node;
        int h=(int)g.dimensions;
        for(int k=0;k<24;k++){
            Object next=parent.invoke(child,EMPTY_ARGS);
            if(next==null||child==next||node==next)return;
            if(memo!=null&&memo.key==next&&memo.rowHeight==h&&memo.level==k){
                memo.apply(g);return;
            }
            Frame f=frameOf(next);
            if(!f.valid()){g.invalidParent=true;return;}
            if(f.b-f.y>h+1){
                tail(g,node,parent,memo,next,k,f,h);return;
            }
            // A viewport may shrink to one row or less. Keep a wrapper local
            // to this row so the shared memo still starts at a common parent.
            if(f.x>g.clipLeft)g.clipLeft=f.x;
            if(f.y>g.clipTop)g.clipTop=f.y;
            if(f.r<g.clipRight)g.clipRight=f.r;
            if(f.b<g.clipBottom)g.clipBottom=f.b;
            child=next;
        }
    }
    private static void tail(Geometry g,Object node,Method parent,Clip memo,Object first,int level,Frame f,int h)throws Exception{
        Clip c=memo==null?new Clip():memo;
        c.key=null;
        c.left=f.x;c.top=f.y;c.right=f.r;c.bottom=f.b;
        Object child=first;
        try{
            for(int k=level+1;k<24;k++){
                Object next=parent.invoke(child,EMPTY_ARGS);
                if(next==null){c.rowHeight=h;c.level=level;c.key=first;return;}
                if(child==next||node==next)return;
                f=frameOf(next);
                if(!f.valid()){g.invalidParent=true;return;}
                if(f.x>c.left)c.left=f.x;
                if(f.y>c.top)c.top=f.y;
                if(f.r<c.right)c.right=f.r;
                if(f.b<c.bottom)c.bottom=f.b;
                child=next;
            }
        }finally{c.apply(g);}
    }
    static final class Geometry {
        float clipLeft,clipTop,clipRight,clipBottom;
        boolean invalidParent;
        float l,t,r,b;
        boolean contains(int x,int y,int radius){
            return x-radius>=l&&x+radius<=r&&y-radius>=t&&y+radius<=b;
        }
        WeakReference<View> target;
        final Rect avatar=new Rect();
        boolean found;
        long pos,dimensions;
        float left,top,diameter,scale;
        int frameWidth,frameHeight,status;
        // -1 = detached, 1 = outside the list's clipping area, 2 = in the list.
        int measure(View v){
            int vw=v.getWidth(),vh=v.getHeight();
            float s=v.getResources().getDisplayMetrics().density;
            if(status!=0&&frameWidth==vw&&frameHeight==vh&&s==scale)return status;
            frameWidth=vw;frameHeight=vh;scale=s;
            int w=(int)(dimensions>>>32),h=(int)dimensions;
            float x=Float.intBitsToFloat((int)(pos>>>32)),y=Float.intBitsToFloat((int)pos);
            if(!Float.isFinite(x)||!Float.isFinite(y)||w<160*s||h<42*s||h>145*s||y+h<=0||y>=vh||x+w<0||x>=vw)return status=-1;
            if(invalidParent)return status=1;
            if(depth==0||insetHost!=v){
                android.view.WindowInsets win=v.getRootWindowInsets();
                insetTop=win==null?0:win.getSystemWindowInsetTop();
                insetBottom=win==null?0:win.getSystemWindowInsetBottom();
                insetHost=depth==0?null:v;
            }
            int upper=insetTop,lower=insetBottom;
            l=Math.max(0,Math.max(x,clipLeft));r=Math.min(vw,Math.min(x+w,clipRight));
            t=Math.max(y,Math.max(clipTop,upper+48*s));
            b=Math.min(y+h,Math.min(clipBottom,vh-lower-54*s));
            if(l>=r||t>=b)return status=1;
            diameter=Math.min(56*s,Math.max(40*s,h-18*s));
            left=x+12*s;top=y+(h-diameter)*0.5f;
            return status=2;
        }
    }
    private static Geometry take(){
        if(depth==0)return scratch;
        int index=measured.size();
        if(index>=64)return new Geometry();
        if(index==pool.size())pool.add(new Geometry());
        return pool.get(index);
    }
    static Geometry geometry(Object c,Method pos,Method dim) throws Exception {
        Geometry g=measured.get(c);
        if(g==null){
            g=take();g.status=0;g.pos=(Long)pos.invoke(c,ORIGIN);g.dimensions=(Long)dim.invoke(c,EMPTY_ARGS);
            viewport(g,c,pos);
            if(depth>0)measured.put(c,g);
        }
        return g;
    }
    static Rect picture(View row,float scale,Anchor snapshot){
        Geometry g=measured.get(row);
        if(g==null){
            g=take();
            g.found=avatar(row,row,scale,g.avatar,0,g);
            if(depth>0)measured.put(row,g);
        }
        snapshot.sample(row,g);
        return g.found?g.avatar:null;
    }
    static void begin(){depth++;}
    static void end(){
        if(--depth!=0)return;
        insetHost=null;
        clips[0].key=clips[1].key=null;
        if(!measured.isEmpty())measured.clear();
        if(!bounds.isEmpty())bounds.clear();
    }
    // A recycled layout may change contact while its original window is paused.
    // Only touch the snapshot owning that exact object. Never retain a view strongly.
    static boolean rebindPaused(Map<View,Map<WeakReference<Object>,String>> windows,
                                String id,Object coords){
        if(windows.isEmpty())return false;
        for(Map<WeakReference<Object>,String> rows:windows.values()){
            for(Iterator<WeakReference<Object>> it=rows.keySet().iterator();it.hasNext();){
                WeakReference<Object> ref=it.next();
                Object value=ref.get();
                if(value==null)it.remove();
                else if(value==coords){
                    it.remove();
                    rows.put(ref,direct(id)?id:null);
                    return true;
                }
            }
        }
        return false;
    }
    static void dispatch(){dispatch(false);}
    private static void dispatch(boolean layout){
        begin();
        try{
            for(int i=0;i<layers.length;i++)if((wanted[i]||(layout&&dormant[i]))&&layers[i]!=null&&host(i)!=null)
                try{layers[i].position();}catch(Throwable ignored){}
        }finally{end();}
    }
    static void placed(String id,Object coords){
        begin();
        try{for(Layer l:layers)if(l!=null)try{l.placed(id,coords);}catch(Throwable ignored){}}
        finally{end();}
    }
    static void bind(View row,String id){
        begin();
        try{for(Layer l:layers)if(l!=null)try{l.bind(row,id);}catch(Throwable ignored){}}
        finally{end();}
    }
    static View host(int i){return hosts[i]==null?null:hosts[i].get();}
    private static void updateListener(){
        View prior=drawing.get(),next=wanted[0]?host(0):null;
        if(next==null&&wanted[1])next=host(1);
        if(prior==next)return;
        if(prior!=null&&prior.getViewTreeObserver().isAlive()){
            prior.getViewTreeObserver().removeOnPreDrawListener(frame);
            prior.getViewTreeObserver().removeOnGlobalLayoutListener(resized);
        }
        drawing=new WeakReference<>(next);
        if(next!=null){
            next.getViewTreeObserver().addOnGlobalLayoutListener(resized);
            next.getViewTreeObserver().addOnPreDrawListener(frame);
        }
    }
    static void hidden(int index,boolean value){
        if(dormant[index]==value)return;
        dormant[index]=value;
        View prior=wakeRoot.get(),next=dormant[0]?host(0):null;
        if(next==null&&dormant[1])next=host(1);
        if(prior==next)return;
        if(prior!=null&&prior.getViewTreeObserver().isAlive())
            prior.getViewTreeObserver().removeOnGlobalLayoutListener(wake);
        wakeRoot=new WeakReference<>(next);
        if(next!=null)next.getViewTreeObserver().addOnGlobalLayoutListener(wake);
    }
    static void need(int index,boolean value){
        if(wanted[index]==value)return;
        wanted[index]=value;updateListener();
    }
    static void watch(int i,View root){
        if(host(i)==root&&root!=null)return;
        hidden(i,false);
        hosts[i]=root==null?null:new WeakReference<>(root);
        wanted[i]=false;updateListener();
        if(root==null&&host(1-i)==null){synchronized(ChatRows.class){callbacks.clear();}if(depth==0){pool.clear();framePool.clear();}}
    }
    static boolean direct(String id){
        if(id==null||id.length()!=33||id.charAt(0)!='u')return false;
        for(int i=1;i<33;i++)if(id.charAt(i)>127||Character.digit(id.charAt(i),16)<0)return false;
        return true;
    }
    static final ThreadLocal<String> binding=new ThreadLocal<>();
    static final LinkedHashMap<String,Object> callbacks=new LinkedHashMap<String,Object>(32,0.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,Object> e){return size()>96;}
    };
    static Method global,localToWindow,size;
    static Class<?> callbackType;
    static Object unit;
    static int modifierPos;
    static synchronized void install(ClassLoader cl,LineVersion$Config cfg,int slot,Layer layer){
        layers[slot]=layer;
        if(wired)return;
        wired=true;
        try{compose(cl,cfg.permanentHideChat,cfg.compose,cfg.kotlin);}catch(Throwable e){Knot.log("Knot: chat row Compose unavailable "+e.getClass().getSimpleName());}
        try{legacy(cl,cfg.permanentHideChat,cfg.androidx);}catch(Throwable e){Knot.log("Knot: chat row classic unavailable "+e.getClass().getSimpleName());}
    }
    static void compose(ClassLoader cl,LineVersion$Config$PermanentHideChat c,LineVersion$Config$Compose a,LineVersion$Config$Kotlin k)throws Throwable{
        if(c.chatTabItemClass.isEmpty())return;
        Class<?> rc=Reflect.findClass(c.chatTabRowClass,cl);
        Method key=Reflect.findMethodExact(rc,c.methodChatTabRowKey);
        Class<?> coord=Reflect.findClass(a.layoutCoordinatesClass,cl);
        localToWindow=Reflect.findMethodExact(coord,a.methodLocalToWindow,long.class);
        size=Reflect.findMethodExact(coord,a.methodCoordinatesSize);
        unit=Reflect.getStaticObjectField(Reflect.findClass(k.unitClass,cl),k.fieldUnitInstance);
        Class<?> modifier=null;
        for(Method m:(List<Method>)Reflect.findMethodsByName(c.alphaModifierClass,cl,c.methodAlphaModifier)){
            if(m.getParameterCount()==2&&m.getParameterTypes()[1]==float.class){modifier=m.getParameterTypes()[0];break;}
        }
        if(modifier==null)return;
        for(Method m:(List<Method>)Reflect.findMethodsByName(a.onGloballyPositionedClass,cl,a.methodOnGloballyPositioned)){
            int i=Reflect.paramIndex(m,modifier);
            if(i<0||m.getParameterCount()!=2||!m.getParameterTypes()[1-i].isInterface())continue;
            global=m;global.setAccessible(true);modifierPos=i;callbackType=m.getParameterTypes()[1-i];break;
        }
        if(global==null)return;
        for(Method m:(List<Method>)Reflect.findMethodsByName(c.chatTabItemClass,cl,c.methodChatTabItem)){
            int index=Reflect.paramIndex(m,rc);if(index<0)continue;
            Knot.module.hook(m).intercept(chain->{
                String last=binding.get(),mid=null;
                try{mid=(String)key.invoke(chain.getArg(index));}catch(Throwable ignored){}
                binding.set(direct(mid)?mid:"");
                try{return chain.proceed();}finally{if(last==null)binding.remove();else binding.set(last);}
            });break;
        }
        for(Method m:(List<Method>)Reflect.findMethodsByName(c.chatTabRowLayoutClass,cl,c.methodChatTabRowLayout)){
            int index=Reflect.paramIndex(m,modifier);if(index<0)continue;
            Knot.module.hook(m).intercept(chain->{
                Object[] next=null;
                String mid=binding.get();
                if(mid!=null)try{
                    Object prev=chain.getArg(index);
                    if(prev!=null){
                        Object cb=callback(mid);
                        Object patched=modifierPos==0?global.invoke(null,prev,cb):global.invoke(null,cb,prev);
                        if(patched!=null){next=chain.getArgs().toArray();next[index]=patched;}
                    }
                }catch(Throwable ignored){}
                return next==null?chain.proceed():chain.proceed(next);
            });break;
        }
    }
    static synchronized Object callback(String mid){
        Object old=callbacks.get(mid);if(old!=null)return old;
        Object cb=Proxy.newProxyInstance(callbackType.getClassLoader(),new Class<?>[]{callbackType},(proxy,m,args)->{
            switch(m.getName()){
                case "equals":return proxy==args[0];
                case "hashCode":return System.identityHashCode(proxy);
                case "toString":return "KnotChatRowPosition";
                default:try{placed(mid,args[0]);}catch(Throwable ignored){}return unit;
            }
        });
        callbacks.put(mid,cb);
        return cb;
    }
    static void legacy(ClassLoader cl,LineVersion$Config$PermanentHideChat c,LineVersion$Config$Androidx a)throws Throwable{
        if(c.chatListRowBinderClass.isEmpty())return;
        Class<?> item=Reflect.findClass(c.chatListHideItemClass,cl).getDeclaredField(c.chatListHideItemField).getType();
        Class<?> holder=Reflect.findClass(a.viewHolderClass,cl);
        for(Method m:(List<Method>)Reflect.findMethodsByName(c.chatListRowBinderClass,cl,c.methodChatListRowBind)){
            int ii=Reflect.paramIndex(m,item),hi=Reflect.paramIndex(m,holder);
            if(ii<0||hi<0)continue;
            Knot.module.hook(m).intercept(chain->{
                Object result=chain.proceed();
                try{
                    View row=(View)Reflect.getObjectField(chain.getArg(hi),a.viewHolderViewField);
                    String mid=null;
                    try{mid=(String)Reflect.getObjectField(Reflect.callMethod(chain.getArg(ii),c.methodChatListItemInfo),c.chatListItemChatIdField);}catch(Throwable ignored){}
                    bind(row,mid);
                }catch(Throwable ignored){}
                return result;
            });break;
        }
    }
    static boolean avatar(View v,View top,float density,Rect r,int depth){
        return avatar(v,top,density,r,depth,null);
    }
    private static boolean avatar(View v,View top,float density,Rect r,int depth,Geometry target){
        if(depth>7||v.getVisibility()!=View.VISIBLE)return false;
        int w=v.getWidth(),h=v.getHeight();
        if(v!=top&&w>=32*density&&w<=76*density&&Math.abs(w-h)<4*density){
            r.set(0,0,w,h);
            ((ViewGroup)top).offsetDescendantRectToMyCoords(v,r);
            if(r.left>=0&&r.left<=34*density&&(v instanceof ImageView||avatarName(v))){
                if(target!=null&&(target.target==null||target.target.get()!=v))target.target=new WeakReference<>(v);
                return true;
            }
        }
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)if(avatar(g.getChildAt(i),top,density,r,depth+1,target))return true;
        }
        return false;
    }
    static boolean avatarName(View view){
        String name=view.getClass().getName().toLowerCase(Locale.ROOT);
        return name.contains("avatar")||name.contains("thumb")||name.contains("profile");
    }
}
