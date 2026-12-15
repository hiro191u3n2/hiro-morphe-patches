package app.hiro.knot.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.Label;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;
import java.io.InputStream;
import kotlin.Unit;

public final class RecallPatch {
    public static final String NAME = "送信取消の赤色表示と自分の取消メッセージの非表示";
    private static final String KNOT = "Lapp/zipper/knot/";
    private static final String OPT = KNOT+"RecallOptions;";
    private static final String STR = "Ljava/lang/String;";
    private static final String CTX = "Landroid/content/Context;";
    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "相手が送信を取り消した吹き出しの赤色表示と、自分の「通知なしで送信取消」だけをLINE標準の処理で消す機能を、Knotの設定で個別に切り替えられます。",
        true, builder -> {
            builder.compatibleWith(new Compatibility("app.zipper.knot","Knot",null,ApkFileType.APK,"#232323",null,
                Arrays.asList(new AppTarget("3.3.0",Collections.emptyMap(),false,null,null),
                              new AppTarget("3.2.0",Collections.emptyMap(),false,null,null)),FormFactor.MOBILE));
            builder.dependsOn(BadgeSupport.SHARED);
            builder.extendWith(() -> {
                InputStream in = RecallPatch.class.getResourceAsStream("/extensions/knot_recall.mpe");
                if (in == null) throw new IllegalStateException("Missing Knot recall extension");
                return in;
            });
            builder.execute(context -> {
                String version=context.getPackageMetadata().getVersionName();
                if (!"app.zipper.knot".equals(context.getPackageMetadata().getPackageName())
                        || !("3.3.0".equals(version) || "3.2.0".equals(version)))
                    throw new IllegalStateException("Knot 3.3.0 / 3.2.0 が必要です");
                registerSettings(context);
                RecallInjection.apply(context);
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private static MutableMethodImplementation body(BytecodePatchContext context, String type, String signature) {
        String full = KNOT+type+";->"+signature;
        for (MutableMethod m : context.mutableClassDefBy(KNOT+type+";").getMethods()) {
            if (m.toString().equals(full) && m.getImplementation()!=null) {
                for (Instruction ins : m.getImplementation().getInstructions())
                    if (ins instanceof ReferenceInstruction && ((ReferenceInstruction)ins).getReference().toString().startsWith(OPT))
                        throw new IllegalStateException("Knot: このパッチは適用済みです");
                return m.getImplementation();
            }
        }
        throw new IllegalStateException("Knot: missing "+full);
    }
    private static int find(MutableMethodImplementation b, String signature) {
        int index=-1, at=0;
        for (Instruction i : b.getInstructions()) {
            if (i instanceof ReferenceInstruction && signature.equals(((ReferenceInstruction)i).getReference().toString())) {
                if (index>=0) throw new IllegalStateException("Knot: duplicate "+signature);
                index=at;
            }
            at++;
        }
        if (index<0) throw new IllegalStateException("Knot: missing "+signature);
        return index;
    }
    private static BuilderInstruction35c call(String name,String arg,String result,int reg) {
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,reg,0,0,0,0,
            new ImmutableMethodReference(OPT,name,Collections.singletonList(arg),result));
    }

    private static void registerSettings(BytecodePatchContext c) {
        MutableMethodImplementation config=body(c,"KnotConfig","<init>()V");
        int at=find(config,"Ljava/util/List;->toArray([Ljava/lang/Object;)[Ljava/lang/Object;");
        int list=((FiveRegisterInstruction)config.getInstructions().get(at)).getRegisterC();
        config.addInstruction(at,call("register","Ljava/util/List;","V",list));

        // Only consume our own negative IDs. Other providers' resources must still resolve.
        MutableMethodImplementation text=body(c,"utils/ModuleResources","get(I)"+STR);
        if (text.getRegisterCount()!=3) throw new IllegalStateException("Knot resource layout changed");
        Label original=text.newLabelForIndex(0);
        text.addInstruction(0,new BuilderInstruction21t(Opcode.IF_GEZ,2,original));
        text.addInstruction(1,call("customText","I",STR,2));
        text.addInstruction(2,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,0));
        text.addInstruction(3,new BuilderInstruction21t(Opcode.IF_EQZ,0,original));
        text.addInstruction(4,new BuilderInstruction11x(Opcode.RETURN_OBJECT,0));

        // The Context register is reused for KnotConfig before SettingsStore.load.
        MutableMethodImplementation init=body(c,"Main","initializeModule("+CTX+KNOT+"LoadParam;)V");
        int set=find(init,KNOT+"SettingsStore;->setContext("+CTX+")V");
        int ctx=((FiveRegisterInstruction)init.getInstructions().get(set)).getRegisterC();
        if (ctx!=init.getRegisterCount()-2) throw new IllegalStateException("Knot context register changed");
        init.addInstruction(set+1, call("install",CTX,"V",ctx));

        // The shared badge has an explicit allowlist. Extend it only in this patched APK.
        MutableMethodImplementation badge=body(c,"ui/settings/HiroBadge","owned("+STR+")Z");
        if (badge.getRegisterCount()!=4) throw new IllegalStateException("Knot badge layout changed");
        Label existing=badge.newLabelForIndex(0);
        badge.addInstruction(0,call("owns",STR,"Z",3));
        badge.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        badge.addInstruction(2,new BuilderInstruction21t(Opcode.IF_EQZ,0,existing));
        badge.addInstruction(3,new BuilderInstruction11x(Opcode.RETURN,0));
    }
}
