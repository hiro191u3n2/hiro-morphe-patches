package hiro.swiftkey;
import java.util.*;import java.io.*;
public final class ReviewNormal {
 static int total,failed;
 static void ok(boolean b,String tag){total++;if(!b){failed++;System.out.println("FAILED Normal "+tag);}}

 public static void main(String[] argv)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
java.util.function.Function<List<m40.b>,List<String>> nshow=ls->{List<String> out=new ArrayList<>();for(m40.b x:ls)out.add(String.valueOf(x.getUserFacingText()));return out;};
for(String[] nc:new String[][]{{"tegamiwokaita","手紙を","描いた","書いた"},{"ewokaita","絵を","書いた","描いた"},{"syasinwototta","写真を","取った","撮った"},{"yoyakuwototta","予約を","撮った","取った"},{"honwoyondeiru","本を","呼んでいる","読んでいる"},{"senseiwoyondeiru","先生を","読んでいる","呼んでいる"}}){String nr=nc[0],nx=nc[1],nb=nx+nc[2],ngood=nx+nc[3];
ok(Boost270.context(nx,nc[3])==1&&Boost270.context(nx,nc[2])==-1&&ngood.equals(Boost270.counterpart(nb,true)),"normal sense "+ngood);
String[] nw={nb,ngood};List<String> na=nshow.apply(Trial.run(nr,nw.clone()));List<String> nz=nshow.apply(Trial.run(nr,new String[]{ngood,nb}));Trial.run("eigawomita",new String[]{"映画を観た","映画を見た"}); List<String> ny=nshow.apply(Trial.run(nr,nw.clone()));
System.out.println("normal rank "+nr+" "+na+" vs "+nz+" restored "+ny);ok(na.equals(ny),"normal restore "+nr);}
ok(Boost270.context("棚の上の写真を","取った")==0&&Boost270.counterpart("本を呼ぶ",true)==null&&Boost270.context("今から写真を","撮った")==1,"normal controls");
String ns=Spacing257.join("おはよう ございます"),ne=Emoji267.entry("えがお",0);
System.out.println("normal spacing "+ns+" / "+Spacing257.join("Hello world")+" / "+Spacing257.join("東京 2026"));
System.out.println("normal emoji "+ne+" / "+Emoji267.entry("ねこ",0));
ok(Objects.equals(ns,Spacing257.join("おはよう ございます"))&&Objects.equals(ne,Emoji267.entry("えがお",0)),"normal redisplay");
final int[] nh={0,0};Object nf=new Object();
LineEnterGesture ng=new LineEnterGesture(500,new LineEnterGesture.Callbacks(){public boolean insertNewline(long id){nh[0]++;return true;}public void replayTap(long id){nh[1]++;}});
long ni=ng.begin(nf,1000L);ng.up(ni,nf,1080L,true);ng.end(ni);ok(Arrays.equals(nh,new int[]{0,1}),"normal tap "+Arrays.toString(nh));
ni=ng.begin(nf,2000L);ng.timeReached(ni,nf,2550L);ng.up(ni,nf,2700L,true);ng.end(ni);ok(Arrays.equals(nh,new int[]{1,1}),"normal hold "+Arrays.toString(nh));
ni=ng.begin(nf,3000L);ng.up(ni,nf,3100L,true);ng.end(ni);ok(Arrays.equals(nh,new int[]{1,2}),"normal tap restored "+Arrays.toString(nh));
  System.out.println("ROUND Normal checks="+total+" failed="+failed);if(failed>0)throw new AssertionError("Normal");
 }
}
