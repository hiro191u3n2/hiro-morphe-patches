package app.zipper.knot;
import android.app.Activity;
import android.os.Debug;
import android.util.Log;
import android.widget.*;
import android.graphics.*;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import java.lang.reflect.*;
import java.lang.ref.*;
import java.util.regex.*;
public final class Perf597 {
 static String TAG="KnotAudit";
 static void ok(boolean p,String name){if(!p)throw new AssertionError(name);}
 static volatile long sink;
 static long parents;
 public static final class Coord {
  int w,h;float y;Coord parent;
  Coord(int w,int h,Coord p){this.w=w;this.h=h;parent=p;}
  public Coord ancestor(){parents++;return parent;}
  public long pos(long ignored){return Float.floatToRawIntBits(y)&0xffffffffL;}
  public long size(){return (long)w<<32|(long)h;}
 }
 interface Batch{long run()throws Exception;}
 static long bytes(){return Long.parseLong(Debug.getRuntimeStat("art.gc.bytes-allocated"));}
 static void series(String name,Batch fn)throws Exception{
  long[] cpu=new long[9],alloc=new long[9];
  for(int round=0;round<(name.equals("scroll")?2:1);round++){
  long key=fn.run();
  if(round==1)for(int w=0;w<90;w++){sink=fn.run();ok(sink==key,name+" settling");}
  for(int i=-4;i<9;i++){
   parents=0;
   long b=bytes(),c=Debug.threadCpuTimeNanos();
   long result=fn.run();
   long t=Debug.threadCpuTimeNanos()-c,d=bytes()-b;
   sink=result;ok(result==key,name+" differs");
   if(i>=0){cpu[i]=t;alloc[i]=d;}
  }
  Arrays.sort(cpu);Arrays.sort(alloc);
  Log.i(TAG,(round==0?"BENCH597 ":"WARM597 ")+name+" cpu="+cpu[4]+" bytes="+alloc[4]+" parents="+parents+" digest="+key+" ns="+Arrays.toString(cpu)+" alloc="+Arrays.toString(alloc));
  }
 }
 public static void run(Activity a)throws Exception{
  boolean old=a.getIntent().getBooleanExtra("legacy",false);
  float s=a.getResources().getDisplayMetrics().density;int w=Math.round(360*s),h=Math.round(78*s);
  FrameLayout host=new FrameLayout(a);host.layout(0,0,w,Math.round(860*s));
  ChatRows.localToWindow=Coord.class.getMethod("pos",long.class);
  ChatRows.size=Coord.class.getMethod("size");
  Coord top=null;
  for(int j=0;j<8;j++)top=new Coord(w,Math.round(840*s),top);
  Coord list=new Coord(w,Math.round(552*s),top);
  Coord[] items=new Coord[12];DotRows.Mark[] marks=new DotRows.Mark[items.length];
  for(int j=0;j<items.length;j++){
    items[j]=new Coord(w,h,new Coord(w,h,list));
    String id=String.format(Locale.ROOT,"u%032x",j+10);
    marks[j]=new DotRows.Mark(id);marks[j].coord=new WeakReference<>(items[j]);
    DotRows.states.put(id,DotStore.NEW);
  }
  series("scroll",()->{
    long sum=0;
    for(int pass=0;pass<96;pass++){
     list.y=Math.round((116+pass%37)*s);
     ChatRows.begin();
     try{for(int j=0;j<items.length;j++){
       items[j].y=items[j].parent.y=((j*72+pass*5)%830)*s;
       DotRows.Mark m=marks[j];ok(DotRows.placeModern(m,host),"row");
       Rect b=m.getBounds();
       if(m.attached){ok(b.top>=list.y&&b.bottom<=list.y+list.h,"clip");sum+=b.top+1;}
       else ok(items[j].y<list.y||items[j].y+37*s>list.y+list.h,"missing");
     }}finally{ChatRows.end();}
    }
    return sum;
  });
  if(!old)ok(parents<5000,"duplicate walk");
  for(DotRows.Mark m:marks)m.hide();
  DotRows.states.clear();
  String[] clocks={"午前 7:08","既読 16:55","09:14:00","既読","12:34 PM","7:01","09:23:11","未読"};
  series("clock",()->{long total=0;for(int i=0;i<3200;i++){String v=StockExtras.seconds(clocks[i&7],1767000000000L+i*1000L);if(v!=null)total+=v.hashCode();}return total;});
  try(SQLiteDatabase db=SQLiteDatabase.create(null)){
    db.execSQL("CREATE TABLE contacts(mid TEXT,contact_type INTEGER,bot_category INTEGER)");
    db.execSQL("CREATE TABLE chat(chat_id TEXT,read_up TEXT,message_count INTEGER,read_message_count INTEGER)");
    db.execSQL("CREATE TABLE chat_history(id INTEGER PRIMARY KEY,from_mid TEXT,read_count INTEGER)");
    DotStore.Snapshot snap=new DotStore.Snapshot(db,db,null,DotProbe.ME,a.getSharedPreferences("bench597",0),null);
    String q=snap.query;
    series("templates",()->{long total=0;for(int j=0;j<1200;j++)total+=DotStore.group(q,4+j%8,false).length();return total;});
  }
  int loads=0,retries=0,same=0;
  ChatDots.live=true;ChatDots.app=a.getApplication();
  for(int j=0;j<40;j++){
    DotRows.foreground(a,true);
    if(ChatDots.main.hasCallbacks(DotRows.load))loads++;
    if(ChatDots.main.hasCallbacks(DotRows.recheck))retries++;
    DotRows.background();
  }
  DotRows.foreground(a,true);
  android.view.ViewGroup parent=a.findViewById(android.R.id.content);
  FrameLayout cell=new FrameLayout(a);ImageView icon=new ImageView(a);cell.addView(icon);parent.addView(cell);
  cell.layout(0,0,w,h);icon.layout(8,8,8+Math.round(48*s),8+Math.round(48*s));
  DotRows.bind(cell,DotProbe.A);
  ok(ChatDots.main.hasCallbacks(DotRows.load),"first load");
  DotRows.states.put(DotProbe.A,DotStore.NEW);
  DotRows.watch(true);ok(DotRows.observer!=null,"observer");
  for(int j=0;j<40;j++){
   ChatDots.main.removeCallbacks(DotRows.load);DotRows.pending=0;
   DotRows.bind(cell,DotProbe.A);
   if(ChatDots.main.hasCallbacks(DotRows.load))same++;
  }
  Log.i(TAG,"QUANT empty40 loads="+loads+" rechecks="+retries+" cachedRebind40="+same);
  ok(old?loads==40&&retries==40&&same==40:loads+retries+same==0,"idle budget");
  DotRows.bind(cell,DotProbe.B);ok(ChatDots.main.hasCallbacks(DotRows.load),"new contact");
  DotRows.bind(cell,null);parent.removeView(cell);DotRows.background();ChatDots.live=false;
 }
}
