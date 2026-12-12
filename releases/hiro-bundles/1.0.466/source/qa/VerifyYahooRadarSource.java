import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/** Verify production reflection targets, exact types and public access on the original or patched multidex APK. */
class VerifyYahooRadarSource {
    static final String MAP="com/mapbox/maps/", APP="jp/co/yahoo/android/weather/app/ReleaseApplication";
    static final String OBJECT="Ljava/lang/Object;", STRING="Ljava/lang/String;", CONTEXT="Landroid/content/Context;";
    final Map<String,ClassDef> types=new HashMap<>();
    int checks;

    VerifyYahooRadarSource(File apk) throws Exception {
        var files=DexFileFactory.loadDexContainer(apk,Opcodes.forApi(37));
        for(String entry:files.getDexEntryNames())
            for(var c:files.getEntry(entry).getDexFile().getClasses()) types.put(c.getType(),c);
    }
    ClassDef owner(String name) {
        ClassDef c=types.get("L"+name+";");
        if(c==null || !AccessFlags.PUBLIC.isSet(c.getAccessFlags())) throw new AssertionError(name);
        return c;
    }
    void field(String name,String key,String type) {
        for(var f:owner(name).getFields())
            if(f.getName().equals(key) && f.getType().equals(type) && AccessFlags.PUBLIC.isSet(f.getAccessFlags())) {checks++;return;}
        throw new AssertionError(name+"."+key+":"+type);
    }
    void method(String name,String key,String signature) {
        for(var m:owner(name).getMethods())
            if(m.getName().equals(key) && ("("+String.join("",m.getParameterTypes())+")"+m.getReturnType()).equals(signature)
               && AccessFlags.PUBLIC.isSet(m.getAccessFlags())) {checks++;return;}
        throw new AssertionError(name+"."+key+signature);
    }
    void verify() {
        method("at0","k","("+CONTEXT+")"+OBJECT);
        method("u32","k","()Lse9;"); field("se9","d","Lzp3;"); field("se9","e","Lr99;");
        method("id5","a","()Lx4b;"); method("ed5","a","(Ljava/util/concurrent/CancellationException;)V");
        method("e85","<init>","(Lau1;Lsv1;)V"); method("au1","getContext","()Lsv1;"); method("au1","resumeWith","("+OBJECT+")V");
        owner("cu1"); field("cw1","a","Lcw1;"); field("ey9","a",OBJECT); field("yx9","a","Ljava/lang/Throwable;");
        method("zp3","b0","(Lcu1;)"+OBJECT); method("yg9","c","(I)Ldjb;"); field("yg9","a","Li86;");
        field("xg9","b","Li86;"); field("i86","a","Ljava/time/LocalDateTime;");
        method("r99","m","(Lcu1;)"+OBJECT);
        field("r99","c",OBJECT);
        field("kv9","a","Lf54;"); field("f54","b","Ly44;"); method("y44","c","(Lcu1;)"+OBJECT);
        field("bb6","a","Lm44;"); field("bb6","c","J"); field("m44","a","D"); field("m44","b","D");
        method("kv9","a","(Lcu1;)"+OBJECT);for(String key:new String[]{"a","b","d"}) field("x44",key,STRING); for(String key:new String[]{"c","d","e","f"}) field("b10",key,STRING);
        field(APP,"w","Lpt2;"); method("pt2","get","()"+OBJECT); method("un2","b","(Lau1;)"+OBJECT); field("in2","a",STRING);
        method("lc9","<init>","("+CONTEXT+"Lxg9;F)V"); method("kc9","<init>","(Llc9;)V");
        method(MAP+"Size","<init>","(FF)V"); String options="L"+MAP+"MapSnapshotOptions;";
        String builder=MAP+"MapSnapshotOptions$Builder", cb=MAP+"CameraOptions$Builder";
        method(builder,"<init>","()V");method(builder,"size","(L"+MAP+"Size;)L"+builder+";");
        method(builder,"pixelRatio","(F)L"+builder+";");method(builder,"build","()"+options);
        String snap=MAP+"Snapshotter", style=MAP+"SnapshotStyleListener", result=MAP+"SnapshotResultCallback";
        String overlay = MAP+"SnapshotOverlayOptions";
        method(overlay,"<init>","(ZZ)V");
        method(snap,"<init>","("+CONTEXT+options+"L"+overlay+";)V");
        method(snap,"setStyleListener","(L"+style+";)V");
        method(MAP+"Style","styleSourceExists","("+STRING+")Z");method(MAP+"Style","styleLayerExists","("+STRING+")Z");
        method(style,"onDidFinishLoadingStyle","(L"+MAP+"Style;)V");method(style,"onDidFailLoadingStyle","("+STRING+")V");
        String point="Lcom/mapbox/geojson/Point;", camera="L"+MAP+"CameraOptions;";
        method("com/mapbox/geojson/Point","fromLngLat","(DD)"+point);method(cb,"<init>","()V");
        method(cb,"center","("+point+")L"+cb+";");method(cb,"zoom","(Ljava/lang/Double;)L"+cb+";");
        method(cb,"build","()"+camera);method(snap,"setCamera","("+camera+")V");
        method(snap,"setStyleUri","("+STRING+")V");method(snap,"start","(L"+MAP+"SnapshotOverlayCallback;L"+result+";)V");
        method(result,"onSnapshotResult","(Landroid/graphics/Bitmap;"+STRING+")V");method(snap,"cancel","()V");method(snap,"destroy","()V");
    }
    public static void main(String[] args) throws Exception {
        for(String path:args){
            var verifier=new VerifyYahooRadarSource(new File(path));
            verifier.verify();System.out.println(path+": "+verifier.checks+" public native reflection contracts verified");
        }
    }
}
