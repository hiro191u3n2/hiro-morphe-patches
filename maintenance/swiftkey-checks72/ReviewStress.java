package hiro.swiftkey;
import java.util.*;import java.io.*;
public final class ReviewStress {
 static int total,failed;
 static void ok(boolean b,String tag){total++;if(!b){failed++;System.out.println("FAILED Stress "+tag);}}

 public static void main(String[] argv)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
final String[] raw3={"shashinwotoru","shikakuwotoru"},ctx3={"写真を","資格を"},ans3={"撮る","取る"};
for(int i=0;i<2;i++)ok(Boost270.context(ctx3[i],ans3[i])==1&&Boost270.context(ctx3[i],ans3[1-i])==-1,"stress/context/"+ctx3[i]);
ok(Boost270.context("", "取る")==0,"stress/neutral");
class Probe3 { List<String> read(int k)throws Exception{int i=k&1;String[] a={ctx3[i]+ans3[1-i],ctx3[i]+ans3[i]};if(k>=2)Collections.reverse(Arrays.asList(a));List<String> s=new ArrayList<>();for(m40.b b:Trial.run(raw3[i],a))s.add(b.getUserFacingText());return s;} }
final Probe3 probe3=new Probe3();final List<List<String>> ref3=new ArrayList<>();
for(int k=0;k<4;k++){List<String> s=probe3.read(k);ref3.add(s);int i=k&1;ok(s.size()>1&&(ctx3[i]+ans3[i]).equals(s.get(1)),"stress/top/"+k+" "+s);ok(new HashSet<>(s.subList(1,s.size())).size()==s.size()-1,"stress/unique/"+k);System.out.println("STRESS3 "+k+" "+s+" read="+Shared263.read(ctx3[i]+ans3[i])+" / "+Shared263.read(ctx3[i]+ans3[1-i]));}
java.util.concurrent.ExecutorService pool3=java.util.concurrent.Executors.newFixedThreadPool(4);final java.util.concurrent.CountDownLatch gate3=new java.util.concurrent.CountDownLatch(1);List<java.util.concurrent.Future<Integer>> jobs3=new ArrayList<>();
try{for(int w=0;w<4;w++){final int worker=w;jobs3.add(pool3.submit(()->{gate3.await();int dif=0;for(int z=0;z<64;z++){int k=(z*3+worker)&3;if(!ref3.get(k).equals(probe3.read(k)))dif++;}return dif;}));}
gate3.countDown();for(java.util.concurrent.Future<Integer> job:jobs3)ok(job.get(60,java.util.concurrent.TimeUnit.SECONDS)==0,"stress/serial-vs-parallel");}finally{pool3.shutdownNow();}
String cat3=Emoji267.entry("ねこ",0);ok(cat3!=null&&!cat3.isEmpty()&&Emoji267.entry("ねこむしゅる",0)==null,"stress/emoji");
System.out.println("STRESS3 mixed="+Spacing257.join("猫 です\nNew York").replace("\n","\\n")+" plain="+Spacing257.join("猫 です"));
ok("猫です\nNew York".equals(Spacing257.join("猫 です\nNew York")),"stress/mixed-space");
String family3="👩‍👩‍👧‍👧";String mix3=Spacing257.join("猫 "+family3+" 好き");ok(mix3.contains(family3)&&mix3.equals(Spacing257.join(mix3)),"stress/zwj/"+mix3);
final StringBuilder events3=new StringBuilder();LineEnterGesture g3=new LineEnterGesture(500,new LineEnterGesture.Callbacks(){public boolean insertNewline(long t){events3.append('N');return true;}public void replayTap(long t){events3.append('T');}});
Object f3=new Object(),other3=new Object();long old3=g3.begin(f3,1000);g3.cancel(old3);g3.end(old3);
for(int i=0;i<12;i++){long t=1100+50*i,id=g3.begin(other3,t);if(i==8)g3.timeReached(old3,f3,t);g3.up(id,other3,t+20,true);g3.end(id);}
ok("TTTTTTTTTTTT".contentEquals(events3),"stress/rapid/"+events3);
long back3=g3.begin(f3,1800);g3.up(old3,f3,1900,true);g3.timeReached(back3,f3,2300);g3.timeReached(back3,f3,2310);g3.up(back3,f3,2320,true);g3.end(back3);
System.out.println("STRESS3 field="+events3+" emoji="+mix3);
ok("TTTTTTTTTTTTN".contentEquals(events3)&&ref3.get(0).equals(probe3.read(0)),"stress/resume/"+events3);
  System.out.println("ROUND Stress checks="+total+" failed="+failed);if(failed>0)throw new AssertionError("Stress");
 }
}
