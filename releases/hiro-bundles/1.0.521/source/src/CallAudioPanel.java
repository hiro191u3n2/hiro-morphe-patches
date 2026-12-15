package app.zipper.knot;

import static app.zipper.knot.StudioFlags.*;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;

final class CallAudioPanel {
    private final Context ctx;
    private final CallAudioSession session;
    private final CallProfile profile;
    private final LinearLayout body;
    private final SeekBar[] sliders=new SeekBar[3];
    private final TextView[] labels=new TextView[3];
    private final String[] titles={"自分の声（相手に届く音量）","相手の声（自分に聞こえる音量）","この相手だけの受話補正"};
    private static final String[] MODES={"ナチュラル","高音質（推奨）","最高音質","騒音環境向け","カスタム","最大（くっきり）"};
    private static final String[] NOTES={
        "自分の声を軽く整え、相手の声は音割れを抑えます。",
        "双方の雑音を抑え、声質と音量を自動調整します。",
        "声の補正を強め、部屋の残響やマイクの息も抑えます。",
        "雑音の抑制を優先し、小さな音の持ち上げを止めます。",
        "声の補正を個別に設定できます。設定は出力先ごとに保存します。",
        "声の輪郭を強調し、こもりと背景雑音を抑えます。相手の声には16 kHz以上で高音域の推定補完も使います。"
    };
    private final TextView route, status, note, detail, total;
    private final CheckBox clarity, echo;
    private final Switch metrics, bypass, lite;
    private final Spinner presets, strength;
    private final RadioGroup noiseModes;
    private final int[] modeIds = new int[CallProfile.NoiseMode.values().length];
    private final ArrayList<Runnable> bindOptions=new ArrayList<>();
    private AlertDialog dialog;
    private boolean binding;
    private final Runnable render=this::render;
    private final Runnable poll=new Runnable() {
        @Override public void run() {
            if (dialog!=null && dialog.isShowing() && session.alive) {
                session.refresh();
                if (dialog!=null && dialog.isShowing() && session.alive)
                    CallAudioSession.MAIN.postDelayed(this,1000);
            }
        }
    };

    static void add(ViewGroup root, CallAudioSession session) {
        Button open=new Button(root.getContext());
        open.setText("音量・音質");
        open.setAllCaps(false);
        open.setContentDescription("通話の音量・音質を調整");
        root.addView(open,ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        int inset=dp(open.getContext(),12);
        View.OnLayoutChangeListener place=(v,l,t,r,b,ol,ot,or,ob)->{
            open.setTranslationX(Math.max(0,root.getWidth()-open.getWidth()-inset)-open.getLeft());
            open.setTranslationY((int)(root.getHeight()*0.55f)-open.getTop());
        };
        open.addOnLayoutChangeListener(place); root.addOnLayoutChangeListener(place);
        open.setOnClickListener(v->{ if (session.alive && session.updateUi==null) new CallAudioPanel(open,session).show(); });
    }
    private CallAudioPanel(View anchor,CallAudioSession session) {
        this.session=session; profile=session.profile; ctx=anchor.getContext();
        body=new LinearLayout(ctx); body.setOrientation(LinearLayout.VERTICAL);
        int pad=dp(ctx,18); body.setPadding(pad,pad/2,pad,pad/2);
        route=text(body);
        heading(body,"音質モード");
        presets=picker(body,"音質モード",MODES,true);
        note=text(body);
        bypass=control(body,"この通話だけ補正を一時停止",on->profile.bypass=on);
        lite=control(body,"低遅延モード",on->profile.toggle(true,LITE,on));
        text(body).setText("AI雑音除去の動作中は48 kHz / 32 bit floatで声を補正します。低遅延時はAIを休止し、端末の入出力と同じ周波数で補正します。");
        status=text(body);
        metrics=control(body,"通話品質情報を表示",on->profile.metrics=on);
        detail=text(body); detail.setTextIsSelectable(true);
        heading(body,"音量");
        for (int i=0;i<3;i++) {
            if (i==2 && profile.peer==null) continue;
            final int index=i; labels[i]=text(body); SeekBar slider=new SeekBar(ctx); sliders[i]=slider;
            slider.setContentDescription(titles[i]); slider.setMax(18); body.addView(slider);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int v,boolean user){
                    if (!user || binding || !session.alive) return;
                    int db=v-12;
                    if(index==0) profile.tx=db; else if(index==1) profile.rx=db; else profile.trim=db;
                    session.changed();
                }
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){}
            });
        }
        total=text(body);
        Button reset=new Button(ctx); reset.setText("音量を標準（0 dB）に戻す"); body.addView(reset);
        reset.setOnClickListener(v->{if(session.alive){profile.tx=profile.rx=profile.trim=0; session.changed();}});
        heading(body,"声の補正");
        strength=picker(body,"補正の強さ",new String[]{"強さ　弱","強さ　標準","強さ　強","強さ　最大"},false);
        text(body).setText("強さや個別の項目を変えるとカスタムに切り替わります。");
        LinearLayout rx=section("相手の声（受話）");
        option(rx,false,RXAI,"AI雑音除去（RNNoise）");
        common(rx,false);
        option(rx,false,AIR,"高音域の推定補完（試験機能）");
        text(rx).setText("16 kHz以上の受話音に倍音を加えて、明るさを補います。");
        clarity=box(rx,"相手の声を聞き取りやすくする（従来）",profile::fixedClarity);
        text(rx).setText("従来の補正と、受話の自動EQ・こもり軽減は切り替えて使います。");
        LinearLayout tx=section("自分の声（送話）");
        heading(tx,"マイクの雑音抑制");
        noiseModes=new RadioGroup(ctx);tx.addView(noiseModes);
        mode(CallProfile.NoiseMode.RNNOISE, "AI雑音除去（RNNoise）");
        mode(CallProfile.NoiseMode.DEVICE, "端末標準");
        mode(CallProfile.NoiseMode.OFF, "オフ");
        noiseModes.setOnCheckedChangeListener((group,id)->{
            if (binding || !session.alive) return;
            for (CallProfile.NoiseMode candidate : CallProfile.NoiseMode.values()) {
                if (id==modeIds[candidate.ordinal()] && profile.noiseMode!=candidate) {
                    profile.preset=CallProfile.CUSTOM; profile.noiseMode=candidate;
                    session.changed();
                    break;
                }
            }
        });
        option(tx,true,WIND,"風切り音を抑える");
        option(tx,true,BREATH,"息がかかる音を抑える");
        common(tx,true);
        echo=box(body,"スピーカー通話のエコーを抑える",on->profile.echo=on);
        onClosed=()->anchor.removeOnAttachStateChangeListener(detach);
        detach=new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){}
            public void onViewDetachedFromWindow(View v){if(dialog!=null) dialog.dismiss();}
        };
        anchor.addOnAttachStateChangeListener(detach);
    }
    private View.OnAttachStateChangeListener detach;
    private Runnable onClosed;
    private void show() {
        ScrollView scroll=new ScrollView(ctx); scroll.addView(body);
        dialog=new AlertDialog.Builder(ctx).setTitle("通話の音量・音質").setView(scroll)
                .setPositiveButton("閉じる",null).create();
        dialog.setOnDismissListener(d->{
            if(session.updateUi==render)session.updateUi=null;
            CallAudioSession.MAIN.removeCallbacks(poll); onClosed.run(); dialog=null;
        });
        session.updateUi=render; render(); dialog.show(); poll.run();
    }
    private TextView text(LinearLayout parent) {
        TextView v=new TextView(ctx);v.setTextSize(14);v.setPadding(0,dp(ctx,4),0,dp(ctx,4));parent.addView(v);return v;
    }
    private void heading(LinearLayout parent,String value) {
        TextView h=text(parent);h.setTextSize(16);h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0,dp(ctx,12),0,dp(ctx,2));h.setText(value);
    }
    private Spinner picker(LinearLayout parent,String title,String[] choices,boolean isMode) {
        Spinner spinner=new Spinner(ctx,Spinner.MODE_DROPDOWN);
        spinner.setContentDescription(title);spinner.setMinimumHeight(dp(ctx,48));spinner.setSaveEnabled(false);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(ctx,android.R.layout.simple_spinner_item,choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(isMode?profile.preset:profile.strength-1,false);
        parent.addView(spinner,ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> view){}
            public void onItemSelected(AdapterView<?> view,View row,int index,long id) {
                if (binding || dialog==null || !session.alive || index!=spinner.getSelectedItemPosition()) return;
                if (index==(isMode?profile.preset:profile.strength-1)) return;
                if (isMode) profile.choose(index);
                else {profile.preset=CallProfile.CUSTOM;profile.strength=index+1;}
                session.changed();
            }
        });
        return spinner;
    }
    private LinearLayout section(String title) {
        Button b=new Button(ctx);body.addView(b);
        LinearLayout parent=new LinearLayout(ctx);parent.setOrientation(LinearLayout.VERTICAL);
        parent.setVisibility(View.GONE);body.addView(parent);
        b.setText(title+" を開く");
        b.setOnClickListener(v->{
            boolean expand=parent.getVisibility()!=View.VISIBLE;
            parent.setVisibility(expand?View.VISIBLE:View.GONE);
            b.setText(title+(expand?" を閉じる":" を開く"));
        });
        return parent;
    }
    private void mode(CallProfile.NoiseMode mode,String title) {
        RadioButton b=new RadioButton(ctx);int id=View.generateViewId();
        b.setId(id);b.setText(title);b.setMinHeight(dp(ctx,44));
        modeIds[mode.ordinal()]=id;noiseModes.addView(b);
    }
    private interface Change {void set(boolean on);}
    private <T extends CompoundButton> T bind(T b,LinearLayout parent,String title,Change change) {
        b.setText(title);b.setMinHeight(dp(ctx,48));parent.addView(b,ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        b.setOnCheckedChangeListener((v,on)->{
            if(binding || !session.alive)return;
            change.set(on); session.changed();
        });
        return b;
    }
    private Switch control(LinearLayout parent,String title,Change change) {
        Switch b=new Switch(ctx);b.setShowText(false);b.setSwitchPadding(dp(ctx,8));
        return bind(b,parent,title,change);
    }
    private CheckBox box(LinearLayout parent,String title,Change change) {
        return bind(new CheckBox(ctx),parent,title,change);
    }
    private void common(LinearLayout parent,boolean tx) {
        option(parent,tx,AUTO_EQ,"声質に合わせて自動EQ");
        option(parent,tx,MUD,"こもりを軽減");
        option(parent,tx,LEVEL,tx?"マイク音量を自動調整":"小声と大声の音量差を緩和");
        option(parent,tx,SIBILANCE,"サ行の耳に刺さる音を軽減");
        option(parent,tx,PEAK,"急な大音量による音割れを抑制");
        option(parent,tx,ROOM,"部屋の残響を軽減");
        option(parent,tx,NATURAL,"声の自然さを維持");
        option(parent,tx,EDGES,"話し始めと語尾を保護");
        option(parent,tx,ENV,"AIの強さを周囲の音に合わせる");
    }
    private void option(LinearLayout parent,boolean tx,int bit,String label) {
        Switch b=control(parent,label,on->profile.toggle(tx,bit,on));
        b.setContentDescription((tx?"送話　":"受話　")+label);
        bindOptions.add(()->{
            b.setChecked(((tx?profile.txFlags:profile.rxFlags)&bit)!=0);
            if(bit==RXAI) b.setEnabled(!profile.lite());
            if(bit==ENV) {
                b.setEnabled(!profile.lite() && (tx?profile.noiseMode==CallProfile.NoiseMode.RNNOISE:(profile.rxFlags&RXAI)!=0));
            }
            if (bit==AIR) b.setEnabled(session.playback==null || session.playback.sampleRate>=16000);
        });
    }
    private void render(){
        if(!session.alive){if(dialog!=null)dialog.dismiss(); return;}
        binding=true;
        try {
            route.setText("使用中の出力先　"+profile.routeName);
            if(presets.getSelectedItemPosition()!=profile.preset)presets.setSelection(profile.preset,false);
            if(strength.getSelectedItemPosition()!=profile.strength-1)strength.setSelection(profile.strength-1,false);
            note.setText(NOTES[profile.preset]);lite.setChecked(profile.lite());
            bypass.setChecked(profile.bypass);metrics.setChecked(profile.metrics);
            for(int i=0;i<3;i++) if(sliders[i]!=null){
                int db=i==0?profile.tx:i==1?profile.rx:profile.trim;
                labels[i].setText(titles[i]+"　"+(db>0?"+":"")+db+" dB");
                sliders[i].setProgress(db+12);
            }
            total.setText("受話補正の合計　"+(profile.bypass?0:VoicePcm.bound(profile.rx+profile.trim))+" dB");
            noiseModes.check(modeIds[profile.noiseMode.ordinal()]);
            noiseModes.findViewById(modeIds[CallProfile.NoiseMode.RNNOISE.ordinal()]).setEnabled(!profile.lite());
            clarity.setChecked(profile.clarity);echo.setChecked(profile.echo);echo.setEnabled(profile.speaker);
            for(Runnable apply:bindOptions) apply.run();
            VoiceEndpoint m=session.mic,p=session.playback;
            String cancel=!profile.speaker?"スピーカー時のみ":!profile.tuning.cancel?"オフ":session.hardwareEcho?"有効":m==null?"待機中":"端末補正非対応";
            String a=m!=null && m.used?"送話中":"送話待機中", b=p!=null && p.used?"受話中":"受話待機中";
            status.setText(session.unavailable?"この通話の音声経路は補正非対応":profile.bypass?"音量・音質の補正を一時停止中":a+" ／ "+b);
            detail.setVisibility(profile.metrics?View.VISIBLE:View.GONE);
            if(profile.metrics) detail.setText("送話　"+(m==null?"待機中":m.describe())+
                    "\n受話　"+(p==null?"待機中":p.describe())+
                    "\n端末の雑音抑制　"+(session.hardwareNoise?"有効":"未使用")+
                    "\nエコー対策　"+cancel+"\n内部補正は端末内の計算精度です。LINEの通信音質は変わりません。処理時間には通信の遅延やAIの待ち時間を含みません。");
        } finally { binding=false; }
    }
    private static int dp(Context c,int n){return (int)(n*c.getResources().getDisplayMetrics().density+0.5f);}
}
