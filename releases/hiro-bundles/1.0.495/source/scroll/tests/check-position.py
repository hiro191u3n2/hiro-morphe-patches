"""Small Java test double for the exact feed listener. No Android emulator required."""
from pathlib import Path
import subprocess as sp
import tempfile

FILES = {
    'android/view/ViewParent.java': 'package android.view; public interface ViewParent {}',
    'android/view/View.java': r'''
package android.view;
public class View implements ViewParent {
    public interface OnLayoutChangeListener {
        void onLayoutChange(View v,int left,int top,int right,int bottom,int oldLeft,int oldTop,int oldRight,int oldBottom);
    }
    public interface OnAttachStateChangeListener {
        void onViewAttachedToWindow(View v);
        void onViewDetachedFromWindow(View v);
    }
    public static final int VISIBLE=0;
    public View parent;
    public int id,height,width,visibility;
    public float density,y;
    public boolean attached=true;
    public Object animation;
    public Runnable next;
    public OnLayoutChangeListener listener;
    public OnAttachStateChangeListener attach;
    public View(int id,View parent,int width,int height,float density){
        this.id=id; this.parent=parent; this.width=width; this.height=height; this.density=density;
    }
    public void addOnLayoutChangeListener(OnLayoutChangeListener l){listener=l;}
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener l){attach=l;}
    public int getId(){return id;}
    public int getHeight(){return height;}
    public int getWidth(){return width;}
    public int getVisibility(){return visibility;}
    public Object getAnimation(){return animation;}
    public ViewParent getParent(){return parent;}
    public View getRootView(){return parent==null?this:parent.getRootView();}
    public View getResources(){return this;}
    public View getDisplayMetrics(){return this;}
    public boolean isAttachedToWindow(){return attached;}
    public float getTranslationY(){return y;}
    public void setTranslationY(float value){y=value;}
    public void postOnAnimationDelayed(Runnable r,long d){if(next!=null || d!=20L)throw new AssertionError();next=r;}
    public void removeCallbacks(Runnable r){if(next==r)next=null;}
    public void layout(int bottom,int oldBottom){
        listener.onLayoutChange(this,0,0,width,bottom,0,0,width,oldBottom);
    }
}
''',
    'CheckPosition.java':r'''
import android.view.View;
import java.util.*;
import app.hiro.tiktokfeed4813.runtime.FeedPosition;
public class CheckPosition {
    static int count;
    static void expect(boolean ok){ if(!ok)throw new AssertionError(count); count++; }
    public static void main(String[] args) {
        for (float dp:new float[]{1f,2.25f,2.625f,3f,4f}) {
            for (int variant=0; variant<12; variant++) {
                int w=(int)(360*dp),h=(int)(760*dp),gap=Math.round(47*dp);
                View root=new View(0x7f0a9ebb,null,w,h,dp);
                View parent=new View(0x7f0aa168,root,w,h,dp);
                View panel=new View(0,parent,w,h,dp);
                FeedPosition.bind(panel);
                panel.id=0x7f0a8b4c;
                if(variant==1) panel.id--;
                if(variant==2) parent.id--;
                if(variant==3) panel.animation=new Object();
                if(variant==4) panel.attached=false;
                if(variant==5) panel.y=30;
                if(variant==6) parent.width=h+1;
                if(variant==7) gap=Math.round(dp*80);
                if(variant==8 || variant==9) parent.height=h-gap;
                if(variant==9) root.id--;
                if(variant==10) panel.visibility=4;
                if(variant==11) gap=Math.round(dp*12);
                panel.layout(h-gap,0);
                expect(panel.next==null);
                parent.height=h;
                panel.layout(h,h-gap);
                boolean hit=variant==0 || variant==8;
                expect(panel.y==(hit ? -gap : variant==5?30:0));
                expect((panel.next!=null)==hit);
                if (hit) {
                    panel.layout(h,h);
                    expect(panel.y==-gap && panel.next!=null);
                    panel.next.run();
                    expect(panel.y==0 && panel.next==null);
                    panel.layout(h-gap,h);
                    panel.layout(h,h-gap);
                    expect(panel.y==-gap);
                    panel.y=12;
                    panel.attach.onViewDetachedFromWindow(panel);
                    expect(panel.y==12 && panel.next==null);
                }
                Map<View,Float> remembered=new HashMap<>();
                remembered.put(panel,-1f*gap);
                panel.y=30;
                FeedPosition.reconcile(remembered,panel,-gap);
                expect(remembered.size()==1);
                panel.y=0;
                FeedPosition.reconcile(remembered,panel,-gap-1);
                expect(remembered.size()==1);
                FeedPosition.reconcile(remembered,panel,-gap);
                expect(remembered.isEmpty());
            }
        }
        System.out.println(count+" feed position and stale offset assertions passed");
    }
}
'''}
with tempfile.TemporaryDirectory() as td:
    src = Path(__file__).resolve().parents[1] / 'runtime/FeedPosition.java'
    root = Path(td)
    for name,data in FILES.items():
        (root/name).parent.mkdir(parents=True,exist_ok=True)
        (root/name).write_text(data)
    sp.run(['javac','-encoding','UTF-8','-d',str(root),str(src),*FILES],cwd=root,check=True)
    sp.run(['java','-cp',td,'CheckPosition'],check=True)
