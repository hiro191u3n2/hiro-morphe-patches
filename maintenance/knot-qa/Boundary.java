package app.zipper.knot;
import android.app.Activity;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import org.json.JSONObject;
import java.lang.reflect.*;
import java.util.*;
import java.text.SimpleDateFormat;

public final class Boundary {
    static final String A="u11111111111111111111111111111111",B="u22222222222222222222222222222222";
    static final long N=1800000000000L,W=432000000L,S=87900000000000001L;
    int checked,errors;
    void check(boolean ok,String label) {
        checked++;
        if(!ok){errors++;if(errors<=20) Log.e("KnotAudit","MISSED "+label);}
    }
    public static void run(Activity a,int seed)throws Exception{
        Boundary b=new Boundary();
        b.history(seed);
        b.cards(a);
        b.requests();
        b.messages(a);
        b.partial(a);
        b.persistence();
        b.preferences(a);
        b.recovery(a);
        b.metadata(a);
        Log.i("KnotAudit","Boundary seed="+seed+" checks="+b.checked+" mismatches="+b.errors);
        if(b.errors!=0)throw new AssertionError("Boundary "+b.errors);
    }
    static JSONObject store(int count,long at)throws Exception{
        JSONObject rows=new JSONObject(),room=new JSONObject().put("m",rows);
        for(int i=1;i<=count;i++)rows.put(""+i,new JSONObject().put("r",new JSONObject()));
        ReceiptRetention.mark(room,A,at,count);
        return new JSONObject().put("c",new JSONObject().put("peer",room));
    }
    static JSONObject first(JSONObject root)throws Exception{
        return root.getJSONObject("c").getJSONObject("peer").getJSONObject("m").getJSONObject("1").getJSONObject("r").getJSONObject(A);
    }
    void history(int seed)throws Exception{
        JSONObject big=store(2048,N+839);
        long[] cpu=new long[9],wall=new long[9];
        for(int i=-3;i<cpu.length;i++){
            long start=System.nanoTime(),t=Debug.threadCpuTimeNanos();
            ReceiptRetention.Result result=ReceiptRetention.prune(big,N+999);
            long cost=Debug.threadCpuTimeNanos()-t,elapsed=System.nanoTime()-start;
            check(!result.changed&&big.getJSONObject("c").getJSONObject("peer").getJSONObject("m").length()==2048,"unexpected loss");
            if(i>=0){cpu[i]=cost;wall[i]=elapsed;}
        }
        Arrays.sort(cpu);Arrays.sort(wall);
        Log.i("KnotAudit","PRUNE 2048 cpuNS="+Arrays.toString(cpu)+" wallNS="+Arrays.toString(wall)+" jsonBytes="+big.toString().getBytes("UTF-8").length);
        TimeZone original=TimeZone.getDefault();
        Random random=new Random(seed);
        int correct=0,early=0,late=0;
        try{
            for(int offset:new int[]{0,540,-540,345,-270,765,-60}){
                for(int i=0;i<24;i++){
                    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
                    long at=N+random.nextInt(900000)*1000L+(i==0?0:i==1?999:random.nextInt(1000));
                    JSONObject x=new JSONObject(store(1,at).toString());
                    TimeZone.setDefault(new SimpleTimeZone(offset*60000,"test"));
                    ReceiptRetention.Result r=ReceiptRetention.prune(x,at+W-1);
                    boolean kept=x.getJSONObject("c").has("peer");
                    ReceiptRetention.prune(x,at+W);
                    boolean gone=!x.getJSONObject("c").has("peer");
                    if(!kept)early++;if(!gone)late++;
                    if(kept&&gone&&r.next==at+W)correct++;
                }
            }
            Log.i("KnotAudit","HISTORY exact="+correct+"/168 early="+early+" late="+late);
            check(correct==168,"zone and millisecond boundary");
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            for(Object v:new Object[]{null,JSONObject.NULL,false,"broken",-7,0,42.5}){
                JSONObject x=store(1,N);
                first(x).put("tMs",v);
                check(ReceiptRetention.prune(x,N+W-1).next==N+W,"legacy fallback "+v);
                check(ReceiptRetention.prune(x,N+W).changed&&!x.getJSONObject("c").has("peer"),"legacy expiry "+v);
            }
        }finally{TimeZone.setDefault(original);}
    }
    public static final class Request implements Parcelable {
        String id; boolean group;
        Request(String id,boolean group){this.id=id;this.group=group;}
        public String getChatId(){return id;}
        public boolean isGroup(){return group;}
        public int describeContents(){return 0;}
        public void writeToParcel(Parcel p,int flags){p.writeString(id);p.writeInt(group?1:0);}
        public static final Parcelable.Creator<Request> CREATOR=new Parcelable.Creator<Request>(){
            public Request createFromParcel(Parcel p){return new Request(p.readString(),p.readInt()!=0);}
            public Request[] newArray(int n){return new Request[n];}
        };
    }
    void cards(Activity a)throws Exception{
        Intent old=a.getIntent();
        Class<?> cl=Class.forName("app.zipper.knot.RoomRecipient$Visit");
        Constructor<?> ctor=cl.getDeclaredConstructor(Activity.class);ctor.setAccessible(true);
        Method show=cl.getDeclaredMethod("show",FrameLayout.class,String.class);show.setAccessible(true);
        Method close=cl.getDeclaredMethod("close");close.setAccessible(true);
        Method read=RoomRecipient.class.getDeclaredMethod("chatId",Activity.class);read.setAccessible(true);
        Field card=cl.getDeclaredField("card");card.setAccessible(true);
        FrameLayout host=a.findViewById(android.R.id.content);
        try{
            for(String alias:new String[]{"chatId","chat_id","extra-chat-id"}){
                Object visit=ctor.newInstance(a);
                try{
                    Intent i=new Intent().putExtra(alias,A);a.setIntent(i);
                    show.invoke(visit,host,"Test");
                    View panel=(View)card.get(visit);
                    ((Runnable)visit).run();
                    check(panel!=null&&panel.getParent()==host&&panel==card.get(visit),"kept "+alias);
                    i.putExtra(alias,B);
                    ((Runnable)visit).run();
                    check(panel.getParent()==null&&card.get(visit)==null,"mutated "+alias);
                }finally{close.invoke(visit);}
                for(String value:new String[]{A,B}){
                    a.setIntent(new Intent().putExtra(alias,value).putExtra("chatHistoryRequest",new Request(A,false)));
                    check(Objects.equals(value.equals(A)?A:null,read.invoke(null,a)),"request alias "+alias+" "+value.equals(A));
                }
            }
        }finally{a.setIntent(old);}
    }
    void requests(){
        int incorrect=0,cases=0;
        String group="c"+A.substring(1);
        String[] ids={null,A,B,group};
        for(String model:ids)for(String x:ids)for(String y:ids)for(String z:ids)for(int p=0;p<5;p++){
            String req=new String[]{null,A,B,"",group}[p];
            Intent i=new Intent();
            if(x!=null)i.putExtra("chatId",x);
            if(y!=null)i.putExtra("chat_id",y);
            if(z!=null)i.putExtra("extra-chat-id",z);
            if(p>0)i.putExtra("chatHistoryRequest",new Request(req,p==4));
            Set<String> unique=new HashSet<>(Arrays.asList(model,x,y,z,req));unique.remove(null);
            String target=p<3&&unique.size()==1?unique.iterator().next():null;
            String dot=A.equals(target)||B.equals(target)?target:null;
            cases++;
            if(!Objects.equals(target,RoomRecipient.resolveId(i,null,model))||
                !Objects.equals(dot,ChatDots.resolveId(i,null,model)))incorrect++;
        }
        Log.i("KnotAudit","ROUTING combinations="+cases+" errors="+incorrect);
        check(cases==1280&&incorrect==0,"route mismatch");
    }
    private static JSONObject binary(JSONObject msg,TimeZone from,TimeZone to)throws Exception{
        Method out=SettingsStore.class.getDeclaredMethod("writeMessage",java.io.DataOutputStream.class,LinkedHashMap.class,SimpleDateFormat.class,JSONObject.class);
        Method in=SettingsStore.class.getDeclaredMethod("readMessage",java.io.DataInputStream.class,String[].class,SimpleDateFormat.class);
        out.setAccessible(true);in.setAccessible(true);
        SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US);
        f.setTimeZone(from);
        LinkedHashMap<String,Integer> table=new LinkedHashMap<>();
        java.io.ByteArrayOutputStream buf=new java.io.ByteArrayOutputStream();
        out.invoke(null,new java.io.DataOutputStream(buf),table,f,msg);
        f.setTimeZone(to);
        java.io.DataInputStream raw=new java.io.DataInputStream(new java.io.ByteArrayInputStream(buf.toByteArray()));
        JSONObject restored=(JSONObject)in.invoke(null,raw,table.keySet().toArray(new String[0]),f);
        if(raw.available()!=0)throw new AssertionError("unused record data");
        return restored;
    }
    void persistence()throws Exception{
        TimeZone saved=TimeZone.getDefault(),utc=TimeZone.getTimeZone("UTC"),tokyo=TimeZone.getTimeZone("Asia/Tokyo");
        int exact=0;
        try{
            TimeZone.setDefault(utc);
            for(int i=0;i<24;i++){
                long at=N+1731L*i+333;
                JSONObject root=store(1,at);
                JSONObject messages=root.getJSONObject("c").getJSONObject("peer").getJSONObject("m");
                JSONObject old=messages.getJSONObject("1").put("sn","sender").put("c","body").put("ct","2027-01-15 08:00:00");
                JSONObject restored=binary(binary(old,utc,tokyo),tokyo,utc);
                messages.put("1",restored);
                check("body".equals(restored.optString("c"))&&"sender".equals(restored.optString("sn")),"preserve message");
                if(first(root).optLong("tMs")==at&&ReceiptRetention.prune(root,at+W-1).next==at+W&&ReceiptRetention.prune(root,at+W).changed)exact++;
            }
            Log.i("KnotAudit","BINARY exact="+exact+"/24");
            check(exact==24,"binary timestamp");
        }finally{TimeZone.setDefault(saved);}
    }
    void preferences(Activity a){
        SharedPreferences p=a.getSharedPreferences("route_probe",0);
        int faults=0;
        try {
            for(String field:new String[]{"tx","rx","noiseMode","clarity","echo","metrics","preset","strength","txFlags","rxFlags","peer"}){
                SharedPreferences.Editor e=p.edit().clear().putInt("speaker.tx",5).putInt("wired.tx",2).putInt("wired.rx",-2)
                  .putInt("wired.preset",0).putBoolean("wired.echo",true);
                if(field.equals("noiseMode"))e.putInt("wired."+field,1);
                else e.putString(field.equals("peer")?"peer."+CallProfile.digest(A):"wired."+field,"invalid");
                e.commit();
                try{
                    CallProfile v=new CallProfile(p,A);
                    v.select("speaker","old",true);
                    v.select("wired","next",false);
                    if(v.tx!=(field.equals("tx")?0:2)||v.rx!=(field.equals("rx")?0:-2)||v.speaker||v.echo==field.equals("echo"))faults++;
                    v.save();
                    v.select("speaker","old",true);
                    if(v.tx!=5||!v.speaker)faults++;
                }catch(ClassCastException ex){faults++;}
            }
        }finally{p.edit().clear().commit();}
        Log.i("KnotAudit","AUDIO corrupt=11 problems="+faults);
        check(faults==0,"route type fallback");
        try(SQLiteDatabase db=SQLiteDatabase.create(null)){
            Map<String,DotStore.State> rows=new HashMap<>();
            DotStore.Snapshot snap=new DotStore.Snapshot(db,null,null,B,p,null);
            snap.batch(Arrays.asList(A,B),N,30,rows);
            check(!rows.containsKey(A)&&rows.containsKey(B),"missing contacts incomplete");
        }
    }
    void recovery(Activity a){
        SharedPreferences p=a.getSharedPreferences("retry_probe",0);
        p.edit().clear().commit();
        boolean live=ChatDots.live;
        DotRows.background();
        try(SQLiteDatabase db=SQLiteDatabase.create(null)){
            ChatDots.live=true;
            DotRows.root=new java.lang.ref.WeakReference<>(a.getWindow().getDecorView());
            db.execSQL("CREATE TABLE chat_history(id INTEGER PRIMARY KEY,chat_id TEXT,from_mid TEXT,created_time INTEGER,server_id TEXT,type INTEGER)");
            db.execSQL("CREATE TABLE contacts(mid TEXT PRIMARY KEY,is_bot INTEGER)");
            db.execSQL("CREATE TABLE chat(chat_id TEXT PRIMARY KEY)");
            db.execSQL("INSERT INTO contacts VALUES(?,0)",new Object[]{A});
            db.execSQL("INSERT INTO chat_history VALUES(1,?,?,?,?,0)",new Object[]{A,A,N,S});
            DotStore.markOpened(db,p,A,N);
            check(DotRows.changed.contains(A)&&DotRows.pending!=0,"refresh open watermark");
            ChatDots.main.removeCallbacks(DotRows.load);DotRows.pending=0;DotRows.changed.clear();
            DotStore.markOpened(db,p,A,N);
            check(DotRows.changed.isEmpty()&&DotRows.pending==0,"ignore duplicate open");
            db.execSQL("UPDATE chat_history SET from_mid=?",new Object[]{B});
            DotStore.Snapshot s=new DotStore.Snapshot(db,db,null,B,p,null);
            SQLiteDatabase temp=SQLiteDatabase.create(null);
            s.ranges=temp;temp.close();
            Map<String,DotStore.State> out=new HashMap<>();
            s.batch(Collections.singletonList(A),N+3600000L,30,out);
            check(!out.containsKey(A),"range query interrupted");
            db.execSQL("CREATE TABLE read_message_range(chat_id TEXT,member_id TEXT,from_msg_id TEXT,to_msg_id TEXT)");
            db.execSQL("INSERT INTO read_message_range VALUES(?,?,?,?)",new Object[]{A,A,S-1,S});
            s.ranges=db;
            s.batch(Collections.singletonList(A),N+3600000L,30,out);
            check(out.containsKey(A)&&out.get(A).color==0xffff9200,"range query recovered");
        }finally{DotRows.background();ChatDots.live=live;p.edit().clear().apply();}
    }
    void metadata(Activity a) {
        SharedPreferences p=a.getSharedPreferences("metadata_probe",0);
        boolean[] armed={false},tripped={false};
        try(SQLiteDatabase db=SQLiteDatabase.create((database,driver,table,query)->{
            if(armed[0] && query.toString().contains("table_info(chat)")){
                armed[0]=false;tripped[0]=true;
                throw new android.database.sqlite.SQLiteException("transient schema read");
            }
            return new android.database.sqlite.SQLiteCursor(driver,table,query);
        })){
            db.execSQL("CREATE TABLE chat_history(id INTEGER PRIMARY KEY,chat_id TEXT,from_mid TEXT,created_time INTEGER,server_id INTEGER,type INTEGER)");
            db.execSQL("CREATE TABLE contacts(mid TEXT PRIMARY KEY,is_bot INTEGER)");
            db.execSQL("CREATE TABLE chat(chat_id TEXT PRIMARY KEY,read_up INTEGER,message_count INTEGER,read_message_count INTEGER)");
            db.execSQL("INSERT INTO contacts VALUES(?,0)",new Object[]{A});
            db.execSQL("INSERT INTO chat_history VALUES(1,?,?,?,?,0)",new Object[]{A,A,N,S});
            db.execSQL("INSERT INTO chat VALUES(?,?,1,1)",new Object[]{A,S});
            p.edit().clear().commit();
            armed[0]=true;
            Map<String,DotStore.State> rows=new HashMap<>();
            try{
                new DotStore.Snapshot(db,db,null,B,p,null).batch(Collections.singletonList(A),N,30,rows);
            }catch(android.database.sqlite.SQLiteException expected){
                if(!tripped[0])throw expected;
            }
            check(tripped[0],"metadata interruption reached");
            check(rows.isEmpty()&&p.getAll().isEmpty(),"metadata write barrier");
            for(int k=0;k<2;k++){
                DotStore.State s=new DotStore.Snapshot(db,db,null,B,p,null).state(A,N,30);
                check(s.color==0&&p.getLong("o"+A,0)==S&&!p.contains("n"+A),"metadata recovered");
            }
        }finally{p.edit().clear().commit();}
    }
    void partial(Activity a) {
        final Set<String> ids=new HashSet<>(Arrays.asList(A,B));
        DotRows.background();
        boolean live=ChatDots.live;
        ChatDots.live=true;
        DotRows.root=new java.lang.ref.WeakReference<>(a.getWindow().getDecorView());
        DotRows.observer=new FileObserver(a.getCacheDir().getPath()){public void onEvent(int e,String p){}};
        try {
            Map<String,DotStore.State> both=new HashMap<>();
            both.put(A,DotStore.NEW);both.put(B,DotStore.LATE);
            String account="u33333333333333333333333333333333";
            int token=DotRows.generation;
            DotRows.fetching=ids;
            DotRows.accept(both,token,account);
            check(DotRows.initialComplete&&!ChatDots.main.hasCallbacks(DotRows.recheck),"initial read");
            DotRows.fetching=ids;
            DotRows.accept(Collections.singletonMap(A,DotStore.NEW),token,account);
            check(DotRows.states.get(A)==DotStore.NEW&&!DotRows.states.containsKey(B),"partial stale cleared");
            check(!DotRows.initialComplete&&DotRows.retried&&ChatDots.main.hasCallbacks(DotRows.recheck),"partial retry scheduled");
            ChatDots.main.removeCallbacks(DotRows.recheck);
            DotRows.recheck.run();
            check(DotRows.pending!=0&&DotRows.full,"partial reload");
            ChatDots.main.removeCallbacks(DotRows.load);DotRows.pending=0;DotRows.full=false;
            DotRows.fetching=ids;
            DotRows.accept(Collections.singletonMap(A,DotStore.NEW),token,account);
            check(!ChatDots.main.hasCallbacks(DotRows.recheck),"no busy retry");
            DotRows.fetching=ids;
            DotRows.accept(both,token,account);
            check(DotRows.initialComplete&&DotRows.states.get(B)==DotStore.LATE,"partial recovered");
            DotRows.fetching=ids;
            DotRows.accept(Collections.emptyMap(),token,account);
            check(ChatDots.main.hasCallbacks(DotRows.recheck),"second outage");
            DotRows.background();
            DotRows.accept(both,token,account);
            check(DotRows.states.isEmpty()&&!ChatDots.main.hasCallbacks(DotRows.recheck),"no background retry");
        } finally { DotRows.background();ChatDots.live=live; }
    }
    void messages(Activity a){
        SharedPreferences p=a.getSharedPreferences("mixed_synthetic",0);
        for(String type:new String[]{"INTEGER","TEXT"}){
            p.edit().clear().commit();
            try(SQLiteDatabase db=SQLiteDatabase.create(null)){
                db.execSQL("CREATE TABLE chat_history(id INTEGER PRIMARY KEY,chat_id TEXT,from_mid TEXT,created_time "+type+",server_id TEXT,type INTEGER)");
                db.execSQL("CREATE INDEX timeline ON chat_history(chat_id,created_time,id)");
                db.execSQL("CREATE TABLE contacts(mid TEXT PRIMARY KEY,is_bot INTEGER)");
                db.execSQL("CREATE TABLE chat(chat_id TEXT PRIMARY KEY)");
                db.execSQL("INSERT INTO contacts VALUES(?,0)",new Object[]{A});
                db.execSQL("INSERT INTO chat_history VALUES(1,?,?,?,?,0),(2,?,?,?,?,0)",new Object[]{A,B,N+999,S,A,A,N/1000+1,S+1});
                DotStore.Snapshot snap=new DotStore.Snapshot(db,db,null,B,p,null);
                check(snap.state(A,N+2000,30).color==0xff06c755,"latest incoming "+type);
                Map<String,DotStore.State> results=new HashMap<>();
                snap.grouped(Arrays.asList(A,B),N+2000,30,results);
                check(results.get(A).color==0xff06c755,"grouped "+type);
                db.execSQL("UPDATE chat_history SET from_mid=? WHERE id=1",new Object[]{A});
                DotStore.markOpened(db,p,A,N+999);
                check(p.getLong("o"+A,0)==S,"cutoff "+type);
                DotStore.markOpened(db,p,A,N+1000);
                check(p.getLong("o"+A,0)==S+1,"watermark "+type);
                db.execSQL("INSERT INTO chat_history VALUES(3,?,?,?,?,0),(4,?,?,?,?,0)",new Object[]{A,A,N+2000,S+2,A,A,N/1000+2,S+3});
                DotStore.markOpened(db,p,A,N+2000);
                check(p.getLong("o"+A,0)==S+3,"tie "+type);
                db.execSQL("INSERT INTO chat_history VALUES(5,?,?,?,?,0)",new Object[]{A,A,N+2001,S+4});
                DotStore.markOpened(db,p,A,N+2001);
                check(p.getLong("o"+A,0)==S+4,"reverse "+type);
            }finally{p.edit().clear().commit();}
        }
    }
}
