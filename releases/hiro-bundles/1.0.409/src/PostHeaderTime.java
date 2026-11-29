package app.hiro.newx.patches;

import app.morphe.patcher.util.proxy.mutableTypes.MutableClass;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef;
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.rewriter.*;
import java.util.*;
import static app.hiro.newx.patches.NewXAbsoluteTimePatch.*;

final class PostHeaderTime {
    private static final String USER = "Lcom/x/ui/common/user/";
    private static final String INSTANT = "Lkotlin/time/Instant;";
    private static final String[] POST_METHODS = {
        "hiroPostAuthor", "hiroPostNameRow", "hiroPostTimestamp"
    };

    // The post header supplies the model's Instant. The previously patched alternate
    // author byline is also used with a null timestamp on both supported versions.
    static void apply(Editor editor, boolean current) {
        String header = current ? "Lorg/apache/thrift/scheme/b;" : "Lcom/x/sensitivemedia/api/c;";
        String entry = current ? "k" : "e";
        String user = current ? Time1246.BYLINE : BYLINE;
        String util = current ? Time1246.UTIL : UTIL;
        String[] path = current ? new String[]{"f", "e", "k"} : new String[]{"g", "f", "l"};
        String[] restarts = current
            ? new String[]{USER+"p0;", USER+"f0;", "Lcom/x/media/playback/m;"}
            : new String[]{USER+"l0;", USER+"c0;", "Lai/x/grok/bots/calls/impl/c1;"};

        MutableMethod post = (MutableMethod) find(editor.mutable(header), entry);
        require(INSTANT.equals(post.getParameterTypes().get(0)) && count(post,user,path[0]) == 1,
                "post header entry changed");
        MutableClass shared = editor.mutable(user);
        Map<String,String> names = new HashMap<>();
        Map<String,String> types = new HashMap<>();
        for (int i = 0; i < path.length; i++) {
            names.put(path[i], POST_METHODS[i]);
            String restart = restarts[i];
            String clone = restart.substring(0,restart.length()-1) + "HiroPostTime;";
            require(editor.get(clone) == null, "restart copy already exists");
            types.put(restart,clone);
            Method composable = find(shared,path[i]);
            String nextOwner = (i+1 == path.length) ? util : user;
            String nextMethod = (i+1 == path.length) ? "i" : path[i+1];
            require(count(composable,nextOwner,nextMethod) == 1, "post header chain changed");
            require(directTypes(composable,restart) == 1 && count(composable,restart,"<init>") == 1
                    && count(find(editor.get(restart),"invoke"),user,path[i]) == 1,
                    "post header restart changed");
        }
        for (Method m : shared.getMethods())
            require(!names.containsValue(m.getName()), "post header copy already exists");

        DexRewriter rewriter = new DexRewriter(new RewriterModule() {
            @Override public Rewriter<String> getTypeRewriter(Rewriters rewriters) {
                return type -> types.getOrDefault(type,type);
            }
            @Override public Rewriter<MethodReference> getMethodReferenceRewriter(Rewriters rewriters) {
                MethodReferenceRewriter standard = new MethodReferenceRewriter(rewriters);
                return method -> {
                    String owner = method.getDefiningClass(), name = method.getName();
                    if (user.equals(owner) && names.containsKey(name))
                        return new ImmutableMethodReference(owner,names.get(name),method.getParameterTypes(),method.getReturnType());
                    if (util.equals(owner) && "i".equals(name))
                        return new ImmutableMethodReference(RUNTIME,"post",method.getParameterTypes(),method.getReturnType());
                    return standard.rewrite(method);
                };
            }
        });
        for (int i = 0; i < path.length; i++) {
            Method source = find(shared,path[i]);
            Method copy = ImmutableMethod.of(rewriter.getMethodRewriter().rewrite(source));
            shared.getMethods().add(new MutableMethod(copy));
            ClassDef restart = editor.get(restarts[i]);
            editor.add(ImmutableClassDef.of(rewriter.getClassDefRewriter().rewrite(restart)));
        }
        require(renameCall(post,user,path[0],POST_METHODS[0]) == 1, "post header redirect failed");
    }
}
