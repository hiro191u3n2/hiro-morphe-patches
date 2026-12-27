package app.zipper.knot;
import android.app.Activity;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.Log;
import java.lang.reflect.*;
import java.util.*;
import app.zipper.knot.utils.TimestampBadges;
import app.zipper.knot.utils.TimestampBadges$Slot;

public class SlotAudit {
 static void ok(boolean yes,String key){if(!yes)throw new AssertionError(key);}
 static int bound(LinearLayout row){
  int n=0;
  for(int i=0;i<row.getChildCount();i++){
   View v=row.getChildAt(i);
   if(v instanceof ImageView&&v.getVisibility()==View.VISIBLE&&v.hasOnClickListeners())n++;
  }
  return n;
 }
 public static void run(Activity a)throws Exception{
  Class<?> h=Class.forName("app.zipper.knot.hooks.UnsendProtector");
  Class<?> r=Class.forName("app.zipper.knot.ui.MessageReadSheet");
  r.getDeclaredMethod("show",android.content.Context.class,String.class,String.class,boolean.class);
  Method paint=h.getDeclaredMethod("lambda$applyUnsendIndicator$0",TextView.class,String.class,BitmapDrawable.class);paint.setAccessible(true);
  Method history=h.getDeclaredMethod("events");history.setAccessible(true);
  Map events=(Map)history.invoke(null);String msg="12345";events.put(msg,"20:21");
  int successful=0;
  for(boolean right:new boolean[]{false,true}){
   LinearLayout row=new LinearLayout(a);TextView stamp=new TextView(a);row.addView(stamp);
   TimestampBadges.setBubbleOnRight(stamp,right);
   BitmapDrawable d=new BitmapDrawable(a.getResources(),Bitmap.createBitmap(18,18,Bitmap.Config.ARGB_8888));
   stamp.setTag(0x7f7a0001,Collections.singleton(msg));
   TimestampBadges.set(stamp,TimestampBadges$Slot.SCHEDULED,d,"11:22");
   LinearLayout group=(LinearLayout)stamp.getParent();
   Object slot=stamp.getTag(0x7f7a0011);
   ok(slot!=null&&bound(group)==1,"clock");
   paint.invoke(null,stamp,msg,d);
   ok(bound(group)==2&&stamp.getTag(0x7f7a0011)==slot&&stamp.getTag(0x7f7a0010)!=null,"two targets");
   TimestampBadges.clear(stamp,TimestampBadges$Slot.UNSEND);
   stamp.setTag(0x7f7a0001,Collections.singleton("99999"));
   paint.invoke(null,stamp,msg,d);
   ok(stamp.getTag(0x7f7a0010)==null&&stamp.getTag(0x7f7a0011)==slot&&bound(group)==1,"stale");
   TimestampBadges.clear(stamp,TimestampBadges$Slot.SCHEDULED);
   ok(bound(group)==0&&stamp.getTag(0x7f7a0011)==null,"clear");
   successful++;
  }
  Log.i("KnotAudit","Timestamp slots sides="+successful+" clock/recall/recycled/cleared and four-argument sheet OK");
 }
}
