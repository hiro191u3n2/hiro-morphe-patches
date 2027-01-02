import java.io.File;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;

/** Extend alternative with the same context already used by choose. */
public final class Join {
  static final String NS="Lhiro/swiftkey/", HOOK=NS+"Boost270;";
  static final Set<String> hits=new TreeSet<>(), impl=new TreeSet<>();
  static final Map<String,String> routes=new HashMap<>();
  static String sig(MethodReference m) {
    return m.getName()+"("+String.join("",m.getParameterTypes())+")"+m.getReturnType();
  }
  static Method redirect(Method m) {
    MethodImplementation body=m.getImplementation();
    if(!m.getName().equals("finish")||body==null)return m;
    ArrayList<Instruction> out=new ArrayList<>();
    for(Instruction ins:body.getInstructions()){
      if(ins instanceof Instruction35c && ins.getOpcode()==Opcode.INVOKE_STATIC){
        Instruction35c op=(Instruction35c)ins;
        MethodReference call=(MethodReference)op.getReference();
        String owner=routes.get(call.getName());
        if(owner!=null&&call.getDefiningClass().equals(NS+owner+";")){
          if(!impl.contains(sig(call))||!hits.add(call.getName()))throw new AssertionError(call.toString());
          boolean contextual=call.getName().equals("choose");
          if(contextual && (op.getRegisterCount()!=5||op.getRegisterG()!=10||op.getRegisterF()!=14))
            throw new AssertionError("unexpected ranking ABI");
          if(!contextual){
            if(op.getRegisterCount()!=4||op.getRegisterC()!=0||op.getRegisterD()!=13||
               op.getRegisterE()!=14||op.getRegisterF()!=8)throw new AssertionError("unexpected generation ABI");
            // v10 already holds the preceding text for choose. No new registers.
            List<CharSequence> params=new ArrayList<>(call.getParameterTypes());
            params.add("Ljava/lang/String;");
            MethodReference extended=new ImmutableMethodReference(HOOK,call.getName(),params,call.getReturnType());
            if(!impl.contains(sig(extended)))throw new AssertionError(sig(extended));
            ins=new ImmutableInstruction35c(Opcode.INVOKE_STATIC,5,0,13,14,8,10,extended);
          }
        }
      }
      out.add(ins);
    }
    ImmutableMethodImplementation code=new ImmutableMethodImplementation(body.getRegisterCount(),out,body.getTryBlocks(),body.getDebugItems());
    return new ImmutableMethod(m.getDefiningClass(),m.getName(),m.getParameters(),m.getReturnType(),m.getAccessFlags(),m.getAnnotations(),m.getHiddenApiRestrictions(),code);
  }
  public static void main(String[] args)throws Exception{
    routes.put("alternative","Boost270");routes.put("choose","Boost270");
    Opcodes op=Opcodes.forApi(26);
    Map<String,ClassDef> classes=new TreeMap<>();
    for(ClassDef c:DexFileFactory.loadDexFile(new File("dex/classes.dex"),op).getClasses()){
      if(!(c.getType().equals(HOOK)||c.getType().startsWith(NS+"Boost270$")))throw new AssertionError(c.getType());
      if(c.getType().equals(HOOK))for(Method m:c.getMethods())if((m.getAccessFlags()&8)!=0)impl.add(sig(m));
      classes.put(c.getType(),c);
    }
    for(ClassDef c:DexFileFactory.loadDexFile(new File("baseline.dex"),op).getClasses()){
      String name=c.getType();
      if(name.equals(NS+"Panel263;")){
        List<Method> methods=new ArrayList<>();
        for(Method m:c.getMethods())methods.add(redirect(m));
        c=new ImmutableClassDef(name,c.getAccessFlags(),c.getSuperclass(),c.getInterfaces(),c.getSourceFile(),c.getAnnotations(),c.getFields(),methods);
      }
      if(name.equals(HOOK)||name.startsWith(NS+"Boost270$")){
        if(!classes.containsKey(name))throw new AssertionError("missing overlay "+name);
        continue;
      }
      if(classes.put(name,c)!=null)throw new AssertionError(name);
    }
    if(!hits.equals(routes.keySet()))throw new AssertionError(hits);
    DexPool pool=new DexPool(op);
    for(ClassDef c:classes.values())pool.internClass(c);
    FileDataStore out=new FileDataStore(new File("result.dex"));
    try{pool.writeTo(out);}finally{out.close();}
    System.out.println("DEX classes="+classes.size()+" routes="+hits);
  }
}
