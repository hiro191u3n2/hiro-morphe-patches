package app.zipper.knot;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

final class CallAudioPanel {
    private final Context ctx;
    private final CallAudioSession session;
    private final CallProfile profile;
    private final LinearLayout body;
    private final SeekBar[] sliders=new SeekBar[3];
    private final TextView[] labels=new TextView[3];
    private final String[] titles={"自分の声（相手に届く音量）","相手の声（自分に聞こえる音量）","この相手だけの受話補正"};
    private final TextView route, status;
    private final CheckBox clarity, echo;
    private final RadioGroup noiseModes;
    private final int[] modeIds = new int[CallProfile.NoiseMode.values().length];
    private AlertDialog dialog;
    private boolean binding;
    private final Runnable render=this::render;
    private final Runnable poll=new Runnable() {
        @Override public void run() {
            if (dialog!=null && dialog.isShowing() && session.alive) {
                session.refresh();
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
        open.setOnClickListener(v->{ if (session.alive) new CallAudioPanel(open,session).show(); });
    }
    private CallAudioPanel(View anchor,CallAudioSession session) {
        this.session=session; profile=session.profile; ctx=anchor.getContext();
        body=new LinearLayout(ctx); body.setOrientation(LinearLayout.VERTICAL);
        int pad=dp(ctx,18); body.setPadding(pad,pad/2,pad,pad/2);
        route=text();
        for (int i=0;i<3;i++) {
            if (i==2 && profile.peer==null) continue;
            final int index=i; labels[i]=text(); SeekBar slider=new SeekBar(ctx); sliders[i]=slider;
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
        text().setText("マイクの雑音抑制（相手に届く声）");
        noiseModes=new RadioGroup(ctx);
        body.addView(noiseModes);
        mode(CallProfile.NoiseMode.RNNOISE, "RNNoise（推奨）");
        mode(CallProfile.NoiseMode.DEVICE, "端末標準");
        mode(CallProfile.NoiseMode.OFF, "オフ");
        noiseModes.setOnCheckedChangeListener((group, id) -> {
            if (binding || !session.alive) return;
            for (CallProfile.NoiseMode candidate : CallProfile.NoiseMode.values()) {
                if (id == modeIds[candidate.ordinal()]) {
                    profile.noiseMode=candidate;
                    session.changed();
                    break;
                }
            }
        });
        clarity=box("相手の声を聞き取りやすくする",1);
        echo=box("スピーカー通話のエコーを抑える",2);
        status=text();
        Button reset=new Button(ctx); reset.setText("音量を標準（0 dB）に戻す"); body.addView(reset);
        reset.setOnClickListener(v->{profile.tx=profile.rx=profile.trim=0; session.changed();});
        // Remove the short-lived panel listener after dismiss, including configuration changes.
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
        session.updateUi=render; dialog.show(); poll.run();
    }
    private TextView text(){ TextView v=new TextView(ctx); body.addView(v); return v; }
    private void mode(CallProfile.NoiseMode mode, String title) {
        RadioButton button=new RadioButton(ctx);
        int id=View.generateViewId();
        button.setId(id);
        button.setText(title);
        modeIds[mode.ordinal()]=id;
        noiseModes.addView(button);
    }
    private CheckBox box(String label,int index){
        CheckBox v=new CheckBox(ctx); v.setText(label); body.addView(v);
        v.setOnCheckedChangeListener((b,on)->{
            if(binding || !session.alive)return;
            if(index==1)profile.clarity=on; else profile.echo=on;
            session.changed();
        }); return v;
    }
    private void render(){
        if(!session.alive){if(dialog!=null)dialog.dismiss(); return;}
        binding=true;
        try {
            route.setText("使用中の出力先　"+profile.routeName);
            for(int i=0;i<3;i++) if(sliders[i]!=null){
                int db=i==0?profile.tx:i==1?profile.rx:profile.trim;
                labels[i].setText(titles[i]+"　"+(db>0?"+":"")+db+" dB");
                sliders[i].setProgress(db+12);
            }
            noiseModes.check(modeIds[profile.noiseMode.ordinal()]); clarity.setChecked(profile.clarity);
            echo.setChecked(profile.echo); echo.setEnabled(profile.speaker);
            VoiceEndpoint m=session.mic,p=session.playback;
            String a=m!=null && m.used?"送話中":"送話経路を待機中";
            String b=p!=null && p.used?"受話中":"受話経路を待機中";
            String effect;
            if (profile.noiseMode==CallProfile.NoiseMode.OFF) effect="オフ";
            else if (m==null || !m.used) effect="送話経路を待機中";
            else if (profile.noiseMode==CallProfile.NoiseMode.RNNOISE && m.supportsNeural())
                effect=m.neuralActive?"RNNoise 動作中":"RNNoise 準備中";
            else effect=session.hardwareNoise?"端末の雑音抑制":"小さい環境音を抑制";
            if (profile.noiseMode==CallProfile.NoiseMode.RNNOISE && m!=null && !m.supportsNeural())
                effect+="（RNNoise非対応経路）";
            String cancel=!profile.speaker?"スピーカー時のみ":!profile.echo?"オフ":session.hardwareEcho?"有効":m==null?"待機中":"この入力経路は端末補正非対応";
            status.setText((session.unavailable?"この通話の音声経路は補正非対応":a+" ／ "+b)+"\nマイク　"+effect+"\nエコー対策　"+cancel+"\n受話補正の合計　"+VoicePcm.bound(profile.rx+profile.trim)+" dB");
        } finally { binding=false; }
    }
    private static int dp(Context c,int n){return (int)(n*c.getResources().getDisplayMetrics().density+0.5f);}
}
