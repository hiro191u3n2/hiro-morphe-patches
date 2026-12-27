package app.zipper.knot;
import android.app.Activity;
import android.util.Log;
import android.os.*;
import android.widget.*;
import android.view.*;
import android.content.*;
import java.util.*;
import java.lang.reflect.*;
public final class Companion {
  static void require(boolean ok,String s){if(!ok)throw new AssertionError(s);}
  static void run(Activity a,int seed)throws Exception{
    Handoff h=new Handoff();
    ContactMarks.app=ChatDots.app=a.getApplication();
    ContactMarks.hint=Main.options.find("hiro_contact_hint");ContactMarks.hint.enabled=true;
    ContactMarks.lock=Main.options.find("hiro_contact_lock");ContactMarks.lock.enabled=true;
    ContactMarks.source=Main.options.find("prevent_premium_block");ContactMarks.source.enabled=true;
    ChatRows.localToWindow=Handoff.Coord.class.getDeclaredMethod("pos",long.class);
    ChatRows.size=Handoff.Coord.class.getDeclaredMethod("size");
    MarkState.estimates=Collections.singleton(Handoff.A);MarkState.locks=Collections.singleton(Handoff.B);
    Random rnd=new Random(seed);
    Set<String> seqs=new HashSet<>();
    for(int run=0;run<256;run++){
       Handoff.Coord[] pos={new Handoff.Coord(a),new Handoff.Coord(a),new Handoff.Coord(a)};
       String[] ids={Handoff.A,Handoff.B,Handoff.C,""};
       h.focus(a);
       for(int i=0;i<3;i++)h.place(ids[i],pos[i]);
       int old=MarkRows.visit();
       h.sleep();
       String trace="";
       for(int i=0,n=rnd.nextInt(10)+5;i<n;i++){
          int p=rnd.nextInt(3),q=rnd.nextInt(4);
          h.place(ids[q],pos[p]);trace+=p+"."+q;
       }
       List<String> wanted=new ArrayList<>(Arrays.asList(ids)); Collections.shuffle(wanted,rnd);
       for(int i=0;i<3;i++)h.place(wanted.get(i),pos[i]);
       seqs.add(trace+wanted);
       ChatDots.live=ContactMarks.live=true;
       DotRows.foreground(a,true);MarkRows.foreground(a,true,true);
       MarkRows.ready(old);
       for(MarkRows.Mark m:MarkRows.modern.values())require(!m.active,"late completion "+run);
       MarkRows.ready(MarkRows.visit());
       Set<String> shown=new HashSet<>(wanted.subList(0,3));shown.remove("");
       require(shown.equals(DotRows.modern.keySet())&&shown.equals(MarkRows.modern.keySet()),"ids "+run);
       for(String id:shown){
          MarkRows.Mark m=MarkRows.modern.get(id);
          require(m.coord.get()==pos[wanted.indexOf(id)]&&DotRows.modern.get(id).coord.get()==m.coord.get(),"coords "+run);
          int expected=id.equals(Handoff.A)?1:id.equals(Handoff.B)?2:0;
          require(m.color==expected&&m.active==(expected!=0),"icon "+run);
       }
       h.sleep();DotRows.saved.clear();MarkRows.saved.clear();
    }
    require(seqs.size()==256,"duplicate");
    Log.i("KnotAudit","RESHUFFLE seed="+seed+" unique="+seqs.size()+" failures=0");
    ChatDots.live=true; DotRows.root=new java.lang.ref.WeakReference<>(a.getWindow().getDecorView());
    DotRows.observer=new FileObserver(a.getCacheDir().getPath()){public void onEvent(int e,String p){}};
    DotRows.retried=true;DotRows.running=true;DotRows.fetching=Collections.singleton(Handoff.B);
    DotRows.recheck.run();
    DotRows.accept(Collections.singletonMap(Handoff.B,DotStore.NEW),DotRows.generation,Handoff.C);
    require(DotRows.pending==0&&!DotRows.running&&DotRows.initialComplete,"redundant retry");
    DotRows.background();ChatDots.live=false;
    SharedPreferences p=a.getSharedPreferences("knot_call_audio_v1",0);
    p.edit().clear().putInt("speaker.rx",-6).putInt("bt.rx",-3).commit();
    CallAudioSession s=new CallAudioSession(a,h,Handoff.A);
    try{
      Constructor<CallAudioPanel> ctor=CallAudioPanel.class.getDeclaredConstructor(View.class,CallAudioSession.class);
      ctor.setAccessible(true);CallAudioPanel panel=ctor.newInstance(new View(a),s);
      SeekBar v=((SeekBar[])Handoff.field(panel.getClass(),"sliders").get(panel))[1];
      v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);v.layout(0,0,1000,128);
      CallProfile q=s.profile;
      q.select("speaker","speaker",true);long t=SystemClock.uptimeMillis();
      h.event(v,t,0,725);h.event(v,t,2,850);int keep=q.rx;
      q.select("bt","BT",false);q.select("speaker","speaker",true);
      h.event(v,t,2,120);h.event(v,t,1,120);
      require(q.rx==keep&&p.getInt("speaker.rx",99)==keep&&p.getInt("bt.rx",99)==-3,"ABA");
      s.routeUnknown=true;
      h.event(v,t,0,720);h.event(v,t,2,260);s.routeUnknown=false;h.event(v,t,1,260);
      require(q.rx==keep&&p.getInt("speaker.rx",99)==keep,"unknown");
      Constructor<VoiceEndpoint> ec=VoiceEndpoint.class.getDeclaredConstructor(Object.class,int.class,int.class);ec.setAccessible(true);
      VoiceEndpoint ep=ec.newInstance(new Object(),48000,1);s.playback=ep;
      s.updateUi=()->{};q.metrics=false;s.metricsVisibility();
      Method stamp=ep.getClass().getDeclaredMethod("measure",long.class,boolean.class,boolean.class,boolean.class);stamp.setAccessible(true);
      stamp.invoke(ep,-1L,false,false,false);
      long at=Handoff.field(ep.getClass(),"lastFrame").getLong(ep);
      require(at!=0&&ep.activeAt(at+1499999999L)&&!ep.activeAt(at+1500000000L),"off metrics boundary");
      s.updateUi=null;s.metricsVisibility();
      require(!ep.watchActivity,"poll off");
      stamp.invoke(ep,-1L,false,false,false);
      require(Handoff.field(ep.getClass(),"lastFrame").getLong(ep)==at,"inactive overhead");
      Log.i("KnotAudit","CONTROL recovery=once ABA=ok ambiguous=ok metricsOff=ok timerStopped=ok");
    }finally{s.close();p.edit().clear().apply();}
  }
}
