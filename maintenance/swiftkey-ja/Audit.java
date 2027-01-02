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
    change("surname","山本を呼んだ",null);
    change("surname2","橋本を呼んだ",null);
    change("call","松本を読んだ","松本を呼んだ");
    change("staff","店員を読んで","店員を呼んで");
    change("move","舞台を見に行きたい","舞台を観に行きたい");
    change("unrelated","映画を見にくい",null);
    change("camera","棚からカメラを取って",null);
    change("album","机から写真を取った",null);
    change("photo","記念の写真を取った","記念の写真を撮った");
    change("now","今から写真を取ります","今から写真を撮ります");
    change("soon","これから写真を取る","これから写真を撮る");
    change("shelf","棚の上の写真を取って",null);
    change("print","机の上の写真を取って",null);
    change("book","文庫本を呼んだ","文庫本を読んだ");
    want("split-source",""+Boost270.context("机","の上から写真を取った"),"0");
    want("long-source",""+Boost270.context("引き出しの中から","写真を取った"),"0");
    want("split-time",""+Boost270.context("今","から写真を撮る"),"1");
    change("country","日本を呼んだ",null);
    change("childbook","絵本を呼んだ","絵本を読んだ");
    change("headache","頭痛に聞く","頭痛に効く");
    change("headache-negative","頭痛が聞く",null);
    change("ambiguous","名前を読んだ",null);
    want("split-name",""+Boost270.context("山本を","呼んだ"),"1");
    want("split-name2",""+Boost270.context("山","本を呼んだ"),"1");
    want("split-positive",""+Boost270.context("映","画を観た"),"1");
    String raw="eigawomita";
    List<m40.b> shown=Trial.items(raw,"映画を見た","映画をみた");
    Flow263 f=Trial.frame(raw,shown);Trial.fill(f);
    Thread.currentThread().interrupt();
    try{want("cancel-rewrite",Boost270.alternative(f,shown,"映画を見た",2),null);}
    finally{Thread.interrupted();}
    shown.get(1).subrequest().k="eigawomitai";
    want("stale-rewrite",Boost270.alternative(f,shown,"映画を見た",2),null);
    shown.set(1,new Trial.Candidate(raw,"映画を見た"){
       public l40.c subrequest(){throw new IllegalStateException("disposed editor");}});
    want("dead-offer",Boost270.alternative(f,shown,"映画を見た",2),null);
    want("dead-rank",""+Boost270.choose(f,shown,shown,"映画を見た",""),"0");
    List<m40.b> menu=Trial.items(raw,"映画を見た","映画を観た");
    m40.b scored=menu.get(2);
    want("current-winner",""+Boost270.unchanged(menu,2,scored,"映画を観た",raw),"true");
    want("changed-winner",""+Boost270.unchanged(menu,2,scored,"予約した",raw),"false");
    menu.set(2,new Trial.Candidate(raw,"映画を観た"));
    want("recycled-winner",""+Boost270.unchanged(menu,2,scored,"映画を観た",raw),"false");
    menu.set(2,null);
    want("removed-winner",""+Boost270.unchanged(menu,2,scored,"映画を観た",raw),"false");
    menu.remove(2);
    want("shortened-menu",""+Boost270.unchanged(menu,2,scored,"映画を観た",raw),"false");
    String[] one={"映画を見た","駅に付いた","電気を着けた","写真を取り消した","映画が見つかった"};
    for(String x:one){
        String r=Shared263.read(x);if(r==null||!Boost268.valid(r))continue;
        List<m40.b> l=Trial.run(r,new String[]{x});
        if(x.equals("映画が見つかった"))for(m40.b obj:l)if(obj.getUserFacingText().matches(".*見(使|つ買|付買).*")){
          want("bad-compound",obj.getUserFacingText(),null);break;
        }
        System.out.print("PANEL "+r);for(m40.b b:l)System.out.print(" "+b.getUserFacingText());System.out.println();
    }
    System.out.println("AUDIT defects "+bad);
    if(a.length>0&&bad!=0)throw new AssertionError("regressions "+bad);
 }
}
