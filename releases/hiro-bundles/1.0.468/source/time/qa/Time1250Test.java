package app.hiro.newx.patches;
import java.io.*;
import java.util.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
public class Time1250Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static String snapshot(Method m){
        StringBuilder b=new StringBuilder(m.toString());if(m.getImplementation()==null)return b.toString();
        b.append(m.getImplementation().getRegisterCount());
        for(Instruction i:m.getImplementation().getInstructions()){
            b.append('|').append(i.getOpcode()).append(':').append(i.getCodeUnits());
            if(i instanceof ReferenceInstruction)b.append(':').append(((ReferenceInstruction)i).getReference());
            if(i instanceof FiveRegisterInstruction){FiveRegisterInstruction r=(FiveRegisterInstruction)i;b.append(':').append(r.getRegisterCount()).append(':').append(r.getRegisterC()).append(':').append(r.getRegisterD()).append(':').append(r.getRegisterE()).append(':').append(r.getRegisterF()).append(':').append(r.getRegisterG());}
            else if(i instanceof RegisterRangeInstruction){RegisterRangeInstruction r=(RegisterRangeInstruction)i;b.append(':').append(r.getStartRegister()).append(':').append(r.getRegisterCount());}
            else if(i instanceof ThreeRegisterInstruction){ThreeRegisterInstruction r=(ThreeRegisterInstruction)i;b.append(':').append(r.getRegisterA()).append(':').append(r.getRegisterB()).append(':').append(r.getRegisterC());}
            else if(i instanceof TwoRegisterInstruction){TwoRegisterInstruction r=(TwoRegisterInstruction)i;b.append(':').append(r.getRegisterA()).append(':').append(r.getRegisterB());}
            else if(i instanceof OneRegisterInstruction)b.append(':').append(((OneRegisterInstruction)i).getRegisterA());
            if(i instanceof WideLiteralInstruction)b.append(':').append(((WideLiteralInstruction)i).getWideLiteral());
            if(i instanceof OffsetInstruction)b.append(':').append(((OffsetInstruction)i).getCodeOffset());
        }return b.toString();
    }

    static class Edit implements NewXAbsoluteTimePatch.Editor {
        final Map<String,ClassDef> classes;
        Edit(Map<String,ClassDef> classes){this.classes=classes;}
        public ClassDef get(String type){return classes.get(type);}
        public MutableClass mutable(String type){ClassDef c=classes.get(type);if(!(c instanceof MutableClass)){c=new MutableClass(c);classes.put(type,c);}return (MutableClass)c;}
        public void add(ClassDef c){check(!classes.containsKey(c.getType()),"collision");classes.put(c.getType(),c);}
    }
    static void verifyOutput(Map<String,ClassDef> expected, String apk) throws Exception {
        Set<String> types=new HashSet<>(Time1250.TARGETS);

        for(String type:expected.keySet())if(type.contains("Hiro"))types.add(type);
        types.add(NewXAbsoluteTimePatch.RUNTIME);
        Map<String,ClassDef> actual=new HashMap<>();
        var container=DexFileFactory.loadDexContainer(new File(apk),Opcodes.forApi(29));
        for(String entry:container.getDexEntryNames())for(ClassDef c:container.getEntry(entry).getDexFile().getClasses())
            if(types.contains(c.getType()))actual.put(c.getType(),c);
        int verified=0;
        for(String type:types) {
            ClassDef exp=expected.get(type);
            if(exp==null)continue;
            ClassDef out=Objects.requireNonNull(actual.get(type),"output missing "+type);
            for(Method method:exp.getMethods()) {
                String name=method.getName();
                boolean selected=type.contains("Hiro") || name.startsWith("hiro") ||
                    (type.equals(Time1250.POST)&&name.equals("invoke")) ||
                    (type.equals(Time1250.DETAIL)&&(name.equals("b")||name.equals("g"))) ||
                    (type.equals(Time1250.ACCESS)&&name.equals("c")) ||
                    (type.equals(Time1250.HEADER)&&name.equals("k")) ||
                    (type.equals(Time1250.BYLINE)&&name.equals("b")) ||
                    (type.equals(Time1250.AUTHOR)&&Arrays.asList("e","d","j").contains(name)) ||
                    type.equals(Time1250.UTIL) || type.equals("Lkotlin/time/Instant;");
                if(!selected)continue;
                Method found=null;
                for(Method candidate:out.getMethods())if(candidate.toString().equals(method.toString()))found=candidate;
                check(found!=null,"missing output method "+method);
                check(snapshot(method).equals(snapshot(found)),"output method differs "+method);
                verified++;
            }
        }
        ClassDef runtime=Objects.requireNonNull(actual.get(NewXAbsoluteTimePatch.RUNTIME),"runtime missing");
        int links=0;
        for(Method m:runtime.getMethods())if(m.getImplementation()!=null)
            for(Instruction instruction:m.getImplementation().getInstructions())if(instruction instanceof ReferenceInstruction) {
                Reference ref=((ReferenceInstruction)instruction).getReference();
                if(!(ref instanceof MethodReference))continue;
                MethodReference r=(MethodReference)ref;
                if(r.getDefiningClass().equals(Time1250.UTIL)||r.getDefiningClass().equals("Lkotlin/time/Instant;")) {
                    ClassDef owner=actual.get(r.getDefiningClass());
                    boolean found=false;
                    for(Method method:owner.getMethods())if(method.toString().equals(r.toString()))found=true;
                    check(found,"runtime unresolved "+r);
                    links++;
                }
            }
        check(links==4,"runtime app links "+links);
        System.out.println("PASS: output APK time methods "+verified+", four runtime app links, original shared utilities/byline and Instant preserved");
    }

    public static void main(String[] args)throws Exception {
        var container=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(29));
        Map<String,ClassDef> classes=new LinkedHashMap<>();
        Set<String> needed=new HashSet<>(Time1250.TARGETS);
        needed.addAll(Arrays.asList("Lcom/x/urt/items/post/h;", "Lcom/x/ui/common/post/quote/a;"));
        for(String entry:container.getDexEntryNames())for(ClassDef c:container.getEntry(entry).getDexFile().getClasses())
            if(needed.contains(c.getType())||c.getType().startsWith("Lcom/x/dm/"))classes.put(c.getType(),ImmutableClassDef.of(c));
        Map<String,String> before=new HashMap<>();
        for(ClassDef c:classes.values())for(Method m:c.getMethods())before.put(m.toString(),snapshot(m));
        Edit e=new Edit(classes);
        Time1250.apply(e);

        int changed=0, unchanged=0;
        for(ClassDef c:classes.values())for(Method m:c.getMethods())if(before.containsKey(m.toString())) {
            boolean allowed=(c.getType().equals(Time1250.POST)&&m.getName().equals("invoke")) ||
                (c.getType().equals(Time1250.DETAIL)&&(m.getName().equals("b")||m.getName().equals("g"))) ||
                (c.getType().equals(Time1250.ACCESS)&&m.getName().equals("c")) ||
                (c.getType().equals(Time1250.HEADER)&&m.getName().equals("k"));
            if(allowed){check(!before.get(m.toString()).equals(snapshot(m)),"expected change "+m);changed++;}
            else {check(before.get(m.toString()).equals(snapshot(m)),"unrelated change "+m);unchanged++;}
        }
        check(changed==5,"changed methods "+changed);
        int[] hooks={0,0,0};
        int postHeaders=0,quoteHeaders=0;
        for(ClassDef c:classes.values())for(Method m:c.getMethods())if(m.getImplementation()!=null)
            for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction) {
                Reference ref=((ReferenceInstruction)i).getReference();
                if(!(ref instanceof MethodReference))continue;
                MethodReference r=(MethodReference)ref;
                if(r.getDefiningClass().equals(NewXAbsoluteTimePatch.RUNTIME)) {
                    if(r.getName().equals("post"))hooks[0]++;
                    if(r.getName().equals("detail"))hooks[1]++;
                    if(r.getName().equals("accessible"))hooks[2]++;
                }
                if(r.getDefiningClass().equals(Time1250.HEADER)&&r.getName().equals("k")) {
                    if(c.getType().equals("Lcom/x/urt/items/post/h;"))postHeaders++;
                    if(c.getType().equals("Lcom/x/ui/common/post/quote/a;"))quoteHeaders++;
                }
            }
        check(Arrays.equals(hooks,new int[]{2,2,1}),"format hooks "+Arrays.toString(hooks));
        check(postHeaders==1 && quoteHeaders==2,"post/quote headers "+postHeaders+"/"+quoteHeaders);
        int restarts=0;
        for(ClassDef c:classes.values()) if(c.getType().endsWith("HiroPostTime1250;")){
            int matched=0;
            for(Method method:c.getMethods()) if(method.getName().equals("invoke"))
                for(Instruction i:method.getImplementation().getInstructions()) if(i instanceof ReferenceInstruction) {
                    Reference r=((ReferenceInstruction)i).getReference();
                    if(!(r instanceof MethodReference)) continue;
                    MethodReference ref=(MethodReference)r;
                    if(!ref.getName().startsWith("hiro")) continue;
                    ClassDef owner=Objects.requireNonNull(classes.get(ref.getDefiningClass()));
                    Method target=NewXAbsoluteTimePatch.find(owner,ref.getName());
                    check(target.toString().equals(ref.toString()),"bad restart target "+ref);
                    matched++;
                }
            check(matched==1,"bad restart "+c.getType());
            restarts++;
        }
        check(restarts==4,"restart copies "+restarts);
        boolean rejected=false;
        try{Time1250.apply(e);}catch(IllegalStateException expected){rejected=true;}
        check(rejected,"repeat patch accepted");
        DexPool.writeTo(args[1],new ImmutableDexFile(Opcodes.forApi(29),classes.values()));
        check(DexFileFactory.loadDexFile(new File(args[1]),Opcodes.forApi(29)).getClasses().size()==classes.size(),"dex roundtrip");
        if(args.length > 2) verifyOutput(classes, args[2]);
        System.out.println("PASS: five post-only entry methods, five formatter hooks, timeline/quote header routes, four Compose restart copies, "+unchanged+" original methods unchanged including DM and shared byline/time utilities, repeat rejection, DEX roundtrip");
    }
}
