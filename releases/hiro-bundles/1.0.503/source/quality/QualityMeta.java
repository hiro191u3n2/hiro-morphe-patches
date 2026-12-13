package app.hiro.mxplay;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.Map;

/** Immutable snapshot. This probe runs only on the read worker, never on a render or UI thread. */
public final class QualityMeta {
    /** Encoded dimensions used for the decoder and for checking codec headers. */
    public final int width, height;
    /** Clockwise display rotation in degrees, normalized to 0, 90, 180 or 270. */
    public final int rotation;
    private final String reason;
    private final String codec;
    private final int standard, transfer, range;

    private QualityMeta(int w, int h, int s, int t, int r, String why) {
        this(w,h,s,t,r,why,false);
    }

    private QualityMeta(int w, int h, int s, int t, int r, String why, boolean hevc) {
        this(w,h,s,t,r,why,hevc ? "hevc" : "h264");
    }

    private QualityMeta(int w, int h, int s, int t, int r, String why, String codec) {
        this(w,h,s,t,r,why,codec,0);
    }

    private QualityMeta(int w, int h, int s, int t, int r, String why, String codec, int rotation) {
        this.codec=codec;
        this.rotation=rotation;
        width=w; height=h; standard=s; transfer=t; range=r; reason=why;
    }

    public int displayWidth() { return rotation==90 || rotation==270 ? height : width; }
    public int displayHeight() { return rotation==90 || rotation==270 ? width : height; }

    public boolean hevc() { return "hevc".equals(codec); }
    public String codec() { return codec; }
    public boolean eligible() { return reason == null; }
    /** Only a verified Main10 stream may select the separate HLG output path. */
    public boolean hlg() { return eligible() && hevc() && standard==6 && transfer==7 && range==2; }
    String exclusion() { return reason; }

    public String summary() {
        String space=standard==1 ? "BT.709" : standard==2 || standard==4 ? "BT.601"
                : standard==6 ? "BT.2020" : "色規格未指定";
        String curve=transfer==3 ? "SDR" : transfer==6 ? "PQ" : transfer==7 ? "HLG"
                : transfer==1 ? "リニア" : "伝達特性未指定";
        String levels=range==1 ? "フル" : range==2 ? "リミテッド" : "レンジ不明";
        String type=hlg() ? "HEVC Main10 10bit HLG" :
                ("h264".equals(codec) ? "AVC" : codec.toUpperCase(Locale.ROOT))+" 8bit";
        return space+" / "+curve+" / "+levels+"\n"+(eligible() ? "補正対象（"+type+"）" : "対象外（"+reason+"）");
    }

    static String path(Uri uri) {
        if (uri==null || !uri.isHierarchical() || uri.getQuery()!=null || uri.getFragment()!=null) return null;
        String scheme=uri.getScheme(), authority=uri.getAuthority(), path=uri.getPath();
        if ((scheme!=null && !"file".equalsIgnoreCase(scheme)) || (authority!=null && !authority.isEmpty())
                || path==null || !path.startsWith("/") || path.startsWith("//") || path.indexOf(0)>=0) return null;
        return path;
    }

    // Match only local provider item IDs. Open the original URI with its
    // existing grants. Never turn document IDs into filesystem paths.
    static boolean media(Uri uri) {
        if (uri==null || !"content".equals(uri.getScheme()) || uri.getEncodedQuery()!=null
                || uri.getEncodedFragment()!=null) return false;
        String path=uri.getEncodedPath(), authority=uri.getEncodedAuthority();
        if (path==null || path.length()>4096) return false;
        if ("media".equals(authority))
            return path.matches("/(external|external_primary|internal|[A-Fa-f0-9]{4}-[A-Fa-f0-9]{4})/(video/media|file)/[0-9]{1,19}");
        if (!path.startsWith("/document/") || path.indexOf('/',10)>=0) return false;
        String id=Uri.decode(path.substring(10));
        if ("com.android.providers.media.documents".equals(authority))
            return id.matches("video:[0-9]{1,19}");
        if (!"com.android.externalstorage.documents".equals(authority) ||
                !id.matches("(primary|[A-Fa-f0-9]{4}-[A-Fa-f0-9]{4}):[^:\\\\]+")) return false;
        for (String item:id.substring(id.indexOf(':')+1).split("/",-1))
            if (item.isEmpty() || item.equals(".") || item.equals("..") || item.indexOf(0)>=0) return false;
        return true;
    }

    /** The extractor receives a bounded regular file, never a network address. */
    public static QualityMeta read(Uri uri) { return read(uri,null); }
    static QualityMeta read(Uri uri,android.content.Context context) {
        if (Build.VERSION.SDK_INT<30 || Thread.currentThread().isInterrupted()) return null;
        android.content.res.AssetFileDescriptor asset=null;
        FileDescriptor fd=null;
        MediaExtractor ex=null;
        try {
            String path=path(uri);
            if (path!=null) fd=Os.open(path,OsConstants.O_RDONLY|OsConstants.O_CLOEXEC|OsConstants.O_NONBLOCK|OsConstants.O_NOFOLLOW,0);
            else if (context!=null && media(uri)) {
                asset=context.getContentResolver().openAssetFileDescriptor(uri,"r");
                if (asset==null) return null;
                fd=asset.getFileDescriptor();
            } else return null;
            StructStat st=Os.fstat(fd);
            if (!OsConstants.S_ISREG(st.st_mode) || st.st_size<=0) return null;
            long start=asset!=null?asset.getStartOffset():0L;
            long length=asset!=null?asset.getDeclaredLength():st.st_size;
            if (start<0 || start>=st.st_size) return null;
            if (length==-1) length=st.st_size-start;
            if (length<=0 || length>st.st_size-start) return null;
            ex=new MediaExtractor();
            ex.setDataSource(fd,start,length);
            int count=ex.getTrackCount(), video=-1;
            if (count<=0 || count>64) return null;
            boolean clear=ex.getDrmInitData()==null;
            Map<?,?> pssh=ex.getPsshInfo();
            clear &= pssh==null || pssh.isEmpty();
            MediaFormat chosen=null;
            for (int i=0; i<count; i++) {
                if (Thread.currentThread().isInterrupted()) return null;
                MediaFormat f=ex.getTrackFormat(i);
                clear &= ex.getCasInfo(i)==null && !sensitive(f);
                String mime=f.getString(MediaFormat.KEY_MIME);
                if (mime==null) return null;
                if (mime.startsWith("video/")) {
                    if (video!=-1) return null;
                    video=i;
                    chosen=f;
                }
            }
            if (chosen==null) return null;
            String mime=chosen.getString(MediaFormat.KEY_MIME);
            boolean vp=vpCodec(mime)!=null;
            if (clear && (vp || "video/avc".equals(mime) || "video/hevc".equals(mime))) {
                ex.selectTrack(video);
                int flags=ex.getSampleFlags();
                clear=ex.getSampleTrackIndex()==video && flags>=0 && (flags & MediaExtractor.SAMPLE_FLAG_ENCRYPTED)==0
                        && !ex.getSampleCryptoInfo(new MediaCodec.CryptoInfo());
                if (vp && clear && flags==MediaExtractor.SAMPLE_FLAG_SYNC) {
                    long lengthBytes=ex.getSampleSize();
                    if (lengthBytes<12 || lengthBytes>4*1024*1024) return null;
                    ByteBuffer key=ByteBuffer.allocate((int)lengthBytes);
                    if (ex.readSampleData(key,0)!=lengthBytes) return null;
                    key.rewind();
                    return inspect(chosen,true,key);
                }
            }
            return inspect(chosen,clear);
        } catch (Exception | LinkageError ignored) {
            return null;
        } finally {
            if (ex!=null) try { ex.release(); } catch (RuntimeException ignored) {}
            if (asset!=null) try {asset.close();} catch (Exception ignored) {}
            else if (fd!=null) try { Os.close(fd); } catch (Exception ignored) {}
        }
    }

    private static boolean sensitive(MediaFormat f) {
        for (String key : f.getKeys()) {
            String k=key.toLowerCase(Locale.ROOT);
            if (k.contains("crypto") || k.contains("drm") || k.contains("encrypt") || k.contains("pssh")
                || k.contains("secure") || k.startsWith("cas-") || k.startsWith("ca-")) return true;
        }
        return f.containsFeature("secure-playback") && f.getFeatureEnabled("secure-playback");
    }

    private static int integer(MediaFormat f,String key,int fallback) {
        return f.containsKey(key) ? f.getInteger(key) : fallback;
    }

    // Some extractors supply display dimensions in coded order, others after
    // rotation. Validate the pair together, keeping the crop in coded order.
    private static boolean matchesDisplay(MediaFormat f,int w,int h,int rotation) {
        // Preserve the original default on each missing axis. A non-square
        // swapped pair therefore requires two explicit, consistent dimensions.
        int dw=integer(f,"display-width",w), dh=integer(f,"display-height",h);
        return (dw==w && dh==h) || ((rotation==90 || rotation==270) && dw==h && dh==w);
    }

    private static int agree(int a,int b) {
        return a==0 ? b : b==0 || a==b ? a : -1;
    }

    private static boolean hasExtraMetadata(MediaFormat f,boolean hlg) {
        for (String key : f.getKeys()) {
            // The extractor flag must agree with the independently parsed SPS.
            if ("android._is-hdr".equals(key) && "video/hevc".equals(f.getString("mime"))
                    && f.getInteger(key)==(hlg?1:0)) continue;
            String k=key.toLowerCase(Locale.ROOT);
            if (k.contains("hdr") || k.contains("dolby") || k.contains("dovi") || k.contains("mastering")
                    || k.contains("dvcc") || k.contains("dvvc") || k.contains("dvwc") || k.contains("2094")
                    || k.contains("max-cll") || k.contains("max-fall") || k.contains("content-light")
                    || k.contains("icc-profile") || k.startsWith("csd-") && !k.equals("csd-0") && !k.equals("csd-1"))
                return true;
            if ((k.contains("bit-depth") || k.contains("bitdepth")) && f.getInteger(key)!=(hlg?10:8)) return true;
            if (k.contains("interlac") && f.getInteger(key)!=0) return true;
        }
        int format=integer(f,"color-format",hlg?54:19);
        // P010 or opaque Surface. YUV420Flexible explicitly describes 8 bits.
        if (hlg) return format!=54 && format!=0x7f000789;
        return format!=19 && format!=20 && format!=21 && format!=39 && format!=0x7f420888;
    }

    private static String vpCodec(String mime) {
        if ("video/x-vnd.on2.vp8".equals(mime)) return "vp8";
        if ("video/x-vnd.on2.vp9".equals(mime)) return "vp9";
        return null;
    }

    // Return the color space and range from an independent 8-bit keyframe.
    // A VP9 profile tag alone is insufficient. Only profile 0 with 4:2:0
    // sampling and a non-HDR color space is supported here.
    private static int vpInfo(ByteBuffer frame, MediaFormat f, String codec, int w, int h) {
        if (frame==null || frame.remaining()<12 || frame.remaining()>4*1024*1024
                || f.containsKey("csd-1")) return -1;
        ByteBuffer b=frame.slice();
        String tag=f.containsKey("codecs-string") ? f.getString("codecs-string") : "";
        int profile=integer(f,"profile",0);
        if (profile!=0 && profile!=1) return -1;
        int first=b.get(0)&255;
        if ("vp8".equals(codec)) {
            if (!tag.isEmpty() && !tag.equals("vp8") && !tag.equals("vp8.0")) return -1;
            if (f.containsKey("csd-0")) return -1;
            b.order(java.nio.ByteOrder.LITTLE_ENDIAN);
            int n=(b.getInt(0)&0xffffff)>>>5;
            if ((first&25)!=16 || n<2 || n>=b.remaining()-10 || b.get(10)<0 ||
                    (b.get(3)&255)!=157 || b.get(4)!=1 || b.get(5)!=42 ||
                    b.getShort(6)!=w || b.getShort(8)!=h) return -1;
            return 0;
        }
        if (!tag.isEmpty() && !tag.equals("vp9") && !tag.equals("vp9.0")
                && !tag.matches("vp09\\.00\\.[0-9]{2}\\.08")) return -1;
        if (f.containsKey("csd-0")) {
            // WebM VP9 CodecPrivate feature IDs with one-byte values.
            ByteBuffer c=f.getByteBuffer("csd-0").duplicate();
            if (c.remaining()>12) return -1;
            int seen=0;
            while (c.hasRemaining()) {
                int id=c.get()&255;
                if (id<1 || id>4 || (seen&(1<<id))!=0 || c.get()!=1) return -1;
                seen|=1<<id;
                int v=c.get()&255;
                if ((id==1 && v!=0) || (id==3 && v!=8) || (id==4 && v>1)) return -1;
            }
        }
        // MSB first: frame marker, profile 0, no existing frame, keyframe,
        // visible, either error resilience setting. Validate the VP9 sync code.
        if (b.remaining()<16 || (first&254)!=130 || (b.getInt(0)&0xffffff)!=0x498342) return -1;
        int config=b.get(4)&255, space=config>>>5;
        if (space>3 || ((b.getInt(4)>>>12)&65535)+1!=w ||
                ((b.getInt(5)>>>4)&65535)+1!=h) return -1;
        if ((b.get(8)&8)!=0 && (b.remaining()<20 || ((b.getInt(8)>>>11)&65535)+1!=w
                || ((b.getInt(9)>>>3)&65535)+1!=h)) return -1;
        int standard=space==2 ? 1 : space==1 ? 2 : space==3 ? 4 : 0;
        return 4*standard+((config&16)==0 ? 2 : 1);
    }

    static QualityMeta inspect(MediaFormat f,boolean clear) { return inspect(f,clear,null); }

    static QualityMeta inspect(MediaFormat f,boolean clear,ByteBuffer frame) {
        try {
            int w=f.getInteger("width"), h=f.getInteger("height");
            if (w<=0 || h<=0 || w>65535 || h>65535) return null;
            int s=integer(f,"color-standard",0), t=integer(f,"color-transfer",0), r=integer(f,"color-range",0);
            int sarW=integer(f,"sar-width",0), sarH=integer(f,"sar-height",0);
            int degrees=integer(f,"rotation-degrees",0);
            boolean rightAngle=degrees>=-270 && degrees<=270 && degrees%90==0;
            int rotation=rightAngle ? (degrees+360)%360 : 0;
            String mime=f.getString("mime"), vp=vpCodec(mime);
            boolean hevc="video/hevc".equals(mime), hlg=false;
            String why=null;
            if (!clear || sensitive(f)) why="保護情報・判定不可";
            else if (vp==null && !hevc && !"video/avc".equals(mime)) why="非対応コーデック";
            else if (Math.max(w,h)>3840 || Math.min(w,h)>2160 || (w&1)!=0 || (h&1)!=0) why="サイズ";
            else if (!rightAngle || sarW!=sarH || sarW<0
                    || integer(f,"crop-left",0)!=0 || integer(f,"crop-top",0)!=0
                    || integer(f,"crop-right",w-1)!=w-1 || integer(f,"crop-bottom",h-1)!=h-1
                    || !matchesDisplay(f,w,h,rotation)) why="回転・縦横比";
            else if (t==6) why="PQ は非対応";
            else if (!hevc && t==7) why="HLG は HEVC Main10 のみ";
            else if (vp!=null) {
                int info=vpInfo(frame,f,vp,w,h);
                if (info<0) why="VPキーフレーム・映像情報";
                else {
                    s=agree(s,info/4);
                    r=agree(r,info%4);
                }
            } else {
                try {
                    Sps a=new Sps(f.getByteBuffer("csd-0"),hevc);
                    boolean wantsHlg=t==7 || a.transfer==7;
                    s=agree(s,a.standard);
                    t=agree(t,a.transfer);
                    r=agree(r,a.range);
                    if (a.width!=w || a.height!=h || !a.acceptsProfile(integer(f,"profile",0))
                            || !a.acceptsCsd(f)) why=wantsHlg ? "HLG のサイズ・プロファイル不一致" : "映像情報不一致";
                    else if (hevc && a.profile==2) {
                        // A container HLG flag alone cannot authorize 10-bit playback.
                        // Require the exact BT.2020 non-constant-luminance VUI triplet,
                        // limited range and no disagreement with the extractor.
                        hlg=a.standard==6 && a.matrix==9 && a.transfer==7 && a.range==2
                                && s==6 && t==7 && r==2;
                        if (!hlg) why="Main10 は BT.2020 HLG・リミテッドのみ";
                    } else if (wantsHlg) why="HLG は HEVC Main10 のみ";
                } catch (RuntimeException bad) {
                    why=hevc ? (t==7 ? "HLG の Main10・走査方式を確認不可" : "HEVC情報・走査方式") : "AVC情報・走査方式";
                }
            }
            if (why==null && hasExtraMetadata(f,hlg))
                why=hlg ? "HLG の色深度・追加 HDR 情報" : "映像形式";
            // Zero denotes an absent color tag, never override a conflicting
            // declaration. The GL worker also inspects each frame's DataSpace.
            if (why==null && !hlg && ((s!=0 && s!=1 && s!=2 && s!=4) || (t!=0 && t!=3)
                    || r<0 || r>2)) why="色規格・伝達特性の不一致または非対応";
            return new QualityMeta(w,h,s,t,r,why,vp!=null ? vp : hevc ? "hevc" : "h264",rotation);
        } catch (RuntimeException bad) { return null; }
    }

    /** Bounded AVC and HEVC parameter-set parser. Reject unsupported syntax, multiple SPS, interlaced or ambiguous streams. */
    private static final class Sps {
        private final byte[] data;
        private int size,bit,profile,constraints,level,width,height,standard,transfer,range,matrix;
        private boolean hevc;
        private int vpsId,spsId,maxSub,compat;
        private boolean highTier;
        private int flags;
        private static void require(boolean valid) { if (!valid) throw new IllegalArgumentException(); }

        Sps(ByteBuffer config,boolean hevc) {
            this.hevc=hevc;
            if (hevc) {
                require(config!=null && config.remaining()>0 && config.remaining()<=12288);
                data=new byte[4096];
                ByteBuffer in=config.duplicate();
                nal(in,32); vps(); trailing();
                nal(in,33); sequence(); trailing();
                nal(in,34); picture(); trailing();
                if (in.hasRemaining()) { nal(in,39); x265Info(); trailing(); }
                require(!in.hasRemaining());
                return;
            }
            require(config!=null && config.remaining()>=6 && config.remaining()<=4096);
            ByteBuffer in=config.duplicate();
            int first=in.get()&255;
            if (first==0) {
                require(in.get()==0);
                int b=in.get()&255;
                if (b==0) b=in.get()&255;
                require(b==1);
                first=in.get()&255;
            }
            require((first&0x9f)==7 && (first&0x60)!=0);
            data=new byte[in.remaining()];
            rbsp(in);
            profile=bits(8);
            require(profile==66 || profile==77 || profile==100);
            constraints=bits(8);
            level=bits(8);
            require((constraints&3)==0 && level>0);
            require(ue()<=31);
            if (profile==100) {
                require(ue()==1 && ue()==0 && ue()==0); // 4:2:0, both channels 8-bit
                require(!flag()); // no transform bypass
                if (flag()) for (int i=0;i<8;i++) if (flag()) scaling(i<6 ? 16 : 64);
            }
            require(ue()<=12);
            int order=ue();
            require(order<=2);
            if (order==0) require(ue()<=12);
            if (order==1) {
                flag(); ue(); ue();
                int offsets=ue();
                require(offsets<=255);
                for(int i=0;i<offsets;i++) ue();
            }
            require(ue()<=16);
            flag();
            int columns=ue()+1, rows=ue()+1;
            require(Math.max(columns,rows)<=240 && Math.min(columns,rows)<=135 && flag()); // frame_mbs_only_flag
            flag();
            width=16*columns; height=16*rows;
            if (flag()) {
                require(ue()==0); // left
                int right=ue();
                require(right<8 && ue()==0); // top
                int bottom=ue();
                require(bottom<8);
                width-=2*right; height-=2*bottom;
            }
            if (flag()) vui();
            trailing();
        }

        private void trailing() {
            require(flag());
            while ((bit&7)!=0) require(!flag());
            require(bit==size*8);
        }

        boolean acceptsProfile(int p) {
            if (hevc) return p==0 || p==profile;
            return p==0 || (profile==66 && (p==1 || p==65536)) || (profile==77 && p==2)
                    || (profile==100 && (p==8 || p==524288));
        }
        private boolean acceptsCsd(MediaFormat f) {
            if (hevc) return !f.containsKey("csd-1") && (!f.containsKey("codecs-string") || hevcTag(f.getString("codecs-string")));
            if (f.containsKey("codecs-string")) {
                String code=f.getString("codecs-string");
                if (code==null || code.length()!=11 || !code.regionMatches(true,0,"avc1.",0,5)) return false;
                int tag=Integer.parseInt(code.substring(5),16);
                if (tag!=((profile<<16)|(constraints<<8)|level)) return false;
            }
            if (f.containsKey("csd-1")) {
                ByteBuffer p=f.getByteBuffer("csd-1").duplicate();
                if (p.remaining()<2 || p.remaining()>4096) return false;
                int first=p.get()&255;
                if (first==0) {
                    if (p.get()!=0) return false;
                    int next=p.get()&255;
                    if (next==0) next=p.get()&255;
                    if (next!=1) return false;
                    first=p.get()&255;
                }
                if ((first&0x9f)!=8 || (first&0x60)==0 || !p.hasRemaining()) return false;
                int zeros=0;
                while (p.hasRemaining()) {
                    int n=p.get()&255;
                    if (zeros>=2 && n<=2) return false;
                    zeros=n==0 ? zeros+1 : 0;
                }
            }
            return true;
        }
        private void colorAndAspect() {
            if (flag()) {
                int idc=bits(8);
                if (idc==255) {
                    int a=bits(16), b=bits(16);
                    require(a>0 && a==b);
                } else {
                    require(idc==0 || idc==1);
                }
            }
            if (flag()) flag();
            if (flag()) {
                bits(3);
                range=flag() ? 1 : 2;
                if (flag()) {
                    int primaries=bits(8), curve=bits(8);
                    matrix=bits(8);
                    if (primaries==1 && matrix==1) standard=1;
                    else if (primaries==5 && (matrix==5 || matrix==6)) standard=2;
                    else if (primaries==6 && (matrix==5 || matrix==6)) standard=4;
                    else if (primaries==9 && (matrix==9 || matrix==10)) standard=6;
                    else if (primaries!=2 || matrix!=2) standard=-1;
                    transfer=curve==1 || curve==6 ? 3 : curve==16 ? 6 : curve==18 ? 7 : curve==2 ? 0 : -1;
                }
            }
            if (flag()) { ue(); ue(); }
        }
        private void vui() {
            colorAndAspect();
            if (flag()) { bits(16); bits(16); bits(16); bits(16); flag(); }
            boolean nal=flag(); if(nal) hrd();
            boolean vcl=flag(); if(vcl) hrd();
            if (nal || vcl) flag();
            flag();
            if (flag()) { flag(); for (int i=0;i<6;i++) ue(); }
        }
        private void hrd() {
            int last=ue(); require(last<=31);
            bits(8);
            for (int i=0;i<=last;i++) { ue(); ue(); flag(); }
            bits(20);
        }
        private void scaling(int n) {
            int last=8, next=8;
            for(int i=0;i<n;i++) {
                if (next!=0) {
                    int code=ue();
                    require(code<=256);
                    int delta=(code&1)!=0 ? (code+1)/2 : -code/2;
                    next=(last+delta+256)&255;
                }
                if (next!=0) last=next;
            }
        }

        private void rbsp(ByteBuffer in) {
            size=bit=0;
            int zeros=0;
            while (in.hasRemaining()) {
                int b=in.get()&255;
                if (zeros>=2 && b<=3) {
                    require(b==3 && in.hasRemaining());
                    b=in.get()&255;
                    require(b<=3);
                    zeros=0;
                }
                data[size++]=(byte)b;
                zeros=b==0 ? zeros+1 : 0;
            }
        }

        // Android HEVC csd-0 contains the hvcC NAL units in Annex B format.
        // Keep the layer, size and emulation prevention checks for every unit.
        private static int startCode(ByteBuffer in,int i) {
            if (i+2>=in.limit() || in.get(i)!=0 || in.get(i+1)!=0) return 0;
            if (in.get(i+2)==1) return 3;
            return i+3<in.limit() && in.get(i+2)==0 && in.get(i+3)==1 ? 4 : 0;
        }
        private void nal(ByteBuffer in,int type) {
            int code=startCode(in,in.position());
            require(code!=0);
            in.position(in.position()+code);
            require((in.get()&255)==(type<<1) && in.get()==1);
            int start=in.position(),end=start,limit=in.limit();
            while (end<limit && startCode(in,end)==0) end++;
            require(end>start && end-start<=data.length);
            in.limit(end);
            rbsp(in);
            in.limit(limit);
        }

        // libx265 appends a single user_data_unregistered prefix SEI to hvcC.
        // Only its UUID and printable encoder description are allowed. The
        // payload must end immediately before the RBSP stop byte so another
        // SEI message (such as HDR metadata) cannot ride along in this NAL.
        private void x265Info() {
            require(bits(8)==5);
            int length=0, part;
            do {
                part=bits(8);
                length+=part;
            } while (part==255);
            require(length==size-bit/8-1);
            require(bits(16)==0x2ca2 && bits(16)==0xde09 && bits(16)==0xb517 && bits(16)==0x47db
                    && bits(16)==0xbb55 && bits(16)==0xa4fe && bits(16)==0x7fc2 && bits(16)==0xfc4e);
            String prefix="x265 (build ";
            for (int i=0;i<prefix.length();i++) require(bits(8)==prefix.charAt(i));
            int c=bits(8);
            require(c>='0' && c<='9');
            do { c=bits(8); } while (c>='0' && c<='9');
            require(c==')');
            while (bit<(size-1)*8) {
                c=bits(8);
                require(c>=32 && c<=126);
            }
        }

        private boolean hevcTag(String value) {
            if (value==null || value.length()>64) return false;
            String s=value.toLowerCase(Locale.ROOT);
            if (!s.startsWith("hvc1.") && !s.startsWith("hev1.")) return false;
            String want=profile+"."+Integer.toHexString(Integer.reverse(compat))+"."+(highTier?"h":"l")
                    +level+"."+Integer.toHexString(flags);
            String suffix=s.substring(5);
            for (int i=0;i<=5;i++,want+=".00") if (suffix.equals(want)) return true;
            return false;
        }

        // Main or Main10, explicit progressive/frame-only source and single layer.
        private void profileTier(boolean first) {
            require(bits(2)==0);
            boolean high=flag();
            int id=bits(5);
            require(id==1 || id==2);
            int compatBits=(bits(16)<<16)|bits(16);
            if (id==2) require(compatBits==0x20000000);
            int head=bits(8);
            require((head&0xdf)==0x90 && bits(16)==0 && bits(24)==0);
            int lev=bits(8);
            require(lev>0 && lev<=186);
            if (first) {
                profile=id; compat=compatBits; flags=head; highTier=high; level=lev;
            } else require(id==profile && compatBits==compat && flags==head && high==highTier && lev==level);
            if (maxSub>0) {
                int levels=0;
                for(int i=0;i<maxSub;i++) {
                    require(!flag()); // no independently profiled sublayers
                    if (flag()) levels++;
                }
                require(bits(2*(8-maxSub))==0);
                for(int i=0;i<levels;i++) require(bits(8)<=level);
            }
        }

        private void order() {
            for (int i=flag()?0:maxSub;i<=maxSub;i++) {
                int dpb=ue(); require(dpb<=15 && ue()<=dpb); ue();
            }
        }

        private void vps() {
            vpsId=bits(4);
            require(bits(2)==3 && bits(6)==0);
            maxSub=bits(3);
            require(maxSub<=6 && (flag() || maxSub>0) && bits(16)==65535);
            profileTier(true);
            order();
            require(bits(6)==0 && ue()==0);
            if (flag()) {
                timing();
                require(ue()==0); // no additional VPS HRD sets
            }
            require(!flag());
        }

        private void sequence() {
            require(bits(4)==vpsId && bits(3)==maxSub && (flag() || maxSub>0));
            profileTier(false);
            spsId=ue();
            require(spsId<=15 && ue()==1); // 4:2:0
            width=ue(); height=ue();
            require(width>0 && height>0 && Math.max(width,height)<=3904 && Math.min(width,height)<=2224);
            if (flag()) {
                require(ue()==0);
                int right=ue(); require(right<32 && ue()==0);
                int bottom=ue(); require(bottom<32);
                width-=2*right; height-=2*bottom;
            }
            int depthMinus8=profile==2 ? 2 : 0;
            require(ue()==depthMinus8 && ue()==depthMinus8);
            int poc=ue()+4; require(poc<=16);
            order();
            int block=ue()+3;
            require(block<=6 && block+ue()<=6);
            require(ue()<=3 && ue()<=3 && ue()<=4 && ue()<=4);
            if (flag()) require(!flag()); // no custom scaling lists
            flag(); flag();
            require(!flag()); // no PCM
            int count=ue(); require(count<=64);
            int previous=0;
            for (int i=0;i<count;i++) {
                if (i>0 && flag()) {
                    flag(); ue();
                    int used=0;
                    for (int j=0;j<=previous;j++) if (flag() || flag()) used++;
                    previous=used;
                } else {
                    previous=ue()+ue(); require(previous<=16);
                    for (int j=0;j<previous;j++) { ue(); flag(); }
                }
                require(previous<=16);
            }
            if (flag()) {
                int n=ue(); require(n<=32);
                for (int i=0;i<n;i++) { bits(poc); flag(); }
            }
            flag(); flag();
            if (flag()) {
                colorAndAspect();
                flag();
                require(!flag()); // no field sequence
                flag();
                if (flag()) require(ue()==0 && ue()==0 && ue()==0 && ue()==0);
                if (flag()) {
                    timing();
                    if (flag()) hevcHrd();
                }
                if (flag()) { bits(3); for (int i=0;i<5;i++) ue(); }
            }
            require(!flag()); // no SPS extensions
        }

        private void timing() {
            for (int i=0;i<2;i++) require((bits(16)|bits(16))!=0);
            if (flag()) ue();
        }

        private void hevcHrd() {
            int sets=bits(1)+bits(1);
            if (sets>0) {
                require(!flag()); // no subpicture HRD
                bits(23);
            }
            for (int i=0;i<=maxSub;i++) {
                boolean low=false;
                if (flag() || flag()) ue();
                else low=flag();
                int cpb=low ? 0 : ue(); require(cpb<=31);
                for (int j=0;j<sets;j++) for (int k=0;k<=cpb;k++) { ue(); ue(); flag(); }
            }
        }

        private void picture() {
            require(ue()<=63 && ue()==spsId);
            bits(7);
            require(ue()<=14 && ue()<=14); ue();
            flag(); flag();
            if (flag()) ue();
            ue(); ue(); bits(4);
            boolean tiles=flag(); flag();
            if (tiles) {
                int cols=ue(),rows=ue(); require(cols<=19 && rows<=21);
                if (!flag()) for (int i=0;i<cols+rows;i++) ue();
                flag();
            }
            flag();
            if (flag()) { flag(); if (!flag()) { ue(); ue(); } }
            require(!flag()); // no custom scaling lists
            flag(); ue(); flag();
            require(!flag()); // no PPS extensions
        }
        private boolean flag() { return bits(1)==1; }
        private int bits(int n) {
            require(n<=24 && bit+n<=size*8);
            int value=0;
            for(int i=0;i<n;i++,bit++) value=(value<<1) | ((data[bit>>>3]>>>(7-(bit&7)))&1);
            return value;
        }
        private int ue() {
            int zeros=0;
            while (!flag()) require(++zeros<=23);
            return (1<<zeros)-1+bits(zeros);
        }
    }
}
