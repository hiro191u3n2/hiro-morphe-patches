package app.zipper.knot;
import android.content.*;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.system.Os;
import android.system.StructStat;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import app.zipper.knot.utils.LineDBUtils;
import java.io.File;
import java.util.*;
import org.json.JSONObject;

/** Local database reads on a serial worker. Never write to a LINE table or send a read. */
final class DotStore {
    static final int GREEN=0xff06c755, ORANGE=0xffff9200, RED=0xffef3641;
    static final class State {
        final int color;
        final long expires;
        State(int c,long t){color=c;expires=t;}
    }
    static final State CLEAR=new State(0,0),NEW=new State(GREEN,0),READ=new State(ORANGE,0),LATE=new State(RED,0);
    static State evaluate(boolean incoming,long id,long sent,long opened,boolean read,long peer,long now,int minutes){
        if(id<=0||sent<=0||sent>253402300799999L)return CLEAR;
        if(incoming)return id>opened?NEW:CLEAR;
        if(read||peer>=id)return READ;
        long deadline=sent+minutes*60000L;
        return now>=deadline?LATE:new State(0,deadline);
    }
    static boolean direct(String m){
        return ChatRows.direct(m);
    }
    private static final ChatRows.Serial worker=new ChatRows.Serial("KnotChatDots");
    static void trim(){
        synchronized(templates){templates.clear();java.util.Arrays.fill(recentSql,null);contactMask=-1;contactSql=null;}
        synchronized(Schema.class){schemas.clear();}
    }
    static SharedPreferences prefs(Context context,String account){
        return context.getSharedPreferences("hiro_chat_marks_v1_"+account,Context.MODE_PRIVATE);
    }
    static long sequence(SharedPreferences p,String key){
        try{return p.getLong(key,0);}
        catch(ClassCastException wrongType){
            // Some restored preferences encode IDs as decimal strings or ints.
            // Do not truncate 64-bit IDs or reset a valid higher watermark.
            Object value=p.getAll().get(key);
            if(value instanceof Long||value instanceof Integer)return Math.max(0L,((Number)value).longValue());
            if(value instanceof String)try{return Math.max(0L,Long.parseLong((String)value));}
            catch(NumberFormatException ignored){}
            return 0L;
        }
    }
    static boolean advance(SharedPreferences p,String key,long id){
        if(id<=sequence(p,key))return false;
        p.edit().putLong(key,id).apply();
        return true;
    }
    // Drain only adjacent receipts. A list read or a room open is a FIFO barrier.
    static final class Receipt implements Runnable {
        final String peer,account;
        final long sequence;
        Receipt(String owner,String mid,long id){account=owner;peer=mid;sequence=id;}
        boolean adjacent(Runnable r){return r instanceof Receipt && account.equals(((Receipt)r).account);}
        public void run(){
            try{
                String self=account;
                if(!direct(self))return;
                SharedPreferences p=prefs(ChatDots.app,self);
                if(!adjacent(worker.getQueue().peek())){
                    if(!self.equals(peer)&&advance(p,"r"+peer,sequence)&&ChatDots.live)
                        ChatDots.main.post(()->DotRows.requestOne(peer));
                    return;
                }
                Map<String,Long> updates=new HashMap<>();
                updates.put(peer,sequence);
                for(int i=1;i<64;i++){
                    Runnable next=worker.getQueue().peek();
                    if(!adjacent(next))break;
                    Receipt r=(Receipt)worker.getQueue().poll();
                    updates.merge(r.peer,r.sequence,Math::max);
                }
                updates.remove(self);
                applyBatch(p,updates);
                if(!updates.isEmpty()&&ChatDots.live) ChatDots.main.post(()->{
                    for(String id:updates.keySet())DotRows.requestOne(id);
                });
            }catch(Exception ignored){}
        }
    }
    static void applyBatch(SharedPreferences p,Map<String,Long> updates){
        SharedPreferences.Editor editor=null;
        for(Iterator<Map.Entry<String,Long>> it=updates.entrySet().iterator();it.hasNext();){
            Map.Entry<String,Long> row=it.next();
            String key="r"+row.getKey();
            if(sequence(p,key)>=row.getValue()){it.remove();continue;}
            if(editor==null)editor=p.edit();
            editor.putLong(key,row.getValue());
        }
        if(editor!=null)editor.apply();
    }
    static void receipt(String mid,long id){
        if(!direct(mid)||id<=0)return;
        // Bind the sender's account to this event, not to the time when the queue drains.
        String owner=LineDBUtils.getMyMid();
        if(direct(owner)&&!owner.equals(mid))worker.execute(new Receipt(owner,mid,id));
    }
    static void opened(String mid,long at){
        final String owner;
        try{owner=LineDBUtils.getMyMid();}
        catch(RuntimeException|LinkageError unavailable){return;}
        if(!direct(owner)||owner.equals(mid))return;
        worker.execute(()->markForOwner(mid,at,owner,true));
    }
    static void markForOwner(String mid,long at,String owner,boolean retry){
        try(SQLiteDatabase db=open(ChatDots.app,"naver_line")){
            if(!owner.equals(LineDBUtils.getMyMid()))return;
            if(db!=null){
                markOpened(db,prefs(ChatDots.app,owner),mid,at);
                return;
            }
        }catch(Exception ignored){}
        // A single retry with the original cutoff cannot clear a later reply.
        if(retry)ChatDots.main.postDelayed(()->worker.execute(()->markForOwner(mid,at,owner,false)),350);
    }
    // Pick the newest in native order and one competing candidate. INTEGER
    // timelines can place all millisecond rows ahead of all second rows.
    // For modern decimal TEXT the raw prefix is chronological, except a
    // whole second can tie its 000 millisecond form. Bound the second seek
    // to that prefix. Only the two finalists need a normalized comparison.
    private static final String MILLIS="CASE WHEN CAST(h.created_time AS INTEGER)<100000000000 "+
            "THEN CAST(h.created_time AS INTEGER)*1000 ELSE CAST(h.created_time AS INTEGER) END";
    static String latest(String args,String columns,String source,String result) {
        String common="SELECT "+columns+",h.created_time AS raw_time,h.id AS local_id,"+
                MILLIS+" AS time_ms FROM chat_history h "+source;
        String order=" ORDER BY h.created_time DESC,h.id DESC LIMIT 1";
        return "WITH args AS ("+args+"), top_row AS ("+common+order+"), "+
            "alternate AS ("+common+" AND h.created_time < (SELECT CASE WHEN typeof(raw_time)='text' "+
            "THEN substr(raw_time,1,10)||'!' ELSE 100000000000 END FROM top_row)"+order+"), "+
            "recent AS (SELECT * FROM top_row UNION ALL SELECT * FROM alternate ORDER BY time_ms DESC,local_id DESC LIMIT 1) "+
            result;
    }
    private static final String LAST_INCOMING=latest("SELECT ? AS peer,? AS cutoff","h.server_id AS sid",
            "WHERE h.chat_id=(SELECT peer FROM args) AND h.from_mid=(SELECT peer FROM args) AND "+
            MILLIS+"<=CAST((SELECT cutoff FROM args) AS INTEGER) AND CAST(h.server_id AS INTEGER)>0",
            "SELECT sid FROM recent");
    static void markOpened(SQLiteDatabase db,SharedPreferences p,String mid,long at){
        // Preserve the original cutoff even on a retry.
        try(Cursor c=db.rawQuery(LAST_INCOMING,new String[]{mid,Long.toString(at)})){
            if(c.moveToFirst()&&advance(p,"o"+mid,c.getLong(0))&&ChatDots.live){
                // A delayed open can finish after list resume. Re-read only that
                // row so a newer incoming reply still wins over this watermark.
                Runnable refresh=()->{if(DotRows.weakRootActive())DotRows.requestOne(mid);};
                if(Looper.myLooper()==Looper.getMainLooper())refresh.run();
                else ChatDots.main.post(refresh);
            }
        }
    }
    static SQLiteDatabase open(Context context,String name){
        try {
            File path=context.getDatabasePath(name);
            if(path.isFile())return SQLiteDatabase.openDatabase(path.getPath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS);
        }catch(Throwable ignored){}
        return null;
    }
    // Only table metadata survives a pass. Never cache a handle, row or receipt.
    // A replaced file or account changes the key even if the schema cookie is the same.
    private static final LinkedHashMap<String,Schema> schemas=new LinkedHashMap<String,Schema>(8,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,Schema> entry){return size()>4;}
    };
    static final class Schema {
        final Map<String,Set<String>> tables=new HashMap<>();
        static synchronized Schema of(SQLiteDatabase db,String self){
            if(db==null||":memory:".equalsIgnoreCase(db.getPath()))return new Schema();
            try{
                String path=db.getPath();
                StructStat s=Os.stat(path);
                long version=DatabaseUtils.longForQuery(db,"PRAGMA schema_version",null);
                String key=self+":"+s.st_dev+":"+s.st_ino+":"+version+":"+path;
                Schema schema=schemas.get(key);
                if(schema==null){schema=new Schema();schemas.put(key,schema);}
                return schema;
            }catch(Exception ignored){return new Schema();}
        }
        synchronized Set<String> columns(SQLiteDatabase db,String name){
            if(db==null)return Collections.emptySet();
            Set<String> result=tables.get(name);
            if(result!=null)return result;
            Set<String> names=new HashSet<>();
            // A failed metadata query is not an absent optional column. Abort
            // this snapshot before persisting an inferred read state.
            try(Cursor c=db.rawQuery("PRAGMA table_info("+name+")",null)){
                while(c.moveToNext())names.add(c.getString(1));
            }
            if(!names.isEmpty())tables.put(name,names);
            return names;
        }
    }
    static final int BATCH=32;
    private static final String RANGE="SELECT 1 FROM read_message_range WHERE chat_id=? AND member_id=? AND CAST(from_msg_id AS INTEGER)<? AND CAST(to_msg_id AS INTEGER)>=? LIMIT 1";
    // Each arm keeps the exact scalar query, including LIMIT, collation and numeric ID handling.
    // Bind values as before, never interpolate message or account data into SQL.
    // Cache only SQL templates. Keys contain no account, chat, message or query arguments.
    private static final class TemplateKey {
        final String query;
        final int count;
        final boolean exists;
        TemplateKey(String q,int n,boolean e){query=q;count=n;exists=e;}
        public int hashCode(){return (31*query.hashCode()+count)*31+(exists?1:0);}
        public boolean equals(Object other){
            if(!(other instanceof TemplateKey))return false;
            TemplateKey k=(TemplateKey)other;
            return count==k.count&&exists==k.exists&&query.equals(k.query);
        }
    }
    static final Map<TemplateKey,String> templates=new LinkedHashMap<TemplateKey,String>(24,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<TemplateKey,String> e){return size()>16;}
    };
    static String group(String query,int count,boolean existence){
        TemplateKey key=new TemplateKey(query,count,existence);
        synchronized(templates){
            String existing=templates.get(key);
            if(existing!=null)return existing;
        }
        StringBuilder sql=new StringBuilder((query.length()+36)*count);
        for(int i=0;i<count;i++){
            if(i!=0)sql.append(" UNION ALL ");
            if(existence)sql.append("SELECT ").append(i).append(" WHERE EXISTS (").append(query).append(")");
            else sql.append("SELECT rowdata.*,").append(i).append(" FROM (").append(query).append(") AS rowdata");
        }
        String made=sql.toString();
        synchronized(templates){templates.put(key,made);}
        return made;
    }
    // Cache SQL structure only. Bind the chat, account and message separately.
    private static final String[] recentSql=new String[8];
    private static String recent(int flags){
        synchronized(templates){
            if(recentSql[flags]!=null)return recentSql[flags];
            String rc=(flags&1)!=0?"h.read_count":"0";
            String up=(flags&2)!=0?"c.read_up":"0";
            String unread=(flags&4)!=0?"c.message_count-c.read_message_count":"NULL";
            return recentSql[flags]=latest("SELECT ? AS peer","h.chat_id AS chat,h.server_id AS sid,h.from_mid AS sender,"+rc+" AS reads",
                "WHERE h.chat_id=(SELECT peer FROM args) AND CAST(h.server_id AS INTEGER)>0 AND (h.type IS NULL OR h.type NOT IN (27,28,38))",
                "SELECT r.sid,r.sender,r.raw_time,r.reads,"+up+","+unread+" FROM recent r LEFT JOIN chat c ON c.chat_id=r.chat LIMIT 1");
        }
    }
    private static final String[] FLAGS={"bot_category","buddy_category","is_bot","is_official","is_official_account","is_business_account","is_buddy"};
    private static String contactSql;
    private static int contactMask=-1;
    private static String contactQuery(Set<String> fields){
        int mask=fields.contains("contact_type")?128:0;
        for(int i=0;i<FLAGS.length;i++)if(fields.contains(FLAGS[i]))mask|=1<<i;
        if(mask==0)return null;
        synchronized(templates){
            if(mask==contactMask)return contactSql;
            StringBuilder sql=new StringBuilder("SELECT 1 FROM contacts WHERE mid=?");
            for(int i=0;i<FLAGS.length;i++)if((mask&(1<<i))!=0){
                String col=FLAGS[i];
                sql.append(" AND (COALESCE(").append(col).append(",0)<=0 OR ").append(col).append("='0')");
            }
            if((mask&128)!=0)sql.append(" AND CAST(COALESCE(contact_type,0) AS NUMERIC)<>8");
            contactSql=sql.append(" LIMIT 1").toString();
            contactMask=mask;
            return contactSql;
        }
    }
    static final class Pending {
        final String mid;
        final long id,sent;
        Pending(String key,long value,long time){mid=key;id=value;sent=time;}
    }
    static final class Snapshot {
        final SQLiteDatabase messages,people;
        SQLiteDatabase ranges;
        final SharedPreferences p;
        final String account,query,personal;
        JSONObject chats;
        boolean loadHistory,loadRanges;
        CancellationSignal signal;
        private int nesting;
        private Map<String,Long> writes;
        private long stored(String key){
            Long v=writes==null?null:writes.get(key);
            return v!=null?v:sequence(p,key);
        }
        private void record(String key,long id){
            if(nesting==0){advance(p,key,id);return;}
            if(id<=stored(key))return;
            if(writes==null)writes=new HashMap<>();
            writes.put(key,id);
        }
        private void flush(){
            if(--nesting!=0||writes==null)return;
            Map<String,Long> batch=writes;
            writes=null;
            if(signal!=null){
                check();
                if(!account.equals(LineDBUtils.getMyMid()))throw new OperationCanceledException();
            }
            SharedPreferences.Editor editor=p.edit();
            for(Map.Entry<String,Long> e:batch.entrySet())editor.putLong(e.getKey(),e.getValue());
            check();
            editor.apply();
        }
        private Cursor select(SQLiteDatabase db,String sql,String[] args){
            return db.rawQuery(sql,args,signal);
        }
        private void check(){if(signal!=null)signal.throwIfCanceled();}
        Snapshot(SQLiteDatabase db,SQLiteDatabase contacts,SQLiteDatabase readDB,String self,SharedPreferences prefs,JSONObject history){
            messages=db;account=self;p=prefs;chats=history;
            Schema schema=Schema.of(db,self);
            Set<String> fields=(contacts==db?schema:Schema.of(contacts,self)).columns(contacts,"contacts");
            people=fields.contains("mid")?contacts:db;
            if(people!=contacts)fields=schema.columns(people,"contacts");
            personal=contactQuery(fields);
            ranges=readDB!=null&&(readDB==db?schema:Schema.of(readDB,self)).columns(readDB,"read_message_range").contains("to_msg_id")?readDB:null;
            Set<String> msg=schema.columns(db,"chat_history"),summary=schema.columns(db,"chat");
            int flags=(msg.contains("read_count")?1:0)|(summary.contains("read_up")?2:0)
                |(summary.contains("message_count")&&summary.contains("read_message_count")?4:0);
            query=recent(flags);
        }
        boolean person(String mid){
            if(!direct(mid)||mid.equals(account)||personal==null)return false;
            try(Cursor c=select(people,personal,new String[]{mid})){return c.moveToFirst();}
        }
        SQLiteDatabase ownedRanges;
        boolean rangeUnavailable;
        void ensureRanges(){
            check();
            if(rangeUnavailable)throw new IllegalStateException("Read database unavailable");
            if(!loadRanges)return;
            loadRanges=false;
            SQLiteDatabase db=ownedRanges=open(ChatDots.app,"read_notification");
            if(db==null&&ChatDots.app!=null&&ChatDots.app.getDatabasePath("read_notification").isFile()){
                rangeUnavailable=true;
                throw new IllegalStateException("Read database unavailable");
            }
            if(db!=null){
                rangeUnavailable=true;
                if(Schema.of(db,account).columns(db,"read_message_range").contains("to_msg_id"))ranges=db;
                rangeUnavailable=false;
            }
        }
        boolean covered(String mid,long id){
            ensureRanges();
            if(ranges!=null)try(Cursor c=select(ranges,RANGE,
                new String[]{mid,mid,String.valueOf(id),String.valueOf(id)})){
                return c.moveToFirst();
            }
            return false;
        }
        long peerRead(String mid,long id){
            long read=stored("r"+mid);
            if(read>=id)return read;
            if(loadHistory){
                loadHistory=false;
                try{
                    if(Main.options.recordReadHistory.enabled)synchronized(SettingsStore.class){
                        chats=SettingsStore.loadReadHistory().optJSONObject("c");
                    }
                }catch(Throwable ignored){}
            }
            if(chats!=null)try{
                JSONObject c=chats.optJSONObject(mid);
                if(c!=null)read=Math.max(read,Long.parseLong(c.getJSONObject("rh").optString(mid,"0")));
            }catch(Exception ignored){}
            return read;
        }
        State classify(String mid,Cursor c,long now,int wait,List<Pending> pending){
            long id=c.getLong(0),sent=c.getLong(2);
            String from=c.getString(1);
            boolean incoming=mid.equals(from);
            if(!incoming&&from!=null&&!from.isEmpty()&&!from.equals(account))return CLEAR;
            if(sent<100000000000L)sent*=1000;
            if(incoming){
                long seen=stored("o"+mid);
                if(id>seen && stored("n"+mid)!=id){
                    // Do not light up old conversations on first import.
                    if(c.getLong(4)>=id||(!c.isNull(5)&&c.getInt(5)<=0)){
                        record("o"+mid,id);seen=id;
                    }else record("n"+mid,id);
                }
                return evaluate(true,id,sent,seen,false,0,now,wait);
            }
            boolean read=c.getInt(3)>0||peerRead(mid,id)>=id;
            if(!read&&pending!=null){
                pending.add(new Pending(mid,id,sent));
                return CLEAR;
            }
            return finish(mid,id,sent,read||covered(mid,id),now,wait);
        }
        State finish(String mid,long id,long sent,boolean read,long now,int wait){
            if(read)record("r"+mid,id);
            return evaluate(false,id,sent,0,read,0,now,wait);
        }
        State state(String mid,long now,int wait){
            if(!person(mid))return CLEAR;
            try(Cursor c=select(messages,query,new String[]{mid})){
                return c.moveToFirst()?classify(mid,c,now,wait,null):CLEAR;
            }
        }
        void batch(Collection<String> mids,long now,int wait,Map<String,State> results){
            nesting++;
            try{batchImpl(mids,now,wait,results);}finally{flush();}
        }
        private void batchImpl(Collection<String> mids,long now,int wait,Map<String,State> results){
            List<String> directIds=new ArrayList<>();
            for(String mid:mids){
                if(!direct(mid)||mid.equals(account))results.put(mid,CLEAR);
                else if(personal!=null){results.put(mid,CLEAR);directIds.add(mid);}
                else results.remove(mid); // no usable contact schema yet — incomplete read
            }
            for(int start=0;start<directIds.size();start+=BATCH){
                check();
                List<String> keys=directIds.subList(start,Math.min(directIds.size(),start+BATCH));
                if(keys.size()>1)try{
                    grouped(keys,now,wait,results);
                    continue;
                }catch(OperationCanceledException cancelled){throw cancelled;}catch(Exception unsupported){
                    // Older SQLite builds or unusual schemas retain the scalar path.
                }
                for(String mid:keys){
                    check();
                    try{results.put(mid,state(mid,now,wait));}
                    catch(OperationCanceledException cancelled){throw cancelled;}
                    catch(Exception ignored){results.remove(mid);}
                }
            }
        }
        void grouped(List<String> keys,long now,int wait,Map<String,State> results){
            nesting++;
            try{groupImpl(keys,now,wait,results);}finally{flush();}
        }
        private void groupImpl(List<String> keys,long now,int wait,Map<String,State> results){
            ArrayList<String> valid=new ArrayList<>(keys.size());
            try(Cursor c=select(people,group(personal,keys.size(),true),keys.toArray(new String[0]))){
                while(c.moveToNext())valid.add(keys.get(c.getInt(0)));
            }
            if(valid.isEmpty())return;
            check();
            List<Pending> pending=new ArrayList<>();
            try(Cursor c=select(messages,group(query,valid.size(),false),valid.toArray(new String[0]))){
                while(c.moveToNext()){
                    String mid=valid.get(c.getInt(6));
                    results.put(mid,classify(mid,c,now,wait,pending));
                }
            }
            if(pending.isEmpty())return;
            check();
            ensureRanges();
            boolean[] read=new boolean[pending.size()];
            if(ranges!=null){
                String[] args=new String[pending.size()*4];
                int j=0;
                for(Pending m:pending){
                    String id=Long.toString(m.id);
                    args[j++]=m.mid;args[j++]=m.mid;args[j++]=id;args[j++]=id;
                }
                try(Cursor c=select(ranges,group(RANGE,pending.size(),true),args)){
                    while(c.moveToNext())read[c.getInt(0)]=true;
                }
            }
            for(int i=0;i<read.length;i++){
                Pending m=pending.get(i);
                results.put(m.mid,finish(m.mid,m.id,m.sent,read[i],now,wait));
            }
        }
    }
    static void fetch(Set<String> mids,int minutes,int generation,CancellationSignal signal){
        worker.execute(()->{
            if(signal.isCanceled()||generation!=DotRows.generation||!ChatDots.live)return;
            Map<String,State> map=new HashMap<>();String account=null;
            String self=null;
            try{self=LineDBUtils.getMyMid();}catch(RuntimeException|LinkageError ignored){}
            try(SQLiteDatabase db=direct(self)?open(ChatDots.app,"naver_line"):null;
                SQLiteDatabase contacts=db==null?null:open(ChatDots.app,"contact")){
                if(db!=null&&self.equals(LineDBUtils.getMyMid())){
                    account=self;
                    Snapshot snapshot=new Snapshot(db,contacts,null,self,prefs(ChatDots.app,self),null);
                    snapshot.signal=signal;
                    snapshot.loadHistory=snapshot.loadRanges=true;
                    try{snapshot.batch(mids,System.currentTimeMillis(),minutes,map);}
                    finally{if(snapshot.ownedRanges!=null)snapshot.ownedRanges.close();}
                    if(!self.equals(LineDBUtils.getMyMid())){map.clear();account=null;}
                }
            }catch(Throwable failure){map.clear();account=null;}
            if(signal.isCanceled()||generation!=DotRows.generation||!ChatDots.live)return;
            String resultOwner=account;
            ChatDots.main.post(()->deliver(map,generation,resultOwner));
        });
    }
    static void deliver(Map<String,State> result,int token,String account){
        if(token!=DotRows.generation||!ChatDots.live)return;
        if(account!=null){
            String current=null;
            try{current=LineDBUtils.getMyMid();}catch(RuntimeException|LinkageError ignored){}
            if(!account.equals(current)){
                DotRows.accept(Collections.emptyMap(),token,null);
                if(direct(current)&&DotRows.weakRootActive())DotRows.request(80);
                return;
            }
        }
        DotRows.accept(result,token,account);
    }
}
