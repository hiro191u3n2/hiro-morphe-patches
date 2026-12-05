package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

internal fun fixColdSms(context: BytecodePatchContext) {
    val listener = "Lio/github/jd1378/otphelper/SmsListener;"
    val method = context.mutableClassDefBy(listener).methods.single { it.name == "onReceive" }
    val impl = checkNotNull(method.implementation)
    val ins = impl.instructions
    fun ref(i: Int) = (ins[i] as? ReferenceInstruction)?.reference.toString()
    val awaits = ins.indices.filter { ref(it) == "Ljava/util/concurrent/CountDownLatch;->await()V" }
    check(awaits.size == 2 && impl.registerCount == 13)
    val first = awaits.first()
    for (idx in awaits) {
        check(ref(idx-1) == "Lh7/a;->b:Ljava/util/concurrent/CountDownLatch;" &&
            ref(idx-3) == "$listener->a()Lh7/a;")
    }
    val injection = ins.indices.single { ref(it) == "$listener->b(Landroid/content/Context;Landroid/content/Intent;)V" }
    check(injection < first)
    check((ins[first] as FiveRegisterInstruction).registerC == 0 &&
            (ins[first-1] as TwoRegisterInstruction).registerA == 0 &&
            ins[first+1].opcode == Opcode.INVOKE_VIRTUAL && ref(first+1) == "$listener->a()Lh7/a;")
    // The original ready-state await provides the CountDownLatch publication guarantee.
    // Both stock awaits share the same final singleton latch once the countdown completes.
    method.addInstructions(first, """
        invoke-static {v10, v11, v12, v0}, Lapp/hiro/copysms/ColdSms;->defer(Landroid/content/BroadcastReceiver;Landroid/content/Context;Landroid/content/Intent;Ljava/util/concurrent/CountDownLatch;)Z
        move-result v1
        if-eqz v1, :cold_ready
        return-void
        :cold_ready
        nop
    """.trimIndent())
}
