package app.hiro.copysms

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val ruleSettings = "Lapp/hiro/copysms/RuleSettings;"
private const val ruleLists = "Ljava/util/List;Ljava/util/List;Ljava/util/List;"

internal fun fixRuleSettings(context: BytecodePatchContext) {
    val collector = context.mutableClassDefBy("Ld5/d;").methods.single { it.name == "b" }
    val body = checkNotNull(collector.implementation)
    val ins = body.instructions
    fun ref(at: Int) = (ins[at] as? ReferenceInstruction)?.reference.toString()
    val allocation = ins.indices.single { ins[it].opcode == Opcode.NEW_INSTANCE && ref(it) == "Ln/f3;" }
    val construct = ins.indices.single { ref(it) == "Ln/f3;-><init>(${ruleLists})V" }
    check(allocation < construct && ref(construct + 1) == "Lh7/a;->c:Ln/f3;" && body.registerCount == 8)
    val stores = listOf("Lh7/a;->d:Z", "Lh7/a;->e:Z").map { target ->
        ins.indices.single { ins[it].opcode == Opcode.IPUT_BOOLEAN && ref(it) == target }
    }
    for (store in stores.sortedDescending()) {
        val write = ins[store] as TwoRegisterInstruction
        check(write.registerA == 0 && write.registerB == 7 && ins[store - 1].opcode == Opcode.MOVE_RESULT)
        collector.addInstructions(store, """
            iget-object v1, v7, Lh7/a;->c:Ln/f3;
            invoke-static {v0, v1}, $ruleSettings->enabled(ZLn/f3;)Z
            move-result v0
        """.trimIndent())
    }
    collector.replaceInstruction(allocation, "nop")
    collector.replaceInstruction(construct, "invoke-static {v1, v2, v3}, $ruleSettings->compile(${ruleLists})Ln/f3;")
    collector.addInstructions(construct + 1, "move-result-object v0")
}
