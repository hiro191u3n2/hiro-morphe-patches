package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val smsActions = "Lapp/hiro/copysms/SmsNotificationActions;"

internal fun fixSmsActions(context: BytecodePatchContext) {
    val method = context.mutableClassDefBy("Lio/github/jd1378/otphelper/NotificationListener;")
        .methods.single { it.name == "onNotificationPosted" && it.parameterTypes.size == 1 }
    val body = checkNotNull(method.implementation)
    val code = body.instructions
    check(body.registerCount == 21)
    fun ref(index: Int) = (code[index] as? ReferenceInstruction)?.reference?.toString()

    // This is the fallback after the OS semantic action check. Some SMS apps only set the label.
    val title = code.indices.single { i ->
        ref(i) == "Landroid/app/Notification\$Action;->title:Ljava/lang/CharSequence;" &&
            ref(i + 1) == "Ljava/lang/Object;->toString()Ljava/lang/String;"
    }
    check(ref(title + 1) == "Ljava/lang/Object;->toString()Ljava/lang/String;")
    method.replaceInstruction(title + 1,
        "invoke-static {v9}, ${smsActions}->readActionTitle(Ljava/lang/CharSequence;)Ljava/lang/String;")

    val arrayLine = code.indices.single { i ->
        code[i].opcode == Opcode.AGET_OBJECT &&
            (code[i] as OneRegisterInstruction).registerA == 14 &&
            ref(i + 1) == "Ljava/lang/Object;->toString()Ljava/lang/String;"
    }
    method.replaceInstruction(arrayLine + 1,
        "invoke-static {v14}, ${smsActions}->lineText(Ljava/lang/Object;)Ljava/lang/String;")

    // Replace the SMS-mode arm at its existing branch target. The shared code below it
    // still consults ignored app/tag/id, checks the two switches and invokes OS actions.
    val lockField = "Lh7/e;->a:Ljava/lang/Object;"
    val consume = code.indices.single { i ->
        ref(i) == lockField && i + 2 < code.size && ref(i + 2)?.endsWith("->h:Lh7/d;") == true &&
            code[i + 1].opcode == Opcode.MONITOR_ENTER && code[i + 2].opcode == Opcode.IGET_OBJECT &&
            (code[i] as OneRegisterInstruction).registerA == 3
    }
    val ignoreCheck = code.indices.single { i ->
        code[i].opcode == Opcode.IF_EQZ && i + 1 < code.size &&
            ref(i + 1) == "La7/v;" && (code[i] as OneRegisterInstruction).registerA == 3
    }
    val actIfMatched = body.newLabelForIndex(ignoreCheck)
    val eventOwner = "Lapp/hiro/copysms/SmsEvents;"
    val matcher = ImmutableMethodReference(eventOwner, "match", listOf(
        "Landroid/service/notification/NotificationListenerService;",
        "Landroid/service/notification/StatusBarNotification;"), "Z")
    // Preserve the installed app's pre-Android-17 handling, including older MessagingStyle APIs.
    val oldLock = (code[consume] as BuilderInstruction21c).reference
    val stockMonitor = body.newLabelForIndex(consume + 1)
    body.replaceInstruction(consume, BuilderInstruction21c(Opcode.SGET, 3,
        ImmutableFieldReference("Landroid/os/Build\$VERSION;", "SDK_INT", "I")))
    body.addInstruction(consume + 1, BuilderInstruction21s(Opcode.CONST_16, 6, 37))
    body.addInstruction(consume + 2, BuilderInstruction35c(Opcode.INVOKE_STATIC, 2, 1, 0, 0, 0, 0, matcher))
    val enhanced = body.newLabelForIndex(consume + 2)
    body.addInstruction(consume + 2, BuilderInstruction22t(Opcode.IF_GE, 3, 6, enhanced))
    body.addInstruction(consume + 3, BuilderInstruction21c(Opcode.SGET_OBJECT, 3, oldLock))
    body.addInstruction(consume + 4, BuilderInstruction30t(Opcode.GOTO_32, stockMonitor))
    body.addInstruction(consume + 6, BuilderInstruction11x(Opcode.MOVE_RESULT, 3))
    body.addInstruction(consume + 7, BuilderInstruction30t(Opcode.GOTO_32, actIfMatched))

    // The original ignored branch returns before apply(). Release the provisional SMS
    // reservation there so an allowed tag/id can still match this delivered message.
    val ignoredEntry = code.indices.single { ref(it) == "notification in ignored list, no actions, pkg=" } - 1
    check(code[ignoredEntry].opcode == Opcode.NEW_INSTANCE &&
        code[ignoredEntry-1].opcode == Opcode.IF_EQZ && ref(ignoredEntry) == "Ljava/lang/StringBuilder;")
    method.addInstructions(ignoredEntry, """
        invoke-virtual {v1}, Lio/github/jd1378/otphelper/NotificationListener;->a()Lh7/a;
        move-result-object v2
        iget-object v2, v2, Lh7/a;->f:La7/t;
        sget-object v3, La7/t;->f:La7/t;
        if-ne v2, v3, :ignored_notification
        invoke-static {v1, v0}, ${eventOwner}->ignored(Landroid/service/notification/NotificationListenerService;Landroid/service/notification/StatusBarNotification;)V
        :ignored_notification
        nop
    """.trimIndent())

    // Only the approved, non-ignored SMS-mode path may commit these actions. Re-read
    // the live notification before each effect; keep the original handling in other modes.
    val log = code.indices.single { ref(it) == "post-detection actions: autoMarkAsRead=" }
    check(code[log-1].opcode == Opcode.NEW_INSTANCE && ref(log-1) == "Ljava/lang/StringBuilder;")
    val legacy = body.newLabelForIndex(log)
    val end = code.indices.single { i ->
        ref(i) == lockField && i + 2 < code.size && code[i + 1].opcode == Opcode.MONITOR_ENTER &&
            code[i + 2].opcode == Opcode.IGET_OBJECT && ref(i + 2)?.endsWith("->h:Lh7/d;") == true &&
            (code[i] as OneRegisterInstruction).registerA == 2
    }
    val release = body.newLabelForIndex(end)
    var at = log
    body.addInstruction(at++, BuilderInstruction21c(Opcode.SGET, 4,
        ImmutableFieldReference("Landroid/os/Build\$VERSION;", "SDK_INT", "I")))
    body.addInstruction(at++, BuilderInstruction21s(Opcode.CONST_16, 6, 37))
    body.addInstruction(at++, BuilderInstruction22t(Opcode.IF_LT, 4, 6, legacy))
    body.addInstruction(at++, BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 1, 0, 0, 0, 0,
        ImmutableMethodReference("Lio/github/jd1378/otphelper/NotificationListener;", "a", emptyList(), "Lh7/a;")))
    body.addInstruction(at++, BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 4))
    body.addInstruction(at++, BuilderInstruction22c(Opcode.IGET_OBJECT, 6, 4,
        ImmutableFieldReference("Lh7/a;", "f", "La7/t;")))
    body.addInstruction(at++, BuilderInstruction21c(Opcode.SGET_OBJECT, 9,
        ImmutableFieldReference("La7/t;", "f", "La7/t;")))
    body.addInstruction(at++, BuilderInstruction22t(Opcode.IF_NE, 6, 9, legacy))
    body.addInstruction(at++, BuilderInstruction22c(Opcode.IGET_BOOLEAN, 6, 4,
        ImmutableFieldReference("Lh7/a;", "e", "Z")))
    body.addInstruction(at++, BuilderInstruction22c(Opcode.IGET_BOOLEAN, 9, 4,
        ImmutableFieldReference("Lh7/a;", "d", "Z")))
    body.addInstruction(at++, BuilderInstruction35c(Opcode.INVOKE_STATIC, 4, 1, 0, 6, 9, 0,
        ImmutableMethodReference(eventOwner, "apply", listOf("Landroid/service/notification/NotificationListenerService;",
            "Landroid/service/notification/StatusBarNotification;", "Z", "Z"), "V")))
    body.addInstruction(at, BuilderInstruction30t(Opcode.GOTO_32, release))

    // A replay must never run detection a second time if the user just switched modes.
    val normal = code.indices.single { i ->
        i > 0 && ref(i) == "Lio/github/jd1378/otphelper/NotificationListener;->a()Lh7/a;" &&
            code[i - 1].opcode == Opcode.IF_NE && ref(i + 2) == "Lh7/a;->c:Ln/f3;"
    }
    method.addInstructions(normal, """
        invoke-static {}, ${eventOwner}->replaying()Z
        move-result v4
        if-eqz v4, :normal_notification
        return-void
        :normal_notification
        nop
    """.trimIndent())

    // This point is reached only after the stock parser and ignored-sender check succeeded.
    val receiverType = "Lio/github/jd1378/otphelper/SmsListener;"
    val receiver = context.mutableClassDefBy(receiverType).methods.single { it.name == "onReceive" }
    val incoming = checkNotNull(receiver.implementation).instructions
    fun incomingRef(index: Int) = (incoming[index] as? ReferenceInstruction)?.reference?.toString()
    val source = incoming.indices.single { i ->
        incomingRef(i) == "packageName" &&
            incomingRef(i + 1) == "Landroid/provider/Telephony\$Sms;->getDefaultSmsPackage(Landroid/content/Context;)Ljava/lang/String;"
    }
    check(receiver.implementation!!.registerCount == 13)
    val originPair = incoming.indices.single { i -> incomingRef(i) == "smsOrigin" }
    val regs = incoming[originPair + 2] as com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
    check(regs.registerE == 1)
    receiver.addInstructions(source, """
        invoke-virtual {p0}, ${receiverType}->a()Lh7/a;
        move-result-object v6
        iget-boolean v7, v6, Lh7/a;->d:Z
        if-nez v7, :remember_sms
        iget-boolean v7, v6, Lh7/a;->e:Z
        if-eqz v7, :skip_observation
        :remember_sms
        invoke-static {v1, v0, v4}, ${eventOwner}->accepted(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
        :skip_observation
        nop
    """.trimIndent())
}
