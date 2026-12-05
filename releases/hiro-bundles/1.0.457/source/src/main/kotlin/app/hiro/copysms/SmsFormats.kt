package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction

private const val format = "Lapp/hiro/copysms/SmsFormats;"
private const val result = "Lapp/hiro/copysms/SmsFormats\$Match;"

internal fun fixSmsFormats(context: BytecodePatchContext) {
    val owner = context.mutableClassDefBy("Ln/f3;")
    fun hook(name: String, detail: Boolean) {
        val method = owner.methods.single { it.name == name }
        val body = checkNotNull(method.implementation)
        val ins = body.instructions
        val at = ins.indices.single { i ->
            ins[i].opcode == Opcode.IGET_OBJECT && (ins[i] as? ReferenceInstruction)?.reference.toString() == "Ln/f3;->d:Ljava/lang/Object;" &&
                (ins[i + 2] as? ReferenceInstruction)?.reference.toString() == "Lp8/f;->c(Lp8/f;Ljava/lang/String;)Lo8/e;"
        }
        check(body.registerCount == if (detail) 10 else 9)
        val phraseReg = if (detail) 1 else 8
        val engine = if (detail) 8 else 6
        val text = if (detail) 9 else 7
        val defaults = if (detail) 2 else 0
        // The pattern lookup is a jump target, including when cleanup is disabled.
        method.replaceInstruction(at, "iget-object v$phraseReg, v$engine, Ln/f3;->a:Ljava/lang/Object;")
        val success = if (detail) """
            iget-object v2, v1, $result->matcher:Ljava/util/regex/Matcher;
            iget v3, v1, $result->phraseGroup:I
            iget v4, v1, $result->codeGroup:I
            new-instance v5, Lp8/d;
            invoke-direct {v5, v2, v9}, Lp8/d;-><init>(Ljava/util/regex/Matcher;Ljava/lang/CharSequence;)V
            new-instance v2, Lp7/e;
            invoke-direct {v2, v5, v3, v4}, Lp7/e;-><init>(Lp8/d;II)V
            return-object v2
        """ else """
            invoke-virtual {v8}, $result->code()Ljava/lang/String;
            move-result-object v8
            return-object v8
        """
        method.addInstructions(at+1, """
            sget-object v$defaults, Lp7/d;->a:Lt8/a;
            invoke-static {v$text, v$phraseReg, v$defaults}, $format->match(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)$result
            move-result-object v$phraseReg
            if-eqz v$phraseReg, :stock
            $success
            :stock
            iget-object v$phraseReg, v$engine, Ln/f3;->a:Ljava/lang/Object;
            invoke-static {v$text, v$phraseReg, v$defaults}, $format->legacyText(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/String;
            move-result-object v$text
            iget-object v$phraseReg, v$engine, Ln/f3;->d:Ljava/lang/Object;
        """.trimIndent())
    }
    hook("b", false)
    hook("c", true)

    val work = context.mutableClassDefBy("Lio/github/jd1378/otphelper/worker/CodeDetectedWorker;").methods.single { it.name == "c" }
    val ins = checkNotNull(work.implementation).instructions
    val replace = ins.indices.single { i ->
        (ins[i] as? ReferenceInstruction)?.reference.toString() == "Lp8/p;->Z(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;" &&
            (ins[i-2] as? ReferenceInstruction)?.reference.toString() == "Lp8/p;->Y(Ljava/lang/String;I)Ljava/lang/String;"
    }
    val call = ins[replace] as FiveRegisterInstruction
    work.replaceInstruction(replace, "invoke-static {v${call.registerC}, v${call.registerD}, v${call.registerE}}, $format->mask(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;")
}
