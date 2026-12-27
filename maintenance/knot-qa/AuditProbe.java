package app.zipper.knot;
import android.app.Activity;
import android.os.*;
import android.util.Log;
import java.util.*;
import java.lang.reflect.Method;
public final class AuditProbe extends Activity {
    private final String tag="KnotAudit";
    public static final class Row {
        long time;
        Row(int n){time=n;}
        public Long at(){return time;}
        public String id(){return Long.toString(time);}
    }
    static final class Counted extends LinkedList<Row>{
        int calls;
        @Override public Row get(int n){calls++;return super.get(n);}
    }
    void benchmark(int seed)throws Exception{
        Counted data=new Counted();
        Random rnd=new Random(seed);
        for(int i=0;i<2048;i++)data.add(new Row(rnd.nextInt(1200)));
        Method key=Row.class.getMethod("id"),at=Row.class.getMethod("at");
        RankedTalks r=new RankedTalks();
        List<Row> reference=new ArrayList<>(data);
        reference.sort((a,b)->Long.compare(b.time,a.time));
        long[] times=new long[7],cpu=new long[7];
        for(int i=-3;i<times.length;i++){
            data.calls=0;
            long start=System.nanoTime(),before=Debug.threadCpuTimeNanos();
            List<?> sorted=r.arrange(data,"",key,at);
            long elapsed=System.nanoTime()-start,cost=Debug.threadCpuTimeNanos()-before;
            if(!reference.equals(sorted))throw new AssertionError("unstable ordering");
            if(i>=0){times[i]=elapsed;cpu[i]=cost;}
        }
        Log.i(tag,"BENCH seed="+seed+" n=2048 linkedGet="+data.calls+" elapsedNS="+Arrays.toString(times)+" cpuNS="+Arrays.toString(cpu));
        Arrays.sort(times);Arrays.sort(cpu);
        Log.i(tag,"BENCH wallMedian="+times[3]+" cpuMedian="+cpu[3]+" min="+times[0]+" max="+times[6]);
    }
    void sweep(int seed)throws Exception{
        Random rng=new Random(seed);
        HashSet<String> seen=new HashSet<>();
        RankedTalks order=new RankedTalks();
        Method time=Row.class.getMethod("at"),key=Row.class.getMethod("id");
        long[] breaks={-1,0,1,30000,-60000};
        for(int i=0;i<640;i++){
            long id=78000000000000000L+rng.nextInt(99999999);
            long sent=1800000000000L+rng.nextInt(5000000);
            int minutes=1+rng.nextInt(90),gap=rng.nextInt(3)-1;
            long delta=breaks[i%5], now=sent+60000L*minutes+delta;
            boolean in=i%2==1,read=i%7==2,received=i%11==5;
            DotStore.State st=DotStore.evaluate(in,id,sent,id+gap,read,received?id:id-1,now,minutes);
            int expected=0;
            long expiry=0;
            if(in){if(gap<0)expected=0xff06c755;}
            else if(read||received)expected=0xffff9200;
            else if(delta<0)expiry=now-delta;
            else expected=0xffef3641;
            if(st.color!=expected||st.expires!=expiry)throw new AssertionError("dot "+i);
            String bare="午前 9:37 既読";
            String stamped=StockExtras.seconds(bare,sent);
            int secs=(int)(sent/1000%60);
            if(!("午前 9:37:"+(secs<10?"0":"")+secs+" 既読").equals(stamped)||StockExtras.seconds(stamped,sent)!=null)throw new AssertionError("time "+i);
            Counted rows=new Counted();
            for(int j=rng.nextInt(61);j>0;j--)rows.add(new Row(rng.nextInt(10)));
            List<Row> saved=new ArrayList<>(rows),want=new ArrayList<>(rows);
            want.sort((p,q)->Long.compare(q.time,p.time));
            if(!order.arrange(rows,"",key,time).equals(want)||!saved.equals(rows)||rows.calls!=0)throw new AssertionError("sort "+i);
            seen.add(id+"@"+sent+"@"+minutes+"@"+delta+"@"+gap+"@"+in);
        }
        Log.i(tag,"ANDROID SWEEP seed="+seed+" random=640 unique="+seen.size()+" failures=0");
    }
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().getDecorView().post(new Runnable(){
            int tries;
            public void run(){
                if(!hasWindowFocus()&&tries++<150){getWindow().getDecorView().postDelayed(this,30);return;}
                try{
                    SettingsStore.setContext(getApplication());
                    DotProbe.set(app.zipper.knot.utils.ModuleResources.class,"language","ja");
                    String which=getIntent().getStringExtra("suite");
                    switch(which){
                        case "Perf": Perf597.run(AuditProbe.this);break;
                        case "Scroll": Scroll.run(AuditProbe.this,getIntent().getIntExtra("seed",8191));break;
                        case "Handoff": Handoff.run(AuditProbe.this,getIntent().getIntExtra("seed",8191));break;
                        case "Boundary": Boundary.run(AuditProbe.this,getIntent().getIntExtra("seed",8191));break;
                        case "Sweep": sweep(getIntent().getIntExtra("seed",3781));break;
                        case "Stock": StockAudit.run(AuditProbe.this);break;
                        case "List": ListAudit.run(AuditProbe.this);break;
                        case "Extra": ExtraAudit.run(AuditProbe.this);break;
                        case "Speed": benchmark(getIntent().getIntExtra("seed",3781));break;
                        default: throw new AssertionError(which);
                    }
                    Log.i(tag,"PASS "+which);
                }catch(Throwable ex){Log.e(tag,"FAIL",ex);}
            }
        });
    }
}
