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

public final class Ui1248Test {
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
        try { Ui1248.verified(cls, name, hash); }
        catch (IllegalStateException expected) { return; }
        throw new AssertionError("accepted changed target " + name);
    }
    public static void main(String[] args) throws Exception {
        Map<String,ClassDef> originals = new HashMap<>();
        Set<String> targets = Set.of(Ui1248.CHAT, Ui1248.TOP, Ui1248.BOTTOM, View1248.TYPE, UiOptionsPatch.MAIN);
        var container = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(37));
        for(String name:container.getDexEntryNames()) for(ClassDef cls:container.getEntry(name).getDexFile().getClasses()) {
            if(targets.contains(cls.getType())) originals.put(cls.getType(), cls);
        }
        String[] types={Ui1248.CHAT, Ui1248.TOP, Ui1248.BOTTOM, View1248.TYPE};
        String[] names={"invoke","s","w","c"};
        String[] hashes={Ui1248.CHAT_SHA,Ui1248.TOP_SHA,Ui1248.BOTTOM_SHA,Ui1248.VIEWS_SHA};
        for(int i=0;i<types.length;i++) {
            Ui1248.verified(originals.get(types[i]), names[i], hashes[i]);
            rejectsChanged(new MutableClass(originals.get(types[i])), names[i], hashes[i]);
        }
        MutableClass chat=new MutableClass(originals.get(types[0])), top=new MutableClass(originals.get(types[1]));
        MutableClass bottom=new MutableClass(originals.get(types[2])), views=new MutableClass(originals.get(types[3]));
        Ui1248.apply(chat, top, bottom, views);
        List<Instruction> chatCode=code(method(chat,"invoke")), topCode=code(method(top,"s"));
        List<Instruction> bottomCode=code(method(bottom,"w")), viewCode=code(method(views,"c"));
        require(ref(chatCode.get(146)).endsWith("->hideChatRecommendations()Z"), "chat preference");
        require(chatCode.get(148).getOpcode()==Opcode.IF_NEZ && target(chatCode.get(148))==247, "chat enabled skips all recommendation items");
        require(chatCode.get(149).getOpcode()==Opcode.IF_EQZ && ((OneRegisterInstruction)chatCode.get(149)).getRegisterA()==24, "chat disabled runs native guard");
        require(ref(chatCode.get(247)).equals("Lkotlin/Unit;->a:Lkotlin/Unit;"), "chat skip returns Unit");
        require(ref(topCode.get(43)).endsWith("->pinBars()Z") && target(topCode.get(45))==51, "top disabled runs native attachment");
        require(ref(topCode.get(46)).equals("Landroidx/compose/material3/ye;->d()Landroidx/compose/material3/ze;"), "top state");
        require(ref(topCode.get(49)).equals("Landroidx/compose/material3/ze;->b(F)V"), "top restores expanded state");
        require(topCode.get(50).getOpcode()==Opcode.RETURN_OBJECT && ((OneRegisterInstruction)topCode.get(50)).getRegisterA()==5, "top enabled returns unchanged modifier");
        require(ref(bottomCode.get(34)).endsWith("->pinBars()Z") && ((OneRegisterInstruction)bottomCode.get(35)).getRegisterA()==3, "bottom visibility uses saved toggle");
        require(ref(bottomCode.get(36)).equals("Lcom/x/ui/common/n3;->e(Lcom/x/ui/common/l3;Z)V"), "bottom native visibility call");
        require(ref(viewCode.get(471)).equals(View1248.TYPE+"->hiroFullViewCount("+View1248.MODEL+View1248.RESOURCES+")Ljava/lang/String;"), "view uses dedicated bridge");
        require(viewCode.get(473).getOpcode()==Opcode.MOVE_WIDE_FROM16 && ((TwoRegisterInstruction)viewCode.get(473)).getRegisterA()==37, "view live wide pair preserved");
        List<Instruction> bridge=code(method(views,View1248.BRIDGE));
        require(ref(bridge.get(6)).equals("Lcom/facebook/soloader/nativeloader/a;->j0(JLandroid/content/res/Resources;)Ljava/lang/String;"), "native formatting fallback");
        require(ref(bridge.get(9)).equals("Lcom/x/models/y5;->ViewCount:Lcom/x/models/y5;"), "only ViewCount overridden");
        require(bridge.get(10).getOpcode()==Opcode.IF_NE && target(bridge.get(10))==13, "other actions keep original result");
        MutableClass main=new MutableClass(originals.get(UiOptionsPatch.MAIN));
        UiOptionsPatch.verifyActivity(main);
        UiOptionsPatch.applyActivity(main);
        List<Instruction> resume=code(method(main,"onResume"));
        require(ref(resume.get(0)).equals("Landroidx/appcompat/app/p;->onResume()V") && ref(resume.get(1)).equals(UiOptionsPatch.REFRESH+"->bind(Landroid/app/Activity;)V"), "120Hz normal lifecycle hook");
        System.out.println("PASS X12.48.1 chat on/off boundaries, top/bottom pin toggles, view-only count fallback, live wide registers, refresh lifecycle and altered input rejection");
    }
}
