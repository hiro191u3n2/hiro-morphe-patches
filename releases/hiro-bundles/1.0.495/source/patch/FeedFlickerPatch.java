package app.hiro.tiktokfeed4813.patches;

import app.morphe.patcher.patch.AppTarget;
import app.morphe.patcher.patch.Compatibility;
import app.morphe.patcher.patch.FormFactor;
import app.morphe.patcher.patch.BytecodePatch;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction12x;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

public final class FeedFlickerPatch implements Function1<BytecodePatchContext,Unit>, Supplier<InputStream> {
    private static final String OVERLAY = "Lcom/ss/android/ugc/feed/platform/cell/interact/view/InteractCheckDrawRelativeLayout;";
    private static final String EXT = "Lapp/hiro/tiktokfeed4813/runtime/FeedPosition;";
    private static final String METRA = "Lapp/morphe/extension/tiktok/feed/VideoOverlayHider;";
    private static final String VIEW = "Landroid/view/View;";
    private static final String ARGS = "Ljava/util/Map;Landroid/view/View;F";
    private static final String CTOR = "<init>(ILandroid/content/Context;Landroid/util/AttributeSet;)V";
    private final boolean finishing;
    FeedFlickerPatch(boolean finishing) { this.finishing = finishing; }

    public static final BytecodePatch STABILIZE = make();

    private static BytecodePatch make() {
        Compatibility app = new Compatibility("com.zhiliaoapp.musically", "TikTok", null, null, (Integer)null, null,
                Collections.singletonList(new AppTarget("48.1.3", null, false, 23, null)), FormFactor.MOBILE);
        FeedFlickerPatch action = new FeedFlickerPatch(false);
        return new BytecodePatch("スクロール時の左下の文字のちらつきを防ぐ（TikTok 48.1.3）",
                "動画が切り替わるときに左下の投稿者名・説明文と右側ボタンが下のタブに一瞬重なるのを抑えます。文字を表示する場合は「フィード左下の文字・再投稿欄を非表示」をオフにしてください。",
                true, Collections.singletonList(app), Collections.emptySet(), Collections.emptySet(),
                Collections.singletonList(new Extension()), action, new FeedFlickerPatch(true), null, null);
    }

    public static final class Extension implements Supplier<Iterable<Supplier<InputStream>>> {
        @Override public Iterable<Supplier<InputStream>> get() {
            return Collections.singletonList(new FeedFlickerPatch(false));
        }
    }

    @Override public InputStream get() {
        InputStream dex = FeedFlickerPatch.class.getResourceAsStream("/extensions/hiro_tiktok4813_feed_position.mpe");
        if (dex == null) throw new IllegalStateException("Missing feed position extension");
        return dex;
    }

    private static boolean call(Instruction op, Opcode code, String method, int... args) {
        if (op.getOpcode() != code || !(op instanceof Instruction35c)) return false;
        Instruction35c i = (Instruction35c)op;
        int[] actual = {i.getRegisterC(), i.getRegisterD(), i.getRegisterE(), i.getRegisterF(), i.getRegisterG()};
        return i.getRegisterCount() == args.length && Arrays.equals(args, Arrays.copyOf(actual, args.length))
                && method.equals(i.getReference().toString());
    }

    static void bind(MutableMethodImplementation code) {
        if (code == null || code.getRegisterCount() != 5) throw new IllegalStateException("Unexpected overlay constructor");
        List<? extends Instruction> ops = code.getInstructions();
        int end = ops.size()-1;
        if ((end != 5 && end != 6) || ops.get(end).getOpcode() != Opcode.RETURN_VOID ||
                !call(ops.get(4), Opcode.INVOKE_DIRECT,
                   "LX/04g3;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;II)V", 1,3,4,0,0))
            throw new IllegalStateException("Unknown TikTok overlay layout");
        if (end == 6) {
            if (!call(ops.get(5), Opcode.INVOKE_STATIC, EXT+"->bind("+VIEW+")V", 1))
                throw new IllegalStateException("Unrecognized overlay initializer");
            return;
        }
        code.addInstruction(5, new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,1,0,0,0,0,
            new ImmutableMethodReference(EXT, "bind", Collections.singletonList(VIEW), "V")));
    }

    // Only touch the active lift call. The reset pass and the offsets used by
    // other features stay intact. Unknown optional extension versions are skipped.
    static void metra(MutableMethodImplementation code) {
        if (code == null || code.getRegisterCount() != 21) return;
        List<? extends Instruction> ops = code.getInstructions();
        for (int pos=10; pos<ops.size(); pos++) {
            if (!call(ops.get(pos), Opcode.INVOKE_STATIC, METRA+"->offsetOwned("+ARGS+")Z", 0,4,13)) continue;
            if (call(ops.get(pos-1), Opcode.INVOKE_STATIC, EXT+"->reconcile("+ARGS+")V", 0,4,13)) return;
            if (ops.get(pos-1).getOpcode()!=Opcode.NEG_FLOAT
                    || ops.get(pos-2).getOpcode()!=Opcode.MOVE_RESULT
                    || ((OneRegisterInstruction)ops.get(pos-2)).getRegisterA()!=13
                    || !call(ops.get(pos-3),Opcode.INVOKE_VIRTUAL,"Ljava/lang/Float;->floatValue()F",13)
                    || !call(ops.get(pos-6),Opcode.INVOKE_INTERFACE,"Ljava/util/Map$Entry;->getValue()Ljava/lang/Object;",13)
                    || !call(ops.get(pos-9),Opcode.INVOKE_INTERFACE,"Ljava/util/Map$Entry;->getKey()Ljava/lang/Object;",13)
                    || ops.get(pos-10).getOpcode()!=Opcode.SGET_OBJECT) return;
            Instruction12x neg = (Instruction12x)ops.get(pos-1);
            Instruction21c map = (Instruction21c)ops.get(pos-10);
            if (neg.getRegisterA()!=13 || neg.getRegisterB()!=13 || map.getRegisterA()!=0
                    || !(METRA+"->WIDGETS_LIFTED:Ljava/util/Map;").equals(map.getReference().toString())) return;
            code.addInstruction(pos, new BuilderInstruction35c(Opcode.INVOKE_STATIC,3,0,4,13,0,0,
                new ImmutableMethodReference(EXT,"reconcile",Arrays.asList("Ljava/util/Map;",VIEW,"F"),"V")));
            return;
        }
    }

    @Override public Unit invoke(BytecodePatchContext context) {
        if (finishing) {
            MutableClass other = context.mutableClassDefByOrNull(METRA);
            if (other != null) for (MutableMethod method : other.getMethods())
                if ((METRA+"->liftWidgetLayers(Ljava/util/List;ZII[IIILjava/util/List;I)V").equals(method.toString()))
                    metra(method.getImplementation());
            return Unit.INSTANCE;
        }
        if (!"com.zhiliaoapp.musically".equals(context.getPackageMetadata().getPackageName()) ||
                !"48.1.3".equals(context.getPackageMetadata().getVersionName()))
            throw new IllegalStateException("TikTok 48.1.3 required");
        MutableClass root = context.mutableClassDefBy(OVERLAY);
        if ("LX/04g3;".equals(root.getSuperclass())) for (MutableMethod method : root.getMethods()) {
            if ((OVERLAY+"->"+CTOR).equals(method.toString())) {
                bind(method.getImplementation());
                return Unit.INSTANCE;
            }
        }
        throw new IllegalStateException("TikTok feed layout missing");
    }
}
