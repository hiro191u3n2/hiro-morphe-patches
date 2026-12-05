package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val guard = "Lapp/hiro/copysms/NotificationActionGuard;"
private fun Instruction.effectRef() = (this as? ReferenceInstruction)?.reference?.toString()

internal fun fixNotificationEffects(context: BytecodePatchContext) {
    val listener = context.mutableClassDefBy("Lio/github/jd1378/otphelper/NotificationListener;").methods.single { it.name == "onNotificationPosted" }
    val listenerBody = requireNotNull(listener.implementation)
    val ins = listenerBody.instructions
    val actions = ins.indices.single { ins[it].effectRef() == "Landroid/app/Notification;->actions:[Landroid/app/Notification\$Action;" }
    val guardOff = ins[actions - 1] as com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
    check(guardOff.opcode == Opcode.IF_EQZ && (ins[actions] as TwoRegisterInstruction).registerB == 2)
    val afterRead = guardOff.target
    // Earlier Android releases retain the original action loop and its platform behavior.
    val oldActions = listenerBody.newLabelForIndex(actions)
    listenerBody.addInstruction(actions, BuilderInstruction21c(Opcode.SGET,3,
        ImmutableFieldReference("Landroid/os/Build\$VERSION;", "SDK_INT", "I")))
    listenerBody.addInstruction(actions+1, BuilderInstruction21s(Opcode.CONST_16,4,37))
    listenerBody.addInstruction(actions+2, BuilderInstruction22t(Opcode.IF_LT,3,4,oldActions))
    listenerBody.addInstruction(actions+3, BuilderInstruction35c(Opcode.INVOKE_STATIC,2,1,2,0,0,0,
        ImmutableMethodReference("Lapp/hiro/copysms/ReadAction;", "sendRead",
            listOf("Landroid/content/Context;", "Landroid/app/Notification;"), "Z")))
    listenerBody.addInstruction(actions+4, BuilderInstruction30t(Opcode.GOTO_32, afterRead))

    val poster = context.mutableClassDefBy("Lc6/y;").methods.single {
        it.name == "Q" && it.parameterTypes == listOf("Landroid/content/Context;", "Landroid/os/Bundle;", "Ljava/lang/String;", "Z")
    }
    val ops = poster.implementation!!.instructions
    val pending = ops.indices.filter { ops[it].effectRef() == "Landroid/app/PendingIntent;->getBroadcast(Landroid/content/Context;ILandroid/content/Intent;I)Landroid/app/PendingIntent;" }
    check(pending.size == 5)
    val publish = ops.indices.single { ops[it].effectRef() == "Lp3/r;->b(Ljava/lang/String;ILandroid/app/Notification;)V" }
    poster.replaceInstruction(publish,
        "invoke-static {v13,v0,v15,v14}, ${guard}->post(Lp3/r;Ljava/lang/String;ILandroid/app/Notification;)V")
    for ((i, at) in pending.withIndex().toList().asReversed()) {
        val call = ops[at] as FiveRegisterInstruction
        check(call.registerC == 12 && call.registerD == 4 && call.registerF == 6)
        val intent = call.registerE
        val extra = if(i == 0) 13 else 2
        poster.replaceInstruction(at,
            "invoke-static {v12,v4,v${intent},v6,v${extra}}, ${guard}->pending(Landroid/content/Context;ILandroid/content/Intent;ILandroid/os/Bundle;)Landroid/app/PendingIntent;")
        if (i > 0) poster.addInstructions(at, "iget-object v2,v7,Lp3/h;->o:Landroid/os/Bundle;")
    }
    poster.addInstructions(0, """
        invoke-static {p1}, ${guard}->prepare(Landroid/os/Bundle;)Landroid/os/Bundle;
        move-result-object p1
    """.trimIndent())

    val receiver = context.mutableClassDefBy("Lio/github/jd1378/otphelper/NotifActionReceiver;").methods.single { it.name == "onReceive" }
    val events = receiver.implementation!!.instructions
    val actionReads = events.indices.filter { events[it].effectRef() == "Landroid/content/Intent;->getAction()Ljava/lang/String;" }
    check(actionReads.size == 2)
    receiver.replaceInstruction(actionReads.last(),
        "invoke-static {v6}, ${guard}->workAction(Landroid/content/Intent;)Ljava/lang/String;")

    val worker = context.mutableClassDefBy("Lio/github/jd1378/otphelper/worker/NotifActionWorker;").methods.single { it.name == "c" }
    val code = worker.implementation!!.instructions
    fun find(ref:String) = code.indices.single { code[it].effectRef() == ref }
    val cancel = find("Landroid/app/NotificationManager;->cancel(Ljava/lang/String;I)V")
    val snapshot = find("Landroid/app/NotificationManager;->getActiveNotifications()[Landroid/service/notification/StatusBarNotification;")
    val write = find("Lapp/hiro/copysms/ClipboardWrite;->write(Landroid/content/Context;Ljava/lang/String;ZZ)Z")
    val redraw = find("Lc6/y;->Q(Landroid/content/Context;Landroid/os/Bundle;Ljava/lang/String;Z)V")
    worker.replaceInstruction(cancel, "invoke-static {v2,v9,v1,v4}, ${guard}->cancel(Landroid/app/NotificationManager;Ljava/lang/String;ILjava/lang/String;)V")
    worker.addInstructions(cancel, """
        move-object/from16 v4,p0
        iget-object v4,v4,Lb6/y;->b:Landroidx/work/WorkerParameters;
        iget-object v4,v4,Landroidx/work/WorkerParameters;->b:Lb6/j;
        const-string v5,"action"
        invoke-virtual {v4,v5}, Lb6/j;->a(Ljava/lang/String;)Ljava/lang/String;
        move-result-object v4
    """.trimIndent())
    worker.addInstructions(redraw, """
        invoke-static {v4}, ${guard}->refresh(Landroid/os/Bundle;)Landroid/os/Bundle;
        move-result-object v4
    """.trimIndent())
    worker.replaceInstruction(write, "invoke-static {v15,v11,v1,v5,v14}, ${guard}->copy(Landroid/content/Context;Ljava/lang/String;ZZLandroid/app/Notification;)Z")
    worker.replaceInstruction(snapshot, "invoke-static {v11,v3}, ${guard}->forWorker(Landroid/app/NotificationManager;Ljava/lang/String;)[Landroid/service/notification/StatusBarNotification;")
    worker.addInstructions(snapshot + 2, """
        invoke-static {v3}, ${guard}->name(Ljava/lang/String;)Ljava/lang/String;
        move-result-object v3
    """.trimIndent())
}
