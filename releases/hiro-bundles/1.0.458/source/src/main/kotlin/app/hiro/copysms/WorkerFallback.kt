package app.hiro.copysms

import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

internal fun fixWorkerFallback(context: BytecodePatchContext) {
    val method = context.mutableClassDefBy("Lio/github/jd1378/otphelper/worker/CodeDetectedWorker;")
        .methods.single { it.name == "c" && it.parameterTypes == listOf("Lw7/c;") }
    val code = requireNotNull(method.implementation)
    val ins = code.instructions
    fun ref(i:Int) = (ins[i] as? ReferenceInstruction)?.reference?.toString()
    val owner = "Lapp/hiro/copysms/WorkerFallback;"
    fun redirect(i:Int, name:String, args:List<String>, result:String) {
        val old = ins[i] as FiveRegisterInstruction
        check(old.opcode == Opcode.INVOKE_STATIC && old.registerCount == args.size)
        code.replaceInstruction(i, BuilderInstruction35c(Opcode.INVOKE_STATIC, old.registerCount,
                old.registerC, old.registerD, old.registerE, old.registerF, old.registerG,
                ImmutableMethodReference(owner,name,args,result)))
    }
    val toast = ins.indices.single { ref(it) == "Lapp/hiro/copysms/CopyOrder;->toast(Lb6/y;Landroid/os/Handler;Ljava/lang/Runnable;)V" }
    val transaction = ins.indices.single { ref(it) == "La/a;->H(Li5/v;ZZLg8/c;Lw7/c;)Ljava/lang/Object;" }
    val resume = ins.indices.single { i ->
        i > 0 && ref(i-1) == "Lq7/a;->g:Lh8/v;" && ref(i) == "Lc6/y;->Z(Ljava/lang/Object;)V" &&
            i+4 < ins.size && ins[i+1].opcode == Opcode.MOVE_FROM16 && ins[i+2].opcode == Opcode.MOVE_OBJECT &&
            ins[i+4].opcode == Opcode.GOTO_16
    }
    // Only the Room insert's labeled continuation restores the String fields h/i/j, then the code holder g.
    check(ref(resume-2) == "Lq7/a;->h:Ljava/lang/String;" && ref(resume-3) == "Lq7/a;->i:Ljava/lang/String;")
    check(resume < transaction && transaction < toast)
    val originalToast = ins[toast] as FiveRegisterInstruction
    check(originalToast.registerCount == 3 && originalToast.registerC == 1)
    code.replaceInstruction(toast, BuilderInstruction35c(Opcode.INVOKE_STATIC, 4,
        originalToast.registerC, originalToast.registerD, originalToast.registerE, 14, 0,
        ImmutableMethodReference(owner, "toast",
            listOf("Lb6/y;", "Landroid/os/Handler;", "Ljava/lang/Runnable;", "Z"), "V")))
    redirect(transaction,"insert",listOf("Li5/v;","Z","Z","Lg8/c;","Lw7/c;"),"Ljava/lang/Object;")
    val resultRegister=(ins[resume] as FiveRegisterInstruction).registerC
    redirect(resume,"resumeHistory",listOf("Ljava/lang/Object;"),"Ljava/lang/Object;")
    code.addInstruction(resume+1, BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, resultRegister))
    refreshAfterSuspendedHistory(context)
}
