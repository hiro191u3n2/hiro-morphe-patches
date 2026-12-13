package app.hiro.tiktok4813.patches;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Collections;
import java.util.zip.*;
public class PlaceholderProbe {
    public static void main(String[] args)throws Exception{
        File empty=File.createTempFile("test-blank", ".so");
        try (ZipFile z=new ZipFile(args[0])){
            int count=0, rejected=0;
            for(ZipEntry e:Collections.list(z.entries())){
                String path=e.getName();
                if(!path.startsWith("lib/")||!path.endsWith(".so"))continue;
                boolean allowed=path.matches("lib/(arm64-v8a|armeabi-v7a)/lib(EffectCreatorJni|artlog_monitor|avmdlp2pv2|base_live|effect_plugin|p2plivevdp|punch|speechengine|speechepg|speechsdk|speechspg|tt_c2pa_sdk|tt_c2pa_sdk_d|ttvesdk_plugin)\\.so");
                try {
                    if(!LegacyPrivacy.isReviewedEmptyNativeFile(path,empty) || !allowed || e.getSize()==0)throw new AssertionError(path);
                    count++;
                } catch(IllegalStateException failure) {
                    if(allowed||!failure.getMessage().contains("unreviewed"))throw failure;
                    rejected++;
                }
            }
            if(count!=28 || rejected!=560)throw new AssertionError("unexpected placeholder count");
            System.out.println("PASS Metra 0.11.0 exact empty placeholders="+count+", other blank libraries rejected="+rejected);
        } finally { Files.deleteIfExists(empty.toPath()); }
    }
}
