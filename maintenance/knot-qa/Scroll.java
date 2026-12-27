package app.zipper.knot;
import android.app.Activity;
import android.widget.FrameLayout;
import android.graphics.*;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.Random;
public final class Scroll {
 public static final class Box {
  int w,h,reads;
  float x,y;
  Box parent;
  public Box a(){return parent;}
  public long pos(long ignored){reads++;return ((long)Float.floatToIntBits(x)<<32)|(Float.floatToIntBits(y)&0xffffffffL);}
  public long size(){return ((long)w<<32)|(h&0xffffffffL);}
 }
 public static void run(Activity a,int seed)throws Exception{
  float s=a.getResources().getDisplayMetrics().density;
  FrameLayout host=new FrameLayout(a);
  int w=Math.round(380*s),h=Math.round(800*s);
  host.layout(0,0,w,h);
  Box row=new Box(), list=new Box();
  row.w=list.w=w;row.h=Math.round(76*s);Box wrapper=new Box(); wrapper.w=w; wrapper.h=row.h+Math.round(8*s);
  wrapper.parent=list;row.parent=wrapper;
  ChatRows.localToWindow=Box.class.getMethod("pos",long.class);
  ChatRows.size=Box.class.getMethod("size");
  DotRows.Mark m=new DotRows.Mark(DotProbe.A);
  m.coord=new WeakReference<>(row);
  DotRows.states.put(DotProbe.A,DotStore.READ);
  int leak=0,missing=0,visible=0,checks=0,stale=0;
  Random rng=new Random(seed);
  for(int i=0;i<3000;i++){
   list.y=Math.round((i<1600?172:100+rng.nextInt(126))*s);
   list.h=Math.round((i<1600?704:638+rng.nextInt(93))*s)-(int)list.y;
   row.y=i<1600?(i<800?i:1599-i)*s:(i%3==0?243*s:rng.nextInt(h));
   row.x=i>=1600&&i%5==0?-rng.nextInt(Math.round(95*s)):0;
   wrapper.y=row.y-4*s;
   ChatRows.begin();
   boolean keep;
   try{keep=DotRows.placeModern(m,host);}finally{ChatRows.end();}
   if(!keep){m.hide();if(row.y<h)throw new AssertionError("row lost "+i);}
   Rect rect=m.getBounds();
   if(m.attached){
     visible++;
     if(rect.top<list.y||rect.bottom>list.y+list.h||rect.left<0||rect.right>w)leak++;
     if(Math.abs(rect.centerY()-(row.y+18.4*s))>2||Math.abs(rect.centerX()-(row.x+59.6*s))>2||m.color!=DotStore.ORANGE)stale++;
   }else if(row.y>list.y+2*s&&row.y+35*s<list.y+list.h&&row.x>=0)missing++;
   checks++;
  }
  // Same coordinates while the visible list shrinks and expands.
  row.y=174*s;row.x=0;wrapper.y=row.y-4*s;
  list.y=120*s;list.h=Math.round(520*s);DotRows.placeModern(m,host);boolean before=m.attached;
  list.y=205*s;DotRows.placeModern(m,host);boolean during=m.attached;
  list.y=120*s;DotRows.placeModern(m,host);boolean after=m.attached;
  Log.i("KnotAudit","SCROLL seed="+seed+" checks="+checks+" visible="+visible+" leak="+leak+" missing="+missing+" stale="+stale+" resize="+before+"/"+during+"/"+after);
  if(leak!=0||missing!=0||stale!=0||visible<800||!before||during||!after)throw new AssertionError("viewport");
  m.hide();
  android.view.ViewGroup holder=a.findViewById(android.R.id.content);
  FrameLayout cell=new FrameLayout(a),parent=new FrameLayout(a);
  android.widget.ImageView photo=new android.widget.ImageView(a);
  holder.addView(cell);cell.addView(parent);parent.addView(photo);
  cell.layout(0,0,w,row.h);parent.layout(0,0,w,row.h);
  int size=Math.round(48*s);photo.layout(8,8,8+size,8+size);
  DotRows.Mark classic=new DotRows.Mark(DotProbe.A);
  DotRows.root=new WeakReference<>(a.getWindow().getDecorView());ChatDots.live=true;
  DotRows.placeClassic(cell,classic);int x=classic.getBounds().centerX(),y=classic.getBounds().centerY();
  if(!classic.attached)throw new AssertionError("classic hidden");
  parent.setTranslationX(18);parent.scrollTo(0,3);photo.setTranslationY(9);
  if(!classic.anchor.changed(cell))throw new AssertionError("classic did not track parent");
  DotRows.placeClassic(cell,classic);
  if(x+18!=classic.getBounds().centerX()||y+6!=classic.getBounds().centerY())throw new AssertionError("classic offset");
  Log.i("KnotAudit","SCROLL classic nested translation OK");
  classic.hide();holder.removeView(cell);
 }
}
