package app.zipper.knot;
import android.app.Activity;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;
import java.util.*;
import app.zipper.knot.utils.LineDBUtils;

public final class Handoff {
    static final String A=Boundary.A,B=Boundary.B,C="u33333333333333333333333333333333";
    int checks,errors;
    void check(boolean value,String msg){
        checks++;
        if(!value){errors++;Log.e("KnotAudit","MISSED "+msg);}
    }
    static Field field(Class<?> type,String name)throws Exception{
        Field f=type.getDeclaredField(name);f.setAccessible(true);return f;
    }
    public static void run(Activity a,int seed)throws Exception{
        Handoff h=new Handoff();h.rows(a,seed);h.retry(a);h.cancel(a);h.identity(a);h.corruptMarks(a);h.presets(a);h.touch(a);h.retries(a);h.secondWindow(a);h.sources(a);h.delivery(a);h.corruption(a);
        Log.i("KnotAudit","HANDOFF seed="+seed+" checks="+h.checks+" failed="+h.errors);
        if(h.errors!=0)throw new AssertionError("HANDOFF "+h.errors);
    }
    public static class Coord {
        final float scale;int samples;
        Coord(Activity a){scale=a.getResources().getDisplayMetrics().density;}
        public long pos(long zero){samples++;return Float.floatToRawIntBits(118*scale)&0xffffffffL;}
        public long size(){return (Math.round(322*scale)*1L<<32)|Math.round(65*scale);}
    }
    void focus(Activity a){ChatDots.live=ContactMarks.live=true;DotRows.foreground(a,true);MarkRows.foreground(a,true);}
    void sleep(){ChatDots.live=ContactMarks.live=false;DotRows.background();MarkRows.background();}
    void place(String id,Coord pos){MarkRows.placed(id,pos);DotRows.placed(id,pos);}
    void corruption(Activity a)throws Exception{
        check(!ReceiptRetention.accept(Long.MAX_VALUE),"future receipt");
        check(!ReceiptRetention.accept(System.currentTimeMillis()+6L*86400000L),"six day receipt");
        check(ReceiptRetention.accept(System.currentTimeMillis()+1000L),"small skew");
        check(DotStore.evaluate(false,73L,Long.MAX_VALUE-3,0,false,0,1723000000000L,30)==DotStore.CLEAR,"deadline overflow");
        ContactMarks.hint=Main.options.find("hiro_contact_hint");ContactMarks.hint.enabled=true;
        SharedPreferences p=a.getSharedPreferences("extreme-mark",0);
        p.edit().clear().putLong(A,Long.MAX_VALUE).putLong(B,Long.MIN_VALUE).commit();
        check(!MarkState.readEstimates(p).contains(A),"invalid mark clock");
        check(MarkState.change(p,A,716,-1)&&MarkState.change(p,B,717,1)&&p.getLong(A,0)==-716&&p.getLong(B,0)==717,"repair mark clock");
        check(!MarkState.change(p,B,Long.MAX_VALUE,-1),"invalid mark input");
        p.edit().clear().commit();
        SharedPreferences s=a.getSharedPreferences("knot_gesture_shortcut",0);
        String key=(String)field(ShortcutRegistration.class,"TOKEN").get(null);
        Method issue=ShortcutRegistration.class.getDeclaredMethod("token",Context.class);
        issue.setAccessible(true);
        for(boolean wrongType:new boolean[]{true,false}){
            SharedPreferences.Editor ed=s.edit().clear().putBoolean("other",true);
            if(wrongType)ed.putInt(key,13);else ed.putString(key,"");
            ed.commit();
            boolean denied=false,repaired=false;
            try{
                denied=!ShortcutRegistration.authorized(a,new Intent().putExtra(key,""));
                String v=(String)issue.invoke(null,a);
                repaired=v!=null&&!v.isEmpty()&&v.equals(issue.invoke(null,a))&&s.getBoolean("other",false)
                    &&ShortcutRegistration.authorized(a,new Intent().putExtra(key,v))
                    &&!ShortcutRegistration.authorized(a,new Intent().putExtra(key,"old"));
            }catch(ClassCastException|InvocationTargetException invalid){}
            check(denied,"malformed shortcut "+wrongType);check(repaired,"shortcut recovery "+wrongType);
        }
        s.edit().clear().commit();
    }
    void secondWindow(Activity a){
        for(String replacement:new String[]{"",B}){
            Coord c=new Coord(a);
            focus(a);place(A,c);sleep();
            View other=new View(a);
            ChatDots.live=ContactMarks.live=true;
            DotRows.root=new java.lang.ref.WeakReference<>(other);
            MarkRows.root=new java.lang.ref.WeakReference<>(other);
            place(replacement,c);
            check(DotRows.modern.isEmpty()&&MarkRows.modern.isEmpty(),"second window isolation");
            sleep();focus(a);
            Set<String> expected=replacement.isEmpty()?Collections.emptySet():Collections.singleton(B);
            check(expected.equals(DotRows.modern.keySet()),"second window dot");
            check(expected.equals(MarkRows.modern.keySet()),"second window mark");
            sleep();DotRows.saved.clear();MarkRows.saved.clear();
        }
    }
    void sources(Activity a)throws Exception {
        check(CalendarHint.direction("[\"HIDE\"][\"SHOW\"]")==0
            &&CalendarHint.direction("{\"change\":\"HIDE\"}bad")==0,"trailing event");
        check(CalendarHint.direction("\n {\"change\":\"SHOW\"}  ")==-1,"clean event");
        SharedPreferences p=a.getSharedPreferences("restart-stale",0);
        p.edit().clear().commit();MarkState.select(p,A);
        check(!p.contains("await_premium"),"first snapshot");
        MarkState.select(p,B);
        p.edit().putLong(C,901L).commit();
        Method clean=MarkState.class.getDeclaredMethod("clearSaved",SharedPreferences.class);
        clean.setAccessible(true);clean.invoke(null,p);
        MarkState.select(p,B);
        check(p.getBoolean("await_premium",false)&&!p.contains(C)&&B.equals(p.getString("account","")),"restart fence");
        p.edit().clear().commit();
        for(String type:new String[]{"INTEGER","TEXT","BLOB"}){
            try(SQLiteDatabase db=SQLiteDatabase.create(null)){
                db.execSQL("CREATE TABLE contacts(mid TEXT PRIMARY KEY, is_bot "+type+", contact_type "+type+")");
                db.execSQL("INSERT INTO contacts VALUES(?, '0','1'),(?,NULL,'8')",new Object[]{A,B});
                DotStore.Snapshot s=new DotStore.Snapshot(db,db,null,C,p,null);
                check(s.person(A),"contact personal "+type);
                check(!s.person(B),"contact official "+type);
                db.execSQL("UPDATE contacts SET is_bot='1' WHERE mid=?",new Object[]{A});
                check(!s.person(A),"contact bot "+type);
            }
        }
    }
    void delivery(Activity a)throws Exception {
        Method send;
        try{send=DotStore.class.getDeclaredMethod("deliver",Map.class,int.class,String.class);}
        catch(NoSuchMethodException legacy){send=DotRows.class.getDeclaredMethod("accept",Map.class,int.class,String.class);}
        send.setAccessible(true);ChatDots.live=true;
        DotRows.root=new java.lang.ref.WeakReference<>(a.getWindow().getDecorView());
        DotProbe.set(LineDBUtils.class,"cachedMyMid",C);
        DotRows.owner=B; DotRows.running=true; DotRows.fetching=Collections.singleton(A);
        send.invoke(null,Collections.singletonMap(A,DotStore.NEW),DotRows.generation,B);
        check(!DotRows.states.containsKey(A)&&!DotRows.running&&DotRows.pending!=0,"stale UI delivery");
        DotRows.running=true;DotRows.fetching=Collections.singleton(A);
        send.invoke(null,Collections.singletonMap(A,DotStore.NEW),DotRows.generation,C);
        check(DotRows.states.get(A)==DotStore.NEW,"current UI delivery");
        DotRows.background();ChatDots.live=false;
    }
    void rows(Activity a,int seed)throws Exception{
        ContactMarks.app=ChatDots.app=a.getApplication();
        ContactMarks.hint=Main.options.find("hiro_contact_hint");ContactMarks.hint.enabled=true;
        ContactMarks.lock=Main.options.find("hiro_contact_lock");
        ContactMarks.source=Main.options.find("prevent_premium_block");
        MarkState.estimates=Collections.singleton(A);
        ChatRows.localToWindow=Coord.class.getDeclaredMethod("pos",long.class);
        ChatRows.size=Coord.class.getDeclaredMethod("size");
        for(String id:new String[]{B,"",A}){
            Coord c=new Coord(a);focus(a);place(A,c);
            check(MarkRows.modern.get(A).active&&DotRows.modern.get(A).active,"visible before pause");
            sleep();place(id,c);
            check(MarkRows.modern.isEmpty()&&DotRows.modern.isEmpty()&&DotRows.pending==0,"idle while paused");
            focus(a);
            Set<String> want=id.isEmpty()?Collections.emptySet():Collections.singleton(id);
            check(DotRows.modern.keySet().equals(want),"resume dot "+(id.isEmpty()?"group":"person"));
            check(MarkRows.modern.keySet().equals(want),"resume mark "+(id.isEmpty()?"group":"person"));
            sleep();DotRows.saved.clear();MarkRows.saved.clear();
        }
        Coord left=new Coord(a),right=new Coord(a);
        focus(a);place(A,left);place(B,right);sleep();
        place("",left);place(A,right);place(B,left);focus(a);
        check(DotRows.modern.size()==2&&DotRows.modern.get(A).coord.get()==right&&DotRows.modern.get(B).coord.get()==left,"swap dots");
        check(MarkRows.modern.size()==2&&MarkRows.modern.get(A).coord.get()==right&&MarkRows.modern.get(B).coord.get()==left,"swap marks");
        sleep();DotRows.saved.clear();MarkRows.saved.clear();
        Coord c=new Coord(a);focus(a);place(A,c);sleep();
        ContactMarks.live=true;
        new ContactMarks().onActivityResumed(a);
        MarkRows.Mark stale=MarkRows.modern.get(A);
        check(stale==null||!stale.active,"await owner");
        new ContactMarks().onActivityPaused(a);sleep();DotRows.saved.clear();MarkRows.saved.clear();
        MarkState.estimates=Collections.emptySet();MarkState.locks=Collections.emptySet();
        ContactMarks.live=true; MarkRows.foreground(a,true);
        Coord[] all=new Coord[24];
        for(int i=0;i<all.length;i++){
            all[i]=new Coord(a);String mid=i==0?A:String.format(Locale.ROOT,"u%032x",i);
            MarkRows.placed(mid,all[i]);
        }
        MarkRows.render();
        boolean[] wanted=(boolean[])field(ChatRows.class,"wanted").get(null);
        for(Coord v:all)v.samples=0;
        long[] cpu=new long[9];int pass=0;
        for(int i=-3;i<cpu.length;i++){
            long start=Debug.threadCpuTimeNanos();
            for(int j=0;j<120;j++){if(wanted[1]){MarkRows.position();pass++;}}
            long t=Debug.threadCpuTimeNanos()-start;if(i>=0)cpu[i]=t;
        }
        int calls=0;for(Coord v:all)calls+=v.samples;
        Arrays.sort(cpu);
        Log.i("KnotAudit","IDLE 24x120 passes="+pass+" geometry="+calls+" cpuNS="+Arrays.toString(cpu));
        check(!wanted[1]&&calls==0,"unmarked idle");
        MarkState.estimates=Collections.singleton(A);MarkRows.render();
        check(MarkRows.modern.get(A).active&&wanted[1],"visible on first update");
        MarkState.estimates=Collections.emptySet();MarkRows.render();
        check(!MarkRows.modern.get(A).active&&!wanted[1],"last cleared");
        sleep();MarkRows.saved.clear();
    }
    void retry(Activity a){
        ChatDots.live=true;DotRows.root=new java.lang.ref.WeakReference<>(a.getWindow().getDecorView());
        DotRows.observer=new FileObserver(a.getCacheDir().getPath()){public void onEvent(int e,String p){}};
        int token=DotRows.generation;
        DotRows.initialComplete=false;DotRows.retried=true;
        DotRows.running=true;DotRows.fetching=Collections.singleton(B);
        DotRows.recheck.run();
        DotRows.accept(Collections.emptyMap(),token,C);
        check(DotRows.pending!=0&&DotRows.full,"overlap retry");
        DotRows.background();ChatDots.live=false;
    }
    void cancel(Activity a)throws Exception{
        SharedPreferences prefs=a.getSharedPreferences("queued-read",0);
        try(SQLiteDatabase db=SQLiteDatabase.create(null)){
            db.execSQL("CREATE TABLE chat_history(id INTEGER PRIMARY KEY,chat_id TEXT,from_mid TEXT,created_time INTEGER,server_id TEXT,type INTEGER)");
            db.execSQL("CREATE TABLE contacts(mid TEXT PRIMARY KEY,is_bot INTEGER)");
            DotProbe.set(LineDBUtils.class,"cachedMyMid",C);
            for(int n=0;n<3;n++){
                prefs.edit().clear().commit();
                DotStore.Snapshot snap=new DotStore.Snapshot(db,db,null,C,prefs,null);
                snap.signal=new CancellationSignal();
                field(snap.getClass(),"nesting").setInt(snap,1);
                snap.finish(A,Boundary.S,Boundary.N,true,Boundary.N,30);
                check(prefs.getAll().isEmpty(),"staged");
                if(n==0)snap.signal.cancel();
                if(n==1)DotProbe.set(LineDBUtils.class,"cachedMyMid",B);
                Method flush=snap.getClass().getDeclaredMethod("flush");flush.setAccessible(true);
                try{flush.invoke(snap);}catch(InvocationTargetException e){if(!(e.getCause() instanceof OperationCanceledException))throw e;}
                check(prefs.contains("r"+A)==(n==2),n==0?"cancel write":n==1?"owner write":"allowed write");
                DotProbe.set(LineDBUtils.class,"cachedMyMid",C);
            }
        }finally{prefs.edit().clear().apply();}
    }
    void retries(Activity a)throws Exception{
        ContextWrapper faulty=new ContextWrapper(a){
            @Override public Object getSystemService(String key){
                return AUDIO_SERVICE.equals(key)?null:super.getSystemService(key);
            }
        };
        CallAudioSession s=new CallAudioSession(faulty,this,A);
        Handler main=CallAudioSession.MAIN;
        try{
            s.profile.select("speaker","speaker",true);
            s.profile.tx=-7;s.profile.save();s.profile.tx=4;s.profile.previewVolume();
            s.refresh();
            check(a.getSharedPreferences("knot_call_audio_v1",0).getInt("speaker.tx",99)==4,"interrupted volume");
            Runnable next=null;
            try{next=(Runnable)field(CallAudioSession.class,"retryRoute").get(s);}
            catch(NoSuchFieldException unsupported){}
            boolean first=next!=null&&main.hasCallbacks(next);
            if(first){main.removeCallbacks(next);next.run();}
            boolean second=next!=null&&main.hasCallbacks(next);
            check(first&&second,"closed panel retry");
            if(second){
                main.removeCallbacks(next);
                field(CallAudioSession.class,"manager").set(s,a.getSystemService(Context.AUDIO_SERVICE));
                next.run();
                check(!main.hasCallbacks(next)&&!field(CallAudioSession.class,"routeUnknown").getBoolean(s),"route recovered");
                field(CallAudioSession.class,"manager").set(s,null);
                s.refresh();
                check(main.hasCallbacks(next),"rearmed after recovery");
            }
            s.close();s.refresh();
            boolean stopped=next==null||!main.hasCallbacks(next);
            check(stopped,"closed call timer");
            Log.i("KnotAudit","AUDIO RETRY first="+first+" second="+second+" stopped="+stopped);
        }finally{s.close();}
    }
    void identity(Activity a){
        String start=A.substring(0,32);
        int mismatches=0;
        for(char digit:"09aAfF01１Ｆａ١gz".toCharArray()){
            String key=start+digit;
            boolean ok=key.matches("u[0-9a-fA-F]{32}");
            if(ChatRows.direct(key)!=ok||MarkState.direct(key)!=ok||DotStore.direct(key)!=ok)mismatches++;
        }
        check(mismatches==0,"nonstandard id");
        SharedPreferences p=a.getSharedPreferences("screen-name",0);p.edit().clear().commit();
        CallProfile q=new CallProfile(p,A);
        q.select("headset","BT 01",false);q.rx=-5;q.previewVolume();
        boolean same=!q.select("headset","BT 02",false);
        check(same&&"BT 02".equals(q.routeName)&&q.rx==-5&&!p.contains("headset.rx"),"route label");
        Log.i("KnotAudit","IDENTITY mismatches="+mismatches+" route="+q.routeName+" rx="+q.rx);
        q.finishVolume();p.edit().clear().apply();
    }
    void corruptMarks(Activity a){
        ContactMarks.hint=Main.options.find("hiro_contact_hint");ContactMarks.hint.enabled=true;
        SharedPreferences p=a.getSharedPreferences("malformed-mark",0);
        int fail=0;
        for(int wrong=0;wrong<3;wrong++)for(int dir:new int[]{-1,1}){
            SharedPreferences.Editor e=p.edit().clear().putString("account",C).putLong(B,99);
            if(wrong==0)e.putString(A,"4");else if(wrong==1)e.putBoolean(A,true);else e.putInt(A,4);
            e.commit();
            try{
                if(MarkState.readEstimates(p).contains(A)||!MarkState.change(p,A,5,dir)||p.getLong(A,0)!=dir*5L||
                   p.getLong(B,0)!=99||MarkState.change(p,A,4,-dir)||
                   MarkState.readEstimates(p).contains(A)!=(dir==1))fail++;
            }catch(ClassCastException bad){fail++;}
        }
        check(fail==0,"mark repair");
        boolean isolated=false;
        try{
            p.edit().clear().putBoolean("account",false).putLong(B,99).commit();
            MarkState.select(p,C);
            isolated=C.equals(p.getString("account",null))&&!p.contains(B);
        }catch(ClassCastException bad){}
        check(isolated,"invalid account isolation");
        Log.i("KnotAudit","MARK REPAIR cases=6 failed="+fail+" isolated="+isolated);
        p.edit().clear().commit();
    }
    void presets(Activity a){
        SharedPreferences p=a.getSharedPreferences("studio-recovery",0);int bad=0;
        for(int n:new int[]{0,1,2,3,5})for(String k:new String[]{"txFlags","rxFlags","strength"}){
            p.edit().clear().commit();
            CallProfile q=new CallProfile(p,A);q.select("test","test",false);
            q.choose(n);q.tx=3;q.rx=-6;q.save();
            int tx=q.txFlags,rx=q.rxFlags,s=q.strength;
            p.edit().putString("test."+k,"bad").commit();
            q.select("alt","alt",true);q.select("test","test",false);
            if(q.txFlags!=tx||q.rxFlags!=rx||q.strength!=s||q.preset!=n||q.tx!=3||q.rx!=-6)bad++;
        }
        p.edit().clear().apply();
        Log.i("KnotAudit","PRESETS trials=15 failed="+bad);check(bad==0,"restore mode");
    }
    void event(SeekBar v,long down,int action,float x){
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,64,0);
        try{v.onTouchEvent(e);}finally{e.recycle();}
    }
    View findAir(View v) {
        if(v instanceof Switch && String.valueOf(v.getContentDescription()).contains("高音域の推定補完"))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){View b=findAir(g.getChildAt(i));if(b!=null)return b;}
        }
        return null;
    }
    void touch(Activity a)throws Exception{
        SharedPreferences p=a.getSharedPreferences("knot_call_audio_v1",0);
        p.edit().clear().putInt("bt.tx",-8).putInt("speaker.tx",0).commit();
        CallAudioSession s=new CallAudioSession(a,this,A);
        try{
            CallProfile q=s.profile;q.select("speaker","speaker",true);
            Constructor<CallAudioPanel> ctor=CallAudioPanel.class.getDeclaredConstructor(View.class,CallAudioSession.class);ctor.setAccessible(true);
            CallAudioPanel panel=ctor.newInstance(new View(a),s);
            SeekBar v=((SeekBar[])field(panel.getClass(),"sliders").get(panel))[0];
            v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);v.layout(0,0,1000,128);
            long t=SystemClock.uptimeMillis();
            event(v,t,0,670);event(v,t,2,800);int prior=q.tx;
            check(prior>0,"drag reached");
            q.select("bt","BT",false);
            event(v,t,2,930);event(v,t,1,920);
            Log.i("KnotAudit","DRAG speaker="+prior+" BT="+q.tx);
            check(q.tx==-8&&p.getInt("bt.tx",99)==-8&&p.getInt("speaker.tx",99)==prior,"gesture route");
            t=SystemClock.uptimeMillis();event(v,t,0,480);event(v,t,2,640);event(v,t,1,640);
            check(q.tx!=-8&&p.getInt("bt.tx",99)==q.tx,"new drag");
            Constructor<VoiceEndpoint> ec=VoiceEndpoint.class.getDeclaredConstructor(Object.class,int.class,int.class);ec.setAccessible(true);
            VoiceEndpoint ep=ec.newInstance(new Object(),48000,1);s.playback=ep;
            View air=findAir((View)field(panel.getClass(),"body").get(panel));
            Method draw=panel.getClass().getDeclaredMethod("render");draw.setAccessible(true);
            VoiceEndpoint low=ec.newInstance(new Object(),8000,1),cut=ec.newInstance(new Object(),16000,1);
            for(VoiceEndpoint part:new VoiceEndpoint[]{low,cut,ep,null}){
                s.playback=part;draw.invoke(panel);
                check(air!=null&&air.isEnabled()==(part!=low),"air threshold");
            }
            List<?> tasks=(List<?>)field(panel.getClass(),"bindOptions").get(panel);
            // Keep all View access on the UI thread; only change the volatile endpoint off it.
            java.util.concurrent.atomic.AtomicBoolean spin=new java.util.concurrent.atomic.AtomicBoolean(true);
            Thread writer=new Thread(()->{while(spin.get()){s.playback=low;s.playback=null;}});
            writer.start();
            boolean safe=true;
            try{
                for(int i=0;i<1500;i++)for(Object action:tasks)((Runnable)action).run();
            }catch(NullPointerException race){safe=false;}
            finally{spin.set(false);writer.join(2000);s.playback=ep;}
            check(safe&&!writer.isAlive(),"detach while painting");
            Log.i("KnotAudit","AUDIO BIND frames=1500 safe="+safe);
            s.updateUi=()->{};q.metrics=true;s.metricsVisibility();
            Method render=panel.getClass().getDeclaredMethod("renderLive");render.setAccessible(true);
            TextView top=(TextView)field(panel.getClass(),"status").get(panel);
            ep.used=true;
            for(int lag:new int[]{0,3000}){
                field(VoiceEndpoint.class,"lastFrame").setLong(ep,System.nanoTime()-lag*1000000L);
                render.invoke(panel);
                check(top.getText().toString().contains(lag==0?"受話中":"受話待機中"),lag==0?"active status":"expired status");
            }
        }finally{s.close();p.edit().clear().apply();}
    }
}
