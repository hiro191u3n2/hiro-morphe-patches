import com.android.apksig.ApkVerifier;
import java.io.File;
class VerifyApkSignature {
    public static void main(String[] args) throws Exception {
        var result = new ApkVerifier.Builder(new File(args[0])).setMinCheckedPlatformVersion(32).build().verify();
        if (!result.isVerified()) throw new IllegalStateException(result.getErrors().toString());
        System.out.println("signature verified; v2=" + result.isVerifiedUsingV2Scheme() + " v3=" + result.isVerifiedUsingV3Scheme());
    }
}
