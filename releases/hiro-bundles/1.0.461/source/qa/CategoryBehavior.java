import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.io.File;
import java.util.*;

public class CategoryBehavior {
    static final String IDS = "for_you_snoozed_topic_ids", EXP = IDS + "_expiration";
    static final String REPO = "Lcom/x/repositories/home/k;", STORE = "Lcom/x/http/t;";
    enum Obj { REPO, STORE, PREFS, CLOCK, EDIT }
    record Pair(Method reader, Method clear, Method startup) {}

    // Execute the reopened DEX instruction streams, following signed code-unit offsets.
    // Mock only the receiver fields, preference backend, clock, and called library methods.
    static class Frame {
        final Map<String, Object> prefs = new HashMap<>();
        final Set<String> staged = new LinkedHashSet<>();
        int commits, applies;
        static final long NOW = 1000L;

        Object getField(Object obj, String ref) {
            if (obj == Obj.REPO && ref.equals(REPO + "->a:Lcom/x/common/api/n;")) return Obj.STORE;
            if (obj == Obj.STORE && ref.equals(STORE + "->b:Lcom/x/clock/c;")) return Obj.CLOCK;
            if (obj == Obj.STORE && ref.equals(STORE + "->a:Lcom/x/common/api/q;")) return Obj.PREFS;
            throw new AssertionError(ref);
        }
        Object invoke(MethodReference ref, List<Object> args) {
            Object self = args.isEmpty() ? null : args.get(0);
            return switch (ref.toString()) {
                case "Lcom/x/clock/c;->now()Lkotlin/time/Instant;" -> { require(self == Obj.CLOCK, "clock"); yield NOW; }
                case "Lkotlin/time/Instant$Companion;->a(J)Lkotlin/time/Instant;" -> self;
                case "Lkotlin/time/Instant;->a(Lkotlin/time/Instant;)I" -> Long.compare((Long)self, (Long)args.get(1));
                case "Lcom/x/common/api/q;->getLong(Ljava/lang/String;J)J" -> {
                    require(self == Obj.PREFS, "read long"); yield prefs.getOrDefault(args.get(1), args.get(2));
                }
                case "Lcom/x/common/api/q;->b(Ljava/lang/String;)Ljava/lang/String;" -> {
                    require(self == Obj.PREFS, "read string"); yield prefs.get(args.get(1));
                }
                case "Lcom/x/common/api/q;->e()Lcom/x/common/api/p;" -> {
                    require(self == Obj.PREFS, "get editor"); staged.clear(); yield Obj.EDIT;
                }
                case "Lcom/x/common/api/p;->remove(Ljava/lang/String;)V" -> {
                    require(self == Obj.EDIT, "remove"); staged.add((String)args.get(1)); yield null;
                }
                case "Lcom/x/common/api/p;->commit()V", "Lcom/x/common/api/p;->apply()V" -> {
                    require(self == Obj.EDIT, "persist"); staged.forEach(prefs::remove); staged.clear();
                    if (ref.getName().equals("commit")) commits++; else applies++;
                    yield null;
                }
                case "Lkotlin/collections/CollectionsKt;->emptyList()Ljava/util/List;" -> List.of();
                case "Ljava/lang/String;->length()I" -> ((String)self).length();
                case "Lkotlin/text/l;->z0(Ljava/lang/CharSequence;[Ljava/lang/String;II)Ljava/util/List;" ->
                    Arrays.asList(((String)self).split(java.util.regex.Pattern.quote(((String[])args.get(1))[0]),-1));
                case "Ljava/util/ArrayList;-><init>()V" -> null;
                case "Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;" -> ((Iterable<?>)self).iterator();
                case "Ljava/util/Iterator;->hasNext()Z" -> ((Iterator<?>)self).hasNext() ? 1 : 0;
                case "Ljava/util/Iterator;->next()Ljava/lang/Object;" -> ((Iterator<?>)self).next();
                case "Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z" -> {
                    @SuppressWarnings("unchecked") var list = (List<Object>)self;
                    yield list.add(args.get(1)) ? 1 : 0;
                }
                default -> throw new AssertionError("unhandled callee "+ref);
            };
        }
        // Test the constructor slice between the state registration and the first post-reset guard.
        // The saved feature flag and repository parameter are inputs at this boundary.
        void runStartup(Pair code, boolean resetFlag) {
            var m=code.startup;
            Map<Integer,Instruction> at=new LinkedHashMap<>();
            int off=0, start=-1;
            for (Instruction i:m.getImplementation().getInstructions()) {
                at.put(off,i); off+=i.getCodeUnits();
                if(i instanceof ReferenceInstruction r && r.getReference().toString().equals(
                        "Lcom/arkivanov/essenty/statekeeper/l;->d(Ljava/lang/String;Lkotlinx/serialization/KSerializer;Lkotlin/jvm/functions/Function0;)V")) {
                    require(start==-1,"ambiguous state registration");
                    start=off;
                }
            }
            Instruction guard=Objects.requireNonNull(at.get(start));
            require(guard.getOpcode()==Opcode.IF_EQZ,"restart guard");
            int end=start+((OffsetInstruction)guard).getCodeOffset();
            require(at.get(end).getOpcode()==Opcode.IF_EQZ,"next startup guard");
            Object[] v=new Object[m.getImplementation().getRegisterCount()];
            v[((OneRegisterInstruction)guard).getRegisterA()]=resetFlag?1:0;
            var firstLoad=(TwoRegisterInstruction)at.get(start+guard.getCodeUnits());
            v[firstLoad.getRegisterB()]=Obj.REPO;
            for(int pc=start;pc<end;) {
                var i=at.get(pc);
                int next=pc+i.getCodeUnits();
                switch(i.getOpcode()) {
                    case IF_EQZ -> { if(Integer.valueOf(0).equals(v[((OneRegisterInstruction)i).getRegisterA()])) next=pc+((OffsetInstruction)i).getCodeOffset(); }
                    case IGET_OBJECT -> {var r=(TwoRegisterInstruction)i; v[r.getRegisterA()]=getField(v[r.getRegisterB()],((ReferenceInstruction)i).getReference().toString());}
                    case CHECK_CAST -> require(v[((OneRegisterInstruction)i).getRegisterA()]==Obj.STORE,"startup receiver");
                    case INVOKE_VIRTUAL -> {
                        var r=(FiveRegisterInstruction)i;
                        require(((ReferenceInstruction)i).getReference().toString().equals(code.clear.toString())&&v[r.getRegisterC()]==Obj.STORE,"native startup clear");
                        execute(code.clear,Obj.STORE);
                    }
                    case NOP -> {}
                    default -> throw new AssertionError("unknown startup opcode "+i.getOpcode());
                }
                require(next>pc && next<=end,"unexpected slice exit");
                pc=next;
            }
        }
        Object execute(Method m, Obj receiver) {
            var impl = m.getImplementation();
            Map<Integer,Instruction> at = new HashMap<>();
            int end = 0;
            for (Instruction i : impl.getInstructions()) { at.put(end,i); end += i.getCodeUnits(); }
            Object[] v = new Object[impl.getRegisterCount()];
            v[v.length-1] = receiver;
            Object result = null;
            int pc = 0;
            for (int steps = 0; steps < 1000; steps++) {
                Instruction i = Objects.requireNonNull(at.get(pc),"invalid PC "+pc);
                int a = i instanceof OneRegisterInstruction r ? r.getRegisterA() : -1;
                int b = i instanceof TwoRegisterInstruction r ? r.getRegisterB() : -1;
                Reference ref = i instanceof ReferenceInstruction r ? r.getReference() : null;
                int next = pc + i.getCodeUnits();
                int jump = i instanceof OffsetInstruction o ? pc+o.getCodeOffset() : -1;
                var args = new ArrayList<Object>();
                if (i instanceof FiveRegisterInstruction r) {
                    int[] registers = {r.getRegisterC(),r.getRegisterD(),r.getRegisterE(),r.getRegisterF(),r.getRegisterG()};
                    for (int n=0; n<r.getRegisterCount(); n++) args.add(v[registers[n]]);
                }
                switch (i.getOpcode()) {
                    case NOP, CHECK_CAST -> {}
                    case CONST_4, CONST_16, CONST -> v[a] = ((NarrowLiteralInstruction)i).getNarrowLiteral();
                    case CONST_WIDE_16 -> v[a] = ((WideLiteralInstruction)i).getWideLiteral();
                    case CONST_STRING, CONST_STRING_JUMBO -> v[a] = ((StringReference)ref).getString();
                    case MOVE_OBJECT -> v[a] = v[b];
                    case MOVE_RESULT, MOVE_RESULT_OBJECT, MOVE_RESULT_WIDE -> v[a] = result;
                    case IGET_OBJECT -> v[a] = getField(v[b], ref.toString());
                    case SGET_OBJECT -> { require(ref.toString().equals("Lkotlin/time/Instant;->c:Lkotlin/time/Instant;"),"static field"); v[a] = 0L; }
                    case NEW_INSTANCE -> { require(ref.toString().equals("Ljava/util/ArrayList;"),"new"); v[a] = new ArrayList<>(); }
                    case FILLED_NEW_ARRAY -> { require(ref.toString().equals("[Ljava/lang/String;"),"array"); result=args.toArray(String[]::new); }
                    case INVOKE_DIRECT, INVOKE_STATIC, INVOKE_VIRTUAL, INVOKE_INTERFACE -> result=invoke((MethodReference)ref,args);
                    case IF_NEZ -> { if (v[a]!=null && !Integer.valueOf(0).equals(v[a])) next=jump; }
                    case IF_EQZ -> { if (v[a]==null || Integer.valueOf(0).equals(v[a])) next=jump; }
                    case IF_GEZ -> { if ((Integer)v[a]>=0) next=jump; }
                    case IF_LEZ -> { if ((Integer)v[a]<=0) next=jump; }
                    case GOTO -> next=jump;
                    case RETURN_OBJECT -> { return v[a]; }
                    case RETURN_VOID -> { return null; }
                    default -> throw new AssertionError("unhandled opcode "+i.getOpcode());
                }
                pc = next;
            }
            throw new AssertionError("step limit");
        }
    }
    static Pair load(String path) throws Exception {
        var dexes = DexFileFactory.loadDexContainer(new File(path), Opcodes.forApi(37));
        Method reader = null, clear = null, startup = null;
        for (String dexName : dexes.getDexEntryNames()) {
            var dex = dexes.getEntry(dexName).getDexFile();
            if (dex.getStringReferences().stream().noneMatch(s->s.getString().equals(IDS))) continue;
            for (var cls : dex.getClasses()) {
                if (!Set.of(REPO, STORE,"Lcom/x/home/foryou/x;").contains(cls.getType())) continue;
                for (var m : cls.getMethods()) {
                    if (cls.getType().equals("Lcom/x/home/foryou/x;") && m.getName().equals("<init>") && m.getParameterTypes().size()==21) {require(startup==null,"duplicate constructor");startup=m;}
                    if (m.toString().equals(REPO+"->a()Ljava/util/List;")) { require(reader==null,"duplicate reader"); reader=m; }
                    if (m.toString().equals(STORE+"->a()V")) { require(clear==null,"duplicate clear"); clear=m; }
                }
            }
        }
        return new Pair(Objects.requireNonNull(reader), Objects.requireNonNull(clear), Objects.requireNonNull(startup));
    }
    static void require(boolean ok, String where) { if (!ok) throw new AssertionError(where); }
    record Case(String name, String ids, Long expiry, List<String> list) {}
    public static void main(String[] args) throws Exception {
        String label=args[0];
        boolean patched = switch(label){case "patched"->true;case "stock"->false;default->throw new IllegalArgumentException(label);};
        Pair code=load(args[1]);
        var many=List.of("161","222","99");
        List<Case> cases=List.of(
            new Case("expired","161,,222,99,",999L,many), new Case("at_expiry","161,,222,99,",1000L,many),
            new Case("future","161,,222,99,",1001L,many), new Case("missing_expiry","161,,222,99,",null,many),
            new Case("empty_string","",999L,List.of()), new Case("missing_ids",null,1001L,List.of()),
            new Case("no_prefs",null,null,List.of()));
        for (Case c:cases) {
            Frame f=new Frame();
            f.prefs.put("unrelated","intact");
            if (c.ids!=null) f.prefs.put(IDS,c.ids);
            if (c.expiry!=null) f.prefs.put(EXP,c.expiry);
            Map<String,Object> initial=new HashMap<>(f.prefs);
            boolean expires=!patched&&(c.expiry==null||c.expiry<=Frame.NOW);
            Object result=f.execute(code.reader,Obj.REPO);
            require(Objects.equals(result,expires?List.of():c.list),c.name+" returned "+result);
            require(f.prefs.equals(expires?Map.of("unrelated","intact"):initial),c.name+" prefs");
            require(f.applies==(expires?1:0)&&f.commits==0,c.name+" persistence calls");
            System.out.printf("%s %s returned=%s automaticWrites=%d%n",label,c.name,result,f.applies);
        }
        for (boolean flag : List.of(false,true)) {
            Frame old=new Frame();
            old.prefs.put(IDS,"161,,222,99,"); old.prefs.put(EXP,1001L); old.prefs.put("unrelated","intact");
            Frame fresh=new Frame(); fresh.prefs.putAll(old.prefs);
            fresh.runStartup(code,flag);
            boolean erased=flag&&!patched;
            require(fresh.prefs.equals(erased?Map.of("unrelated","intact"):old.prefs)&&fresh.commits==(erased?1:0),"restart");
            Object after=fresh.execute(code.reader,Obj.REPO);
            require(after.equals(erased?List.of():many),"read after restart");
            System.out.println(label+" constructor resetFlag="+flag+" resultAfterStartup="+after+" commits="+fresh.commits);
        }
        Frame f=new Frame();
        f.prefs.put(IDS,"42"); f.prefs.put(EXP,1001L);f.prefs.put("unrelated","intact");
        f.execute(code.clear, Obj.STORE);
        require(f.prefs.equals(Map.of("unrelated","intact"))&&f.commits==1&&f.applies==0,"explicit clear storage");
        require(f.execute(code.reader,Obj.REPO).equals(List.of()),"read after explicit clear");
        System.out.println(label+" explicit_clear removed IDs and expiration and preserved unrelated preference; subsequent read empty");
    }
}
