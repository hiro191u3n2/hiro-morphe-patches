package app.zipper.knot;
import java.util.*;
public final class CallPolicyTest {
    static final class Fake implements CallRingPolicy.Settings {
        String owner="", account="first";
        boolean value=true, fail, journalFails;
        List<Boolean> writes=new ArrayList<>();
        public String account(){return account;}
        public String receipt(){return owner;}
        public void receipt(String v){if(journalFails)throw new IllegalStateException();owner=v;}
        public boolean incoming(){return value;}
        public boolean incoming(boolean v){writes.add(v);if(fail)return false;value=v;return true;}
    }
    static void ok(boolean v){if(!v)throw new AssertionError();}
    static void fails(Work r)throws Exception{try{r.run();}catch(IllegalStateException good){return;}throw new AssertionError("failure expected");}
    interface Work{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        Fake f=new Fake();CallRingPolicy p=new CallRingPolicy(f);
        p.reconcile(false);ok(f.writes.isEmpty());
        p.reconcile(true);p.reconcile(true);ok(!f.value && f.owner.equals("first") && f.writes.equals(List.of(false)));
        p.reconcile(false);ok(f.value && f.owner.isEmpty() && f.writes.equals(List.of(false,true)));
        f.value=false;p.newCall();p.reconcile(true);p.reconcile(false);ok(!f.value && f.writes.size()==2);
        p.newCall();f.value=true;f.journalFails=true;fails(()->p.reconcile(true));ok(f.value && f.writes.size()==2);
        f.journalFails=false;f.fail=true;fails(()->p.reconcile(true));ok(f.owner.equals("first"));
        f.fail=false;p.reconcile(true);f.fail=true;fails(()->p.reconcile(false));ok(!f.value && !f.owner.isEmpty());
        CallRingPolicy afterRestart=new CallRingPolicy(f);f.fail=false;afterRestart.reconcile(false);ok(f.value && f.owner.isEmpty());
        p.newCall();p.reconcile(true);f.account="second";int count=f.writes.size();p.reconcile(false);ok(f.writes.size()==count && f.owner.equals("first"));
        f.account="first";p.reconcile(false);ok(f.value);
        p.newCall();p.reconcile(true);p.userChanged(false,false);p.reconcile(true);p.reconcile(false);ok(!f.value && f.owner.isEmpty());
        p.newCall();f.value=true;p.reconcile(true);p.userChanged(true,true);p.reconcile(true);ok(f.value && f.owner.isEmpty());
        p.reconcile(false);p.newCall();f.account=null;fails(()->p.reconcile(true));ok(f.value);
        System.out.println("idle, connected, duplicate, end, original OFF, durable intent, failures, restart, account guard and manual override passed");
    }
}
