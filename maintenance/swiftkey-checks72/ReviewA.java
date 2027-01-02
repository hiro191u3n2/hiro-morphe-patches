package hiro.swiftkey;
import java.util.*;import java.io.*;
public final class ReviewA {
 static int total,failed;
 static void ok(boolean b,String tag){total++;if(!b){failed++;System.out.println("FAILED A "+tag);}}

 public static void main(String[] argv)throws Exception{
  Trial.lex=new RankLex(new File("vocab"));
String[][] aCtx={{"朝の演奏を","聞いてきましたね！","-1"},{"朝の演奏を","聴いてきましたね！","1"},{"集合したら担当","者を読んでください","-1"},{"説明を。","聴きました","0"},{"演奏を\n","聞きました","0"},{"架空の話を","聴きませんか？","-1"},{"友人を","読む","0"},{"美術館で絵を","書き直します","0"},{"ロッカーの中にあった大事な写真を","取ったよ","0"},{"これから写真を","取ろう","-1"},{"新宿駅に","付いたら","-1"},{"新宿駅に","付いている時計","0"},{"今日は演奏を聞いた。説明を","聞きました","1"}};
for(String[] q:aCtx) ok(Boost270.context(q[0],q[1])==Integer.parseInt(q[2]),"A ctx "+q[0]+"|"+q[1]);
String[][] aFix={{"出張先でギターを引いていましたね。","出張先でギターを弾いていましたね。"},{"係員を読んだら","係員を呼んだら"},{"新聞を呼んでいたよね","新聞を読んでいたよね"},{"会場に付きたいな","会場に着きたいな"}};
for(String[] q:aFix){ok(q[1].equals(Boost270.counterpart(q[0],true)),"A fix "+q[0]);ok(Boost270.counterpart(q[1],true)==null,"A already correct "+q[1]);ok(q[0].equals(Boost270.counterpart(q[1],false)),"A paired "+q[1]);}
for(String aNo:new String[]{"会場に付き添った","資料を見直す","その記事を呼ぶ","友人を読みます","封筒から二枚の写真を取った","動画を見積もる","雑誌を呼んだ人","この先生を読んだ。新聞を読んでいた"})ok(Boost270.counterpart(aNo,true)==null,"A preserve "+aNo);
String aRaw="shashinwototta";
String[] aWords={"写真を取った","写真を撮った","しゃしんをとった","シャシンヲトッタ"};
java.util.function.Function<List<m40.b>,List<String>> aSnap=ls->{List<String> v=new ArrayList<>();for(m40.b b:ls)v.add(b.getUserFacingText());return v;};
List<String> aFirst=aSnap.apply(Trial.run(aRaw,aWords.clone()));
System.out.println("A baseline "+aFirst);
ok(aFirst.get(0).equals(aRaw)&&aFirst.containsAll(Arrays.asList(aWords)),"A raw+originals");
for(String aKey:new String[]{"shashinwotott","shashinwo","","kyou","densha","shashinwototta"}){
 String[] aMenu=aKey.equals(aRaw)?aWords.clone():aKey.startsWith("sha")?new String[]{"写真を","しゃしんを","写真"}:aKey.equals("kyou")?new String[]{"今日","京","きょう"}:aKey.isEmpty()?new String[]{"次の候補","次","候補"}:new String[]{"電車","でんしゃ","デンシャ"};
 List<String> aNow=aSnap.apply(Trial.run(aKey,aMenu));System.out.println("A switch "+aKey+" -> "+aNow);
 ok(aNow.get(0).equals(aKey),"A slot0 "+aKey);
 if(!aKey.startsWith("sha"))ok(!aNow.contains("写真を撮った")&&!aNow.contains("写真を取った"),"A isolated "+aKey);
}
boolean aInterrupted=false;try{Thread.currentThread().interrupt();System.out.println("A interrupted "+aSnap.apply(Trial.run(aRaw,aWords.clone())));}finally{aInterrupted=Thread.interrupted();}
ok(aInterrupted,"A interruption flag");
for(int aI=0;aI<8;aI++)ok(aFirst.equals(aSnap.apply(Trial.run(aRaw,aWords.clone()))),"A full order after restart "+aI);
String[] aAlready=aFirst.subList(1,aFirst.size()).toArray(new String[0]);List<String> aRe=aSnap.apply(Trial.run(aRaw,aAlready));System.out.println("A replay "+aRe);
for(String aW:aWords)ok(Collections.frequency(aRe,aW)==1,"A once "+aW);
for(String aKey:new String[]{"えがお","うれしい","ありがとう","さくら","おにぎり","densha","でんしゃ","架空の鍵"})System.out.println("A emoji "+aKey+" -> "+Emoji267.entry(aKey,0));
for(String aText:new String[]{"朝 駅へ","駅へ ","駅へ　","駅へ\n次へ","駅へ。\n次へ","朝 👋","👋 おはよう","おはよう👋\nまたね","🎉 ありがとう！","Java 17","A B","\n"," "}){
 String aOut=Spacing257.join(aText);System.out.println("A join ["+aText.replace("\n","\\n")+"] -> ["+String.valueOf(aOut).replace("\n","\\n")+"]");
 if(aText.contains("\n")||aText.equals("A B")||aText.equals("Java 17"))ok(aText.equals(aOut),"A preserve LF or Latin "+aText);
}
String[] aControl={"駅を","薬を","橋を"};int aFalseHits=0;for(String aProbe:aControl)if(Boost270.context(aProbe,"着いた")>0)aFalseHits++;ok(aFalseHits==0,"A deliberate wrong particle rejects");
  System.out.println("ROUND A checks="+total+" failed="+failed);if(failed>0)throw new AssertionError("A");
 }
}
