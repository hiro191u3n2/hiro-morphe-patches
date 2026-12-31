package app.hiro.knot.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.Collections;
import java.util.Objects;
import kotlin.Unit;

public final class PureBlackPatch {
    public static final String NAME = "LINEのピュアブラック背景を補正";
    private static final String ROOT = "Lapp/zipper/knot/";
    private static final String OPT = "Lapp/zipper/knot/hooks/PureBlack;";
    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "LINE 26.20.0で設定画面やトーク一覧などに残る暗い灰色の背景を黒にします。Knotの「AMOLEDテーマを適用する」と連動します。切り替え後はLINEを再起動してください。",
        true, p -> {
            p.compatibleWith(new Compatibility("app.zipper.knot","Knot",null,ApkFileType.APK,"#232323",null,
                Collections.singletonList(new AppTarget("3.4.0-beta4",Collections.emptyMap(),false,null,null)),FormFactor.MOBILE));
            p.extendWith(() -> Objects.requireNonNull(PureBlackPatch.class.getResourceAsStream("/extensions/knot_pure_black.mpe")));
            p.execute(ctx -> {
                if (!"30400".equals(ctx.getPackageMetadata().getVersionCode())
                        || !"app.zipper.knot".equals(ctx.getPackageMetadata().getPackageName())
                        || !"3.4.0-beta4".equals(ctx.getPackageMetadata().getVersionName())) throw incompatible();

                String owner="hooks/AmoledThemeHook";
                MutableMethodImplementation start=body(ctx,owner,"hook("+ROOT+"KnotConfig;"+ROOT+"LoadParam;)V");
                if(index(start,ROOT+"hooks/AmoledThemeBundle;->load()V")!=0) throw incompatible();
                start.addInstruction(0,call("install",ROOT+"LoadParam;","V",start.getRegisterCount()-1));

                // Convert only the local lookup argument. The file open hook retains its original String or File.
                MutableMethodImplementation mapping=body(ctx,owner,"mapToBundle(Ljava/lang/Object;)Ljava/io/File;");
                int value=mapping.getRegisterCount()-1;
                mapping.addInstruction(0,call("normalize","Ljava/lang/Object;","Ljava/lang/Object;",value));
                mapping.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,value));

                MutableMethodImplementation resolve=body(ctx,owner,"resolve(Landroid/content/res/Resources;I)Ljava/lang/Integer;");
                var ins=resolve.getInstructions();
                if(resolve.getRegisterCount()!=6 || ins.get(0).getOpcode()!=Opcode.USHR_INT_LIT8 ||
                   ins.get(1).getOpcode()!=Opcode.CONST_16 || ((NarrowLiteralInstruction)ins.get(1)).getNarrowLiteral()!=127 ||
                   ((OneRegisterInstruction)ins.get(1)).getRegisterA()!=1 ||
                   ins.get(2).getOpcode()!=Opcode.CONST_4 || ins.get(3).getOpcode()!=Opcode.IF_EQ ||
                   ins.get(4).getOpcode()!=Opcode.RETURN_OBJECT) throw incompatible();
                BuilderInstruction22t check=(BuilderInstruction22t)ins.get(3);
                if(check.getRegisterA()!=0 || check.getRegisterB()!=1) throw incompatible();
                // Framework colors never participate. Preserve the existing lookup, names and per-ID cache.
                resolve.replaceInstruction(1,new BuilderInstruction21s(Opcode.CONST_16,1,1));
                resolve.replaceInstruction(3,new BuilderInstruction22t(Opcode.IF_NE,0,1,check.getTarget()));

                // Allow another explicit config load to find a previously unavailable pointer.
                // Do not read storage from any of the view or resource hooks.
                String store=ROOT+"SettingsStore;";
                var ensure=body(ctx,"SettingsStore","ensureTreeUri()Landroid/net/Uri;");
                if(!ref(ensure.getInstructions().get(0)).equals(store+"->cachedTreeUri:Landroid/net/Uri;")
                    ||!ref(ensure.getInstructions().get(2)).equals(store+"->pointerChecked:Z"))throw incompatible();
                var load=body(ctx,"SettingsStore","load("+ROOT+"KnotConfig;)V");
                if(load.getRegisterCount()!=9)throw incompatible();
                Label original=load.newLabelForIndex(0);
                load.addInstruction(0,new BuilderInstruction21c(Opcode.SGET_OBJECT,0,new com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference(store,"cachedTreeUri","Landroid/net/Uri;")));
                load.addInstruction(1,new BuilderInstruction21t(Opcode.IF_NEZ,0,original));
                load.addInstruction(2,new BuilderInstruction11n(Opcode.CONST_4,0,0));
                load.addInstruction(3,new BuilderInstruction21c(Opcode.SPUT_BOOLEAN,0,new com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference(store,"pointerChecked","Z")));
                return Unit.INSTANCE;
            });
            return Unit.INSTANCE;
        });

    private static IllegalStateException incompatible() {
        return new IllegalStateException("未改造のKnot 3.4.0-beta4が必要です");
    }
    private static MutableMethodImplementation body(BytecodePatchContext ctx,String owner,String signature) {
        String type=ROOT+owner+";";
        for (MutableMethod m:ctx.mutableClassDefBy(type).getMethods()) {
            if (!m.toString().equals(type+"->"+signature)) continue;
            MutableMethodImplementation b=m.getImplementation();
            if (b==null) throw incompatible();
            for (Instruction ins:b.getInstructions()) if (ref(ins).startsWith(OPT)) throw incompatible();
            return b;
        }
        throw incompatible();
    }
    private static String ref(Instruction ins) {
        return ins instanceof ReferenceInstruction ? ((ReferenceInstruction)ins).getReference().toString() : "";
    }
    private static int index(MutableMethodImplementation body, String target) {
        int found=-1, i=0;
        for (Instruction ins:body.getInstructions()) {
            if (target.equals(ref(ins))) {
                if(found!=-1) throw incompatible();
                found=i;
            }
            i++;
        }
        if(found<0) throw incompatible();
        return found;
    }
    private static BuilderInstruction35c call(String name,String arg,String ret,int reg) {
        if (reg<0 || reg>15) throw incompatible();
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,reg,0,0,0,0,
            new ImmutableMethodReference(OPT,name,Collections.singletonList(arg),ret));
    }
}
