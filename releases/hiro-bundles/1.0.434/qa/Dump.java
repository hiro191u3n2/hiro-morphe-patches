import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.*;
class Dump {
 public static void main(String[] a) throws Exception {
 var zip=DexFileFactory.loadDexContainer(new File(a[0]),Opcodes.forApi(36));
 for(var n:zip.getDexEntryNames())for(var c:zip.getEntry(n).getDexFile().getClasses())if(c.getType().matches(a[1]))for(var m:c.getMethods())if(m.getName().matches(a[2])&&m.getImplementation()!=null){
 System.out.println(m+" registers="+m.getImplementation().getRegisterCount());
 for(var i:m.getImplementation().getInstructions())System.out.println(i.getOpcode()+" "+(i instanceof TwoRegisterInstruction r?r.getRegisterA()+","+r.getRegisterB():i instanceof OneRegisterInstruction r?r.getRegisterA():"")+" "+(i instanceof ReferenceInstruction r?r.getReference():""));
 }}
}
