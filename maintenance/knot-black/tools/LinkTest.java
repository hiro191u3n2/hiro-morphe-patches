import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
class LinkTest {
    static Map<String,ClassDef> load(String file)throws Exception{
      TreeMap<String,ClassDef> result=new TreeMap<>();
      try(ZipFile zip=new ZipFile(file)){
        for(ZipEntry e:Collections.list(zip.entries())){
          if(!e.getName().matches("classes[0-9]*[.]dex"))continue;
          DexBackedDexFile dex=DexBackedDexFile.fromInputStream(null,new BufferedInputStream(zip.getInputStream(e)));
          for(ClassDef c:dex.getClasses())if(result.put(c.getType(),c)!=null)throw new AssertionError("Duplicate "+c.getType());
        }
      }
      return result;
    }
    static boolean resolve(Map<String,ClassDef> types,String cls,String name,int depth,boolean field){
      if(cls==null||depth>10) return false;
      if(!types.containsKey(cls)){
        if(!cls.startsWith("Landroid/")&&!cls.startsWith("Ljava/"))return false;
        try{
          var host=Class.forName(cls.substring(1,cls.length()-1).replace('/','.'),false,LinkTest.class.getClassLoader());
          for(var p=host;p!=null;p=p.getSuperclass()){
            if(field){for(var f:p.getDeclaredFields())if((f.getName()+":"+f.getType().descriptorString()).equals(name))return true;}
            else{for(var m:p.getDeclaredMethods())if((m.getName()+java.lang.invoke.MethodType.methodType(m.getReturnType(),m.getParameterTypes()).descriptorString()).equals(name))return true;}
          }
        }catch(Throwable e){}
        return false;
      }
      ClassDef c=types.get(cls);
      for(Object m:field?c.getFields():c.getMethods())if(m.toString().equals(cls+"->"+name))return true;
      if(resolve(types,c.getSuperclass(),name,depth+1,field))return true;
      for(String t:c.getInterfaces())if(resolve(types,t,name,depth+1,field))return true;
      return false;
    }
    public static void main(String[] args)throws Exception{
      for(int i=0;i<args.length;i+=2){
        Map<String,ClassDef> base=load(args[i]),all=load(args[i+1]); int count=0;
        if(!args[i].endsWith(".mpp")&&!all.keySet().containsAll(base.keySet()))throw new AssertionError("lost classes");
        Set<String> errors=new TreeSet<>();
        boolean mpp=args[i].endsWith(".mpp");
        String prefix=mpp?"Lapp/hiro/knot/":"Lapp/zipper/knot/";
        for(ClassDef c:all.values()){
          if(!mpp&&!c.getType().startsWith(prefix))continue;
          for(Method m:c.getMethods()){
            if(m.getImplementation()==null)continue;
            for(Instruction ins:m.getImplementation().getInstructions()){
              if(!(ins instanceof ReferenceInstruction ri))continue;
              var ref=ri.getReference(); String r=ref.toString();
              if(!r.startsWith(prefix) || (!(ref instanceof MethodReference)&&!(ref instanceof FieldReference)))continue;
              String[] split=r.split("->",2);
              if(!resolve(all,split[0],split[1],0,ref instanceof FieldReference))errors.add(r+" via "+m.getDefiningClass());
              count++;
            }
          }
        }
        System.out.println(args[i+1]+" classes="+all.size()+" references="+count+" unresolved="+errors.size());
        errors.stream().forEach(System.out::println);
      }
    }
}
