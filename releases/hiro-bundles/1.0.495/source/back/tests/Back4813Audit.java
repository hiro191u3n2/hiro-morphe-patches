package app.hiro.oneback.patches;

import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import java.nio.*;
import java.util.*;
import java.util.zip.*;
import static app.hiro.oneback.patches.TikTokBack4813Patch.*;
import static app.hiro.oneback.patches.TikTokNativeContract.*;

/** Validate the real native methods, injected registers and branch targets after DEX roundtrip. */
public class Back4813Audit {
    static final Opcodes API=Opcodes.forApi(30);
    static DexBackedDexFile dex(byte[] b) {
        return new DexBackedDexFile(API,ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN));
    }
    static List<Instruction> instructions(Map<String,ClassDef> classes, String owner,String name,String returns) {
        List<Instruction> out=new ArrayList<>();
        method(classes.get(owner),name,"",returns).getImplementation().getInstructions().forEach(out::add);
        return out;
    }
    static boolean calls(Instruction i,String name,int arg,String result) {
        if (!(i instanceof FiveRegisterInstruction) || i.getOpcode()!=Opcode.INVOKE_STATIC) return false;
        FiveRegisterInstruction x=(FiveRegisterInstruction)i;
        return x.getRegisterCount()==1 && (arg<0 || x.getRegisterC()==arg)
            && (RUNTIME+"->"+name+"("+ACTIVITY+")"+result).equals(((ReferenceInstruction)i).getReference().toString());
    }
    static void branch(List<Instruction> ins, int from,int to,Opcode op) {
        int units=0;
        for(int i=Math.min(from,to);i<Math.max(from,to);i++) units+=ins.get(i).getCodeUnits();
        check(ins.get(from).getOpcode()==op && ((OffsetInstruction)ins.get(from)).getCodeOffset()==(from<to?units:-units),"branch "+from);
    }
    static void audit(Map<String,ClassDef> actual) {
        List<Instruction> h=instructions(actual,HELPER,"onBackPressed","Z");
        check(h.get(25).getOpcode()==Opcode.IGET_OBJECT && ((TwoRegisterInstruction)h.get(25)).getRegisterB()==5
           && calls(h.get(26),"skipTikTokDoubleBack",0,"Z"),"interceptor boundary");
        branch(h,24,111,Opcode.IF_NEZ);
        branch(h,28,30,Opcode.IF_EQZ);
        check(h.get(29).getOpcode()==Opcode.RETURN && ((OneRegisterInstruction)h.get(29)).getRegisterA()==14,"false return");
        List<Instruction> s=instructions(actual,STRATEGY,"onBackPress","V");
        branch(s,41,46,Opcode.IF_EQZ);
        branch(s,44,46,Opcode.IF_EQZ);
        check(calls(s.get(46),"tryTikTokRootBack",4,"Z"),"root boundary");
        branch(s,48,27,Opcode.IF_NEZ);
        check(instructions(actual,SAF,"onBackPressed","V").stream().filter(i->calls(i,"enterTikTokBack",-1,"V")).count()==1,"native entry");
    }
    public static void main(String[] args)throws Exception {
        boolean output=args.length>1 && args[1].equals("output");
        Map<String,ClassDef> all=new HashMap<>();
        Set<String> keep=new HashSet<>(Arrays.asList(ABILITY,ASSEM,HOX,MAIN,STATE,STATE_BASE,PAGE,PAGER_ITEM,OUTER,OUTER_ASSEM,
            BASE,HELPER,STRATEGY,SAF,"LX/07sS;","Lcom/bytedance/ies/foundation/activity/BaseActivity;","LX/038j;","LX/02oD;","LX/02LF;","Landroidx/activity/ComponentActivity;","LX/01Yt;"));
        for(String[] row:METHODS)keep.add(row[0]);
        try(ZipFile z=new ZipFile(args[0])){
            for(Enumeration<? extends ZipEntry> e=z.entries();e.hasMoreElements();){
                ZipEntry f=e.nextElement();
                if(!f.getName().matches(output?"classes[0-9]*\\.dex":"classes[2-6]?\\.dex"))continue;
                try (java.io.InputStream in=z.getInputStream(f)) {
                    for(ClassDef c:dex(in.readAllBytes()).getClasses())if(keep.contains(c.getType()))
                        all.put(c.getType(),ImmutableClassDef.of(c));
                }
            }
        }
        if (output) {audit(all);System.out.println("PASS actual 48.1.3 output native Back hooks");return;}
        Map<String,MutableClass> changed=new HashMap<>();
        System.out.println(apply(all,t->changed.computeIfAbsent(t, n->new MutableClass(all.get(n)))));
        MemoryDataStore mem=new MemoryDataStore();
        DexPool.writeTo(mem,new ImmutableDexFile(API,changed.values()));
        Map<String,ClassDef> actual=new HashMap<>();
        for(ClassDef c:dex(mem.getData()).getClasses())actual.put(c.getType(),c);
        audit(actual);
        try {target(PKG,"47.4.3");throw new AssertionError("old version admitted");}catch(IllegalStateException expected){}
        all.remove(ROOT);
        try {verify(all);throw new AssertionError("incomplete native profile admitted");}catch(IllegalStateException expected){}
        System.out.println("PASS 48.1.3 Back slice, "+METHODS.length+" source fingerprints, guard/redirect/register checks and negative tests");
    }
}
