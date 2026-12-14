import X.*;
import android.content.Intent;
import android.os.Handler;
import android.view.View;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import com.instagram.mainactivity.InstagramMainActivity;
import com.instagram.profile.fragment.UserDetailFragment;
import com.instagram.url.*;
import java.util.function.Consumer;
import static app.hiro.oneback.runtime.Instagram458Back.*;

public class Back458HostTest {
 static int tests;
 static void check(String name,boolean ok) {
  if(!ok)throw new AssertionError(name);
  System.out.println("PASS "+name); tests++;
 }
 static class Scene {
  InstagramMainActivity host=new InstagramMainActivity();
  Q1kX nav=host.A0C.A03;
  Fragment wrapper;
  Fragment top;
  Scene(Q5pY tab,Fragment f,boolean alternate){
   wrapper=alternate?new Q2Kz():new Q3rG();
   wrapper.attach(host,null);
   nav.tab=tab;nav.wrapper=wrapper;
   top=f;top.attach(host,wrapper);
   if(alternate)wrapper.children.alternate=top;
   else {wrapper.children.normal=top;host.manager.normal=wrapper;}
  }
  boolean undisturbed(){return !host.finishing && host.starts==0 && host.removes==0 && host.switches==0;}
 }
 static void reject(String name, Consumer<Scene> change) {
  Scene s=new Scene(Q5pY.FEED,new Q074(),false);
  change.accept(s);
  check(name,!exitRoot(s.top)&&s.undisturbed());
 }
 static void profiles(boolean alt) {
  UserDetailFragment f=new UserDetailFragment();
  Scene s=new Scene(Q5pY.PROFILE,f,alt);
  observe(s.host);observeProfile(f);
  check("profile/"+alt+" deduped observation",Handler.queue.size()==1);
  boolean consumed=profileResult(f,false);f.removing=true;Handler.drain();
  check("profile/"+alt+" chooses Reels once",consumed&&s.nav.tab==Q5pY.CLIPS&&s.host.switches==1&&s.host.removes==0&&s.host.starts==0);
  f=new UserDetailFragment();
  s=new Scene(Q5pY.PROFILE,f,alt);
  observe(s.host);observeProfile(f);
  consumed=profileResult(f,true);Handler.drain();
  check("profile/"+alt+" native sheet stays",consumed&&s.undisturbed());
  f.view.insets.ime=true;observe(s.host);observeProfile(f);
  check("profile/"+alt+" IME",!profileResult(f,false)&&Handler.queue.isEmpty()&&s.undisturbed());
  f.view.insets.ime=false;f.getParentFragmentManager().count=1;
  check("profile/"+alt+" nonempty stack leaves native",!profileResult(f,false)&&s.undisturbed());
  observe(s.host);f.removing=true;Handler.drain();
  check("profile/"+alt+" actual removal opens Reels",s.nav.tab==Q5pY.CLIPS&&s.host.switches==1);
 }
 static void external(FragmentActivity host) {
  String name=host.getClass().getSimpleName();
  UserDetailFragment f=new UserDetailFragment();
  f.attach(host,null);host.manager.normal=f;
  observe(host);Handler.drain();
  check(name+" no removal",host.starts==0&&!host.finishing);
  observe(host);host.changing=true;f.removing=true;Handler.drain();
  check(name+" configuration transition",host.starts==0&&!host.finishing);
  host.changing=false;f.removing=false;observe(host);host.current=new Intent();f.removing=true;Handler.drain();
  check(name+" replacement intent",host.starts==0&&!host.finishing);
  f.removing=false;observe(host);observeProfile(f);f.added=false;Handler.drain();
  Intent i=host.launched;
  check(name+" external profile to Reels",host.starts==1&&host.finishing&&host.removes==0&&i!=null
   &&i.flags==0x14000000&&"com.instagram.android".equals(i.pkg)
   &&InstagramMainActivity.class.getName().equals(i.cls)
   &&"CLIPS".equals(i.extras.get("MainActivityAccountHelper.STARTUP_TAB"))
   &&"CLIPS".equals(i.extras.get("INSTAGRAM_MAIN_ACTIVITY_INTENT_ENTRANCE_MODULE_EXTRA_FIELD"))
   &&Boolean.TRUE.equals(i.extras.get("is_cold_start_reel_tab")));
 }
 static void pages(boolean alt) {
  Fragment page=new Fragment();
  Scene s=new Scene(Q5pY.CLIPS,page,alt);
  Q7OO viewer=new Q7OO();
  viewer.attach(s.host,page);
  viewer.sheet=true;
  check("pager/"+alt+" viewer overlay first",backOnOtherPage(page)&&!viewer.sheet&&viewer.calls==1&&s.undisturbed());
  Q7OO second=new Q7OO();second.attach(s.host,page);
  check("pager/"+alt+" ambiguous children",!backOnOtherPage(page)&&viewer.calls==1&&second.calls==0&&s.undisturbed());
  second.visible=false;
  viewer.config.A00=Q7OO.Source.PROFILE;
  check("pager/"+alt+" nested profile viewer kept",!backOnOtherPage(page)&&viewer.calls==1&&s.undisturbed());
  viewer.config.A00=Q7OO.Source.CLIPS_TAB_HOMECOMING;
  page.children.count=1;
  check("pager/"+alt+" deep navigation preserved",!backOnOtherPage(page)&&s.undisturbed());
  page.children.count=0;
  page.resumed=false;
  check("pager/"+alt+" inactive parent",!backOnOtherPage(page)&&s.undisturbed());
  page.resumed=true;
  viewer.view.insets.ime=true;
  check("pager/"+alt+" IME",!backOnOtherPage(page)&&s.undisturbed());
  viewer.view.insets.ime=false;
  check("pager/"+alt+" homecoming closes",backOnOtherPage(page)&&s.host.removes==1&&viewer.calls==2&&second.calls==0);
 }
 public static void main(String[] args) {
  for(boolean alt:new boolean[]{false,true}) {
   Scene home=new Scene(Q5pY.FEED,new Q074(),alt);
   check("home/"+alt+" exits and removes",exitRoot(home.top)&&home.host.removes==1&&home.host.finishing);
   check("home/"+alt+" no double removal",!exitRoot(home.top)&&home.host.removes==1);
   Q7OO v=new Q7OO();
   Scene reels=new Scene(Q5pY.CLIPS,v,alt);
   check("Reels/"+alt+" direct viewer",backOnOtherPage(v)&&v.calls==1&&reels.host.removes==1&&reels.host.finishing);
   pages(alt);profiles(alt);
  }
  reject("IME kept",s->s.top.view.insets.ime=true);
  reject("not focused",s->s.top.view.focused=false);
  reject("different root",s->s.top.view.root=new View());
  reject("not attached",s->s.top.view.attached=false);
  reject("half-height or less",s->s.top.view.h=1560);
  reject("half-width or less",s->s.top.view.w=720);
  reject("hidden view",s->s.top.view.shown=false);
  reject("paused fragment",s->s.top.resumed=false);
  reject("destroyed host",s->s.host.destroyed=true);
  reject("not selected",s->s.wrapper.children.normal=new Fragment());
  reject("wrong tab",s->s.nav.tab=Q5pY.SEARCH);
  reject("nonempty back stack",s->s.wrapper.children.count=1);
  reject("navigation unavailable",s->s.host.A0C=null);
  check("unknown and null fallback",!backOnOtherPage(null)&&!backOnOtherPage(new Object())&&!exitRoot(new Object()));
  external(new UrlHandlerActivity());external(new UrlHandlerLauncherActivity());
  check("all callbacks completed",Handler.queue.isEmpty());
  System.out.println(tests+" tests passed using host Android API 37 doubles");
 }
}
