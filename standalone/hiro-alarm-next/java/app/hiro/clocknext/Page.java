package app.hiro.clocknext;
import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

abstract class Page extends Activity {
    static final int WHITE=0xfff1f5f5,GRAY=0xffb7c1c2,MINT=0xff00d9b2,DARK=0xff191f21;
    private static java.lang.ref.WeakReference<Page> resumed=new java.lang.ref.WeakReference<>(null);
    LinearLayout body;
    static Page foreground(){
        Page page=resumed.get();
        return page!=null && !page.isFinishing() && !page.isDestroyed() && page.hasWindowFocus()?page:null;
    }
    @Override protected void onResume(){super.onResume();
        if(!(this instanceof RingActivity))Reconcile.onOpen(this);
        resumed=new java.lang.ref.WeakReference<>(this);}
    @Override protected void onPause(){if(resumed.get()==this)resumed.clear();super.onPause();}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void page(String title){page(title,null);}
    void page(String title,View footer){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(22),dp(20),dp(24));scroll.addView(body);
        View content=scroll;
        if(footer!=null){
            LinearLayout column=new LinearLayout(this);column.setOrientation(LinearLayout.VERTICAL);
            column.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            column.addView(footer,-1,-2);content=column;
        }
        setContentView(content);
        content.setOnApplyWindowInsetsListener((v,in)->{
            android.graphics.Insets e=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(e.left,e.top,e.right,e.bottom);return in;
        });content.requestApplyInsets();
        TextView h=label(title,28,WHITE);h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        body.addView(h);space(15);
    }
    TextView label(String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);return v;
    }
    void space(int height){Space s=new Space(this);body.addView(s,-1,dp(height));}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    Button button(String text,boolean primary,Runnable r){
        Button b=actionButton(text,primary,r);body.addView(b,-1,-2);return b;
    }
    Button actionButton(String text,boolean primary,Runnable r){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(16);
        b.setTextColor(primary?0xff052420:WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?MINT:DARK));
        b.setMinHeight(dp(50));b.setOnClickListener(v->r.run());return b;
    }
    NumberPicker timeWheel(String label,int max,int value,int textSizeSp){
        NumberPicker wheel=new NumberPicker(this);
        wheel.setMinValue(0);wheel.setMaxValue(max);wheel.setWrapSelectorWheel(true);
        wheel.setFormatter(n->String.format(java.util.Locale.ROOT,"%02d",n));
        wheel.setValue(value);wheel.setContentDescription(label);
        float size=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,textSizeSp,getResources().getDisplayMetrics());
        wheel.setTextSize(size);wheel.setTextColor(WHITE);return wheel;
    }
    Switch vibrationSwitch(boolean checked){
        Switch toggle=new Switch(this);
        toggle.setText("バイブレーション");
        toggle.setTextColor(WHITE);
        toggle.setMinHeight(dp(48));
        toggle.setChecked(checked);
        return toggle;
    }
    void note(String text){TextView n=label(text,14,GRAY);n.setPadding(0,dp(4),0,dp(6));body.addView(n);}
    void launchSettings(Intent i){try{startActivity(i);}catch(ActivityNotFoundException | SecurityException e){message("端末の設定から許可してください");}}
    void message(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
}
