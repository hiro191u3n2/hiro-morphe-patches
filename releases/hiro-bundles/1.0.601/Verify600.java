package app.zipper.knot;
import android.app.*;
import android.content.*;
import android.database.sqlite.*;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.util.*;
import android.widget.FrameLayout;
import android.view.WindowInsets;
import java.util.*;
import java.text.SimpleDateFormat;
import org.json.JSONObject;
public final class Verify600 {
 static void ok(boolean v,String s){if(!v)throw new AssertionError(s);}
 static final class Host extends FrameLayout {
  WindowInsets wi;
  Host(Activity a,int top){super(a);
   wi=new WindowInsets.Builder().setSystemWindowInsets(android.graphics.Insets.of(0,top,0,0)).build();}
  public WindowInsets getRootWindowInsets(){return wi;}
 }
 public static final class Node {
  float scale,y,h; Node parent;
  Node(float s,float t,float height,Node next){scale=s;y=t*s;h=height*s;parent=next;}
  public Node ancestor(){return parent;}
  public long pos(long z){return Float.floatToIntBits(y)&0xffffffffL;}
  public long size(){return ((long)Math.round(scale*380)<<32)|Math.round(h);}
 }
 static boolean visible(Node n,Host host)throws Exception{
  ChatRows.Geometry g=ChatRows.geometry(n,ChatRows.localToWindow,ChatRows.size);
  return g.measure(host)==2 && g.contains(Math.round(60*n.scale),Math.round(n.y+18*n.scale),Math.round(8*n.scale));
 }
 public static void run(Activity a)throws Exception{
  float s=a.getResources().getDisplayMetrics().density;
  Host first=new Host(a,0), second=new Host(a,Math.round(45*s));
  for(Host h:new Host[]{first,second})h.layout(0,0,Math.round(s*380),Math.round(s*830));
  ChatRows.localToWindow=Node.class.getMethod("pos",long.class);ChatRows.size=Node.class.getMethod("size");
  for(int d:new int[]{1,24,25,58,129,256}){
   Node p=new Node(s,240,510,null);
   for(int i=1;i<d;i++)p=new Node(s,0,820,p);
   Node lo=new Node(s,208,76,p), hi=new Node(s,250,77,p),swap=new Node(s,60,76,null);
   ChatRows.begin();
   try{
    ok(!visible(lo,first)&&visible(hi,first),"bounds "+d);
    if(d==256)ok(!visible(new Node(s,250,77,new Node(s,250,77,p)),first),"memo depth");
    ok(visible(swap,first)&&!visible(swap,second)&&visible(swap,first),"window "+d);
   } finally {ChatRows.end();}
  }
  Notification n=new Notification.Builder(a,"synthetic").setSmallIcon(Icon.createWithResource(a,android.R.drawable.ic_dialog_info)).build();
  Notification old=LineGreenIcon.recolor(a,n);ok(old!=n,"first");
  java.lang.reflect.Field fld=LineGreenIcon.class.getDeclaredField("images");fld.setAccessible(true);
  LruCache<?,Bitmap> cache=(LruCache<?,Bitmap>)fld.get(null);
  for(Bitmap b:cache.snapshot().values())b.recycle();
  ok(LineGreenIcon.recolor(a,n)!=n,"recover");
  ok(cache.size()>0&&!cache.snapshot().values().iterator().next().isRecycled(),"cached");
  String mid="u11111111111111111111111111111111";
  SharedPreferences p=a.getSharedPreferences("synthetic600",0);
  for(String col:new String[]{"INTEGER","TEXT"})try(SQLiteDatabase db=SQLiteDatabase.create(null)){
   p.edit().clear().commit();
   db.execSQL("CREATE TABLE chat_history(id INTEGER PRIMARY KEY,chat_id TEXT,from_mid TEXT,created_time "+col+",server_id TEXT,type INTEGER)");
   for(Object[] r:new Object[][]{{1788888888000L,"251"},{"bad","252"},{"1788888888888bad","253"},{1788888888001L,"254xyz"},{1788888888001L,"9223372036854775808"}})
    db.execSQL("INSERT INTO chat_history VALUES(NULL,?,?,?,?,0)",new Object[]{mid,mid,r[0],r[1]});
   DotStore.markOpened(db,p,mid,1788888889000L);
   ok(p.getLong("o"+mid,0)==251,"cutoff "+col);
   db.execSQL("INSERT INTO chat_history VALUES(NULL,?,?,1788888888240,'256',27)",new Object[]{mid,mid});
   DotStore.markOpened(db,p,mid,1788888889000L);
   ok(p.getLong("o"+mid,0)==251,"excluded message "+col);
   db.execSQL("CREATE TABLE read_message_range(chat_id TEXT,member_id TEXT,from_msg_id "+col+",to_msg_id "+col+")");
   var rf=DotStore.class.getDeclaredField("RANGE");rf.setAccessible(true);
   String rs=(String)rf.get(null);
   for(String[] v:new String[][]{{"0","251","1"},{"251","252","0"},{"250","251oops","0"},{"bad","251","0"},{"0","9223372036854775808","0"}}){
    db.execSQL("DELETE FROM read_message_range");
    db.execSQL("INSERT INTO read_message_range VALUES(?,?,?,?)",new Object[]{mid,mid,v[0],v[1]});
    try(android.database.Cursor c=db.rawQuery(rs,new String[]{mid,mid,"251","251"})){
      ok(c.moveToFirst()==v[2].equals("1"),"range "+col+" "+v[0]+" "+v[1]);
    }
   }
  }
  SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US);
  String label="2026-12-28 10:15:22";
  JSONObject item=new JSONObject().put("t",label);ReceiptRetention.restoreTime(item,253402300800000L);
  ok(!item.has("tMs"),"time restore"); item.put("tMs",253402300800000L);
  ok(ReceiptRetention.saveTime(f,label,item)==f.parse(label).getTime(),"time save");
  for(String invalid:new String[]{"2026-12-28 10:15:22bad","10000-01-01 00:00:00","2026-02-30 10:15:22"})
   ok(ReceiptRetention.saveTime(f,invalid,item)==0,"legacy invalid "+invalid);
  Log.i("KnotAudit","K601 PASS range bounds and ignored types INTEGER and TEXT");
  Log.i("KnotAudit","K600 LEGACY PASS invalid date, year, trailing text");
  Log.i("KnotAudit","K600 PASS depth+windows, recycled notice bitmap, SQL opening integer+text, invalid receipt");
 }
}
