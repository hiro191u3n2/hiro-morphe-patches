package hiro.swiftkey;
import java.io.*;import java.util.*;import java.nio.file.*;
public final class Paired {
 public static void main(String[] argv)throws Exception{
    java.lang.reflect.Method[] entry=new java.lang.reflect.Method[2];
    for(int i=0;i<2;i++){
       java.net.URLClassLoader box=new java.net.URLClassLoader(
          new java.net.URL[]{new File("classes").toURI().toURL(),new File(i==0?"before.jar":"after.jar").toURI().toURL()},
          ClassLoader.getSystemClassLoader().getParent());
       Class<?> type=Class.forName("hiro.swiftkey.Paired",true,box);
       if(type.getClassLoader()!=box)throw new AssertionError("not isolated");
       type.getMethod("prepare").invoke(null);
       entry[i]=type.getMethod("batch",String.class,int.class);
    }
    for(int r=-6;r<12;r++)for(int i=0;i<2;i++){
        int v=(r&1)^i;
        entry[v].invoke(null,v==0?"before":"after",r);
    }
 }
 static List<String> seq;
 static String[][] inputs;
 static int n;
 public static void prepare()throws Exception{
    Trial.lex=new RankLex(new File("vocab"));
    seq=Files.readAllLines(Paths.get("bench.keys"));n=seq.size();
    inputs=new String[n][];
    for(int i=0;i<n;i++)inputs[i]=Trial.start(seq.get(i));
 }
 public static void batch(String tag,int round)throws Exception{
    com.sun.management.ThreadMXBean bean=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
    long tid=Thread.currentThread().getId();
    {
        long[] times=new long[n];long bytes=0,cpu=0;
        try(PrintWriter p=new PrintWriter(tag+"."+round,"UTF-8")){
        for(int i=0;i<n;i++){
          String raw=seq.get(i);long before=bean.getThreadAllocatedBytes(tid),c=bean.getCurrentThreadCpuTime(),t=System.nanoTime();
          List<m40.b> l=Trial.run(raw,inputs[i]);
          times[i]=System.nanoTime()-t;cpu+=bean.getCurrentThreadCpuTime()-c;bytes+=bean.getThreadAllocatedBytes(tid)-before;
          p.print(raw);for(int k=1;k<l.size();k++)p.print("\t"+l.get(k).getUserFacingText());p.println();
        }}
        Arrays.sort(times);
        if(round>=0)System.out.println("TIMING "+tag+" "+round+" "+n+" "+times[n/2]+" "+times[n*95/100]+" "+bytes/n+" "+cpu/n);
    }
    if(round>=0&&!Arrays.equals(Files.readAllBytes(Paths.get(tag+"."+round)),Files.readAllBytes(Paths.get(tag+".-1"))))throw new AssertionError("nondeterministic");
 }
}