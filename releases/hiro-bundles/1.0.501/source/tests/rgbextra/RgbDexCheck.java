import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import java.util.*;
import java.io.File;

/** Verify targets in the rewritten DEX, including original restore and explicit-user setter. */
public final class RgbDexCheck {
    static final String L="Lcom/mxtech/preference/AppCompatListPreference;";
    static final String R="Lapp/hiro/mxplay/QualityRgb;";
    static final String S="Ljava/lang/String;";
    static final Map<String,ClassDef> classes=new HashMap<>();
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static List<Instruction> method(String type,String name) {
        for (Method m:classes.get(type).getMethods()) if (name.equals(m.getName())) {
            List<Instruction> ins=new ArrayList<>();
            for (Instruction i:m.getImplementation().getInstructions()) ins.add(i);
            return ins;
        }
        throw new AssertionError(type+" "+name);
    }
    static String ref(Instruction i) {
        return i instanceof ReferenceInstruction ? ((ReferenceInstruction)i).getReference().toString() : "";
    }
    static int target(List<Instruction> instructions,int idx) {
        int offset=((OffsetInstruction)instructions.get(idx)).getCodeOffset();
        while (offset>0) offset-=instructions.get(idx++).getCodeUnits();
        check(offset==0); return idx;
    }
    public static void main(String[] args) throws Exception {
        var all=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(36));
        for (String name:all.getDexEntryNames()) {
            for (ClassDef c:all.getEntry(name).getDexFile().getClasses())
                if (Set.of(L,R,"LV90;").contains(c.getType())) check(classes.put(c.getType(),c)==null);
        }
        check(classes.size()==3);
        List<Instruction> i=method(L,"onSetInitialValue");
        check(target(i,0)==5 && target(i,4)==14 && target(i,9)==14);
        check(ref(i.get(2)).contains("->getPersistedString("));
        check(ref(i.get(7)).equals(R+"->initial(Landroid/preference/Preference;"+S+")"+S));
        check(ref(i.get(10)).equals(L+"->E:"+S));
        check(((NarrowLiteralInstruction)i.get(11)).getNarrowLiteral()==0);
        check(ref(i.get(12)).equals(L+"->H:Z"));
        check(i.get(13).getOpcode()==Opcode.RETURN_VOID);
        check(ref(i.get(14)).equals(L+"->o("+S+")V"));
        check(method(L,"j").stream().anyMatch(j->ref(j).equals(L+"->o("+S+")V")));
        check(method(L,"o").stream().anyMatch(j->ref(j).contains("->persistString(")));
        List<Instruction> v=method("LV90;","g");
        check(ref(v.get(2)).equals("color_format") && ref(v.get(3)).equals("rgb565"));
        check(ref(v.get(4)).equals(R+"->read(Landroid/content/SharedPreferences;"+S+S+")"+S));
        check(((Instruction35c)v.get(4)).getRegisterCount()==3);
        check(((Instruction35c)v.get(6)).getRegisterC()==2);
        check(v.stream().anyMatch(j->ref(j).equals("rgbx8888")));
        for(String name:List.of("read","initial")) {
            check(method(R,name).stream().noneMatch(j->ref(j).contains("->edit(")));
        }
        System.out.println("PASS RGB fallback, settings branches, explicit-choice persistence and read-only helper");
    }
}
