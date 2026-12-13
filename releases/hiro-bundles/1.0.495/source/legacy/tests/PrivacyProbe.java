import app.hiro.tiktok4813.patches.*;
import java.util.*;
import java.util.zip.*;
public class PrivacyProbe{
 public static void main(String[] args)throws Exception{
    int n=0,bytes=0,hosts=0,files=0,dex=0,flags=0;

    try(ZipFile z=new ZipFile(args[0])){
      for(ZipEntry e:Collections.list(z.entries())){
        if(!e.getName().startsWith("lib/")||!e.getName().endsWith(".so")) continue;
        n++; if(e.getSize()>134217728L||e.getSize()==0) throw new IllegalStateException(e.toString());
        byte[] b=z.getInputStream(e).readAllBytes();
        bytes+=b.length;
        PrivacyContainers.Result r=PrivacyContainers.rewrite(b);
        hosts+=r.hosts; dex+=r.dexEntries;flags+=r.dexConstants+r.dexFields;
        if(r.changes()>0){
          files++;
          if(r.format.equals("ELF") && b.length!=r.bytes.length)throw new IllegalStateException("ELF size");
          if(PrivacyContainers.rewrite(r.bytes).changes()>0)throw new IllegalStateException("residual");
          System.out.println("CHANGED "+e+" "+r.format+" "+r.hosts+" "+r.dexConstants+" "+r.dexFields);
        }
      }
    }
    if(n!=588 || bytes!=609962966 || hosts!=22 || files!=14 || dex!=48 || flags!=22)throw new AssertionError("unexpected native result");
    System.out.println("TOTAL "+n+" bytes="+bytes+" hosts="+hosts+" files="+files+" dex="+dex+" embeddedConstantsAndFields="+flags);
 }
}
