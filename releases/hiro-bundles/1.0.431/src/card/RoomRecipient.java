package app.zipper.knot;

import android.animation.ValueAnimator;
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
    private static boolean registrationRequested;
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
        if (registrationRequested || !host.packageName.equals(host.processName)) return;
        registrationRequested = true;
        if (!registerWhenReady()) {
            // attachBaseContext runs before LoadedApk publishes the Application.
            // Run after the current bind operation and ahead of queued activity launches.
            main.postAtFrontOfQueue(new Runnable() {
                @Override public void run() {
                    if (!registerWhenReady()) main.postDelayed(this, 100);
                }
            });
        }
    }

    private static boolean registerWhenReady() {
        Context context = SettingsStore.getContext();
        Context app = context instanceof Application ? context :
                context == null ? null : context.getApplicationContext();
        if (!(app instanceof Application)) return false;
        ((Application) app).registerActivityLifecycleCallbacks(new RoomRecipient());
        return true;
    }

    private static boolean isRoom(Activity activity) {
        for (Class<?> type = activity.getClass(); type != null; type = type.getSuperclass()) {
            if (ROOM.equals(type.getName())) return true;
        }
        return false;
    }

    @Override public void onActivityResumed(Activity a) {
        if (!isRoom(a) || !Main.options.find(KEY).enabled) return;
        cancel(a);
        Visit v = new Visit(a);
        active.put(a,v);
        v.start();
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

    private static class Visit implements Runnable, ViewTreeObserver.OnPreDrawListener {
        final Activity room;
        final View decor;
        final int headerId;
        ViewTreeObserver observer;
        boolean closed;
        LinearLayout card;
        final Runnable dismiss = this::close;
        final Runnable fade = () -> {
            if (card != null && ValueAnimator.areAnimatorsEnabled()) {
                card.animate().alpha(0).setDuration(170).start();
            }
        };

        Visit(Activity activity) {
            room = activity;
            decor = activity.getWindow().getDecorView();
            headerId = activity.getResources().getIdentifier("chat_ui_main_header", "id", activity.getPackageName());
        }

        void start() {
            observer = decor.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
            main.post(this);
        }

        private void stopWatching() {
            if (observer == null) return;
            ViewTreeObserver current = observer.isAlive() ? observer : decor.getViewTreeObserver();
            if (current.isAlive()) current.removeOnPreDrawListener(this);
            observer = null;
            main.removeCallbacks(this);
        }

        @Override public boolean onPreDraw() {
            run();
            return true;
        }

        @Override public void run() {
            if (closed || card != null) return;
            if (room.isFinishing() || room.isDestroyed() || !Main.options.find(KEY).enabled) {
                close();
                return;
            }
            FrameLayout content = room.findViewById(android.R.id.content);
            if (content == null || content.getWidth() == 0 || content.getHeight() == 0) return;
            View header = headerId == 0 ? null : content.findViewById(headerId);
            if (header == null || !header.isShown()) return;
            String title = null;
            try {
                Object value = header.getClass().getMethod("getTitleString").invoke(header);
                if (value instanceof CharSequence) title = value.toString().trim();
            } catch (ReflectiveOperationException ignored) {}
            if (TextUtils.isEmpty(title)) return;
            stopWatching();
            show(content, title);
        }
        void close() {
            closed = true;
            stopWatching();
            main.removeCallbacks(fade);
            main.removeCallbacks(dismiss);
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
            content.addView(card,lp);
            if (ValueAnimator.areAnimatorsEnabled()) main.postDelayed(fade, 1330);
            main.postDelayed(dismiss, 1500);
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
