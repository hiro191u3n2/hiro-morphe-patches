/* SPDX-License-Identifier: GPL-3.0-only */
import java.io.InputStream;
import java.util.*;
import java.util.zip.ZipFile;
import java.nio.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import static com.android.tools.smali.dexlib2.Opcode.*;

/** Checks the original global 48.1.3 APK with --original, or the rebuilt APK with both retained feed patches. */
public final class CheckFeed {
    static final String UGC = "Lcom/ss/android/ugc/";
    static final String LEFT = UGC+"feed/platform/cell/interact/info/InteractInfoAreaComponent;";
    static final String STORY = UGC+"aweme/base/ui/assem/FeedSkylightBubbleAssem;";
    static final String PRIORITY = UGC+"feed/platform/componentmanager/data/FeedComponentPriorityData;";
    static final String ITEM = UGC+"aweme/feed/model/VideoItemParams;";
    static final String VIEW = "->onViewCreated(Landroid/view/View;)V";
    static final String HIDE = "Lapp/hiro/tiktok4753/runtime/LegacyHooks;->hide(Ljava/lang/Object;)V";
    static final Map<String,String> TARGETS = Map.of(
        LEFT+VIEW, "left",
        STORY+VIEW, "story-create",
        STORY+"->Gs(ZZ)V", "story-toggle",
        "LX/0BIt;->LIZIZ("+PRIORITY+"Ljava/util/List;)Ljava/lang/String;", "anchor",
        "LX/05rH;->LIZJ(Ljava/lang/String;Ljava/lang/String;"+PRIORITY+")Ljava/util/Set;", "button",
        UGC+"aweme/upvote/detail/whitebar/UpvoteVideoAssemNew;->Ej(Ljava/lang/Object;)Z", "repost",
        UGC+"aweme/fcpanchor/access/VideoFeedMultiTagTrigger;->Qs("+ITEM+")Z", "trigger",
        UGC+"aweme/fcpanchor/access/VideoFeedMultiTagAssem;->Rs("+ITEM+")Z", "slot"
    );
    static String ref(Instruction i) {
        return i instanceof ReferenceInstruction r ? r.getReference().toString() : "";
    }
    static void require(boolean test, String detail) { if (!test) throw new AssertionError(detail); }
    static void check(String target, List<Instruction> code, boolean original) {
        long hidden = code.stream().filter(i -> HIDE.equals(ref(i))).count();
        boolean story = target.startsWith("story-");
        require(hidden == (story && !original ? 1 : 0),target+" unexpected hide calls "+hidden);
        if (target.equals("left")) {
            long roots = code.stream().filter(i -> ref(i).equals("Lcom/bytedance/assem/arch/reused/ReusedUIAssem;->getContainerView()Landroid/view/View;")).count();
            require(roots == 4, "left native view access count "+roots);
        } else if (story) {
            if (!original) require(code.stream().anyMatch(i -> ref(i).equals(STORY+"->Es()I")),target+" missing scene guard");
        } else if (target.equals("button")) {
            String set = "Ljava/util/LinkedHashSet;";
            boolean empty = code.get(0).getOpcode()==NEW_INSTANCE && ref(code.get(0)).equals(set)
                    && code.get(1).getOpcode()==INVOKE_DIRECT && ref(code.get(1)).equals(set+"-><init>()V")
                    && code.get(2).getOpcode()==RETURN_OBJECT;
            require(empty != original, "bottom button gate");
        } else {
            boolean disabled = code.get(0).getOpcode()==CONST_4 && ((NarrowLiteralInstruction)code.get(0)).getNarrowLiteral()==0
                    && code.get(1).getOpcode()==(target.equals("anchor") ? RETURN_OBJECT : RETURN)
                    && ((OneRegisterInstruction)code.get(0)).getRegisterA()==((OneRegisterInstruction)code.get(1)).getRegisterA();
            require(disabled != original, target+" entry gate");
        }
    }
    public static void main(String[] args) throws Exception {
        boolean original = args.length==2 && args[0].equals("--original");
        require(original || args.length==1, "CheckFeed [--original] file.apk");
        var owners = new HashSet<String>();
        for (String sig:TARGETS.keySet()) owners.add(sig.split("->")[0]);
        var seen = new TreeSet<String>();
        try (var z=new ZipFile(args[args.length-1])) {
            for (var e:Collections.list(z.entries())) {
                if (!e.getName().matches("classes[0-9]*\\.dex")) continue;
                byte[] data;
                try (InputStream in=z.getInputStream(e)) { data=in.readAllBytes(); }
                var dex=new DexBackedDexFile(Opcodes.forApi(30), ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN));
                for (ClassDef c:dex.getClasses()) {
                    if (!owners.contains(c.getType())) continue;
                    for (Method m:c.getMethods()) {
                        String target=TARGETS.get(m.toString());
                        if (target==null) continue;
                        require(seen.add(target), "duplicate "+target);
                        var code=new ArrayList<Instruction>();
                        m.getImplementation().getInstructions().forEach(code::add);
                        check(target,code,original);
                    }
                }
            }
        }
        require(seen.size()==TARGETS.size(), "incomplete verification "+seen);
        System.out.println("PASS "+(original ? "original" : "rebuilt")+" feed "+seen);
    }
}
