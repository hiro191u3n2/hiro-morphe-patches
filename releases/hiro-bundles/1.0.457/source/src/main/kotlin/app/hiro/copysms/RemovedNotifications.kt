package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

internal fun fixRemovedNotifications(context: BytecodePatchContext) {
    val type = "Lio/github/jd1378/otphelper/NotificationListener;"
    val service = "Landroid/service/notification/NotificationListenerService;"
    val notification = "Landroid/service/notification/StatusBarNotification;"
    val events = "Lapp/hiro/copysms/SmsEvents;"
    val early = "Lapp/hiro/copysms/ColdNotification;"
    val listener = context.mutableClassDefBy(type)
    check(listener.methods.none { it.name == "onNotificationRemoved" })
    val implementation = MutableMethodImplementation(2)
    // Android delegates all removal overloads to this single-argument callback.
    // Keep the inherited callback (including any intermediate superclass behavior).
    implementation.addInstruction(BuilderInstruction35c(Opcode.INVOKE_SUPER, 2, 0, 1, 0, 0, 0,
        ImmutableMethodReference(listener.superclass!!, "onNotificationRemoved", listOf(notification), "V")))
    for (helper in listOf(events, early)) {
        implementation.addInstruction(BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 0, 1, 0, 0, 0,
            ImmutableMethodReference(helper, "removed", listOf(service, notification), "V")))
    }
    implementation.addInstruction(BuilderInstruction10x(Opcode.RETURN_VOID))
    val method = ImmutableMethod(type, "onNotificationRemoved",
        listOf(ImmutableMethodParameter(notification, emptySet(), null)), "V", AccessFlags.PUBLIC.value,
        emptySet(), emptySet(), implementation)
    check(listener.methods.add(method.toMutable()))
    listener.methods.single { it.name == "onListenerDisconnected" }.addInstructions(0,
        "invoke-static {p0}, ${events}->disconnected(${service})V")
}
