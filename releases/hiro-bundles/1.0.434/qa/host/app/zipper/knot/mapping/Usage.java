package app.zipper.knot.mapping;
import org.luckypray.dexkit.*; import org.luckypray.dexkit.result.*;import java.nio.file.*;
public class Usage{public static void main(String[] a){System.load(Paths.get(a[0]).toAbsolutePath().toString());try(var b=DexKitBridge.create(a[1])){b.setThreadNum(3); for(int i=2;i<a.length;i++){var m=b.getMethodData(a[i]);System.out.println(a[i]+" <- "+(m==null?"absent":m.getCallers()));}}}}
