package hiro.swiftkey;
import java.util.*;import java.io.*;
public final class ReviewFault {
 static int total,failed;
 static void ok(boolean b,String tag){total++;if(!b){failed++;System.out.println("FAILED Fault "+tag);}}

 public static void main(String[] argv)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
String x="yoyakuwo",z=x+x+x+x;String[] w={"予約を","予約を撮る","予約を取る","予約を取る"};
for(String r:new String[]{"yoyakuw",x,z,z+"a","yoyakuwo!","yoyakuwotoru"}){
 List<m40.b> q=Trial.run(r,w);List<String> v=new ArrayList<>();for(m40.b b:q)v.add(b.getUserFacingText());System.out.println("F raw="+r+" "+v);ok(r.equals(v.get(0)),"F 原文 "+r);}
List<m40.b> a=Trial.items(x,w);Flow263 f=Trial.frame(x,a);Trial.fill(f);List<String> v=new ArrayList<>(),u=new ArrayList<>();for(m40.b b:a)v.add(b.getUserFacingText());Trial.fill(f);for(m40.b b:a)u.add(b.getUserFacingText());System.out.println("F refill "+v+" => "+u);
for(String ctx:new String[]{"予約を","写真を","棚から写真を","予約を。",""}){int d=ctx.equals("予約を")?1:ctx.equals("写真を")?-1:0;ok(Boost270.context(ctx,"取る")==d&&Boost270.context(ctx,"撮る")==-d,"F 同音 "+ctx);}
ok(Boost270.context("本を","呼ぶ")==0&&Boost270.context("友達を","読む")==0&&Boost270.context("予約を","取り消す")==0,"F 異音・複合語");
for(String s:new String[]{"","a b","私 は","私　は","a  b","私\nは","👩‍💻 は"})System.out.println("F space ["+s+"] => ["+Spacing257.join(s)+"]");
for(String s:new String[]{"","ねこ","ねこ。","ねこねこぬぬ"})System.out.println("F emoji ["+s+"] => ["+Emoji267.entry(s,0)+"]");
final StringBuilder log=new StringBuilder();final boolean[] good={false}; Object A=new Object(),B=new Object();
LineEnterGesture g=new LineEnterGesture(500,new LineEnterGesture.Callbacks(){public boolean insertNewline(long n){log.append('N');return good[0];}public void replayTap(long n){log.append('T');}});
long id=g.begin(A,1000);g.timeReached(id,A,1499);ok(log.length()==0,"F 499");g.timeReached(id,A,1500);g.timeReached(id,A,1510);g.up(id,A,1520,true);g.end(id);System.out.println("F fail "+log);ok(log.toString().matches("NT?"),"F retry");
log.setLength(0);good[0]=true;long stale=g.begin(A,2000);g.cancel(stale);id=g.begin(B,2100);g.timeReached(stale,A,2500);g.up(stale,A,2510,true);g.end(stale);ok(log.length()==0,"F stale");
g.timeReached(id,B,2600);g.up(id,B,2601,true);g.up(id,B,2602,true);g.end(id);ok("N".contentEquals(log),"F resume");
id=g.begin(A,3000);g.timeReached(id,B,3500);g.up(id,B,3510,false);g.end(id);ok("N".contentEquals(log),"F wrong field");
id=g.begin(A,4000);g.up(id,A,4499,true);g.end(id);g.timeReached(id,A,4500);System.out.println("F recovered "+log);ok("NT".contentEquals(log),"F tap");
  System.out.println("ROUND Fault checks="+total+" failed="+failed);if(failed>0)throw new AssertionError("Fault");
 }
}
