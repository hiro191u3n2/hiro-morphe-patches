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

/** Passive upper-left overlays. Never modify names, content descriptions or the avatar bitmap. */
final class MarkRows {
    static final WeakHashMap<View,Mark> classic=new WeakHashMap<>();
    static final ChatRows.Index<Mark> byCoord=new ChatRows.Index<>();
    static final Map<String,Mark> modern=new HashMap<>();
    static final WeakHashMap<View,Map<WeakReference<Object>,String>> saved=new WeakHashMap<>();
    static final WeakHashMap<View,Mark> friends=new WeakHashMap<>();
    static WeakReference<View> root=new WeakReference<>(null);
    static void install(ClassLoader cl,LineVersion$Config cfg){
        try{friendBinder(cl,cfg.readReceipt);}catch(Throwable e){Knot.log("Knot: friend avatar unavailable "+e.getClass().getSimpleName());}
        ChatRows.memory(ContactMarks.app,()->{
            for(Mark m:classic.values())if(!m.active)m.fill=null;
            for(Mark m:friends.values())if(!m.active)m.fill=null;
            for(Mark m:modern.values())if(!m.active)m.fill=null;
        });
        ChatRows.install(cl,cfg,1,new ChatRows.Layer(){
            public void bind(View row,String mid){MarkRows.bind(row,mid);}
            public void placed(String mid,Object c){MarkRows.placed(mid,c);}
            public void position(){MarkRows.position();}
        });
    }
    static void friendBinder(ClassLoader cl,LineVersion$Config$ReadReceipt r)throws Throwable{
        Class<?> usage=Reflect.findClass(r.profileAvatarUsageEnumClass,cl);
        Object friendsOnly=Reflect.getStaticObjectField(usage,"FRIEND_LIST");
        if(friendsOnly==null)return;
        Class<?> binder=Reflect.findClass(r.profileAvatarBinderClass,cl);
        Method m=Reflect.findMethodExact(binder,r.profileAvatarBinderMethod,ImageView.class,String.class,String.class,usage);
        Knot.module.hook(m).intercept(chain->{
            Object result=chain.proceed();
            try{
                View photo=(View)chain.getArg(0);
                String id=chain.getArg(3)==friendsOnly?(String)chain.getArg(1):null;
                if(photo!=null&&Looper.myLooper()==Looper.getMainLooper())bindFriend(photo,id);
            }catch(Throwable ignored){}
            return result;
        });
    }
    static void bindFriend(View photo,String mid){
        Mark old=friends.get(photo);
        if(photo.isAttachedToWindow()&&photo.getRootView()==root.get())ChatRows.need(1,true);
        if(old!=null&&old.mid.equals(mid)){if(photo.isAttachedToWindow())placeFriend(photo,old);return;}
        if(old!=null)friends.remove(photo);
        if(old!=null){old.hide();photo.removeOnAttachStateChangeListener(old);}
        if(!MarkState.direct(mid))return;
        Mark m=new Mark(mid);
        friends.put(photo,m);photo.addOnAttachStateChangeListener(m);
        if(photo.isAttachedToWindow())placeFriend(photo,m);
    }
    static boolean listParent(View photo){
        String entry="";
        try{entry=photo.getResources().getResourceEntryName(photo.getId()).toLowerCase(Locale.ROOT);}
        catch(Throwable ignored){}
        if(entry.contains("reactionsheet")||entry.contains("read_sheet")||entry.contains("reader_"))return false;
        boolean list=entry.contains("friend")||entry.contains("contact_list");
        for(ViewParent p=photo.getParent();p instanceof View;p=p.getParent()){
            View v=(View)p;
            if(classic.containsKey(v))return false;
            String cls=v.getClass().getName().toLowerCase(Locale.ROOT);
            if(cls.contains("messagereadsheet")||cls.contains("bottomsheet")||cls.contains("dialog"))return false;
            if(v instanceof android.widget.AbsListView||cls.contains("recyclerview")||cls.contains("friendlist"))list=true;
            if(!list&&v.getId()>0)try{
                String key=v.getResources().getResourceEntryName(v.getId()).toLowerCase(Locale.ROOT);
                list=key.contains("friend")||key.contains("contact_list")||key.contains("recycler");
            }catch(Throwable ignored){}
        }
        return list;
    }
    static void placeFriend(View v,Mark m){
        paint(m);
        if(!ContactMarks.live||m.color==0||!v.isAttachedToWindow()||!v.isShown()||v.getRootView()!=root.get()){m.hide();return;}
        int d=v.getWidth();float s=v.getResources().getDisplayMetrics().density;
        if(d<28*s||d>80*s||Math.abs(d-v.getHeight())>=4*s||(!m.active&&!listParent(v))){m.hide();return;}
        m.move(v,0,0,d);
    }
    static final class Mark extends Drawable implements View.OnAttachStateChangeListener {
        Paint fill;
        ChatRows.Placement placement;
        ChatRows.Anchor anchor;
        final String mid;
        WeakReference<Object> coord=new WeakReference<>(null);
        WeakReference<View> owner=new WeakReference<>(null);
        int color;
        boolean active;
        Mark(String key){mid=key;}
        public void draw(Canvas c){
            if(color==0)return;
            if(fill==null)fill=new Paint(Paint.ANTI_ALIAS_FLAG);
            Rect r=getBounds();float radius=r.width()/2f;
            int save=c.save();
            c.translate(r.exactCenterX(),r.exactCenterY());c.scale(radius/12f,radius/12f);
            fill.setStyle(Paint.Style.FILL);fill.setColor(Color.WHITE);c.drawCircle(0,0,12,fill);
            if(color==MarkState.HINT){
                fill.setColor(0xffff6200);fill.setStyle(Paint.Style.STROKE);
                fill.setStrokeWidth(2.8f);c.drawCircle(0,0,9,fill);
                c.drawLine(-6.5f,-6.5f,6.5f,6.5f,fill);
            }else{
                fill.setColor(0xff7826dd);c.drawCircle(0,0,10.5f,fill);
                fill.setColor(Color.WHITE);fill.setStyle(Paint.Style.STROKE);fill.setStrokeWidth(1.9f);
                c.drawRoundRect(-3.25f,-6.7f,3.25f,2,3.25f,3.25f,fill);
                fill.setStyle(Paint.Style.FILL);c.drawRoundRect(-5.7f,-1.7f,5.7f,6.4f,1.5f,1.5f,fill);
                fill.setColor(0xff7826dd);c.drawCircle(0,1.5f,1.28f,fill);c.drawRect(-.7f,1.5f,.7f,4.35f,fill);
            }
            c.restoreToCount(save);
        }
        public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        public void setAlpha(int alpha){}
        public void setColorFilter(ColorFilter filter){}
        void paint(int rgb){if(color!=rgb){color=rgb;invalidateSelf();}}
        void hide(){
            View v=owner.get();if(v!=null&&active)v.getOverlay().remove(this);
            active=false;
        }
        void move(View v,float x,float y,float d){
            if(color==0){hide();return;}
            float scale=v.getResources().getDisplayMetrics().density;
            int radius=Math.round(Math.min(12*scale,Math.max(7*scale,d*0.19f)));
            int cx=Math.round(x+Math.max(radius,d*0.16f)),cy=Math.round(y+Math.max(radius,d*0.16f));
            if(owner.get()!=v){hide();owner=new WeakReference<>(v);}
            Rect b=getBounds();
            if(b.left!=cx-radius||b.top!=cy-radius||b.right!=cx+radius||b.bottom!=cy+radius)
            {
                setBounds(cx-radius,cy-radius,cx+radius,cy+radius);
                if(active)invalidateSelf();
            }
            if(!active){active=true;v.getOverlay().add(this);}
        }
        public void onViewAttachedToWindow(View v){if(v.getRootView()==root.get())ChatRows.need(1,true);v.invalidate();}
        public void onViewDetachedFromWindow(View v){hide();}
    }
    static void bind(View v,String mid){
        if(v==null)return;
        Mark was=classic.get(v);
        if(v.isAttachedToWindow()&&v.getRootView()==root.get())ChatRows.need(1,true);
        if(was!=null&&was.mid.equals(mid)){
            if(v.isAttachedToWindow()){placeClassic(v,was);}
            return;
        }
        if(was!=null)classic.remove(v);
        if(was!=null){was.hide();v.removeOnAttachStateChangeListener(was);}
        if(!MarkState.direct(mid))return;
        for(Map.Entry<View,Mark> entry:friends.entrySet()){
            View photo=entry.getKey();if(photo==null||!entry.getValue().active)continue;
            for(ViewParent parent=photo.getParent();parent instanceof View;parent=parent.getParent())if(parent==v){entry.getValue().hide();break;}
        }
        Mark mark=new Mark(mid);
        classic.put(v,mark);v.addOnAttachStateChangeListener(mark);
        if(v.isAttachedToWindow()){placeClassic(v,mark);}
    }
    static void placeClassic(View v,Mark m){
        paint(m);
        if(m.color==0||!ContactMarks.live||v.getRootView()!=root.get()||!v.isShown()||!v.isAttachedToWindow()||v.getHeight()==0){m.hide();return;}
        float s=v.getResources().getDisplayMetrics().density;
        if(m.anchor==null)m.anchor=new ChatRows.Anchor();
        Rect rect=ChatRows.picture(v,s,m.anchor);
        if(rect!=null)m.move(v,rect.left,rect.top,rect.width());
        else estimate(m,v,0,0,v.getHeight());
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
        if(!ContactMarks.live||root.get()==null)return;
        // A reusable Compose layout can change owners while keeping the same coordinates.
        Mark prior=byCoord.get(coords);
        if(prior!=null&&!prior.mid.equals(mid)){
            prior.hide();byCoord.forget(prior);modern.remove(prior.mid);
        }
        if(!MarkState.direct(mid))return;
        View v=root.get();if(v==null)return;
        Mark m=modern.get(mid);
        if(m==null){m=new Mark(mid);modern.put(mid,m);}
        if(m.coord.get()!=coords){byCoord.put(coords,m);m.coord=new WeakReference<>(coords);}
        ChatRows.need(1,true);
        if(!placeModern(m,v)){m.hide();byCoord.forget(m);modern.remove(mid);}
    }
    static boolean placeModern(Mark m,View v){
        Object c=m.coord.get();
        try{
            if(c==null)return false;
            ChatRows.Geometry g=ChatRows.geometry(c,ChatRows.localToWindow,ChatRows.size);
            int visibility=g.measure(v);
            if(visibility<0)return false;
            paint(m);
            int rad=Math.round(Math.min(12*g.scale,Math.max(7*g.scale,g.diameter*0.19f)));
            float offset=Math.max(rad,g.diameter*0.16f);
            if(visibility==1||!g.contains(Math.round(g.left+offset),Math.round(g.top+offset),rad)){m.hide();return true;}
            if(m.color==0){m.hide();return true;}
            if(m.placement==null)m.placement=new ChatRows.Placement();
            if(!m.placement.same(g)||!m.active||m.owner.get()!=v)m.move(v,g.left,g.top,g.diameter);
            return true;
        }catch(Throwable ignored){return false;}
    }
    static void position(){
        View v=root.get();if(v==null||!ContactMarks.live)return;
        boolean shown=false,hidden=false;
        for(Iterator<Mark> it=modern.values().iterator();it.hasNext();){
            Mark m=it.next();
            if(!placeModern(m,v)){m.hide();byCoord.forget(m);it.remove();}
            else if(m.color!=0)shown=true;
            else hidden=true;
        }
        for(Map.Entry<View,Mark> e:friends.entrySet()){
            View photo=e.getKey(); Mark m=e.getValue();
            if(photo!=null&&(m.active||MarkState.kind(m.mid)!=0)){
                placeFriend(photo,m);
                if(m.active)shown=true;
                else if(photo.isAttachedToWindow()&&photo.getRootView()==v)hidden=true;
            }
        }
        for(Map.Entry<View,Mark> e:classic.entrySet()){
            View row=e.getKey();Mark m=e.getValue();
            if(row==null||row.getRootView()!=v){if(m.active)m.hide();continue;}
            {
                if(!row.isAttachedToWindow()||!row.isShown()){if(row.isAttachedToWindow())hidden=true;m.hide();continue;}
                int before=m.color;paint(m);
                if(m.color==0){m.hide();continue;}
                shown=true;
                if(!m.active||before!=m.color||m.anchor==null||m.anchor.changed(row))placeClassic(row,m);
            }
        }
        ChatRows.hidden(1,hidden&&!shown);
        ChatRows.need(1,shown);
    }
    static void paint(Mark m){m.paint(awaiting?0:MarkState.kind(m.mid));}
    static void render(){
        try{position();}catch(Throwable ignored){}
    }
    private static boolean awaiting;
    private static volatile int visit;
    static int visit(){return visit;}
    static void ready(int token){
        if(token!=visit||!awaiting||!ContactMarks.live)return;
        awaiting=false;
        render();
    }
    static void foreground(Activity a,boolean show){foreground(a,show,false);}
    static void foreground(Activity a,boolean show,boolean verify){
        background();
        awaiting=show&&verify;
        if(!show)return;
        View decor=a.getWindow().getDecorView();root=new WeakReference<>(decor);
        Map<WeakReference<Object>,String> prior=saved.remove(decor);
        if(prior!=null)for(Map.Entry<WeakReference<Object>,String> e:prior.entrySet()){
            Object coords=e.getKey().get();
            if(coords!=null&&e.getValue()!=null)placed(e.getValue(),coords);
        }
        ChatRows.watch(1,decor);
        render();
    }
    static void background(){
        visit++;awaiting=false;
        View v=root.get();
        ChatRows.watch(1,null);
        if(v!=null&&!modern.isEmpty()){
            Map<WeakReference<Object>,String> snapshot=new LinkedHashMap<>();
            for(Mark m:modern.values())snapshot.put(m.coord,m.mid);
            saved.put(v,snapshot);
        }
        root.clear();for(Mark m:modern.values())m.hide();
        byCoord.clear();modern.clear();for(Mark m:classic.values()){m.hide();m.paint(0);}
        for(Mark m:friends.values()){m.hide();m.paint(0);}
    }
}
