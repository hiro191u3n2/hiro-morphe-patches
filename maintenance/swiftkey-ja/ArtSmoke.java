package hiro.swiftkey;
import java.util.*;
public class ArtSmoke {
 static int checks;
 static void test(boolean condition){checks++;if(!condition)throw new AssertionError("test "+checks);}
 static class Events implements LineEnterGesture.Callbacks {
   int tap,nl;
   public boolean insertNewline(long t){nl++;return true;}
   public void replayTap(long t){tap++;}
 }
 public static void main(String[] a){
  System.out.println("VM "+System.getProperty("java.vm.name")+" "+Boost270.PHONE);
  test("駅に着いた".equals(Boost270.counterpart("駅に付いた",true)));
  test("電気を付けた".equals(Boost270.counterpart("電気を着けた",true)));
  test(Boost270.counterpart("映画が見つかった",true)==null);
  test(Boost270.counterpart("写真を取り消した",true)==null);
  test(Boost270.context("映画","を観た")==1);
  test(Boost270.context("本屋で","友達を呼ぶ")==1);
  test(Boost270.context("","本を呼ぶ")==0);
  test(Boost270.counterpart("名前を読んだ",true)==null);
  test(Boost270.counterpart("山本を呼んだ",true)==null);
  test("絵本を読んだ".equals(Boost270.counterpart("絵本を呼んだ",true)));
  test(Boost270.context("頭痛に","効いた")==1);
  test(Boost270.context("棚から汚れた","写真を取った")==0);
  test(Boost270.context("棚からとても古い","写真を取った")==0);
  test(Boost270.context("箱から懐かしい","写真を取った")==0);
  test(Boost270.context("箱から一枚の古い白黒の家族の","写真を取った")==0);
  test(Boost270.context("棚から離れて貴重な","写真を撮った")==1);
  test(Boost270.counterpart("机から古い写真を取った",true)==null);
  test("映画を観たよね".equals(Boost270.counterpart("映画を見たよね",true)));
  test("東京駅に着いた".equals(Boost270.counterpart("東京駅に付いた",true)));
  test("会社に着きました".equals(Boost270.counterpart("会社に付きました",true)));
  test(Boost270.context("アルバムから昔の","写真を取った")==0);
  test(Boost270.context("今から","写真を取った")==-1);
  test(Boost270.invalidExtension("映画を見ました","映画を見ましたい",""));
  test(!Boost270.invalidExtension("歌いた","歌いたい",""));
  test(Boost270.invalidExtension("写真を取った","写真を撮った","机から古い"));
  test(!Boost270.invalidExtension("写真を取った","写真を撮った","これから"));
  test(Boost270.invalidExtension("映画を見たよね","映画を見たよ寝よう",""));
  test(Boost270.context("机の上に","ある写真を取って")==0);
  test(Boost270.context("写真を","撮ります")==1);
  test(Boost270.context("机","の上から写真を取った")==0);
  test(Boost270.context("今から","写真を撮った")==1);
  test(Boost270.context("引き出しの中から","写真を取った")==0);
  test(Boost270.counterpart("棚からカメラを取った",true)==null);
  test(Boost270.counterpart("机から写真を取った",true)==null);
  test("映画を観に行こう".equals(Boost270.counterpart("映画を見に行こう",true)));
  test("記念の写真を撮った".equals(Boost270.counterpart("記念の写真を取った",true)));
  java.util.List<m40.b> m=Trial.items("eigawomita","映画を見た","映画を観た");
  Flow263 f=Trial.frame("eigawomita",m);
  test(Boost270.invalidExtension("取った","撮った","箱から1枚の写真を"));
  test(Boost270.counterpart("机の上に置いてあった写真を取った",true)==null);
  test(Boost270.context("棚の中にあった懐かしい","写真を取って")==0);
  test(Boost270.counterpart("データベースを引いた",true)==null);
  test(Boost270.counterpart("壁に貼っている写真を取った",true)==null);
  test(Boost270.context("机に置いておいた写","真を取って")==0);
  test(Boost270.context("エレキベースを","弾いた")==1);
  if(Boost270.PHONE){
    Boost270.Budget b=new Boost270.Budget(m,"eigawomita",false);
    b.ns=-1;
    test(!b.stale()&&b.done());
  }
  Thread.currentThread().interrupt();
  try{
    test(Boost270.alternative(f,m,"映画を見た",2)==null);
    test(Boost270.choose(f,m,m,"映画を見た","")==0);
    test(Thread.currentThread().isInterrupted());
  }finally{Thread.interrupted();}
  m.get(1).subrequest().k="eigawomitai";
  test(Boost270.alternative(f,m,"映画を見た",2)==null);
  test(Boost270.choose(f,m,m,"映画を見た","")==0);
  test(m.size()==3&&m.get(1).getUserFacingText().equals("映画を見た"));
  test(Boost270.context("先に写真を","取り消した")==0);
  test("明日の夜".equals(Spacing257.join("明日 の 夜")));
  for(String s:new String[]{"山田 太郎","A Bテスト","Open AI","明日\n朝"," "})test(s.equals(Spacing257.join(s)));
  test(Emoji267.entry("ねこ",0).contains("🐱"));
  test(Emoji267.entry("乾杯",0).contains("🍻"));
  test("こんにちは".equals(Emoji267.read("konnichiha")));
  test("げーむ".equals(TapKana.read("ge-mu")));
  for(int n:new int[]{-1,0,1,4,5,7,10,120,600,720,1080,1440,2147483647})
    for(int size:new int[]{-1,0,1,16,120,600,2147483647}){
      int[] w=EmojiFooter.widths(n,size);long sum=0;
      for(int x:w){test(x>=0);sum+=x;}test(sum==Math.max(0,n));
    }
  Events e=new Events();LineEnterGesture g=new LineEnterGesture(500,e);
  Object editor=new Object();
  long t=g.begin(editor,100);
  g.up(t,editor,120,true);g.end(t);
  System.out.println("tap "+e.tap+" newline "+e.nl);
  long t2=g.begin(editor,1000);
  g.timeReached(t2,editor,1499);test(e.nl==0);
  g.timeReached(t2,editor,1500);g.timeReached(t2,editor,1700);g.up(t2,editor,1800,true);g.end(t2);
  System.out.println("tap "+e.tap+" newline "+e.nl);
  test(e.nl==1&&e.tap==1);
  long t3=g.begin(editor,2000);g.cancel(t3);g.timeReached(t3,editor,2800);
  long t4=g.begin(editor,3100);g.timeReached(t4,new Object(),3700);
  test(!g.owns(t3)&&e.nl==1);
  System.out.println((Boost270.PHONE?"ART":"JVM")+" PASS checks="+checks);
 }
}
