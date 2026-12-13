package app.hiro.mxplay;

import java.util.Random;

/** Producer and presentation timestamps below are deterministic synthetic clocks. */
public final class ClockTest {
    static final long MS=1_000_000L, S=1_000*MS;
    static long checks, pairs, outputs;
    static void ok(boolean test, String context) {
        checks++;
        if (!test) throw new AssertionError(context);
    }
    static void includes(QualityClock c,String field) {
        String status=c.stats();
        ok(status.contains(field),field+" missing in "+status);
    }

    static void longRun(double input, double nominal, int target, int seconds) {
        QualityClock c=new QualityClock();
        long epoch=3_000*S, start=epoch;
        long step=Math.round(S/input);
        int goal=target>input*1.02 ? target : 0;
        ok(c.configure(target,input,0,0)==goal,"configure");
        ok(c.plan(start,MS,0)==0,"prime");
        if (goal==0) return;
        long total=0,lastDue=0;
        double meanGap=S*nominal/(input*target);
        int len=(int)Math.ceil(input*seconds);
        for (int k=1;k<=len;k++) {
            long pts=Math.round(k*S/input);
            start=epoch+pts;
            ok(c.configure(target,input,0,0)==goal,"unexpected load change");
            int n=c.plan(start,pts+MS,0);
            ok(n>0 && n<=6,"unbounded output count");
            pairs++;
            total+=n;
            ok(Math.abs(total-k*target/nominal)<1.0001,"cadence drift");
            float lastPhase=0f;
            for (int i=0;i<n;i++) {
                long time=c.due(i);
                float phase=c.phase(i);
                ok(phase>lastPhase && phase<=1f,"invalid phase");
                ok((i==n-1)==(phase==1f),"endpoint");
                ok(time>=start && time-start<=step-MS,"latency bound");
                if (lastDue>0) {
                    ok(time>lastDue,"backwards scheduling");
                    ok(Math.abs(time-lastDue-meanGap)<2.51*MS,"output grid");
                }
                c.record(time,time+MS,time+2*MS,phase<1f);
                lastPhase=phase;
                lastDue=time;
                outputs++;
            }
        }
        ok(c.rate()==goal,"load must remain stable");
        includes(c,"補間目標　"+target);
        includes(c,"見送り　0コマ");
    }

    static void rates() {
        for(int target:new int[]{60,120}) {
            for(double input:new double[]{20,21.173,22.5,23,23.5,24,25,27,28,30,32,36,40,45,48,50,54,57,58,59,60})
                longRun(input,input,target,40);
            for (double input:new double[]{24,30,48,60}) {
                longRun(input/1.001,input,target,300);
                longRun(Math.floor(input*1000/1.001+0.5)/1000,input,target,30);
                longRun(S/(double)Math.round(S/input),input,target,30);
            }
            for(double in:new double[]{0,1,10,19.9,61,120,-1,Double.NaN,Double.POSITIVE_INFINITY}) {
                QualityClock c=new QualityClock();
                ok(c.configure(target,in,0,0)==0,"invalid input");
                ok(c.plan(0,1,0)==0 && c.plan(20*MS,20*MS,0)==0,"invalid plan");
            }
        }
        for(int bad:new int[]{0,-1,48,59,80,119,144,240}) {
            QualityClock c=new QualityClock();
            ok(c.configure(bad,30,0,0)==0,"unsupported target");
        }
        for(int i=0;i<=24;i++) {
            double fps=20+i*1.625;
            longRun(fps,fps,120,15);
        }
    }

    static void discontinuities() {
        QualityClock c=new QualityClock();
        long s=30*S, p=MS;
        c.configure(120,30,0,0);
        ok(c.plan(s,p,0)==0,"first draw");
        ok(c.plan(s+=33*MS,p+=33*MS,0)==4,"30 to 120");
        ok(c.phase(0)==0.25f && c.phase(1)==0.5f && c.phase(2)==0.75f,"quarter phases");
        ok(c.due(0)>=s && c.due(0)-s<MS,"short jitter correction");
        ok(c.plan(s+=33*MS,p,0)==0,"duplicate PTS");
        ok(c.plan(s+=33*MS,p+=33*MS,0)==4,"resume");
        ok(c.plan(s+=33*MS,p-=MS,0)==0,"reverse PTS");
        ok(c.plan(s+=33*MS,p+=3*S,0)==0,"forward jump");
        ok(c.plan(s+=33*MS,p+=33*MS,1)==0,"burst");
        ok(c.plan(s+=33*MS,p+=33*MS,0)==4,"new pair");
        ok(c.plan(s+=33*MS,p+=66*MS,0)==0,"missing frame");
        ok(c.plan(s+=34*MS,p+=33*MS,0)==4,"reanchor");
        ok(c.plan(s+=33*MS,p+=1,0)==0,"invalid stamp scale");
        ok(c.plan(s+=33*MS,p=0,0)==0,"timestamp zero");
        ok(c.plan(s+=33*MS,p+=33*MS,0)==0,"no prior stamp");
        ok(c.plan(s+=33*MS,p+=33*MS,0)==4,"stable");
        ok(c.plan(s+=S,p+=33*MS,0)==0,"long callback break");
        ok(c.plan(s+=2*MS,p+=33*MS,0)==0,"compressed callbacks");
        ok(c.plan(s+=33*MS,p+=33*MS,0)==4,"stable again");
        c.reset();
        ok(c.plan(s+=33*MS,p+=33*MS,0)==0,"seek");
        c.configure(60,30,0,0);
        ok(c.plan(s+=33*MS,p+=33*MS,0)==0,"mode change");
        ok(c.plan(s+=33*MS,p+=33*MS,0)==2,"30 to 60");
        c.configure(60,0,0,0);
        ok(c.rate()==0 && c.plan(s,p,0)==0,"paused");
        c.configure(120,48,0,0);
        ok(c.plan(s+=21*MS,p+=42*MS,0)==0,"restart");
        for(int i=0;i<200;i++)
            ok(c.plan(s+=21*MS,p+=42*MS,0)==(i%2==0?2:3),"2x playback");
        c.configure(120,30,0,0);
        ok(c.plan(s+=33*MS,p+=16*MS,0)==0,"speed change");
        for(int i=0;i<200;i++)
            ok(c.plan(s+=33*MS,p+=16*MS,0)==4,"0.5x playback");
    }

    static void jitter() {
        Random r=new Random(41);
        for (int hz:new int[]{60,120}) for(int fps:new int[]{24,25,30,50,60}) {
            QualityClock c=new QualityClock();
            if(c.configure(hz,fps,0,0)==0) continue;
            long total=0;
            long previous=0;
            for(int k=0;k<10_000;k++) {
                long p=MS+Math.round(k*(double)S/fps);
                long start=470*S+p+r.nextInt(2_000_001)-MS;
                int n=c.plan(start,p,0);
                total+=n;
                for (int i=0;i<n;i++) {
                    long d=c.due(i);
                    ok(d>=start && d-start<S/fps,"late timeline");
                    ok(d>previous,"jitter monotonic");
                    previous=d;
                }
            }
            ok(Math.abs(total-9999.0*hz/fps)<=1.0001,"jitter count");
        }
    }

    static void pressure() {
        QualityClock c=new QualityClock();
        long t=0;
        c.configure(120,30,0,0);
        for(int i=0;i<500;i++) {
            c.record(t,t+MS,t+=25*MS,false);
            ok(c.configure(120,30,0,0)==120,"VSync alone");
        }
        for(int i=0;i<8;i++) {
            c.missed(2);
            c.record(t,t+MS,t+=15*MS,false);
            ok(c.configure(120,30,0,0)==120,"short burden");
        }
        for(int i=0;i<70;i++) c.record(t,t+MS,t+=10*MS,false);
        boolean passed60=false;
        for(int i=0;i<70;i++) {
            c.lateEndpoint();
            c.record(t,t+MS,t+=20*MS,true);
            int actual=c.configure(120,30,0,0);
            if (actual==60) passed60=true;
            if (actual==0) {ok(passed60,"missing 60 fallback");break;}
        }
        ok(c.rate()==0,"sustained endpoint misses");
        c.reset();
        ok(c.configure(120,30,0,0)==0,"seek cannot lift overload");
        for(int i=0;i<240;i++) {
            c.record(t,t+MS,t+=33*MS,false);
            ok(c.configure(120,30,0,0)==0,"early recovery");
        }
        for(int i=0;i<10;i++) {
            c.record(t,t+MS,t+=33*MS,false);
            c.configure(120,30,0,0);
        }
        ok(c.rate()==60,"first recovery");
        for(int i=0;i<500;i++) {
            c.record(t,t+MS,t+=17*MS,false);
            c.configure(120,30,0,0);
        }
        ok(c.rate()==120,"full recovery");
        for(int i=0;i<70;i++) {
            c.record(t,t+24*MS,t+=26*MS,false);
            c.configure(120,30,0,0);
        }
        ok(c.rate()==0,"expensive draw");
        for(int i=0;i<1000;i++) {
            c.record(t,t+MS,t+=33*MS,false);
            ok(c.configure(120,30,2,0)==0,"hot override");
        }
        c.configure(0,30,0,0);
        ok(c.configure(120,30,1,0)==60,"warm");
        ok(c.configure(120,30,0,1)==60,"balanced");
        ok(c.configure(120,30,0,2)==0,"light");
        ok(c.configure(120,60,1,0)==0,"warm input already 60");
    }

    static void meter() {
        QualityClock c=new QualityClock();
        c.configure(120,30,0,0);
        long origin=7000*S; includes(c,"時刻待ち");
        for(int i=0;i<=240;i++) {
            long t=origin+Math.round(i*S/120.0);
            if(i%4==0)c.plan(t,t,0);
            if(i==32)c.missed(2);
            c.record(t,t+MS,t+2*MS,i%4!=0);
            if(i==52) includes(c,"計測中");
        }
        includes(c,"120.0 fps（2.0秒間）");
        includes(c,"生成　180コマ");
        includes(c,"見送り　2コマ");
        for(int i=241;i<=480;i++) {
            long t=origin+Math.round(i*S/120.0);
            c.record(t,t+MS,t+2*MS,i%4!=0);
        }
        includes(c,"生成　180コマ");includes(c,"見送り　0コマ");
        long t=origin+6*S;
        c.record(t,t+MS,t+2*MS,false);
        includes(c,"計測中");
        for(int i=1;i<=360;i++) {
            long now=t+i*4*MS;
            c.record(now,now+MS,now+2*MS,false);
        }
        includes(c,"250.0 fps（1.0秒間）");
        includes(c,"生成　0コマ");
        c.reset();includes(c,"計測中");
    }

    public static void main(String[] args) {
        rates();
        discontinuities();
        jitter();
        pressure();
        meter();
        System.out.println("PASS "+checks+" timing checks, "+pairs+" source intervals, "+
                outputs+" scheduled outputs, 60/120 Hz, fractional timing, rate, jitter, seek, recovery, heat and output meter");
    }
}
