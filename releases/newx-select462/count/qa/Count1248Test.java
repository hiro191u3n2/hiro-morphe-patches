package app.hiro.newxui.patches;

import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10x;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.util.*;

public class Count1248Test {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    static int targetIndex(List<Instruction> instructions, int index) {
        int address=0;
        for(int i=0;i<index;i++)address+=instructions.get(i).getCodeUnits();
        int destination=address+((OffsetInstruction)instructions.get(index)).getCodeOffset();
        address=0;
        for(int i=0;i<instructions.size();i++) {
            if(address==destination)return i;
            address+=instructions.get(i).getCodeUnits();
        }
        throw new AssertionError("Branch target outside method");
    }
    public static void main(String[] args) throws Exception {
        Class<?> siteClass=Class.forName("app.hiro.newxui.patches.Secondary1248$Site");
        var typeField=siteClass.getDeclaredField("type"); typeField.setAccessible(true);
        var insertField=siteClass.getDeclaredField("insert"); insertField.setAccessible(true);
        var find=siteClass.getDeclaredMethod("find",ClassDef.class); find.setAccessible(true);
        var apply=siteClass.getDeclaredMethod("apply",MutableMethodImplementation.class); apply.setAccessible(true);
        Set<String> wanted=new HashSet<>(); wanted.add(FullCount1248.TYPE);
        for(Object site:siteClass.getEnumConstants())wanted.add((String)typeField.get(site));
        Map<String,ClassDef> classes=new HashMap<>();
        var dex=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(37));
        for(String name:dex.getDexEntryNames())for(ClassDef c:dex.getEntry(name).getDexFile().getClasses())
            if(wanted.contains(c.getType()))classes.put(c.getType(),c);
        check(wanted.equals(classes.keySet()),"All eight native count targets exist");
        MutableClass formatter=new MutableClass(classes.get(FullCount1248.TYPE));
        FullCount1248.verify(formatter);
        FullCount1248.apply(formatter);
        Method formatterMethod=null;
        for(Method m:formatter.getMethods())if(m.getName().equals("G"))formatterMethod=m;
        var body=ChatRecommendationsHook.code(formatterMethod);
        check(ChatRecommendationsHook.ref(body.get(2)).endsWith("->enabled()Z"),"Count option check");
        check(targetIndex(body,4)==61,"Enabled branch reaches the original raw integer path");
        check(ChatRecommendationsHook.ref(body.get(61)).endsWith("->f:Ljava/text/NumberFormat;"),"Native NumberFormat preserved");
        check(ChatRecommendationsHook.ref(body.get(67)).equals("Ljava/text/NumberFormat;->format(J)Ljava/lang/String;"),"Raw long formatting preserved");
        boolean rejected=false;
        try { FullCount1248.verify(formatter); } catch(IllegalStateException expected){rejected=true;}
        check(rejected,"Already changed shared formatter rejected");
        for(Object site:siteClass.getEnumConstants()) {
            String type=(String)typeField.get(site);
            MutableClass owner=new MutableClass(classes.get(type));
            MutableMethod method=(MutableMethod)find.invoke(site,owner);
            int at=insertField.getInt(site);
            int oldSize=ChatRecommendationsHook.code(method).size();
            apply.invoke(site,method.getImplementation());
            var instructions=ChatRecommendationsHook.code(method);
            boolean stock=site.toString().equals("STOCK_CARD");
            boolean resume=site.toString().equals("SPACE")||site.toString().equals("CAMERA");
            check(instructions.size()==oldSize+(stock?3:resume?5:4),"Expected change size "+site);
            check(ChatRecommendationsHook.ref(instructions.get(at)).contains(stock?"->enabled()Z":"->groupIfEnabled("),"Raw count hook "+site);
            if(stock)check(targetIndex(instructions,at+2)==33,"Unscaled stock price branch");
            else check(targetIndex(instructions,at+2)==at+(resume?5:4),"Disabled option resumes native code "+site);
            if(resume) {
                int oldResume=site.toString().equals("SPACE")?161:651;
                check(targetIndex(instructions,at+4)==oldResume+5,"Raw count resumes native rendering "+site);
            }
            boolean changedRejected=false;
            try {find.invoke(site,owner);}catch(InvocationTargetException expected){changedRejected=expected.getCause() instanceof IllegalStateException;}
            check(changedRejected,"Already changed secondary rejected "+site);
        }
        System.out.println("PASS: shared raw formatter and all seven independent native count sites, enabled/disabled branches and repeat guards");
    }
}
