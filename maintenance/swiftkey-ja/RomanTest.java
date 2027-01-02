package hiro.swiftkey;
import java.util.*;import java.io.*;
public class RomanTest {
 public static void main(String[] a)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
  for(String k:new String[]{"konnichiha","konnnichiha","onna","onnna","shinbun","shimbun","nihongo","konnya","honnwoyonda","yamamotowoyonda","konnichihasekai","konbanha","ge-muwosuru"}){
    String kana=TapKana.read(k);
    String[] s=Trial.start(k);
    List<m40.b> l=Trial.run(k,s);
    System.out.print("READ "+k+" "+kana+" "+TapKana.hepburn(k)+" => ");
    for(int i=1;i<Math.min(9,l.size());i++)System.out.print(" "+l.get(i).getUserFacingText());
    System.out.println();
  }
 }
}