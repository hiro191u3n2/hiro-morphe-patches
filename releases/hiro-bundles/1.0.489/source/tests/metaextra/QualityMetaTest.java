package app.hiro.mxplay;

import android.media.MediaFormat;
import android.net.Uri;
import java.nio.ByteBuffer;
import java.util.Random;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** SPS fixtures from synthetic libx264 video. Container fields use actual Android MediaFormat. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE, sdk={36,37})
public class QualityMetaTest {
    static final String HIGH="6764001facd9405005bb016a020202800001f480005dc0078c18cb";
    static final String FULL="67640028acd940780227e5c05b808080a000007d2000177001e30632c0";
    static final String SD="6742c01ed900b43db016a0c0c0c800001f480005dc0078b17240";
    static final String MAIN="674d401feca02802dd808800001f480005dc0078c18cb0";
    static final String HRD="6764001facd9405005bb011000003e90000bb80e240002dc6c0005b8de2c30078c18cb";
    static final String TEN="676e001fa6cd9405005bb01100000303e90000bb800f183196";
    static final String ANAMORPHIC="6764001facd9405005bb0e1000003e90000bb800f1831960";
    static final String INTERLACE="67640020acd940500bbf2e022000007d2000177003e2c5b2c0";
    static final String PQ="6764001facd9405005bb016a122012800001f480005dc0078c18cb";
    static final String HLG="6764001facd9405005bb016a122412800001f480005dc0078c18cb";
    static final String NO_SAR="6764001facd9405005ba1000003e90000bb800f1831960";

    static MediaFormat avc(int w,int h,String hex) {
        MediaFormat f=MediaFormat.createVideoFormat("video/avc",w,h);
        ByteBuffer csd=ByteBuffer.allocate(hex.length()/2+4);
        csd.putInt(1);
        for(int i=0;i<hex.length();i+=2) csd.put((byte)Integer.parseInt(hex.substring(i,i+2),16));
        csd.flip();
        f.setByteBuffer("csd-0",csd);
        return f;
    }
    static MediaFormat bt709(String hex) {
        MediaFormat f=avc(1280,720,hex);
        f.setInteger("color-standard",1);
        f.setInteger("color-transfer",3);
        f.setInteger("color-range",2);
        return f;
    }
    static QualityMeta inspect(MediaFormat f) { return QualityMeta.inspect(f,true); }
    static void reject(MediaFormat f) { QualityMeta q=inspect(f); assertTrue(q==null || !q.eligible()); }

    @Test public void normalVideo() {
        QualityMeta h=inspect(avc(1280,720,HIGH));
        assertTrue(h.summary(),h.eligible());
        assertTrue(h.summary().contains("BT.709 / SDR / リミテッド"));
        QualityMeta full=inspect(avc(1920,1080,FULL));
        assertTrue(full.summary(),full.eligible());
        assertEquals(1080,full.height);
        assertTrue(full.summary().contains("フル"));
        QualityMeta sd=inspect(avc(720,480,SD));
        assertFalse(sd.summary(),sd.eligible());
        assertTrue(sd.summary().contains("BT.601"));
        for(String s:new String[]{MAIN,HRD,HIGH}) assertTrue(inspect(bt709(s)).eligible());
    }
    @Test public void unsafeVideo() {
        for (String s:new String[]{TEN,ANAMORPHIC,INTERLACE,PQ,HLG,NO_SAR,HIGH+"00000001"+HIGH}) reject(bt709(s));
        reject(avc(1280,720,MAIN));
        reject(avc(1920,1080,HIGH));
        reject(avc(3840,2160,FULL));
        MediaFormat unknown=bt709(NO_SAR);
        unknown.setInteger("sar-width",1); unknown.setInteger("sar-height",1);
        assertTrue(inspect(unknown).eligible());
    }
    @Test public void conflictsAndProtectedMedia() {
        int[][] values={{6},{6,7,1},{1},{90,180,270},{3},{16,32,64,2},{10},{54},{1},{1},{3},{5},{1}};
        String[] keys={"color-standard","color-transfer","color-range","rotation-degrees","sar-height","profile",
                "bit-depth","color-format","interlaced","crop-left","crop-right","display-height","is-encrypted"};
        for (int i=0;i<keys.length;i++) for(int n:values[i]) {
            MediaFormat f=bt709(HIGH);
            f.setInteger(keys[i],n);
            reject(f);
        }
        for (String key:new String[]{"hdr-static-info","hdr10-plus-info","crypto-key","ca-session-id","pssh","dovi-config"}) {
            MediaFormat f=bt709(HIGH);
            f.setByteBuffer(key,ByteBuffer.allocate(1)); reject(f);
        }
        MediaFormat f=bt709(HIGH);
        assertFalse(QualityMeta.inspect(f,false).eligible());
        f.setFeatureEnabled("secure-playback",true); reject(f);
        f=bt709(HIGH); f.setString("mime","video/hevc"); reject(f);
        f=bt709(HIGH); f.setInteger("color-transfer",7);
        assertTrue(inspect(f).summary().contains("HLG"));
    }
    @Test public void codecTagAndSecondConfig() {
        MediaFormat f=bt709(HIGH);
        f.setString("codecs-string","avc1.64001F");
        f.setByteBuffer("csd-1",ByteBuffer.wrap(new byte[]{0,0,0,1,0x68,(byte)0xeb,(byte)0xec,(byte)0xb2,0x2c}));
        assertTrue(inspect(f).eligible());
        f.setString("codecs-string","avc1.6e001f"); reject(f);
        f.setString("codecs-string","avc3.64001f"); reject(f);
        f.setString("codecs-string","avc1.64001f");
        f.setByteBuffer("csd-1",ByteBuffer.wrap(new byte[]{0,0,0,1,0x68,0,0,1,0x67})); reject(f);
        f.setByteBuffer("csd-1",f.getByteBuffer("csd-0")); reject(f);
        assertTrue(inspect(avc(1280,720,PQ)).summary().contains("BT.2020 / PQ"));
    }
    @Test public void malformedAndUnknown() {
        for (int n=0;n<HIGH.length();n+=2) reject(bt709(HIGH.substring(0,n)));
        MediaFormat f=bt709(HIGH); f.setByteBuffer("csd-0",ByteBuffer.allocate(4097)); reject(f);
        f=bt709(HIGH); f.setString("profile","High"); reject(f);
        Random r=new Random(2026);
        for(int i=0;i<1000;i++) {
            byte[] b=new byte[5+r.nextInt(300)];
            r.nextBytes(b); b[0]=0x67; b[1]=100;
            f=bt709(HIGH); f.setByteBuffer("csd-0",ByteBuffer.wrap(b)); reject(f);
        }
    }
    @Test public void fileOnly() {
        for (String s:new String[]{"http://host/file.mp4","https://host/file.mkv","smb://host/share/file",
               "content://provider/video","file://server/share","file:relative","relative",
               "file:///movie%00.mp4","file:///movie?x","file:///movie#clip","//host/path","file:////host/path"}) {
            assertNull(s,QualityMeta.path(Uri.parse(s)));
            assertNull(QualityMeta.read(Uri.parse(s)));
        }
        assertEquals("/a b.mp4", QualityMeta.path(Uri.parse("file:///a%20b.mp4")));
        assertEquals("/movie", QualityMeta.path(Uri.parse("/movie")));
        assertNull(QualityMeta.read(null));
    }
    @org.junit.Test public void localMediaOnly() {
        for(String s:new String[]{"external","external_primary","internal","A84F-DC45"})
            org.junit.Assert.assertTrue(QualityMeta.media(android.net.Uri.parse("content://media/"+s+"/video/media/250")));
        for(String s:new String[]{"content://media/external/video/media/75?test=1","content://media/external/video/media/75#ref",
             "content://other/external/video/media/11","content://media/../video/media/2",
             "content://media/external/video/media/%2f1","content://media/external/audio/media/1",
             "content://media/external/video/media/1/../5","https://media/external/video/media/345"})
            org.junit.Assert.assertFalse(QualityMeta.media(android.net.Uri.parse(s)));
    }
}
