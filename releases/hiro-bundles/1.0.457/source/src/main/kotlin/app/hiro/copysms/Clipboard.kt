package app.hiro.copysms

import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11n
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction12x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction22x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val runtime = "Lapp/hiro/copysms/ClipboardWrite;"
private const val contextType = "Landroid/content/Context;"
private const val strType = "Ljava/lang/String;"
private const val sequenceType = "Ljava/lang/CharSequence;"
private const val sendNotification = "Lc6/y;->Q(Landroid/content/Context;Landroid/os/Bundle;Ljava/lang/String;Z)V"
private const val copyTask = "Lp7/b;-><init>(Landroid/content/Context;Ljava/lang/String;ZZ)V"
private const val postTask = "Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z"

private fun Instruction.clipRef() = (this as? ReferenceInstruction)?.reference?.toString()

private fun MutableMethodImplementation.uniqueClipRef(ref: String): Int =
    instructions.indices.single { instructions[it].clipRef() == ref }

private fun MutableMethodImplementation.patchWorkerCopy(automatic: Boolean) {
    val constructor = uniqueClipRef(copyTask)
    check(instructions[constructor + 1].clipRef() == postTask)
    val start = constructor - if (automatic) 6 else 5
    check(instructions[start].opcode == Opcode.NEW_INSTANCE &&
          instructions[start].clipRef() == "Landroid/os/Handler;")
    val arguments = instructions[constructor] as FiveRegisterInstruction
    val copy = BuilderInstruction35c(Opcode.INVOKE_STATIC, 4,
        arguments.registerD, arguments.registerE, arguments.registerF, arguments.registerG, 0,
        ImmutableMethodReference(runtime, "write", listOf(contextType, strType, "Z", "Z"), "Z"))
    if (automatic) {
        val notify = uniqueClipRef(sendNotification)
        check(instructions[notify - 2].clipRef() == "La7/d0;->O()Z" &&
              instructions[notify - 1].opcode == Opcode.MOVE_RESULT &&
              (instructions[notify] as FiveRegisterInstruction).registerF == 5)
        // v9 is the copy result for this worker only; it remains live until the notification.
        replaceInstruction(notify - 2, BuilderInstruction12x(Opcode.MOVE, 5, 9))
        removeInstruction(notify - 1)
        check(instructions[constructor + 2].opcode == Opcode.GOTO)
        val disabledPath = instructions[constructor + 3] as BuilderInstruction22x
        check(disabledPath.opcode == Opcode.MOVE_OBJECT_FROM16 &&
              disabledPath.registerA == 16 && disabledPath.registerB == 2)
        // Keep the existing branch to the auto-copy-disabled path aimed at its first instruction.
        replaceInstruction(constructor + 3, BuilderInstruction11n(Opcode.CONST_4, 9, 0))
        addInstruction(constructor + 4, BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16, 16, 2))

        val saved = instructions[start + 1] as BuilderInstruction22x
        check(saved.opcode == Opcode.MOVE_OBJECT_FROM16 && saved.registerA == 16 && saved.registerB == 2)
        replaceInstruction(start, copy)
        replaceInstruction(start + 1, BuilderInstruction11x(Opcode.MOVE_RESULT, 9))
        replaceInstruction(start + 2, BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16, 16, 2))
        for (i in constructor + 1 downTo start + 3) removeInstruction(i)
    } else {
        // The original move-result already carries the returned Boolean into the notification.
        check(instructions[constructor + 2].opcode == Opcode.MOVE_RESULT)
        replaceInstruction(start, copy)
        for (i in constructor + 1 downTo start + 1) removeInstruction(i)
    }
}

internal fun fixClipboard(context: BytecodePatchContext) {
    val workerPrefix = "Lio/github/jd1378/otphelper/worker/"
    for ((worker, automatic) in listOf("CodeDetectedWorker" to true, "NotifActionWorker" to false)) {
        val method = context.mutableClassDefBy("${workerPrefix}${worker};").methods.single {
            it.name == "c" && it.parameterTypes == listOf("Lw7/c;")
        }
        requireNotNull(method.implementation).patchWorkerCopy(automatic)
    }
    // The app's foreground code block and phrase-list copy actions also used the user's text as a label.
    for ((type, expected) in listOf("La5/k;" to 1, "Lb1/o;" to 2, "Lm7/u1;" to 2)) {
        val method = context.mutableClassDefBy(type).methods.single {
            it.name == "a" && it.parameterTypes.isEmpty()
        }
        val code = requireNotNull(method.implementation)
        val copies = code.instructions.indices.filter {
            code.instructions[it].clipRef() == "Landroid/content/ClipData;->newPlainText(${sequenceType}${sequenceType})Landroid/content/ClipData;"
        }
        check(copies.size == expected)
        for (index in copies) {
            val old = code.instructions[index] as FiveRegisterInstruction
            check(old.registerC == old.registerD && old.registerCount == 2)
            code.replaceInstruction(index, BuilderInstruction35c(Opcode.INVOKE_STATIC, 1,
                old.registerD, 0, 0, 0, 0,
                ImmutableMethodReference(runtime, "plainText", listOf(sequenceType), "Landroid/content/ClipData;")))
        }
    }
}
