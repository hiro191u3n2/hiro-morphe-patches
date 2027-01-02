package hiro.swiftkey;
import java.util.*;
import java.io.*;
public class Probe72 {
 static int fail=0,count=0;
 static void check(String tag,Object got,Object expected){
    count++;
    boolean ok=Objects.equals(got,expected);
    if(!ok)fail++;
    System.out.println("P72 "+tag+" "+(ok?"PASS":"FAIL")+" expected="+expected+" got="+got);
 }
 static void fixed(String tag,String text,String expected){check(tag,Boost270.counterpart(text,true),expected);}
 public static void main(String[] a)throws Exception{
   Trial.lex=new RankLex(new File("vocab"));
   fixed("desk","机から古い写真を取った",null);
   fixed("shelf","棚に置いてある写真を取った",null);
   fixed("album","アルバムから昔の写真を取った",null);
   fixed("ontop","机の上にある写真を取って",null);
   fixed("source","封筒の中から一枚の写真を取った",null);
   fixed("box","箱の中に入っていた写真を取る",null);
   fixed("time","今から写真を取った","今から写真を撮った");
   fixed("landscape","展望台から風景を取った","展望台から風景を撮った");
   fixed("restart","机から離れて写真を取った","机から離れて写真を撮った");
   fixed("suffix","東京駅に付いた","東京駅に着いた");
   fixed("station","昨日駅に付いた","昨日駅に着いた");
   fixed("destination","駅に付いていく",null);
   fixed("film","映画を見たよね","映画を観たよね");
   fixed("notfilm","映画を見つけたよね",null);
   fixed("drug","薬が聞いてきた","薬が効いてきた");
   fixed("easily","見やすい映画を見に行こう","見やすい映画を観に行こう");
   fixed("reading","先生を読んだ","先生を呼んだ");
   fixed("repeat","先生を読んでください","先生を呼んでください");
   fixed("ng","本を呼ぶ",null);
   fixed("voice","本を呼んでいる","本を読んでいる");
   fixed("negative","名前を読んだ",null);
   check("split",Boost270.context("アルバムから昔の","写真を取った"),0);
   check("split2",Boost270.context("机の上に","ある写真を取って"),0);
   check("split3",Boost270.context("映画を","観ましたよね"),1);
   fixed("arrival","駅に付く","駅に着く");
   fixed("polite","会社に付きました","会社に着きました");
   fixed("polite2","本を呼んでいます","本を読んでいます");
   fixed("topic","電気を着けたよ。","電気を付けたよ。");
   fixed("punct","映画を見ましたか？","映画を観ましたか？");
   fixed("storage","冷蔵庫に貼ってあるその写真を取って",null);
   fixed("plate","車の登録番号を撮った",null);
   fixed("call","タクシーを読んでください","タクシーを呼んでください");
   fixed("read","雑誌を呼んだ","雑誌を読んだ");
   fixed("light","電気を着けた","電気を付けた");
   for(String word:new String[]{"机から古い写真を取った","棚から古い写真を取った","机の上にある写真を取って","写真を取った","今から写真を取る","東京駅に付いた","昨日駅に付いた","映画を見たよね","薬が聞いてきた","薬を聞いた","友達を読んだ","地図を描いた","地図を書いた","映画を見ました","写真を撮った","東京駅に着いた"}){
      String raw=Shared263.read(word);
      System.out.print("MENU72 "+word+" "+raw);
      if(raw!=null&&Boost268.valid(raw)){
       for(m40.b m:Trial.run(raw,new String[]{word}))System.out.print(" / "+m.getUserFacingText());
      }
      System.out.println();
   }
   System.out.println("TOTAL72 "+count+" failed="+fail);
   if(a.length>0&&fail!=0)throw new AssertionError();
 }
}
