package app.zipper.knot;
public final class Reflect {
 public static Object callMethod(Object obj,String name,Object...args){try{var m=obj.getClass().getDeclaredMethod(name);m.setAccessible(true);return m.invoke(obj);}catch(Exception e){throw new IllegalStateException(e);}}
 public static Object getObjectField(Object obj,String name){try{return obj.getClass().getField(name).get(obj);}catch(Exception e){throw new IllegalStateException(e);}}
 public static long getLongField(Object obj,String name){return ((Number)getObjectField(obj,name)).longValue();}
}
