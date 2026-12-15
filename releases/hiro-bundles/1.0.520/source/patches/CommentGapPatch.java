package app.hiro.tiktokcomments4813.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;
import java.io.InputStream;
import java.util.function.Supplier;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

public final class CommentGapPatch implements Function1<BytecodePatchContext,Unit>, Supplier<InputStream> {
    private static final String DIR="Lcom/ss/android/ugc/aweme/comment/keyboard/keyboardv2/refactor/";
    private static final String VIEW="Landroid/view/View;";
    private static final String EXT="Lapp/hiro/tiktokcomments4813/runtime/CommentGap;";
    public static final BytecodePatch FIX=make();

    private static BytecodePatch make() {
        Compatibility app=new Compatibility("com.zhiliaoapp.musically","TikTok",null,null,(Integer)null,null,
            Collections.singletonList(new AppTarget("48.1.3",null,false,23,null)), FormFactor.MOBILE);
        return new BytecodePatch("コメント入力欄の下の余白を修正（TikTok 48.1.3）",
            "縦画面でコメント欄を開いたときに入力欄の下に大きな空白が残る場合、一覧を広げて入力欄を下げます。Android 11以降で動作し、キーボード表示中は補正しません。",
            true,Collections.singletonList(app),Collections.emptySet(),Collections.emptySet(),
            Collections.singletonList(new Extension()),new CommentGapPatch(),null,null,null);
    }
    public static final class Extension implements Supplier<Iterable<Supplier<InputStream>>> {
        @Override public Iterable<Supplier<InputStream>> get() {
            return Collections.<Supplier<InputStream>>singletonList(new CommentGapPatch());
        }
    }
    @Override public InputStream get() {
        InputStream stream=CommentGapPatch.class.getResourceAsStream("/extensions/hiro_tiktok4813_comment_gap.mpe");
        if (stream==null) throw new IllegalStateException("Missing comment layout extension");
        return stream;
    }

    @Override public Unit invoke(BytecodePatchContext c) {
        if (!"com.zhiliaoapp.musically".equals(c.getPackageMetadata().getPackageName())
                || !"48.1.3".equals(c.getPackageMetadata().getVersionName()))
            throw new IllegalStateException("Global TikTok 48.1.3 required");
        String cls=DIR+"CommentPanelFakeInput;";
        if (!c.classDefBy(cls).getSuperclass().equals(DIR+"BaseFakeInput;"))
            throw new IllegalStateException("Unexpected comment input base");
        MutableMethod target=null;
        for (MutableMethod m:c.mutableClassDefBy(cls).getMethods()) {
            if (m.toString().equals(cls+"->onViewCreated("+VIEW+")V")) target=m;
        }
        if (target==null || target.getImplementation()==null) throw new IllegalStateException("Comment panel input setup missing");
        List<? extends Instruction> code=target.getImplementation().getInstructions();
        int at=-1, reg=-1;
        boolean id=false;
        for (int i=0;i<code.size();i++) {
            Instruction ins=code.get(i);
            if (ins instanceof NarrowLiteralInstruction && ((NarrowLiteralInstruction)ins).getNarrowLiteral()==0x7f0a3cc3) id=true;
            if (!(ins instanceof ReferenceInstruction)) continue;
            String ref=((ReferenceInstruction)ins).getReference().toString();
            if (ref.startsWith(EXT)) throw new IllegalStateException("Comment patch already applied");
            if (ref.equals(DIR+"BaseFakeInput;->onViewCreated("+VIEW+")V") && ins.getOpcode()==Opcode.INVOKE_SUPER) {
                FiveRegisterInstruction call=(FiveRegisterInstruction)ins;
                if (at!=-1 || call.getRegisterCount()!=2) throw new IllegalStateException("Ambiguous input initialization");
                at=i+1;
                reg=call.getRegisterD();
            }
        }
        if (!id || at<0 || reg<0) throw new IllegalStateException("Unexpected 48.1.3 input view setup");
        ImmutableMethodReference bind=new ImmutableMethodReference(EXT,"bind",Collections.singletonList(VIEW),"V");
        target.getImplementation().addInstruction(at,new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,reg,1,bind));
        return Unit.INSTANCE;
    }
}
