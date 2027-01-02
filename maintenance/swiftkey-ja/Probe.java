package hiro.swiftkey;
import java.util.*;
import java.nio.file.*;
public class Probe{
public static void main(String[] args)throws Exception{
  String[] samples={"ashitahaame","kagihashimeta","asagohannwotabeta","ashitanoyoyaku","ashitakara","konnichiwa"};
  for(String s:samples){
   String k=TapKana.read(s);
   System.out.println("sample "+s+" "+k);
   for(String t:new String[]{"",k,"明日"}){
    try{System.out.println("RE "+t+" "+Arrays.toString(Recover262.suggest(s,t))+" RY "+Arrays.toString(Retry260.propose(s,t)));}catch(Throwable e){e.printStackTrace();break;}
   }
  }
}
}