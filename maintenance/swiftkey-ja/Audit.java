package hiro.swiftkey;
import java.util.*;
import java.io.*;
import java.nio.file.*;
public final class Audit {
 static int bad=0;
 static void want(String id,String actual,String expected){
    boolean ok=Objects.equals(actual,expected);
    System.out.println("CHECK "+id+" "+(ok?"PASS":"FAIL")+" expected="+expected+" got="+actual);
    if(!ok)bad++;
 }
 static void change(String id,String word,String fix){want(id,Boost270.counterpart(word,true),fix);}
 public static void main(String[] a)throws Exception{
    Trial.lex=new RankLex(new File("vocab"));
    change("station","駅に付いた","駅に着いた");
    change("switch","電気を着けた","電気を付けた");
    change("station-stem","空港に付いています","空港に着いています");
    change("film","映画を見た","映画を観た");
    change("clock","時計を観る","時計を見る");
    change("compound","映画を見直した",null);
    change("subject","映画が見つかった",null);
    change("scope","映画の時間を見る",null);
    change("position","写真を取り消した",null);
    change("schedule","予約を取り消す",null);
    change("kana","友達を読み込む",null);
    change("nouns","写真を取引先に送る",null);
    want("verb",""+Boost270.context("","映画を見つけた"),"0");
    want("verbsuffix",""+Boost270.context("","駅に着いた"),"1");
    want("reverse",""+Boost270.counterpart("駅に着いた",false),"駅に付いた");
    String raw="eigawomita";
    List<m40.b> shown=Trial.items(raw,"映画を見た","映画をみた");
    Flow263 f=Trial.frame(raw,shown);Trial.fill(f);
    Thread.currentThread().interrupt();
    try{want("cancel-rewrite",Boost270.alternative(f,shown,"映画を見た",2),null);}
    finally{Thread.interrupted();}
    shown.get(1).subrequest().k="eigawomitai";
    want("stale-rewrite",Boost270.alternative(f,shown,"映画を見た",2),null);
    String[] one={"映画を見た","駅に付いた","電気を着けた","写真を取り消した","映画が見つかった"};
    for(String x:one){
        String r=Shared263.read(x);if(r==null||!Boost268.valid(r))continue;
        List<m40.b> l=Trial.run(r,new String[]{x});
        System.out.print("PANEL "+r);for(m40.b b:l)System.out.print(" "+b.getUserFacingText());System.out.println();
    }
    System.out.println("AUDIT defects "+bad);
    if(a.length>0&&bad!=0)throw new AssertionError("regressions "+bad);
 }
}
