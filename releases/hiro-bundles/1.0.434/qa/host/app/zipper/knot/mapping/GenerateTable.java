package app.zipper.knot.mapping;
import app.zipper.knot.LineVersion;
import java.nio.file.*;
import java.util.*;
public final class GenerateTable {
 public static void main(String[] args) throws Exception {
  var defaults=ConfigKeys.read(new LineVersion.Config());
  var seen=new HashSet<String>();
  System.out.println("package app.zipper.knot;\n\n/** Generated from the original LINE 26.19.2 DEX and resources using Knot 3.2.0 rules. */\nfinal class VerifiedTable {\n    static LineVersion.Config create() {\n        LineVersion.Config c = new LineVersion.Config();");
  for (String line : Files.readAllLines(Paths.get(args[0]))) {
   String[] parts=line.split("\\t",-1); String key=parts[0],value=parts[1];
   if(parts.length!=2||!defaults.containsKey(key)||!seen.add(key))throw new AssertionError(key);
   if(Objects.toString(defaults.get(key)).equals(value))continue;
   String literal=defaults.get(key) instanceof Integer ? Integer.toString(Integer.parseInt(value)) :
    '"'+value.replace("\\","\\\\").replace("\"","\\\"")+'"';
   System.out.println("        c."+key+" = "+literal+";");
  }
  if(!seen.equals(defaults.keySet()))throw new AssertionError("partial table");
  System.out.println("        return c;\n    }\n}");
 }
}
