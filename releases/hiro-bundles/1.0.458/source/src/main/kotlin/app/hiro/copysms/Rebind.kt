package app.hiro.copysms

import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.builder.instruction.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.immutable.reference.*

private const val appType = "Lio/github/jd1378/otphelper/"
private const val lifecycleType = "Lapp/hiro/copysms/ListenerLifecycle;"
private const val ctxType = "Landroid/content/Context;"
private const val packageQuery = "Lp3/r;->a(Landroid/content/Context;)Ljava/util/Set;"
private const val setComponent = "Landroid/content/pm/PackageManager;->setComponentEnabledSetting(Landroid/content/ComponentName;II)V"

private fun Instruction.refRebind(): String? = (this as? ReferenceInstruction)?.reference?.toString()

private fun hook(name: String, parameters: List<String>, result: String, first: Int, second: Int = 0) =
    BuilderInstruction35c(Opcode.INVOKE_STATIC, parameters.size, first, second, 0, 0, 0,
        ImmutableMethodReference(lifecycleType, name, parameters, result))

private fun MutableMethodImplementation.bodyRef(target: String) =
    instructions.indices.filter { instructions[it].refRebind() == target }

private fun fixAccessQuery(method: MutableMethod, count: Int) {
    val body = checkNotNull(method.implementation)
    val sites = body.bodyRef(packageQuery)
    check(sites.size == count)
    for (start in sites.reversed()) {
        val ins = body.instructions
        check(ins[start + 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
              ins[start + 2].refRebind() == "${ctxType}->getPackageName()Ljava/lang/String;" &&
              ins[start + 3].opcode == Opcode.MOVE_RESULT_OBJECT &&
              ins[start + 4].refRebind() == "Ljava/util/HashSet;" &&
              ins[start + 5].refRebind() == "Ljava/util/HashSet;->contains(Ljava/lang/Object;)Z" &&
              ins[start + 6].opcode == Opcode.MOVE_RESULT)
        val context = (ins[start] as FiveRegisterInstruction).registerC
        body.replaceInstruction(start, hook("notificationAllowed", listOf(ctxType), "Z", context))
        for (i in start + 5 downTo start + 1) body.removeInstruction(i)
    }
}

internal fun fixRebind(context: BytecodePatchContext) {
    fun method(type: String, name: String) =
        context.mutableClassDefBy(type).methods.single { it.name == name }
    val app = method("${appType}App;", "onCreate")
    app.addInstructions(0, "invoke-static {p0}, $lifecycleType->restoreNotificationComponent($ctxType)V")
    val worker = method("${appType}worker/RebindListenersWorker;", "c")
    val body = checkNotNull(worker.implementation)
    check(body.registerCount == 18)
    val starts = body.bodyRef("${ctxType}->startService(Landroid/content/Intent;)Landroid/content/ComponentName;")
    val changes = body.bodyRef(setComponent)
    check(starts.size == 2 && changes.size == 5 &&
          starts[0] < changes[0] && changes[1] < changes[2] &&
          changes[2] < starts[1] && starts[1] < changes[3])
    for (start in starts) {
        check(body.instructions[start - 1].refRebind() == "Landroid/content/Intent;-><init>(${ctxType}Ljava/lang/Class;)V")
        check(body.instructions[start - 2].refRebind() == "Landroid/content/Intent;")
        for (i in start - 2 .. start) body.replaceInstruction(i, BuilderInstruction10x(Opcode.NOP))
    }
    // Keep the old worker's permission-reminder branches, try/catch labels and suspend state machine.
    // Register the SMS component for the chosen mode even before the grant. Its entry point checks
    // RECEIVE_SMS independently. Granting it in Settings then takes effect immediately.
    for (index in listOf(changes[0], changes[1], changes[3])) {
        body.replaceInstruction(index, BuilderInstruction10x(Opcode.NOP))
    }
    // In the notification-mode branch the stock second argument is the integer 2 (disabled).
    // v0 and v1, which hold temporary PackageManager/ComponentName, are both dead afterwards.
    body.replaceInstruction(changes[2], BuilderInstruction11n(Opcode.CONST_4, 0, 0))
    body.addInstruction(changes[2] + 1, hook("smsMode", listOf(ctxType, "Z"), "V", 4, 0))
    body.replaceInstruction(changes[4] + 1, hook("rebind", listOf(ctxType), "V", 4))

    val smsGate = body.instructions.indices.single { i ->
        body.instructions[i].refRebind() == "Lc6/y;->o(${ctxType}Ljava/lang/String;)I" &&
        i > 0 && body.instructions[i - 1].opcode == Opcode.IF_NE &&
        (body.instructions[i] as FiveRegisterInstruction).registerD == 6
    }
    body.addInstruction(smsGate, BuilderInstruction11n(Opcode.CONST_4, 0, 1))
    body.addInstruction(smsGate + 1, hook("smsMode", listOf(ctxType, "Z"), "V", 4, 0))

    val readChecks = body.bodyRef("Lc6/y;->o(${ctxType}Ljava/lang/String;)I").filter { index ->
        (body.instructions[index] as FiveRegisterInstruction).registerD == 8
    }
    check(readChecks.size == 2 && body.bodyRef("android.permission.READ_SMS").size == 1)
    for (check in readChecks) {
        check(body.instructions[check + 1].opcode == Opcode.MOVE_RESULT &&
              body.instructions[check + 2].opcode == Opcode.IF_NEZ)
        for (i in check .. check + 2) body.replaceInstruction(i, BuilderInstruction10x(Opcode.NOP))
    }

    // Without either post-detection action, SMS mode needs no notification listener grant.
    // All paths keep the settings object in v3. Read the mode constant afresh; the SMS
    // permission-warning path is free to overwrite the previous copy in v1.
    val notice = body.bodyRef("Lp3/r;->a(${ctxType})Ljava/util/Set;").last() - 1
    check(body.instructions[notice].refRebind() == "${appType}NotificationListener;->k:Ljava/util/Set;")
    val originalCheck = body.newLabelForIndex(notice + 1)
    val complete = body.newLabelForIndex(body.instructions.indexOfLast { it.refRebind() == "Lb6/w;" })
    body.replaceInstruction(notice, BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 3, 0, 0, 0, 0,
        ImmutableMethodReference("La7/d0;", "a0", emptyList(), "La7/t;")))
    var n = notice + 1
    body.addInstruction(n++, BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0))
    body.addInstruction(n++, BuilderInstruction21c(Opcode.SGET_OBJECT, 1, ImmutableFieldReference("La7/t;", "f", "La7/t;")))
    body.addInstruction(n++, BuilderInstruction22t(Opcode.IF_NE, 0, 1, originalCheck))
    for (flag in listOf("P", "Q")) {
        body.addInstruction(n++, BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 3, 0, 0, 0, 0,
            ImmutableMethodReference("La7/d0;", flag, emptyList(), "Z")))
        body.addInstruction(n++, BuilderInstruction11x(Opcode.MOVE_RESULT, 0))
        body.addInstruction(n++, BuilderInstruction21t(Opcode.IF_NEZ, 0, originalCheck))
    }
    body.addInstruction(n, BuilderInstruction20t(Opcode.GOTO_16, complete))
    fixAccessQuery(worker, 2)
    val disconnected = method("${appType}NotificationListener;", "onListenerDisconnected")
    fixAccessQuery(disconnected, 1)
    val disconnectedBody = checkNotNull(disconnected.implementation)
    val request = disconnectedBody.bodyRef("Landroid/service/notification/NotificationListenerService;->requestRebind(Landroid/content/ComponentName;)V").single()
    check(disconnectedBody.registerCount == 4)
    disconnectedBody.replaceInstruction(request, hook("rebind", listOf(ctxType), "V", 3))
    fixAccessQuery(method("Lm7/p1;", "u"), 1)

    val sms = method("${appType}SmsListener;", "onReceive")
    sms.addInstructions(0, """
        invoke-static {p1}, $lifecycleType->smsAllowed($ctxType)Z
        move-result v0
        if-nez v0, :allowed
        return-void
        :allowed
        nop
    """.trimIndent())

    // This APK reads only the PDUs in the platform broadcast. An inbox READ_SMS grant
    // is unrelated. Preserve the separate actual grant status, and suppress its unused button.
    val form = checkNotNull(method("Lf6/k;", "u").implementation)
    val readGate = form.instructions.indices.single { i ->
        form.instructions[i].opcode == Opcode.IF_EQZ &&
        (form.instructions[i] as OneRegisterInstruction).registerA == 18 &&
        form.instructions[i + 1].opcode == Opcode.IF_EQZ &&
        (form.instructions[i + 1] as OneRegisterInstruction).registerA == 17
    }
    form.replaceInstruction(readGate, BuilderInstruction10x(Opcode.NOP))
    // In SMS mode the two post-detection actions need notification access; plain
    // detection still finishes without it. Reuse the original failing/success branches.
    val denied = (form.instructions[readGate + 1] as BuilderInstruction21t).target
    val granted = form.newLabelForIndex(readGate + 2)
    val flags = listOf("P", "Q")
    var at = readGate + 2
    // Make a small shared condition block. Keep the old granted label at its original instruction.
    form.addInstruction(at++, BuilderInstruction21t(Opcode.IF_NEZ, 16, granted))
    for (flag in flags) {
        form.addInstruction(at++, BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 5, 0, 0, 0, 0,
            ImmutableMethodReference("La7/d0;", flag, emptyList(), "Z")))
        form.addInstruction(at++, BuilderInstruction11x(Opcode.MOVE_RESULT, 3))
        form.addInstruction(at++, BuilderInstruction21t(Opcode.IF_NEZ, 3, denied))
    }
    val screen = method("${appType}MainActivity;", "onStart")
    screen.addInstructions(1, "invoke-static {p0}, $lifecycleType->onScreenStart(Landroid/app/Activity;)V")
    val toggles = checkNotNull(method("Lm7/f2;", "u").implementation)
    for ((setter, callback) in listOf("o" to "notificationActionToggled", "j" to "dismissActionToggled")) {
        val call = toggles.bodyRef("Lj7/e;->${setter}(ZLm7/f2;)Ljava/lang/Object;").single()
        check(toggles.instructions[call - 2].opcode == Opcode.XOR_INT_2ADDR &&
              (toggles.instructions[call] as FiveRegisterInstruction).registerD == 6)
        toggles.addInstruction(call, hook(callback, listOf("Z"), "V", 6))
    }
    val actionRows = checkNotNull(method("Lm7/f0;", "e").implementation)
    val readFields = actionRows.bodyRef("Lm7/n1;->d:Z")
    check(readFields.size == 2)
    val todo = "Lk7/d;->p(Ljava/lang/String;Ln1/r;ZLjava/lang/String;ZZLg8/c;Lg8/c;Lg8/a;Lb1/u;II)V"
    val readRow = actionRows.bodyRef(todo).first { it > readFields.last() }
    check(actionRows.instructions[readRow].opcode == Opcode.INVOKE_STATIC_RANGE &&
          actionRows.instructions[readRow + 1].opcode == Opcode.CONST &&
          (actionRows.instructions[readRow + 1] as NarrowLiteralInstruction).narrowLiteral == 2131558649)
    actionRows.replaceInstruction(readRow, BuilderInstruction10x(Opcode.NOP))

    // KEEP silently loses a later mode/permission change when the previous worker took its
    // settings snapshot just before the user's change. Queue only rebinds in their own chain.
    val manager = context.mutableClassDefBy("Lb6/l0;").methods.single {
        it.name == "A" && it.parameterTypes == listOf("Ljava/lang/String;", "Lb6/d0;")
    }
    val queue = checkNotNull(manager.implementation)
    val keep = queue.bodyRef("Lb6/n;->e:Lb6/n;").single()
    check(queue.registerCount == 10 && queue.instructions[keep].opcode == Opcode.SGET_OBJECT &&
          (queue.instructions[keep] as OneRegisterInstruction).registerA == 4 &&
          queue.instructions[keep + 1].opcode == Opcode.MOVE_OBJECT &&
          (queue.instructions[keep + 1] as TwoRegisterInstruction).registerB == 8)
    val stock = queue.newLabelForIndex(keep + 1)
    var pos = keep + 1
    queue.addInstruction(pos++, BuilderInstruction21c(Opcode.CONST_STRING, 0, ImmutableStringReference("rebind_listeners_work")))
    queue.addInstruction(pos++, BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 0, 8, 0, 0, 0,
        ImmutableMethodReference("Ljava/lang/String;", "equals", listOf("Ljava/lang/Object;"), "Z")))
    queue.addInstruction(pos++, BuilderInstruction11x(Opcode.MOVE_RESULT, 0))
    queue.addInstruction(pos++, BuilderInstruction21t(Opcode.IF_EQZ, 0, stock))
    queue.addInstruction(pos, BuilderInstruction21c(Opcode.SGET_OBJECT, 4,
        ImmutableFieldReference("Lb6/n;", "g", "Lb6/n;")))
}
