package hiro.swiftkey;
import java.io.*;
import java.util.*;

public final class Contracts {
    static void require(boolean b,String error){if(!b)throw new AssertionError(error);}
    static void example(String ctx,String word,int expected){
        require(Boost270.context(ctx,word)==expected,"context "+word);
    }
    static void select(String raw,String a,String b,String ctx){
        List<m40.b> sample=Driver.items(raw,a,b);
        Flow263 f=Driver.frame(raw,sample); Driver.fill(f);
        System.out.println("DEBUG "+a+" valid "+Boost270.valid(a)+" "+Boost270.valid(b)+" alias "+Boost270.counterpart(a,true)+" context "+Boost270.context(ctx,a)+" "+Boost270.context(ctx,b)+" read "+Boost270.contextualReading(a)+" lexical "+Lexical266.repair(raw,a)+" accept "+Menu262.accept(raw,b)+" time "+Decoder219.timeOrCount(a)+" "+Decoder219.timeOrCount(b)+" fits "+Boost268.fits(sample.get(1),raw,a)+" "+Boost268.fits(sample.get(2),raw,b));
        if(Decoder219.timeOrCount(a))return;
        int idx=Boost270.decide(f,sample,sample,a,ctx,0);
        System.out.println("Context comparison "+a+" -> "+b+" "+idx+" readings "+Shared263.read(a)+" "+Shared263.read(b));
        require(idx==2,"contextual pair");
    }
    public static void main(String[] a)throws Exception{
        Driver.lex=new RankLex(new File("vocab"));
        select("eigawomita","映画を見た","映画を観た","");
        select("chizuwomita","地図を観た","地図を見た","");
        select("tokeiwomita","時計を観た","時計を見た","");
        example("","時計を見る",1);
        example("","映画を観た",1);
        example("","映画を見た",-1);
        example("","映画の時間を見る",0);
        example("","本屋で友達を呼ぶ",1);
        example("音楽を","聴いた",1);
        example("写真を","撮った",1);
        example("","名前を書いた",1);
        example("","駅に着いた",1);
        require(Boost270.pair("映画を見た","映画を観た"),"pair lost");
        require(!Boost270.pair("先に本を読んだ","後で本を呼んだ"),"unsafe multiword change");
        HashMap<String,Integer> weights=new HashMap<>();
        for(String s:Boost270Data.BIGRAM)weights.put(s.substring(0,2),(int)s.charAt(2)-65);
        for(String s:weights.keySet()){
            int v=Boost270.wordScore(s);
            require(v==weights.get(s)+weights.getOrDefault(s.substring(1)+"$",0),"unicode order");
        }
        for(String[] table:new String[][]{Boost270Data.LEX,Boost270Data.CONTEXT})
            for(String s:table)require(s.equals(Boost270.row(table,s.substring(0,s.indexOf(',')))),"index");
        require(Boost270.span("arigatou")>=3||Boost270.span("taberu")>=3,"trie");
        require(Boost270Weights.W.length==35,"feature count");
        List<m40.b> sample=Driver.items("ashitahahareru","明日は晴れる","明日は晴れた");
        Boost270.Budget budget=new Boost270.Budget(sample,"ashitahahareru",false);
        Thread.currentThread().interrupt();
        require(budget.done(),"interruption ignored");
        Thread.interrupted();
        System.out.println("PASS cancellation, contextual collisions, trie, model, unicode bigrams="+weights.size());
    }
}