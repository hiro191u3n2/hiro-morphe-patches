import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.io.File;
import java.util.*;

/** Migrate only the resource lookup and list insertion in each original register method. */
public final class RewriteSections {
    static final String K = "Lapp/zipper/knot/", ITEMS = "Ljava/util/List;", ITEM = K+"KnotConfig$Item;";
    static final String ADD = ITEMS+"->add(Ljava/lang/Object;)Z";
    static final Opcodes API = Opcodes.forDexVersion(38);

    static void check(boolean ok, String context) {
        if (!ok) throw new IllegalStateException(context);
    }

    static Method copy(Method m, String owner, MethodImplementation code) {
        return new ImmutableMethod(owner, m.getName(), m.getParameters(), m.getReturnType(), m.getAccessFlags(),
                m.getAnnotations(), m.getHiddenApiRestrictions(), code);
    }

    static Method register(Method m, String owner, boolean tabs, int expected) {
        String original = K+"R$string;->"+(tabs ? "sec_tabs" : "sec_header_btn")+":I";
        var section = new ImmutableMethodReference(owner, tabs ? "hiroTabSection" : "hiroHeaderSection", List.of(ITEMS), "I");
        var insert = new ImmutableMethodReference(owner, "hiroInsert", List.of(ITEMS, ITEM), "V");
        var code = new MutableMethodImplementation(m.getImplementation());
        int list = code.getRegisterCount()-1;
        int lookups = 0, adds = 0;
        check(list <= 15 && m.getParameterTypes().equals(List.of(ITEMS)) && AccessFlags.STATIC.isSet(m.getAccessFlags()), m.toString());
        for (int at=code.getInstructions().size()-1; at>=0; at--) {
            var ins = code.getInstructions().get(at);
            if (!(ins instanceof ReferenceInstruction ref)) continue;
            String name=ref.getReference().toString();
            if (name.equals(original)) {
                check(ins.getOpcode() == Opcode.SGET, original);
                int dst=((OneRegisterInstruction)ins).getRegisterA();
                code.replaceInstruction(at, new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,list,0,0,0,0,section));
                code.addInstruction(at+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,dst));
                lookups++;
            } else if (name.equals(ADD)) {
                var call=(FiveRegisterInstruction)ins;
                check(ins.getOpcode()==Opcode.INVOKE_INTERFACE && call.getRegisterCount()==2 && call.getRegisterC()==list
                        && code.getInstructions().get(at+1).getOpcode()!=Opcode.MOVE_RESULT, ADD);
                code.replaceInstruction(at,new BuilderInstruction35c(Opcode.INVOKE_STATIC,2,list,call.getRegisterD(),0,0,0,insert));
                adds++;
            }
        }
        check(lookups==expected && adds==expected, m.toString());
        return copy(m,owner,code);
    }

    static void rewrite(File input, File output, ClassDef helper, String extension, String type, boolean tabs) throws Exception {
        String owner=K+type+";";
        String name="knot_"+extension+".mpe";
        var dex = DexFileFactory.loadDexFile(new File(input,name), API);
        var classes = new ArrayList<ClassDef>();
        int total=0;
        for (ClassDef c : dex.getClasses()) {
            if (!c.getType().equals(owner)) {classes.add(c); continue;}
            var methods=new ArrayList<Method>();
            for (Method m : c.getMethods()) {
                if (m.getName().equals("register")) {
                    methods.add(register(m,owner,tabs,tabs ? 2 : 1));
                    total++;
                } else methods.add(m);
            }
            for (Method m : helper.getMethods()) {
                if (m.getName().equals("hiroInsert") || m.getName().equals(tabs ? "hiroTabSection" : "hiroHeaderSection")) {
                    methods.add(copy(m,owner,m.getImplementation()));
                    total++;
                }
            }
            classes.add(new ImmutableClassDef(owner,c.getAccessFlags(),c.getSuperclass(),c.getInterfaces(),
                    c.getSourceFile(),c.getAnnotations(),c.getFields(),methods));
        }
        check(total==3,owner);
        File file=new File(output,name);
        DexFileFactory.writeDexFile(file.getPath(),new ImmutableDexFile(API,classes));
        var checked=DexFileFactory.loadDexFile(file,API);
        check(checked.getClasses().size()==dex.getClasses().size(),name);
        for(var t:checked.getTypeReferences()) check(!t.getType().contains("DisplaySections;"),t.toString());
        for(var f:checked.getFieldSection()) check(!f.getName().equals("sec_header_btn") && !f.getName().equals("sec_tabs"),f.toString());
        System.out.println(name+" "+classes.size()+" classes, verified");
    }

    public static void main(String[] args) throws Exception {
        File input=new File(args[0]), output=new File(args[1]);
        output.mkdirs();
        var helpers=DexFileFactory.loadDexFile(args[2],API).getClasses();
        check(helpers.size()==1,"helper count");
        ClassDef helper=helpers.iterator().next();
        rewrite(input,output,helper,"talk_search","TalkSearchOption",false);
        rewrite(input,output,helper,"header_visibility","HeaderVisibilityOptions",false);
        rewrite(input,output,helper,"chat_navigation","ChatNavigationOptions",true);
    }
}
