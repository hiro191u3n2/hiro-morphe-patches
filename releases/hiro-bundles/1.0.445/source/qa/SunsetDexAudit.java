import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.io.File;
import java.util.*;

/** Resolve release DEX app references against the real app instead of javac link stubs. */
final class SunsetDexAudit {
    static final String OWNER="Lwi1;", CARD="Lapp/hiro/yahooweather/card/WeatherCard;";
    static final String ENTRY="LHiroLiveWeatherCard;";
    static final Set<String> outside=Set.of("Ljava/","Landroid/","Ldalvik/","Lsun/","Lorg/xmlpull/","Lorg/w3c/","Lorg/xml/","Lorg/json/","Ljavax/");
    static Map<String,ClassDef> read(String apk)throws Exception{
        Map<String,ClassDef> classes=new HashMap<>();
        var archive=DexFileFactory.loadDexContainer(new File(apk),Opcodes.forApi(37));
        for(String member:archive.getDexEntryNames())for(ClassDef type:archive.getEntry(member).getDexFile().getClasses())
            check(classes.put(type.getType(),type)==null,"duplicate class "+type);
        return classes;
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static String pkg(String name){return name.substring(0,name.lastIndexOf('/')+1);}
    static boolean isHelper(String type){return type.equals(ENTRY)||type.equals("LHiroSunset;")||type.startsWith("LHiroLiveWeatherCard$")||type.startsWith("Lapp/hiro/yahooweather/card/");}
    static boolean testLibrary(String type){
        while(type.startsWith("["))type=type.substring(1);
        if(!type.startsWith("L"))return true;
        for(String prefix:outside)if(type.startsWith(prefix))return true;
        return false;
    }
    static final class Hit{
        final String type;final int flags;
        Hit(String type,int flags){this.type=type;this.flags=flags;}
    }
    static Hit resolve(Map<String,ClassDef> classes,String owner,Reference ref,Set<String> seen){
        if(owner==null||!seen.add(owner))return null;
        ClassDef c=classes.get(owner);if(c==null)return null;
        if(ref instanceof MethodReference r){
            for(Method m:c.getMethods())
                if(m.getName().equals(r.getName())&&m.getReturnType().equals(r.getReturnType())&&m.getParameterTypes().equals(r.getParameterTypes()))
                    return new Hit(owner,m.getAccessFlags());
        }else{
            FieldReference r=(FieldReference)ref;
            for(Field f:c.getFields())if(f.getName().equals(r.getName())&&f.getType().equals(r.getType()))
                return new Hit(owner,f.getAccessFlags());
        }
        Hit h=resolve(classes,c.getSuperclass(),ref,seen);if(h!=null)return h;
        for(String face:c.getInterfaces()) {h=resolve(classes,face,ref,seen);if(h!=null)return h;}
        return null;
    }
    static void accessible(String here,String there,int flags,String ref){
        check((flags&2)==0||here.equals(there),"private reference "+here+" -> "+ref);
        check((flags&1)!=0||pkg(here).equals(pkg(there)),"package access "+here+" -> "+ref);
    }
    static List<String> refs(ClassDef type,String method){
        List<String> refs=new ArrayList<>();
        for(Method m:type.getMethods())if(m.getName().equals(method)&&m.getImplementation()!=null)
            for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r)refs.add(r.getReference().toString());
        return refs;
    }
    public static void main(String[] args)throws Exception{
        Map<String,ClassDef> old=read(args[0]),app=read(args[1]);
        check(app.keySet().containsAll(old.keySet()),"original classes lost");
        check(!old.containsKey(CARD)&&app.containsKey(CARD)&&app.containsKey(ENTRY),"extension classes missing");
        List<String> origRefs=refs(old.get(OWNER),"e"),patchedRefs=refs(app.get(OWNER),"e");
        List<String> fallback=new ArrayList<>();
        for(String r:patchedRefs)if(!r.startsWith(ENTRY))fallback.add(r);
        check(origRefs.equals(fallback),"unexpected original wi1.e reference change");
        check(patchedRefs.stream().filter(x->x.startsWith(ENTRY)).count()==1,"missing/duplicate design entry");
        // Resolve the enum and model against the shipped implementation, not their Java linkage stubs.
        List<String> model=refs(app.get("Lgq3;"),"toString"), metrics=refs(app.get("Lh66;"),"<clinit>");
        int sunrise=model.indexOf(", sunrise="), sunset=model.indexOf(", sunset="), reliability=model.indexOf(", reliability=");
        check(sunrise>=0 && sunset>sunrise && reliability>sunset,"unexpected forecast day model");
        check(model.subList(sunrise,sunset).contains("Lgq3;->q:Lq96;"),"sunrise role changed");
        check(model.subList(sunset,reliability).contains("Lgq3;->r:Lq96;"),"sunset role changed");
        int pressure=metrics.indexOf("PRESSURE"), sunshine=metrics.indexOf("SUNSHINE");
        check(pressure>=0 && sunshine>pressure && metrics.subList(pressure,sunshine).contains("Lh66;->f:Lh66;"),
                "original pressure enum mismatch");
        List<String> drawer=refs(app.get(ENTRY),"show"), worker=refs(app.get("Lq66;"),"d");
        check(drawer.stream().noneMatch(x->x.equals("Lh66;->f:Lh66;")),"old pressure metric still read by card");
        check(drawer.stream().filter(x->x.startsWith("LHiroSunset;->read(")).count()==1,"sunset lookup missing or duplicated");
        check(worker.stream().filter(x->x.startsWith("LHiroSunset;->capture(")).count()==1,"missing/duplicate stock forecast capture");
        check(worker.stream().filter(x->x.startsWith("LHiroSunset;->select(")).count()==1,"missing/duplicate resolved area selection");
        Set<String> foreign=new TreeSet<>();
        int refs=0;
        for(ClassDef c:app.values())for(Method m:c.getMethods()){
            boolean helper=isHelper(c.getType());
            if(m.getImplementation()==null||(!helper&&!c.getType().equals(OWNER)&&!c.getType().equals("Lq66;")))continue;
            for(Instruction i:m.getImplementation().getInstructions()){
                if(!(i instanceof ReferenceInstruction ir))continue;Reference ref=ir.getReference();
                String owner=ref instanceof MethodReference r?r.getDefiningClass():ref instanceof FieldReference f?f.getDefiningClass():null;
                if(owner==null)continue;
                if(!helper&&!owner.equals(ENTRY)&&!owner.equals("LHiroSunset;"))continue;
                if (c.getType().equals("LHiroSunset;"))
                    check(!owner.startsWith("Ljava/net/")&&!owner.startsWith("Landroid/net/"),"unexpected network reference "+ref);
                if(testLibrary(owner))continue;
                check(app.containsKey(owner),"unresolved app class "+owner+" from "+m);
                accessible(c.getType(),owner,app.get(owner).getAccessFlags(),ref.toString());
                Hit h=resolve(app,owner,ref,new HashSet<>());
                check(h!=null,"unresolved member "+ref+" from "+m);
                accessible(c.getType(),h.type,h.flags,ref.toString());
                String op=i.getOpcode().name();
                if(ref instanceof MethodReference)check(((h.flags&8)!=0)==op.startsWith("INVOKE_STATIC"),"static/instance mismatch "+op+" "+ref);
                else check(((h.flags&8)!=0)==(op.startsWith("SGET")||op.startsWith("SPUT")),"field static mismatch "+ref);
                if(op.startsWith("INVOKE_INTERFACE"))check((app.get(owner).getAccessFlags()&0x200)!=0,"class called as interface: "+ref);
                refs++;
                if(helper&&!isHelper(owner))foreign.add(ref.toString());
            }
        }
        for(String token:new String[]{"wi1;->a0(","ju6;->x(","yoc;->d(","k92;->a:J","k92;->b:J","di3;-><init>(J)V","Lgq3;->r:Lq96;","Lq96;->a:Ljava/time/LocalTime;","Lgq3;->a:Ly76;","Ly76;->a:Ljava/time/LocalDate;","Lmr3;->c:Ljava/util/List;","Lb10;->b:Ljava/lang/String;","Lja7;->c:Ljava/lang/String;"})
            check(foreign.stream().anyMatch(x->x.contains(token)),"original app path missing: "+token);
        System.out.println("Original classes kept: "+old.size()+"; app-member references resolved with access/opcode checks: "+refs);
        System.out.println("Single resolved-area selection, forecast capture and sunset read. Original Compose fallback, stock formatter, sunset model and click action verified.");
        System.out.println("Adapter app references: "+foreign);
    }
}
