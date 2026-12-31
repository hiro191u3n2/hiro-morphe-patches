package app.zipper.knot;
import app.zipper.knot.hooks.PureBlack;
import io.github.libxposed.api.XposedInterface;
import android.view.*;
import android.graphics.drawable.*;
import java.io.*;
import java.util.*;
import java.lang.reflect.*;

public class Probe implements XposedInterface {
 static final int GREY=0xff111111, BLACK=0xff000000, SETTINGS=0x7f0e048f, CHAT=0x7f0e02bd;
 static final Map<String,Hooker> hooks=new HashMap<>();
 static int n;
 static void ok(boolean x){if(!x)throw new AssertionError("case "+(n+1));n++;}
 public HookBuilder hook(Executable e){return h->{ok(hooks.put(e.getName(),h)==null);return ()->{};};}
 static class Call implements Chain{
   final Object[] a;
   ViewGroup out;int calls;Runnable dispatch;Object result;
   Call(ViewGroup v,Object...args){out=v;a=args;result=out;}
   public Object getArg(int i){return a[i];}
   public Object getThisObject(){return this;}
   public List<Object> getArgs(){return Arrays.asList(a);}
   public Object proceed(){calls++;if(dispatch!=null)dispatch.run();return result;}
   public Object proceed(Object[] v){throw new AssertionError();}
   void run(String key)throws Throwable{ok(hooks.get(key).intercept(this)==result);ok(calls==1);}
 }
 static ViewGroup group(int id){var v=new ViewGroup();v.id=id;return v;}
 static void show(int layout,ViewGroup v)throws Throwable{new Call(v,layout,null,false).run("inflate");}
 static boolean is(View v,int color){return ((ColorDrawable)v.bg).getColor()==color;}
 public static void main(String[] args)throws Throwable{
   var on=Main.options.useAmoledTheme;
   var p=new LoadParam();Knot.module=new Probe();
   PureBlack.install(p);ok(hooks.isEmpty());
   on.enabled=true;
   p.processName+=":push";PureBlack.install(p);ok(hooks.isEmpty());
   p.processName=p.packageName;
   SettingsStore.ctx.version="26.19.0";PureBlack.install(p);ok(hooks.isEmpty());
   SettingsStore.ctx.version="26.20.0";
   PureBlack.install(p);PureBlack.install(p);ok(hooks.size()==2);
   var root=group(0x7f0b1e82);var cover=group(0x7f0b1e26);var other=group(123);
   root.list.add(cover);root.list.add(other);show(SETTINGS,root);
   ok(is(root,BLACK)&&is(cover,BLACK)&&is(other,GREY));
   root.bg=new ColorDrawable(GREY);root.later.run();
   ok(is(root,BLACK)&&root.writes==2&&cover.writes==1);
   cover.bg=new ColorDrawable(GREY);Call late=new Call(root,root,null);late.result=false;late.run("g");
   ok(is(cover,BLACK)&&Boolean.FALSE.equals(late.result));
   var chat=group(9);var surface=group(101);var message=group(102);var text=new View();text.id=103;
   var image=group(104);image.bg=new Drawable();
   chat.list.addAll(List.of(surface,message,text,image));show(CHAT,chat);
   ok(is(chat,BLACK)&&is(surface,BLACK)&&is(message,GREY)&&text.writes==0&&image.writes==0);
   ok(chat.resources.opens==1&&chat.resources.closed==1);
   show(CHAT,chat);ok(chat.resources.opens==1&&chat.writes==1);
   chat.resources.c.mode++;show(CHAT,chat);ok(chat.resources.opens==2&&chat.resources.closed==2);
   for(int c:new int[]{0,0x7f111111,0xff202020,0xff1f1f1f,0xffeeeeee,0xffffffff,BLACK,0xff123456}){
     var x=group(1);x.bg=new ColorDrawable(c);show(CHAT,x);ok(is(x,c)&&x.writes==0);
   }
   for(int i=0;i<6;i++){
     var x=group(1);
     switch(i){
       case 0:x.bg.state=true;break;
       case 1:x.bg.filter=new android.graphics.ColorFilter();break;
       case 2:x.bg=new ColorDrawable(GREY){};break;
       case 3:x.tint=new android.content.res.ColorStateList();break;
       case 4:x.bg=null;break;
       case 5:x.ctx.id="other";break;
     }
     show(CHAT,x);ok(x.writes==0);
   }
   var parent=group(2);var prior=group(3);var add=group(4);parent.list.add(prior);
   var attached=new Call(parent,CHAT,parent,true);attached.dispatch=()->parent.list.add(add);attached.run("inflate");
   ok(is(add,BLACK)&&is(prior,GREY)&&is(parent,GREY));
   var many=new Call(parent,CHAT,parent,true);many.dispatch=()->parent.list.addAll(List.of(group(5),group(6)));many.run("inflate");
   ok(is(parent,GREY)&&is(parent.list.get(2),GREY)&&is(parent.list.get(3),GREY));
   show(0x7f0e0300,parent);show(0x010e1234,parent);ok(is(parent,GREY));
   var boom=new Call(parent,CHAT,parent,false);var error=new IllegalStateException();
   boom.dispatch=()->{throw error;};
   try{boom.run("inflate");throw new AssertionError();}catch(IllegalStateException ex){ok(ex==error&&boom.calls==1);}
   on.enabled=false;root.bg=new ColorDrawable(GREY);root.later.run();show(SETTINGS,root);ok(is(root,GREY));
   Object f=new File("themes/a/theme.json");String path="/data/a/themes/theme.json";
   ok(PureBlack.normalize(null)==null&&PureBlack.normalize(f)==f&&PureBlack.normalize(path)==path);
   ok(PureBlack.normalize("themes/a/theme.json").equals(f)&&PureBlack.normalize("themes/a/theme.json/").equals(f));
   System.out.println("PASS "+n+" runtime assertions on the extension DEX: theme, settings, chat, colors, protected drawables, attachment, caching, redirection, exceptions");
 }
}
