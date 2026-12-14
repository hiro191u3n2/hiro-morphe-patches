package app.hiro.mxplay.patches;

import app.morphe.patcher.patch.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.builder.*;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import java.util.*;
import java.io.*;
import java.util.function.Supplier;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/** One independently embedded extension per selection. No app classes are loaded by the provider. */
public final class MxPlaybackPatch implements Function1<BytecodePatchContext,Unit>, Supplier<Iterable<Supplier<InputStream>>> {
    static final String F = "Lcom/mxtech/media/FFPlayer;";
    static final String B = "Lcom/mxtech/media/b;";
    static final String A = "Lcom/mxtech/videoplayer/ActivityScreen;";
    static final String R = "Lapp/hiro/mxplay/";
    static final String H = "Landroid/os/Handler;";
    static final String M = "Landroid/os/Message;";
    static final String U = "Landroid/net/Uri;";
    static final String S = "Ljava/lang/String;";
    static final String LOG = "Landroid/util/Log;";
    private final String type, bytes;
    private MxPlaybackPatch(String t, String b) { type=t; bytes=b; }
    public static final BytecodePatch FRAMES = make("DisplayRate", Payload.FRAMES,
        "HW+の表示を動画のfpsに合わせる（S26 Ultra）",
        "Galaxy S26 UltraのHW+再生中に映像のfpsと再生速度をAndroidへ通知します。再生開始時に準備が間に合わない場合も再確認します。実際のHzは端末が決定します。停止時は指定を解除します。");
    public static final BytecodePatch SEEK = make("Seek", Payload.SEEK,
        "HW+の連続シークを軽量化（S26 Ultra）",
        "Galaxy S26 UltraでHW+のプレビューが処理中のときだけ、連続操作の途中の移動要求をまとめます。指を離したときは小さな移動も確定処理に渡します。実際の移動先は高速シーク設定にも左右されます。");
    public static final BytecodePatch OPEN = make("OpenVideo", Payload.OPEN,
        "動画の再生開始と先読み表示を軽量化",
        "デコーダー初期化時のコピー、不要な空き容量照会と補助再生を含む再生位置のログ処理を減らします。先読みの進捗表示は最新の通知を優先し、映像のバッファ容量や画質は維持します。");

    public static final BytecodePatch OVERLAY = make("Overlay", Payload.OVERLAY,
        "字幕とシーク時刻の表示を軽量化",
        "字幕トラックがないときの通常更新を省き、シーク中は時刻と移動量が同じ間の表示処理を減らします。");
    public static final BytecodePatch PERF = make("PerfInfo", Payload.PERF,
        "再生中のプロパティに再生診断を追加",
        "再生中のプロパティ末尾にデコーダー、公称fps、速度換算の目標fps、画面Hzとシークの要求・完了・応答時間を表示します。画面Hzは実際に描画されたfpsとは異なります。");

    public static final BytecodePatch PICTURE = make("Quality", Payload.PICTURE,
        "HW+の画質設定とGPU輪郭補正（S26 Ultra）",
        "「HW+」→「画質設定」で標準・強・最大を切り替え、左右比較で左に元映像、右に補正後の映像を表示します。「適用して閉じる」で補正を続けます。直接出力中の対応SDR動画は「左右比較を開始」で補正に切り替えられます。「強」（初期値）と「最大」は、対応動画を1.25倍以上に拡大するときに圧縮映像を学習したAI超解像と最大5枚の複数フレーム超解像を使います。等倍からぼけ補正で細線や曲線などの細部を強調し、斜めの輪郭を滑らかにします。低解像度動画では、髪のような細い線や微細な模様の向きと間隔に合わせて、小さな文字や細かな模様のぼけを抑えます。軽量処理や等倍でも低コントラストの細線とざらつきを区別して補正します。複数フレーム超解像では動きの変化に合わせて位置を探し直し、斜めの動きでちらつきを抑えます。フレーム補間では小数画素単位で動きを追い、繰り返し模様の誤った重なりを抑えます。負荷に応じて「輪郭のみ」の補正に切り替えます。顔検出時は目元や髪の周辺も調整します。標準では従来の補正を使います。「強」「最大」や左右比較中でも120fps補間を選べます。対応画面で「120 fps」を選ぶと、超解像を優先しながら負荷に応じて120→60fpsへ下げ、安定後に120fpsへ自動復帰します。入力が約60fps以上の場合は60fps補間を挟みません。10分以内の対応動画をMovies/Hiroに別のMP4で保存できます（試験版）。4K UHDのシャープネス補正、縦MP4など回転情報付きの縦動画、補正状態の表示に対応します。負荷に応じて動き検出を3段階で調整し、補間の自動復帰を試みます。温度制限が中程度なら補間を軽量化し、高温時は休止します。低画質補正は短辺720・長辺1920ピクセル以下のSDR動画で自動調整し、最大3倍の拡大と補間中のノイズ低減に対応します。720pなどのAVC（H.264）で、色規格未指定の動画や複数の形式の設定情報に対応します。端末内のH.264・HEVC Main・VP8・VP9プロファイル0（8bit SDR、BT.709・BT.601など）が対象です。HEVC Main10のBT.2020／HLG（リミテッド）を10bitで補正する試験機能を追加しました。HLG出力非対応時やPQ・保護動画、過負荷時は直接出力します。");
    public static final BytecodePatch FIT = make("QualityFit", Payload.FIT,
        "HW+の画面フィットとズームのずれを抑える（S26 Ultra）",
        "動画と字幕の表示寸法を最も近い画素に合わせます。新しい拡大率が反映された後に古い変更が割り込むのを防ぎます。");
    public static final BytecodePatch RGB = make("QualityRgb", Payload.RGB,
        "未設定のRGB出力を32ビットにする（S26 Ultra）",
        "カラーフォーマット未設定時のRGB出力にRGBX 8888を指定します。保存済み設定を優先し、デコーダーが独自に決める出力形式は維持します。");

    private static final class Stream implements Supplier<InputStream> {
        final String payload;
        Stream(String p) { payload=p; }
        @Override public InputStream get() { return new ByteArrayInputStream(Base64.getDecoder().decode(payload)); }
    }
    @Override public Iterable<Supplier<InputStream>> get() { return Collections.singletonList(new Stream(bytes)); }

    private static BytecodePatch make(String name, String data, String label, String text) {
        Compatibility app = new Compatibility("com.mxtech.videoplayer.pro","MX Player Pro",null,null,(Integer)null,null,
            Collections.singletonList(new AppTarget("1.93.4",null,false,21,null)),FormFactor.MOBILE);
        MxPlaybackPatch patch = new MxPlaybackPatch(name, data);
        return new BytecodePatch(label, text, !name.equals("PerfInfo"), Collections.singletonList(app), Collections.emptySet(),
            Collections.emptySet(), Collections.singletonList(patch), patch, null, null, null);
    }
    static void check(boolean ok, String desc) {
        if (!ok) throw new IllegalStateException("Unexpected MX 1.93.4 code: "+desc);
    }
    static MutableMethodImplementation body(BytecodePatchContext ctx,String owner,String sig) {
        for (MutableMethod m : ctx.mutableClassDefBy(owner).getMethods()) {
            StringBuilder x = new StringBuilder(m.getName()).append("(");
            for (CharSequence t:m.getParameterTypes()) x.append(t);
            if (sig.equals(x.append(")").append(m.getReturnType()).toString()) && m.getImplementation()!=null)
                return m.getImplementation();
        }
        throw new IllegalStateException(owner+" missing "+sig);
    }
    static String ref(Instruction i) {
        return i instanceof ReferenceInstruction ? ((ReferenceInstruction)i).getReference().toString() : "";
    }
    static int unique(MutableMethodImplementation m, String key) {
        int found=-1, n=0;
        for (Instruction i : m.getInstructions()) {
            if (key.equals(ref(i))) { check(found<0,"multiple "+key); found=n; }
            n++;
        }
        check(found>=0,"missing "+key);
        return found;
    }
    static BuilderInstruction35c call(String owner,String name,String ret,int a,int b,String... params) {
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC,params.length,a,b,0,0,0,
            new ImmutableMethodReference(owner,name,Arrays.asList(params),ret));
    }
    static void redirect(MutableMethodImplementation m,String key,String ext,String name,String ret,String one,String two) {
        int k=unique(m,key);
        Instruction ins=m.getInstructions().get(k);
        check(ins.getOpcode()==Opcode.INVOKE_VIRTUAL && ins instanceof Instruction35c,key);
        Instruction35c old=(Instruction35c)ins;
        check(old.getRegisterCount()==2,key);
        m.replaceInstruction(k,call(ext,name,ret,old.getRegisterC(),old.getRegisterD(),one,two));
    }
    static void logGuard(BytecodePatchContext ctx,String sig,String expected,String field) {
        MutableMethodImplementation m=body(ctx,B,sig);
        List<BuilderInstruction> op=m.getInstructions();
        int tag=unique(m,"MX.Player.Joint");
        check(ref(op.get(0)).equals("Ljava/lang/StringBuilder;") && ref(op.get(1)).equals(expected)
            && ref(op.get(tag+1)).equals(LOG+"->v("+S+S+")I") && ref(op.get(tag+2)).equals(B+"->"+field)
            && ((OneRegisterInstruction)op.get(tag+2)).getRegisterA()==0,"logging "+sig);
        Label target=m.newLabelForIndex(tag+2);
        m.addInstruction(0,new BuilderInstruction21c(Opcode.CONST_STRING,0,new ImmutableStringReference("MX.Player.Joint")));
        m.addInstruction(1,new BuilderInstruction11n(Opcode.CONST_4,1,2));
        m.addInstruction(2,call(LOG,"isLoggable","Z",0,1,S,"I"));
        m.addInstruction(3,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        m.addInstruction(4,new BuilderInstruction21t(Opcode.IF_EQZ,0,target));
    }
    // b.j0's two conditional starts read the clocks of up to three players
    // just to construct a verbose message. v1 holds the tag across both blocks.
    static void auxiliaryStart(BytecodePatchContext ctx,String msg,String field) {
        MutableMethodImplementation m=body(ctx,B,"j0()V");
        List<BuilderInstruction> ops=m.getInstructions();
        int from=unique(m,msg)-1, tag=unique(m,"MX.Player.Joint");
        int next=from;
        while (next<ops.size() && !ref(ops.get(next)).equals(LOG+"->v("+S+S+")I")) next++;
        check(m.getRegisterCount()==7 && tag<from && ((OneRegisterInstruction)ops.get(tag)).getRegisterA()==1 &&
            ops.get(from-1).getOpcode()==Opcode.IF_EQZ && ops.get(from).getOpcode()==Opcode.NEW_INSTANCE &&
            ((OneRegisterInstruction)ops.get(from)).getRegisterA()==0 && next==from+(field.equals("k")?29:27) &&
            ref(ops.get(next+1)).equals(B+"->"+field+":"+F) &&
            ((TwoRegisterInstruction)ops.get(next+1)).getRegisterA()==0 &&
            ref(ops.get(next+2)).equals(F+"->start()V"),msg);
        Label begin=m.newLabelForIndex(next+1);
        m.addInstruction(from,new BuilderInstruction11n(Opcode.CONST_4,0,2));
        m.addInstruction(from+1,call(LOG,"isLoggable","Z",1,0,S,"I"));
        m.addInstruction(from+2,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        m.addInstruction(from+3,new BuilderInstruction21t(Opcode.IF_EQZ,0,begin));
    }
    static void openHooks(BytecodePatchContext ctx,String ext) {
        MutableMethodImplementation init=body(ctx,F,"<clinit>()V");
        int k=unique(init,"LI70;->values()[LI70;");
        List<BuilderInstruction> ops=init.getInstructions();
        check(ops.get(k).getOpcode()==Opcode.INVOKE_STATIC && ops.get(k+1).getOpcode()==Opcode.MOVE_RESULT_OBJECT
            && ((OneRegisterInstruction)ops.get(k+1)).getRegisterA()==0 && ops.get(k+2).getOpcode()==Opcode.ARRAY_LENGTH
            && ((TwoRegisterInstruction)ops.get(k+2)).getRegisterB()==0,"OMX read-only scan");
        boolean exists=false;
        for (com.android.tools.smali.dexlib2.iface.Field fld : ctx.classDefBy("LI70;").getStaticFields())
            if ("H".equals(fld.getName()) && "[LI70;".equals(fld.getType()) && (fld.getAccessFlags()&25)==25) exists=true;
        check(exists,"OMX array");
        init.replaceInstruction(k,new BuilderInstruction21c(Opcode.SGET_OBJECT,0,new ImmutableFieldReference("LI70;","H","[LI70;")));
        init.removeInstruction(k+1);
        CodecHooks.apply(init,ext);

        MutableMethodImplementation m=body(ctx,F,"b0("+U+")Ljava/util/TreeMap;");
        ops=m.getInstructions();
        int stop=unique(m,"Ljava/util/TreeMap;");
        int start=unique(m,"Landroid/os/StatFs;->getAvailableBlocksLong()J")+5;
        check(m.getRegisterCount()==7 && ref(ops.get(0)).equals("Landroid/os/StatFs;")
          && ops.get(start).getOpcode()==Opcode.IF_LEZ && ref(ops.get(start+1)).equals(U+"->getScheme()"+S)
          && ops.get(stop).getOpcode()==Opcode.NEW_INSTANCE && ops.get(stop-1).getOpcode()==Opcode.IF_EQZ,"cache flow");
        for(String marker:new String[]{"http","https","mp4","mkv","m3u8","mpd"}) {
            int idx=unique(m,marker); check(idx>start && idx<stop,marker);
        }
        check(unique(m,"419430400")>stop,"capacity");
        Label noCache=((BuilderInstruction21t)ops.get(start)).getTarget();
        // Move the exact network-only eligibility test ahead of StatFs.
        for(int n=stop-1;n>start;n--)m.removeInstruction(n);
        m.addInstruction(0,call(ext,"eligible","Z",6,0,U));
        m.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
        m.addInstruction(2,new BuilderInstruction21t(Opcode.IF_EQZ,0,noCache));
        redirect(body(ctx,F,"postEvent(IIILjava/lang/Object;)V"),H+"->sendMessage("+M+")Z",ext,"post","Z",H,M);
        auxiliaryStart(ctx,"Start [ex]. 1=","E");
        auxiliaryStart(ctx,"Start [2]. 1=","k");
        logGuard(ctx,"i0()V","Start [1]. 1=","e:Lcom/mxtech/media/a;");
        logGuard(ctx,"Z()V","Pause [1]. 1=","e:Lcom/mxtech/media/a;");
        logGuard(ctx,"a0()V","Pause [2]. 1=","k:"+F);
        logGuard(ctx,"d0()V","Pause [ex]. 1=","E:"+F);
    }
    @Override public Unit invoke(BytecodePatchContext ctx) {
        check("com.mxtech.videoplayer.pro".equals(ctx.getPackageMetadata().getPackageName())
           && "1.93.4".equals(ctx.getPackageMetadata().getVersionName())
           && "2001002584".equals(ctx.getPackageMetadata().getVersionCode()),"package/version");
        String ext=R+type+";";
        if (type.equals("DisplayRate")) DisplayHooks.apply(ctx,ext);
        else if (type.equals("Seek")) SeekHooks.apply(ctx,ext);
        else if (type.equals("Overlay")) OverlayHooks.apply(ctx,ext);
        else if (type.equals("PerfInfo")) PerfHooks.apply(ctx,ext);
        else if (type.equals("Quality")) QualityHooks.apply(ctx,ext);
        else if (type.equals("QualityFit")) FitHooks.apply(ctx,ext);
        else if (type.equals("QualityRgb")) RgbHooks.apply(ctx,ext);
        else openHooks(ctx,ext);
        return Unit.INSTANCE;
    }
}
