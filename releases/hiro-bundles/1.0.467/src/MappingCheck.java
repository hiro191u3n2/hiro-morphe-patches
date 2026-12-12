package app.zipper.knot.mapping;
import app.zipper.knot.*;import java.nio.file.*;import java.util.*;import java.lang.reflect.*;
public final class MappingCheck {
 public static void main(String[] args)throws Exception{
  Class<?> table=Class.forName("app.zipper.knot.VerifiedTable33");var make=table.getDeclaredMethod("create");make.setAccessible(true);
  var a=(LineVersion.Config)make.invoke(null);var got=ConfigKeys.read(a);
  var expected=new HashMap<String,String>();
  for(String line:Files.readAllLines(Paths.get(args[0]))){var p=line.split("\\t",-1);expected.put(p[0],p[1]);}
  if(expected.size()!=687||!got.keySet().equals(expected.keySet()))throw new AssertionError("shape");
  for(var e:got.entrySet())if(!e.getValue().toString().equals(expected.get(e.getKey())))throw new AssertionError(e.getKey());
  System.out.println("All 687 fields identical to the stock resolver result");
 }
}
