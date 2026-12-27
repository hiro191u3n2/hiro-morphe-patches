package app.zipper.knot;
import android.app.Activity;
import android.database.sqlite.SQLiteDatabase;
import android.os.FileObserver;
import android.widget.FrameLayout;
import android.util.Log;
import java.util.*;
import java.util.regex.*;
import java.lang.ref.*;
import java.lang.reflect.*;
public class Deep597 {
 static int checks;
 static void expect(boolean v,String what){checks++;if(!v)throw new AssertionError(what);}
 static final Pattern pattern=Pattern.compile("\\d{1,2}:\\d{2}");
 static String reference(String s,long t){
    Matcher m=pattern.matcher(s);
    if(!m.find())return null;
    int e=m.end();
    if(s.length()>=e+3&&s.charAt(e)==':'&&Character.isDigit(s.charAt(e+1))&&Character.isDigit(s.charAt(e+2)))return null;
    int v=(int)Math.floorMod(t%60000L+TimeZone.getDefault().getOffset(t),60000L)/1000;
    return s.substring(0,e)+":"+(v<10?"0":"")+v+s.substring(e);
 }
 static Object field(Class<?> c,String name)throws Exception{
    Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(null);
 }
 public static final class Cell {
    Cell x,y;
    float top;
    int width,height;
    boolean detached;
    public Cell aa(){if(detached)throw new IllegalStateException("gone");return x;}
    public Cell bb(){return y;}
    public long pos(long ignore){return Float.floatToIntBits(top)&0xffffffffL;}
    public long size(){return (long)width<<32|height;}
    Cell(int w,int h,int t){width=w;height=h;top=t;}
 }
 public static void run(Activity a)throws Exception {
    Random rng=new Random(597340);
    String[] p={"","　","7","a","12","١٢","０","𝟛","11:00:00","既読",":","::","12:3","1:34","：","3:60","00","💬","\ud835","\udfd9","中"};
    TimeZone original=TimeZone.getDefault();
    try{
      for(String zone:new String[]{"Asia/Tokyo","UTC","America/New_York","Europe/Amsterdam"}){
       TimeZone.setDefault(TimeZone.getTimeZone(zone));
       for(int j=0;j<2600;j++){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<5;i++)b.append(p[rng.nextInt(p.length)]);
        String s=b.toString();long time=j==0?Long.MIN_VALUE:j==1?Long.MAX_VALUE:rng.nextLong()%3800000000000L;
        expect(Objects.equals(reference(s,time),StockExtras.seconds(s,time)),"time "+j+" "+zone);
       }
      }
    }finally{TimeZone.setDefault(original);}
    Log.i("KnotAudit","QUANT clock differential="+checks);
    Map cache=(Map)field(Class.forName("app.zipper.knot.StockExtras$Reflection"),"classes");
    List<Class<?>> keys=new ArrayList<>();List<Object> values=new ArrayList<>();
    synchronized(cache){
      cache.clear();
      for(int i=1;i<=97;i++){
       Class<?> c=java.lang.reflect.Array.newInstance(String.class,new int[i]).getClass();
       keys.add(c);values.add(StockExtras.declared(c));
      }
      int retained=0;
      for(int i=0;i<96;i++){WeakReference r=(WeakReference)cache.get(keys.get(i));if(r!=null&&r.get()==values.get(i))retained++;}
      expect(cache.size()==96&&retained==95,"bounded 96 "+retained+" "+cache.size());
      ((WeakReference)cache.get(keys.get(96))).clear();
      expect(StockExtras.declared(keys.get(96))!=null&&cache.size()==96,"expired refill");
      Log.i("KnotAudit","QUANT method cache survivors="+retained);
    }
    for(int i=0;i<32;i++){
     int n=1+i%8;
     String q=i%2==0?"SELECT 'Aa'":"SELECT 'BB'";
     String x=DotStore.group(q,n,(i&2)==0);
     expect(x.contains(q)&&x.split(" UNION ALL ").length==n,"query arity");
    }
    for(boolean select:new boolean[]{false,true}){
     String x=DotStore.group("SELECT 'Aa'",5,select),y=DotStore.group("SELECT 'BB'",5,select);
     expect(!x.equals(y)&&x.contains("Aa")&&y.contains("BB"),"hash collision");
    }
    for(int i=0;i<16;i++)try(SQLiteDatabase db=SQLiteDatabase.create(null)){
     db.execSQL("CREATE TABLE contacts(mid TEXT"+((i&8)!=0?",is_official INTEGER":",contact_type INTEGER")+")");
     db.execSQL("CREATE TABLE chat(chat_id TEXT"+((i&2)!=0?",read_up TEXT":"")+((i&4)!=0?",message_count INTEGER,read_message_count INTEGER":"")+")");
     db.execSQL("CREATE TABLE chat_history(id INTEGER PRIMARY KEY,from_mid TEXT,server_id TEXT,created_time INTEGER,chat_id TEXT,type INTEGER"+((i&1)!=0?",read_count INTEGER":"")+")");
     DotStore.Snapshot snap=new DotStore.Snapshot(db,db,null,DotProbe.ME,a.getSharedPreferences("qa597",0),null);
     expect(snap.query.contains("h.read_count")==((i&1)!=0)&&snap.query.contains("c.read_up")==((i&2)!=0)&&snap.query.contains("c.message_count")==((i&4)!=0),"schema "+i);
     expect(snap.personal.contains("is_official")==((i&8)!=0),"contact mask "+i);
     try(android.database.Cursor c=db.rawQuery(snap.query,new String[]{DotProbe.A})){expect(c.getCount()==0,"empty");}
    }
    DotStore.trim();expect(DotStore.templates.isEmpty(),"trim");
    ChatDots.live=true;ChatDots.app=a.getApplication();DotRows.foreground(a,true);DotRows.watch(true);
    FileObserver db=DotRows.observer;expect(db!=null,"observe");
    db.onEvent(2,"unrelated");expect(!DotRows.posted.get(),"irrelevant");
    DotRows.running=true;
    for(int i=0;i<200;i++)db.onEvent(2,"naver_line-wal");
    expect(DotRows.posted.get()&&ChatDots.main.hasCallbacks(DotRows.fileChange),"burst");
    ChatDots.main.removeCallbacks(DotRows.fileChange);
    DotRows.fileChange.run();
    expect(!DotRows.posted.get()&&DotRows.dirty&&DotRows.full,"refresh once after overlap");
    DotRows.running=false;DotRows.dirty=false;
    db.onEvent(2,"contact");DotRows.background();db.onEvent(2,"read_notification");
    expect(!DotRows.posted.get()&&!ChatDots.main.hasCallbacks(DotRows.fileChange)&&!ChatDots.main.hasCallbacks(DotRows.load),"paused");
    ChatRows.localToWindow=Cell.class.getMethod("pos",long.class);
    ChatRows.size=Cell.class.getMethod("size");
    float s=a.getResources().getDisplayMetrics().density;
    int w=Math.round(360*s),h=Math.round(74*s),v=Math.round(800*s);
    FrameLayout host=new FrameLayout(a);host.layout(0,0,w,v);
    Cell root=new Cell(w,Math.round(400*s),0),other=new Cell(w,Math.round(330*s),0),wrap=new Cell(w,Math.round(640*s),0);
    wrap.x=root;wrap.y=other;
    Cell[] rows=new Cell[8];
    for(int i=0;i<8;i++){Cell cell=new Cell(w,h,Math.round(204*s));cell.x=cell.y=wrap;rows[i]=cell;}
    for(int frame=0;frame<800;frame++){
      other.top=Math.round(((frame&1)==0?130:260)*s);
      root.top=Math.round(((frame&2)==0?128:278)*s);
      wrap.detached=frame%13==0;
      ChatRows.begin();
      try{for(Cell cell:rows){
          ChatRows.Geometry g=ChatRows.geometry(cell,ChatRows.localToWindow,ChatRows.size);
          boolean visible=g.measure(host)==2&&g.contains(Math.round(62*s),Math.round(222*s),Math.round(8*s));
          expect(visible==((frame%4)==0&&!wrap.detached),"intersect "+frame);
      }}finally{ChatRows.end();}
    }
    expect(((Map)field(ChatRows.class,"bounds")).isEmpty()&&field(ChatRows.class,"insetHost")==null,"release host");
    for(Object f:(Object[])field(ChatRows.class,"clips")){
       Field k=f.getClass().getDeclaredField("key");k.setAccessible(true);expect(k.get(f)==null,"release path");
    }
    // A shared ancestor may clip only the short row. Alternate the heights
    // without ending the drawing pass to detect false cache hits.
    wrap.detached=false;root.top=0;other.top=0;
    wrap.height=h+6;wrap.top=Math.round(258*s);
    ChatRows.begin();
    try{for(int i=0;i<8;i++){
       rows[i].height=h+((i&1)*10);
       ChatRows.Geometry g=ChatRows.geometry(rows[i],ChatRows.localToWindow,ChatRows.size);
       expect((g.measure(host)==2&&g.contains(Math.round(62*s),Math.round(222*s),Math.round(8*s)))==((i&1)==1),"height "+i);
    }}finally{ChatRows.end();}
    Log.i("KnotAudit","QUANT verified="+checks+" contacts=16 rows=6400 parent replacement/observer burst/idle cleanup");
 }
}
