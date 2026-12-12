package app.hiro.newxui.patches;

import app.hiro.newxui.patches.Secondary1250.Site;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.util.*;
import static app.hiro.newxui.patches.ChatRecommendationsHook.code;
import static app.hiro.newxui.patches.ChatRecommendationsHook.ref;

/** Run against the input APK, or pass --patched to check the emitted APK. */
public final class Count1250Test {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static int target(List<Instruction> instructions, int index) {
        int address = 0;
        for (int i=0;i<index;i++) address += instructions.get(i).getCodeUnits();
        int destination = address + ((OffsetInstruction)instructions.get(index)).getCodeOffset();
        address = 0;
        for (int i=0;i<instructions.size();i++) {
            if (address == destination) return i;
            address += instructions.get(i).getCodeUnits();
        }
        throw new AssertionError("Branch target outside method");
    }
    static Method byName(ClassDef owner, String name) {
        Method result = null;
        for (Method m:owner.getMethods()) {
            if (!m.getName().equals(name)) continue;
            check(result == null, "Ambiguous method " + name);
            result=m;
        }
        return Objects.requireNonNull(result, name);
    }
    static void reject(Runnable verify, String name) {
        try {verify.run();} catch (IllegalStateException expected) {return;}
        throw new AssertionError("Would reapply to " + name);
    }
    static void shared(MutableClass owner, boolean patched) {
        if (!patched) FullCount1250.apply(owner);
        var body = code(byName(owner, "e0"));
        check(ref(body.get(2)).equals(FullCountsPatch.OPTIONS + "->enabled()Z"), "Option check");
        check(body.get(4).getOpcode()==Opcode.IF_NEZ && target(body,4)==61, "Branch to raw integer");
        check(body.get(5).getOpcode()==Opcode.IF_NEZ, "Disabled option preserves compact path");
        check(ref(body.get(61)).equals(FullCount1250.TYPE+"->c:Ljava/text/NumberFormat;"),"Grouped NumberFormat");
        check(ref(body.get(67)).equals("Ljava/text/NumberFormat;->format(J)Ljava/lang/String;"),"Unscaled long");
        var args=(FiveRegisterInstruction)body.get(67);
        check(args.getRegisterD()==9 && args.getRegisterE()==10, "Original wide input");
        var view = code(byName(owner,"z0"));
        check(view.stream().anyMatch(i->FullCount1250.SIGNATURE.equals(ref(i))), "View count uses e0");
        reject(()->FullCount1250.verify(owner), "shared formatter");
    }
    static void independent(Site site, MutableClass owner, boolean patched) {
        var method = (MutableMethod)(patched ? byName(owner,site.name) : site.find(owner));
        if (!patched) site.apply(method.getImplementation());
        var ins=code(method);
        int at=site.insert;
        boolean resume=site==Site.SPACE||site==Site.CAMERA;
        if(site==Site.STOCK_CARD) {
            check(ref(ins.get(at)).equals(FullCountsPatch.OPTIONS+"->enabled()Z"),"Stock option");
            check(ins.get(at+2).getOpcode()==Opcode.IF_NEZ && target(ins,at+2)==33,"Stock unscaled branch");
            check(ref(ins.get(33)).equals("Ljava/text/NumberFormat;->format(D)Ljava/lang/String;"),"Stock decimals");
        } else {
            check(ref(ins.get(at)).equals(FullCountsPatch.OPTIONS+"->groupIfEnabled("+site.parameter+")Ljava/lang/String;"),"Raw count hook "+site);
            var call=(FiveRegisterInstruction)ins.get(at);
            check(call.getRegisterC()==site.raw && ("I".equals(site.parameter) ?
                    call.getRegisterCount()==1 : call.getRegisterCount()==2 && call.getRegisterD()==site.raw+1),"Raw argument "+site);
            check(ins.get(at+2).getOpcode()==Opcode.IF_EQZ && target(ins,at+2)==at+(resume?5:4),"Disabled native path "+site);
            if (resume) {
                var move=(TwoRegisterInstruction)ins.get(at+3);
                check(move.getRegisterA()==(site==Site.SPACE ? 9 : 6) && move.getRegisterB()==site.temp,"Result register "+site);
                String continuation = ref(ins.get(target(ins,at+4)));
                check(site==Site.SPACE ? continuation.endsWith("->H(Ljava/lang/String;)V") : continuation.equals("Lkotlin/Pair;"),"Native rendering "+site);
            } else {
                check(ins.get(at+3).getOpcode()==Opcode.RETURN_OBJECT,"Grouped result "+site);
            }
        }
        reject(()->site.find(owner), site.name());
    }
    static void extension(ClassDef full, boolean hasUi) {
        var enabled = code(byName(full,"enabled"));
        if (hasUi) {
            check(ref(enabled.get(0)).equals("Lapp/hiro/newxui/UiOptions;->fullViewCounts()Z"),"Saved UI option");
            check(enabled.get(2).getOpcode()==Opcode.RETURN, "Direct return of saved option");
        } else {
            check(enabled.get(0).getOpcode()==Opcode.CONST_4
                    && ((NarrowLiteralInstruction)enabled.get(0)).getNarrowLiteral()==1
                    && enabled.get(1).getOpcode()==Opcode.RETURN, "Standalone default enabled");
        }
        Set<String> overloads=new HashSet<>();
        for(Method method:full.getMethods()) if ("groupIfEnabled".equals(method.getName())) {
            overloads.add(method.getParameterTypes().get(0).toString());
            var body=code(method);
            if (method.getParameterTypes().get(0).toString().equals("J")) {
                check(((WideLiteralInstruction)body.get(0)).getWideLiteral()==1000L, "Under 1000 uses native text");
                check(body.get(2).getOpcode()==Opcode.IF_LTZ && target(body,2)==13, "Under 1000 path");
                check(body.get(5).getOpcode()==Opcode.IF_EQZ && target(body,5)==13, "Disabled path");
                check(ref(body.get(10)).equals("Ljava/text/NumberFormat;->format(J)Ljava/lang/String;"),"No precision loss");
            } else {
                check(body.get(0).getOpcode()==Opcode.INT_TO_LONG && ref(body.get(1)).equals(
                        FullCountsPatch.OPTIONS+"->groupIfEnabled(J)Ljava/lang/String;"),"Int routed to long formatter");
            }
        }
        check(overloads.equals(Set.of("J","I")), "Both exact count overloads");
    }
    public static void main(String[] args) throws Exception {
        boolean patched = args.length==2 && "--patched".equals(args[1]);
        Set<String> wanted=new HashSet<>();
        wanted.add(FullCount1250.TYPE);
        for(Site site:Site.values()) wanted.add(site.type);
        if (patched) wanted.add(FullCountsPatch.OPTIONS);
        Map<String,ClassDef> classes=new HashMap<>();
        var dex=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(37));
        boolean hasUi = false;
        for(String name:dex.getDexEntryNames()) for(ClassDef c:dex.getEntry(name).getDexFile().getClasses()) {
            if (c.getType().equals("Lapp/hiro/newxui/UiOptions;")) hasUi=true;
            if(wanted.contains(c.getType())) check(classes.put(c.getType(),c)==null,"Duplicate owner");
        }
        check(wanted.equals(classes.keySet()),"All count targets exist");
        if(patched) extension(classes.get(FullCountsPatch.OPTIONS),hasUi);
        shared(new MutableClass(classes.get(FullCount1250.TYPE)), patched);
        for(Site site:Site.values()) independent(site,new MutableClass(classes.get(site.type)),patched);
        System.out.println("PASS X 12.50: shared count formatter, view link, seven secondary paths, raw arguments, option branches and reapplication guards ("+(patched?"output":"input")+")");
    }
}
