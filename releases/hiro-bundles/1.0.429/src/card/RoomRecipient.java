package app.zipper.knot;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import app.zipper.knot.utils.LineDBUtils;
import app.zipper.knot.utils.ModuleResources;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RoomRecipient implements Application.ActivityLifecycleCallbacks {
    private static final String KEY = "hiro_room_recipient_card";
    private static final String ROOM = "jp.naver.line.android.activity.chathistory.ChatHistoryActivity";
    private static final int LABEL = -42901;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService photos = Executors.newSingleThreadExecutor();
    private static boolean installed;
    private final WeakHashMap<Activity, Visit> active = new WeakHashMap<>();

    public static void register(List<KnotConfig.Item> items) {
        items.add(new KnotConfig.Item(KEY, LABEL, LABEL-1, true, KnotConfig.Category.CHAT, R.string.sec_chat_room));
    }
    public static String customText(int id) {
        if (id != LABEL && id != LABEL-1) return null;
        String lang = ModuleResources.language();
        if (lang != null && lang.startsWith("en")) return id == LABEL ? "Show recipient when opening a chat" : "Show the current chat name on a translucent card for 1.5 seconds.";
        if (lang != null && lang.startsWith("zh")) return id == LABEL ? "開啟聊天室時顯示對象" : "在半透明卡片上顯示目前聊天室名稱約 1.5 秒。";
        return id == LABEL ? "トークを開いた時に宛先を大きく表示" : "開くたびに相手の名前とアイコンを半透明のカードで約1.5秒表示します。";
    }
    public static synchronized void install(LoadParam host) {
        if (installed || !host.packageName.equals(host.processName)) return;
        Context app = SettingsStore.getContext().getApplicationContext();
        if (app instanceof Application) {
            ((Application) app).registerActivityLifecycleCallbacks(new RoomRecipient());
            installed = true;
        }
    }
    @Override public void onActivityResumed(Activity a) {
        if (!ROOM.equals(a.getClass().getName()) || !Main.options.find(KEY).enabled) return;
        cancel(a);
        Visit v = new Visit(a);
        active.put(a,v);
        main.post(v);
    }
    private void cancel(Activity a) {
        Visit v=active.remove(a);
        if (v != null) v.close();
    }
    public void onActivityPaused(Activity a) { cancel(a); }
    public void onActivityDestroyed(Activity a) { cancel(a); }
    public void onActivityStarted(Activity a) {}
    public void onActivityStopped(Activity a) {}
    public void onActivityCreated(Activity a, Bundle b) {}
    public void onActivitySaveInstanceState(Activity a, Bundle b) {}

    private static class Visit implements Runnable {
        final Activity room;
        final long deadline = SystemClock.uptimeMillis()+2500;
        boolean closed;
        LinearLayout card;
        final Runnable fade = () -> { if (card != null) card.animate().alpha(0).setDuration(170).withEndAction(this::close).start(); };
        Visit(Activity a) {room=a;}
        public void run() {
            if (closed || room.isFinishing() || room.isDestroyed() || !Main.options.find(KEY).enabled) return;
            FrameLayout content=room.findViewById(android.R.id.content);
            int headerId=room.getResources().getIdentifier("chat_ui_main_header","id",room.getPackageName());
            View header=headerId==0 || content==null ? null : content.findViewById(headerId);
            String title=null;
            if (header!=null && header.isShown()) {
                try { Object text=header.getClass().getMethod("getTitleString").invoke(header);
                    if (text instanceof CharSequence) title=text.toString().trim();
                } catch (ReflectiveOperationException ignored) { }
            }
            if (TextUtils.isEmpty(title) || content.getWidth()==0 || content.getHeight()==0) {
                if (SystemClock.uptimeMillis()<deadline) main.postDelayed(this,50);
                return;
            }
            show(content,title);
        }
        void close() {
            closed=true; main.removeCallbacks(this); main.removeCallbacks(fade);
            if (card!=null) {
                LinearLayout old=card; card=null; old.animate().cancel();
                if(old.getParent() instanceof ViewGroup) ((ViewGroup)old.getParent()).removeView(old);
            }
        }
        int dp(int value){return Math.round(value*room.getResources().getDisplayMetrics().density);}
        GradientDrawable shape(int color,int radius){
            GradientDrawable s=new GradientDrawable();s.setColor(color);s.setCornerRadius(dp(radius));return s;
        }
        void show(FrameLayout content,String title) {
            boolean dark=(room.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
            int ink=dark?Color.WHITE:0xff17232b;
            card=new LinearLayout(room);card.setOrientation(LinearLayout.HORIZONTAL);card.setGravity(Gravity.CENTER);
            card.setPadding(dp(15),dp(12),dp(15),dp(12));card.setBackground(shape(dark?0xb824292e:0xb8ffffff,20));
            card.setElevation(dp(5));card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            FrameLayout avatar=new FrameLayout(room);
            avatar.setBackground(shape(dark?0xff4c6561:0xffcbe5df,30));avatar.setClipToOutline(true);
            TextView initial=new TextView(room);initial.setGravity(Gravity.CENTER);initial.setTextSize(21);initial.setTextColor(ink);
            java.text.BreakIterator it=java.text.BreakIterator.getCharacterInstance();it.setText(title);initial.setText(title.substring(0,it.next()));
            avatar.addView(initial,new FrameLayout.LayoutParams(-1,-1));
            ImageView picture=new ImageView(room);picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatar.addView(picture,new FrameLayout.LayoutParams(-1,-1));card.addView(avatar,new LinearLayout.LayoutParams(dp(52),dp(52)));
            TextView name=new TextView(room);name.setText(title);name.setTextColor(ink);name.setTextSize(32);
            name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
            int width=Math.min(content.getWidth()-dp(32),dp(440));
            name.setMaxWidth(Math.max(dp(40),width-dp(94)));
            LinearLayout.LayoutParams n=new LinearLayout.LayoutParams(-2,-2);n.setMarginStart(dp(12));card.addView(name,n);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
            card.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.AT_MOST),View.MeasureSpec.UNSPECIFIED);
            lp.topMargin=Math.max(0,(int)(content.getHeight()*0.40f)-card.getMeasuredHeight()/2);
            content.addView(card,lp);main.postDelayed(fade,1330);
            String id=chatId(room);
            if(id!=null && id.startsWith("u")) photos.execute(()->{
                try {
                    LineDBUtils.MemberProfile profile=LineDBUtils.resolveMemberProfiles(Collections.singleton(id)).get(id);
                    if(profile!=null) main.post(()->{ if(!closed) bindPhoto(room,picture,id,profile.picturePath); });
                } catch (RuntimeException ignored) {}
            });
        }
    }
    private static String chatId(Activity a) {
        LineVersion.Config cfg=LineVersion.get();
        if(cfg!=null) try {
            Object req=a.getIntent().getParcelableExtra(cfg.chatJump.requestExtraKey);
            if(req!=null) {Object id=Reflect.callMethod(req,cfg.chatJump.requestChatIdMethod);if(id instanceof String) return (String)id;}
        } catch (RuntimeException ignored) {}
        for(String k:new String[]{"chatId","chat_id","extra-chat-id"}){
            String id=a.getIntent().getStringExtra(k);if(!TextUtils.isEmpty(id))return id;
        }
        if(cfg!=null) try {
            Object req=Reflect.getObjectField(a,cfg.chatActivity.chatIdField);
            if(req!=null)return (String)Reflect.callMethod(req,cfg.chatActivity.methodGetChatId);
        } catch(RuntimeException ignored) {}
        return null;
    }
    private static void bindPhoto(Activity a,ImageView image,String id,String path) {
        try {
            Class<?> binder=Class.forName("app.zipper.knot.ui.MessageReadSheet$AvatarBinder",false,RoomRecipient.class.getClassLoader());
            Method create=binder.getDeclaredMethod("create",Context.class,LineVersion.Config.class);create.setAccessible(true);
            Object instance=create.invoke(null,a,LineVersion.get());
            if(instance!=null){ Method bind=binder.getDeclaredMethod("bind",ImageView.class,String.class,String.class); bind.setAccessible(true); bind.invoke(instance,image,id,path); }
        } catch (ReflectiveOperationException | RuntimeException ignored) {}
    }
}
