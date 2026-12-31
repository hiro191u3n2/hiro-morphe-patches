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
   final Object[] a;Object receiver=this;
   ViewGroup out;int calls;Runnable dispatch;Object result;
   Call(ViewGroup v,Object...args){out=v;a=args;result=out;}
   public Object getArg(int i){return a[i];}
   public Object getThisObject(){return receiver;}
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
   PureBlack.install(p);PureBlack.install(p);ok(hooks.size()==5);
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
   // The outer layout resolves included views without a nested inflate(int, ...) call.
   var home=group(6);var header=new View();header.id=0x7f0b1019;home.list.add(header);
   show(0x7f0e03a7,home);ok(is(header,BLACK));
   header.bg=new ColorDrawable(GREY);var paint=new Call(home,header,null,null);paint.result=false;
   paint.run("e");ok(is(header,BLACK));
   for(int layout:new int[]{0x7f0e03c7,0x7f0e0309,0x7f0e030b}){
     var row=group(0x7f0b116b);var selector=new StateListDrawable();row.bg=selector;
     show(layout,row);if(row.later!=null)row.later.run();
     boolean target=layout!=0x7f0e030b;
     ok(selector.mutations==(target?1:0));
     ok(((ColorDrawable)selector.drawables[4]).getColor()==(target?BLACK:GREY));
     for(int i=0;i<4;i++)ok(((ColorDrawable)selector.drawables[i]).getColor()==(i==3?0xff112244:0xff223344));
   }
   for(int layout:new int[]{0x7f0e012c,0x7f0e0062,0x7f0e01c2}){
     var outer=group(7);var composer=group(layout==0x7f0e01c2?0x7f0b1456:0x7f0b0686);
     var inner=new android.widget.ImageView();inner.id=0x7f0b0696;inner.bg=new ColorDrawable(0xff2a2a2a);
     composer.list.add(inner);outer.list.add(composer);show(layout,outer);
     ok(is(composer,BLACK)&&is(inner,0xff2a2a2a)&&inner.writes==0);
     composer.bg=new ColorDrawable(GREY);outer.later.run();ok(is(composer,BLACK));
   }
   var chatRoom=group(17);var chatHeader=group(0x7f0b067e);var layer=group(8);
   var status=new jp.naver.line.android.common.view.header.BottomAlignedImageView();status.id=0x7f0b205a;
   var spacer=group(0x7f0b06f5);spacer.bg=new ColorDrawable(0);
   layer.list.add(status);chatHeader.list.add(layer);chatRoom.list.add(spacer);chatRoom.list.add(chatHeader);
   var activity=new jp.naver.line.android.activity.chathistory.ChatHistoryActivity();activity.root=chatRoom;
   var painter=new of8.g();painter.a=chatHeader;
   show(0x7f0e012c,chatRoom);ok(is(status,BLACK)&&is(spacer,0));
   status.bg=new ColorDrawable(GREY);chatRoom.later.run();ok(is(status,BLACK));
   Call bind=new Call(null,activity,null,null,null,null);
   bind.dispatch=()->status.bg=new ColorDrawable(GREY);bind.run("a");ok(is(status,BLACK));
   Call pre=new Call(null,false);pre.receiver=painter;pre.dispatch=()->status.bg=new ColorDrawable(BLACK);
   pre.run("d");status.setBackgroundColor(GREY);ok(is(status,BLACK));
   var guard=status.bg;
   for(int i=0;i<120;i++){status.setBackgroundColor(GREY);ok(is(status,BLACK)&&status.bg==guard);}
   for(int color:new int[]{0,0x78111111,0xffffffff,0xff0088aa,0xff121212}){
     status.setBackgroundColor(color);ok(is(status,color));
   }
   on.enabled=false;status.setBackgroundColor(GREY);ok(is(status,GREY));
   new Call(null,activity).run("a");ok(is(status,GREY));
   on.enabled=true;new Call(null,activity).run("a");ok(is(status,BLACK));
   for(int i=0;i<9;i++){
      status.bg=new ColorDrawable(GREY);
      switch(i){
        case 0:chatHeader.id=7;break;
        case 1:status.id=7;break;
        case 2:status.bg=null;break;
        case 3:status.tint=new android.content.res.ColorStateList();break;
        case 4:status.bg=new BitmapDrawable();break;
        case 5:status.bg=new StateListDrawable();break;
        case 6:status.bg=new ColorDrawable(0x78111111);break;
        case 7:status.bg.filter=new android.graphics.ColorFilter();break;
        case 8:status.bg.state=true;break;
      }
      var old=status.bg;int seen=status.writes;
      new Call(null,activity).run("a");var shared=new Call(null,true);shared.receiver=painter;shared.run("d");
      ok(status.bg==old&&status.writes==seen);
      chatHeader.id=0x7f0b067e;status.id=0x7f0b205a;status.tint=null;
   }
   var unbound=new Call(null,activity);unbound.dispatch=()->{throw new IllegalStateException("app");};
   try{unbound.run("a");ok(false);}catch(IllegalStateException app){ok(unbound.calls==1);}
   System.out.println("PASS chat status: inflate, post, shared and room binding, 120 animation writes, other headers, custom colors and AMOLED switch");
   var main=group(8);var bar=new android.widget.ImageView();bar.id=0x7f0b0352;main.list.add(bar);
   var nav=new BitmapDrawable();bar.bg=nav;show(0x7f0e00b0,main);ok(nav.filter!=null);
   for(int i=0;i<5;i++){
     var b=new BitmapDrawable();bar.bg=b;
     if(i==0)b.b.config=android.graphics.Bitmap.Config.HARDWARE;
     if(i==1)b.b.top=0xff111111;
     if(i==2)b.b.bottom=0xffffffff;
     if(i==3)b.b.bottom=0xffcc2233;
     if(i==4)bar.id=0x7f0b0353;
     var change=new Call(main,bar,null,null);change.result=true;change.run("e");
     ok((b.filter!=null)==(i==0)&&!b.b.recycled);
   }
   on.enabled=false;header.bg=new ColorDrawable(GREY);new Call(home,header,null,null).run("e");ok(is(header,GREY));
   root.bg=new ColorDrawable(GREY);root.later.run();show(SETTINGS,root);ok(is(root,GREY));
   Object f=new File("themes/a/theme.json");String path="/data/a/themes/theme.json";
   ok(PureBlack.normalize(null)==null&&PureBlack.normalize(f)==f&&PureBlack.normalize(path)==path);
   ok(PureBlack.normalize("themes/a/theme.json").equals(f)&&PureBlack.normalize("themes/a/theme.json/").equals(f));
   System.out.println("PASS "+n+" runtime assertions on the extension DEX: theme, settings, chat, colors, protected drawables, attachment, caching, redirection, exceptions");
 }
}
