package app.hiro.knot.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import java.util.*;
import kotlin.Unit;

public final class ColdStartPatch {
    public static final String NAME="完全終了後のLINEの起動を高速化";
    private static final String K="Lapp/zipper/knot/", FIRST=K+"FirstUse;", STR="Ljava/lang/String;",
            CL="Ljava/lang/ClassLoader;", CLASS="Ljava/lang/Class;", CFG=K+"LineVersion$Config;", OBJ="Ljava/lang/Object;";
    public static final BytecodePatch PATCH=PatchKt.bytecodePatch(NAME,
            "Knotの版に合わせたLINE 26.19.2の対応表を直接読み込み、使用中の言語を先に読み込みます。ホームの対象行だけを判定し、写真・カメラ・編集の準備は初回利用時に行います。",true,b->{
        b.compatibleWith(new Compatibility("app.zipper.knot","Knot",null,ApkFileType.APK,"#232323",null,
                List.of(new AppTarget("3.3.0",Collections.emptyMap(),false,null,null),
                        new AppTarget("3.2.0",Collections.emptyMap(),false,null,null)),FormFactor.MOBILE));
        b.extendWith(()->ColdStartPatch.class.getResourceAsStream("/extensions/knot_cold_start.mpe"));
        b.execute(ctx->{
            String version=ctx.getPackageMetadata().getVersionName();
            boolean modern="3.3.0".equals(version);
            if (!"app.zipper.knot".equals(ctx.getPackageMetadata().getPackageName()) ||
                    (!modern && !"3.2.0".equals(version))) throw new IllegalStateException("Knot 3.3.0 / 3.2.0 が必要です");
            selectMappings(ctx,modern);
            var load=body(ctx,"mapping/Mappings","load",List.of("Landroid/content/Context;",CL));
            var stock=load.newLabelForIndex(0);
            load.addInstruction(0,call(K+"ColdStartHost;","direct","Landroid/content/Context;",CFG,load.getRegisterCount()-2));
            load.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,0));
            load.addInstruction(2,new BuilderInstruction21t(Opcode.IF_EQZ,0,stock));
            load.addInstruction(3,new BuilderInstruction11x(Opcode.RETURN_OBJECT,0));

            var photo=body(ctx,"hooks/ImageQuality","hookQualityProfiles",List.of(CL,CFG));
            skip(photo,call(FIRST,"photo",CL,"Z",photo.getRegisterCount()-2));
            var camera=body(ctx,"hooks/UseDefaultCameraHook","hook",List.of(K+"KnotConfig;",K+"LoadParam;"));
            for(String field:List.of("captureChooserClass","captureChoiceClass")) {
                int i=index(camera,CFG.replace(";","$Camera;")+"->"+field+":"+STR);
                redirect(camera,i+1,"findClass","chooser");
            }
            redirect(camera,index(camera,K+"Reflect;->findMethodsByName("+STR+CL+STR+")Ljava/util/List;"),"findMethodsByName","launchMethods");
            // D8's captured camera lambda stores only the two optional chooser types.
            int routed=0;
            for(var m:ctx.mutableClassDefBy(K+"hooks/UseDefaultCameraHook;").getMethods()){
                if(!m.getName().startsWith("lambda$"))continue;
                var code=((MutableMethod)m).getImplementation();
                for(int i=0;i<code.getInstructions().size();i++){
                    String ref=ref(code.getInstructions().get(i));
                    if(ref.startsWith(K+"Reflect;->newInstance(")){redirect(code,i,"newInstance","newChoice");routed++;}
                    if(ref.startsWith(K+"Reflect;->callStaticMethod(")){redirect(code,i,"callStaticMethod","showChoice");routed++;}
                }
            }
            if(routed!=2)throw new IllegalStateException("Unexpected camera chooser bridge");
            var edit=body(ctx,"hooks/ChatEditSelectAllHook","hook",List.of(K+"KnotConfig;",K+"LoadParam;"));
            redirect(edit,index(edit,K+"Reflect;->findClass("+STR+CL+")"+CLASS),"findClass","edit");
            var find=body(ctx,"hooks/ChatEditSelectAllHook","findProvider",List.of(OBJ));
            int index=index(find,K+"hooks/ChatEditSelectAllHook;->providerClass:"+CLASS);
            int dest=((TwoRegisterInstruction)find.getInstructions().get(index)).getRegisterA();
            find.addInstruction(index+1,call(FIRST,"editing",CLASS,CLASS,dest));
            find.addInstruction(index+2,new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,dest));
            var inject=body(ctx,"hooks/ChatEditSelectAllHook","injectToggleButton",List.of("Landroid/view/View;","I"));
            skip(inject,call(FIRST,"skipLayout","I","Z",inject.getRegisterCount()-1));
            installLocaleAndHome(ctx,modern);
            return Unit.INSTANCE;
        });
        return Unit.INSTANCE;
    });

    // Remove the incompatible assignments from the installed APK for *both*
    // module versions. 3.2.0 keeps the original direct entry point. 3.3.0
    // redirects that entry point to the table produced by its own resolver.
    private static void selectMappings(BytecodePatchContext ctx, boolean modern) {
        var table=body(ctx,modern ? "VerifiedTable" : "VerifiedTable33","create",List.of());
        if (table.getRegisterCount()<1 || !table.getTryBlocks().isEmpty())
            throw new IllegalStateException("Unexpected mapping table shape");
        int count=table.getInstructions().size();
        for(int i=count-1;i>=0;i--) table.removeInstruction(i);
        if (modern) {
            table.addInstruction(new BuilderInstruction35c(Opcode.INVOKE_STATIC,0,0,0,0,0,0,
                    new ImmutableMethodReference(K+"VerifiedTable33;","create",List.of(),CFG)));
            table.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT,0));
        } else {
            table.addInstruction(new BuilderInstruction11n(Opcode.CONST_4,0,0));
        }
        table.addInstruction(new BuilderInstruction11x(Opcode.RETURN_OBJECT,0));
    }

    private static void installLocaleAndHome(BytecodePatchContext ctx,boolean modern) {
        final String utils = "utils/ModuleResources", resources = K + utils + ";";
        final String context = "Landroid/content/Context;", info = "Landroid/content/pm/ApplicationInfo;";
        var attach = body(ctx, utils, "attach", List.of(context));
        int warm = index(attach, resources + "->warmup()V");
        var end = attach.newLabelForIndex(warm + 1);
        attach.addInstruction(warm, call(K+"LocaleSource;", "pin", context, "Z", attach.getRegisterCount()-1));
        attach.addInstruction(warm+1, new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        attach.addInstruction(warm+2, new BuilderInstruction21t(Opcode.IF_NEZ,0,end));

        var invalid = body(ctx, utils, "invalidate", List.of());
        int unlocked = index(invalid, resources+"->cachedKey:"+STR) + 2;
        if (invalid.getInstructions().get(unlocked-1).getOpcode()!=Opcode.MONITOR_EXIT ||
                invalid.getInstructions().get(unlocked).getOpcode()!=Opcode.RETURN_VOID)
            throw new IllegalStateException("Locale invalidation changed");
        invalid.addInstruction(unlocked, new BuilderInstruction35c(Opcode.INVOKE_STATIC,0,0,0,0,0,0,
                new ImmutableMethodReference(resources,"resources",List.of(),"Landroid/content/res/Resources;")));

        var build = body(ctx, utils, "build", modern ? List.of(STR,context) : List.of(STR));
        int getInfo = index(build, resources+"->applicationInfo("+context+")"+info);
        var original = (FiveRegisterInstruction)build.getInstructions().get(getInfo);
        build.replaceInstruction(getInfo,call(K+"LocaleSource;", "info",context,info,original.getRegisterC()));

        String home = "hooks/RemoveHomeContents", config = K+"KnotConfig;", host = K+"LoadParam;";
        var hook = body(ctx,home,"hook",List.of(config,host));
        var stock = hook.newLabelForIndex(0);
        index(hook,"onAttachedToWindow");
        int model = index(hook,K+home+";->hookHome26ModuleFiltering("+config+host+")V");
        var continueWithModules = hook.newLabelForIndex(model);
        int arg = hook.getRegisterCount()-2;
        hook.addInstruction(0,new BuilderInstruction35c(Opcode.INVOKE_STATIC,2,arg,arg+1,0,0,0,
                new ImmutableMethodReference(K+"HomeRows;","install",List.of(config,host),"Z")));
        hook.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        hook.addInstruction(2,new BuilderInstruction21t(Opcode.IF_EQZ,0,stock));
        hook.addInstruction(3,new BuilderInstruction30t(Opcode.GOTO_32,continueWithModules));
    }

    private static void skip(MutableMethodImplementation code,BuilderInstruction35c check){
        var stock=code.newLabelForIndex(0);
        code.addInstruction(0,check);
        code.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        code.addInstruction(2,new BuilderInstruction21t(Opcode.IF_EQZ,0,stock));
        code.addInstruction(3,new BuilderInstruction10x(Opcode.RETURN_VOID));
    }
    private static MutableMethodImplementation body(BytecodePatchContext ctx,String owner,String method,List<String> params){
        for(var m:ctx.mutableClassDefBy(K+owner+";").getMethods()) if(m.getName().equals(method)&&m.getParameterTypes().equals(params)){
            var code=((MutableMethod)m).getImplementation();
            for(var ins:code.getInstructions())if(ref(ins).startsWith(FIRST)||ref(ins).startsWith(K+"ColdStartHost;"))throw new IllegalStateException("Already patched: "+method);
            return code;
        }
        throw new IllegalStateException("Missing Knot method: "+method);
    }
    private static String ref(Instruction i){return i instanceof ReferenceInstruction?((ReferenceInstruction)i).getReference().toString():"";}
    private static int index(MutableMethodImplementation code,String expected){
        int found=-1;
        for(int i=0;i<code.getInstructions().size();i++)if(ref(code.getInstructions().get(i)).equals(expected)){
            if(found>=0)throw new IllegalStateException("Ambiguous "+expected);
            found=i;
        }
        if(found<0)throw new IllegalStateException("Missing "+expected);
        return found;
    }
    private static void redirect(MutableMethodImplementation code,int pos,String oldName,String replacement){
        var ins=code.getInstructions().get(pos);
        var r=(FiveRegisterInstruction)ins;
        var old=(MethodReference)((ReferenceInstruction)ins).getReference();
        if(ins.getOpcode()!=Opcode.INVOKE_STATIC||!old.getDefiningClass().equals(K+"Reflect;")||!old.getName().equals(oldName))throw new IllegalStateException(oldName);
        code.replaceInstruction(pos,new BuilderInstruction35c(Opcode.INVOKE_STATIC,r.getRegisterCount(),r.getRegisterC(),r.getRegisterD(),r.getRegisterE(),r.getRegisterF(),r.getRegisterG(),new ImmutableMethodReference(FIRST,replacement,old.getParameterTypes(),old.getReturnType())));
    }
    private static BuilderInstruction35c call(String owner,String name,String param,String type,int r){
        if(r<0||r>15)throw new IllegalStateException("Register layout changed");
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,1,r,0,0,0,0,new ImmutableMethodReference(owner,name,List.of(param),type));
    }
}

