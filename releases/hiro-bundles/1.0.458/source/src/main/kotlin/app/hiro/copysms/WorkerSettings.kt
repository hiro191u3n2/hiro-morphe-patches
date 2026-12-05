package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.util.proxy.mutableTypes.MutableField
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableField

/** Refresh the enabled actions after Room genuinely yielded the worker coroutine. */
internal fun refreshAfterSuspendedHistory(context: BytecodePatchContext) {
    val workerType = "Lio/github/jd1378/otphelper/worker/CodeDetectedWorker;"
    val continuationType = "Lq7/a;"
    val fieldName = "hiroPendingHistoryResult"
    val continuation = context.mutableClassDefBy(continuationType)
    check(continuation.fields.none { it.name == fieldName })
    continuation.fields.add(MutableField(ImmutableField(continuationType, fieldName, "Ljava/lang/Object;",
        AccessFlags.PUBLIC.value, null, emptySet(), emptySet())))
    val method = context.mutableClassDefBy(workerType).methods.single { it.name == "c" }
    val impl = checkNotNull(method.implementation)
    val ops = impl.instructions
    fun ref(i: Int) = (ops[i] as? ReferenceInstruction)?.reference.toString()
    val switch = ops.indices.single { i -> ref(i) == "$continuationType->s:I" &&
        ops[i].opcode == Opcode.IGET && ops[i + 5].opcode == Opcode.IF_EQZ }
    check(impl.registerCount == 31 &&
        (0 until switch).any { ref(it) == "$continuationType->q:Ljava/lang/Object;" } &&
        ops.any { (it as? ReferenceInstruction)?.reference.toString() == "Lj7/e;->k(Ly7/c;)Ljava/lang/Object;" })
    val pending = "$continuationType->$fieldName:Ljava/lang/Object;"
    // 3 is the app's resumed insert, 4 its final delay. State 5 owns a second suspendable
    // fetch without performing the database insert twice. No SMS text is added to the frame.
    method.addInstructions(switch + 5, """
        const/4 v12, 0x5
        if-eq v5, v12, :new_settings
        if-ne v5, v14, :stock
        sget v12, Landroid/os/Build${'$'}VERSION;->SDK_INT:I
        const/16 v11, 37
        if-lt v12, v11, :stock
        invoke-static {v0}, Lapp/hiro/copysms/WorkerFallback;->resumeHistory(Ljava/lang/Object;)Ljava/lang/Object;
        move-result-object v0
        iput-object v0, v10, $pending
        const/4 v5, 0x5
        iput v5, v10, $continuationType->s:I
        iget-object v12, v1, $workerType->h:Lj7/e;
        invoke-interface {v12, v10}, Lj7/e;->k(Ly7/c;)Ljava/lang/Object;
        move-result-object v0
        if-ne v0, v4, :new_settings
        return-object v4
        :new_settings
        invoke-static {v0}, Lc6/y;->Z(Ljava/lang/Object;)V
        check-cast v0, La7/d0;
        invoke-virtual {v0}, La7/d0;->a0()La7/t;
        move-result-object v11
        iget-boolean v12, v10, $continuationType->n:Z
        if-eqz v12, :notification_mode
        sget-object v12, La7/t;->f:La7/t;
        goto :check_mode
        :notification_mode
        sget-object v12, La7/t;->e:La7/t;
        :check_mode
        if-eq v11, v12, :resume_work
        new-instance v0, Lb6/w;
        invoke-direct {v0}, Lb6/w;-><init>()V
        return-object v0
        :resume_work
        iget-object v11, v10, $continuationType->m:La7/d0;
        invoke-static {v11, v0}, Lapp/hiro/copysms/WorkerSettings;->remaining(La7/d0;La7/d0;)La7/d0;
        move-result-object v0
        iput-object v0, v10, $continuationType->m:La7/d0;
        iget-object v0, v10, $pending
        const/4 v11, 0x0
        iput-object v11, v10, $pending
        move v5, v14
        :stock
        nop
    """.trimIndent())
}
