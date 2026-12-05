package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

internal fun fixCopyOrder(context: BytecodePatchContext) {
    val helper="Lapp/hiro/copysms/CopyOrder;"
    fun hook(name:String, args:List<String>, result:String, vararg regs:Int): BuilderInstruction35c {
        val r=regs.copyOf(5)
        return BuilderInstruction35c(Opcode.INVOKE_STATIC,regs.size,r[0],r[1],r[2],r[3],r[4],
            ImmutableMethodReference(helper,name,args,result))
    }
    for ((type,contextReg) in listOf("SmsListener" to 11,"NotificationListener" to 1)) {
        val method=context.mutableClassDefBy("Lio/github/jd1378/otphelper/$type;").methods.single {
            it.name==if(type=="SmsListener") "onReceive" else "onNotificationPosted"
        }
        val impl=method.implementation!!
        val index=impl.instructions.indices.single { i -> (impl.instructions[i] as? ReferenceInstruction)?.reference?.toString()=="Lapp/hiro/copysms/WorkInput;->fit(Ljava/util/Map;)V" }
        val old=impl.instructions[index] as FiveRegisterInstruction
        if (type=="SmsListener") {
            check(impl.registerCount==13 && old.registerC==1 && contextReg==11)
            // v5 held the Data-builder loop index and is overwritten after Data is built.
            impl.replaceInstruction(index,hook("fit",listOf("Ljava/util/Map;","Landroid/content/Context;","Ln/f3;"),
                "V",old.registerC,contextReg,5))
            method.addInstructions(index, """
                iget-object v5, v10, Lio/github/jd1378/otphelper/SmsListener;->c:Lh7/a;
                iget-object v5, v5, Lh7/a;->c:Ln/f3;
            """.trimIndent())
        } else {
            impl.replaceInstruction(index,hook("fit",listOf("Ljava/util/Map;","Landroid/content/Context;"),"V",old.registerC,contextReg))
        }
    }
    val worker="Lb6/y;"
    val method=context.mutableClassDefBy("Lio/github/jd1378/otphelper/worker/CodeDetectedWorker;").methods.single { it.name=="c" }
    val impl=method.implementation!!
    val ins=impl.instructions
    fun ref(i:Int)=(ins[i] as? ReferenceInstruction)?.reference?.toString()
    fun index(target:String)=ins.indices.single { ref(it)==target }
    val arrival=ins.indices.single { i -> i+1<ins.size && ref(i)=="La7/d0;->Z()Z" &&
        ins[i+1].opcode==Opcode.MOVE_RESULT && (ins[i+1] as OneRegisterInstruction).registerA==19
    }
    val settingsCheck=ins[arrival] as BuilderInstruction35c
    val notify=index("Lc6/y;->Q(Landroid/content/Context;Landroid/os/Bundle;Ljava/lang/String;Z)V")
    val write=index("Lapp/hiro/copysms/ClipboardWrite;->write(Landroid/content/Context;Ljava/lang/String;ZZ)Z")
    val toast=index("Landroid/os/Handler;->post(Ljava/lang/Runnable;)Z")
    impl.replaceInstruction(notify,hook("notify",listOf(worker,"Landroid/os/Bundle;","Ljava/lang/String;","Z"),"V",1,0,4,5))
    impl.replaceInstruction(write,hook("copy",listOf(worker,"Ljava/lang/String;","Z","Z"),"Z",1,5,10,9))
    impl.replaceInstruction(toast,hook("toast",listOf(worker,"Landroid/os/Handler;","Ljava/lang/Runnable;"),"V",1,5,9))
    // Replace the branch target itself, so resumed workers and history-disabled workers also publish their order.
    impl.replaceInstruction(arrival,hook("arrived",listOf(worker),"V",1))
    impl.addInstruction(arrival+1,BuilderInstruction35c(settingsCheck.opcode,settingsCheck.registerCount,
        settingsCheck.registerC,settingsCheck.registerD,settingsCheck.registerE,settingsCheck.registerF,settingsCheck.registerG,
        settingsCheck.reference))
}
