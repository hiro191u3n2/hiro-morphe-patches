package app.hiro.mxplay;

import java.util.concurrent.atomic.AtomicReference;

public class MeterTest {
    static int checks;
    static final long S=1_000_000_000L;
    static long ns(int frame,double fps) { return Math.round(frame*S/fps); }
    static void check(boolean ok,String text) {
        if (!ok) throw new AssertionError(text);
        checks++;
    }
    static void equal(String actual,String expected) {
        check(actual.equals(expected),actual+" != "+expected);
    }
    static void contains(String actual,String sub) {
        check(actual.contains(sub),actual+" missing "+sub);
    }
    static String rate(double fps) {
        long n=Math.round(fps*10);
        return n/10+"."+n%10+"fps";
    }

    // First swap after each input is often synthetic. It must count in both
    // input and generated totals. Run past several complete ring wraps.
    static void cadence(double fps,int group,int hz,long epoch) {
        QualityMeter m=new QualityMeter();
        for (int i=0;i<=1200;i++) {
            long at=epoch+ns(i,fps);
            m.record(at,i%group==0,i%group!=group-1);
            if (i<130) continue;
            String text=m.summary(at,120,hz,"");
            check(m.recent(at),text);
            contains(text,"入力 "+rate(fps/group)+"　GPU "+rate(fps));
            if (group==1) contains(text,"生成0コマ");
            else contains(text,"動作中 "+hz+"fps目標");
        }
    }
    static void boundaries() {
        QualityMeter m=new QualityMeter();
        check(!m.recent(0),"no samples");
        equal(m.summary(0,120,120,null),"補間　待機（出力待ち）\n入力 計測中　GPU 計測中");
        for(int i=0;i<=120;i++) m.record(ns(i,120),i%4==0,i%4!=3);
        String exact=m.summary(S,120,120,"");
        equal(exact,"補間　動作中 120fps目標・生成90コマ\n入力 30.0fps　GPU 120.0fps");
        contains(m.summary(S,0,0,null),"補間　オフ");
        contains(m.summary(S,120,0,"入力を計測中"),"補間　待機（入力を計測中）");
        contains(m.summary(S,120,0,"温度・負荷"),"補間　停止（温度・負荷）");
        check(m.recent(S-1),"use the swap preceding a concurrent frame");
        check(m.recent(S+400000000),"inclusive fresh cutoff");
        check(!m.recent(S+400000001),"stalled");
        contains(m.summary(S+400000001,120,120,null),"待機（出力待ち）");
        m.record(2*S,true,false);
        contains(m.summary(2*S,120,120,""),"生成0コマ");
        check(!m.recent(S),"no future sample");
        m.record(2*S,true,false);
        contains(m.summary(2*S,120,120,""),"GPU 計測中");
        m.record(-S,true,true);
        check(m.recent(-S),"negative clock epoch");
        contains(m.summary(-S,120,120,""),"生成1コマ");
        m.reset();
        check(!m.recent(-S),"reset");
        contains(m.summary(-S,120,120,""),"待機（出力待ち）");
        for (int i=0;i<=60;i++) m.record(ns(i,60),true,i==0);
        equal(m.summary(S,120,120,""),"補間　待機 120fps目標・生成0コマ\n入力 60.0fps　GPU 60.0fps");
        // Replacement at t=1s must count only the new generated event.
        m.reset();
        for (int i=0;i<=60;i++) m.record(ns(i,60),true,i%60==0);
        contains(m.summary(S,120,120,""),"生成1コマ");
        m.reset();
        for (int i=0;i<=60;i++) m.record(ns(i,60),i%2==0,i%2==0);
        equal(m.summary(S,120,60,null),"補間　動作中 60fps目標・生成30コマ\n入力 30.0fps　GPU 60.0fps");
        // Same requested rate but 30 successful output swaps per second.
        for (int i=1;i<=30;i++) m.record(S+ns(i,30),true,false);
        equal(m.summary(2*S,120,120,""),"補間　待機 120fps目標・生成0コマ\n入力 30.0fps　GPU 30.0fps");
    }
    static void concurrent() throws Exception {
        final QualityMeter m=new QualityMeter();
        final AtomicReference<Throwable> failed=new AtomicReference<>();
        Thread writer=new Thread(()->{
            try {
                for(int i=0;i<200000;i++) {
                    if (i%500==0) m.reset();
                    m.record(System.nanoTime(),i%2==0,i%2==0);
                }
            } catch(Throwable t) {failed.set(t);}
        });
        writer.start();
        for(int i=0;i<3000;i++) {
            String text=m.summary(System.nanoTime(),60,60,null);
            check(text.startsWith("補間　") && text.contains("\n入力 ") && text.contains("　GPU "),text);
        }
        writer.join();
        if(failed.get()!=null) throw new AssertionError(failed.get());
    }
    public static void main(String[] args) throws Exception {
        boundaries();
        for(int group:new int[]{1,2,3,4,5,6,10,12}) {
            cadence(120,group,120,Long.MAX_VALUE-S);
            cadence(120/1.001,group,120,-5*S);
        }
        cadence(60,2,60,0);
        cadence(60/1.001,2,60,0);
        concurrent();
        System.out.println("PASS "+checks+" meter checks, observed inputs, generated swaps, fractional rates, boundaries, downgrade, stalls, reset, concurrent UI");
    }
}
