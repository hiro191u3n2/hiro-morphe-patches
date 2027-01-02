package hiro.swiftkey;
import java.util.*;import java.io.*;import java.lang.reflect.*;
public class Misc {
 public static void main(String[] args)throws Exception{
  for(String s:new String[]{"今日 は","明日 の 夜","ABC xyz","山田 太郎","明日\n朝","A Bテスト","Open AI"," "})System.out.println("JOIN ["+s+"]=["+Spacing257.join(s)+"]");
  for(String s:new String[]{"猫","乾杯","ねこ","かんぱい","ありがとう","おめでとう","映画","雨"}) System.out.println("EMO "+s+" "+Emoji267.entry(s,0));
  for(String s:new String[]{"neko","shimbun","konnichiha","ge-mu","kannpai","onna","konnya","shashin","kyou"}) System.out.println("KANA "+s+" "+TapKana.read(s)+" "+Emoji267.read(s));
  for(int i:new int[]{120,600,720,1080})System.out.println("WIDTH "+i+" "+Arrays.toString(EmojiFooter.widths(i,16)));
  for(Method m:LineEnterGesture.Callbacks.class.getDeclaredMethods())System.out.println("CALLBACK "+m);
 }
}