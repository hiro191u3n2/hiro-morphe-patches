package app.hiro.newx.video;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import kotlin.Unit;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;

/** Use NewX's native FromId post destination for the two first-video deep link handlers. */
final class Video1248 {
    static final String VERSION = "12.48.1-prod.01";
    static final String ROUTE = "Lcom/x/deeplink/route/b;";
    static final String DETAIL = "Lcom/x/navigation/dn;";
    static final String ACTION = "Lcom/x/navigation/jn;";
    static final String LIST = "Ljava/util/List;";
    static final String NAME = "NewX: 動画リンクで元の投稿を開く";
    static final ImmutableMethodReference CONSTRUCTOR = new ImmutableMethodReference(
        DETAIL, "<init>", Arrays.asList("J", "Z", ACTION, "Ljava/lang/String;", "Z", "I"), "V");
    static final ImmutableMethodReference LIST_OF = new ImmutableMethodReference(
        "Lkotlin/collections/CollectionsKt;", "listOf", Collections.singletonList("Ljava/lang/Object;"), LIST);

    static void require(boolean value,String message) {
        if (!value) throw new IllegalStateException(NAME + " / " + message);
    }

    static String ref(Instruction insn) {
        return insn instanceof ReferenceInstruction ? ((ReferenceInstruction)insn).getReference().toString() : "";
    }

    static MutableMethod method(BytecodePatchContext context,String owner,String name,String... params) {
        for (MutableMethod method : context.mutableClassDefBy(owner).getMethods()) {
            if (name.equals(method.getName()) && LIST.equals(method.getReturnType())
                    && Arrays.asList(params).equals(method.getParameterTypes()) && method.getImplementation()!=null)
                return method;
        }
        throw new IllegalStateException("Expected shared-video handler: " + owner + "->" + name);
    }

    // Locate the parsed postId within the video branch of the multiplexed callback.
    static int insertion(MutableMethod method, String unbox) {
        List<? extends Instruction> code = method.getImplementation().getInstructions();
        int found = -1;
        for (int i=0;i+2<code.size();i++) {
            if (!ref(code.get(i)).equals("postId")) continue;
            for (int j=i+1;j<Math.min(i+22,code.size()-1);j++) {
                if (!ref(code.get(j)).equals(unbox) || code.get(j+1).getOpcode()!=Opcode.MOVE_RESULT_WIDE) continue;
                boolean video=false, parsed=false;
                for (int k=i;k<j;k++)
                    if (ref(code.get(k)).equals("Lkotlin/text/j;->D(ILjava/lang/String;)Ljava/lang/Long;")) parsed=true;
                for (int k=j+2;k<Math.min(j+120,code.size());k++) {
                    if (ref(code.get(k)).equals("video_deeplink")) {video=true;break;}
                    if (code.get(k).getOpcode()==Opcode.RETURN_OBJECT) break;
                }
                if (parsed && video) {
                    require(found==-1,"ambiguous video postId");
                    found=j+2;
                }
            }
        }
        require(found>=2,"video postId lookup changed");
        return found;
    }

    static void routeToPost(MutableMethod method,int offset) {
        int postId=((OneRegisterInstruction)method.getImplementation().getInstructions().get(offset-1)).getRegisterA();
        // Save both words before reusing v0-v5 for the native constructor's six register slots.
        List<BuilderInstruction> body=Arrays.asList(
            new BuilderInstruction22x(Opcode.MOVE_WIDE_FROM16,1,postId),
            new BuilderInstruction21c(Opcode.NEW_INSTANCE,0,new ImmutableTypeReference(DETAIL)),
            new BuilderInstruction11n(Opcode.CONST_4,3,0),
            new BuilderInstruction11n(Opcode.CONST_4,4,0),
            new BuilderInstruction11n(Opcode.CONST_4,5,0),
            new BuilderInstruction11n(Opcode.CONST_4,6,0),
            new BuilderInstruction21s(Opcode.CONST_16,7,28),
            new BuilderInstruction3rc(Opcode.INVOKE_DIRECT_RANGE,0,8,CONSTRUCTOR),
            new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,0,0,0,0,0,LIST_OF),
            new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,0),
            new BuilderInstruction11x(Opcode.RETURN_OBJECT,0));
        for (BuilderInstruction instruction:body) method.getImplementation().addInstruction(offset++,instruction);
    }

    static Unit apply(BytecodePatchContext context) {
        require(VERSION.equals(context.getPackageMetadata().getVersionName())
            && "com.twitter.android".equals(context.getPackageMetadata().getPackageName()),"X 12.48.1 required");
        boolean ctor=false;
        for (Method m:context.classDefBy(DETAIL).getDirectMethods()) if (CONSTRUCTOR.equals(m)) ctor=true;
        require(ctor,"post detail constructor changed");
        app.hiro.x1246.Port.checked(context.mutableClassDefBy(DETAIL), "<init>",
            "29bb4eaea739cfe8b147bf98461343eb5a0f79c7af148ab8c95eaf0ca3a0ced0");
        MutableMethod tab=method(context,"Lcom/x/video/tab/deeplink/c;","d",ROUTE,"Landroid/net/Uri;");
        MutableMethod detail=method(context,"Lcom/x/calling/deeplink/a;","a",ROUTE);
        require("0d0caae1debd78c4f1b3900cf0e29a84a9ccf971aa8e7b3ad3de6911b167c226".equals(
            app.hiro.newxui.patches.ChatRecommendationsHook.fingerprint(app.hiro.newxui.patches.ChatRecommendationsHook.code(tab))), "video tab boundary changed");
        require("9ea9825fc39a3f1806228d8ed1041e3e1551ee9455fb9bdd9c8b70e460ca97ab".equals(
            app.hiro.newxui.patches.ChatRecommendationsHook.fingerprint(app.hiro.newxui.patches.ChatRecommendationsHook.code(detail))), "video detail boundary changed");
        int tabAt=insertion(tab,"Ljava/lang/Long;->longValue()J");
        int detailAt=insertion(detail,"Ljava/lang/Number;->longValue()J");
        routeToPost(tab,tabAt);
        routeToPost(detail,detailAt);
        return Unit.INSTANCE;
    }
}
