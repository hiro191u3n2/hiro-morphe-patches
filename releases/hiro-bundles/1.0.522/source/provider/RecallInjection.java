package app.hiro.knot.patches;

import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;

/** All anchors validated against both released Knot APKs, with and without other Hiro providers. */
final class RecallInjection {
    static final String K="Lapp/zipper/knot/", U=K+"hooks/UnsendProtector;", CFG=K+"LineVersion$Config;";
    static final String CHAIN="Lio/github/libxposed/api/XposedInterface$Chain;";
    static final String OBJ="Ljava/lang/Object;",STR="Ljava/lang/String;",VIEW="Landroid/view/View;",
        TXT="Landroid/widget/TextView;", FRAME="Landroid/widget/FrameLayout;", MAP="Ljava/util/Map;";
    private static void require(boolean ok,String where) {
        if(!ok) throw new IllegalStateException("Knot recall: incompatible "+where);
    }
    static MutableMethodImplementation method(BytecodePatchContext c,String name,int regs) {
        for(MutableMethod m:c.mutableClassDefBy(U).getMethods()) if(m.getName().equals(name)) {
            MutableMethodImplementation b=m.getImplementation();
            require(b!=null && b.getRegisterCount()==regs,name);
            for(Instruction i:b.getInstructions()) if(i instanceof ReferenceInstruction)
                require(!((ReferenceInstruction)i).getReference().toString().startsWith(K+"Recall"),name);
            return b;
        }
        throw new IllegalStateException("Knot recall: missing "+name);
    }
    static int anchor(MutableMethodImplementation b,int target,Opcode type,String match) {
        int i=0,offset=0;
        for(Instruction ins:b.getInstructions()){
            if(offset==target) {
                require(ins.getOpcode()==type && (match==null || (ins instanceof ReferenceInstruction &&
                    ((ReferenceInstruction)ins).getReference().toString().contains(match))),type+" at "+target);
                return i;
            }
            offset+=ins.getCodeUnits();i++;
        }
        throw new IllegalStateException("Knot: missing operation "+target);
    }
    static BuilderInstruction35c call(String owner,String method,String type,int[] registers,String... args) {
        int[] r=Arrays.copyOf(registers,5);
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,registers.length,r[0],r[1],r[2],r[3],r[4],
            new ImmutableMethodReference(K+owner+";",method,Arrays.asList(args),type));
    }
    static void guard(MutableMethodImplementation b,int at,BuilderInstruction call,int result,BuilderInstruction exit) {
        Label next=b.newLabelForIndex(at);
        b.addInstruction(at,call);
        b.addInstruction(at+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,result));
        b.addInstruction(at+2,new BuilderInstruction21t(Opcode.IF_EQZ,result,next));
        b.addInstruction(at+3,exit);
    }
    static void apply(BytecodePatchContext c) {
        // A null result from handleDestroyHandler hands the original, untouched operation to LINE once.
        MutableMethodImplementation callback=method(c,"lambda$hookSingleHandlerClass$0",4);
        anchor(callback,0x22,Opcode.INVOKE_INTERFACE,CHAIN+"->proceed()");
        int branch=anchor(callback,0x0c,Opcode.IF_EQZ,null);
        require(((OffsetInstruction)callback.getInstructions().get(branch)).getCodeOffset()==0x16,"handler fallback");
        MutableMethodImplementation op=method(c,"handleDestroyHandler",7);
        anchor(op,0x09,Opcode.INVOKE_STATIC,U+"->getMessageId");
        int at=anchor(op,0x0d,Opcode.CONST_STRING,"handler");
        guard(op,at,call("RecallPolicy","nativeOperation","Z",new int[]{4,5,2},OBJ,CFG,STR),3,
            new BuilderInstruction11x(Opcode.RETURN_OBJECT,1));

        MutableMethodImplementation convert=method(c,"handleIncomingMessageConversion",9);
        // Check type before Kotlin rewrites it. Leave ordinary UNSENT/UNSENT_NO_MARK untouched.
        at=anchor(convert,0x46,Opcode.INVOKE_VIRTUAL,OBJ+"->toString");
        guard(convert,at,call("RecallPolicy","nativeType","Z",new int[]{6,0,4},OBJ,STR,OBJ),5,
            new BuilderInstruction10x(Opcode.RETURN_VOID));
        at=anchor(convert,0x25,Opcode.INVOKE_INTERFACE,MAP+"->containsKey");
        guard(convert,at,call("RecallPolicy","nativeMap","Z",new int[]{6,0,1},OBJ,STR,MAP),4,
            new BuilderInstruction10x(Opcode.RETURN_VOID));

        // Undo any prior visual changes before LINE binds different content to a recycled holder.
        MutableMethodImplementation hook=method(c,"lambda$hookViewHolderBinding$0",4);
        anchor(hook,0,Opcode.INVOKE_INTERFACE,CHAIN+"->proceed()");
        hook.addInstruction(0,new BuilderInstruction35c(Opcode.INVOKE_INTERFACE,1,3,0,0,0,0,
            new ImmutableMethodReference(CHAIN,"getThisObject",Collections.emptyList(),OBJ)));
        hook.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,0));
        hook.addInstruction(2,call("RecallRows","before","V",new int[]{0},OBJ));

        MutableMethodImplementation row=method(c,"handleViewHolderBinding",8);
        int hold=anchor(row,0x4f,Opcode.IGET_OBJECT,CFG+"->unsend");
        anchor(row,0x4b,Opcode.INVOKE_INTERFACE,CHAIN+"->getThisObject");
        int mark=anchor(row,0x59,Opcode.CHECK_CAST,VIEW);
        row.addInstruction(mark+1,call("RecallRows","bind","V",new int[]{6,7},OBJ,VIEW));
        row.addInstruction(hold,new BuilderInstruction12x(Opcode.MOVE_OBJECT,6,7));

        // Style immediately and skip just the native drawable on the later posted task.
        // Preserve Knot's existing timestamp click action for viewing the recall time.
        MutableMethodImplementation start=method(c,"applyUnsendIndicator",11);
        start.addInstruction(0,call("RecallRows","show","Z",new int[]{8,10},TXT,STR));
        MutableMethodImplementation indicator=method(c,"lambda$applyUnsendIndicator$0",6);
        int draw=anchor(indicator,0x08,Opcode.INVOKE_VIRTUAL,"->setCompoundDrawables(");
        Label click=indicator.newLabelForIndex(anchor(indicator,0x0e,Opcode.NEW_INSTANCE,"UnsendProtector$$ExternalSyntheticLambda0"));
        indicator.addInstruction(draw,call("RecallRows","show","Z",new int[]{1,2},TXT,STR));
        indicator.addInstruction(draw+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        indicator.addInstruction(draw+2,new BuilderInstruction21t(Opcode.IF_NEZ,0,click));
        // Re-establish the null drawable register (the conditional result has type boolean).
        indicator.addInstruction(draw+3,new BuilderInstruction11n(Opcode.CONST_4,0,0));

        MutableMethodImplementation badge=method(c,"setBadge",5);
        at=anchor(badge,0x15,Opcode.IF_NEZ,null);
        anchor(badge,0x11,Opcode.INVOKE_INTERFACE,MAP+"->containsKey");
        badge.addInstruction(at,call("RecallRows","nativeBadge","Z",new int[]{2,3,4},"Z",FRAME,OBJ));
        badge.addInstruction(at+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,2));
        badge.addInstruction(0,call("RecallRows","clearCell","V",new int[]{3},FRAME));
    }
}
