package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val smsActions = "Lapp/hiro/copysms/SmsNotificationActions;"

internal fun fixSmsActions(context: BytecodePatchContext) {
    val type = "Lio/github/jd1378/otphelper/NotificationListener;"
    val listener = context.mutableClassDefBy(type)
    val bridge = "Lapp/hiro/copysms/SmsActionSettings;"
    check(bridge !in listener.interfaces && listener.methods.none { it.name == "smsActionFlags" })
    listener.interfaces.add(bridge)
    val impl = MutableMethodImplementation(4)
    impl.addInstruction(BuilderInstruction11x(Opcode.RETURN, 0))
    val live = ImmutableMethod(type, "smsActionFlags", emptyList(), "I", AccessFlags.PUBLIC.value,
        emptySet(), emptySet(), impl).toMutable()
    live.addInstructions(0, """
        const-string v0, "android.permission.RECEIVE_SMS"
        invoke-virtual {p0, v0}, Landroid/content/Context;->checkSelfPermission(Ljava/lang/String;)I
        move-result v0
        if-nez v0, :off
        invoke-virtual {p0}, ${type}->a()Lh7/a;
        move-result-object v0
        iget-object v1, v0, Lh7/a;->f:La7/t;
        sget-object v2, La7/t;->f:La7/t;
        if-ne v1, v2, :off
        iget-boolean v1, v0, Lh7/a;->d:Z
        shl-int/lit8 v1, v1, 1
        iget-boolean v2, v0, Lh7/a;->e:Z
        or-int v0, v1, v2
        return v0
        :off
        const/4 v0, 0x0
    """.trimIndent())
    check(listener.methods.add(live))
    val method = listener.methods.single { it.name == "onNotificationPosted" && it.parameterTypes.size == 1 }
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
    // Enter the common ignored-rule lookup with 2 for an SMS claim and 1 for
    // a stock notification detection. v15 is dead after the parser and is not
    // used by the query, so its saved origin survives a concurrent mode change.
    body.addInstruction(consume + 7, BuilderInstruction22b(Opcode.SHL_INT_LIT8, 3, 3, 1))
    body.addInstruction(consume + 8, BuilderInstruction30t(Opcode.GOTO_32, actIfMatched))
    val shared = code.indices.single { i ->
        code[i].opcode == Opcode.IF_EQZ && i + 1 < code.size && ref(i + 1) == "La7/v;"
    }
    method.addInstructions(shared + 1, "move v15, v3")

    // The original ignored branch returns before apply(). Release the provisional SMS
    // reservation there so an allowed tag/id can still match this delivered message.
    val ignoredEntry = code.indices.single { ref(it) == "notification in ignored list, no actions, pkg=" } - 1
    check(code[ignoredEntry].opcode == Opcode.NEW_INSTANCE &&
        code[ignoredEntry-1].opcode == Opcode.IF_EQZ && ref(ignoredEntry) == "Ljava/lang/StringBuilder;")
    method.addInstructions(ignoredEntry, """
        const/4 v3, 0x2
        if-ne v15, v3, :ignored_notification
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
    val smsEffects = BuilderInstruction11n(Opcode.CONST_4, 6, 2)
    body.addInstruction(at++, smsEffects)
    // Install the destination first so dexlib can bind the forward branch to it.
    body.addInstruction(at, BuilderInstruction10x(Opcode.NOP))
    val smsEffectTarget = body.newLabelForIndex(at)
    body.addInstruction(at++, BuilderInstruction22t(Opcode.IF_EQ, 15, 6, smsEffectTarget))
    body.addInstruction(at++, BuilderInstruction22c(Opcode.IGET_OBJECT, 6, 4,
        ImmutableFieldReference("Lh7/a;", "f", "La7/t;")))
    body.addInstruction(at++, BuilderInstruction21c(Opcode.SGET_OBJECT, 9,
        ImmutableFieldReference("La7/t;", "e", "La7/t;")))
    body.addInstruction(at++, BuilderInstruction22t(Opcode.IF_EQ, 6, 9, legacy))
    body.addInstruction(at++, BuilderInstruction30t(Opcode.GOTO_32, release))
    at++ // nop at smsEffectTarget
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
    // A temporarily unavailable role service carries no authority for notification actions.
    // The already delivered SMS can still use the worker's existing missing-source handling.
    val roleLookup = incoming[source + 1] as com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
    receiver.replaceInstruction(source + 1,
        "invoke-static {v${roleLookup.registerC}}, $smsActions->defaultSmsPackage(Landroid/content/Context;)Ljava/lang/String;")
    receiver.addInstructions(source, """
        invoke-virtual {p0}, ${receiverType}->a()Lh7/a;
        move-result-object v6
        iget-boolean v7, v6, Lh7/a;->d:Z
        if-nez v7, :remember_sms
        iget-boolean v7, v6, Lh7/a;->e:Z
        if-eqz v7, :skip_observation
        :remember_sms
        invoke-static {v8, v0, v4}, ${eventOwner}->accepted(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
        :skip_observation
        nop
    """.trimIndent())
    // Keep the raw key in v8 for notification matching. The stock localized label
    // still goes to ignore rules, history and UI. v8 is reassigned for each group.
    val fallback = incoming.indices.single { i ->
        incomingRef(i) == "Landroid/content/Context;->getString(I)Ljava/lang/String;" &&
            incoming[i - 1].opcode == Opcode.CONST && incomingRef(i - 4) == "Lp8/h;->i0(Ljava/lang/CharSequence;)Z"
    }
    val resource = (incoming[fallback - 1] as com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction).narrowLiteral
    val key = incoming.indices.single { incomingRef(it) == "Ljava/util/Map\$Entry;->getKey()Ljava/lang/Object;" }
    val remember = incoming.indices.single { incomingRef(it) == "${eventOwner}->accepted(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V" }
    check(fallback < key && key < remember && incoming[key + 2].opcode == Opcode.CHECK_CAST &&
            (incoming[key + 2] as OneRegisterInstruction).registerA == 1)
    check((key + 3 until remember).none { i ->
        (incoming[i] as? OneRegisterInstruction)?.registerA == 8
    })
    receiver.replaceInstruction(fallback,
        "invoke-static {v11, v6}, Lapp/hiro/copysms/DeliveryRules;->unknownOriginKey(Landroid/content/Context;I)Ljava/lang/String;")
    receiver.addInstructions(key + 3, """
        move-object v8, v1
        if-nez v1, :display_origin
        const v1, $resource
        invoke-virtual {v11, v1}, Landroid/content/Context;->getString(I)Ljava/lang/String;
        move-result-object v1
        :display_origin
        nop
    """.trimIndent())

}
