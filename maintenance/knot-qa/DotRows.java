package app.zipper.knot;
import android.app.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.view.*;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bind only LINE's own chat rows. The dot is a noninteractive drawable; it never changes the row's layout. */
final class DotRows {
    static final WeakHashMap<View,Mark> classic=new WeakHashMap<>();
    static final ChatRows.Index<Mark> byCoord=new ChatRows.Index<>();
    static final Map<String,Mark> modern=new HashMap<>();
    static final WeakHashMap<View,Map<WeakReference<Object>,String>> saved=new WeakHashMap<>();
    static final Map<String,DotStore.State> states=new HashMap<>();
    static volatile int generation;
    static CancellationSignal query;
    static long deadline=Long.MAX_VALUE;
    static boolean initialComplete,retried;
    static boolean running,dirty;
    static long pending;
    static boolean full;
    static final Set<String> changed=new HashSet<>();
    static Set<String> fetching=Collections.emptySet();
    static String owner;
    static boolean retryDue;
    static final Runnable recheck=()->{
        if(!weakRootActive()||initialComplete)return;
        if(running){retryDue=true;return;}
        request(80);
    };
    static final AtomicBoolean posted=new AtomicBoolean();
    static final Runnable fileChange=DotRows::onFileChange;
    static void onFileChange(){
        posted.set(false);
        if(!weakRootActive()||observer==null)return;
        full=true;changed.clear();
        if(running){dirty=true;return;}
        if(pending!=0)ChatDots.main.removeCallbacks(load);
        refresh();
    }
    static WeakReference<View> root=new WeakReference<>(null);
    static volatile FileObserver observer;
    static final Runnable load=DotRows::refresh;
    static final Runnable expiry=()->{deadline=Long.MAX_VALUE;render();};
    static void install(ClassLoader cl,LineVersion$Config cfg){
        ChatRows.memory(ChatDots.app,DotStore::trim);
        ChatRows.install(cl,cfg,0,new ChatRows.Layer(){
            public void bind(View row,String mid){DotRows.bind(row,mid);}
            public void placed(String mid,Object c){DotRows.placed(mid,c);}
            public void position(){DotRows.position();}
        });
    }
    static final class Mark extends Drawable implements View.OnAttachStateChangeListener {
        Paint fill;
        ChatRows.Placement placement;
        ChatRows.Anchor anchor;
        final String mid;
        WeakReference<Object> coord=new WeakReference<>(null);
        WeakReference<View> owner=new WeakReference<>(null);
        int color;
        boolean active,attached;
        Mark(String key){mid=key;}
        public void draw(Canvas c){
            if(color==0)return;
            if(fill==null)fill=new Paint(Paint.ANTI_ALIAS_FLAG);
            Rect r=getBounds();float radius=r.width()/2f;
            fill.setColor(Color.WHITE);c.drawCircle(r.exactCenterX(),r.exactCenterY(),radius,fill);
            fill.setColor(color);c.drawCircle(r.exactCenterX(),r.exactCenterY(),radius*0.75f,fill);
        }
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        public void setAlpha(int alpha){}
        public void setColorFilter(ColorFilter filter){}
        void syncOverlay(){
            View v=owner.get();
            boolean show=active&&color!=0&&v!=null;
            if(show==attached)return;
            if(show)v.getOverlay().add(this);
            else if(v!=null)v.getOverlay().remove(this);
            attached=show;
        }
        void paint(int rgb){
            if(color==rgb)return;
            color=rgb;syncOverlay();
            if(attached)invalidateSelf();
        }
        void hide(){active=false;syncOverlay();}
        void move(View v,float x,float y,float d){
            float scale=v.getResources().getDisplayMetrics().density;
            moveTo(v,Math.round(x+0.85f*d),Math.round(y+0.15f*d),
                    Math.round(Math.min(8*scale,Math.max(6*scale,d*0.135f))));
        }
        void moveTo(View v,int cx,int cy,int radius){
            if(owner.get()!=v){hide();owner=new WeakReference<>(v);}
            Rect b=getBounds();
            if(b.left!=cx-radius||b.top!=cy-radius||b.right!=cx+radius||b.bottom!=cy+radius)
            {
                setBounds(cx-radius,cy-radius,cx+radius,cy+radius);
                if(attached)invalidateSelf();
            }
            active=true;syncOverlay();
        }
        public void onViewAttachedToWindow(View v){if(v.getRootView()==root.get())ChatRows.need(0,true);rowsChanged(35);}
        public void onViewDetachedFromWindow(View v){hide();rowsChanged(80);}
    }
    static void bind(View v,String mid){
        if(v==null)return;
        Mark was=classic.get(v);
        if(v.isAttachedToWindow()&&v.getRootView()==root.get())ChatRows.need(0,true);
        if(was!=null&&was.mid.equals(mid)){
            if(v.isAttachedToWindow()){
                boolean current=was.active&&observer!=null&&states.containsKey(mid);
                placeClassic(v,was);
                if(!current||!was.active)rowsChanged(45);
            }
            return;
        }
        if(was!=null)classic.remove(v);
        if(was!=null){was.hide();v.removeOnAttachStateChangeListener(was);}
        if(!DotStore.direct(mid)){if(was!=null)rowsChanged(45);return;}
        Mark mark=new Mark(mid);
        classic.put(v,mark);v.addOnAttachStateChangeListener(mark);
        if(v.isAttachedToWindow()){placeClassic(v,mark);rowsChanged(45);}
    }
    static void placeClassic(View v,Mark m){
        if(!ChatDots.live||v.getRootView()!=root.get()||!v.isShown()||!v.isAttachedToWindow()||v.getHeight()==0){m.hide();return;}
        float s=v.getResources().getDisplayMetrics().density;
        if(m.anchor==null)m.anchor=new ChatRows.Anchor();
        Rect rect=ChatRows.picture(v,s,m.anchor);
        if(rect!=null)m.move(v,rect.left,rect.top,rect.width());
        else estimate(m,v,0,0,v.getHeight());
        paint(m);
    }
    static void estimate(Mark m,View host,float x,float y,int h){
        float s=host.getResources().getDisplayMetrics().density;
        float d=Math.min(56*s,Math.max(40*s,h-18*s));
        m.move(host,x+12*s,y+(h-d)*0.5f,d);
    }
    static void placed(String mid,Object coords){
        if(coords==null)return;
        // A background layout can finish binding while a second window is visible.
        if(!saved.isEmpty()&&ChatRows.rebindPaused(saved,mid,coords))return;
        if(!ChatDots.live||root.get()==null)return;
        Mark prior=byCoord.get(coords);
        if(prior!=null&&!prior.mid.equals(mid)){
            prior.hide();byCoord.forget(prior);modern.remove(prior.mid);rowsChanged(45);
        }
        if(!DotStore.direct(mid))return;
        View v=root.get();if(v==null)return;
        Mark m=modern.get(mid);
        if(m==null){m=new Mark(mid);modern.put(mid,m);}
        if(m.coord.get()!=coords){byCoord.put(coords,m);m.coord=new WeakReference<>(coords);rowsChanged(50);}
        ChatRows.need(0,true);
        if(!placeModern(m,v)){m.hide();byCoord.forget(m);modern.remove(mid);rowsChanged(45);}
    }
    static boolean placeModern(Mark m,View v){
        Object c=m.coord.get();
        try{
            if(c==null)return false;
            ChatRows.Geometry g=ChatRows.geometry(c,ChatRows.localToWindow,ChatRows.size);
            int visibility=g.measure(v);
            if(visibility<0)return false;
            if(visibility==1){if(m.active){rowsChanged(45);m.hide();}return true;}
            int cx=Math.round(g.left+0.85f*g.diameter),cy=Math.round(g.top+0.15f*g.diameter);
            int radius=Math.round(Math.min(8*g.scale,Math.max(6*g.scale,g.diameter*0.135f)));
            if(!g.contains(cx,cy,radius)){if(m.active){rowsChanged(45);m.hide();}return true;}
            if(!m.active)rowsChanged(50);
            paint(m);

            if(m.placement==null)m.placement=new ChatRows.Placement();
            if(!m.placement.same(g)||!m.active||m.owner.get()!=v)m.moveTo(v,cx,cy,radius);
            return true;
        }catch(Throwable ignored){return false;}
    }
    static void position(){
        View v=root.get();if(v==null||!ChatDots.live)return;
        boolean shown=false,hidden=false;
        for(Iterator<Mark> it=modern.values().iterator();it.hasNext();){
            Mark m=it.next();if(!placeModern(m,v)){m.hide();byCoord.forget(m);it.remove();rowsChanged(45);}
        }
        for(Map.Entry<View,Mark> e:classic.entrySet()){
            View row=e.getKey();Mark m=e.getValue();
            boolean here=row!=null&&row.isAttachedToWindow()&&row.getRootView()==v;
            if(!here||!row.isShown()){if(here)hidden=true;if(m.active){m.hide();rowsChanged(45);}continue;}
            shown=true;
            if(!m.active){placeClassic(row,m);if(m.active)rowsChanged(45);}
            else if(m.anchor==null||m.anchor.changed(row))placeClassic(row,m);
        }
        ChatRows.hidden(0,hidden&&!shown&&modern.isEmpty());
        ChatRows.need(0,shown||!modern.isEmpty());
    }
    static void paint(Mark m){
        DotStore.State state=states.get(m.mid);
        m.paint(state==null?0:state.expires>0&&System.currentTimeMillis()>=state.expires?DotStore.RED:state.color);
    }
    static void render(){
        if(!ChatDots.live){arm(Long.MAX_VALUE,0);return;}
        long now=System.currentTimeMillis(),next=Long.MAX_VALUE;
        for(Mark m:modern.values())paint(m);
        for(Mark m:classic.values())paint(m);
        for(DotStore.State s:states.values())if(s.expires>now)next=Math.min(next,s.expires);
        arm(next,now);
    }
    static void arm(long next,long now){
        if(next==deadline)return;
        if(deadline!=Long.MAX_VALUE)ChatDots.main.removeCallbacks(expiry);
        deadline=next;
        if(next!=Long.MAX_VALUE)ChatDots.main.postDelayed(expiry,Math.max(0L,next-now));
    }
    static void foreground(Activity a,boolean show){
        background();
        if(!show)return;
        View decor=a.getWindow().getDecorView();root=new WeakReference<>(decor);
        Map<WeakReference<Object>,String> prior=saved.remove(decor);
        if(prior!=null)for(Map.Entry<WeakReference<Object>,String> e:prior.entrySet()){
            Object coords=e.getKey().get();
            if(coords!=null&&e.getValue()!=null)placed(e.getValue(),coords);
        }
        ChatRows.watch(0,decor);
        boolean any=!modern.isEmpty()||!classic.isEmpty();
        ChatRows.need(0,any);
        // Late bindings schedule their own refresh. No work on empty screens.
        if(any){
            request(35);
            ChatDots.main.postDelayed(recheck,850);
        }
    }
    static boolean weakRootActive(){return ChatDots.live&&root.get()!=null;}
    static void background(){
        generation++;
        if(query!=null){query.cancel();query=null;}
        pending=0;dirty=false;running=false;initialComplete=retried=retryDue=false;
        full=false;changed.clear();fetching=Collections.emptySet();owner=null;
        ChatDots.main.removeCallbacks(recheck);ChatDots.main.removeCallbacks(fileChange);posted.set(false);
        View v=root.get();
        ChatRows.watch(0,null);
        ChatDots.main.removeCallbacks(load);arm(Long.MAX_VALUE,0);
        if(v!=null&&!modern.isEmpty()){
            Map<WeakReference<Object>,String> snapshot=new LinkedHashMap<>();
            for(Mark m:modern.values())snapshot.put(m.coord,m.mid);
            saved.put(v,snapshot);
        }
        root.clear();for(Mark m:modern.values())m.hide();
        byCoord.clear();modern.clear();for(Mark m:classic.values()){m.hide();m.paint(0);}
        states.clear();watch(false);
    }
    static void watch(boolean on){
        if(!on&&observer!=null){
            observer.stopWatching();observer=null;
            ChatDots.main.removeCallbacks(fileChange);posted.set(false);
        }
        if(on&&observer==null)try{
            observer=new FileObserver(ChatDots.app.getDatabasePath("naver_line").getParent(),FileObserver.MODIFY|FileObserver.MOVED_TO){
                public void onEvent(int event,String path){
                    if(this!=observer||path==null||(!path.equals("naver_line-wal")&&!path.equals("naver_line")&&!path.equals("read_notification-wal")&&!path.equals("contact-wal")&&!path.equals("contact")&&!path.equals("read_notification")))return;
                    if(posted.compareAndSet(false,true))ChatDots.main.postDelayed(fileChange,190);
                }
            };
            observer.startWatching();
        }catch(Throwable ignored){}
    }
    static void rowsChanged(int ms){
        if(!ChatDots.live||root.get()==null)return;
        schedule(ms);
    }
    static void requestOne(String mid){
        if(!ChatDots.live||!DotStore.direct(mid))return;
        if(!full)changed.add(mid);
        schedule(0);
    }
    static void request(int ms){
        if(!ChatDots.live)return;
        full=true;changed.clear();schedule(ms);
    }
    static void schedule(int ms){
        if(!ChatDots.live)return;
        if(running){dirty=true;return;}
        long when=SystemClock.uptimeMillis()+ms;
        if(pending!=0&&pending<=when)return;
        ChatDots.main.removeCallbacks(load);pending=when;ChatDots.main.postAtTime(load,when);
    }
    static void refresh(){
        pending=0;if(!ChatDots.live)return;
        Set<String> ids=new HashSet<>();
        for(Mark m:modern.values())if(m.active)ids.add(m.mid);
        for(Map.Entry<View,Mark> e:classic.entrySet()){
            View row=e.getKey();
            if(row!=null&&row.isAttachedToWindow()&&row.isShown()&&row.getRootView()==root.get())ids.add(e.getValue().mid);
        }
        boolean visible=!ids.isEmpty();
        watch(visible);
        if(!visible){
            ChatDots.main.removeCallbacks(recheck);
            retryDue=retried=initialComplete=false;
        }
        boolean removed=states.keySet().retainAll(ids);
        // Rebinding a row does not make the whole list stale. DB notifications,
        // account changes, settings and resume still demand a complete pass.
        if(!full&&observer!=null)ids.removeIf(id->states.containsKey(id)&&!changed.contains(id));
        full=false;changed.clear();
        if(removed)render();
        if(ids.isEmpty())return;
        fetching=ids;
        running=true;
        query=new CancellationSignal();
        DotStore.fetch(ids,ChatDots.delay,generation,query);
    }
    static void accept(Map<String,DotStore.State> result,int token,String account){
        if(token!=generation||!ChatDots.live)return;
        running=false;query=null;
        boolean complete=account!=null&&observer!=null&&result.keySet().containsAll(fetching);
        if(!complete&&initialComplete){
            // A scalar query can fail for only one visible row. Treat the
            // missing row like a failed open, with one retry per outage.
            initialComplete=false;retried=false;
        }
        if(complete){
            initialComplete=true;
            ChatDots.main.removeCallbacks(recheck);
        }else if(!initialComplete&&weakRootActive()&&!retried){
            retried=true;ChatDots.main.removeCallbacks(recheck);ChatDots.main.postDelayed(recheck,850);
        }
        if(retryDue){
            retryDue=false;
            if(!complete){full=dirty=true;changed.clear();}
        }
        if(!Objects.equals(account,owner)){
            states.clear();
            if(owner!=null&&account!=null)full=dirty=true;
            owner=account;
        }
        for(String id:fetching)states.remove(id);
        fetching=Collections.emptySet();
        states.putAll(result);render();
        if(dirty){dirty=false;schedule(80);}
    }
}
