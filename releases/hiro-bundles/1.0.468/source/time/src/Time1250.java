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

/** In 12.50 the auxiliary byline and primary post header use different Compose owners. */
final class Time1250 {
    private static final String USER = "Lcom/x/ui/common/user/";
    static final String BYLINE = USER + "b1;";
    static final String AUTHOR = USER + "b0;";
    static final String HEADER = "Lcom/x/android/main/landing/f;";
    static final String POST = "Lcom/x/urt/items/post/r1;";
    static final String DETAIL = "Lcom/x/urt/items/post/c2;";
    static final String ACCESS = "Lcom/x/urt/items/post/accessibility/b;";
    static final String UTIL = "Lcom/x/android/utils/r2;";
    static final String INSTANT = "Lkotlin/time/Instant;";
    static final List<String> TARGETS = Arrays.asList(BYLINE, AUTHOR, HEADER, POST, DETAIL, ACCESS, UTIL,
        INSTANT, USER + "a1;", USER + "r0;", USER + "f0;", "Lcom/x/profile/header/l7;");

    static void apply(Editor editor) {
        Method byline = find(editor.get(BYLINE), "b");
        require(byline.getParameterTypes().size() == 18 && INSTANT.contentEquals(byline.getParameterTypes().get(4))
            && "V".equals(byline.getReturnType()), "12.50 byline signature changed");
        Method header = find(editor.get(HEADER), "k");
        require(header.getParameterTypes().size() == 10 && INSTANT.contentEquals(header.getParameterTypes().get(0)),
            "12.50 header signature changed");
        Method epoch = find(editor.get(INSTANT), "g");
        require(epoch.getParameterTypes().isEmpty() && "J".equals(epoch.getReturnType()), "12.50 epoch changed");
        verifyUtil(editor, "i", INSTANT, "Landroid/content/res/Resources;", "Lcom/x/clock/c;");
        verifyUtil(editor, "g", "Landroid/content/Context;", INSTANT, "Lkotlinx/datetime/g0;");
        verifyUtil(editor, "d", INSTANT, "Landroid/content/res/Resources;", "Lcom/x/clock/c;", "Z");
        require(count(find(editor.get(DETAIL), "b"), UTIL, "g") == 1
            && count(find(editor.get(DETAIL), "g"), UTIL, "g") == 1
            && count(find(editor.get(ACCESS), "c"), UTIL, "d") == 1, "12.50 detail/accessibility changed");

        copyPath(editor, POST, "invoke", BYLINE, new String[]{"b"}, new String[]{"hiroAbsolutePostByline1250"},
            new String[]{USER + "a1;"});
        copyPath(editor, HEADER, "k", AUTHOR, new String[]{"e", "d", "j"},
            new String[]{"hiroPostAuthor", "hiroPostNameRow", "hiroPostTimestamp"},
            new String[]{USER + "r0;", USER + "f0;", "Lcom/x/profile/header/l7;"});
        for (String name : new String[]{"b", "g"})
            require(redirectUtility((MutableMethod) find(editor.mutable(DETAIL), name), UTIL, "g", "detail") == 1,
                "12.50 detail redirect failed");
        require(redirectUtility((MutableMethod) find(editor.mutable(ACCESS), "c"), UTIL, "d", "accessible") == 1,
            "12.50 accessibility redirect failed");
    }

    private static void verifyUtil(Editor editor, String name, String... parameters) {
        Method method = find(editor.get(UTIL), name);
        require("Ljava/lang/String;".equals(method.getReturnType())
            && parameters.length == method.getParameterTypes().size() && (method.getAccessFlags() & 9) == 9,
            "12.50 utility signature changed " + name);
        for (int i = 0; i < parameters.length; i++)
            require(parameters[i].contentEquals(method.getParameterTypes().get(i)), "12.50 utility parameter changed " + name);
    }

    // Only redirect the post entry to copied methods. DM, Grok and user lists retain
    // their original formatting. Each copy also needs its own restart lambda.
    private static void copyPath(Editor editor, String header, String entry, String user,
                                 String[] path, String[] copies, String[] restarts) {
        MutableMethod post = (MutableMethod) find(editor.mutable(header), entry);
        require(count(post,user,path[0]) == 1, "12.50 post entry changed");
        MutableClass shared = editor.mutable(user);
        Map<String,String> names = new HashMap<>();
        Map<String,String> types = new HashMap<>();
        for (int i = 0; i < path.length; i++) {
            names.put(path[i], copies[i]);
            String restart = restarts[i];
            String clone = restart.substring(0, restart.length()-1) + "HiroPostTime1250;";
            require(editor.get(clone) == null, "restart copy already exists");
            types.put(restart,clone);
            Method composable = find(shared,path[i]);
            String nextOwner = (i+1 == path.length) ? UTIL : user;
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
                    if (UTIL.equals(owner) && "i".equals(name))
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
        require(renameCall(post,user,path[0],copies[0]) == 1, "post header redirect failed");
    }
}
