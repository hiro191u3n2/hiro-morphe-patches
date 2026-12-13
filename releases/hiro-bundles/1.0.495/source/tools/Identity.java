import com.reandroid.apk.ApkModule;
import java.io.File;
import com.android.apksig.ApkVerifier;
public class Identity {
 public static void main(String[] args)throws Exception{
   File f=new File(args[0]);
   var apk=ApkModule.loadApkFile(f);
   var m=apk.getAndroidManifest();
   System.out.printf("%s %s %d min=%d target=%d%n",m.getPackageName(),m.getVersionName(),m.getVersionCode(),m.getMinSdkVersion(),m.getTargetSdkVersion());
   apk.close();
   if(args.length>1){var v=new ApkVerifier.Builder(f).build().verify();System.out.println("verified="+v.isVerified()+" v2="+v.isVerifiedUsingV2Scheme()+" v3="+v.isVerifiedUsingV3Scheme()+" errors="+v.getErrors());}
 }
}
