package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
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
    val access = "Lapp/hiro/copysms/WorkerFallback;->sourceAllowed(Lb6/y;Z)Z"
    val arrived = ops.indices.single { ref(it) == "Lapp/hiro/copysms/CopyOrder;->arrived(Lb6/y;)V" }
    check((ops[arrived] as FiveRegisterInstruction).registerC == 1 &&
        ref(arrived + 1) == "La7/d0;->Z()Z" && ops[arrived + 2].opcode == Opcode.MOVE_RESULT &&
        (ops[arrived + 2] as OneRegisterInstruction).registerA == 19)
    // Both the normal and suspended history insert reach this target, as do workers with history disabled.
    // The saved Boolean source flag is restored to v14 on suspension. The original toast test overwrites v19.
    method.replaceInstruction(arrived, "invoke-static {v1,v14}, ${access}")
    method.addInstructions(arrived + 1, """
        move-result v19
        if-nez v19, :effects_allowed
        new-instance v0, Lb6/w;
        invoke-direct {v0}, Lb6/w;-><init>()V
        return-object v0
        :effects_allowed
        invoke-static {v1}, Lapp/hiro/copysms/CopyOrder;->arrived(Lb6/y;)V
    """.trimIndent())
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
        if-ne v0, v7, :skip_work
        invoke-static {v1,v14}, ${access}
        move-result v0
        if-nez v0, :continue_work
        :skip_work
        new-instance v0, Lb6/w;
        invoke-direct {v0}, Lb6/w;-><init>()V
        return-object v0
        :continue_work
        nop
    """.trimIndent())
}
