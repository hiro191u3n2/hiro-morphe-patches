import java.nio.file.*;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
public final class CheckDex {
    static final String host="Lapp/hiro/knot/patches/PureBlackPatch";
    static final String root="Lapp/zipper/knot/";
    static final String helper=root+"hooks/PureBlack;";
    static final String version="3.4.0-beta4";
    static void require(boolean ok,Object reason) { if(!ok)throw new AssertionError(reason); }
    public static void main(String[] args)throws Exception {
        if(args[0].equals("host")) {
            var merged=LinkTest.load(args[1]);
            var before=LinkTest.load(args[2]);
            var prior=new ArrayList<ClassDef>();
            var added=new ArrayList<ClassDef>();
            var vals=new HashSet<String>();
            for(var c:merged.values()) {
                if(before.containsKey(c.getType())) { prior.add(c);continue; }
                require(c.getType().startsWith(host),c.getType()); added.add(c);
                for(var m:c.getMethods())if(m.getImplementation()!=null){
                    for(Instruction i:m.getImplementation().getInstructions()) {
                        if(i instanceof ReferenceInstruction r && r.getReference() instanceof StringReference str) vals.add(str.getString());
                    }
                }
            }
            for(String s:List.of("app.zipper.knot","Knot",version,"30400",Files.readString(Path.of("name")).strip(),
                "/extensions/knot_pure_black.mpe",helper,"install","normalize"))require(vals.contains(s),s);
            var ops=Opcodes.forDexVersion(38);
            require(Arrays.equals(Merge.serialize(before.values(),ops),Merge.serialize(prior,ops)),"changed old classes");
            require(added.size()>=1,"missing patch");
            Files.write(Path.of("qa/android-host.dex"),Merge.serialize(added,ops));
            System.out.println("Manager DEX contains "+added.size()+" new definitions, "+prior.size()+" unchanged");
            return;
        }
        var defs=LinkTest.load(args[1]);
        boolean enabled=args[0].equals("enabled");
        var want=Map.of(root+"hooks/AmoledThemeHook;->hook","install(Lapp/zipper/knot/LoadParam;)V",
            root+"hooks/AmoledThemeHook;->mapToBundle","normalize(Ljava/lang/Object;)Ljava/lang/Object;");
        Map<String,Integer> calls=new TreeMap<>();
        require(defs.containsKey(helper)==enabled,"selection mismatch "+args[1]);
        for(var c:defs.values()) {
            if(c.getType().startsWith(root+"hooks/PureBlack")) continue;
            for(var m:c.getMethods())if(m.getImplementation()!=null){
                for(Instruction i:m.getImplementation().getInstructions()){
                    if(!(i instanceof ReferenceInstruction r))continue;
                    String target=r.getReference().toString();
                    if(!target.startsWith(helper+"->"))continue;
                    String key=c.getType()+"->"+m.getName();
                    require(enabled && target.equals(helper+"->"+want.get(key)) && i.getOpcode()==Opcode.INVOKE_STATIC, key+" -> "+target);
                    calls.merge(key,1,Integer::sum);
                }
            }
        }
        require(enabled?calls.keySet().equals(want.keySet())&&Collections.frequency(calls.values(),1)==2:calls.isEmpty(),calls);
        System.out.println(args[1]+" expected active="+enabled+", unique entry points="+calls.size());
    }
}
