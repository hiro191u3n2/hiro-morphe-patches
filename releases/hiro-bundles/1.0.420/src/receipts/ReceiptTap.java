package app.zipper.knot;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import app.zipper.knot.ui.MessageReadSheet;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class ReceiptTap {
    private static final ScheduledExecutorService io = Executors.newSingleThreadScheduledExecutor();
    private static final Map<View,Row> rows = new WeakHashMap<>();
    private static final Map<Activity,Gesture> touches = new WeakHashMap<>();
    private static int[] bubbleIds;
    private static int[] gridCells;
    private static int carousel;
    private static Method childIds;
    private static final Map<View,Integer> pagePositions=new WeakHashMap<>();

    static final class Row {
        final String room;
        final long id;
        final WeakReference<View> bubble;
        List<?> album;
        Row(String room, long id, View bubble) { this.room=room; this.id=id; this.bubble=new WeakReference<>(bubble); }
    }
    static final class Gesture {
        final Row row;
        final float x,y;
        final long down;
        Gesture(Row row, MotionEvent e) { this.row=row; x=e.getRawX(); y=e.getRawY(); down=e.getDownTime(); }
        boolean valid(MotionEvent e, int slop) {
            float dx=e.getRawX()-x, dy=e.getRawY()-y;
            return e.getPointerCount()==1 && down==e.getDownTime() && e.getEventTime()-down < ViewConfiguration.getLongPressTimeout()
                    && dx*dx+dy*dy <= (float)slop*slop;
        }
    }

    // Retire the previous version's self-read cache using its existing 120-hour lifetime.
    // Never open or create this file on a fresh install.
    private static void expireOldCache(Context context, long now) {
        File old = new File(context.getNoBackupFilesDir(), "knot_local_receipts_v1.db");
        if (!old.isFile()) return;
        boolean empty;
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(old.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            db.delete("receipts", "observed <= ?", new String[]{Long.toString(now - ReceiptRetention.WINDOW)});
            empty = android.database.DatabaseUtils.queryNumEntries(db, "receipts") == 0;
        }
        if (empty) SQLiteDatabase.deleteDatabase(old);
    }
    private static boolean enabled() { return SettingsStore.get("record_read_history",false); }
    private static void guarded(Runnable action) {
        try { action.run(); } catch (RuntimeException e) { Knot.log("Knot: read timestamp storage unavailable",e); }
    }

    public static void install(LoadParam host) {
        if (!host.packageName.equals(host.processName)) return;
        // Accessing the history also expires it immediately. Background housekeeping keeps a
        // quiet or disabled room from retaining records while the app is running.
        io.scheduleWithFixedDelay(() -> guarded(() -> {
            Context context=SettingsStore.getContext();
            if (context==null) return;
            android.content.SharedPreferences housekeeping=context.getSharedPreferences("knot_receipt_cleanup",0);
            long now=System.currentTimeMillis(), last=housekeeping.getLong("last",0L);
            if (now>=last && now-last<12L*60*60*1000) return;
            ReceiptRetention.read();
            housekeeping.edit().putLong("last",now).apply();
            expireOldCache(context, now);
        }), 20, 12*60*60, TimeUnit.SECONDS);
        if (!enabled()) return;
        try {
            LineVersion.Config.Unsend cfg=LineVersion.get().unsend;
            Class<?> holder=host.classLoader.loadClass(cfg.chatMessageViewHolderClass);
            Method bind=null;
            for(Method m:holder.getDeclaredMethods())
                if(m.getName().equals(cfg.methodBind) && m.getReturnType()==boolean.class && m.getParameterCount()==3) bind=m;
            if(bind==null) throw new NoSuchMethodException("chat row bind");
            Knot.module.hook(bind).intercept(chain -> {
                Object result=chain.proceed();
                try { bindRow(chain,cfg); } catch(RuntimeException | LinkageError ignored) {}
                return result;
            });
            installAlbums(host,cfg);
            Method dispatch=Activity.class.getDeclaredMethod("dispatchTouchEvent",MotionEvent.class);
            Knot.module.hook(dispatch).intercept(chain -> {
                Activity activity=(Activity)chain.getThisObject();
                Row tapped=null;
                try { tapped=gesture(activity,(MotionEvent)chain.getArg(0)); } catch(RuntimeException | LinkageError ignored) {}
                if (tapped == null || !enabled() || activity.isFinishing() || activity.isDestroyed()) return chain.proceed();
                // Cancel the native tap so an image viewer cannot obscure the receipt sheet.
                MotionEvent cancelled = MotionEvent.obtain((MotionEvent)chain.getArg(0));
                cancelled.setAction(MotionEvent.ACTION_CANCEL);
                try { chain.proceed(new Object[]{cancelled}); } finally { cancelled.recycle(); }
                MessageReadSheet.show(activity, tapped.room, Long.toString(tapped.id));
                return true;
            });
        } catch(ReflectiveOperationException | RuntimeException e) { Knot.log("Knot: read timestamp bindings unavailable",e); }
    }

    private static void installAlbums(LoadParam host,LineVersion.Config.Unsend cfg) {
        try {
            Class<?> helpers=Class.forName("app.zipper.knot.hooks.UnsendProtector",false,ReceiptTap.class.getClassLoader());
            childIds=helpers.getDeclaredMethod("childMessageIds",Object.class,Class.class,LineVersion.Config.class);
            childIds.setAccessible(true);
            Method view=helpers.getDeclaredMethod("itemViewOf",Object.class);
            view.setAccessible(true);
            Class<?> adapter=host.classLoader.loadClass(cfg.carouselAdapterClass);
            for (Method m:adapter.getDeclaredMethods()) {
                if (!m.getName().equals(cfg.methodCarouselBindViewHolder) || m.getParameterCount()!=2 ||
                        m.getParameterTypes()[1]!=int.class) continue;
                Knot.module.hook(m).intercept(chain -> {
                    Object result=chain.proceed();
                    try {
                        View page=(View)view.invoke(null,chain.getArg(0));
                        if(page!=null) pagePositions.put(page,(Integer)chain.getArg(1));
                    } catch (ReflectiveOperationException | RuntimeException ignored) {}
                    return result;
                });
            }
        } catch(ReflectiveOperationException | RuntimeException e) { Knot.log("Knot: grouped image receipt binding unavailable",e); }
    }

    private static long number(String value) {
        try {return Long.parseLong(value);} catch(NumberFormatException e){return 0;}
    }
    private static int id(Context c,String name) { return c.getResources().getIdentifier(name,"id",c.getPackageName()); }
    private static View bubble(View root) {
        if(bubbleIds==null) {
            Context c=root.getContext();
            String[] names={"chat_ui_text_message_balloon_root","chat_ui_message_text","chat_ui_row_image_balloon_root",
                    "chat_ui_row_video_balloon_root","chat_ui_bubble_root","chat_ui_row_contentview_container","chat_ui_message_container"};
            bubbleIds=new int[names.length];
            for(int i=0;i<names.length;i++) bubbleIds[i]=id(c,names[i]);
            List<Integer> cells=new ArrayList<>();
            for(int i=0;i<32;i++) {
                int cell=id(c,"chat_ui_image_item_"+i);
                if(cell==0) break;
                cells.add(cell);
            }
            gridCells=new int[cells.size()];
            for(int i=0;i<cells.size();i++) gridCells[i]=cells.get(i);
            carousel=id(c,"chat_ui_row_carousel_image_recycler_view");
        }

        for(int id:bubbleIds) if(id!=0) {
            View v=root.findViewById(id);
            if(v!=null && v.getVisibility()==View.VISIBLE) return v;
        }
        return null;
    }
    private static void bindRow(XposedInterface.Chain chain,LineVersion.Config.Unsend cfg) {
        View root=(View)Reflect.callMethod(chain.getThisObject(),cfg.methodGetItemView);
        if(root==null) return;
        rows.remove(root);
        Object model=chain.getArg(cfg.methodBindIndex);
        if(model==null) return;
        Object common=Reflect.callMethod(model,cfg.methodGetCommonData);
        if(common==null) return;
        String[] fields=ReceiptRowFields.fields(common.getClass().getName());
        if(fields==null || !Boolean.FALSE.equals(Reflect.getObjectField(common,fields[1]))) return;
        String room=(String)Reflect.getObjectField(common,fields[0]);
        long message=number((String)Reflect.getObjectField(common,cfg.chatMessageIdField));
        if(message<=0) message=Reflect.getLongField(common,cfg.chatMessageServerIdLongField);
        View target=bubble(root);
        if(room==null || room.isEmpty() || room.startsWith("m")) return;
        if((gridCells.length>0 && root.findViewById(gridCells[0])!=null) || (carousel!=0 && root.findViewById(carousel)!=null)) {
            if(childIds==null) return;
            try {
                Row album=new Row(room,0,root);
                album.album=(List<?>)childIds.invoke(null,model,common.getClass(),LineVersion.get());
                if(album.album!=null && !album.album.isEmpty()) rows.put(root,album);
            } catch(ReflectiveOperationException ignored) {}
        } else if(message>0 && target!=null) rows.put(root,new Row(room,message,target));
    }

    private static Row hit(Activity a,MotionEvent e) {
        View decor=a.getWindow().getDecorView();
        for (Row row:rows.values()) {
            View v=row.bubble.get();
            if(v==null || v.getRootView()!=decor || !contains(v,e)) continue;
            if(row.album==null) return row;
            for(int i=0;i<gridCells.length;i++) {
                View cell=v.findViewById(gridCells[i]);
                if(contains(cell,e)) return image(row,i,cell);
            }
            View list=carousel==0 ? null : v.findViewById(carousel);
            if(list instanceof ViewGroup) {
                ViewGroup pages=(ViewGroup)list;
                for(int i=0;i<pages.getChildCount();i++) {
                    View page=pages.getChildAt(i);
                    Integer position=pagePositions.get(page);
                    if(position!=null && contains(page,e)) return image(row,position,page);
                }
            }
        }
        return null;
    }
    private static Row image(Row album,int i,View view) {
        if(i<0 || i>=album.album.size() || !(album.album.get(i) instanceof String)) return null;
        long id=number((String)album.album.get(i));
        return id>0 ? new Row(album.room,id,view) : null;
    }
    private static boolean contains(View v,MotionEvent e) {
        if(v==null || !v.isShown()) return false;
        Rect visible=new Rect();
        if(!v.getLocalVisibleRect(visible)) return false;
        int[] xy=new int[2];
        v.getLocationOnScreen(xy);
        return visible.contains((int)Math.floor(e.getRawX()-xy[0]),(int)Math.floor(e.getRawY()-xy[1]));
    }

    static Row gesture(Activity a,MotionEvent e) {
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN) {
            touches.remove(a);
            Row row=hit(a,e);
            if(row!=null) touches.put(a,new Gesture(row,e));
            return null;
        }
        Gesture g=touches.get(a);
        if(g==null) return null;
        if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_POINTER_DOWN ||
                !g.valid(e,ViewConfiguration.get(a).getScaledTouchSlop())) { touches.remove(a); return null; }
        if(action!=MotionEvent.ACTION_UP) return null;
        touches.remove(a);
        Row end=hit(a,e);
        return end!=null && end.id==g.row.id && end.room.equals(g.row.room) ? end : null;
    }

}
