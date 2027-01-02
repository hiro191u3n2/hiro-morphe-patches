package hiro.swiftkey;
import java.util.*;import java.io.*;
public final class ReviewA2 {
 static int total,failed;
 static void ok(boolean b,String tag){total++;if(!b){failed++;System.out.println("FAILED A2 "+tag);}}

 public static void main(String[] argv)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
for (String aX : new String[]{"机に置いてあった写真を取って","机に置いておいた写真を取って","引き出しにしまっておいた写真を取って","壁に貼ってある写真を取る","壁に貼っている写真を取る","データベースを引いた","ベースを引いた","目薬が聞いた","映画を見たかった"})System.out.println("A probe "+aX+" = "+Boost270.context("",aX)+" -> "+Boost270.counterpart(aX,true));
for(String[] aT:new String[][]{{"ekinituita","駅に付いた","駅に着いた"},{"ekinitsuita","駅に付いた","駅に着いた"},{"tegamiwokaita","手紙を描いた","手紙を書いた"},{"gitaawohiita","ギターを引いた","ギターを弾いた"},{"deetabeesuwohiita","データベースを引いた","データベースを弾いた"},{"shashinwototta","写真を取った","写真を撮った"}}){for(int aK=1;aK<=2;aK++){List<m40.b> aR=Trial.run(aT[0],new String[]{aT[aK],aT[3-aK]});System.out.print("A order "+aT[0]+" "+aK);for(m40.b aB:aR)System.out.print(" / "+aB.getUserFacingText());System.out.println();}}
  System.out.println("ROUND A2 checks="+total+" failed="+failed);if(failed>0)throw new AssertionError("A2");
 }
}
