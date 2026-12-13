/* Copyright 2026 Hiro contributors. SPDX-License-Identifier: GPL-3.0-only
 * Native contracts audited against the original global TikTok 48.1.3 APK:
 * 48.1.3 4836d67b9e7debea0fe4e760fbbb17e49059311eec3578ad05cb1984dd064a10
 * Structural anchors are checked before any writes. Missing contracts fail patching.
 */
package app.hiro.tiktok4813.patches;

import java.io.InputStream;
import java.util.*;
import java.util.function.Supplier;

import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.extensions.InstructionExtensions;
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import app.morphe.patcher.util.smali.ExternalLabel;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;

/** Reimplemented native hooks; independent of upstream Settings and extension load order. */
public final class TikTok4813LegacyPatches {
    public static final String RUNTIME = "Lapp/hiro/tiktok4753/runtime/LegacyHooks;";
    private static final String VIEW = "Landroid/view/View;";
    private static final String AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;";
    private static final String PRIORITY = "Lcom/ss/android/ugc/feed/platform/componentmanager/data/FeedComponentPriorityData;";
    private static final String BUBBLE = "Lcom/ss/android/ugc/aweme/base/ui/assem/FeedSkylightBubbleAssem;";
    private static final String LEFT = "Lcom/ss/android/ugc/feed/platform/cell/interact/info/InteractInfoAreaComponent;";
    private static final String UPVOTE = "Lcom/ss/android/ugc/aweme/upvote/detail/whitebar/UpvoteVideoAssemNew;";
    private static final InstructionExtensions EDIT = InstructionExtensions.INSTANCE;
    /** Each name below was resolved from the 48.1.3 APK's native instructions.
     * Admission checks the exact package/version; each action also checks structural anchors. */
    private static final class Contract {
        final String leftId,anchor,button,storyToggle,storyScene;
        Contract() {
            leftId="vf";
            anchor="LX/0BIt;";
            button="LX/05rH;";
            storyToggle="Gs";
            storyScene="Es";
        }
    }
    private static final Contract CONTRACT_4813 = new Contract();
    private static Contract contract(BytecodePatchContext c) {
        validate(c);
        return CONTRACT_4813;
    }
    private TikTok4813LegacyPatches() {}
    interface Action { void run(BytecodePatchContext c); }
    public static List<Compatibility> compatibility() {
        return Collections.singletonList(new Compatibility("com.zhiliaoapp.musically", "TikTok", null, null, (Integer)null, null,
            Collections.singletonList(new AppTarget("48.1.3",null,false,23,null)), FormFactor.MOBILE));
    }
    public static void validate(BytecodePatchContext c) {
        require("com.zhiliaoapp.musically".equals(c.getPackageMetadata().getPackageName()) &&
            "48.1.3".equals(c.getPackageMetadata().getVersionName()), "requires the original global TikTok 48.1.3");
    }
    // Morphe merges a BytecodePatch extension before running that patch's execute
    // block. A separate extension-free dependency rejects forced mismatches first.
    private static final BytecodePatch TARGET_ADMISSION = new BytecodePatch(null, null, false,
        compatibility(), Collections.emptySet(), Collections.emptySet(), Collections.emptyList(),
        new Function1<BytecodePatchContext,Unit>() {public Unit invoke(BytecodePatchContext c){validate(c);return Unit.INSTANCE;}}, null, null, null);
    private static final BytecodePatch RUNTIME_PATCH = new BytecodePatch(null, null, true,
        compatibility(), Collections.<Patch>singleton(TARGET_ADMISSION), Collections.emptySet(), Collections.singletonList(() -> Collections.singletonList(new Supplier<InputStream>() {
            public InputStream get() { InputStream value=TikTok4813LegacyPatches.class.getResourceAsStream("/extensions/hiro_tiktok4753.mpe");
                require(value!=null,"missing independent runtime");return value; }
        })), new Function1<BytecodePatchContext,Unit>() { public Unit invoke(BytecodePatchContext c) {validate(c);return Unit.INSTANCE;} }, null, null, null);
    private static BytecodePatch patch(String name,String description,final Action action) {
        return patch(true,name,description,action);
    }
    private static BytecodePatch patch(boolean enabled,String name,String description,final Action action) {
        return new BytecodePatch(name,description,enabled,compatibility(),Collections.<Patch>singleton(RUNTIME_PATCH),Collections.emptySet(),Collections.emptyList(),
            new Function1<BytecodePatchContext,Unit>() {public Unit invoke(BytecodePatchContext c){validate(c);return Unit.INSTANCE;}},
            new Function1<BytecodePatchContext,Unit>() {public Unit invoke(BytecodePatchContext c){validate(c);action.run(c);return Unit.INSTANCE;}}, null, null);
    }
    public static final BytecodePatch HIDE_TEXT = patch(false,"フィード左下の文字・再投稿欄を非表示（TikTok 48.1.3）",
        "投稿者名・投稿日・説明・翻訳・楽曲・サブスク案内・再投稿を含む左下情報欄を非表示。各対応版の実際の左側コンテナを対象にし、再表示にも対応します。右側ボタン・上部タブ・下部ナビは対象外です。", new Action(){public void run(BytecodePatchContext c){hideText(c);}});
    public static final BytecodePatch HIDE_PROMOTIONS = patch("フィード下部のCapCut・エフェクト誘導枠を完全遮断（TikTok 48.1.3）",
        "場所・施設・予約・CapCut・エフェクト等のアンカー枠、下部誘導ボタン、再投稿欄を非表示。各対応版の旧形式と新しいアンカー生成経路の両方を抑止します。",new Action(){public void run(BytecodePatchContext c){hidePromotions(c);}});
    public static final BytecodePatch HIDE_STORIES = patch("フォロー中のストーリーズ件数を非表示（TikTok 48.1.3）",
        "フォロー中の上部ストーリーズ件数を枠ごと非表示。各対応版の実際のシーン判定と表示・アニメーション開始前を制御し、他のシーンを保持します。",new Action(){public void run(BytecodePatchContext c){hideStories(c);}});

    static void require(boolean yes,String message){if(!yes)throw new IllegalStateException("TikTok 48.1.3 native contract: "+message);}
    static List<String> params(MethodReference m){List<String> p=new ArrayList<>();for(CharSequence x:m.getParameterTypes())p.add(x.toString());return p;}
    static List<Instruction> body(Method m){require(m.getImplementation()!=null,"no code "+m);List<Instruction>b=new ArrayList<>();for(Instruction i:m.getImplementation().getInstructions())b.add(i);return b;}
    static Reference ref(Instruction i){return i instanceof ReferenceInstruction?((ReferenceInstruction)i).getReference():null;}
    static boolean string(Method m,String value){for(Instruction i:body(m)){Reference r=ref(i);if(r instanceof StringReference&&value.equals(((StringReference)r).getString()))return true;}return false;}
    static boolean calls(Method m,String owner,String name){for(Instruction i:body(m)){Reference r=ref(i);if(r instanceof MethodReference){MethodReference x=(MethodReference)r;if(x.getDefiningClass().equals(owner)&&x.getName().equals(name))return true;}}return false;}
    static boolean field(Method m,String owner,String name){for(Instruction i:body(m)){Reference r=ref(i);if(r instanceof FieldReference){FieldReference x=(FieldReference)r;if(x.getDefiningClass().equals(owner)&&x.getName().equals(name))return true;}}return false;}
    static MutableMethod method(BytecodePatchContext c,String owner,String name,String ret,String... p){
        MutableClass cl=c.mutableClassDefByOrNull(owner);require(cl!=null,"missing class "+owner);MutableMethod match=null;
        for(MutableMethod m:cl.getMethods())if(m.getName().equals(name)&&m.getReturnType().equals(ret)&&params(m).equals(Arrays.asList(p))){require(match==null,"ambiguous "+owner+name);match=m;}
        require(match!=null&&match.getImplementation()!=null,"missing "+owner+"->"+name+Arrays.toString(p)+ret);return match;
    }
    static void locals(Method m,int needed){int p=(m.getAccessFlags()&8)==0?1:0;for(CharSequence x:m.getParameterTypes())p+=x.toString().equals("J")||x.toString().equals("D")?2:1;require(m.getImplementation().getRegisterCount()-p>=needed,"locals "+m);}
    static void note(String feature,Method m){System.out.println("HIRO4813 "+feature+" "+m);}
    static void prepend(MutableMethod m,String code){EDIT.addInstructions(m,0,code);}
    public static boolean registerIsPreserved(Method m,int register){
        for(Instruction i:body(m))if(i.getOpcode().setsRegister()&&i instanceof OneRegisterInstruction){
            int written=((OneRegisterInstruction)i).getRegisterA();
            if(written==register||(i.getOpcode().setsWideRegister()&&written+1==register))return false;
        }
        return true;
    }
    static MethodReference rootAccessor(Method m){
        MethodReference found=null;
        for(Instruction i:body(m)){Reference r=ref(i);if(r instanceof MethodReference){MethodReference x=(MethodReference)r;
            if(x.getName().equals("getContainerView")&&x.getReturnType().equals(VIEW)&&params(x).isEmpty()){
                require(found==null||found.equals(x),"ambiguous container accessor "+m);found=x;
            }
        }}
        require(found!=null,"missing bound root accessor "+m);return found;
    }
    static int hideRootAtReturns(MutableMethod m,MethodReference viewCall,String followingScene){
        boolean followingOnly=followingScene!=null;
        locals(m,followingOnly?2:1);
        require((m.getAccessFlags()&8)==0&&params(m).equals(Collections.singletonList(VIEW)),"unexpected view lifecycle signature "+m);
        int self=m.getImplementation().getRegisterCount()-2;
        require(registerIsPreserved(m,self),"this register overwritten before view lifecycle returns "+m);
        List<Integer> at=new ArrayList<>();List<Instruction>b=body(m);for(int i=0;i<b.size();i++)if(b.get(i).getOpcode()==Opcode.RETURN_VOID)at.add(i);
        require(!at.isEmpty(),"no return for target view "+m);Collections.reverse(at);
        for(int index:at){
            // Replace the return itself so existing branch labels also enter the hook.
            // Locals are dead here; p0 was proven unchanged through the whole native body.
            MethodReference first=followingOnly?new ImmutableMethodReference(BUBBLE,followingScene,Collections.<String>emptyList(),"I"):viewCall;
            m.getImplementation().replaceInstruction(index,new BuilderInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE,self,1,first));
            String code=followingOnly?
                "move-result v0\nconst/4 v1, 0x2\nnop\ninvoke-virtual/range {p0 .. p0}, "+viewCall+"\n":"";
            code+="move-result-object v0\ninvoke-static {v0}, "+RUNTIME+"->hide(Ljava/lang/Object;)V\n";
            EDIT.addInstructions(m,index+1,code+"return-void");
            if(followingOnly){
                // A label assembled inside a snippet inserted at a nonzero offset can
                // retain that snippet's address. Bind the branch to this method's real
                // return after insertion so other scenes cannot jump back into setup.
                Label nativeReturn=m.getImplementation().newLabelForIndex(index+7);
                m.getImplementation().replaceInstruction(index+3,new BuilderInstruction22t(Opcode.IF_NE,0,1,nativeReturn));
            }
        }
        return at.size();
    }
    public static void hideText(BytecodePatchContext c){
        Contract t=contract(c);
        MutableMethod marker=method(c,LEFT,t.leftId,"Ljava/lang/String;");
        MutableMethod create=method(c,LEFT,"onViewCreated","V",VIEW);
        MutableMethod bind=repostGate(c);
        require(string(marker,"left_container"),"information root no longer left_container");
        require(calls(create,"Lcom/bytedance/assem/arch/reused/ReusedUIAssem;","getContainerView"),"left root accessor changed");
        locals(bind,1);
        int count=hideRootAtReturns(create,rootAccessor(create),null);
        disableRepost(bind);
        note("left-root returns="+count,create);note("repost",bind);
    }
    // Both controls can hide reposts. Accept the native bridge or the exact
    // disabled form written by the other control, without stacking hooks.
    private static MutableMethod repostGate(BytecodePatchContext c){
        MutableMethod m=method(c,UPVOTE,"Ej","Z","Ljava/lang/Object;");
        List<Instruction> code=body(m);
        require(string(method(c,UPVOTE,"i5","Ljava/lang/String;"),"left_container_social_repost"),
                "repost component identity changed");
        require((m.getAccessFlags()&0x40)!=0 && code.size()==2 && code.get(0).getOpcode()==Opcode.CONST_4
                && ((OneRegisterInstruction)code.get(0)).getRegisterA()==0
                && ((((NarrowLiteralInstruction)code.get(0)).getNarrowLiteral() & ~1)==0)
                && code.get(1).getOpcode()==Opcode.RETURN && ((OneRegisterInstruction)code.get(1)).getRegisterA()==0,
                "repost binding predicate changed");
        locals(m,1);
        return m;
    }
    private static void disableRepost(MutableMethod method){
        method.getImplementation().replaceInstruction(0,new BuilderInstruction11n(Opcode.CONST_4,0,0));
    }
    public static void hidePromotions(BytecodePatchContext c){
        Contract t=contract(c);
        final String item="Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;";
        final String triggerClass="Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagTrigger;";
        final String slotClass="Lcom/ss/android/ugc/aweme/fcpanchor/access/VideoFeedMultiTagAssem;";
        MutableMethod anchor=method(c,t.anchor,"LIZIZ","Ljava/lang/String;",PRIORITY,"Ljava/util/List;");
        MutableMethod button=method(c,t.button,"LIZJ","Ljava/util/Set;","Ljava/lang/String;","Ljava/lang/String;",PRIORITY);
        MutableMethod repost=repostGate(c);
        MutableMethod trigger=method(c,triggerClass,"Qs","Z",item);
        MutableMethod slot=method(c,slotClass,"Rs","Z",item);
        require(field(anchor,PRIORITY,"priorityList")&&calls(anchor,"Lcom/ss/android/ugc/aweme/feed/model/AnchorCommonStruct;","getComponentKey"),"legacy anchor selection changed");
        require(string(button,"bottom_button")&&field(button,PRIORITY,"containerMap"),"bottom button container changed");
        // 48.1.3 moved the list factory into several closures. Only suppress
        // feed anchor activation: leave Aweme.getAnchors and other screens intact.
        require(calls(trigger,AWEME,"getAnchors") && string(trigger,"from_publish_add_video")
                && calls(method(c,triggerClass,"i5","Ljava/lang/String;"),t.anchor,"LIZIZ"),
                "anchor trigger changed");
        require(calls(slot,"Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;","Rs")
                && calls(method(c,slotClass,"wn","Ljava/lang/String;"),t.anchor,"LIZIZ")
                && calls(method(c,slotClass,"Ej","Z","Ljava/lang/Object;"),
                   "Lcom/ss/android/ugc/feed/platform/cell/BaseCellSlotComponent;","Rs"),
                "anchor slot changed");
        for(MutableMethod m:Arrays.asList(anchor,button,trigger,slot))locals(m,1);
        prepend(anchor,"const/4 v0, 0x0\nreturn-object v0");
        prepend(button,"new-instance v0, Ljava/util/LinkedHashSet;\ninvoke-direct {v0}, Ljava/util/LinkedHashSet;-><init>()V\nreturn-object v0");
        for(MutableMethod m:Arrays.asList(trigger,slot))prepend(m,"const/4 v0, 0x0\nreturn v0");
        disableRepost(repost);
        for(MutableMethod m:Arrays.asList(anchor,button,trigger,slot,repost))note("promotions",m);
    }
    public static void hideStories(BytecodePatchContext c){
        Contract t=contract(c);
        MutableMethod create=method(c,BUBBLE,"onViewCreated","V",VIEW);
        MutableMethod toggle=method(c,BUBBLE,t.storyToggle,"V","Z","Z");
        MutableMethod scene=method(c,BUBBLE,t.storyScene,"I");
        MutableMethod route=method(c,"LX/0PBl;","LIZIZ","Ljava/lang/String;","I");
        require(calls(toggle,"LX/0PBl;","LIZIZ")&&string(route,"homepage_follow")&&string(route,"homepage_friends"),
                "following and friends scene mapping changed");
        MutableMethod clear=null;for(MutableMethod m:c.mutableClassDefBy(BUBBLE).getMethods())if(m.getName().equals("onClearModeEvent"))clear=m;
        require(clear!=null&&calls(clear,BUBBLE,t.storyToggle),"story clear-mode no longer calls the toggle");
        require(calls(toggle,BUBBLE,t.storyScene)&&calls(toggle,"Landroid/animation/AnimatorSet;","start"),"story scene/animation changed");
        List<Instruction> cb=body(create);int afterSuper=-1;
        for(int i=0;i<cb.size();i++){Reference r=ref(cb.get(i));if((cb.get(i).getOpcode()==Opcode.INVOKE_SUPER||cb.get(i).getOpcode()==Opcode.INVOKE_SUPER_RANGE)&&r instanceof MethodReference&&((MethodReference)r).getName().equals("onViewCreated")){require(afterSuper<0,"multiple story superclass calls");afterSuper=i+1;}}
        require(afterSuper>0,"missing original story superclass binding");locals(create,2);locals(toggle,2);
        MethodReference viewCall=rootAccessor(toggle);
        String guard="invoke-virtual/range {p0 .. p0}, "+BUBBLE+"->"+t.storyScene+"()I\nmove-result v0\nconst/4 v1, 0x2\nif-ne v0, v1, :hiro_story_original\n";
        int exits=hideRootAtReturns(create,rootAccessor(create),t.storyScene);
        EDIT.addInstructionsWithLabels(toggle,0,guard+"invoke-virtual/range {p0 .. p0}, "+viewCall+"\nmove-result-object v0\ninvoke-static {v0}, "+RUNTIME+"->hide(Ljava/lang/Object;)V\nreturn-void\n",
            new ExternalLabel[]{new ExternalLabel("hiro_story_original",toggle.getImplementation().getInstructions().get(0))});
        note("following stories create exits="+exits+" (native initialization retained)",create);note("following stories show/animation",toggle);note("following scene",scene);
    }
}
