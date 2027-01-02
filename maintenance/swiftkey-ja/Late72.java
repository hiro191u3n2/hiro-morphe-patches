package hiro.swiftkey;
import java.util.*;import java.io.*;
public class Late72 {
 static int bad,n;
 static void want(String id,Object got,Object expected){
   n++;if(!Objects.equals(got,expected)){bad++;System.out.println("LATE72 FAIL "+id+" got="+got+" expected="+expected);}
 }
 public static void main(String[] argv)throws Exception {
   Trial.lex=new RankLex(new File("vocab"));
   String k="eigawomita",t="映画を見た";
   for(int a=0;a<4;a++){
     final int op=a;
     List<m40.b> m=Trial.items(k,t,"映画を観た","映画を見て","映画を見たい");
     Flow263 f=Trial.frame(k,m);Trial.fill(f);
     m.set(1,new Trial.Candidate(k,t){
         public String getUserFacingText(){throw new IllegalStateException("disposed");}
     });
     m.set(4,new Trial.Candidate(k,"映画を見たい"){
        int calls;
        public l40.c subrequest(){
           if(++calls==2){
             if(op==1)m.set(4,new Trial.Candidate(k,"別の候補"));
             if(op==2)m.set(4,new Trial.Candidate(k,"映画を見たい"));
             if(op==3)m.remove(4);
           }
           return req;
        }
     });
     want("fallback"+op,Boost270.decide(f,m,m,t,"",-4),op==0?-4:0);
   }
   for(int a=0;a<4;a++){
     final int op=a;
     List<m40.b> m=Trial.items(k,t,"映画を観た");
     Flow263 f=Trial.frame(k,m);Trial.fill(f);
     m40.b b=new Trial.Candidate(k,t){
       public l40.c subrequest(){
         if(op==1)m.set(1,new Trial.Candidate(k,t));
         if(op==2)m.add(new Trial.Candidate(k,"入れ替え"));
         if(op==3)m.remove(2);
         return req;
       }
     };
     m.set(1,b);
     want("validate"+op,Boost270.intact(f,m,b,((Trial.Candidate)b).req,k,t,3,0L),op==0);
   }
   for(String p:new String[]{"机の上にあった","机の上に置いてあった古い","棚にあった","机の上に置かれた","箱から出てきた懐かしい","封筒から1枚の","封筒から１枚の","机の上から","箱から懐かしい","棚の中にあった昔の","箱に入っていた３枚の"}){
     want("location:"+p,Boost270.counterpart(p+"写真を取った",true),null);
   }
   for(String p:new String[]{"箱から古い","棚の中にある","今から","会場で","机から離れて"}){
      String left=p+"写真を";
      boolean keep=p.startsWith("箱")||p.startsWith("棚");
      for(int j=0;j<=left.length();j++){
        String s=left.substring(j);
        want("prefix:"+p+"/"+j,Boost270.invalidExtension(s+"取ってください",s+"撮ってください",left.substring(0,j)),keep);
      }
   }
   System.out.println("LATE72 total="+n+" failures="+bad);
   if(argv.length>0&&bad!=0)throw new AssertionError("late "+bad);
 }
}