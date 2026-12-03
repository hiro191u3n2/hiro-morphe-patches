package app.zipper.knot;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.zip.*;
import io.github.libxposed.api.XposedInterface;

public final class FirstUseCheck {
 public static class Choice { public final String value; public Choice(String v){value=v;} }
 public static class Picker { public static String show(Choice choice){return choice.value;} }
 private static void check(boolean value){if(!value)throw new AssertionError();}
 @SuppressWarnings("unchecked") private static <T>T proxy(Class<T> t,InvocationHandler h){return (T)Proxy.newProxyInstance(t.getClassLoader(),new Class[]{t},h);}
 public static void main(String[] args)throws Throwable {
  ClassLoader loader=FirstUseCheck.class.getClassLoader();
  check(ColdStartHost.matches(new File(args[0])));check(!ColdStartHost.matches(new File(args[1])));
  check(!FirstUse.photo(loader));check(!FirstUse.skipLayout(1));
  var field=ColdStartHost.class.getDeclaredField("verified");field.setAccessible(true);field.setBoolean(null,true);
  LineVersion.Config cfg=VerifiedTable.create();
  cfg.camera.captureChoiceClass=Choice.class.getName();cfg.camera.captureChooserClass=Picker.class.getName();
  var cached=LineVersion.class.getDeclaredField("cachedConfig");cached.setAccessible(true);cached.set(null,cfg);
  Class<?> pending=FirstUse.chooser(Choice.class.getName(),loader);
  check(pending!=Choice.class);
  var choice=FirstUse.newChoice(pending,new Object[]{"first"});
  check("first".equals(FirstUse.showChoice(pending,"show",new Object[]{choice})));
  check(FirstUse.editing(FirstUse.edit(Choice.class.getName(),loader))==Choice.class);
  check(FirstUse.skipLayout(1));check(!FirstUse.skipLayout(0x7f0e011f));
  XposedInterface.Hooker[] hook={null};
  Knot.module=proxy(XposedInterface.class,(p,m,a)->{
   check(m.getName().equals("hook"));check(a[0].equals(jp.naver.line.android.util.c1.class.getDeclaredMethod("a")));
   return proxy(XposedInterface.HookBuilder.class,(b,n,x)->{hook[0]=(XposedInterface.Hooker)x[0];return null;});
  });
  check(FirstUse.photo(loader));
  for(zj8.a.b stock:List.of(new zj8.a$b$a(1280,76),new zj8.a$b$b(960,70))) {
   var chain=proxy(XposedInterface.Chain.class,(p,m,a)->{check(m.getName().equals("proceed"));return stock;});
   var quality=(zj8.a.b)hook[0].intercept(chain);
   check(quality.getClass()==stock.getClass() && quality.dimension==99999 && quality.quality==100 && stock.quality<100);
   check(hook[0].intercept(chain)==quality);
  }
  var other=new Object();check(new FirstUse.PhotoProfiles().quality(other)==other);
  check(new FirstUse.PhotoProfiles().quality(null)==null);
  System.out.println("Matched original LINE and rejected different APK. First shared/normal photo factory call, both actual profile ABIs, first camera chooser and edit provider, non-target layout and stock fallback passed.");
 }
}
