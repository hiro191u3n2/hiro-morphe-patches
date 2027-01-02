package hiro.swiftkey;
import java.util.*;import java.io.*;
public final class ReviewZFresh {
 static int total,failed;
 static void ok(boolean b,String tag){total++;if(!b){failed++;System.out.println("FAILED ZFresh "+tag);}}

 public static void main(String[] argv)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
{
for(String[] x:new String[][]{{"写真を","撮った","取った"},{"予約を","取った","撮った"},{"先生に","会いました","合いました"},{"サイズが","合いました","会いました"},{"","会いました","合いました"}}){
 int a=Boost270.context(x[0],x[1]), b=Boost270.context(x[0],x[2]);System.out.println("Fctx "+Arrays.toString(x)+" "+a+","+b);ok(x[0].isEmpty()?a==0&&b==0:a>=0&&b<=0,"F反対方向の補正なし "+x[0]);}
java.util.function.Function<List<m40.b>,List<String>> show=l->{List<String> s=new ArrayList<>();for(m40.b i:l)s.add(i.getUserFacingText());return s;};
for(String[] x:new String[][]{{"薬が","kikimashita","聞きました","効きました"},{"事情を","kikimashita","聴きました","聞きました"},{"音楽を","kikimashita","聞きました","聴きました"},{"駅に","tsukimashita","付きました","着きました"},{"薬を","kikimashita","聞きました","効きました"},{"駅を","tsukimashita","付きました","着きました"},{"先生に","aimashita","合いました","会いました"}}){
 List<m40.b> u=Trial.items(x[1],x[2],x[3]); Flow263 h=Trial.frame(x[1],u); List<String> before=show.apply(u);Trial.fill(h);Object res=Boost270.alternative(h,u,x[2],2,x[0]);
 System.out.println("Fsplit "+x[0]+"|"+before+" => "+res+" / "+show.apply(u)+" ctx="+Boost270.context(x[0],x[2])+","+Boost270.context(x[0],x[3]));ok(x[1].equals(show.apply(u).get(0)),"F分割原文 "+x[0]);}
for(String[] x:new String[][]{{"shashinwototta","写真を取った","写真を撮った"},{"yoyakuwototta","予約を撮った","予約を取った"},{"senseiniaimashita","先生に合いました","先生に会いました"},{"saizugaaimashita","サイズが会いました","サイズが合いました"},{"aimashita","合いました","会いました"}}){
 List<String> s=show.apply(Trial.run(x[0],new String[]{x[1],x[2]}));System.out.println("Frank "+x[0]+" "+s);ok(x[0].equals(s.get(0))&&s.subList(1,s.size()).contains(x[2]),"F原文と正候補保持 "+x[0]);}
List<m40.b> l=Trial.items("shashinwototta","写真を取った");Flow263 f=Trial.frame("shashinwototta",l);Trial.fill(f);List<String> once=show.apply(l);Trial.fill(f);System.out.println("Ftwice "+once+" / "+show.apply(l));ok(once.equals(show.apply(l)),"F同一入力の再補充");
l=Trial.items("shashinwototta","写真を取った");f=Trial.frame("shashinwototta",l);l.clear();l.addAll(Trial.items("aimashita","会いました"));List<String> replaced=show.apply(l);Trial.fill(f);System.out.println("Fstale "+replaced+" / "+show.apply(l));ok(replaced.equals(show.apply(l)),"F入力切替後の旧処理");
ok(Boost270.choose(f,l,l,"会いました","")==0&&Boost270.alternative(f,l,"会いました",2,"")==null,"stale action");
for(String x:new String[]{"東京 駅","東京　駅","New York","東京 OpenAI","A  B","前\n後"})System.out.println("Fspace ["+x+"] => ["+Spacing257.join(x)+"]");
for(String x:new String[]{"ねこ","さくら","ありがとう","ねこです","ぬぬめへ"})System.out.println("Femoji "+x+" "+Emoji267.entry(x,0));
final int[] c=new int[2];Object field=new Object();LineEnterGesture g=new LineEnterGesture(500,new LineEnterGesture.Callbacks(){public boolean insertNewline(long t){c[0]++;return true;}public void replayTap(long t){c[1]++;}});
long id=g.begin(field,1000);g.up(id,field,1499,true);g.end(id);ok(Arrays.equals(c,new int[]{0,1}),"F499ms短押し "+Arrays.toString(c));
id=g.begin(field,2000);g.timeReached(id,field,2500);g.timeReached(id,field,2501);g.up(id,field,2502,true);g.end(id);ok(Arrays.equals(c,new int[]{1,1}),"F500ms改行1回 "+Arrays.toString(c));
long old=g.begin(field,3000);g.cancel(old);id=g.begin(field,3400);g.timeReached(old,field,3500);g.up(old,field,3501,true);g.end(old);ok(Arrays.equals(c,new int[]{1,1}),"F中断した古いタイマーの無効化");
g.up(id,field,3600,true);g.end(id);ok(Arrays.equals(c,new int[]{1,2}),"F次の操作を妨げない "+Arrays.toString(c));
}
  System.out.println("ROUND ZFresh checks="+total+" failed="+failed);if(failed>0)throw new AssertionError("ZFresh");
 }
}
