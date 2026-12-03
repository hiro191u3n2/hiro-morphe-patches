package app.zipper.knot.mapping;
import org.luckypray.dexkit.*;import java.nio.file.*;
public class Calls {public static void main(String[] a){System.load(Paths.get(a[0]).toAbsolutePath().toString());try(var b=DexKitBridge.create(a[1])){for(int i=2;i<a.length;i++){var m=b.getMethodData(a[i]);System.out.println(a[i]+" -> "+m.getInvokes()+" fields "+m.getUsingFields());}}}}
