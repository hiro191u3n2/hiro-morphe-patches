package app.hiro.swiftkeyqueue.patches;
import java.io.*;import org.w3c.dom.*;import javax.xml.parsers.*;
public class ManifestTest {
 static int n;
 static final String NS="http://schemas.android.com/apk/res/android",PKG="com.touchtype.swiftkey.beta";
 static void one(String pkg,String attr,String sdk,boolean pass,String expected)throws Exception{
  String x="<manifest xmlns:android='"+NS+"' package='"+pkg+"' "+attr+">"+sdk+"<application/></manifest>";
  DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
  Document doc=f.newDocumentBuilder().parse(new ByteArrayInputStream(x.getBytes("UTF-8")));
  boolean accepted=false;
  try{LockFreeQueuePatch.apply(doc,PKG);accepted=true;}catch(Exception ex){System.out.println("blocked "+ex.getMessage());}
  if(accepted!=pass)throw new AssertionError("unexpected "+x);
  Element e=(Element)doc.getElementsByTagName("uses-sdk").item(0);
  if(e!=null&&!e.getAttributeNS(NS,"targetSdkVersion").equals(expected))throw new AssertionError("mutation "+x);
  n++;
 }
 static String sdk(String v){return "<uses-sdk android:targetSdkVersion='"+v+"'/>";}
 public static void main(String[] a)throws Exception{
  one(PKG,"",sdk("36"),true,"37");
  one(PKG,"",sdk("37"),true,"37");
  one(PKG,"",sdk("38"),true,"38");
  one(PKG,"",sdk("35"),false,"35");
  one("org.example.unrelated","",sdk("36"),false,"36");
  one(PKG,"split='config.xxhdpi'",sdk("36"),false,"36");
  one(PKG,"","",false,"");
  one(PKG,"",sdk("36")+sdk("36"),false,"36");
  one(PKG,"",sdk("abc"),false,"abc");
  one(PKG,"","<uses-sdk android:targetSdkVersion='36' android:maxSdkVersion='36'/>",false,"36");
  System.out.println("PASS manifest fixtures="+n);
 }
}