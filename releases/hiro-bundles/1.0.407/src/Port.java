package app.hiro.x1246;

import java.util.*;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.*;
import app.hiro.newxui.patches.ChatRecommendationsHook;
import app.hiro.newx.patches.NewXKeepCategoriesPatch;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import kotlin.Unit;

public final class Port {
    private static final String OLD = "12.43.0-prod.01", NEW = "12.46.1-prod.01";
    public static boolean supports(String version) { return OLD.equals(version) || NEW.equals(version); }
    public static boolean isNew() { return NEW.equals(PatchFunctionsKt.getPackageMetadata().getVersionName()); }
    public static String extension(String name) {
        return "/extensions/" + name + (isNew() ? "_1246.mpe" : ".mpe");
    }
    public static List<AppTarget> targets(boolean withCode) {
        Map<SupportedAbi,Integer> codes = new EnumMap<>(SupportedAbi.class);
        if (withCode) {
            codes.put(SupportedAbi.ARM64_V8A,312461001);
            codes.put(SupportedAbi.ARMEABI_V7A,312461001);
        }
        return Arrays.asList(new AppTarget(NEW,codes,false,null,null),new AppTarget(OLD,
            withCode ? Collections.singletonMap(SupportedAbi.ARM64_V8A,312430001) : Collections.emptyMap(),false,null,null));
    }
    public static MutableMethod checked(MutableClass cls,String name,String digest) {
        for (MutableMethod m : cls.getMethods()) {
            if (name.equals(m.getName()) && m.getImplementation()!=null &&
                    digest.equals(ChatRecommendationsHook.fingerprint(ChatRecommendationsHook.code(m)))) return m;
        }
        throw new IllegalStateException("X 12.46.1の対象処理が一致しません: "+cls.getType()+"->"+name);
    }
    public static Unit categories(BytecodePatchContext c) {
        MutableClass timeline=c.mutableClassDefBy("Lcom/x/home/foryou/w;");
        MutableMethod startup=checked(timeline,"<init>","82027aa37060fd2e09ebee3129e4c91bc2f42fd4bc5623b6c37897117ac8e3e3");
        MutableMethod read=checked(c.mutableClassDefBy("Lcom/x/repositories/home/k;"),"a","d764940da8a263768b4502a1dfabde5439ce7ed896a44aa0e448a0ce91f0e068");
        checked(timeline,"W","7539cf6ca4b8d3edb2c56147cd7217b946f80c6bf0d177bf0afd739160f6499d");
        checked(c.mutableClassDefBy("Lcom/x/http/n;"),"a","ad737241d2ee16acafeebdfc2022db90513aaf8cc4b8a033dfc47add3e8b7ea6");
        // X's own apply and manual clear paths remain reachable.
        NewXKeepCategoriesPatch.nop(startup,237,3);
        NewXKeepCategoriesPatch.nop(read,18,2);
        return Unit.INSTANCE;
    }
    public static Unit back(BytecodePatchContext c) {
        String activity="Lcom/x/android/main/MainActivity;";
        MutableMethod create=checked(c.mutableClassDefBy(activity),"onCreate","3e4bb8d5ff03f2554b40ad08c07ce6bef93e9688438d6a172d4efda277adbbd4");
        // Install the fallback before the composables register their own navigation handlers.
        create.getImplementation().addInstruction(48,new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,13,0,0,0,0,
            new ImmutableMethodReference("Lapp/hiro/newx/back/RootExit1246;","install",Collections.singletonList(activity),"V")));
        return Unit.INSTANCE;
    }
}
