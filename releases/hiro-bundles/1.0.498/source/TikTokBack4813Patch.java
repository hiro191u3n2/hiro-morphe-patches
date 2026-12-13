package app.hiro.oneback.patches;

import java.io.InputStream;
import java.util.*;
import java.util.function.Supplier;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import static app.hiro.oneback.patches.TikTokNativeContract.*;

/**
 * TikTok global 48.1.3 / 2024801030. The previous application's provider and
 * extension are unchanged. Reuse its Android dispatch handling; gate exit
 * only inside the audited 48.1.3 native Home decisions.
 */
public final class TikTokBack4813Patch {
    static final String PKG = "com.zhiliaoapp.musically", VERSION = "48.1.3";
    static final String NAME = "戻る1回で終了・履歴削除（TikTok 48.1.3）";
    static final String HELPER = "LX/04N1;", SAF = "LX/03A8;";
    static final String BASE = "Lcom/ss/android/ugc/aweme/homepage/TiktokBaseMainHelper;";
    static final String STRATEGY = "Lcom/ss/android/ugc/aweme/main/assems/BackRefreshStrategyAssem;";
    static final String ROOT = "Lcom/ss/android/ugc/aweme/main/MainRootFragment;";
    static final String ACTIVITY = OneBackPatch.ACTIVITY, RUNTIME = OneBackPatch.RUNTIME;
    static final String STRING = "Ljava/lang/String;", BUNDLE = "Landroid/os/Bundle;";
    static final String[][] METHODS = {
        {ASSEM,"M60","Landroid/os/Bundle;,Ljava/lang/String;","V","4f3b0364a7cbdccaf73f1882dbb9a0e1914f76186c5a7c605beb7fc8c3021832"},
        {ASSEM,"I51","","Ljava/lang/String;","d2eb92973e42ce7511d000c1a1b6cfa22a2835a0ec1fe20261564e30dbb434cf"},
        {ASSEM,"ka0","","Lcom/bytedance/hox/Hox;","2fe3edb18f4511510dbfe9b4b0bc6ffa28e69a182b1aa37c5a5c6369b8971682"},
        {ASSEM,"Qs","","Lcom/bytedance/hox/Hox;","562c27a504a9d0f763d857d9f05e191e726944aeabde267558eba03c3bd13213"},
        {HOX,"vb3","Ljava/lang/String;","Z","5133a859f446747da03e62170eb5e592b413e0bb8e4e33e3ba997aa7c32fb8e0"},
        {HOX,"ob3","Ljava/lang/String;,Z","Ljava/lang/String;","0c8ecc292a6f0706f8fbcfa8d2b3310da38ec25df289db0d5a26d72258cd4a80"},
        {HOX,"Fb3","Landroid/os/Bundle;,Ljava/lang/String;,Z","V","815cb1de4f182b88939b1a352b6fc264d81d81381d883b7816c518c09d46d33f"},
        {HOX,"nb3","LX/04Dx;","LX/04D2;","2b3df06496d173b6c8d43a5716436083974501c869670ef7f8daa16d3a92cdd0"},
        {STATE_BASE,"rb3","Ljava/lang/String;","Z","4a4a8ffa083c78db94e25ba4b74219d97443308fd6539056817b075124ccb24c"},
        {STATE_BASE,"hb3","","Ljava/lang/String;","3bf0bbbfb8b352c4d6ace6f11695caa1fc122b4213aea46b2e0d0eee72e6e773"},
        {STATE_BASE,"ib3","Ljava/lang/String;","Lcom/ss/android/ugc/aweme/base/ui/CommonPageFragment;","79decb7daa7df1bc23ee609151aba0917ab47090fdd2ed3a82090cad9bbfe2fc"},
        {STATE_BASE,"ob3","I","Ljava/lang/String;","8da981fb1b0d1736c4965c0bb486c78adb84edf58ba50e1260eace571c97a3c6"},
        {STATE_BASE,"qb3","Ljava/lang/String;","I","b0eee6a2351af42b0c9b5b31791acd66c60673c6806d85706ce06ba935fcd360"},
        {STATE_BASE,"jb3","I","Lcom/ss/android/ugc/aweme/base/ui/CommonPageFragment;","bcb36e03eada21e44134dec7e48194e8ca48b8bdade072886252e696d99b1f54"},
        {PAGE,"LJLJI","","Z","d9f3bc28bd409db361d2cff96da33e11195f919bc5619041ff5e468e540f7dd8"},
        {OUTER_ASSEM,"ol2","Ljava/lang/Boolean;,Z","Z","cf808ed1159f80a1f79a2ee112ac3292e74efbff0c650e1cc88a543853d1cf08"},
        {"LX/04m9;","LJ","Ljava/lang/Boolean;,Z","Z","7ef40783de52a2e686a10a220464842a17d69bcf64f83761d27e740915c3c075"},
        {PAGER_ITEM,"isRealBridgeSet","","Z","af321996ffe7ab7834c3f9bf6ec4d837dbca39751de60e18ce618162618b9ec8"},
        {PAGER_ITEM,"getValue","","Ljava/lang/Integer;","29e8857e4fdc8d0e4ddb68f0bcf3bc79b061e81b7220faa0ec72f25a752bde89"},
        {PAGER_ITEM,"setValue","I","V","2d6eb41bff3874b818b822aed4757dbfc0d1b329d9aa96227ab6fd072d2e8edc"},
        {MAIN,"getAbility","Ljava/lang/Class;","Ljava/lang/Object;","126e31ddb526c33c149dcbd899805f4284524779e556aeaa92767a5990105939"},
        {ROOT,"onKeyDown","I,Landroid/view/KeyEvent;","Ljava/lang/Boolean;","39c78c621280785cff63b2f36a0e01e65890e928bb27d4b88e4fef9d3bcf40b6"},
        {ROOT,"onKeyBack","","V","2569a2f78b781cf966c51c1fbbbd3ee6721542133f133ba30a1e756177268df0"},
        {"Lcom/ss/android/ugc/aweme/main/MainRootFragmentBase;","onBackPressed","","Z","9bc06eaf93a5ada247abe43156a4ab7c438e2926bf3026a7499475ebd17e431f"},
        {SAF,"onBackPressed","","V","815e3520fc1a248894c92c0a38993b77ba80548178dec2097308142144517d7a"},
        {HELPER,"onBackPressed","","Z","d278691ad5334b96fb158afe997aaf1847cc4205a790c88cffc66d5a67304ca6"},
        {STRATEGY,"onBackPress","","V","32ac5e5453009b4983b4a497be5ae86bd317c9ca88da755cd69f63846435dbed"},
    };
    private static final List<Compatibility> TARGET = Collections.singletonList(new Compatibility(
        PKG, "TikTok", null, null, (Integer)null, null,
        Collections.singletonList(new AppTarget(VERSION, null, false, 23, null)), FormFactor.MOBILE));

    static void check(boolean valid, String message) {
        if (!valid) throw new IllegalStateException("TikTok 48.1.3 OneBack: " + message);
    }

    static void target(String id, String version) {
        check(PKG.equals(id) && VERSION.equals(version), "expected original global 48.1.3");
    }

    private static final ResourcePatch MANIFEST = new ResourcePatch(null, null, false, TARGET,
        Collections.emptySet(), Collections.emptySet(), new Function1<ResourcePatchContext,Unit>() {
            public Unit invoke(ResourcePatchContext context) {
                target(context.getPackageMetadata().getPackageName(), context.getPackageMetadata().getVersionName());
                try (app.morphe.patcher.util.Document doc = context.document("AndroidManifest.xml")) {
                    OneBackPatch.patchManifest(doc, PKG);
                }
                return Unit.INSTANCE;
            }
        }, null, null, null);

    private static final class RuntimeProvider implements Supplier<Iterable<Supplier<InputStream>>> {
        public Iterable<Supplier<InputStream>> get() {
            return Collections.singletonList(new Supplier<InputStream>() {
                public InputStream get() {
                    InputStream dex = TikTokBack4813Patch.class.getResourceAsStream("/extensions/oneback_tiktok4813.mpe");
                    check(dex != null, "missing OneBack extension");
                    return dex;
                }
            });
        }
    }

    public static final BytecodePatch PATCH = new BytecodePatch(NAME,
        "ホームの動画で戻ると、TikTokを終了し、最近使ったアプリから削除します。コメント欄やプロフィールを閉じた操作では終了しません。",
        true, TARGET, Collections.singleton(MANIFEST), Collections.emptySet(),
        Collections.singletonList(new RuntimeProvider()), new Function1<BytecodePatchContext,Unit>() {
            public Unit invoke(final BytecodePatchContext context) {
                target(context.getPackageMetadata().getPackageName(), context.getPackageMetadata().getVersionName());
                final Map<String,ClassDef> all = new LinkedHashMap<>();
                context.classDefForEach(new Function1<ClassDef,Unit>() {
                    public Unit invoke(ClassDef value) {
                        all.put(value.getType(), OneBackPatch.snapshotIncomingClass(value));
                        return Unit.INSTANCE;
                    }
                });
                Map<String,Integer> counts = apply(all, new OneBackPatch.Editor() {
                    public MutableClass mutable(String type) { return context.mutableClassDefBy(type); }
                });
                System.out.println("TikTok 48.1.3 OneBack: " + counts);
                return Unit.INSTANCE;
            }
        }, null, null, null);

    private static void field(ClassDef owner, String name, String type) {
        if (owner!=null) for (Field f : owner.getFields())
            if (name.equals(f.getName()) && type.equals(f.getType()) && (f.getAccessFlags()&9)==1) return;
        throw new IllegalStateException("Missing TikTok public field " + name);
    }
    private static void api(Map<String,ClassDef> all, String owner, String name, String args, String out) {
        Method m = method(all.get(owner), name, args, out);
        check(m!=null && (m.getAccessFlags()&9)==1, "missing instance method " + owner + "->" + name);
    }
    // Metra 0.11.0 Feed tab navigation inserts BackExit and StartPage calls.
    // Match the complete pair to avoid applying the shifted layout to partial edits.
    private static final String METRA_HELPER = "054834b28d0728f7bba5c4618155387b33dc780d8d574955d64eb4c54ce15efa";
    private static final String METRA_STRATEGY = "030c056f1d6cb99408c14537e36ae3dcc461739a5faafcb6c569094056560ed3";
    static boolean verify(Map<String,ClassDef> all) {
        for (String type : new String[]{MAIN, ASSEM, HOX, STATE, STATE_BASE, PAGE, OUTER_ASSEM, PAGER_ITEM}) {
            ClassDef c = all.get(type);
            check(c!=null && (c.getAccessFlags()&0x201)==1, "class absent " + type);
        }
        for (String type : new String[]{ABILITY, OUTER}) {
            ClassDef c = all.get(type);
            check(c!=null && (c.getAccessFlags()&0x201)==0x201, "interface absent " + type);
        }
        check(all.get(ASSEM).getInterfaces().contains(ABILITY) && all.get(OUTER_ASSEM).getInterfaces().contains(OUTER),
              "native tab/pager ABI");
        check(STATE_BASE.equals(all.get(STATE).getSuperclass()), "outer state hierarchy");
        field(all.get(MAIN), "communication_gen_field_com_bytedance_tiktok_homepage_mainfragment_HomeTabAbility", ABILITY);
        field(all.get(MAIN), "communication_gen_field_com_ss_android_ugc_aweme_base_HomePageViewPagerAbility", OUTER);
        field(all.get(MAIN), "stateManager", STATE);
        field(all.get(BASE), "LIZ", ACTIVITY);
        api(all, ABILITY, "M60", BUNDLE+","+STRING, "V");
        api(all, ABILITY, "I51", "", STRING);
        api(all, ABILITY, "ka0", "", HOX);
        api(all, OUTER, "ol2", "Ljava/lang/Boolean;,Z", "Z");
        boolean backExit = false, startPage = false;
        for (String[] r : METHODS) {
            Method m = method(all.get(r[0]),r[1],r[2],r[3]);
            String hash = m == null ? null : digest(m);
            if (r[4].equals(hash)) continue;
            if (HELPER.equals(r[0]) && "onBackPressed".equals(r[1]) && METRA_HELPER.equals(hash))
                backExit = true;
            else if (STRATEGY.equals(r[0]) && "onBackPress".equals(r[1]) && METRA_STRATEGY.equals(hash))
                startPage = true;
            else check(false, "native code changed " + r[0] + "->" + r[1]);
        }
        check(backExit == startPage, "incomplete Feed tab navigation edits");
        return startPage;
    }
    private static BuilderInstruction35c call(String name, int arg, String result) {
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,arg,0,0,0,0,
            new ImmutableMethodReference(RUNTIME,name,Collections.singletonList(ACTIVITY),result));
    }
    static Map<String,Integer> apply(Map<String,ClassDef> all, OneBackPatch.Editor editor) {
        boolean feedNavigation = verify(all);
        Map<String,Integer> counts = OneBackPatch.applyAll(PKG,all,editor);
        MutableMethod helper = (MutableMethod)method(editor.mutable(HELPER),"onBackPressed","","Z");
        MutableMethod strategy = (MutableMethod)method(editor.mutable(STRATEGY),"onBackPress","","V");
        check(digest(helper).equals(digest(method(all.get(HELPER),"onBackPressed","","Z")))
           && digest(strategy).equals(digest(method(all.get(STRATEGY),"onBackPress","","V"))), "overlapping Back edits");
        // InterceptHomeBackPressService and CommentService.LLIIII have already
        // had first refusal. v5 is the helper, v14 is zero on all incoming paths.
        // Skip the double-Back timer only for an active native Back session.
        MutableMethodImplementation code = helper.getImplementation();
        code.addInstruction(25,new BuilderInstruction22c(Opcode.IGET_OBJECT,0,5,
            new ImmutableFieldReference(BASE,"LIZ",ACTIVITY)));
        code.addInstruction(26,call("skipTikTokDoubleBack",0,"Z"));
        code.addInstruction(27,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        code.addInstruction(28,new BuilderInstruction10x(Opcode.NOP));
        code.addInstruction(29,new BuilderInstruction11x(Opcode.RETURN,14));
        code.replaceInstruction(28,new BuilderInstruction21t(Opcode.IF_EQZ,0,code.newLabelForIndex(30)));

        // StartPage inserts three instructions before cleanup and both tutorial
        // guards, then two after the exit decision. Keep all five calls/results.
        int shift = feedNavigation ? 3 : 0;
        int decision = 46 + shift;
        int cleanup = 27 + shift;
        code = strategy.getImplementation();
        code.addInstruction(decision,call("tryTikTokRootBack",4,"Z"));
        code.addInstruction(decision+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        code.addInstruction(decision+2,new BuilderInstruction21t(Opcode.IF_NEZ,0,code.newLabelForIndex(cleanup)));
        for (int i : new int[]{41+shift,44+shift}) {
            Instruction branch = code.getInstructions().get(i);
            check(branch.getOpcode()==Opcode.IF_EQZ && ((OneRegisterInstruction)branch).getRegisterA()==0,
                "unexpected tutorial guard");
            code.replaceInstruction(i,new BuilderInstruction21t(Opcode.IF_EQZ,0,code.newLabelForIndex(decision)));
        }

        // Tag the exact SAF entry so the AndroidX fallback can re-enter once.
        code = ((MutableMethod)method(editor.mutable(SAF),"onBackPressed","","V")).getImplementation();
        int changed = 0;
        for (int i=0; i<code.getInstructions().size(); i++) {
            Instruction insn = code.getInstructions().get(i);
            if (!(insn instanceof ReferenceInstruction)) continue;
            Reference ref = ((ReferenceInstruction)insn).getReference();
            if (!(RUNTIME+"->enterBack("+ACTIVITY+")V").equals(ref.toString())) continue;
            check(insn.getOpcode()==Opcode.INVOKE_STATIC && ((FiveRegisterInstruction)insn).getRegisterCount()==1,
                "unexpected SAF entry");
            code.replaceInstruction(i,call("enterTikTokBack",((FiveRegisterInstruction)insn).getRegisterC(),"V"));
            changed++;
        }
        check(changed==1, "missing or duplicate SAF entry");
        counts.put("tiktok_4813_native_back_gates", 3);
        return counts;
    }
}
