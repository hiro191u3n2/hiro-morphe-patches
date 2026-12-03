package app.zipper.knot.mapping;
import android.content.res.Resources;
import java.nio.file.*;
import java.util.*;
import org.luckypray.dexkit.DexKitBridge;
public class Resolve {
 public static void main(String[] args) throws Exception {
  System.load(Paths.get(args[0]).toAbsolutePath().toString());
  Map<String,Integer> ids=new HashMap<>();
  for(String line:Files.readAllLines(Paths.get(args[2]))){String[] parts=line.split("\\t");ids.put(parts[0],Integer.decode(parts[1]));}
  try(DexKitBridge bridge=DexKitBridge.create(args[1])) {
   bridge.setThreadNum(3);
   var result=Mappings.resolve(bridge,new Resources(ids),"jp.naver.line.android");
   if(result.errors!=0)throw new AssertionError("resolver errors: "+result.errors);
   ConfigKeys.read(result.config).forEach((k,v)->System.out.println(k+"\t"+v));
   System.err.println("Unresolved: "+Mappings.unresolved(result.config,"26.19.2"));
  }
 }
}
