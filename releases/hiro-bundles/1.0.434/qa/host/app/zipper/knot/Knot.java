package app.zipper.knot;
import io.github.libxposed.api.XposedInterface;
public class Knot {
 public static String processName; public static XposedInterface module;
 public static void log(String s){System.err.println(s);} public static void log(String s,Throwable t){System.err.println(s);t.printStackTrace();}
}
