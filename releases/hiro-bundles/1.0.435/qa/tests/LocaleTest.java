package app.zipper.knot;
import static org.junit.Assert.*;
import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import app.zipper.knot.utils.ModuleResources;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=35)
public class LocaleTest {
    @SuppressWarnings("deprecation")
    static Resources build(Activity a,String lang) {
        return build(a,lang,System.getProperty("knot.original"));
    }
    static Resources build(Activity a,String lang,String path) {
        try {
            AssetManager manager=AssetManager.class.getConstructor().newInstance();
            assertTrue((Integer)AssetManager.class.getMethod("addAssetPath",String.class).invoke(manager,path)!=0);
            Configuration c=new Configuration(a.getResources().getConfiguration());
            c.setLocale(lang.isEmpty()?Locale.getDefault():Locale.forLanguageTag(lang));
            return new Resources(manager,a.getResources().getDisplayMetrics(),c);
        } catch(ReflectiveOperationException error){throw new AssertionError(error);}
    }
    static void reset() throws Exception {
        for(String k:new String[]{"cached","cachedKey","hostContext","language"}){
            Field f=ModuleResources.class.getDeclaredField(k);f.setAccessible(true);f.set(null,null);
        }
        Field map=ModuleResources.class.getDeclaredField("cachedByKey");map.setAccessible(true);((Map<?,?>)map.get(null)).clear();
        for(String k:new String[]{"original","file"}){
            Field f=LocaleSource.class.getDeclaredField(k);f.setAccessible(true);
            if(k.equals("file")&&f.get(null)!=null)((android.os.ParcelFileDescriptor)f.get(null)).close();
            f.set(null,null);
        }
    }
    @Test public void activeOnlyThenPickerAndSystemChange() throws Exception {
        Activity a=Robolectric.buildActivity(Activity.class).setup().get(); Locale old=Locale.getDefault();
        Locale.setDefault(Locale.JAPANESE);
        try {
          for(String tag:new String[]{"ja","en","zh-Hant",""}) {
            reset();SettingsStore.stored=tag;
            Path copy=Files.createTempFile("knot-locales",".apk");Files.copy(Paths.get(System.getProperty("knot.original")),copy,StandardCopyOption.REPLACE_EXISTING);
            ApplicationInfo info=new ApplicationInfo();info.sourceDir=info.publicSourceDir=copy.toString();
            PackageManager pm=a.getPackageManager();
            PackageInfo pkg=new PackageInfo();pkg.packageName=info.packageName="app.zipper.knot";pkg.applicationInfo=info;
            org.robolectric.Shadows.shadowOf(pm).installPackage(pkg);
            Map<String,Integer> counts=new HashMap<>();
            Context host=new ContextWrapper(a){
                public Context getApplicationContext(){return this;}
                public String getPackageName(){return "app.zipper.knot";}
                public PackageManager getPackageManager(){return pm;}
                public Resources getResources(){return build(a,"");}
                public Context createConfigurationContext(Configuration c){
                    String lang=c.getLocales().get(0).toLanguageTag();counts.merge(lang,1,Integer::sum);
                    return new ContextWrapper(a){public Resources getResources(){return build(a,lang);}};
                }
            };
            ModuleResources.attach(host); assertTrue(counts.isEmpty());
            ModuleResources.invalidate();
            String expected=tag.equals("en")?"Close":tag.equals("zh-Hant")?"關閉":"閉じる";
            assertEquals(expected,ModuleResources.get(R.string.common_close));
            assertEquals(tag.isEmpty()?0:1,counts.size());
            assertEquals("日本語", ModuleResources.displayName("ja"));
            assertEquals("繁體中文", ModuleResources.displayName("zh-Hant"));
            assertEquals("English", ModuleResources.displayName("en"));
            ModuleResources.setLanguage("en"); assertEquals("Close",ModuleResources.get(R.string.common_close));
            ModuleResources.setLanguage(""); Locale.setDefault(Locale.ENGLISH);assertEquals("Close",ModuleResources.get(R.string.common_close));
            Locale.setDefault(Locale.JAPANESE);assertEquals("閉じる",ModuleResources.get(R.string.common_close));
            Files.delete(copy);
            String retained=LocaleSource.info(host).sourceDir;assertTrue(retained.startsWith("/proc/self/fd/"));
            assertEquals("關閉",build(a,"zh-Hant",retained).getString(R.string.common_close));
          }
        } finally {reset();Locale.setDefault(old);}
    }
}
