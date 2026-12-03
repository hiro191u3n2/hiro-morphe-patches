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
        final int inputAreaId;
        final int inputBarId;
        final int messagesId;
        final int[] contentLocation = new int[2];
        final int[] anchorLocation = new int[2];
        final android.graphics.Rect visibleArea = new android.graphics.Rect();
        View inputArea;
        FrameLayout cardParent;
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
            headerId = viewId("chat_ui_main_header");
            inputAreaId = viewId("chat_ui_message");
            inputBarId = viewId("chat_ui_input_bar_container");
            messagesId = viewId("chat_ui_main_content_area");
        }

        private int viewId(String name) {
            return room.getResources().getIdentifier(name, "id", room.getPackageName());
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
            if (closed) return;
            if (card != null) {
                positionCard();
                return;
            }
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
            int availableWidth = content.getWidth() - content.getPaddingLeft() - content.getPaddingRight();
            int availableHeight = content.getHeight() - content.getPaddingTop() - content.getPaddingBottom();
            if (availableWidth <= 0 || availableHeight <= 0) return;
            int width = Math.min(dp(560), Math.round(availableWidth * 0.92f));
            boolean compact = width < dp(300) || availableHeight < dp(240);
            int horizontalPadding = dp(compact ? 12 : 20);
            int verticalPadding = dp(compact ? 10 : 20);
            int avatarSize = Math.min(dp(compact ? 60 : 80), width / 4);
            int gap = dp(compact ? 10 : 16);
            boolean dark = (room.getResources().getConfiguration().uiMode &
                    Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            int ink = dark ? Color.WHITE : 0xff17232b;

            card = new LinearLayout(room);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding);
            card.setBackground(shape(dark ? 0xb824292e : 0xb8ffffff, 24));
            card.setElevation(dp(5));
            card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

            FrameLayout avatar = new FrameLayout(room);
            avatar.setBackground(shape(dark ? 0xff4c6561 : 0xffcbe5df, 40));
            avatar.setClipToOutline(true);
            TextView initial = new TextView(room);
            initial.setGravity(Gravity.CENTER);
            initial.setTextSize(compact ? 26 : 32);
            initial.setTextColor(ink);
            java.text.BreakIterator it = java.text.BreakIterator.getCharacterInstance();
            it.setText(title);
            initial.setText(title.substring(0, it.next()));
            avatar.addView(initial, new FrameLayout.LayoutParams(-1, -1));
            ImageView picture = new ImageView(room);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatar.addView(picture, new FrameLayout.LayoutParams(-1, -1));
            card.addView(avatar, new LinearLayout.LayoutParams(avatarSize, avatarSize));

            TextView name = new TextView(room);
            name.setText(title);
            name.setTextColor(ink);
            name.setTextSize(compact ? 40 : 48);
            name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            name.setMaxLines(availableHeight < dp(160) ? 1 : 3);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMaxWidth(Math.max(1, width - 2 * horizontalPadding - gap - avatarSize));
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(-2, -2);
            textParams.setMarginStart(gap);
            card.addView(name, textParams);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(availableHeight, View.MeasureSpec.AT_MOST));
            cardParent = content;
            content.addView(card, lp);
            positionCard();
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

        private View visibleChild(int id) {
            View child = id == 0 ? null : cardParent.findViewById(id);
            return child != null && child.isShown() && child.getHeight() > 0 ? child : null;
        }

        private void positionCard() {
            // The input area's position includes LINE's reply preview and moving IME insets.
            // Read both views in the same window space, including ancestor translations.
            cardParent.getLocationInWindow(contentLocation);
            int parentTop = contentLocation[1] + cardParent.getPaddingTop();
            int bottom = cardParent.getHeight() - cardParent.getPaddingTop() - cardParent.getPaddingBottom();
            if (inputArea == null || !inputArea.isAttachedToWindow() || !inputArea.isShown() || inputArea.getHeight() == 0) {
                inputArea = visibleChild(inputAreaId);
            }
            View anchor = inputArea != null && inputArea.isShown() && inputArea.getHeight() > 0 ? inputArea : visibleChild(inputBarId);
            if (anchor != null) {
                anchor.getLocationInWindow(anchorLocation);
                bottom = Math.min(bottom, anchorLocation[1] - parentTop);
            } else {
                View messages = visibleChild(messagesId);
                if (messages != null) {
                    messages.getLocationInWindow(anchorLocation);
                    bottom = Math.min(bottom, anchorLocation[1] - parentTop + messages.getHeight());
                } else if (cardParent.getLocalVisibleRect(visibleArea)) {
                    bottom = Math.min(bottom, visibleArea.bottom - cardParent.getPaddingTop());
                }
            }
            bottom = Math.max(0, bottom - dp(8));
            int height = Math.max(1, card.getMeasuredHeight());
            float scale = Math.min(1f, (float) bottom / height);
            card.setPivotX(card.getMeasuredWidth() / 2f);
            card.setPivotY(0f);
            card.setScaleX(scale);
            card.setScaleY(scale);
            card.setTranslationY(bottom - height * scale);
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
