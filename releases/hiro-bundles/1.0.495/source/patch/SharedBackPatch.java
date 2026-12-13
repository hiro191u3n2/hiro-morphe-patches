/* Copyright 2026 Hiro contributors. SPDX-License-Identifier: GPL-3.0-only */
package app.hiro.tiktoklink4813.patches;

import java.util.*;
import app.morphe.patcher.patch.BytecodePatchContext;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;

/** A gate after the native detail's key/comment/child consumers, before navigation. */
public final class SharedBackPatch {
    public static final String OWNER="Lcom/ss/android/ugc/aweme/detail/ui/saf/DetailSafRootFragment;";
    public static final String RUNTIME="Lapp/hiro/tiktoklink/runtime/SharedLinkExit;";
    public static final String BACK_SHA="cb096e38e59a24ef098e05e053e707396062dece76ad57e6bab2dea8eb8ff8e6";
    public static final String RETURN_SHA="2dd243b53ca1c0e3a3f48bb4126384f63f56c5abe8a65a8c367661d80297af5a";
    public static final String RESUME_SHA="511aa3f2ad85defdd4f0461375bd030f251978d25a7442f8804f78a477e478c4";
    public static final String DESTROY_SHA="1d0ddb52453a123edeb17cb62d88cdea76a3c74a634952840c5544cf289a1e79";
    public static final String ROUTE_SHA="fde5162b873a99568b2588751f0fbafd432c4dfe184a3ce566e3f9cee4e7ed09";
    private static final String OBJECT="Ljava/lang/Object;",INTENT="Landroid/content/Intent;",URI="Landroid/net/Uri;";
    private SharedBackPatch() {}
    private static void require(boolean ok,String why) { TikTokLinkDirectPatch.require(ok,why); }
    private static MutableMethod pin(BytecodePatchContext c,String name,String result,String sha,int registers) {
        MutableMethod m=TikTokLinkDirectPatch.method(c,OWNER,name,result);
        require(sha.equals(FastRoutePatch.fingerprint(m)),"native shared-Back full-method fingerprint differs: "+name);
        require(m.getImplementation().getRegisterCount()==registers,"native shared-Back register layout differs: "+name);
        return m;
    }
    private static void runtime(BytecodePatchContext c,String name,String result,String...parameters) {
        Method m=TikTokLinkDirectPatch.method(c,RUNTIME,name,result,parameters);
        require((m.getAccessFlags()&9)==9,"missing public static shared-link runtime method: "+name);
    }
    private static int at(List<Instruction> body,int address) {
        int pc=0;for(int i=0;i<body.size();i++){if(pc==address)return i;pc+=body.get(i).getCodeUnits();}
        throw new IllegalStateException("missing shared-Back native address "+address);
    }
    public static Plan prepare(BytecodePatchContext c) {
        runtime(c,"prepare","V",INTENT,URI);runtime(c,"transfer","V",INTENT,INTENT);
        runtime(c,"isPrepared","Z",INTENT);runtime(c,"bind","V",OBJECT);runtime(c,"forget","V",OBJECT);
        runtime(c,"tryExit","Z",OBJECT);runtime(c,"suppressNativeReturn","Z",OBJECT);
        MutableMethod back=pin(c,"onBackPressed","Z",BACK_SHA,7);
        MutableMethod returning=pin(c,"fZ","V",RETURN_SHA,25);
        MutableMethod resume=pin(c,"onResume","V",RESUME_SHA,12);
        MutableMethod destroy=pin(c,"onDestroy","V",DESTROY_SHA,15);
        pin(c,"hZ",INTENT,ROUTE_SHA,2);
        List<Instruction> code=TikTokLinkDirectPatch.code(back);
        int gate=at(code,0x00b3);Instruction target=code.get(gate);
        require(gate==94&&target.getOpcode()==Opcode.INVOKE_INTERFACE
                &&"LX/0LMe;->LJIIL()V".equals(TikTokLinkDirectPatch.ref(target))
                &&((FiveRegisterInstruction)target).getRegisterCount()==1
                &&((FiveRegisterInstruction)target).getRegisterC()==0,"native child navigation boundary changed");
        require(code.get(93).getOpcode()==Opcode.IF_EQZ&&((OneRegisterInstruction)code.get(93)).getRegisterA()==0
                &&((OffsetInstruction)code.get(93)).getCodeOffset()==-37,"native valid-child fallback changed");
        require(code.get(95).getOpcode()==Opcode.GOTO&&((OffsetInstruction)code.get(95)).getCodeOffset()==-42
                &&code.get(at(code,0x008c)).getOpcode()==Opcode.CONST_4
                &&((NarrowLiteralInstruction)code.get(at(code,0x008c))).getNarrowLiteral()==1,
                "native navigation consumed result changed");
        List<Instruction> life=TikTokLinkDirectPatch.code(resume);
        require(life.size()==107&&life.get(106).getOpcode()==Opcode.RETURN_VOID,"native resume completion changed");
        // Both lifecycle methods are Fragment methods; OneBack's Activity wrappers
        // cannot rename them. Preserve all original instructions and switch alignment.
        return new Plan(back,returning,resume,destroy,gate);
    }
    private static BuilderInstruction invoke(String name,String result,int receiver) {
        ImmutableMethodReference ref=new ImmutableMethodReference(RUNTIME,name,Collections.singletonList(OBJECT),result);
        if(receiver<16)return new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,receiver,0,0,0,0,ref);
        return new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE,receiver,1,ref);
    }
    public static final class Plan {
        private final MutableMethod back,returning,resume,destroy;private final int gate;
        private Plan(MutableMethod b,MutableMethod r,MutableMethod s,MutableMethod d,int g) {
            back=b;returning=r;resume=s;destroy=d;gate=g;
        }
        public void apply() {
            MutableMethodImplementation b=back.getImplementation();
            Label nativeCall=b.newLabelForIndex(gate);
            b.addInstruction(gate,invoke("tryExit","Z",6));
            b.addInstruction(gate+1,new BuilderInstruction11x(Opcode.MOVE_RESULT,1));
            b.addInstruction(gate+2,new BuilderInstruction21t(Opcode.IF_EQZ,1,nativeCall));
            b.addInstruction(gate+3,new BuilderInstruction11x(Opcode.RETURN,3));

            b=returning.getImplementation();Label nativeReturn=b.newLabelForIndex(0);
            b.addInstruction(0,invoke("suppressNativeReturn","Z",24));
            b.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
            b.addInstruction(2,new BuilderInstruction21t(Opcode.IF_EQZ,0,nativeReturn));
            b.addInstruction(3,new BuilderInstruction10x(Opcode.RETURN_VOID));

            // Existing branches target the final RETURN. Replace that instruction
            // so every arrival executes bind; inserting before it would be skipped.
            b=resume.getImplementation();b.replaceInstruction(106,invoke("bind","V",11));
            b.addInstruction(107,new BuilderInstruction10x(Opcode.RETURN_VOID));
            b=destroy.getImplementation();b.addInstruction(0,invoke("forget","V",14));
            b.addInstruction(1,new BuilderInstruction10x(Opcode.NOP)); // Four code units retain switch-payload alignment.
            System.out.println("HIRO_LINK_DIRECT shared-detail Back gate after native consumers; lifecycle-bound issued session; no additional Back callback");
        }
    }
}
