package app.hiro.berry.patches;

import app.morphe.patcher.extensions.InstructionExtensions;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.*;
import app.morphe.patcher.util.smali.ExternalLabel;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.formatter.DexFormatter;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import java.util.*;
import kotlin.Unit;

/** Handle system and in-browser Back in the verified 3.84.37 callbacks. */
public final class StartPageBackPatch {
    public static final String NAME = "余分なスタートページを飛ばして戻る1回で終了";
    private static final String ACT = "Ljp/ejimax/berrybrowser/browser_impl/BrowserActivity;";
    private static final String METHOD = "hiroBackAction";
    private static final String CALL = "Lp80;->" + METHOD + "(" + ACT + "Lw2;)Lw2;";
    private static final String HISTORY = "Lhiro/berry/StartPageHistory;";
    private static final InstructionExtensions I = InstructionExtensions.INSTANCE;
    private static final String ERROR = "Berry Browser 3.84.37の戻る操作を特定できません。未改造のアプリを選んでください。";

    public static final BytecodePatch PATCH = PatchKt.bytecodePatch(NAME,
        "戻るボタンとブラウザ内のスワイプで、余分なスタートページや空白ページを飛ばします。前のサイトがあればそこに戻り、戻り先がなければ標準の終了処理を呼びます。終了時のデータ削除設定も適用されます。",
        true, builder -> {
            builder.compatibleWith(new Compatibility("jp.ejimax.berrybrowser", "Berry Browser", "3.84.37",
                    null, Integer.valueOf(6770852), null, Collections.singletonList(new AppTarget("3.84.37", Collections.emptyMap(), false, 32, null)), FormFactor.MOBILE));
            builder.extendWith(() -> BerryProfiles.extension(StartPageBackPatch.class,"extensions/berry_start_back.mpe"));
            builder.execute(context -> { apply(context); return Unit.INSTANCE; });
            return Unit.INSTANCE;
        });

    private static void apply(BytecodePatchContext context) {
        BerryProfiles.require("3.84.37".equals(context.getPackageMetadata().getVersionName()), ERROR);
        MutableClass owner = context.mutableClassDefBy("Lp80;");
        MutableMethod back = null;
        for (MutableMethod candidate : owner.getMethods()) {
            BerryProfiles.require(!METHOD.equals(candidate.getName()), ERROR);
            if ("Lp80;->b()V".equals(DexFormatter.INSTANCE.getMethodDescriptor(candidate))) back = candidate;
        }
        BerryProfiles.require(back != null && back.getImplementation() != null &&
                back.getImplementation().getRegisterCount() == 8 && back.getImplementation().getTryBlocks().isEmpty(), ERROR);
        List<BuilderInstruction> ops = back.getImplementation().getInstructions();
        BerryProfiles.require(ops.size() == 165 &&
                "af458d56d723a6b3ffa22e08a6adbfbb3919b76cfa2f1e94126f03dd3e8a482b".equals(digest(ops,165)), ERROR);

        // v0 is the Activity, v3 is null. Preserve both incoming branches to the default action.
        BuilderInstruction fallback = ops.get(105);
        List<Label> incoming = new ArrayList<>(fallback.getLocation().getLabels());
        I.addInstructionsWithLabels(back, 105,
            "invoke-static {v0, v3}, " + CALL + "\nmove-result-object v1\nif-eqz v1, :normal\n" +
            "invoke-virtual {v0, v1, v3}, " + ACT + "->R0(Lw2;Landroid/view/View;)Z\ngoto/16 :reset",
            new ExternalLabel("normal", fallback), new ExternalLabel("reset", ops.get(163)));
        MethodLocation inserted = back.getImplementation().getInstructions().get(105).getLocation();
        fallback.getLocation().getLabels().removeAll(incoming);
        inserted.getLabels().addAll(incoming);
        // Left edge, right edge and explicitly configured Back. Do not touch other commands.
        for (int index : new int[]{103,83,68}) {
            I.addInstructions(back, index, "invoke-static {v1, v0}, " + CALL + "\nmove-result-object v0");
        }

        MutableMethod helper = new MutableMethod(new ImmutableMethod("Lp80;", METHOD, Arrays.asList(
                new ImmutableMethodParameter(ACT, Collections.emptySet(), null),
                new ImmutableMethodParameter("Lw2;", Collections.emptySet(), null)),
                "Lw2;", 9, Collections.emptySet(), Collections.emptySet(),
                new ImmutableMethodImplementation(8, Collections.emptyList(), Collections.emptyList(), Collections.emptyList())));
        I.addInstructions(helper, 0, body());
        owner.getMethods().add(helper);

        // The content swipe and toolbar Go Back can reach s0 directly without p80.b.
        // Check the actual target tab. A confirmation continuation is not a new Back.
        MutableClass activity = context.mutableClassDefBy(ACT);
        MutableMethod go = verified(activity, "s0(Ll46;Lxr2;Z)V", 8, 45,
                "38947e0987866c5e276fcc60bb2bb8ebe28dcae352905209d6c165c0656f03a7");
        I.addInstructionsWithLabels(go, 0, String.join("\n",
                "if-nez p3, :stock",
                "invoke-virtual {p0}, " + ACT + "->k0()Lh56;", "move-result-object v0",
                "iget-object v0, v0, Lh56;->o:Ll46;", "if-ne v0, p1, :stock",
                "invoke-static {p0, p2}, " + CALL, "move-result-object v0", "if-eq v0, p2, :stock",
                "const/4 v1, 0x0", "invoke-virtual {p0, v0, v1}, " + ACT + "->R0(Lw2;Landroid/view/View;)Z",
                "return-void"), new ExternalLabel("stock", go.getImplementation().getInstructions().get(0)));

        // Preserve the real page behind a start page via Berry's own history navigation.
        // In U0, v0 is the previous history item and v1 is dead after the index lookup.
        MutableMethod step = verified(activity, "U0(Ll46;)V", 4, 26,
                "1542e5df4930526294e04578e322975cd57e50615daa0b8195658d90de482e3b");
        verified(activity, "E0(ILjava/lang/String;I)V", 5, 18,
                "57e5869008aa76d356d9ac2faa58188ba1a46388eb638dc571fa8a9f0347e6d6");
        for (MutableMethod m : activity.getMethods()) BerryProfiles.require(!"hiroJumpStart".equals(m.getName()), ERROR);
        MutableMethod jump = new MutableMethod(new ImmutableMethod(ACT, "hiroJumpStart", Arrays.asList(
                new ImmutableMethodParameter("Ll46;", Collections.emptySet(), null),
                new ImmutableMethodParameter("Lf71;", Collections.emptySet(), null)),
                "Z", 2, Collections.emptySet(), Collections.emptySet(),
                new ImmutableMethodImplementation(7, Collections.emptyList(), Collections.emptyList(), Collections.emptyList())));
        I.addInstructions(jump, 0, jumpBody());
        activity.getMethods().add(jump);
        I.addInstructionsWithLabels(step, 18, String.join("\n",
                "invoke-direct {p0, p1, v0}, " + ACT + "->hiroJumpStart(Ll46;Lf71;)Z",
                "move-result v1", "if-eqz v1, :single", "return-void"),
                new ExternalLabel("single", step.getImplementation().getInstructions().get(18)));
    }

    private static MutableMethod verified(MutableClass activity, String suffix, int registers, int count, String hash) {
        for (MutableMethod m : activity.getMethods()) {
            if (!(ACT + "->" + suffix).equals(DexFormatter.INSTANCE.getMethodDescriptor(m))) continue;
            BerryProfiles.require(m.getImplementation() != null && m.getImplementation().getRegisterCount() == registers
                    && m.getImplementation().getTryBlocks().isEmpty(), ERROR);
            List<BuilderInstruction> ops = m.getImplementation().getInstructions();
            BerryProfiles.require(ops.size() == count && hash.equals(digest(ops, count)), ERROR);
            return m;
        }
        throw new IllegalStateException(ERROR);
    }

    private static String jumpBody() {
        return String.join("\n",
            "iget-object v0, p2, Lf71;->p:Ljava/lang/String;",
            "invoke-static {v0}, " + HISTORY + "->candidate(Ljava/lang/String;)Z", "move-result v0", "if-eqz v0, :keep",
            "invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z", "move-result v0", "if-nez v0, :keep",
            "invoke-virtual {p0}, Landroid/app/Activity;->isDestroyed()Z", "move-result v0", "if-nez v0, :keep",
            "sget-object v0, Lrc0;->h:Lct5;", "invoke-virtual {v0}, Lct5;->j()Ljava/lang/Object;",
            "move-result-object v0", "sget-object v1, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;", "if-ne v0, v1, :keep",
            "invoke-virtual {p0}, " + ACT + "->k0()Lh56;", "move-result-object v0",
            "invoke-virtual {v0}, Lh56;->r()I", "move-result v1", "const/4 v2, 0x3", "if-ne v1, v2, :keep",
            "iget-object v0, v0, Lh56;->o:Ll46;", "if-ne v0, p1, :keep",
            "iget-object v0, p1, Ll46;->J:Ljava/lang/String;", "if-nez v0, :keep",
            "iget-object v0, p1, Ll46;->o:Le36;", "iget-object v1, v0, Le36;->s:Lzz3;", "if-nez v1, :keep",
            "iget v0, v0, Le36;->o:I", "iget-object v1, p1, Ll46;->p:Lm71;",
            "iget-object v1, v1, Lm71;->s:Lty;",
            "invoke-static {v1}, " + HISTORY + "->previous(Landroid/webkit/WebView;)" + HISTORY,
            "move-result-object v1", "if-eqz v1, :keep",
            "iget-object v2, v1, " + HISTORY + "->url:Ljava/lang/String;",
            "iget v3, v1, " + HISTORY + "->offset:I",
            "invoke-virtual {p0, v0, v2, v3}, " + ACT + "->E0(ILjava/lang/String;I)V",
            "const/4 v0, 0x1", "return v0", ":keep", "const/4 v0, 0x0", "return v0");
    }

    private static String body() {
        return String.join("\n",
            "const/4 v5, 0x1",
            "if-eqz p1, :check",
            "invoke-interface {p1}, Lw2;->getId()I", "move-result v0", "if-ne v0, v5, :keep",
            "invoke-interface {p1}, Lw2;->l()Z", "move-result v0", "if-nez v0, :keep",
            ":check",
            "invoke-virtual {p0}, Landroid/app/Activity;->isFinishing()Z", "move-result v0", "if-nez v0, :keep",
            "invoke-virtual {p0}, Landroid/app/Activity;->isDestroyed()Z", "move-result v0", "if-nez v0, :keep",
            "sget-object v0, Lrc0;->h:Lct5;", "invoke-virtual {v0}, Lct5;->j()Ljava/lang/Object;",
            "move-result-object v0", "sget-object v1, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;", "if-ne v0, v1, :keep",
            "invoke-virtual {p0}, " + ACT + "->k0()Lh56;", "move-result-object v0",
            "invoke-virtual {v0}, Lh56;->r()I", "move-result v1", "const/4 v2, 0x3", "if-ne v1, v2, :keep",
            "iget-object v1, v0, Lh56;->o:Ll46;", "if-eqz v1, :keep",
            "iget-object v2, v1, Ll46;->o:Le36;", "iget-object v3, v2, Le36;->s:Lzz3;", "if-nez v3, :keep",
            "iget-object v3, v0, Lh56;->h:Lwy3;", "iget v4, v3, Lwy3;->b:I", "if-eq v4, v5, :active",
            // Do not create, restore, close or reorder tabs. An unknown tab remains a real tab.
            "const/4 v5, 0x2", "if-ne v4, v5, :keep", "const/4 v4, 0x0",
            "invoke-virtual {v3, v4}, Lwy3;->e(I)Ljava/lang/Object;", "move-result-object v4", "check-cast v4, Le36;",
            "iget v5, v4, Le36;->o:I", "iget v2, v2, Le36;->o:I", "if-ne v5, v2, :other",
            "const/4 v4, 0x1", "invoke-virtual {v3, v4}, Lwy3;->e(I)Ljava/lang/Object;", "move-result-object v4",
            "check-cast v4, Le36;", "iget v5, v4, Le36;->o:I", "if-eq v5, v2, :keep",
            ":other", "iget-object v3, v4, Le36;->s:Lzz3;", "if-nez v3, :keep",
            "invoke-virtual {v0, v5}, Lh56;->k(I)Ll46;", "move-result-object v4", "if-eqz v4, :keep",
            "iget-object v3, v4, Ll46;->J:Ljava/lang/String;", "if-nez v3, :keep",
            "iget-object v4, v4, Ll46;->p:Lm71;", "iget-boolean v3, v4, Lm71;->w:Z", "if-nez v3, :keep",
            "iget-object v4, v4, Lm71;->s:Lty;",
            "invoke-static {v4}, " + HISTORY + "->emptyStart(Landroid/webkit/WebView;)Z", "move-result v4", "if-eqz v4, :keep",
            ":active", "iget-object v0, v1, Ll46;->J:Ljava/lang/String;", "if-nez v0, :keep",
            "iget-object v1, v1, Ll46;->p:Lm71;", "iget-boolean v0, v1, Lm71;->w:Z", "if-nez v0, :keep",
            "iget-object v1, v1, Lm71;->s:Lty;",
            "invoke-static {v1}, " + HISTORY + "->atRoot(Landroid/webkit/WebView;)Z", "move-result v1", "if-eqz v1, :keep",
            // Quit is Berry's own action 89. Its usual session and exit preferences still apply.
            "const/16 v0, 0x59", "invoke-static {v0}, Lv2;->a(I)Llw;", "move-result-object v0", "return-object v0",
            ":keep", "return-object p1");
    }

    private static String digest(List<BuilderInstruction> ops, int count) {
        StringBuilder out = new StringBuilder();
        if (ops.size() < count) return "";
        for (int n=0; n<count; n++) {
            Instruction op = ops.get(n);
            out.append(op.getOpcode().name()).append(':');
            if (op instanceof OneRegisterInstruction) out.append(((OneRegisterInstruction) op).getRegisterA());
            if (op instanceof TwoRegisterInstruction) out.append(',').append(((TwoRegisterInstruction) op).getRegisterB());
            if (op instanceof com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction)
                out.append(',').append(((com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction) op).getRegisterC());
            if (op instanceof FiveRegisterInstruction) {
                FiveRegisterInstruction r = (FiveRegisterInstruction) op;
                int[] reg = {r.getRegisterC(), r.getRegisterD(), r.getRegisterE(), r.getRegisterF(), r.getRegisterG()};
                for (int i=0; i<r.getRegisterCount(); i++) out.append(',').append(reg[i]);
            }
            if (op instanceof ReferenceInstruction)
                out.append('@').append(DexFormatter.INSTANCE.getReference(((ReferenceInstruction) op).getReference()));
            if (op instanceof NarrowLiteralInstruction) out.append('#').append(((NarrowLiteralInstruction) op).getNarrowLiteral());
            if (op instanceof BuilderOffsetInstruction) out.append('>').append(((BuilderOffsetInstruction) op).getTarget().getLocation().getIndex());
            out.append('\n');
        }
        try {
            byte[] bytes = out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return new java.math.BigInteger(1, java.security.MessageDigest.getInstance("SHA-256").digest(bytes)).toString(16);
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
