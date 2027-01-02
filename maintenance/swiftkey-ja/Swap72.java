package hiro.swiftkey;
import java.util.*;import java.io.*;
public class Swap72 {
 public static void main(String[] a)throws Exception {
   Trial.lex=new RankLex(new File("vocab"));
   int bad=0;
   for(int k=0;k<=3;k++){
     final int op=k;final String raw="eigawomita",top="映画を見た";
     final List<m40.b> l=Trial.items(raw,top,"映画をみた");
     Flow263 f=Trial.frame(raw,l);Trial.fill(f);
     l.set(1,new Trial.Candidate(raw,top){
        int reads=0;
        public l40.c subrequest(){
          if(++reads==3&&op!=0){
            if(op==1)l.set(1,new Trial.Candidate(raw,top));
            if(op==2)l.set(1,new Trial.Candidate(raw,"資料を見た"));
            if(op==3)l.add(new Trial.Candidate(raw,"無関係"));
          }
          return req;
        }
     });
     String offered=Boost270.alternative(f,l,top,2);
     boolean good=op==0?"映画を観た".equals(offered):offered==null;
     if(!good)bad++;
     System.out.println("SWAP72 "+op+" "+(good?"PASS":"FAIL")+" offer="+offered);
   }
   for(int i=0;i<3;i++){
      final String key="eigawomita";
      final int op=i;
      List<m40.b> list=Trial.items(key,"映画を見た","映画を観た");
      Flow263 frame=Trial.frame(key,list);Trial.fill(frame);
      list.set(2,new Trial.Candidate(key,"映画を観た"){
         int reads=0;
         public l40.c subrequest(){
            if(++reads>1&&op==1)return new Trial.Candidate(key,"映画を観た").req;
            if(reads>1&&op==2)req.k="eigawomitai";
            return req;
         }
      });
      int ranked=Boost270.decide(frame,list,list,"映画を見た","",0);
      boolean good=ranked==(op==0?2:0);
      if(!good)bad++;
      System.out.println("WINNER72 "+op+" "+(good?"PASS":"FAIL")+" id="+ranked);
   }
   if(a.length>0&&bad>0)throw new AssertionError(bad);
 }
}