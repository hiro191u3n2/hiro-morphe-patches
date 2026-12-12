package app.hiro.newx.back;

import android.app.*;
import android.content.*;
import android.net.Uri;
import com.arkivanov.decompose.router.stack.a;
import com.x.android.main.*;
import com.x.models.profile.f0;
import com.x.navigation.*;
import java.util.*;

/** Host-side checks using the target's navigation shape and Android task doubles. */
public class BrowserReturn1250Test {
    static class Url extends Uri {
        final java.net.URI uri;
        Url(String s) { uri=java.net.URI.create(s); }
        public String getScheme(){return uri.getScheme();}
        public String getHost(){return uri.getHost();}
        public List<String> getPathSegments(){return Arrays.asList(uri.getPath().substring(1).split("/"));}
    }
    static class Link extends Intent {
        String action=ACTION_VIEW; String url="https://x.com/example"; int flags;
        public String getAction(){return action;} public Uri getData(){return new Url(url);} public int getFlags(){return flags;}
    }
    static class Task extends ActivityManager.AppTask {
        int removed; String pkg;
        Task(String p){pkg=p;}
        public ActivityManager.RecentTaskInfo getTaskInfo(){
            ActivityManager.RecentTaskInfo info=new ActivityManager.RecentTaskInfo();
            info.taskId=10; info.baseActivity=new ComponentName(){public String getPackageName(){return pkg;}};return info;
        }
        public void finishAndRemoveTask(){removed++;}
    }
    static com.arkivanov.decompose.b child(Object route,Object instance){
        com.arkivanov.decompose.b b=new com.arkivanov.decompose.b();b.a=route;b.b=instance;return b;
    }
    static a stack(Object... routes) {
        List<Object> children=new ArrayList<>();
        for(Object route:routes)children.add(child(route,null));
        a stack=new a();stack.a=(com.arkivanov.decompose.b)children.get(children.size()-1);
        stack.b=children.subList(0,children.size()-1);
        stack.c=new com.arkivanov.decompose.k(){public Object get(int i){return children.get(i);}public int size(){return children.size();}};
        return stack;
    }
    static com.arkivanov.decompose.value.b box(Object value) {
        return new com.arkivanov.decompose.value.b(){public Object b(){return value;}};
    }
    static class Screen extends MainActivity {
        final lb root=new lb();final Link link=new Link();final Task task=new Task(BrowserReturn1250.BERRY);
        String ref=BrowserReturn1250.BERRY;boolean ownRoot,focus=true;int finish,remove,reopen;
        Screen(){rz0 shell=new rz0();shell.a=root;a outer=new a();outer.a=child(null,shell);o=new a01();o.u=box(outer);}
        public boolean hasWindowFocus(){return focus;} public boolean isTaskRoot(){return ownRoot;}
        public int getTaskId(){return 10;} public String getPackageName(){return "com.twitter.android";}
        public Uri getReferrer(){return new Url("android-app://"+ref+"/");} public Intent getIntent(){return link;}
        public Object getSystemService(String name){return new ActivityManager(){public List<AppTask> getAppTasks(){return Arrays.asList(task);}};}
        public void finish(){finish++;} public void finishAndRemoveTask(){remove++;} public void startActivity(Intent i){reopen++;}
        void open(){BrowserReturn1250.open(this,false);}
        void change(Object before,Object after){BrowserReturn1250.changed(root,after,before);}
        void back(Object before,Object after){BrowserReturn1250.committed();change(before,after);}
        int exits(){return finish+remove+task.removed;}
    }
    static int checks;
    static void check(boolean result,String scenario){if(!result)throw new AssertionError(scenario);checks++;}
    public static void main(String[] args){
        Object home=new ff(), further=new Object();xu profile=new xu();f0 key=new f0();key.b="Example";profile.a=key;
        Screen s=new Screen();s.open();s.change(stack(home,profile),stack(home));
        check(s.exits()==0,"programmatic route change");
        s.back(stack(home,profile,further),stack(home,profile));
        check(s.exits()==0,"detail opened from linked profile");
        s.back(stack(home,profile),stack(home,profile));
        check(s.exits()==0,"dialog consumed back");
        s.back(stack(home,profile),stack(home));
        check(s.finish==1 && s.remove==0 && s.reopen==0,"browser shared task preserved");
        s.back(stack(home,profile),stack(home));check(s.exits()==1,"one-shot");
        Screen separate=new Screen();separate.task.pkg=separate.getPackageName();separate.ownRoot=true;separate.open();
        separate.back(stack(home,profile),stack(home));check(separate.remove==1 && separate.reopen==1,"separate X task above launcher");
        Screen warm=new Screen();warm.task.pkg=warm.getPackageName();warm.link.url="https://mobile.twitter.com/user/status/123";BrowserReturn1250.redelivered(warm);
        yn post=new yn();post.b=123;warm.back(Arrays.asList(post),Collections.emptyList());
        check(warm.task.removed==1 && warm.reopen==1,"warm link and nested route in X-owned task");
        Screen parsed=new Screen();parsed.link.url="https://t.co/short";parsed.open();
        BrowserReturn1250.resolved(parsed.link,Arrays.asList(home,further));
        parsed.back(Arrays.asList(home,further),Arrays.asList(new Object()));check(parsed.exits()==0,"unrelated replacement");
        parsed.back(Arrays.asList(home,further),Arrays.asList(home));check(parsed.finish==1,"resolved short link");
        Screen relaunch=new Screen();relaunch.open();relaunch.link.action=Intent.ACTION_MAIN;BrowserReturn1250.redelivered(relaunch);
        relaunch.back(stack(home,profile),stack(home));check(relaunch.exits()==0,"launcher resets external visit");
        Screen other=new Screen();other.ref="com.other.browser";other.open();other.back(stack(home,profile),stack(home));
        check(other.exits()==0,"other referrer");
        Screen history=new Screen();history.link.flags=Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY;history.open();
        history.back(stack(home,profile),stack(home));check(history.exits()==0,"history launch");
        Screen inactive=new Screen();inactive.focus=false;inactive.open();inactive.back(stack(home,profile),stack(home));check(inactive.exits()==0,"background activity");
        Screen independent=new Screen();independent.open();BrowserReturn1250.committed();BrowserReturn1250.changed(inactive.root,stack(home),stack(home,profile));
        check(independent.exits()==0,"different X window");
        Screen rootOnly=new Screen();rootOnly.root.F0=box(stack(profile));rootOnly.open();
        check(BrowserReturn1250.finishRoot(rootOnly) && rootOnly.finish==1,"linked route with no synthetic parent");
        System.out.println(checks+" browser-return checks passed");
    }
}
