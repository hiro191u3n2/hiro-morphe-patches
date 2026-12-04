import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Verify references from the new widget extension against the release APK, including R8 package access. */
final class VerifyExtensionLinks {
    static final Opcodes API = Opcodes.forApi(37);
    static String EXT;
    final Map<String, ClassDef> definitions = new HashMap<>(), extension = new TreeMap<>();
    final Set<String> touched = new TreeSet<>(), uniqueMembers = new TreeSet<>();
    int invokes, fields, types;

    static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
    static Set<String> seen() { return new HashSet<>(); }

    void readApk(File apk) throws Exception {
        var container = DexFileFactory.loadDexContainer(apk, API);
        for (String entry : container.getDexEntryNames())
            for (var type : container.getEntry(entry).getDexFile().getClasses())
                require(definitions.put(type.getType(), type) == null, "Duplicate APK type " + type);
    }
    void readExtension(File input) throws Exception {
        try (ZipFile bundle = new ZipFile(input)) {
            var entry = Objects.requireNonNull(bundle.getEntry(EXT), EXT);
            byte[] bytes;
            try (InputStream in = bundle.getInputStream(entry)) { bytes = in.readAllBytes(); }
            if (bytes[0] == 'P' && bytes[1] == 'K')
                try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                    for (ZipEntry e; (e=zip.getNextEntry())!=null;)
                        if (e.getName().matches("classes([0-9]+)?[.]dex")) addDex(zip.readAllBytes());
                }
            else addDex(bytes);
        }
        require(!extension.isEmpty(), "Missing extension classes");
    }
    void addDex(byte[] bytes) {
        for (var c : new DexBackedDexFile(API, java.nio.ByteBuffer.wrap(bytes)).getClasses()) {
            require(extension.put(c.getType(), c) == null, "Duplicate extension type " + c);
        }
    }
    ClassDef lookup(String name) { return extension.containsKey(name) ? extension.get(name) : definitions.get(name); }
    static String pkg(String type) { return type.substring(0, type.lastIndexOf('/')+1); }
    boolean subclass(String child, String parent) {
        var visited=seen();
        while (child!=null && visited.add(child)) {
            if (child.equals(parent)) return true;
            var c=lookup(child); child=c==null ? null : c.getSuperclass();
        }
        return false;
    }
    void visibility(String from, String to, int access, String label) {
        if(AccessFlags.PUBLIC.isSet(access)) return;
        if(AccessFlags.PRIVATE.isSet(access)) { require(from.equals(to), "Illegal private access " + label); return; }
        if(pkg(from).equals(pkg(to))) return;
        require(AccessFlags.PROTECTED.isSet(access) && subclass(from,to),"Illegal package/protected access " + label);
    }
    boolean checkType(String from, String type) {
        while(type.startsWith("[")) type=type.substring(1);
        if(type.length()==1) return false;
        var c=lookup(type);
        if(c==null){
            require(type.startsWith("Ljava/") || type.startsWith("Landroid/") || type.startsWith("Ldalvik/") ||
                    type.startsWith("Lorg/json/") || type.startsWith("Ljavax/") || type.startsWith("Lorg/xmlpull/"),
                    "Unresolved non-platform type "+type+" from "+from);
            return false;
        }
        visibility(from,type,c.getAccessFlags(),type);
        touched.add(type);
        return true;
    }
    Method resolveMethod(String owner, MethodReference request, Set<String> visited) {
        if(!visited.add(owner))return null;
        var c=lookup(owner);
        if(c==null)return null;
        for(var m : c.getMethods())
            if(m.getName().equals(request.getName()) && m.getReturnType().equals(request.getReturnType())
               && m.getParameterTypes().equals(request.getParameterTypes())) return m;
        if(request.getName().startsWith("<")) return null;
        if(c.getSuperclass()!=null) {
            var m=resolveMethod(c.getSuperclass(),request,visited); if(m!=null)return m;
        }
        for(var i:c.getInterfaces()) {var m=resolveMethod(i,request,visited); if(m!=null)return m;}
        return null;
    }
    Field resolveField(String owner, FieldReference request, Set<String> visited) {
        if(!visited.add(owner))return null;
        var c=lookup(owner); if(c==null)return null;
        for(var f:c.getFields()) if(f.getName().equals(request.getName())&&f.getType().equals(request.getType()))return f;
        for(var i:c.getInterfaces()) {var f=resolveField(i,request,visited);if(f!=null)return f;}
        return c.getSuperclass()==null?null:resolveField(c.getSuperclass(),request,visited);
    }
    static boolean wide(String t) { return t.equals("J")||t.equals("D"); }
    static boolean ref(String t) { return t.startsWith("L") || t.startsWith("["); }
    void invoke(String from, MethodReference ref, Instruction ins, int regCount, String nextOpcode) {
        String op=ins.getOpcode().toString(), owner=ref.getDefiningClass();
        int count=op.startsWith("INVOKE_STATIC")?0:1;
        for (CharSequence t:ref.getParameterTypes()){ checkType(from,t.toString()); count+=wide(t.toString())?2:1; }
        checkType(from,ref.getReturnType());
        require(ins instanceof VariableRegisterInstruction vr && vr.getRegisterCount()==count, "Invoke register count "+ins.getOpcode()+" "+ref);
        if(ins instanceof RegisterRangeInstruction ir)
            require(ir.getStartRegister()+count<=regCount,"Invoke/range over register limit "+ref);
        if(ins instanceof FiveRegisterInstruction ir){
            int[] regs={ir.getRegisterC(),ir.getRegisterD(),ir.getRegisterE(),ir.getRegisterF(),ir.getRegisterG()};
            for(int i=0;i<count;i++)require(regs[i]<regCount,"Invoke register exceeds frame "+ref);
            int i=op.startsWith("INVOKE_STATIC")?0:1;
            for(CharSequence t:ref.getParameterTypes()) {
                if(wide(t.toString())){require(regs[i+1]==regs[i]+1,"Nonconsecutive wide register "+ref);i++;}
                i++;
            }
        }
        if(nextOpcode.startsWith("MOVE_RESULT")) {
            String type=ref.getReturnType(), expected=wide(type)?"MOVE_RESULT_WIDE":ref(type)?"MOVE_RESULT_OBJECT":"MOVE_RESULT";
            require(!type.equals("V") && expected.equals(nextOpcode),"Incorrect result operation "+nextOpcode+" "+ref);
        }
        if(!checkType(from,owner))return;
        var target=resolveMethod(owner,ref,seen());
        require(target!=null, "Unresolved method "+ref+" from "+from);
        visibility(from,target.getDefiningClass(),target.getAccessFlags(),ref.toString());
        boolean isStatic=AccessFlags.STATIC.isSet(target.getAccessFlags());
        boolean isInterface=AccessFlags.INTERFACE.isSet(lookup(owner).getAccessFlags());
        if(op.startsWith("INVOKE_STATIC")) require(isStatic,"Wrong static invocation "+ref);
        else {
            require(!isStatic,"Missing static invocation "+ref);
            if(op.startsWith("INVOKE_DIRECT"))
                require(AccessFlags.PRIVATE.isSet(target.getAccessFlags())||ref.getName().equals("<init>"),"Illegal direct call "+ref);
            if(op.startsWith("INVOKE_INTERFACE"))require(isInterface,"Wrong interface invoke "+ref);
            if(op.startsWith("INVOKE_VIRTUAL"))require(!isInterface&&!AccessFlags.PRIVATE.isSet(target.getAccessFlags())&&!ref.getName().equals("<init>"),"Wrong virtual invoke "+ref);
        }
        invokes++;uniqueMembers.add(target.toString());
    }
    void field(String from, FieldReference ref, Instruction ins) {
        String op=ins.getOpcode().toString(), type=ref.getType();
        checkType(from,type);
        if(!checkType(from,ref.getDefiningClass()))return;
        var f=resolveField(ref.getDefiningClass(),ref,seen());require(f!=null,"Unresolved field "+ref);
        boolean stat=AccessFlags.STATIC.isSet(f.getAccessFlags());
        require(op.charAt(0)==(stat?'S':'I'),"Wrong field opcode "+op+" "+ref);
        String suffix=switch(type.charAt(0)){case 'Z'->"_BOOLEAN";case 'B'->"_BYTE";case 'C'->"_CHAR";case 'S'->"_SHORT";case 'L','['->"_OBJECT";case 'D','J'->"_WIDE";default->"";};
        String base=op.substring(0,4);
        require((base+suffix).equals(op),"Wrong field width "+op+" "+ref);
        visibility(from,f.getDefiningClass(),f.getAccessFlags(),ref.toString());
        fields++;uniqueMembers.add(f.toString());
    }
    void check(ClassDef type) {
        var from=type.getType();
        if(type.getSuperclass()!=null)checkType(from,type.getSuperclass());
        for(var t:type.getInterfaces())checkType(from,t);
        for(var f:type.getFields())checkType(from,f.getType());
        for(var m:type.getMethods()){
            checkType(from,m.getReturnType());
            for(var p:m.getParameterTypes())checkType(from,p.toString());
            var impl=m.getImplementation(); if(impl==null)continue;
            var instructions=new ArrayList<Instruction>();impl.getInstructions().forEach(instructions::add);
            for(int i=0;i<instructions.size();i++){
                var ins=instructions.get(i);
                if (!(ins instanceof ReferenceInstruction ir)) continue;
                var ref=ir.getReference();
                try{
                    if(ref instanceof MethodReference mr)invoke(from,mr,ins,impl.getRegisterCount(),
                        i+1<instructions.size()?instructions.get(i+1).getOpcode().toString():"");
                    else if(ref instanceof FieldReference fr)field(from,fr,ins);
                    else if(ref instanceof TypeReference t){checkType(from,t.getType());types++;}
                }catch(RuntimeException ex){throw new IllegalStateException(m+" instruction "+i+": "+ex.getMessage(),ex);}
            }
        }
    }
    static Map<String, List<String>> exactCode(ClassDef c) {
        var result=new TreeMap<String,List<String>>();
        for (var m:c.getMethods()){
            var code=new ArrayList<String>();
            result.put(m.toString(),code);
            var impl=m.getImplementation(); if(impl==null) continue;
            code.add("regs="+impl.getRegisterCount());
            for(var i:impl.getInstructions()) {
                var s=new StringBuilder(i.getOpcode().toString().replace("CONST_STRING_JUMBO","CONST_STRING"));
                if(i instanceof ReferenceInstruction a) s.append(" ref=").append(a.getReference());
                if(i instanceof DualReferenceInstruction a) s.append(" ref2=").append(a.getReference2());
                if(i instanceof OneRegisterInstruction a) s.append(" A").append(a.getRegisterA());
                if(i instanceof TwoRegisterInstruction a) s.append(" B").append(a.getRegisterB());
                if(i instanceof ThreeRegisterInstruction a) s.append(" C").append(a.getRegisterC());
                if(i instanceof FiveRegisterInstruction a) {
                    int[] regs={a.getRegisterC(),a.getRegisterD(),a.getRegisterE(),a.getRegisterF(),a.getRegisterG()};
                    for(int k=0;k<a.getRegisterCount();k++)s.append(" r").append(regs[k]);
                }
                if(i instanceof RegisterRangeInstruction a) s.append(" range=").append(a.getStartRegister()).append("+").append(a.getRegisterCount());
                if(i instanceof WideLiteralInstruction a) s.append(" lit=").append(a.getWideLiteral());
                if(i instanceof OffsetInstruction a) s.append(" rel=").append(a.getCodeOffset());
                if(i instanceof SwitchPayload a) for(var e:a.getSwitchElements())s.append(" case=").append(e.getKey()).append(":").append(e.getOffset());
                if(i instanceof com.android.tools.smali.dexlib2.iface.instruction.formats.ArrayPayload a)
                    s.append(" width=").append(a.getElementWidth()).append(" data=").append(a.getArrayElements());
                code.add(s.toString());
            }
        }
        return result;
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=4)throw new IllegalArgumentException("VerifyExtensionLinks original.apk bundle.mpp patched.apk extension-entry");
        EXT = args[3];
        var check=new VerifyExtensionLinks(); check.readApk(new File(args[0]));check.readExtension(new File(args[1]));
        System.out.println("Extension classes "+check.extension.keySet());
        for(var type:check.extension.values()){
            require(!check.definitions.containsKey(type.getType()),"Extension/class collision "+type);check.check(type);
        }
        System.out.println("Verified "+check.invokes+" app/extension method invokes, "+check.fields+" field accesses, "+
            check.types+" type operations, "+check.uniqueMembers.size()+" distinct resolved members. Referenced APK and extension classes "+check.touched.size()+".");
        {
            var installed=new VerifyExtensionLinks();installed.readApk(new File(args[2]));
            for(var name:check.extension.keySet()) {
                var c=installed.definitions.get(name);require(c!=null,"Missing patched class "+name);
                require(exactCode(c).equals(exactCode(check.extension.get(name))), "Patched code differs from MPP " + name);
                installed.extension.put(name,c);
            }
            for(var c:installed.extension.values())installed.check(c);
            int linked=0;
            for(var c:installed.definitions.values()){
                if(installed.extension.containsKey(c.getType()))continue;
                for(var m:c.getMethods()){
                    var impl=m.getImplementation();if(impl==null)continue;
                    for(var i:impl.getInstructions())if(i instanceof ReferenceInstruction r && r.getReference() instanceof MethodReference ref
                            && installed.extension.containsKey(ref.getDefiningClass())){
                        installed.invoke(c.getType(),ref,i,impl.getRegisterCount(),"");linked++;System.out.println("Patched entry "+m+" => "+ref);
                    }
                }
            }
            require(linked>0,"No entry calls from original classes into widget extension");
            System.out.println("Patched APK verified, "+linked+" calls to extension.");
        }
    }
}
