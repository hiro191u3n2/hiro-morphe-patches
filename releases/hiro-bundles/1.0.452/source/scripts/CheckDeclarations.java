import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.formatter.DexFormatter;
import com.android.tools.smali.dexlib2.iface.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Read declaring types, fields, annotations, parameters, and exception tables from a signed APK. */
final class CheckDeclarations {
    private static final DexFormatter FORMAT = DexFormatter.INSTANCE;
    private static List<String> annotations(Set<? extends Annotation> annotations) {
        ArrayList<String> rows = new ArrayList<>();
        for (var annotation : annotations) {
            var elements = new TreeMap<String,String>();
            for (var element : annotation.getElements())
                elements.put(element.getName(), FORMAT.getEncodedValue(element.getValue()));
            rows.add(annotation.getVisibility() + "/" + annotation.getType() + "/" + elements);
        }
        Collections.sort(rows);
        return rows;
    }
    private static String digest(String declaration) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(declaration.getBytes(StandardCharsets.UTF_8)));
    }
    public static void main(String[] args) throws Exception {
        var values = new TreeMap<String,String>();
        var apk = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.forApi(37));
        for (var name : apk.getDexEntryNames()) {
            for (var type : apk.getEntry(name).getDexFile().getClasses()) {
                values.put(type.getType(),digest(Arrays.asList(type.getAccessFlags(),type.getSuperclass(),
                        type.getInterfaces(),annotations(type.getAnnotations())).toString()));
                for(var field : type.getFields()) {
                    var initial = field.getInitialValue();
                    values.put(field.toString(), digest(Arrays.asList(field.getAccessFlags(),
                            initial == null ? null : FORMAT.getEncodedValue(initial),
                            annotations(field.getAnnotations()), new TreeSet<>(field.getHiddenApiRestrictions())).toString()));
                }
                for(var method : type.getMethods()) {
                    var detail = new StringBuilder();
                    detail.append(method.getAccessFlags()).append(annotations(method.getAnnotations())).append(new TreeSet<>(method.getHiddenApiRestrictions()));
                    for(var parameter : method.getParameters()) {
                        detail.append(Arrays.asList(parameter.getType(), annotations(parameter.getAnnotations())));
                    }
                    var impl = method.getImplementation();
                    if (impl != null) for(var block : impl.getTryBlocks()) {
                        detail.append('[').append(block.getStartCodeAddress()).append('+').append(block.getCodeUnitCount()).append(']');
                        for(var handler : block.getExceptionHandlers()) {
                            detail.append(handler.getExceptionType()).append('@').append(handler.getHandlerCodeAddress()).append(',');
                        }
                    }
                    values.put(method.toString(), digest(detail.toString()));
                }
            }
        }
        for(var entry : values.entrySet()) System.out.println(entry.getKey()+"\t"+entry.getValue());
    }
}
