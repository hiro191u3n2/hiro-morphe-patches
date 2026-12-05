package app.hiro.copysms

import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

internal fun fixReceiverCommit(context: BytecodePatchContext) {
    fun body(type: String, method: String) = context.classDefBy(type).methods.single { it.name == method }.implementation!!.instructions
    fun refs(type: String, method: String) = body(type,method).mapNotNull { (it as? ReferenceInstruction)?.reference?.toString() }
    // In this R8 version the public enqueue() wrapper discards the Operation. Its
    // internal serial executor runs the transaction to completion. A subsequent queue
    // entry can acknowledge system delivery without waiting for the worker itself.
    check("Lc6/p;->f0()Lb6/b0;" in refs("Lb6/l0;", "z"))
    val enqueue = refs("Lc6/p;", "f0")
    val queue = enqueue.indexOf("Lc6/w;->h:Ll6/b;")
    check(queue >= 0 && enqueue[queue + 1] == "Ll6/b;->a:Li5/f0;" &&
            enqueue.drop(queue).any { it.startsWith("Lb6/l0;->J(") })
    check("Ljava/util/concurrent/Executor;->execute(Ljava/lang/Runnable;)V" in refs("Lb6/g0;", "a"))
    check("Ljava/util/ArrayDeque;->offer(Ljava/lang/Object;)Z" in refs("Li5/f0;", "execute"))
    val adapter = ImmutableMethodReference("Lapp/hiro/copysms/WorkCommit;", "enqueue",
            listOf("Landroid/content/BroadcastReceiver;", "Lb6/l0;", "Lb6/d0;"), "V")
    for (type in listOf("SmsListener","NotifActionReceiver")) {
        val method = context.mutableClassDefBy("Lio/github/jd1378/otphelper/$type;").methods.single { it.name=="onReceive" }
        val code = method.implementation!!
        val at = code.instructions.indices.single { i -> (code.instructions[i] as? ReferenceInstruction)?.reference?.toString()=="Lb6/l0;->z(Lb6/d0;)V" }
        val old = code.instructions[at] as FiveRegisterInstruction
        val receiverRegister = code.registerCount - 3
        check(old.opcode==Opcode.INVOKE_VIRTUAL && old.registerCount==2)
        code.replaceInstruction(at, BuilderInstruction35c(Opcode.INVOKE_STATIC,3,
                receiverRegister,old.registerC,old.registerD,0,0,adapter))
    }
}
