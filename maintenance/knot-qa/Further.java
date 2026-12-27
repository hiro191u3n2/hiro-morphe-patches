package app.zipper.knot;
import android.app.Activity;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;
import app.zipper.knot.utils.LineDBUtils;
import android.util.Log;
public class Further {
    static int checks;
    static void ok(boolean b,String why){if(!b)throw new AssertionError(why);checks++;}
    static void settle() throws Exception {
        CountDownLatch ready=new CountDownLatch(1);
        MarkState.enqueue(()->MarkState.enqueue(ready::countDown));
        ok(ready.await(4,TimeUnit.SECONDS),"mark worker stalled");
    }
    static void run(Activity a,int seed) throws Exception {
        final String A=Handoff.A,B=Handoff.B,C=Handoff.C;
        for(int n:ChatDots.MINUTES){
            long d=1700000000000L+n*60000L;
            ok(DotStore.evaluate(false,91,1700000000000L,0,false,90,d-1,n).expires==d,"before "+n);
            ok(DotStore.evaluate(false,91,1700000000000L,0,false,90,d,n)==DotStore.LATE,"at "+n);
            ok(DotStore.evaluate(false,91,1700000000000L,0,false,91,d,n)==DotStore.READ,"read "+n);
        }
        Set<String> expected=new HashSet<>();
        for(int j=0;j<40;j++){
            KnotConfig cfg=new KnotConfig();
            SettingsStore.load(cfg);
            Set<String> seen=new HashSet<>();
            for(KnotConfig$Item item:cfg.items)ok(seen.add(item.key),"duplicate "+item.key);
            if(j==0)expected.addAll(seen);else ok(expected.equals(seen),"settings changed after recreation");
        }
        Log.i("KnotAudit","FURTHER deadlines=21 rebuilds=40 uniqueKeys="+expected.size());
        SharedPreferences p=a.getSharedPreferences("further-profile",0);
        p.edit().clear().commit();
        int routes=0;
        for(int left=0;left<6;left++)for(int right=0;right<6;right++){
            p.edit().clear().commit();
            CallProfile v=new CallProfile(p,A);
            v.select("ear","ear",false);v.choose(left);v.tx=-9;v.rx=5;v.trim=-4;v.previewVolume();
            v.select("sp","sp",true);v.choose(right);v.tx=3;v.rx=-12;v.trim=6;v.previewVolume();
            v.select("ear","ear",false);
            for(String who:new String[]{A,B}){
                CallProfile q=new CallProfile(p,who);
                for(boolean sp:new boolean[]{false,true}){
                    q.select(sp?"sp":"ear","device",sp);
                    ok(q.tx==(sp?3:-9)&&q.rx==(sp?-12:5)&&q.trim==(who.equals(A)?6:0)
                        &&q.preset==(sp?right:left)&&!q.bypass,"profile shared or lost");
                    routes++;
                }
            }
        }
        CallProfile fallback=new CallProfile(p,A);
        for(String k:new String[]{"bluetooth","wired","device_7_id","device_3_id","earpiece","speaker"}){
            fallback.select(k,k,k.equals("speaker"));
            ok(fallback.awaitingDevice()==(k.equals("bluetooth")||k.equals("wired")),"fallback "+k);
        }
        p.edit().clear().commit();
        Log.i("KnotAudit","FURTHER volumeRoutes="+routes+" provisional=6");
        ContactMarks.app=a.getApplication();
        ContactMarks.hint=Main.options.find("hiro_contact_hint"); ContactMarks.hint.enabled=true;
        ContactMarks.lock=Main.options.find("hiro_contact_lock");ContactMarks.lock.enabled=true;
        ContactMarks.source=Main.options.find("prevent_premium_block");ContactMarks.source.enabled=true;
        DotProbe.set(LineDBUtils.class,"cachedMyMid",C);
        SharedPreferences cache=a.getSharedPreferences(MarkState.CACHE,0);
        cache.edit().clear().commit();MarkState.select(cache,A);MarkState.select(cache,C);
        ok(cache.contains("await_premium"),"account change fence");
        ContactMarks.installed=false;
        SettingsStore.savePremiumBlockers(new JSONObject().put(B,970));
        try(SQLiteDatabase db=a.openOrCreateDatabase("contact",0,null)){
            db.execSQL("DROP TABLE IF EXISTS contacts");
            db.execSQL("CREATE TABLE contacts(mid TEXT PRIMARY KEY, friend_type TEXT, blocked_detail_type TEXT)");
            db.execSQL("INSERT INTO contacts VALUES(?,'1','0'),(?,'1','1')",new Object[]{B,A});
        }
        MarkState.start(a.getApplication());settle();
        ok(MarkState.kind(B)==0 && MarkState.friend(B)&&!MarkState.friend(A),"old contact during new account");
        MarkState.receivePremium(new JSONObject().put(B,981).put(A,982));settle();
        ok(MarkState.kind(B)==2&&MarkState.kind(A)==0&&!cache.contains("await_premium"),"confirmed owner");
        MarkState.receivePremium(new JSONObject());settle();
        ok(MarkState.kind(B)==0,"confirmed clear");
        Log.i("KnotAudit","FURTHER contact=cleared textKeys=ok checks="+checks);
    }
}
