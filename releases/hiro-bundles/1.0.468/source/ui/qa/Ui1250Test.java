package app.hiro.newxui.patches;

import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.io.File;
import java.util.*;

public final class Ui1250Test {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static List<Instruction> code(Method method) { return ChatRecommendationsHook.code(method); }
    private static String ref(Instruction instruction) { return ChatRecommendationsHook.ref(instruction); }
    private static Method method(ClassDef cls, String name) {
        for (Method m : cls.getMethods()) if (m.getName().equals(name)) return m;
        throw new AssertionError("missing " + name);
    }
    private static int target(Instruction instruction) {
        return ((BuilderOffsetInstruction)instruction).getTarget().getLocation().getIndex();
    }
    private static void rejectsChanged(MutableClass cls, String name, String hash) {
        ((MutableMethod)method(cls, name)).getImplementation().addInstruction(0, new BuilderInstruction10x(Opcode.NOP));
        try { Ui1250.verified(cls, name, hash); }
        catch (IllegalStateException expected) { return; }
        throw new AssertionError("accepted changed target " + name);
    }
    private static final String REGISTRY="Lapp/morphe/extension/crimera/settings/SettingsRegistry;";
    private static void verifyPiko(Map<String,ClassDef> classes, boolean applied) {
        MutableClass builtin = new MutableClass(classes.get(UiOptionsPatch.BUILTIN));
        if (!applied) {
            UiOptionsPatch.verifySettings(builtin);
            UiOptionsPatch.applySettings(builtin);
        }
        String register = UiOptionsPatch.OPTIONS+"->register()V";
        List<Instruction> init=code(UiOptionsPatch.register(builtin));
        require(ref(init.get(0)).equals(register) && init.stream().filter(i -> i instanceof ReferenceInstruction && register.equals(ref(i))).count()==1, "Piko registers UI exactly once");
        Set<String> registry = new HashSet<>();
        for (Method m:classes.get(REGISTRY).getMethods()) if ((m.getAccessFlags() & 9)==9) registry.add(m.toString());
        String str="Ljava/lang/String;";
        for (String sig:List.of("registerCategory("+str.repeat(4)+"I)V","registerToggle("+str.repeat(4)+"I)V",
                "configureToggle("+str+"ZZ)V", "getBooleanOrDefault("+str+"Z)Z")) {
            require(registry.contains(REGISTRY+"->"+sig),"Piko missing settings method "+sig);
        }
        if (!applied) return;
        ClassDef options = classes.get(UiOptionsPatch.OPTIONS);
        List<Instruction> add=code(method(options, "register"));
        for (String key:List.of("force120Hz", "fullViewCounts", "pinBars", "hideChatRecommendations")) {
            List<Instruction> getter = code(method(options, key));
            String preference=ref(getter.get(0));
            require(preference.startsWith("newx.hiro_ui.") && add.stream().filter(i -> i instanceof ReferenceInstruction && preference.equals(ref(i))).count()==1, "missing UI toggle "+key);
        }
        require(code(method(classes.get(UiOptionsPatch.REFRESH), "bind")).stream().anyMatch(i -> i instanceof ReferenceInstruction && ref(i).equals(UiOptionsPatch.OPTIONS+"->force120Hz()Z")), "refresh preference");
        method(classes.get(View1250.RUNTIME),"format");
    }

    // Usage: Ui1250Test base.apk | piko-only.apk | combined.apk --applied
    public static void main(String[] args) throws Exception {
        boolean applied=args.length==2 && "--applied".equals(args[1]);
        Map<String,ClassDef> originals = new HashMap<>();
        Set<String> targets = Set.of(Ui1250.CHAT, Ui1250.TOP, Ui1250.BOTTOM, View1250.TYPE, UiOptionsPatch.MAIN,
                UiOptionsPatch.BUILTIN,UiOptionsPatch.OPTIONS,UiOptionsPatch.REFRESH,View1250.RUNTIME,REGISTRY);
        var container = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(37));
        for(String name:container.getDexEntryNames()) for(ClassDef cls:container.getEntry(name).getDexFile().getClasses()) {
            if(targets.contains(cls.getType())) require(originals.put(cls.getType(), cls)==null,"duplicate type "+cls.getType());
        }
        if (applied || originals.containsKey(UiOptionsPatch.BUILTIN)) verifyPiko(originals, applied);
        String[] types={Ui1250.CHAT, Ui1250.TOP, Ui1250.BOTTOM, View1250.TYPE};
        String[] names={"invoke","s","v","c"};
        String[] hashes={Ui1250.CHAT_SHA,Ui1250.TOP_SHA,Ui1250.BOTTOM_SHA,Ui1250.VIEWS_SHA};
        if (!applied) for(int i=0;i<types.length;i++) {
            Ui1250.verified(originals.get(types[i]), names[i], hashes[i]);
            rejectsChanged(new MutableClass(originals.get(types[i])), names[i], hashes[i]);
        }
        MutableClass chat=new MutableClass(originals.get(types[0])), top=new MutableClass(originals.get(types[1]));
        MutableClass bottom=new MutableClass(originals.get(types[2])), views=new MutableClass(originals.get(types[3]));
        if (!applied) Ui1250.apply(chat, top, bottom, views);
        List<Instruction> chatCode=code(method(chat,"invoke")), topCode=code(method(top,"s"));
        List<Instruction> bottomCode=code(method(bottom,"v")), viewCode=code(method(views,"c"));
        require(ref(chatCode.get(146)).endsWith("->hideChatRecommendations()Z"), "chat preference");
        require(((OneRegisterInstruction)chatCode.get(147)).getRegisterA()==14 && ((OneRegisterInstruction)chatCode.get(148)).getRegisterA()==14, "chat toggle must preserve both native lists");
        require(chatCode.get(148).getOpcode()==Opcode.IF_NEZ && target(chatCode.get(148))==245, "chat enabled skips all recommendation items");
        require(chatCode.get(149).getOpcode()==Opcode.IF_EQZ && ((OneRegisterInstruction)chatCode.get(149)).getRegisterA()==3, "chat disabled runs native guard");
        require(target(chatCode.get(149))==245 && ref(chatCode.get(173)).equals("cold-inbox-suggestions-title") && ref(chatCode.get(225)).equals("cold-inbox-invite-title"), "native guard still skips both suggestion blocks");
        require(ref(chatCode.get(245)).equals("Lkotlin/Unit;->a:Lkotlin/Unit;"), "chat skip returns Unit");
        require(ref(topCode.get(43)).endsWith("->pinBars()Z") && target(topCode.get(45))==51, "top disabled runs native attachment");
        require(ref(topCode.get(52)).equals("Landroidx/compose/material3/se;->b()Landroidx/compose/ui/input/nestedscroll/a;"), "native scroll attachment preserved");
        require(ref(topCode.get(46)).equals("Landroidx/compose/material3/se;->d()Landroidx/compose/material3/te;"), "top state");
        require(ref(topCode.get(49)).equals("Landroidx/compose/material3/te;->b(F)V"), "top restores expanded state");
        require(topCode.get(50).getOpcode()==Opcode.RETURN_OBJECT && ((OneRegisterInstruction)topCode.get(50)).getRegisterA()==5, "top enabled returns unchanged modifier");
        require(ref(bottomCode.get(34)).endsWith("->pinBars()Z") && ((OneRegisterInstruction)bottomCode.get(35)).getRegisterA()==3, "bottom visibility uses saved toggle");
        require(ref(bottomCode.get(36)).equals("Lcom/x/ui/common/h3;->e(Lcom/x/ui/common/f3;Z)V"), "bottom native visibility call");
        require(ref(bottomCode.get(44)).equals(ref(bottomCode.get(36))) && ((FiveRegisterInstruction)bottomCode.get(44)).getRegisterD()==4, "native bar show path preserved");
        require(ref(viewCode.get(471)).equals(View1250.TYPE+"->hiroFullViewCount("+View1250.MODEL+View1250.RESOURCES+")Ljava/lang/String;"), "view uses dedicated bridge");
        require(viewCode.get(473).getOpcode()==Opcode.MOVE_WIDE_FROM16 && ((TwoRegisterInstruction)viewCode.get(473)).getRegisterA()==37, "view live wide pair preserved");
        List<Instruction> bridge=code(method(views,View1250.BRIDGE));
        require(bridge.get(1).getOpcode()==Opcode.IF_NEZ && target(bridge.get(1))==4 && bridge.get(3).getOpcode()==Opcode.RETURN_OBJECT, "null count preserved");
        require(ref(bridge.get(6)).equals("Lcom/google/android/play/core/appupdate/b;->z0(JLandroid/content/res/Resources;)Ljava/lang/String;"), "native formatting fallback");
        require(ref(bridge.get(9)).equals("Lcom/x/models/x5;->ViewCount:Lcom/x/models/x5;"), "only ViewCount overridden");
        require(bridge.get(10).getOpcode()==Opcode.IF_NE && target(bridge.get(10))==13, "other actions keep original result");
        MutableClass main=new MutableClass(originals.get(UiOptionsPatch.MAIN));
        if (!applied) {
            Ui1250.verifyActivity(main);
            rejectsChanged(new MutableClass(originals.get(UiOptionsPatch.MAIN)), "onResume", Ui1250.RESUME_SHA);
            Ui1250.applyActivity(main);
        }
        List<Instruction> resume=code(method(main,"onResume"));
        require(resume.size()==4 && ref(resume.get(0)).equals("Landroidx/fragment/app/m0;->onResume()V")
            && ref(resume.get(1)).equals(UiOptionsPatch.MAIN+"->j0()Z")
            && ref(resume.get(2)).equals(UiOptionsPatch.REFRESH+"->bind(Landroid/app/Activity;)V")
            && ((FiveRegisterInstruction)resume.get(2)).getRegisterC()==0
            && resume.get(3).getOpcode()==Opcode.RETURN_VOID, "120Hz preserves native lifecycle calls");
        try {
            Ui1250.applyActivity(main);
            throw new AssertionError("allowed duplicate 120Hz hook");
        } catch (IllegalStateException expected) { }
        System.out.println("PASS X12.50.0 chat on/off boundaries, top/bottom pin toggles, view-only count fallback, live wide registers, refresh lifecycle and duplicate hook rejection, applied=" + applied + ", Piko=" + originals.containsKey(UiOptionsPatch.BUILTIN));
    }
}
