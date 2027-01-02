package hiro.swiftkey;
import java.util.*;import java.io.*;
public final class ReviewReading {
 static int total,failed;
 static void ok(boolean b,String tag){total++;if(!b){failed++;System.out.println("FAILED Reading "+tag);}}

 public static void main(String[] argv)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
for(String[] items:new String[][]{{"ewokaita","絵を書いた","絵を描いた"},{"ewoegaita","絵を描いた","絵を書いた"},{"chizuwokaita","地図を書いた","地図を描いた"},{"gitaawohiita","ギターを引いた","ギターを弾いた"},{"tegamiwokaita","手紙を描いた","手紙を書いた"}}){
 String k=items[0],a=items[1],b=items[2];
 List<m40.b> l=Trial.items(k,a,b); Flow263 frame=Trial.frame(k,l);Trial.fill(frame);
 int pick=Boost270.decide(frame,l,l,a,"",0);
 System.out.println("READING72 "+k+" "+a+" / "+b+" read="+Shared263.read(a)+" / "+Shared263.read(b)+" lexical="+Lexical266.repair(k,a)+" fit="+Menu262.accept(k,b)+" protected="+Boost269.protectedByUser(k,"",a,b)+" decision="+pick+" top="+Trial.run(k,new String[]{a,b}).get(1).getUserFacingText());
 ok(l.size()==3&&a.equals(l.get(1).getUserFacingText()),"conserve "+k);
}
  System.out.println("ROUND Reading checks="+total+" failed="+failed);if(failed>0)throw new AssertionError("Reading");
 }
}
