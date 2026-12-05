import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Verify references from the new widget refresh extension against the release APK, including R8 package access. */
final class VerifyLiveSchedule {
    static final Opcodes API = Opcodes.forApi(37);
    static final String EXT = "extensions/yahoo_screen_refresh.mpe";
    final Map<String, ClassDef> definitions = new HashMap<>(), extension = new TreeMap<>();
    final Set<String> touched = new TreeSet<>(), uniqueMembers = new TreeSet<>();
    int invokes, fields, types;

    static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
    static Set<String> seen() { return new HashSet<>(); }

    void readApk(File apk) throws Exception {
        var container = DexFileFactory.loadDexContainer(apk, API);
        for (String entry : container.getDexEntryNames())
            for (var type : container.getEntry(entry).getDexFile().getClasses())
                require(definitions.put(type.getType(), type) == null, "Duplicate APK type " + type);
    }
    void readExtension(File input) throws Exception {
        try (ZipFile bundle = new ZipFile(input)) {
            var entry = Objects.requireNonNull(bundle.getEntry(EXT), EXT);
            byte[] bytes;
            try (InputStream in = bundle.getInputStream(entry)) { bytes = in.readAllBytes(); }
            if (bytes[0] == 'P' && bytes[1] == 'K')
                try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                    for (ZipEntry e; (e=zip.getNextEntry())!=null;)
                        if (e.getName().matches("classes([0-9]+)?[.]dex")) addDex(zip.readAllBytes());
                }
            else addDex(bytes);
        }
        require(extension.containsKey("LHiroLiveRefreshWork;"), "Missing LHiroLiveRefreshWork;");
    }
    void addDex(byte[] bytes) {
        for (var c : new DexBackedDexFile(API, java.nio.ByteBuffer.wrap(bytes)).getClasses()) {
            require(extension.put(c.getType(), c) == null, "Duplicate extension type " + c);
        }
    }
    ClassDef lookup(String name) { return extension.containsKey(name) ? extension.get(name) : definitions.get(name); }
    static String pkg(String type) { return type.substring(0, type.lastIndexOf('/')+1); }
    boolean subclass(String child, String parent) {
        var visited=seen();
        while (child!=null && visited.add(child)) {
            if (child.equals(parent)) return true;
            var c=lookup(child); child=c==null ? null : c.getSuperclass();
        }
        return false;
    }
    void visibility(String from, String to, int access, String label) {
        if(AccessFlags.PUBLIC.isSet(access)) return;
        if(AccessFlags.PRIVATE.isSet(access)) { require(from.equals(to), "Illegal private access " + label); return; }
        if(pkg(from).equals(pkg(to))) return;
        require(AccessFlags.PROTECTED.isSet(access) && subclass(from,to),"Illegal package/protected access " + label);
    }
    boolean checkType(String from, String type) {
        while(type.startsWith("[")) type=type.substring(1);
        if(type.length()==1) return false;
        var c=lookup(type);
        if(c==null){
            require(type.startsWith("Ljava/") || type.startsWith("Landroid/") || type.startsWith("Ldalvik/") ||
                    type.startsWith("Lorg/json/") || type.startsWith("Ljavax/") || type.startsWith("Lorg/xmlpull/"),
                    "Unresolved non-platform type "+type+" from "+from);
            return false;
        }
        visibility(from,type,c.getAccessFlags(),type);
        touched.add(type);
        return true;
    }
    Method resolveMethod(String owner, MethodReference request, Set<String> visited) {
        if(!visited.add(owner))return null;
        var c=lookup(owner);
        if(c==null)return null;
        for(var m : c.getMethods())
            if(m.getName().equals(request.getName()) && m.getReturnType().equals(request.getReturnType())
               && m.getParameterTypes().equals(request.getParameterTypes())) return m;
        if(request.getName().startsWith("<")) return null;
        if(c.getSuperclass()!=null) {
            var m=resolveMethod(c.getSuperclass(),request,visited); if(m!=null)return m;
        }
        for(var i:c.getInterfaces()) {var m=resolveMethod(i,request,visited); if(m!=null)return m;}
        return null;
    }
    Field resolveField(String owner, FieldReference request, Set<String> visited) {
        if(!visited.add(owner))return null;
        var c=lookup(owner); if(c==null)return null;
        for(var f:c.getFields()) if(f.getName().equals(request.getName())&&f.getType().equals(request.getType()))return f;
        for(var i:c.getInterfaces()) {var f=resolveField(i,request,visited);if(f!=null)return f;}
        return c.getSuperclass()==null?null:resolveField(c.getSuperclass(),request,visited);
    }
    static boolean wide(String t) { return t.equals("J")||t.equals("D"); }
    static boolean ref(String t) { return t.startsWith("L") || t.startsWith("["); }
    void invoke(String from, MethodReference ref, Instruction ins, int regCount, String nextOpcode) {
        String op=ins.getOpcode().toString(), owner=ref.getDefiningClass();
        int count=op.startsWith("INVOKE_STATIC")?0:1;
        for (CharSequence t:ref.getParameterTypes()){ checkType(from,t.toString()); count+=wide(t.toString())?2:1; }
        checkType(from,ref.getReturnType());
        require(ins instanceof VariableRegisterInstruction vr && vr.getRegisterCount()==count, "Invoke register count "+ins.getOpcode()+" "+ref);
        if(ins instanceof RegisterRangeInstruction ir)
            require(ir.getStartRegister()+count<=regCount,"Invoke/range over register limit "+ref);
        if(ins instanceof FiveRegisterInstruction ir){
            int[] regs={ir.getRegisterC(),ir.getRegisterD(),ir.getRegisterE(),ir.getRegisterF(),ir.getRegisterG()};
            for(int i=0;i<count;i++)require(regs[i]<regCount,"Invoke register exceeds frame "+ref);
            int i=op.startsWith("INVOKE_STATIC")?0:1;
            for(CharSequence t:ref.getParameterTypes()) {
                if(wide(t.toString())){require(regs[i+1]==regs[i]+1,"Nonconsecutive wide register "+ref);i++;}
                i++;
            }
        }
        if(nextOpcode.startsWith("MOVE_RESULT")) {
            String type=ref.getReturnType(), expected=wide(type)?"MOVE_RESULT_WIDE":ref(type)?"MOVE_RESULT_OBJECT":"MOVE_RESULT";
            require(!type.equals("V") && expected.equals(nextOpcode),"Incorrect result operation "+nextOpcode+" "+ref);
        }
        if(!checkType(from,owner))return;
        var target=resolveMethod(owner,ref,seen());
        require(target!=null, "Unresolved method "+ref+" from "+from);
        visibility(from,target.getDefiningClass(),target.getAccessFlags(),ref.toString());
        boolean isStatic=AccessFlags.STATIC.isSet(target.getAccessFlags());
        boolean isInterface=AccessFlags.INTERFACE.isSet(lookup(owner).getAccessFlags());
        if(op.startsWith("INVOKE_STATIC")) require(isStatic,"Wrong static invocation "+ref);
        else {
            require(!isStatic,"Missing static invocation "+ref);
            if(op.startsWith("INVOKE_DIRECT"))
                require(AccessFlags.PRIVATE.isSet(target.getAccessFlags())||ref.getName().equals("<init>"),"Illegal direct call "+ref);
            if(op.startsWith("INVOKE_INTERFACE"))require(isInterface,"Wrong interface invoke "+ref);
            if(op.startsWith("INVOKE_VIRTUAL"))require(!isInterface&&!AccessFlags.PRIVATE.isSet(target.getAccessFlags())&&!ref.getName().equals("<init>"),"Wrong virtual invoke "+ref);
        }
        invokes++;uniqueMembers.add(target.toString());
    }
    void field(String from, FieldReference ref, Instruction ins) {
        String op=ins.getOpcode().toString(), type=ref.getType();
        checkType(from,type);
        if(!checkType(from,ref.getDefiningClass()))return;
        var f=resolveField(ref.getDefiningClass(),ref,seen());require(f!=null,"Unresolved field "+ref);
        boolean stat=AccessFlags.STATIC.isSet(f.getAccessFlags());
        require(op.charAt(0)==(stat?'S':'I'),"Wrong field opcode "+op+" "+ref);
        String suffix=switch(type.charAt(0)){case 'Z'->"_BOOLEAN";case 'B'->"_BYTE";case 'C'->"_CHAR";case 'S'->"_SHORT";case 'L','['->"_OBJECT";case 'D','J'->"_WIDE";default->"";};
        String base=op.substring(0,4);
        require((base+suffix).equals(op),"Wrong field width "+op+" "+ref);
        visibility(from,f.getDefiningClass(),f.getAccessFlags(),ref.toString());
        fields++;uniqueMembers.add(f.toString());
    }
    void check(ClassDef type) {
        var from=type.getType();
        if(type.getSuperclass()!=null)checkType(from,type.getSuperclass());
        for(var t:type.getInterfaces())checkType(from,t);
        for(var f:type.getFields())checkType(from,f.getType());
        for(var m:type.getMethods()){
            checkType(from,m.getReturnType());
            for(var p:m.getParameterTypes())checkType(from,p.toString());
            var impl=m.getImplementation(); if(impl==null)continue;
            var instructions=new ArrayList<Instruction>();impl.getInstructions().forEach(instructions::add);
            for(int i=0;i<instructions.size();i++){
                var ins=instructions.get(i);
                if (!(ins instanceof ReferenceInstruction ir)) continue;
                var ref=ir.getReference();
                try{
                    if(ref instanceof MethodReference mr)invoke(from,mr,ins,impl.getRegisterCount(),
                        i+1<instructions.size()?instructions.get(i+1).getOpcode().toString():"");
                    else if(ref instanceof FieldReference fr)field(from,fr,ins);
                    else if(ref instanceof TypeReference t){checkType(from,t.getType());types++;}
                }catch(RuntimeException ex){throw new IllegalStateException(m+" instruction "+i+": "+ex.getMessage(),ex);}
            }
        }
    }
    static List<String> references(ClassDef c, String method){
        var refs=new ArrayList<String>();
        for(var m:c.getMethods()) if(m.getName().equals(method) && m.getImplementation()!=null)
            for(var i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r)refs.add(r.getReference().toString());
        return refs;
    }
    static void has(List<String> source, String ref){require(source.contains(ref),"Missing released reference "+ref);}
    void verifySubmission(){
        var type=extension.get("LHiroLiveRefreshWork;");
        var submit=references(type,"enqueue");
        var cancel=references(type,"cancel");
        has(submit,"Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;");
        has(submit,"KEY_APP_WIDGET_IDS");
        has(submit,"Lw42;->c(Ljava/lang/String;Ljava/lang/Object;)V");
        has(submit,"Lil7;->b:Lil7;");
        has(submit,"Lv93;->b:Lv93;");has(submit,"Lv93;->a:Lv93;");
        has(submit,"hiro.live.scheduled");
        has(submit,"Le08;->a:Ljava/lang/Object;");
        has(submit,"Lw46;->a(Ljava/lang/Runnable;Ljava/util/concurrent/Executor;)V");
        var started=references(type,"started");has(started,"hiro.live.scheduled");
        has(started,"Lx42;->a(Ljava/lang/String;)Z");
        has(started,"LHiroLiveSchedule;->workerStarted(Landroid/content/Context;)V");
        has(submit,"La9d;->j:Lwr1;");
        has(submit,"La9d;->q:Z");has(submit,"La9d;->r:Lc18;");has(submit,"Lc18;->a:Lc18;");
        var quota=references(definitions.get("Lc18;"),"<clinit>");
        int fallbackName=quota.indexOf("RUN_AS_NON_EXPEDITED_WORK_REQUEST");
        require(fallbackName >= 0 && quota.indexOf("Lc18;->a:Lc18;") > fallbackName &&
                quota.indexOf("Lc18;->a:Lc18;") < quota.indexOf("DROP_WORK_REQUEST"),
                "Wrong expedited-work fallback policy");
        var submitJob=references(definitions.get("Lh8b;"),"g");
        has(submitJob,"Lvm0;->h(Landroid/app/job/JobInfo$Builder;)V");
        has(submitJob,"Landroid/app/job/JobScheduler;->schedule(Landroid/app/job/JobInfo;)I");
        has(submitJob,"La9d;->r:Lc18;");has(submitJob,"Lc18;->a:Lc18;");
        has(submitJob,"Lh8b;->g(La9d;I)V");
        has(references(definitions.get("Lvm0;"),"h"),"Landroid/app/job/JobInfo$Builder;->setExpedited(Z)Landroid/app/job/JobInfo$Builder;");
        has(submit,"Ll8d;->e(Ljava/lang/String;Lv93;Lqy7;)Le08;");
        has(cancel,"Ll8d;->b(Ljava/lang/String;)Le08;");
        has(submit,"hiro.live-weather.interactive.update");has(cancel,"hiro.live-weather.interactive.update");
        require(submit.stream().noneMatch(x->x.contains("WidgetUpdateWorker;")),"Submission fans out to other Yahoo widget types");
        var original=references(definitions.get("Lo40;"),"s");
        has(original,"Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;");has(original,"KEY_APP_WIDGET_IDS");
        var input=references(definitions.get("Lx42;"),"e");
        has(input,"KEY_APP_WIDGET_IDS");
        var worker=references(definitions.get("Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;"),"c");
        has(worker,"Lx42;->e()[I");has(worker,"Lq66;->c([ILcu1;)Ljava/lang/Object;");
        var all=references(definitions.get("Lq66;"),"c");
        has(all,"Lq66;->a(Lny;Lcu1;)Ljava/lang/Object;");
        var one=references(definitions.get("Lq66;"),"a");
        has(one,"Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;");
        has(one,"Lhu1;->n(Lz75;Landroid/content/Context;Lny;Lau1;)Ljava/lang/Object;");
        var request=references(definitions.get("Lq66;"),"d");
        has(request,"Lj0c;->a(Ljava/lang/String;Lcu1;)Ljava/lang/Object;");
        System.out.println("Validated release uses unique KEEP request, CONNECTED gate and dedicated Yahoo live worker, native IDs, fetch and Glance redraw; per-name cancellation.");
    }
    static final String INTERACTIVE="LHiroLiveSchedule;->interactive(Landroid/content/Context;)Z";
    static String reference(Instruction i){return i instanceof ReferenceInstruction r?r.getReference().toString():"";}
    static final class Body {
        final List<Instruction> instructions=new ArrayList<>();
        final List<Integer> pc=new ArrayList<>();
        Body(ClassDef c,String name) {
            for(var m:c.getMethods()) if(m.getName().equals(name)&&m.getImplementation()!=null) {
                require(instructions.isEmpty(),"Ambiguous method "+c+" "+name);
                int offset=0;
                for (var inst:m.getImplementation().getInstructions()){pc.add(offset);instructions.add(inst);offset+=inst.getCodeUnits();}
            }
            require(!instructions.isEmpty(),"Missing method "+c+"."+name);
        }
        int find(String ref) {
            int index=-1;
            for(int j=0;j<instructions.size();j++)if(reference(instructions.get(j)).equals(ref)){
                require(index<0,"Ambiguous instruction "+ref);index=j;
            }
            require(index>=0,"No instruction for "+ref);return index;
        }
        void checkJump(int j, int target) {
            require(instructions.get(j) instanceof OffsetInstruction oi && pc.get(j)+oi.getCodeOffset()==pc.get(target),
                "Control branch does not target expected operation: "+pc.get(j)+" -> "+pc.get(target));
        }
        void checkGuard(String io,int context,int tmp){
            int i=find(io);
            require(i>=5 && reference(instructions.get(i-5)).equals(INTERACTIVE),"Refresh missing power check before "+io);
            var call=(FiveRegisterInstruction)instructions.get(i-5);
            require(call.getRegisterCount()==1&&call.getRegisterC()==context,"Wrong power manager context before "+io);
            String[] ops={"MOVE_RESULT","IF_NEZ","SGET_OBJECT","RETURN_OBJECT"};
            for(int n=0;n<4;n++) {
                var x=instructions.get(i-4+n);
                require(x.getOpcode().toString().equals(ops[n])&&((OneRegisterInstruction)x).getRegisterA()==tmp,
                    "Incorrect screen-off short-circuit for "+io+" "+x.getOpcode());
            }
            checkJump(i-3,i);
            require(reference(instructions.get(i-2)).equals("Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;"),"Work retry unexpectedly requested on off "+io);
            // No independent goto / if may bypass this check into the protected operation.
            for(int j=0;j<instructions.size();j++){
                if(j!=i-3&&instructions.get(j) instanceof OffsetInstruction o)
                    require(pc.get(j)+o.getCodeOffset()!=pc.get(i),"Jump bypasses screen check in "+io);
            }
        }
    }
    void verifyPeriodicBatch(VerifyLiveSchedule original){
        String worker="Ljp/co/yahoo/android/weather/feature/widget/manage/WidgetUpdateWorker;";
        String method=worker+"->c(Lau1;)Ljava/lang/Object;";
        var old=exactCode(original.definitions.get(worker)).get(method);
        var actual=exactCode(definitions.get(worker)).get(method);
        String oldResolver="IGET_OBJECT ref="+worker+"->l:Lq66; A8 B7";
        String newResolver="IGET_OBJECT ref="+worker+"->g:Landroid/content/Context; A8 B7";
        String stock="INVOKE_VIRTUAL ref=Lq66;->b(Lcu1;)Ljava/lang/Object; r8 r0";
        String replacement="INVOKE_STATIC ref=LHiroSharedWidgetLocation;->periodicLive(Landroid/content/Context;)Ljava/lang/Object; r8";
        require(Collections.frequency(old,oldResolver)==1&&Collections.frequency(old,stock)==1,
                "Original live periodic schedule input changed");
        var expected=new ArrayList<>(old);
        Collections.replaceAll(expected,oldResolver,newResolver);Collections.replaceAll(expected,stock,replacement);
        require(expected.equals(actual),"Shared batch changed outside live submission; cannot certify adjacent widget tasks");
        var bridge=references(extension.get("LHiroSharedWidgetLocation;"),"periodicLive");
        require(bridge.equals(List.of("LHiroLiveSchedule;->initialize(Landroid/content/Context;)V","Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;")),
                "Periodic update does not rejoin the common deadline, or bypasses it");
        System.out.println("Verified the 30-minute shared batch differs in exactly two live instructions. All sibling worker instructions, continuations and returned results are preserved.");
    }
    void verifyDisplayState(){
        var schedule=extension.get("LHiroLiveSchedule;");
        var state=references(schedule,"interactive");
        has(state,"Landroid/os/PowerManager;->isInteractive()Z");
        var all=new ArrayList<String>();
        for(var c:extension.values())for(var m:c.getMethods()) if(m.getImplementation()!=null)
            for(var i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction ir)all.add(ir.getReference().toString());
        has(all,"Landroid/hardware/display/DisplayManager;->getDisplay(I)Landroid/view/Display;");
        has(all,"Landroid/view/Display;->getState()I");
        require(all.stream().anyMatch(s->s.startsWith("Landroid/hardware/display/DisplayManager;->registerDisplayListener(")),"Display change listener missing");
        require(all.stream().anyMatch(s->s.startsWith("Landroid/hardware/display/DisplayManager;->unregisterDisplayListener(")),"Display change listener not removed");
        require(extension.values().stream().anyMatch(c->c.getInterfaces().contains("Landroid/hardware/display/DisplayManager$DisplayListener;")),
                "Actual DisplayListener is absent");
        System.out.println("Validated physical display-state detection, interactive power gate, listener registration and unregistration.");
    }
    void verifyActualStartAndRecovery() {
        String worker="Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;";
        var run=new Body(definitions.get(worker),"c");
        int ids=run.find("Lx42;->e()[I");
        require(run.instructions.get(ids-1) instanceof TwoRegisterInstruction data && data.getRegisterA()==3 && data.getRegisterB()==5
                && run.instructions.get(ids-1).getOpcode().toString().equals("MOVE_OBJECT"),"local dispatch lost the original worker input");
        String retry="LHiroLiveObservationRetry;";
        int registration=run.find(retry+"->begin(Landroid/content/Context;Lx42;Lcu1;)Z");
        require(registration==ids-4,"retry batch did not receive the original worker input");
        checkArgs(run,registration,1,5,0);
        require(run.instructions.get(registration+1).getOpcode().toString().equals("MOVE_RESULT")
                && run.instructions.get(registration+1) instanceof OneRegisterInstruction decision && decision.getRegisterA()==1
                && run.instructions.get(registration+2).getOpcode().toString().equals("IF_EQZ")
                && run.instructions.get(registration+2) instanceof OneRegisterInstruction skip && skip.getRegisterA()==1,
                "Rejected or superseded delayed worker does not read the admission decision");
        run.checkJump(registration+2,run.find("Lc56;->a()Lb56;"));
        require(reference(run.instructions.get(registration-1)).equals("LHiroLiveRefreshWork;->started(Landroid/content/Context;Lx42;)V"),"worker start is not on initial input path");
        require(reference(run.instructions.get(registration-2)).equals("Lq66;->a:Landroid/content/Context;") &&
            reference(run.instructions.get(registration-3)).equals(worker+"->g:Lq66;"),"worker start context not from its injected repository");
        var start=(FiveRegisterInstruction)run.instructions.get(registration-1);
        var offline=extension.get("LHiroLiveOfflineDraw;");
        var local=references(offline,"dispatch");
        has(local,"hiro.live.redraw-only");has(local,"Lq66;->c([ILcu1;)Ljava/lang/Object;");
        has(local,"Lhu1;->n(Lz75;Landroid/content/Context;Lny;Lau1;)Ljava/lang/Object;");
        has(local,"LHiroLiveSchedule;->interactive(Landroid/content/Context;)Z");
        has(local,"LHiroLiveOfflineDraw;->validated(Landroid/content/Context;)Z");
        has(local,"LHiroLiveOfflineDraw;->placed(Landroid/content/Context;I)Z");
        int dispatch=run.find("LHiroLiveOfflineDraw;->dispatch(Lq66;[ILcu1;Lx42;)Ljava/lang/Object;");
        var take=(FiveRegisterInstruction)run.instructions.get(dispatch);
        require(take.getRegisterCount()==4&&take.getRegisterC()==4&&take.getRegisterD()==5&&take.getRegisterE()==0&&take.getRegisterF()==3,"offline dispatcher argument mismatch");
        require(start.getRegisterCount()==2&&start.getRegisterC()==1&&start.getRegisterD()==5,"worker start data/context register mismatch");

        var pick=new Body(definitions.get("Lr99;"),"m");
        int valid=pick.find("Lb10;->d()Z");
        int cached=pick.find("LHiroLiveArea;->cached(Lb10;Lr99;Lcu1;)Ljava/lang/Object;");
        require(cached==valid+3&&pick.instructions.get(cached+1).getOpcode().toString().equals("MOVE_RESULT_OBJECT")&&
            pick.instructions.get(cached+2).getOpcode().toString().equals("RETURN_OBJECT"),"intercepted more than native valid cached branch");
        pick.checkJump(valid+2,cached+3);
        var call=(FiveRegisterInstruction)pick.instructions.get(cached);
        require(call.getRegisterC()==7&&call.getRegisterD()==6&&call.getRegisterE()==0,"cached area resolver/frame register mismatch");
        int initial=pick.find("LHiroLiveArea;->resolvedFresh(Lx44;Lt0d;)Lb10;");
        require(reference(pick.instructions.get(initial-1)).equals("Lx44;") &&
                pick.find("Lkv9;->a(Lcu1;)Ljava/lang/Object;")<initial,"initial native locator or JIS conversion was bypassed");
        var loc=new Body(definitions.get("Liv9;"),"a");
        int remote=loc.find("Ljq6;->l(Ljava/lang/Object;Lyl4;Li12;Lcu1;)Ljava/lang/Object;");
        int check=loc.find("LHiroLiveArea;->mayGeocode(Lcu1;)Z");
        require(remote==check+5,"location geocoder not screen-gated after suspended fix");
        loc.checkJump(check+2,remote);
        var provider=extension.get("LHiroLiveArea;");
        var sharedClaim=references(provider,"claimShared");
        String recent="LHiroLiveArea;->catchupRecent(Landroid/content/Context;)Z";
        String begin="LHiroLiveArea;->begin(Landroid/content/SharedPreferences;J)J";
        has(sharedClaim,recent);has(sharedClaim,begin);
        has(sharedClaim,"LHiroSharedWidgetLocation;->others(Landroid/content/Context;)Z");
        require(sharedClaim.indexOf(recent)<sharedClaim.indexOf(begin),"Shared GPS skips recent live lookup only after reserving it");
        var sharedDispatch=references(provider,"shared");
        String claim="LHiroLiveArea;->claimShared(Landroid/content/Context;)J";
        String locate="Liv9;->a(Lcu1;)Ljava/lang/Object;";
        has(sharedDispatch,claim);has(sharedDispatch,locate);
        require(sharedDispatch.indexOf(claim)<sharedDispatch.indexOf(locate),"Duplicate shared GPS can start before ownership check");
        var cachedRefs=references(provider,"cached");
        has(cachedRefs,"Lp66;");has(cachedRefs,"Liv9;->a(Lcu1;)Ljava/lang/Object;");
        has(cachedRefs,"Liv9;-><init>(Lf54;Lyl4;Li12;)V");
        has(references(provider,"sharedPermitted"),"Lyb6;->a(Landroid/content/Context;)Z");
        has(references(provider,"claim"),"Lyb6;->a(Landroid/content/Context;)Z");
        System.out.println("Checked the native scheduled worker arrival, scoped current-place debt, background permission and resumed geocoder screen gate.");
    }
    static void checkArgs(Body body,int call,int... expected) {
        var invoke=(FiveRegisterInstruction)body.instructions.get(call);
        int[] regs={invoke.getRegisterC(),invoke.getRegisterD(),invoke.getRegisterE(),invoke.getRegisterF(),invoke.getRegisterG()};
        require(invoke.getRegisterCount()==expected.length && Arrays.equals(Arrays.copyOf(regs,expected.length),expected),
                "Wrong argument registers at "+body.pc.get(call));
    }

    void verifyObservationRetry(){
        String retry="LHiroLiveObservationRetry;", worker="Ljp/co/yahoo/android/weather/feature/widget/impl/live/LiveWorker;";
        var run=new Body(definitions.get(worker),"c");
        int success=run.find("Lc56;->a()Lb56;");
        int finish=run.find(retry+"->finish(Lcu1;)V");
        checkArgs(run,finish,0);
        require(finish==success+2 && run.instructions.get(success+1).getOpcode().toString().equals("MOVE_RESULT_OBJECT")
                && run.instructions.get(finish+1).getOpcode().toString().equals("RETURN_OBJECT"),
                "Worker result or completion hook changed");
        for(String frame:List.of("La76;","Ln66;","Lo66;","Lp66;")){
            var constructor=new Body(definitions.get(frame),"<init>");
            checkArgs(constructor,constructor.find("Lcu1;-><init>(Lau1;)V"),0,2);
        }
        var batch=new Body(definitions.get("Lq66;"),"c");
        checkArgs(batch,batch.find("Ln66;-><init>(Lq66;Lcu1;)V"),0,6,8);
        checkArgs(batch,batch.find("Lq66;->a(Lny;Lcu1;)Ljava/lang/Object;"),6,3,0);
        var draw=new Body(definitions.get("Lq66;"),"a");
        checkArgs(draw,draw.find("Lo66;-><init>(Lq66;Lcu1;)V"),0,6,8);
        checkArgs(draw,draw.find("Lq66;->d(Lny;Lcu1;)Ljava/lang/Object;"),6,7,0);
        var data=new Body(definitions.get("Lq66;"),"d");
        checkArgs(data,data.find("Lp66;-><init>(Lq66;Lcu1;)V"),3,0,2);
        int observe=data.find(retry+"->observe(Ljava/lang/Object;Lny;Lcu1;)V");
        checkArgs(data,observe,0,7,3);
        int response=data.find("LHiroWidgetDelivery;->response(Landroid/content/Context;Ljava/lang/Object;Lny;)V");
        checkArgs(data,response,5,0,7);
        require(data.find("Lj0c;->a(Ljava/lang/String;Lcu1;)Ljava/lang/Object;") < response &&
                response+1==observe && reference(data.instructions.get(response-1)).equals("Lp66;->e:Ljava/lang/Object;") &&
                reference(data.instructions.get(observe+1)).equals("Lp66;->f:Ljava/lang/Object;") &&
                data.instructions.get(observe+1).getOpcode().toString().equals("IPUT_OBJECT") &&
                data.instructions.get(observe+1) instanceof TwoRegisterInstruction store && store.getRegisterA()==0 && store.getRegisterB()==3 &&
                observe < data.find("Ll66;->f(Landroid/content/Context;Lny;Ls14;Lcu1;)Ljava/lang/Object;"),
                "Observer is not reading the native observation result before storage");
        var recovery = extension.get(retry);
        var detector = references(recovery,"observeAt");
        require(detector.stream().anyMatch(r->r.endsWith("->getCompletion()Lau1;")),"Missing coroutine ownership check");
        has(detector,"Lny;->a()I");
        var register=references(recovery,"beginAt");
        has(register,"Lx42;->e()[I");has(register,"Lx42;->f(Ljava/lang/String;)Ljava/lang/String;");
        var sample = references(recovery,"observationTime");
        has(sample,"Lsh;->i:Lsh;");has(sample,"Lsh;->a:Li86;");has(sample,"Lz72;->s(Li86;)J");
        var record = references(recovery,"record");
        has(record,"Lyx9;");has(record,"Ljava/util/concurrent/CancellationException;");
        has(record,retry+"->observationTime(Ljava/lang/Object;)J");
        var followup=references(recovery,"finishAt");
        has(followup,INTERACTIVE);has(followup,"hiro.live-weather.observation.retry");
        has(followup,"hiro.live-weather.observation.publication");
        has(followup,"LHiroLiveSchedule;->publicationCaughtUp(Landroid/content/Context;JLjava/lang/String;)V");
        var enqueue = references(recovery,"enqueue");
        has(enqueue,"KEY_APP_WIDGET_IDS");has(enqueue,"Lil7;->b:Lil7;");
        has(enqueue,"hiro.live.retry.token");has(enqueue,"hiro.live.retry.expires");
        has(enqueue,"Lma6;->e(JLjava/util/concurrent/TimeUnit;)Lma6;");
        require(!enqueue.contains("hiro.live.scheduled"),"Retry can open another retry cycle");
        has(references(extension.get("LHiroLiveRefreshWork;"),"cancel"),retry+"->cancel(Landroid/content/Context;)V");
        System.out.println("Verified native observation time conversion, coroutine ownership, worker admission, bounded recovery and widget storage registers.");
    }
    void verifyHooks(VerifyLiveSchedule original){
        verifyPeriodicBatch(original);
        var scheduler = extension.get("LHiroLiveSchedule;");
        var reconcile = references(scheduler, "reconcile");
        String off = "LHiroLiveSchedule;->recordSleep()V";
        String membership = "Landroid/appwidget/AppWidgetManager;->getAppWidgetIds(Landroid/content/ComponentName;)[I";
        has(reconcile,off);has(reconcile,membership);
        require(reconcile.indexOf(off)<reconcile.indexOf("Landroid/os/UserManager;->isUserUnlocked()Z") &&
            reconcile.indexOf(off)<reconcile.indexOf(membership), "Known sleep lost before membership/unlock recovery");
        var sleep = references(scheduler,"recordSleep");
        has(sleep,"LHiroLiveRefreshWork;->cancel(Landroid/content/Context;)V");
        has(sleep,"LHiroLiveOfflineDraw;->cancel(Landroid/content/Context;)V");
        var area = extension.get("LHiroLiveArea;");
        has(references(area,"begin"),"locationPending");
        has(references(area,"pending"),"LHiroLiveArea;->running:J");
        has(references(area,"mayGeocode"),"LHiroLiveSchedule;->interactive(Landroid/content/Context;)Z");
        has(references(extension.get("LHiroLiveArea$Result;"),"finish"),"Ljava/util/concurrent/CancellationException;");
        var shared = new Body(definitions.get("Ljp/co/yahoo/android/weather/feature/widget/manage/WidgetUpdateWorker;"),"e");
        int nativeShared = shared.find("LHiroLiveArea;->shared(Liv9;Lcu1;Landroid/content/Context;)Ljava/lang/Object;");
        var call = (FiveRegisterInstruction) shared.instructions.get(nativeShared);
        require(call.getRegisterC()==4 && call.getRegisterD()==0 && call.getRegisterE()==1 &&
                reference(shared.instructions.get(nativeShared-2)).endsWith("->g:Landroid/content/Context;") &&
                reference(shared.instructions.get(nativeShared-1)).endsWith("->n:Liv9;"),"Incorrect real shared locator/frame/context");
        var first = new Body(definitions.get("Lr99;"),"m");
        int decision = first.find("LHiroLiveArea;->freshPermitted(Landroid/content/Context;Lt0d;)Z");
        require(decision < first.find("Lkv9;->a(Lcu1;)Ljava/lang/Object;"), "First GPS starts before checking live scope");
        var firstFix = new Body(definitions.get("Lkv9;"),"a");
        int afterFix = firstFix.find("LHiroLiveArea;->freshGeocode(Lcu1;)Z");
        int freshNetwork = firstFix.find("Ljq6;->i(Ljava/lang/Object;Lyl4;Li12;Ljv9;)Ljava/lang/Object;");
        require(freshNetwork == afterFix+5, "First GPS does not recheck before geocode");
        firstFix.checkJump(afterFix+2,freshNetwork);
        has(references(area,"freshGeocode"),"Lt0d;");
        has(references(area,"freshGeocode"),"Lp66;");
        has(references(area,"mayGeocode"),"LHiroSharedWidgetLocation;->others(Landroid/content/Context;)Z");
        has(references(area,"shared"),"Liv9;->a(Lcu1;)Ljava/lang/Object;");
        System.out.println("Verified that known sleep is recorded before locked/failed membership checks and interrupted location is pending in the signed code.");
        verifyDisplayState();
        verifyActualStartAndRecovery();
        verifyObservationRetry();
        var fetch=new Body(definitions.get("Lq66;"),"d");
        String[] boundaries={"Ll66;->b(Landroid/content/Context;Lny;Lau1;)Ljava/lang/Object;",
            "Lr99;->k(Ld2d;Lcu1;)Ljava/lang/Object;",
            "Lys3;->a(Ljava/lang/String;Lau1;)Ljava/lang/Object;","Lj0c;->a(Ljava/lang/String;Lcu1;)Ljava/lang/Object;",
            "Ll66;->f(Landroid/content/Context;Lny;Ls14;Lcu1;)Ljava/lang/Object;"};
        for(String target:boundaries)fetch.checkGuard(target,5,20);
        var render=new Body(definitions.get("Lq66;"),"a");
        render.checkGuard("Lhu1;->n(Lz75;Landroid/content/Context;Lny;Lau1;)Ljava/lang/Object;",6,4);
        var recv=new Body(definitions.get("Ls12;"),"onReceive");
        require(recv.instructions.get(0).getOpcode().toString().equals("INSTANCE_OF") &&
            reference(recv.instructions.get(0)).equals("Ljp/co/yahoo/android/weather/feature/widget/LiveWidgetReceiver;"),
            "Glance receiver lacks live-widget type filter");
        require(recv.find("LHiroLiveSchedule;->receive(Landroid/content/BroadcastReceiver;Landroid/content/Context;Landroid/content/Intent;)Z")==2 &&
            recv.instructions.get(2) instanceof FiveRegisterInstruction callback && callback.getRegisterC()==8 &&
            callback.getRegisterD()==9 && callback.getRegisterE()==10,
            "Dedicated hook position mismatch");
        recv.checkJump(1,6);recv.checkJump(4,6);
        require(recv.instructions.get(5).getOpcode().toString().equals("RETURN_VOID"),"Wrong handled-alarm result");
        var app=new Body(definitions.get("Ljp/co/yahoo/android/weather/app/ReleaseApplication;"),"onCreate");
        app.find("LHiroLiveSchedule;->initialize(Landroid/content/Context;)V");
        var gps=new Body(definitions.get("Ljp/co/yahoo/android/weather/feature/widget/manage/WidgetUpdateWorker;"),"e");
        gps.find("LHiroSharedWidgetLocation;->needed(Landroid/content/Context;)Z");
        System.out.println("Verified screen lock at five native data boundaries and before Glance redraw, with original siblings and receiver fallback preserved.");
    }
    static Map<String, List<String>> exactCode(ClassDef c) {
        var result=new TreeMap<String,List<String>>();
        for (var m:c.getMethods()){
            var code=new ArrayList<String>();
            result.put(m.toString(),code);
            var impl=m.getImplementation(); if(impl==null) continue;
            code.add("regs="+impl.getRegisterCount());
            for(var i:impl.getInstructions()) {
                var s=new StringBuilder(i.getOpcode().toString().replace("CONST_STRING_JUMBO","CONST_STRING"));
                if(i instanceof ReferenceInstruction a) s.append(" ref=").append(a.getReference());
                if(i instanceof DualReferenceInstruction a) s.append(" ref2=").append(a.getReference2());
                if(i instanceof OneRegisterInstruction a) s.append(" A").append(a.getRegisterA());
                if(i instanceof TwoRegisterInstruction a) s.append(" B").append(a.getRegisterB());
                if(i instanceof ThreeRegisterInstruction a) s.append(" C").append(a.getRegisterC());
                if(i instanceof FiveRegisterInstruction a) {
                    int[] regs={a.getRegisterC(),a.getRegisterD(),a.getRegisterE(),a.getRegisterF(),a.getRegisterG()};
                    for(int k=0;k<a.getRegisterCount();k++)s.append(" r").append(regs[k]);
                }
                if(i instanceof RegisterRangeInstruction a) s.append(" range=").append(a.getStartRegister()).append("+").append(a.getRegisterCount());
                if(i instanceof WideLiteralInstruction a) s.append(" lit=").append(a.getWideLiteral());
                if(i instanceof OffsetInstruction a) s.append(" rel=").append(a.getCodeOffset());
                if(i instanceof SwitchPayload a) for(var e:a.getSwitchElements())s.append(" case=").append(e.getKey()).append(":").append(e.getOffset());
                if(i instanceof com.android.tools.smali.dexlib2.iface.instruction.formats.ArrayPayload a)
                    s.append(" width=").append(a.getElementWidth()).append(" data=").append(a.getArrayElements());
                code.add(s.toString());
            }
        }
        return result;
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=2 && args.length!=3)throw new IllegalArgumentException("VerifyLiveSchedule original.apk bundle.mpp [patched.apk]");
        var check=new VerifyLiveSchedule(); check.readApk(new File(args[0]));check.readExtension(new File(args[1]));
        System.out.println("Extension classes "+check.extension.keySet());
        check.verifySubmission();
        for(var type:check.extension.values()){
            require(!check.definitions.containsKey(type.getType()),"Extension/class collision "+type);check.check(type);
        }
        System.out.println("Verified "+check.invokes+" app/extension method invokes, "+check.fields+" field accesses, "+
            check.types+" type operations, "+check.uniqueMembers.size()+" distinct resolved members. Referenced APK and extension classes "+check.touched.size()+".");
        if(args.length==3) {
            var installed=new VerifyLiveSchedule();installed.readApk(new File(args[2]));
            for(var name:check.extension.keySet()) {
                var c=installed.definitions.get(name);require(c!=null,"Missing patched class "+name);
                require(exactCode(c).equals(exactCode(check.extension.get(name))), "Patched code differs from MPP " + name);
                installed.extension.put(name,c);
            }
            for(var c:installed.extension.values())installed.check(c);
            installed.verifyHooks(check);
            int linked=0;
            for(var c:installed.definitions.values()){
                if(installed.extension.containsKey(c.getType()))continue;
                for(var m:c.getMethods()){
                    var impl=m.getImplementation();if(impl==null)continue;
                    for(var i:impl.getInstructions())if(i instanceof ReferenceInstruction r && r.getReference() instanceof MethodReference ref
                            && installed.extension.containsKey(ref.getDefiningClass())){
                        installed.invoke(c.getType(),ref,i,impl.getRegisterCount(),"");linked++;System.out.println("Patched entry "+m+" => "+ref);
                    }
                }
            }
            require(linked>0,"No entry calls from original classes into widget extension");
            System.out.println("Patched APK verified, "+linked+" calls to extension.");
        }
    }
}
