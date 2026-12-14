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

    @Test public void lowResolutionAutoLevel() {
        MediaFormat f=avc(1280,720,NO_SAR);
        assertEquals(.66f,inspect(f).restoration,.001f);
        f.setInteger("bitrate",600000);
        f.setFloat("frame-rate",29.97f);
        float low=inspect(f).restoration;
        assertTrue(low>.84f && low<=1f);
        f.setInteger("bitrate",9000000);
        float light=inspect(f).restoration;
        assertTrue(light<.55f && light>0f);
        f.setInteger("rotation-degrees",90);
        assertEquals(light,inspect(f).restoration,.0001f);
        f.setInteger("bitrate",2_200_000);f.setInteger("frame-rate",30);
        assertTrue(QualityMeta.restoration(f,720,1280,"h264")>QualityMeta.restoration(f,720,1280,"hevc"));
        f.setFloat("frame-rate",Float.NaN);
        assertEquals(.66f,inspect(f).restoration,.001f);
        f.setString("bitrate","invalid");
        assertEquals(.66f,inspect(f).restoration,.001f);
        assertEquals(1f,QualityMeta.restoration(f,640,360,"h264"),0f);
        assertEquals(.88f,QualityMeta.restoration(f,480,854,"h264"),0f);
        assertEquals(.78f,QualityMeta.restoration(f,1024,576,"h264"),0f);
        assertEquals(0f,QualityMeta.restoration(f,2048,640,"h264"),0f);
        assertEquals(0f,inspect(avc(1920,1080,FULL)).restoration,0f);
        assertEquals(0f,inspect(main10(HLG_UHD)).restoration,0f);
        assertEquals(0f,QualityMeta.inspect(f,false).restoration,0f);
        assertEquals(0f,inspect(avc(1280,720,PQ)).restoration,0f);
    }

    @Test public void normalVideo() {
        QualityMeta h=inspect(avc(1280,720,HIGH));
        assertTrue(h.summary(),h.eligible());
        assertTrue(h.summary().contains("BT.709 / SDR / リミテッド"));
        QualityMeta full=inspect(avc(1920,1080,FULL));
        assertTrue(full.summary(),full.eligible());
        assertEquals(1080,full.height);
        assertTrue(full.summary().contains("フル"));
        QualityMeta sd=inspect(avc(720,480,SD));
        assertTrue(sd.summary(),sd.eligible());
        assertTrue(sd.summary().contains("BT.601"));
        for(String s:new String[]{MAIN,HRD,HIGH}) assertTrue(inspect(bt709(s)).eligible());
    }
    @Test public void unsafeVideo() {
        for (String s:new String[]{TEN,ANAMORPHIC,INTERLACE,PQ,HLG,HIGH+"00000001"+MAIN}) reject(bt709(s));
        assertTrue(inspect(avc(1280,720,MAIN)).eligible());
        reject(avc(1920,1080,HIGH));
        reject(avc(3840,2160,FULL));
        MediaFormat unknown=bt709(NO_SAR);
        unknown.setInteger("sar-width",1); unknown.setInteger("sar-height",1);
        assertTrue(inspect(unknown).eligible());
    }
    @Test public void conflictsAndProtectedMedia() {
        int[][] values={{6},{6,7,1},{1},{45,89,181,271},{3},{16,32,64,2},{10},{54},{1},{1},{3},{5},{1}};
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

    // Android HEVC csd-0 uses VPS + SPS + PPS with four-byte Annex B start codes.
    // These parameter sets came from synthetic black frames encoded by libx265.
    static final String VPS="40010c01ffff01600000030090000003000003005d959809";
    static final String SPS="42010101600000030090000003000003005da00280802d165959a4932bc05a808080820000030002000003003c10";
    static final String PPS="4401c172b42240";
    static final String PREFIX="00000001";
    static final String HD=VPS+PREFIX+SPS+PREFIX+PPS;

    // 1280x720, 30000/1001, no color tags. Complete parameter sets and
    // first IDR NALs from synthetic libx264 MP4s, with no external files.
    private static final String U_SPS="6764001facd9405005bb011000003e90000ea600f1831960";
    private static final String U_PPS="68ebe3cb22c0";
    private static final String U_IDR=
            "658884002ffffedb5bf32c960a2ab0c9b1c2e6aebf5c3ab2f770a940d19433b4f25ea660000003000003000003000003"+
            "00c0a3e483a35fa6495d4000000300001f00001d4000374000998001ec000648001c40007f0002640010d0007d800314"+
            "001d60000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003"+
            "000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003"+
            "000003000003000003000003000003000003000003006cc1";
    // fake-interlaced=1 marks the sequence field-capable, but the frame
    // carries no field. 23 map rows * 32 - 4 crop units * 4 = 720.
    private static final String F_SPS="67640020acd940500b9f2e022000007d20001d4c01e30632c0";
    private static final String F_IDR=
            "6588820017fffedb5bf32c960a2ab0c9b1c2e6aebf5c3ab2f770a940d19433b4f25ea660000003000003000003000003"+
            "00c0a3e483a35fa6495d4000000300001f00001d4000374000998001ec000648001c40007f0002640010d0007d800314"+
            "001d60000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003"+
            "000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003"+
            "0000030000030000030000030000030000030000030000030006cd";
    // Real MBAFF also has field_pic_flag=0 in the first IDR.
    private static final String I_SPS="67640020acd940500bbf2e022000007d20001d4c03e2c5b2c0";
    private static final String I_PPS="68fba3cb22c0";
    private static final String I_IDR=
            "6588820b02fff6db5bf32c960a2ab0c9b1c2e6afae1ad940b3c5a1bf0edded57432ef1c05009d6afcff0a7af23de2fc7"+
            "69199f85c797fbb394086da46676d8c54cf5b5ee181aab4aee78000003000003006da8000003000160800000030008bc"+
            "000003000052200000030005c40000030000560000030000030000030000030000030000030000030000030000030000"+
            "030000030000030000030000030000030000030000030000030000030000030000030000030000030000030000030000"+
            "030000030000030000030000030000030000030000030000030000030000030000030000030000030000030000030056"+
            "c1";
    private static final String U_AVCC="0164001fffe10018"+U_SPS+"010006"+U_PPS;
    private static final String U_INBAND=PREFIX+U_SPS+PREFIX+U_PPS+PREFIX+U_IDR;
    private static MediaFormat h264(String zero,String one) {
        MediaFormat f=MediaFormat.createVideoFormat("video/avc",1280,720);
        if (zero!=null) f.setByteBuffer("csd-0",bytes(zero));
        if (one!=null) f.setByteBuffer("csd-1",bytes(one));
        return f;
    }
    private static QualityMeta acceptedAvc(MediaFormat f,String key) {
        ByteBuffer sample=key==null ? null : bytes(key).asReadOnlyBuffer();
        QualityMeta q=QualityMeta.inspect(f,true,sample);
        assertNotNull(q);
        assertTrue(q.summary(),q.eligible());
        assertEquals("h264",q.codec());
        assertFalse(q.hlg());
        assertEquals(1280,q.width);
        assertEquals(720,q.height);
        if (sample!=null) assertEquals(0,sample.position());
        return q;
    }
    @Test public void avcUntypedColorAndConfigLayouts() {
        String shortStart="000001";
        for (String[] pair:new String[][]{
                {U_SPS,U_PPS},{PREFIX+U_SPS,shortStart+U_PPS},
                {PREFIX+U_SPS+shortStart+U_PPS,null},
                {"0000"+PREFIX+U_SPS+"0000",PREFIX+U_PPS+"00"},
                {PREFIX+U_SPS+PREFIX+U_SPS,PREFIX+U_PPS},
                {U_AVCC,null},{U_AVCC+"fdf8f800",null},
                {"014d401fffe10017674d401feca02802dd808800001f480007530078c18cb001000568ebe3cb20",null},
                {"18"+U_SPS+"06"+U_PPS,null},{"0018"+U_SPS+"0006"+U_PPS,null},
                {"00000018"+U_SPS+"00000006"+U_PPS,null}}) {
            MediaFormat f=h264(pair[0],pair[1]);
            QualityMeta q=acceptedAvc(f,null);
            assertTrue(q.summary(),q.summary().contains("色規格未指定 / 伝達特性未指定 / レンジ不明"));
            assertFalse(QualityMeta.inspect(f,false).eligible());
        }
        ByteBuffer shifted=ByteBuffer.allocateDirect(300);
        shifted.position(11);shifted.put(bytes(U_AVCC+"fdf8f800"));shifted.flip();shifted.position(11);
        MediaFormat f=h264(null,null);
        f.setByteBuffer("csd-0",shifted.asReadOnlyBuffer());
        acceptedAvc(f,null);
        assertEquals(11,f.getByteBuffer("csd-0").position());
    }
    @Test public void avcConflictingParameterSetsAndLengths() {
        for (String bad:new String[]{
                PREFIX+U_SPS+PREFIX+MAIN,PREFIX+U_SPS+PREFIX+TEN,
                PREFIX+U_SPS+PREFIX+INTERLACE,PREFIX+U_SPS+PREFIX+HLG,
                U_AVCC+"fdf8",U_AVCC+"fdfaf800",U_AVCC+"fef8f800",U_AVCC+"fdf8f801",
                U_AVCC.replace("0164001f","01640020"),U_AVCC.replace("ffe1","fee1"),
                U_AVCC.replace("0018","0019"),U_AVCC.substring(0,U_AVCC.length()-2),
                "19"+U_SPS,"0017"+U_SPS,"00000019"+U_SPS,
                "00000000"+U_SPS,"ffffffff"+U_SPS,"00000001"+U_SPS+"00000001ff"}) {
            reject(h264(bad,null));
        }
    }
    @Test public void avcExplicitSdrCannotOverrideUnsafeStream() {
        MediaFormat f=h264(PREFIX+U_SPS,PREFIX+U_PPS);
        f.setInteger("android._is-hdr",0);acceptedAvc(f,null);
        for (int flag:new int[]{1,-1,2}) {f.setInteger("android._is-hdr",flag);reject(f);}
        f.setString("android._is-hdr","0");reject(f);
        for (String sps:new String[]{TEN,PQ,HLG,ANAMORPHIC,INTERLACE}) {
            f=h264(PREFIX+sps,PREFIX+U_PPS);f.setInteger("android._is-hdr",0);reject(f);
        }
        for (String key:new String[]{"vendor.is-hdr","hdr-static-info","hdr10-plus-info","crypto-key","pssh","ca-session-id"}) {
            f=h264(PREFIX+U_SPS,PREFIX+U_PPS);f.setInteger("android._is-hdr",0);f.setInteger(key,0);reject(f);
        }
    }
    @Test public void avcInBandNeedsACompleteMatchingSyncFrame() {
        MediaFormat f=h264(null,null);
        reject(f);
        acceptedAvc(f,U_INBAND);
        for(String key:new String[]{PREFIX+U_SPS+PREFIX+U_PPS, PREFIX+U_IDR,
                PREFIX+U_SPS+PREFIX+U_IDR, PREFIX+U_PPS+PREFIX+U_IDR,
                U_INBAND.replace(PREFIX+U_IDR,PREFIX+"41"+U_IDR.substring(2)),
                U_INBAND.replace(U_SPS,TEN),U_INBAND.replace(U_SPS,HLG),
                U_INBAND.replace(U_SPS,ANAMORPHIC),U_INBAND.replace(U_SPS,INTERLACE)})
            reject(f,key);
        reject(h264("000000016764",null),U_INBAND);
        assertFalse(QualityMeta.inspect(f,false,bytes(U_INBAND)).eligible());
        f.setFeatureEnabled("secure-playback",true);reject(f,U_INBAND);
        f=h264(PREFIX+U_SPS,PREFIX+U_PPS);
        f.setString("codecs-string","avc1.64001F");acceptedAvc(f,null);
        f.setString("codecs-string","avc3.64001f");
        reject(f);reject(f,PREFIX+U_IDR);
        acceptedAvc(f,U_INBAND);
        reject(f,U_INBAND.replace(U_SPS,HIGH));
        f.setString("codecs-string","avc3.640020");reject(f,U_INBAND);
    }
    @Test public void avcLengthCanStartWithAnnexBPrefix() {
        // This 318-byte slice came from a red frame with a small white square.
        // Its four-byte MP4 length starts with the same three bytes as Annex B.
        String idr=
                "6588820017fffedb5bf32c960a2ab0c9b1c2e6aebf5c3ab2f770a940d19433b4f25ea660000003000003000003000003"+
                "00c0a3e483a35fa6495d4000000300001f00001d4000374000998001ec000648001c40007f0002640010d0007d800314"+
                "001d6000000300000300000300000300000300000300007415f039e2000e764cf11b5725614ec4d702d30b34e1af5d1c"+
                "2dba6eb8b245c823a471989bfff5d67c70d16fbb5a6ad47da80001ef365a1c6a8727fd290700f371818b5b403c25fe15"+
                "f9406fe53fa7ca22751242ca683ba7f8a32c6758f0833ae6d33b3d945aa5af60000a65e540002a000003000003000003"+
                "000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003000003"+
                "0000030000030000030000030000030000030000030000030000030002df";
        assertEquals(318,idr.length()/2);
        MediaFormat f=h264(PREFIX+F_SPS,PREFIX+U_PPS);
        acceptedAvc(f,"0000013e"+idr);
        acceptedAvc(f,"000001"+idr);
        reject(f,"0000013e"+"41"+idr.substring(2));
    }
    @Test public void avcHeaderProbeDoesNotSplitEscapedData() {
        // CRF 15 produces an emulation prevention byte exactly 64 bytes after
        // the header. The following byte belongs to the coded image.
        String idr=
                "6588820017fffeeae3fccb2ba55cd7f925996a49336e57534f484c44bdc65b6a7db8571ebb3d60000003000003000003"+
                "00000300d826b563790635b34f0900000300000301f200018c00022a00042c000d4000324000e20003f8001320008680"+
                "03ec0018a000eb0000030000030000030000030000030000030000030000030000030000030000030000030000030000"+
                "030000030000030000030000030000030000030000030000030000030000030000030000030000030000030000030000"+
                "0300000300000300000300000300000300000300000300000300000300003661";
        assertEquals("000003",idr.substring(124,130));
        MediaFormat f=h264(PREFIX+F_SPS,PREFIX+"68ebe0bcb22c");
        acceptedAvc(f,PREFIX+idr);
    }
    @Test public void avcMissingSpsRequiresInlinePps() {
        MediaFormat f=h264(null,PREFIX+U_PPS);
        reject(f,PREFIX+U_SPS+PREFIX+U_IDR);
        acceptedAvc(f,U_INBAND);
    }
    @Test public void avcFrameCodedProgressiveInFieldCapableSequence() {
        MediaFormat f=h264(PREFIX+F_SPS,PREFIX+U_PPS);
        reject(f);
        acceptedAvc(f,PREFIX+F_IDR);
        acceptedAvc(f,PREFIX+F_SPS+PREFIX+U_PPS+PREFIX+F_IDR);
        // Both fields set field_pic_flag (bit 21 from NAL header), then
        // specify top or bottom. A slice declaring another PPS is unsafe too.
        for(String bad:new String[]{"65888500","65888700","65882000","6588","6588c200","41888200"}) {
            reject(f,PREFIX+bad+F_IDR.substring(8));
        }
        reject(f,PREFIX+"6588");
        reject(h264(PREFIX+F_SPS,null),PREFIX+F_IDR);
        reject(h264(PREFIX+F_SPS,PREFIX+"685b"+U_PPS.substring(4)),PREFIX+F_IDR);
        f.setInteger("interlaced",1);reject(f,PREFIX+F_IDR);
        MediaFormat mbaff=h264(PREFIX+I_SPS,PREFIX+I_PPS);
        reject(mbaff,PREFIX+I_IDR);
        reject(mbaff,PREFIX+I_SPS+PREFIX+I_PPS+PREFIX+I_IDR);
    }

    static MediaFormat hevc(int w,int h,String hex) {
        MediaFormat f=avc(w,h,hex);
        f.setString("mime","video/hevc");
        return f;
    }
    static MediaFormat hevc(String hex) { return hevc(1280,720,hex); }

    // VPS/SPS/PPS from libx265 4K Main10 clips. ffprobe reports yuv420p10le,
    // progressive, tv, bt2020nc, arib-std-b67 and bt2020 respectively.
    static final String HLG_VPS="40010c01ffff022000000300900000030000030096959809";
    static final String HLG_SPS="420101022000000300900000030000030096a0010e2003c04d96566924caf016a122412080000003008000000f04";
    static final String HLG_UHD=HLG_VPS+PREFIX+HLG_SPS+PREFIX+PPS;
    static MediaFormat main10(String csd) {
        MediaFormat f=hevc(2160,3840,csd);
        f.setInteger("profile",2);
        f.setInteger("color-standard",6);
        f.setInteger("color-transfer",7);
        f.setInteger("color-range",2);
        f.setInteger("android._is-hdr",1);
        return f;
    }
    static void rejectHlg(MediaFormat f) {
        QualityMeta q=inspect(f);
        if (q==null) return;
        assertFalse(q.summary(),q.eligible());
        assertFalse(q.hlg());
        assertNotNull(q.exclusion());
    }

    @Test public void portraitHlgMain10() {
        MediaFormat f=main10(HLG_UHD);
        QualityMeta q=inspect(f);
        assertTrue(q.summary(),q.eligible() && q.hlg() && q.hevc());
        assertNull(q.exclusion());
        assertTrue(q.summary().contains("BT.2020 / HLG / リミテッド"));
        assertTrue(q.summary().contains("HEVC Main10 10bit HLG"));
        assertFalse(q.summary().contains("8bit"));
        assertTrue(inspect(hevc(2160,3840,HLG_UHD)).hlg());
        assertFalse(inspect(hevc(HD)).hlg());
        f.setInteger("bit-depth",10);
        for(int format:new int[]{54,0x7f000789}) {
            f.setInteger("color-format",format);
            for(String tag:new String[]{"hvc1.2.4.L150.90","hev1.2.4.L150.90.00"}) {
                f.setString("codecs-string",tag);
                assertTrue(inspect(f).hlg());
            }
        }
        turns(f,null);
        String horizontal=HLG_UHD.replace("a0010e2003c0","a001e020021c");
        MediaFormat landscape=hevc(3840,2160,horizontal);
        landscape.setInteger("rotation-degrees",270);
        q=inspect(landscape);
        assertTrue(q.hlg());
        assertEquals(2160,q.displayWidth()); assertEquals(3840,q.displayHeight());
        turns(landscape,null);
        String full=HLG_VPS.replace("009695","007895")+PREFIX+
                "420101022000000300900000030000030078a0021c801e04d96566924caf016a12241208000003000800000300f040"+PREFIX+PPS;
        assertTrue(inspect(hevc(1080,1920,full)).hlg());
        // A readable x265 encoder description is still inert on an HLG track.
        assertTrue(inspect(main10(HLG_UHD+PREFIX+"4e0105202ca2de09b51747dbbb55a4fe7fc2fc4e7832363520286275696c64203231352980")).hlg());
    }

    @Test public void hlgRequiresIndependentMain10Evidence() {
        for(String csd:new String[]{
                HLG_UHD.replace("a1224120","a1220120"), // PQ
                HLG_UHD.replace("a1224120","a1204120"), // unspecified transfer
                HLG_UHD.replace("a1224120","a1224140"), // BT.2020 constant luminance
                HLG_UHD.replace("a1224120","e1224120"), // full range
                HLG_UHD.replace("a1224120","a0404120"), // unspecified primaries and transfer
                HLG_UHD.replace("a1224120","a0224020"), // BT.709 primaries
                HLG_UHD.replace("0220000003","0160000003"), // Main with 10-bit SPS
                HLG_UHD.replace("0220000003","0260000003"), // claims compatibility with 8-bit Main
                HLG_UHD.replace("030090","030040"), // interlaced
                HLG_UHD.replace("4d965669","59656692"), // wrong bit depths
                HLG_UHD.replace("42010102","42010101"), // SPS differs from VPS
                HLG_UHD+PREFIX+PPS,HLG_UHD+PREFIX+"4e0189010080",
                HLG_UHD+PREFIX+"4e010401b580",HLG_UHD+PREFIX+"7c010180"
        }) {
            rejectHlg(main10(csd));
            rejectHlg(hevc(2160,3840,csd));
        }
        for(int n=0;n<HLG_UHD.length();n+=2) rejectHlg(main10(HLG_UHD.substring(0,n)));
        MediaFormat f=hevc(HD.replace("05a808080","05a848904"));
        f.setInteger("android._is-hdr",1);
        rejectHlg(f);
        assertTrue(inspect(f).exclusion().contains("Main10"));
        f=main10(HLG_UHD); f.setString("mime","video/avc"); rejectHlg(f);
        f=main10(HLG_UHD); f.setString("mime","video/dolby-vision"); rejectHlg(f);
    }

    @Test public void hlgRejectsConflictsAndProtectedMetadata() {
        MediaFormat f=main10(HLG_UHD);
        QualityMeta q=QualityMeta.inspect(f,false);
        assertFalse(q.eligible()); assertFalse(q.hlg());
        f.setFeatureEnabled("secure-playback",true); rejectHlg(f);
        String[] keys={"color-standard","color-transfer","color-range","profile","bit-depth",
                "color-format","android._is-hdr","sar-width","interlaced","rotation-degrees","height"};
        int[][] values={{1,2},{1,3,6},{1},{1,4,4096,8192},{8,12},{19,21,60,0x7f420888},{0,-1,2},{2},{1},{45},{3838}};
        for(int i=0;i<keys.length;i++) for(int value:values[i]) {
            f=main10(HLG_UHD); f.setInteger(keys[i],value); rejectHlg(f);
        }
        for(String key:new String[]{"hdr-static-info","hdr10-plus-info","dolby-vision","dovi-config","dvcc",
                "dvvc","smpte2094-40","mastering-display","max-cll","content-light-level","csd-1","csd-2",
                "is-encrypted","drm-init-data","crypto-key","pssh","ca-session-id"}) {
            f=main10(HLG_UHD); f.setByteBuffer(key,ByteBuffer.allocate(8)); rejectHlg(f);
        }
        for(String tag:new String[]{"hvc1.1.6.L150.90","hev1.2.4.L153.90","dvhe.08.06","dvh1.05.09"}) {
            f=main10(HLG_UHD); f.setString("codecs-string",tag); rejectHlg(f);
        }
        f=main10(HLG_UHD); f.setString("android._is-hdr","1"); rejectHlg(f);
    }

    @Test public void portraitHevcEncoderInfo() {
        // Real libx265 parameter sets from a 1080x1920 SDR MP4. Keep the UUID,
        // build identifier and extended SEI length, blank the other settings.
        String portrait=VPS.replace("005d95","007895")+PREFIX+
                "420101016000000300900000030000030078a0021c801e0596566924caf0168080000003008000000f04"+PREFIX+PPS;
        String id="2ca2de09b51747dbbb55a4fe7fc2fc4e";
        String build="7832363520286275696c642032313529";
        String info=PREFIX+"4e0105"+"ff".repeat(9)+"1b"+id+build+"20".repeat(2290)+"80";
        turns(hevc(1080,1920,portrait+info),null);
        String shortInfo=PREFIX+"4e010520"+id+build+"80";
        assertTrue(inspect(hevc(HD+shortInfo)).eligible());
        for (String bad:new String[]{
                shortInfo.replace("4e01","5001"),shortInfo.replace("4e01","4e02"),
                shortInfo.replace("0520","8920"),shortInfo.replace("0520","051f"),
                shortInfo.replace("0520","0521"),shortInfo.replace("2ca2","2ca1"),
                shortInfo.replace("7832","7833"),shortInfo.replace("323135","414243"),
                shortInfo.replace("2980","2900"),shortInfo.replace("2980","2989014280"),
                info.replace("2080","0080"),info.replace("2080","ff80"),
                shortInfo+shortInfo,shortInfo+PREFIX+PPS,shortInfo+PREFIX+"4e01900203e880",
                PREFIX+"4e0105"+"ff".repeat(4096)}) reject(hevc(1080,1920,portrait+bad));
    }

    @Test public void explicitHevcSdrFlag() {
        MediaFormat f=hevc(HD);
        f.setInteger("android._is-hdr",0);
        assertTrue(inspect(f).eligible());
        assertFalse(QualityMeta.inspect(f,false).eligible());
        f.setFeatureEnabled("secure-playback",true); reject(f);
        for(int flag:new int[]{1,-1,2}) {
            f=hevc(HD); f.setInteger("android._is-hdr",flag); reject(f);
        }
        f=hevc(HD); f.setString("android._is-hdr","0"); reject(f);
        f=bt709(HIGH); f.setInteger("android._is-hdr",0); assertTrue(inspect(f).eligible());
        for(String key:new String[]{"hdr-static-info","hdr10-plus-info","vendor.is-hdr","android._is-hdr-extra"}) {
            f=hevc(HD); f.setInteger("android._is-hdr",0); f.setInteger(key,0); reject(f);
        }
        for(String sps:new String[]{"05a848804","05a848904"}) {
            f=hevc(HD.replace("05a808080",sps)); f.setInteger("android._is-hdr",0); reject(f);
        }
        for(String key:new String[]{"color-transfer","color-standard","bit-depth"}) {
            f=hevc(HD); f.setInteger("android._is-hdr",0); f.setInteger(key,key.equals("bit-depth")?10:6); reject(f);
        }
    }

    @Test public void hevcMainAndUhd() {
        for(String hex:new String[]{HD,HD.replace("3c10"+PREFIX,"3cc149acdc001e848003d091"+PREFIX)}) {
            MediaFormat f=hevc(hex);
            assertTrue(inspect(f).summary(),inspect(f).eligible());
            assertTrue(inspect(f).hevc());
            assertTrue(inspect(f).summary().contains("HEVC 8bit"));
        }
        QualityMeta full=inspect(hevc(HD.replace("05a808080","05b808080")));
        assertTrue(full.summary(),full.eligible() && full.summary().contains("フル"));
        String fhd=VPS.replace("005d95","007895")+PREFIX+
                "420101016000000300900000030000030078a003c08010e596566924caf016a020202080000003008000000f04"+PREFIX+PPS;
        assertTrue(inspect(hevc(1920,1080,fhd)).eligible());
        String uhd=VPS.replace("005d95","009695")+PREFIX+
                "420101016000000300900000030000030096a001e020021c596566924caf016a02020208000003000800000300f040"+PREFIX+PPS;
        assertTrue(inspect(hevc(3840,2160,uhd)).eligible());
        reject(hevc(3842,2160,uhd)); reject(hevc(3840,2162,uhd));
        reject(hevc(1920,1080,uhd)); reject(hevc(3840,2160,fhd));
        QualityMeta avc=inspect(avc(3840,2160,"67640033acd9403c0043ec05a808080a000003000200000300781e30632c"));
        assertTrue(avc.summary(),avc.eligible()); assertFalse(avc.hevc());
    }
    @Test public void hevcNonSdrAndConflicts() {
        String ten="40010c01ffff02200000030090000003000003005d959809"+PREFIX+
                "42010102200000030090000003000003005da00280802d1365959a4932bc05a808080820000003002000000303c1"+PREFIX+PPS;
        String fields="40010c01ffff01600000030040000003000003005d959809"+PREFIX+
                "42010101600000030040000003000003005da00280802d165959a4932bc05a8080809a0000030002000003003c10"+PREFIX+PPS;
        String pq=HD.replace("05a808080","05a848804"),hlg=HD.replace("05a808080","05a848904");
        assertTrue(inspect(hevc(pq)).summary().contains("BT.2020 / PQ"));
        assertTrue(inspect(hevc(hlg)).summary().contains("BT.2020 / HLG"));
        for(String hex:new String[]{pq,hlg,ten,fields,HD.replace("05a808080","39a808080"),
                ten.replace("0220000003","0160000003"),fields.replace("030040","030090")}) {
            MediaFormat f=hevc(hex);
            reject(f);
            f.setInteger("profile",1); f.setInteger("color-standard",1);
            f.setInteger("color-transfer",3); f.setInteger("color-range",2);
            reject(f);
        }
        String[] keys={"color-standard","color-transfer","color-range","rotation-degrees","sar-height",
                "profile","profile","bit-depth","color-format","interlaced","crop-left","display-height","is-encrypted"};
        int[] values={6,7,1,91,3,2,4096,10,54,1,1,1080,1};
        for(int i=0;i<keys.length;i++) {
            MediaFormat f=hevc(HD); f.setInteger(keys[i],values[i]); reject(f);
        }
        for (String key:new String[]{"hdr-static-info","hdr10-plus-info","crypto-key","ca-session-id","pssh","dovi-config","csd-1","csd-2"}) {
            MediaFormat f=hevc(HD); f.setByteBuffer(key,ByteBuffer.allocate(1)); reject(f);
        }
        assertFalse(QualityMeta.inspect(hevc(HD),false).eligible());
        MediaFormat protectedVideo=hevc(HD); protectedVideo.setFeatureEnabled("secure-playback",true); reject(protectedVideo);
    }
    @Test public void shortAnnexB() {
        MediaFormat f=hevc(HD);
        f.setByteBuffer("csd-0",bytes("000001"+HD.replace(PREFIX,"000001")));
        assertTrue(inspect(f).eligible());
        f.setByteBuffer("csd-0",bytes("000001"+HD.replace(PREFIX,"0001")));
        reject(f);
        f.setByteBuffer("csd-0",bytes("000001"+HD+"000001"+PPS));
        reject(f);
    }

    @Test public void hevcCodecTag() {
        MediaFormat f=hevc(HD);
        f.setInteger("profile",1);
        for(String tag:new String[]{"hvc1.1.6.L93.90","hev1.1.6.L93.90.00"}) {
            f.setString("codecs-string",tag); assertTrue(tag,inspect(f).eligible());
        }
        for(String tag:new String[]{"hvc1.2.4.L93.90","hvc1.1.6.L120.90","dvhe.05.05","avc1.640028",
                "hvc1.1.6.L93.40","hvc1.1.6.H93.90","hvc1.1.6.L93.90.80","hvc1.1.0.L93.90"}) {
            f.setString("codecs-string",tag); reject(f);
        }
    }
    @Test public void malformedHevc() {
        for(int i=0;i<HD.length();i+=2) reject(hevc(HD.substring(0,i)));
        for(String hex:new String[]{HD+PREFIX+HD,HD+PREFIX+SPS,HD+PREFIX+"4e0180",HD.replace("4001","4002"),
                HD.replace("4201","4209"),HD.replace("4401","4400"),HD.replace("0300","0304"),
                HD.replace("0300","0000"),HD.replace("4401","4e01"),HD.replace("c172","8172"),
                HD.replace(PPS,"4401c172b42241"),HD.replace(SPS,SPS+PREFIX+SPS),SPS,VPS+PREFIX+PPS}) reject(hevc(hex));
        MediaFormat f=hevc(HD); f.setByteBuffer("csd-0",ByteBuffer.allocate(12289)); reject(f);
        f=hevc(HD);
        ByteBuffer b=f.getByteBuffer("csd-0").duplicate();
        ByteBuffer shifted=ByteBuffer.allocateDirect(b.remaining()+20); shifted.position(4); shifted.put(b);
        shifted.flip(); shifted.position(4);
        f.setByteBuffer("csd-0",shifted.asReadOnlyBuffer());
        assertTrue(inspect(f).eligible()); assertEquals(4,f.getByteBuffer("csd-0").position());
        Random rng=new Random(102490);
        for(int i=0;i<500;i++) {
            byte[] random=new byte[1+rng.nextInt(300)]; rng.nextBytes(random);
            f=hevc(HD); f.setByteBuffer("csd-0",ByteBuffer.wrap(random)); reject(f);
        }
    }

    // Untagged square-pixel synthetic clips from libx264 and libx265.
    @Test public void missingColorAndPortrait() {
        String landscape="6764001facd9405005bb011000000300100000030320f1831960";
        String tall="67640033acd94021c0786c0440000003004000000c83c60c6580";
        String tallHevc=VPS.replace("005d95","009695")+PREFIX+
                "420101016000000300900000030000030096a0010e2003c0596566924caf016808000003000800000300c840"+PREFIX+PPS;
        String noColorHevc=VPS+PREFIX+
                "42010101600000030090000003000003005da00280802d165959a4932bc05a020000030002000003003210"+PREFIX+PPS;
        for(MediaFormat f:new MediaFormat[]{avc(1280,720,landscape),avc(1280,720,NO_SAR),
                avc(2160,3840,tall),hevc(2160,3840,tallHevc),hevc(noColorHevc)}) {
            QualityMeta q=inspect(f);
            assertTrue(q.summary(),q.eligible());
            assertEquals(q.hevc()?"hevc":"h264",q.codec());
            assertTrue(q.summary().contains("未指定"));
            f.setInteger("color-standard",2);
            assertTrue(inspect(f).eligible());
            f.setInteger("color-transfer",6);
            reject(f);
        }
        reject(hevc(3840,2160,tallHevc));
        reject(avc(2160,3842,tall));
        reject(avc(3840,2160,tall));
        MediaFormat s=avc(720,480,SD);
        s.setInteger("color-standard",1); reject(s);
        for(String key:new String[]{"color-standard","color-transfer","color-range"}) {
            for(int value:new int[]{-1,8,100}) {
                MediaFormat f=avc(1280,720,NO_SAR); f.setInteger(key,value); reject(f);
            }
        }
        MediaFormat missing=avc(1280,720,NO_SAR);
        missing.setInteger("sar-width",4); missing.setInteger("sar-height",3); reject(missing);
    }

    @Test public void mediaAndDocumentItems() {
        String media="content://com.android.providers.media.documents/document/";
        String storage="content://com.android.externalstorage.documents/document/";
        for(String uri:new String[]{media+"video%3A568",storage+"primary%3AMovies%2Ffile%20name.mp4",
                storage+"1234-ABCD%3Aclip.webm","content://media/external_primary/file/77"})
            assertTrue(uri,QualityMeta.media(Uri.parse(uri)));
        for(String uri:new String[]{media+"image%3A25",media+"video%3A25/75",media+"video%3A25?x=5",
                storage+"primary%3A..%2Fetc",storage+"primary%3Aa%2F%2E%2E%2Fetc",storage+"primary%3A%2F",
                storage+"primary%3Aa%2F%00",storage+"raw%3Afoo",storage+"primary%3Afile%5Cname",
                storage+"primary%3Afoo%2F%2Fbar",storage+"primary%3Afoo/other",media+"video%3A13#frame",
                "content://com.android.externalstorage.documents.fake/document/primary%3Amovie.mp4",
                "content://media/picker/123","content://media/external/file/77/8"})
            assertFalse(uri,QualityMeta.media(Uri.parse(uri)));
    }

    // Independent complete keyframes from libvpx, 64x48 black.
    static final String VP8="b002009d012a40003000004708858588858488020200068e4fccc79bf15800feffab5080";
    static final String VP9="824983420003f002f60038241c184a00003060000013bffffd591580000000";
    static MediaFormat vpx(String codec) {
        return MediaFormat.createVideoFormat("video/x-vnd.on2."+codec,64,48);
    }
    static ByteBuffer bytes(String h) {
        ByteBuffer b=ByteBuffer.allocate(h.length()/2);
        for(int i=0;i<h.length();i+=2) b.put((byte)Integer.parseInt(h.substring(i,i+2),16));
        b.flip();
        return b;
    }
    static void reject(MediaFormat f,String hex) {
        QualityMeta q=QualityMeta.inspect(f,true,bytes(hex));
        assertTrue(q==null || !q.eligible());
    }

    private static void turns(MediaFormat f, String key) {
        int w=f.getInteger("width"), h=f.getInteger("height");
        ByteBuffer frame=key==null ? null : bytes(key);
        int[][] cases={{0,0},{90,90},{180,180},{270,270},{-90,270},{-180,180},{-270,90}};
        for (int[] turn:cases) {
            f.setInteger("rotation-degrees",turn[0]);
            boolean swap=turn[1]==90 || turn[1]==270;
            for (int declaration=0;declaration<3;declaration++) {
                if (declaration==0) {
                    f.removeKey("display-width"); f.removeKey("display-height");
                } else {
                    f.setInteger("display-width",declaration==1 ? w : h);
                    f.setInteger("display-height",declaration==1 ? h : w);
                }
                QualityMeta q=QualityMeta.inspect(f,true,frame);
                assertNotNull(q);
                assertEquals(declaration!=2 || swap,q.eligible());
                assertEquals(turn[1],q.rotation);
                assertEquals(w,q.width); assertEquals(h,q.height);
                assertEquals(swap?h:w,q.displayWidth());
                assertEquals(swap?w:h,q.displayHeight());
                assertFalse(QualityMeta.inspect(f,false,frame).eligible());
                if (frame!=null) assertEquals(0,frame.position());
            }
        }
    }

    @Test public void movieAndPortraitTransforms() {
        turns(avc(3840,2160,"67640033acd9403c0043ec05a808080a000003000200000300781e30632c"),null);
        turns(avc(2160,3840,"67640033acd94021c0786c0440000003004000000c83c60c6580"),null);
        String header=VPS.replace("005d95","009695")+PREFIX;
        turns(hevc(3840,2160,header+
            "420101016000000300900000030000030096a001e020021c596566924caf016a02020208000003000800000300f040"+PREFIX+PPS),null);
        turns(hevc(2160,3840,header+
            "420101016000000300900000030000030096a0010e2003c0596566924caf016808000003000800000300c840"+PREFIX+PPS),null);
        turns(vpx("vp8"),VP8);
        turns(vpx("vp9"),VP9);
        // 48x64 portrait keyframe from libvpx, with no container-level resize.
        turns(MediaFormat.createVideoFormat("video/x-vnd.on2.vp9",48,64),
            "824983420002f003f60038241c184a00003060000013bffffd591580000000");
    }

    @Test public void invalidAnglesAndDistortedDimensions() {
        for(int angle:new int[]{1,-1,45,-45,89,181,269,360,-360,450,-540,Integer.MIN_VALUE,Integer.MAX_VALUE}) {
            MediaFormat f=bt709(HIGH);
            f.setInteger("rotation-degrees",angle);
            reject(f);
        }
        MediaFormat bad=bt709(HIGH);
        bad.setString("rotation-degrees","90"); reject(bad);
        for(int angle:new int[]{0,90,180,270}) {
            for(int[] size:new int[][]{{1280,1280},{720,720},{720,1278},{1280,722},{0,0},{640,360},{360,640}}) {
                MediaFormat f=bt709(HIGH);
                f.setInteger("rotation-degrees",angle);
                f.setInteger("display-width",size[0]); f.setInteger("display-height",size[1]); reject(f);
            }
            MediaFormat f=bt709(HIGH);
            f.setInteger("rotation-degrees",angle);
            f.setInteger("display-width",1280); assertTrue(inspect(f).eligible());
            f.setInteger("display-width",720); reject(f);
            f.removeKey("display-width"); f.setInteger("display-height",1280); reject(f);
            f.removeKey("display-height");
            f.setInteger("crop-right",719); f.setInteger("crop-bottom",1279); reject(f);
        }
    }

    @Test public void rotationCannotBypassProtectionOrHeaderValidation() {
        for(MediaFormat f:new MediaFormat[]{bt709(TEN),bt709(INTERLACE),bt709(ANAMORPHIC),
                avc(1280,720,PQ),avc(1280,720,HLG),avc(720,1280,HIGH),hevc(720,1280,HD)}) {
            f.setInteger("rotation-degrees",90);
            reject(f);
        }
        MediaFormat f=hevc(HD);
        f.setInteger("rotation-degrees",-90);
        f.setFeatureEnabled("secure-playback",true); reject(f);
        f=vpx("vp9");
        f.setInteger("rotation-degrees",270); f.setInteger("color-transfer",7); reject(f,VP9);
        f=vpx("vp9"); f.setInteger("rotation-degrees",90);
        f.setInteger("width",48); f.setInteger("height",64); reject(f,VP9);
    }

    @Test public void vpKeyframeValidation() {
        for(String codec:new String[]{"vp8","vp9"}) {
            MediaFormat f=vpx(codec);
            String hex=codec.equals("vp9")?VP9:VP8;
            reject(f);
            ByteBuffer original=bytes(hex);
            QualityMeta q=QualityMeta.inspect(f,true,original);
            assertTrue(q.summary(),q.eligible());
            assertEquals(0,original.position());
            assertEquals(codec,q.codec());
            assertFalse(q.hevc());
            assertFalse(QualityMeta.inspect(f,false,original).eligible());
            reject(f,codec.equals("vp9")?VP8:VP9);
            for(int n=0;n<32;n+=2) reject(f,hex.substring(0,n));
            for(String k:new String[]{"width","height","bit-depth","interlaced","color-standard","color-transfer",
                    "color-range","rotation-degrees","is-encrypted","profile","hdr-static-info"}) {
                MediaFormat conflict=vpx(codec); conflict.setInteger(k,6); reject(conflict,hex);
            }
            f.setFeatureEnabled("secure-playback",true);
            reject(f,hex);
        }
        for(String front:new String[]{"90","91","92","94","80","8a","82ff","c2"})
            reject(vpx("vp9"),front+VP9.substring(2));
        for(String col:new String[]{"80","a0","c0","e0"})
            reject(vpx("vp9"),VP9.substring(0,8)+col+VP9.substring(10));
        for(String bad:new String[]{VP9.replace("f600","fe00"),VP9.replace("498342","498343")})
            reject(vpx("vp9"),bad);
        for(String bad:new String[]{VP8.replace("b0","b1"),VP8.replace("b0","a0"),VP8.replace("b0","b8"),
                VP8.replace("9d01","9d02"),VP8.replace("300000","300080"),VP8.replace("02009d","02f09d")})
            reject(vpx("vp8"),bad);
    }

    @Test public void vp9ColorsAndConfiguration() {
        String tagged=VP9.replace("4200","4240");
        MediaFormat f=vpx("vp9");
        f.setString("codecs-string","vp09.00.10.08");
        f.setInteger("profile",1);
        f.setByteBuffer("csd-0",bytes("01010002010a030108040101"));
        QualityMeta q=QualityMeta.inspect(f,true,bytes(tagged));
        assertTrue(q.summary(),q.eligible());
        assertTrue(q.summary().contains("BT.709"));
        f.setInteger("color-standard",2);
        reject(f,tagged);
        f.setInteger("color-standard",1);
        f.setInteger("color-range",1);
        reject(f,tagged);
        for(String tag:new String[]{"vp09.02.10.10","vp09.00.30.10","vp09.00.30.08.00.09.16.09.00","avc1.640028"}) {
            f=vpx("vp9"); f.setString("codecs-string",tag); reject(f,VP9);
        }
        for(String bad:new String[]{"010102","03010A","0201","040102","010100010100","FF0101"}) {
            f=vpx("vp9"); f.setByteBuffer("csd-0",bytes(bad)); reject(f,VP9);
        }
    }
}
