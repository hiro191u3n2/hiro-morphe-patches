package app.hiro.tiktokfeed4813.patches;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

public final class CheckScroll4813 {
    static final String UI = "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractCheckDrawRelativeLayout;";
    static final String EXT = "Lapp/hiro/tiktokfeed4813/runtime/FeedPosition;";
    static final String OVERLAY = "Lapp/morphe/extension/tiktok/feed/VideoOverlayHider;";
    static final String ARGS = "(Ljava/util/Map;Landroid/view/View;F)";
    static final Set<String> checked = new HashSet<>();
    static final Set<String> reads = new HashSet<>();
    static final Set<Integer> flags = new TreeSet<>();
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static boolean isRef(Instruction i, String ref) {
        return i instanceof ReferenceInstruction ri && ri.getReference().toString().equals(ref);
    }
    static void inspect(Method method) {
        String id = method.toString();
        boolean candidate = id.equals(ScrollLayersPatch.REGISTER)
                || id.startsWith(ScrollLayersPatch.PAGER+"->")
                || id.equals(UI+"-><init>(ILandroid/content/Context;Landroid/util/AttributeSet;)V")
                || id.equals(ScrollLayersPatch.COLLAPSE)
                || id.equals(OVERLAY+"->liftWidgetLayers(Ljava/util/List;ZII[IIILjava/util/List;I)V");
        if (method.getImplementation()==null) return;
        if (!candidate && method.getName().equals("onViewCreated")) {
            List<Instruction> decoded = new ArrayList<>();
            method.getImplementation().getInstructions().forEach(decoded::add);
            for (int i=2;i<decoded.size();i++) {
                if (!isRef(decoded.get(i),ScrollLayersPatch.REGISTER)) continue;
                int g = ((FiveRegisterInstruction) decoded.get(i)).getRegisterG();
                for (int j=i-1;j>=i-2;j--) {
                    if (decoded.get(j) instanceof NarrowLiteralInstruction l &&
                            ((OneRegisterInstruction)l).getRegisterA()==g) {
                        check(flags.add(l.getNarrowLiteral()));
                    }
                }
            }
        }
        if (!candidate) return;
        var impl = new MutableMethodImplementation(method.getImplementation());
        var ops = impl.getInstructions();
        String name = method.getName();
        int start = ops.size();
        if (id.startsWith(ScrollLayersPatch.PAGER+"->")) {
            for (int i=0;i<ops.size();i++) {
                var op = ops.get(i);
                if (!isRef(op,ScrollLayersPatch.PAGER+"->LLLL:Z")) continue;
                if (op.getOpcode()==Opcode.IGET_BOOLEAN) {
                    check(ops.get(i+1).getOpcode()==Opcode.IF_EQZ &&
                            ((OneRegisterInstruction) ops.get(i+1)).getRegisterA()==((OneRegisterInstruction) op).getRegisterA());
                    reads.add(name);
                } else check(name.equals("<init>") || id.equals(ScrollLayersPatch.SET_SWIPE));
            }
            if (!id.equals(ScrollLayersPatch.SET_SWIPE)) return;
            for (int i=0;i<2;i++) ScrollLayersPatch.keepSwipeContent(impl);
            check(ops.size()==start+1 && ScrollLayersPatch.literal(ops.get(0),0));
        } else if (id.equals(ScrollLayersPatch.COLLAPSE)) {
            for (int i=0;i<2;i++) check(ScrollLayersPatch.reserveBar(impl));
            check(ops.size()==start && ScrollLayersPatch.literal(ops.get(4),0) && ScrollLayersPatch.literal(ops.get(6),0));
        } else if (id.equals(ScrollLayersPatch.REGISTER)) {
            for (int i=0;i<2;i++) ScrollLayersPatch.stabilize(impl);
            check(ops.size()==start+1 && ScrollLayersPatch.literal(ops.get(7),-256));
            int mask = ((NarrowLiteralInstruction)ops.get(7)).getNarrowLiteral();
            for(int flag=0;flag<32;flag++) for(int bits=0;bits<256;bits++) {
                int sample = (bits|0xffffff00) & (1<<flag);
                check((sample & mask)==(flag<8 ? 0 : sample));
            }
        } else if (id.startsWith(UI+"->")) {
            for (int i=0;i<2;i++) FeedFlickerPatch.bind(impl);
            check(ops.size()==start+1 && isRef(ops.get(5),EXT+"->bind(Landroid/view/View;)V"));
        } else {
            for (int i=0;i<2;i++) FeedFlickerPatch.metra(impl);
            check(ops.size()==start+1 && isRef(ops.get(162),EXT+"->reconcile"+ARGS+"V"));
            check(isRef(ops.get(163),OVERLAY+"->offsetOwned"+ARGS+"Z"));
            check(isRef(ops.get(185),OVERLAY+"->offsetOwned"+ARGS+"Z"));
        }
        check(checked.add(name));
    }
    static void scan(byte[] dex) {
        for(var c:new DexBackedDexFile(null,ByteBuffer.wrap(dex)).getClasses())
            for(var m:c.getMethods()) inspect(m);
    }
    public static void main(String[] args) throws Exception {
        try(ZipFile apk=new ZipFile(args[0])) {
            for(String name : List.of("classes3.dex","classes4.dex")) {
                scan(apk.getInputStream(apk.getEntry(name)).readAllBytes());
            }
        }
        scan(Files.readAllBytes(Path.of(args[1])));
        check(reads.equals(Set.of("LJJII","onTouchEvent")));
        check(flags.equals(Set.of(1,2,4,8,16,32,64,128)));
        check(checked.size()==5);
        System.out.println("Edited twice, no duplicate instructions: "+checked);
        System.out.println("Gated callbacks "+reads+", registered flags "+flags+", 8192 mask checks.");
    }
}
