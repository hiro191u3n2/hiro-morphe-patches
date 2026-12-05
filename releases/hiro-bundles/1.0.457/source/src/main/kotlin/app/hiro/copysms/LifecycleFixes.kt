package app.hiro.copysms

import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

internal fun fixActivityAndBoot(context: BytecodePatchContext) {
    val main = context.mutableClassDefBy("Lio/github/jd1378/otphelper/MainActivity;")
    val handle = "Lio/github/jd1378/otphelper/MainActivity;->t(Landroid/content/Intent;)V"
    val getIntent = "Landroid/app/Activity;->getIntent()Landroid/content/Intent;"
    val setIntent = "Landroid/app/Activity;->setIntent(Landroid/content/Intent;)V"
    fun body(name: String) = main.methods.single { it.name == name }.implementation!!
    fun refs(name: String) = body(name).instructions.map { (it as? ReferenceInstruction)?.reference?.toString() }
    val start = refs("onStart")
    val call = start.indexOf(handle)
    check(call >= 2 && start[call - 2] == getIntent && start[call + 2] == setIntent &&
        refs("onNewIntent").count { it == handle } == 1)
    val create = body("onCreate")
    val initial = refs("onCreate")
    val old = initial.indices.single { initial[it] == handle }
    check(old >= 2 && initial[old - 2] == getIntent && create.instructions[old - 1].opcode == Opcode.MOVE_RESULT_OBJECT)
    // onStart consumes and clears the same launch Intent after the UI is initialized.
    for (i in old - 2..old) create.replaceInstruction(i, BuilderInstruction10x(Opcode.NOP))

    val boot = context.mutableClassDefBy("Lio/github/jd1378/otphelper/BootReceiver;")
        .methods.single { it.name == "onReceive" }.implementation!!
    val rebinder = "Lj8/a;->K(Landroid/content/Context;Z)Lb6/b0;"
    val enqueued = boot.instructions.indices.single { (boot.instructions[it] as? ReferenceInstruction)?.reference?.toString() == rebinder }
    val cmd = boot.instructions[enqueued] as FiveRegisterInstruction
    val receiver = boot.registerCount - 3
    check(cmd.opcode == Opcode.INVOKE_STATIC && cmd.registerC == receiver + 1 &&
        boot.instructions[enqueued + 1].opcode == Opcode.RETURN_VOID)
    val complete = ImmutableMethodReference("Lapp/hiro/copysms/WorkCommit;", "holdBoot",
        listOf("Landroid/content/BroadcastReceiver;", "Landroid/content/Context;"), "V")
    boot.addInstruction(enqueued + 1, BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, receiver, cmd.registerC, 0, 0, 0, complete))
}
