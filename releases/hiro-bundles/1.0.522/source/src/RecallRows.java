package app.zipper.knot;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.*;

/** All view changes run on the binding/UI thread. The original message and its listeners stay intact. */
public final class RecallRows {
    private static final int ROW=0x7f7a5711, PAINT=0x7f7a5712, CELL=0x7f7a5713;
    private static final int KNOT_IDS=0x7f7a0001;
    private static final Map<Object,WeakReference<View>> decorated=new WeakHashMap<>();
    private static volatile Ids ids;
    private static final class Ids {
        final int avatar, sender, reads, error, text, image, video, content, timestamp, body;
        Ids(Context c) {
            avatar=id(c,"chat_ui_row_thumbnail");
            sender=id(c,"chat_ui_row_sender");
            reads=id(c,"chat_ui_row_read_count");
            error=id(c,"chat_ui_row_send_error_icon_image");
            text=id(c,"chat_ui_text_message_balloon_root");
            image=id(c,"chat_ui_row_image_balloon_root");
            video=id(c,"chat_ui_row_video_balloon_root");
            content=id(c,"chat_ui_row_message_layout");
            timestamp=id(c,"chat_ui_row_timestamp");
            body=id(c,"chat_ui_message_text");
        }
        private int id(Context c,String name) {
            return c.getResources().getIdentifier(name,"id",c.getPackageName());
        }
    }
    public static void configure(Context c) {
        try {
            if("jp.naver.line.android".equals(c.getPackageName())) ids=new Ids(c);
        } catch(Throwable ignored) {}
    }
    private static Ids resources(View v) {
        Ids current=ids;
        if(current==null || current.timestamp==0) ids=current=new Ids(v.getContext());
        return current;
    }
    private static View find(View v,int id) { return id==0 ? null : v.findViewById(id); }
    public static void before(Object holder) {
        try {
            if(decorated.isEmpty()) return;
            WeakReference<View> ref=decorated.remove(holder);
            if(ref!=null) reset(ref.get());
        } catch(Throwable ignored) {}
    }
    private static void reset(View root) {
        if(root==null) return;
        Object old=root.getTag(PAINT);
        if(old instanceof Mark) {
            root.setTag(PAINT,null);
            ((Mark)old).release();
        }
    }
    public static void bind(Object holder,View root) {
        if(root==null) return;
        try {
            reset(root);
            if(root.getTag(ROW)!=holder) root.setTag(ROW,holder);
        } catch(Throwable ignored) {}
    }
    private static View root(View v) {
        for(int n=0;n<24 && v!=null;n++) {
            if(v.getTag(ROW)!=null) return v;
            ViewParent next=v.getParent();
            v=next instanceof View ? (View)next : null;
        }
        return null;
    }
    private static boolean peer(View row,Ids i) {
        return (find(row,i.avatar)!=null || find(row,i.sender)!=null)
            && find(row,i.reads)==null && find(row,i.error)==null;
    }
    /** Called at the original indicator entry and again for deferred indicator work. */
    public static boolean show(TextView stamp,String id) {
        View row=null;
        try {
            Object tagged=stamp.getTag(KNOT_IDS);
            if(!(tagged instanceof Set) || !((Set<?>)tagged).contains(id)) return false;
            row=root(stamp);
            if(row==null) return false;
            if(!RecallOptions.enabled(RecallOptions.PEER)) { reset(row); return false; }
            Ids i=resources(row);
            if(!peer(row,i)) { reset(row); return false; }
            Object old=row.getTag(PAINT);
            if(old instanceof Mark && id.equals(((Mark)old).id)) return true;
            reset(row);
            View bubble=find(row,i.text);
            boolean text=bubble!=null && bubble.getVisibility()==View.VISIBLE;
            if(!text) {
                bubble=find(row,i.image);
                if(bubble==null || bubble.getVisibility()!=View.VISIBLE) bubble=find(row,i.video);
                if(bubble==null || bubble.getVisibility()!=View.VISIBLE) bubble=find(row,i.content);
            }
            if(bubble==null || bubble.getVisibility()!=View.VISIBLE) return false;
            Mark mark=new Mark(bubble,id,text);
            row.setTag(PAINT,mark);
            decorated.put(row.getTag(ROW),new WeakReference<>(row));
            mark.attach();
            return true;
        } catch(Throwable e) { reset(row); return false; }
    }

    // The native image grid has separate marks per attachment. Never paint unrelated cells.
    public static void clearCell(FrameLayout cell) {
        try {
            Object m=cell.getTag(CELL);
            if(m instanceof Mark){cell.setTag(CELL,null); ((Mark)m).release();}
        } catch(Throwable ignored) {}
    }
    public static boolean nativeBadge(boolean recalled,FrameLayout cell,Object value) {
        if(!recalled || !(value instanceof String)) return recalled;
        try {
            View row=root(cell);
            if(row==null || !RecallOptions.enabled(RecallOptions.PEER) || !peer(row,resources(row))) return true;
            Mark mark=new Mark(cell,(String)value,false);
            cell.setTag(CELL,mark);
            mark.attach();
            return false;
        } catch(Throwable e) {clearCell(cell); return true;}
    }

    /** Header occupies its own line above the original text, even with a one-character message. */
    private static final class Mark extends Drawable implements View.OnLayoutChangeListener {
        final View view;
        final String id;
        final boolean text,relative;
        final int a,top,b,bottom,minimum,extra,headingWidth;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float density,em;
        final Drawable original;
        final ColorFilter saved;
        final ColorFilter tint = new PorterDuffColorFilter(0x40FF0000,PorterDuff.Mode.SRC_ATOP);
        final String label="送信取消";
        final Path arrow=new Path();
        final boolean dark;
        boolean filtered;
        Mark(View target,String id,boolean text) {
            this.view=target; this.id=id; this.text=text;
            Resources res=target.getResources();
            density=res.getDisplayMetrics().density;
            em=12.5f*res.getDisplayMetrics().scaledDensity;
            View body=text ? find(target,resources(target).body) : null;
            dark=body instanceof TextView ? Color.luminance(((TextView)body).getCurrentTextColor())>.45f :
                    (res.getConfiguration().uiMode & 0x30)==0x20;
            relative=target.isPaddingRelative();
            a=relative?target.getPaddingStart():target.getPaddingLeft();
            b=relative?target.getPaddingEnd():target.getPaddingRight();
            top=target.getPaddingTop(); bottom=target.getPaddingBottom();
            minimum=target.getMinimumWidth();
            original=target.getBackground();
            saved=original==null?null:original.getColorFilter();
            p.setTextSize(em);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            extra=(int)Math.ceil(p.descent()-p.ascent()+4*density);
            headingWidth=(int)Math.ceil(p.measureText(label)+em*1.4f+22*density);
        }
        void padding(int t) {
            if(relative) view.setPaddingRelative(a,t,b,bottom);
            else view.setPadding(a,t,b,bottom);
        }
        void attach() {
            if(text) {
                if(original!=null) {
                    // LINE uses StateListDrawable. It can report a null filter while its
                    // active state remains tinted. Never recolor a shared selector.
                    Drawable.ConstantState source=original.getConstantState();
                    if(source!=null) {
                        replacement=source.newDrawable(view.getResources(),view.getContext().getTheme()).mutate();
                        replacement.setLevel(original.getLevel());
                        view.setBackground(replacement);
                        replacement.setColorFilter(tint);
                    } else {
                        filtered=true;
                        original.mutate().setColorFilter(tint);
                    }
                } else {
                    GradientDrawable pink=new GradientDrawable();
                    pink.setCornerRadius(16*density);
                    pink.setColor(0x40ff0000);
                    view.setBackground(pink);
                    replacement=pink;
                }
                padding(top+extra);
                view.setMinimumWidth(Math.max(minimum,headingWidth));
            }
            view.addOnLayoutChangeListener(this);
            setBounds(0,0,view.getWidth(),view.getHeight());
            view.getOverlay().add(this);
        }
        Drawable replacement;
        void release() {
            view.removeOnLayoutChangeListener(this);
            view.getOverlay().remove(this);
            if(text) {
                if(filtered) original.setColorFilter(saved);
                if(replacement!=null && view.getBackground()==replacement) view.setBackground(original);
                padding(top);
                view.setMinimumWidth(minimum);
            }
        }
        @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
            setBounds(0,0,r-l,b-t);
        }
        @Override public void draw(Canvas c) {
            float w=getBounds().width(),h=getBounds().height();
            if(w<=0 || h<=0) return;
            p.setStyle(Paint.Style.FILL);
            if(!text) {
                p.setColor(0x40ff0000);
                c.drawRoundRect(0,0,w,h,10*density,10*density,p);
            }
            float y=text? Math.max(0,Math.min(top,9*density)*.70f) : 3*density;
            float left=text?11*density:7*density;
            float scale=Math.min(1f,(w-2*left)/(headingWidth-22*density));
            if(scale<=0) return;
            int save=c.save();
            c.translate(left,y);
            c.scale(scale,scale);
            if(!text) {
                p.setColor(0xfaffdddd);
                c.drawRoundRect(-4*density,0,headingWidth-18*density,extra,6*density,6*density,p);
            }
            p.setColor(text&&dark ? 0xffffadad : 0xffad1017);
            float mid=extra*.5f;
            c.drawText(label,1.35f*em,mid-(p.ascent()+p.descent())*.5f,p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(.14f*em);
            arrow.reset();
            arrow.moveTo(.32f*em,mid-.45f*em);
            arrow.lineTo(.06f*em,mid-.2f*em);
            arrow.lineTo(.32f*em,mid+.05f*em);
            arrow.moveTo(.08f*em,mid-.2f*em);
            arrow.lineTo(.62f*em,mid-.2f*em);
            arrow.cubicTo(1.07f*em,mid-.2f*em,1.07f*em,mid+.38f*em,.62f*em,mid+.38f*em);
            arrow.lineTo(.32f*em,mid+.38f*em);
            c.drawPath(arrow,p);
            c.restoreToCount(save);
        }
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public void setAlpha(int value){p.setAlpha(value);}
        @Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}
    }
}
