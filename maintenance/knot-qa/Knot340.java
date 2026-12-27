package app.hiro.knot.patches;
import java.util.*;
import app.morphe.patcher.patch.AppTarget;
/** Keep every earlier version in its original patch. No wildcard support. */
public final class Knot340 {
 public static final String BETA="3.4.0-beta1";
 public static List<AppTarget> targets(List<AppTarget> current){
  ArrayList<AppTarget> out=new ArrayList<>();
  out.add(new AppTarget(BETA, Collections.emptyMap(),false,null,null));
  out.addAll(current);return out;
 }
 public static boolean matches(String a,Object b){
  return a.equals(b)||("3.3.1".equals(a)&&BETA.equals(b))||(BETA.equals(a)&&"3.3.1".equals(b));
 }
}
