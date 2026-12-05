import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import java.io.File;
import java.util.*;
class CheckLaunchRouting {
    static List<String> dispatch(Method m) {
        var calls=new ArrayList<String>();
        for (var op:m.getImplementation().getInstructions()) {
            if (!(op instanceof ReferenceInstruction r)) continue;
            String ref=r.getReference().toString();
            if (ref.equals("Landroid/app/Activity;->getIntent()Landroid/content/Intent;")) calls.add("readLaunchIntent");
            else if (ref.equals("Landroid/app/Activity;->setIntent(Landroid/content/Intent;)V")) calls.add("writeLaunchIntent");
            else if (ref.equals("Lio/github/jd1378/otphelper/MainActivity;->t(Landroid/content/Intent;)V")) calls.add("dispatch");
        }
        return calls;
    }
    public static void main(String[] args) throws Exception {
        var dex=DexFileFactory.loadDexContainer(new File(args[0]),Opcodes.forApi(37));
        var routes=new HashMap<String,List<String>>();
        for(String name:dex.getDexEntryNames())for(var type:dex.getEntry(name).getDexFile().getClasses()) {
            if(!type.getType().equals("Lio/github/jd1378/otphelper/MainActivity;"))continue;
            for(var method:type.getMethods()) if(Set.of("onCreate","onStart","onNewIntent").contains(method.getName()))
                routes.put(method.getName(),dispatch(method));
        }
        if(!routes.equals(Map.of("onCreate",List.of(),"onStart",List.of("readLaunchIntent","dispatch","writeLaunchIntent"),"onNewIntent",List.of("dispatch"))))
            throw new AssertionError("Unexpected activity intent routing: "+routes);
        System.out.println("Cold starts consume the launch intent once, subsequent incoming intents dispatch once.");
    }
}
