package hiro.swiftkey;
import java.util.*;
import java.io.*;
public final class Boundaries72 {
 static int checked;
 static void expect(boolean b,String tag){checked++;if(!b)throw new AssertionError(tag);}
 static void matrix(){
   String[] spaces={"棚","机","箱","封筒","引き出し","ケース","冷蔵庫","アルバム","ロッカー"};
   String[] paths={"から","の中にある","の上にある","に置いてある","に入っていた","の上から"};
   String[] attrs={"","古い","その","その古い","一枚の","家族の","昔の","あの大切な","その古い家族の","懐かしい","貴重な","汚れた","とても古い","少し色あせた","一枚の古い白黒の家族の"};
   String[] ends={"取った","取って","取る","取りました","取ってください","取ったよね"};
   int n=0,splits=0;
   for(String source:spaces)for(String path:paths)for(String desc:attrs)for(String verb:ends){
      String prefix=source+path+desc+"写真を",full=prefix+verb;
      expect(Boost270.counterpart(full,true)==null,full);
      for(int split=0;split<=prefix.length();split++){
        expect(Boost270.context(full.substring(0,split),full.substring(split))==0,full+" "+split);
        splits++;
      }
      n++;
   }
   int positive=0;
   for(String time:new String[]{"今から","これから","明日は","外で","旅行先で","部屋を出て","机を片付けて","棚から離れて","棚から離れて新しい","棚から出して別の","展望台から","カメラを持って"})for(String verb:ends){
     String root=time+"写真を",full=root+verb;
     expect((root+"撮"+verb.substring(1)).equals(Boost270.counterpart(full,true)),full);
     for(int split=0;split<=root.length();split++)expect(Boost270.context(root.substring(0,split),full.substring(split))==-1,full);
     positive++;
   }
   System.out.println("MATRIX72 source="+n+" split="+splits+" capture="+positive);
 }
 static void panel(String ctx,String word,String expected){
    String raw=Shared263.read(word);expect(raw!=null&&Boost268.valid(raw),"unread "+word);
    List<m40.b> menu=Trial.items(raw,word);
    Flow263 f=Trial.frame(raw,menu);Trial.fill(f);
    String r=Boost270.alternative(f,menu,word,2,ctx);
    System.out.println("CTX72 ["+ctx+"] "+word+" => "+r);
    if(expected!=null)expect(expected.equals(r),"expected "+expected);
    else expect(r==null||!r.contains("撮"),"forbidden capture");
    expect(menu.size()==2&&word.equals(menu.get(1).getUserFacingText()),"mutated");
 }
 static void shell(String input,String expected,String wrong){
   String raw=Shared263.read(input);expect(raw!=null&&Boost268.valid(raw),"invalid "+input);
   List<m40.b> l=Trial.run(raw,new String[]{input});
   String first=l.get(1).getUserFacingText();
   expect(expected.equals(first),"first "+input+" "+first);
   for(m40.b b:l)expect(!b.getUserFacingText().contains(wrong),"bad extra "+wrong);
 }
 public static void main(String[] args)throws Exception{
   Trial.lex=new RankLex(new File("vocab"));
   matrix();
   panel("棚から古い","写真を取った",null);
   panel("アルバムから昔の","写真を取った",null);
   panel("机の上にある","写真を取った",null);
   panel("今から","写真を取った","写真を撮った");
   shell("机から古い写真を取った","机から古い写真を取った","撮");
   shell("棚から古い写真を取った","棚から古い写真を取った","撮");
   shell("机の上にある写真を取って","机の上にある写真を取って","撮");
   shell("映画を見たよね","映画を観たよね","よ寝よう");
   shell("地図を書いた","地図を書いた","書いたい");
   shell("東京駅に付いた","東京駅に着いた","着いたい");
   System.out.println("PASS boundaries72="+checked);
 }
}