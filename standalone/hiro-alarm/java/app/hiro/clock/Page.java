package app.hiro.clock;
import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

abstract class Page extends Activity {
    static final int WHITE=0xfff1f5f5,GRAY=0xffb7c1c2,MINT=0xff00d9b2,DARK=0xff191f21;
    LinearLayout body;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void page(String title){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(22),dp(20),dp(24));scroll.addView(body);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,in)->{
            android.graphics.Insets e=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(e.left,e.top,e.right,e.bottom);return in;
        });scroll.requestApplyInsets();
        TextView h=label(title,28,WHITE);h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        body.addView(h);space(15);
    }
    TextView label(String text,int size,int color){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);return v;
    }
    void space(int height){Space s=new Space(this);body.addView(s,-1,dp(height));}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    Button button(String text,boolean primary,Runnable r){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(16);
        b.setTextColor(primary?0xff052420:WHITE);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?MINT:DARK));
        b.setMinHeight(dp(50));b.setOnClickListener(v->r.run());body.addView(b,-1,-2);return b;
    }
    void note(String text){TextView n=label(text,14,GRAY);n.setPadding(0,dp(4),0,dp(6));body.addView(n);}
    void message(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
}
