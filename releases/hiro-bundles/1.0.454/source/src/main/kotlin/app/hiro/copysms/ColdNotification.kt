package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

internal fun fixColdNotification(context: BytecodePatchContext) {
    val type = "Lio/github/jd1378/otphelper/NotificationListener;"
    val service = "Landroid/service/notification/NotificationListenerService;"
    val event = "Landroid/service/notification/StatusBarNotification;"
    val gate = "Ljava/util/concurrent/CountDownLatch;"
    val helper = "Lapp/hiro/copysms/ColdNotification;"
    val listener = context.mutableClassDefBy(type)
    val posted = listener.methods.single { it.name == "onNotificationPosted" && it.parameterTypes == listOf(event) }
    val ins = checkNotNull(posted.implementation).instructions
    fun ref(i: Int) = (ins[i] as? ReferenceInstruction)?.reference.toString()
    val wait = ins.indices.single { ref(it) == "${gate}->await()V" }
    check(posted.implementation!!.registerCount == 21 && ref(wait - 1) == "Lh7/a;->b:$gate" &&
            (ins[wait] as FiveRegisterInstruction).registerC == 2 && ref(wait + 1) == "${type}->a()Lh7/a;")
    posted.addInstructions(wait, """
        invoke-static {v1, v0, v2}, ${helper}->defer(${service}${event}${gate})Z
        move-result v3
        if-eqz v3, :settings_ready
        return-void
        :settings_ready
        nop
    """.trimIndent())

    val collector = context.mutableClassDefBy("Ld5/d;").methods.single {
        it.name == "b" && it.parameterTypes == listOf("Ljava/lang/Object;", "Lw7/c;")
    }
    val code = collector.implementation!!.instructions
    val released = code.indices.single {
        (code[it] as? ReferenceInstruction)?.reference.toString() == "${gate}->countDown()V"
    }
    check((code[released - 1] as ReferenceInstruction).reference.toString() == "Lh7/a;->b:$gate" &&
            (code[released] as FiveRegisterInstruction).registerC == 6 && code[released + 1].opcode == Opcode.SGET_OBJECT)
    collector.addInstructions(released + 1, "invoke-static {v6}, ${helper}->ready($gate)V")

    val disconnected = listener.methods.single { it.name == "onListenerDisconnected" }
    disconnected.addInstructions(0, "invoke-static {p0}, ${helper}->disconnect($service)V")
}
