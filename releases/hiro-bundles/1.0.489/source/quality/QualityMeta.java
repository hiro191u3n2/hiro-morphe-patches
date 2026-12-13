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
    public final int width, height;
    private final String reason;
    private final int standard, transfer, range;

    private QualityMeta(int w, int h, int s, int t, int r, String why) {
        width=w; height=h; standard=s; transfer=t; range=r; reason=why;
    }

    public boolean eligible() { return reason == null; }

    public String summary() {
        String space=standard==1 ? "BT.709" : standard==2 || standard==4 ? "BT.601"
                : standard==6 ? "BT.2020" : "色規格不明";
        String curve=transfer==3 ? "SDR" : transfer==6 ? "PQ" : transfer==7 ? "HLG"
                : transfer==1 ? "リニア" : "伝達特性不明";
        String levels=range==1 ? "フル" : range==2 ? "リミテッド" : "レンジ不明";
        return space+" / "+curve+" / "+levels+"\n"+(eligible() ? "補正対象（AVC 8bit）" : "対象外（"+reason+"）");
    }

    static String path(Uri uri) {
        if (uri==null || !uri.isHierarchical() || uri.getQuery()!=null || uri.getFragment()!=null) return null;
        String scheme=uri.getScheme(), authority=uri.getAuthority(), path=uri.getPath();
        if ((scheme!=null && !"file".equalsIgnoreCase(scheme)) || (authority!=null && !authority.isEmpty())
                || path==null || !path.startsWith("/") || path.startsWith("//") || path.indexOf(0)>=0) return null;
        return path;
    }

    // Only local MediaStore video item URIs. Never follow arbitrary content providers.
    static boolean media(Uri uri) {
        if (uri==null || !"content".equals(uri.getScheme()) || !"media".equals(uri.getEncodedAuthority())
                || uri.getEncodedQuery()!=null || uri.getEncodedFragment()!=null) return false;
        String path=uri.getEncodedPath();
        return path!=null && path.matches("/(external|external_primary|internal|[A-Fa-f0-9]{4}-[A-Fa-f0-9]{4})/video/media/[0-9]{1,19}");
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
            if (clear && "video/avc".equals(chosen.getString(MediaFormat.KEY_MIME))) {
                ex.selectTrack(video);
                int flags=ex.getSampleFlags();
                clear=ex.getSampleTrackIndex()==video && flags>=0 && (flags & MediaExtractor.SAMPLE_FLAG_ENCRYPTED)==0
                        && !ex.getSampleCryptoInfo(new MediaCodec.CryptoInfo());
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

    private static int agree(int a,int b) {
        return a==0 ? b : b==0 || a==b ? a : -1;
    }

    private static boolean hasExtraMetadata(MediaFormat f) {
        for (String key : f.getKeys()) {
            String k=key.toLowerCase(Locale.ROOT);
            if (k.contains("hdr") || k.contains("dolby") || k.contains("dovi") || k.contains("mastering")
                    || k.contains("icc-profile") || k.startsWith("csd-") && !k.equals("csd-0") && !k.equals("csd-1"))
                return true;
            if ((k.contains("bit-depth") || k.contains("bitdepth")) && f.getInteger(key)!=8) return true;
            if (k.contains("interlac") && f.getInteger(key)!=0) return true;
        }
        int format=integer(f,"color-format",19);
        return format!=19 && format!=20 && format!=21 && format!=39 && format!=0x7f420888;
    }

    /** Also used by tests with a synthetic MediaFormat and real encoder configuration blocks. */
    static QualityMeta inspect(MediaFormat f,boolean clear) {
        try {
            int w=f.getInteger("width"), h=f.getInteger("height");
            if (w<=0 || h<=0 || w>65535 || h>65535) return null;
            int s=integer(f,"color-standard",0), t=integer(f,"color-transfer",0), r=integer(f,"color-range",0);
            int sarW=integer(f,"sar-width",0), sarH=integer(f,"sar-height",0);
            String why=null;
            if (!clear || sensitive(f)) why="保護情報・判定不可";
            else if (!"video/avc".equals(f.getString("mime"))) why="AVC以外";
            else if (w>1920 || h>1080 || (w&1)!=0 || (h&1)!=0) why="サイズ";
            else if (integer(f,"rotation-degrees",0)!=0 || sarW!=sarH || sarW<0
                    || integer(f,"crop-left",0)!=0 || integer(f,"crop-top",0)!=0
                    || integer(f,"crop-right",w-1)!=w-1 || integer(f,"crop-bottom",h-1)!=h-1
                    || integer(f,"display-width",w)!=w || integer(f,"display-height",h)!=h) why="回転・縦横比";
            else if (s==6 || t==6 || t==7 || hasExtraMetadata(f)) why="映像形式";
            else {
                try {
                    Sps a=new Sps(f.getByteBuffer("csd-0"));
                    s=agree(s,a.standard);
                    t=agree(t,a.transfer);
                    r=agree(r,a.range);
                    if (a.width!=w || a.height!=h || !a.acceptsProfile(integer(f,"profile",0))
                            || (!a.square && sarW==0) || !a.acceptsCsd(f)) why="映像情報不一致";
                    else if (s!=1 || t!=3 || (r!=1 && r!=2)) why="BT.709 SDR以外・不明";
                } catch (RuntimeException bad) {
                    why="AVC情報・走査方式";
                }
            }
            return new QualityMeta(w,h,s,t,r,why);
        } catch (RuntimeException bad) { return null; }
    }

    /** Bounded H.264 SPS parser. Reject unsupported syntax, multiple SPS, interlaced or ambiguous streams. */
    private static final class Sps {
        private final byte[] data;
        private int size,bit,profile,constraints,level,width,height,standard,transfer,range;
        private boolean square;
        private static void require(boolean valid) { if (!valid) throw new IllegalArgumentException(); }

        Sps(ByteBuffer config) {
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
            require(columns<=120 && rows<=68 && flag()); // frame_mbs_only_flag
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
            require(flag());
            while ((bit&7)!=0) require(!flag());
            require(bit==size*8);
        }

        boolean acceptsProfile(int p) {
            return p==0 || (profile==66 && (p==1 || p==65536)) || (profile==77 && p==2)
                    || (profile==100 && (p==8 || p==524288));
        }
        private boolean acceptsCsd(MediaFormat f) {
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
        private void vui() {
            if (flag()) {
                int idc=bits(8);
                if (idc==255) {
                    int a=bits(16), b=bits(16);
                    require(a>0 && a==b);
                    square=true;
                } else {
                    require(idc==0 || idc==1); square=idc==1;
                }
            }
            if (flag()) flag();
            if (flag()) {
                bits(3);
                range=flag() ? 1 : 2;
                if (flag()) {
                    int primaries=bits(8), curve=bits(8), matrix=bits(8);
                    if (primaries==1 && matrix==1) standard=1;
                    else if (primaries==5 && (matrix==5 || matrix==6)) standard=2;
                    else if (primaries==6 && (matrix==5 || matrix==6)) standard=4;
                    else if (primaries==9 && (matrix==9 || matrix==10)) standard=6;
                    else if (primaries!=2 || matrix!=2) standard=-1;
                    transfer=curve==1 || curve==6 ? 3 : curve==16 ? 6 : curve==18 ? 7 : curve==2 ? 0 : -1;
                }
            }
            if (flag()) { ue(); ue(); }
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
