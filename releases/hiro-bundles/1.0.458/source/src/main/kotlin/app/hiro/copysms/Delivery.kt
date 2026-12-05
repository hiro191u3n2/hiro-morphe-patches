package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val otp = "Lio/github/jd1378/otphelper/"
private const val delivery = "Lapp/hiro/copysms/DeliveryRules;"

internal fun fixDelivery(context: BytecodePatchContext) {
    val receiver = context.mutableClassDefBy("${otp}SmsListener;").methods.single { it.name == "onReceive" }
    val receiverBody = checkNotNull(receiver.implementation)
    val parts = receiverBody.instructions
    fun ref(i: Int) = (parts[i] as? ReferenceInstruction)?.reference?.toString()
    val blank = parts.indices.single { i -> i >= 3 && ref(i) == "Lp8/h;->i0(Ljava/lang/CharSequence;)Z" &&
        ref(i-3) == "Landroid/telephony/SmsMessage;->getMessageBody()Ljava/lang/String;" &&
        parts[i-1].opcode == Opcode.IF_EQZ && parts[i+2].opcode == Opcode.IF_EQZ }
    check(receiverBody.registerCount == 13 && (parts[blank] as FiveRegisterInstruction).registerC == 6 &&
        ref(blank+4) == "Landroid/telephony/SmsMessage;->getDisplayOriginatingAddress()Ljava/lang/String;")
    // A blank PDU can be the only separator between adjacent message segments. Keep
    // the platform-provided text exactly on Android 17, including ignored-phrase boundaries.
    val legacy = receiverBody.newLabelForIndex(blank)
    val decide = receiverBody.newLabelForIndex(blank+2)
    receiverBody.addInstruction(blank,BuilderInstruction21c(Opcode.SGET,7,
        ImmutableFieldReference("Landroid/os/Build\$VERSION;","SDK_INT","I")))
    receiverBody.addInstruction(blank+1,BuilderInstruction21s(Opcode.CONST_16,8,37))
    receiverBody.addInstruction(blank+2,BuilderInstruction22t(Opcode.IF_LT,7,8,legacy))
    receiverBody.addInstruction(blank+3,BuilderInstruction35c(Opcode.INVOKE_VIRTUAL,1,6,0,0,0,0,
        ImmutableMethodReference("Ljava/lang/String;","isEmpty",emptyList(),"Z")))
    receiverBody.addInstruction(blank+4,BuilderInstruction11x(Opcode.MOVE_RESULT,6))
    receiverBody.addInstruction(blank+5,BuilderInstruction30t(Opcode.GOTO_32,decide))

    // If work survived a process restart it may have been enqueued by the stock
    // version. Normalize at consumption so existing rows can complete too.
    val worker = context.mutableClassDefBy("${otp}worker/CodeDetectedWorker;").methods.single {
        it.name == "c" && it.parameterTypes == listOf("Lw7/c;")
    }
    val body = checkNotNull(worker.implementation).instructions
    val at = body.indices.single { i ->
        i >= 2 && i + 1 < body.size &&
            (body[i - 2] as? ReferenceInstruction)?.reference.toString() == "Ljava/lang/Boolean;->booleanValue()Z" &&
            body[i - 1].opcode == Opcode.MOVE_RESULT && (body[i - 1] as OneRegisterInstruction).registerA == 13 &&
            (body[i] as? ReferenceInstruction)?.reference.toString() == "Lh8/v;->d:Ljava/lang/Object;" &&
            body[i].opcode == Opcode.IGET_OBJECT && (body[i] as TwoRegisterInstruction).registerA == 5 &&
            (body[i] as TwoRegisterInstruction).registerB == 14 && body[i + 1].opcode == Opcode.CHECK_CAST &&
            (body[i + 1] as ReferenceInstruction).reference.toString() == "Ljava/lang/CharSequence;"
    }
    worker.addInstructions(at + 1, """
        check-cast v5, Ljava/lang/String;
        invoke-static {v5, v13}, $delivery->sourceForWorker(Ljava/lang/String;Z)Ljava/lang/String;
        move-result-object v5
        iput-object v5, v14, Lh8/v;->d:Ljava/lang/Object;
    """.trimIndent())

    // The stock R8 build inlined WorkRequest.Builder and removed its unused
    // setExpedited setter. The bundled WorkSpec's default out-of-quota policy is
    // RUN_AS_NON_EXPEDITED_WORK_REQUEST. Set only its mutable expedited flag.
    val requests = listOf(
        Triple("SmsListener", "onReceive", "CodeDetectedWorker"),
        Triple("NotificationListener", "onNotificationPosted", "CodeDetectedWorker"),
        Triple("NotifActionReceiver", "onReceive", "NotifActionWorker")
    )
    for ((component, method, destination) in requests) {
        val handler = context.mutableClassDefBy("$otp$component;").methods.single { it.name == method }
        val ins = checkNotNull(handler.implementation).instructions
        val build = ins.indices.single { i ->
            i >= 5 && ins[i].opcode == Opcode.INVOKE_VIRTUAL &&
                (ins[i] as? ReferenceInstruction)?.reference.toString() == "Lb6/c0;->a()Lb6/m0;" &&
                (ins[i - 1] as? ReferenceInstruction)?.reference.toString() == "Lj6/n;->e:Lb6/j;" &&
                (ins[i - 2] as? ReferenceInstruction)?.reference.toString() == "Lb6/c0;->b:Lj6/n;" &&
                (ins[i - 3] as? ReferenceInstruction)?.reference.toString() == "Lb6/c0;-><init>(Ljava/lang/Class;I)V" &&
                ins[i - 5].opcode == Opcode.CONST_CLASS &&
                (ins[i - 5] as ReferenceInstruction).reference.toString() == "${otp}worker/$destination;"
        }
        val input = ins[build - 1] as TwoRegisterInstruction
        val workSpec = input.registerB
        // This is the dead class-ID temporary supplied as 0 to the constructor.
        val scratch = (ins[build - 3] as FiveRegisterInstruction).registerE
        check(ins[build - 4].opcode == Opcode.CONST_4 &&
            (ins[build - 4] as OneRegisterInstruction).registerA == scratch && scratch != workSpec)
        handler.addInstructions(build, """
            sget v$scratch, Landroid/os/Build${'$'}VERSION;->SDK_INT:I
            invoke-static {v$scratch}, $delivery->expedite(I)Z
            move-result v$scratch
            iput-boolean v$scratch, v$workSpec, Lj6/n;->q:Z
        """.trimIndent())
        if (destination == "CodeDetectedWorker") {
            val dataBuild = ins.indices.single { i ->
                (ins[i] as? ReferenceInstruction)?.reference.toString() == "Lb6/i;->c()Lb6/j;"
            }
            val builder = (ins[dataBuild] as FiveRegisterInstruction).registerC
            val result = (ins[dataBuild + 1] as OneRegisterInstruction).registerA
            check(ins[dataBuild + 1].opcode == Opcode.MOVE_RESULT_OBJECT && builder != result)
            // The Data builder is itself a jump target at the end of the stock loop.
            // Replace that instruction so both the empty and non-empty loop edges run fit().
            handler.replaceInstruction(dataBuild, "iget-object v$result, v$builder, Lb6/i;->a:Ljava/util/LinkedHashMap;")
            handler.addInstructions(dataBuild + 1, """
                invoke-static {v$result}, Lapp/hiro/copysms/WorkInput;->fit(Ljava/util/Map;)V
                invoke-virtual {v$builder}, Lb6/i;->c()Lb6/j;
            """.trimIndent())
        }
    }
}
