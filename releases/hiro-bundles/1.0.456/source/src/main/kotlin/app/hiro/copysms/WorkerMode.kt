package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

internal fun fixWorkerMode(context: BytecodePatchContext) {
    val method = context.mutableClassDefBy("Lio/github/jd1378/otphelper/worker/CodeDetectedWorker;")
        .methods.single { it.name == "c" && it.parameterTypes == listOf("Lw7/c;") }
    val ops = method.implementation!!.instructions
    fun ref(i: Int) = (ops[i] as? ReferenceInstruction)?.reference?.toString()
    val log = ops.indices.single { ref(it) == "processing detection: isSms=" }
    val start = log - 1
    check(ops[start - 1].opcode == Opcode.CHECK_CAST && ref(start - 1) == "La7/d0;" &&
        (ops[start - 1] as OneRegisterInstruction).registerA == 15)
    check(ops[start].opcode == Opcode.NEW_INSTANCE && (ops[start] as OneRegisterInstruction).registerA == 0 &&
        ops[log].opcode == Opcode.CONST_STRING && (ops[log] as OneRegisterInstruction).registerA == 7)
    check(ref(log + 2) == "Ljava/lang/StringBuilder;->append(Z)Ljava/lang/StringBuilder;" &&
        (ops[log + 2] as FiveRegisterInstruction).registerD == 14)
    // Every settings-fetch resume reaches this block. v0 and v7 are overwritten by the original log.
    // Leave the separate worker for an explicit tap on an existing notification alone.
    method.addInstructions(start, """
        sget v0, Landroid/os/Build${'$'}VERSION;->SDK_INT:I
        const/16 v7, 37
        if-lt v0, v7, :continue_work
        invoke-virtual {v15}, La7/d0;->a0()La7/t;
        move-result-object v0
        if-eqz v14, :notification_source
        sget-object v7, La7/t;->f:La7/t;
        goto :selected_mode
        :notification_source
        sget-object v7, La7/t;->e:La7/t;
        :selected_mode
        if-eq v0, v7, :continue_work
        new-instance v0, Lb6/w;
        invoke-direct {v0}, Lb6/w;-><init>()V
        return-object v0
        :continue_work
        nop
    """.trimIndent())
}
