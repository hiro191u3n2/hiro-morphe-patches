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
            ok(n>0 && n<=12,"unbounded output count");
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
            for(double input:new double[]{10,10.001,11,12,12.5,14,15,16,18,19.9,20,21.173,22.5,23,23.5,
                    24,25,27,28,30,32,36,40,45,48,50,54,57,58,59,60,60.01,61,72,75,80,90,96,100,112,
                    117.6,117.7,118,119,120})
                longRun(input,input,target,40);
            for (double input:new double[]{12,15,18,20,24,30,48,60,72,90,96}) {
                longRun(input/1.001,input,target,300);
                longRun(Math.floor(input*1000/1.001+0.5)/1000,input,target,30);
                longRun(S/(double)Math.round(S/input),input,target,30);
            }
            for(double in:new double[]{0,1,9.999,120,121,240,-1,Double.NaN,Double.POSITIVE_INFINITY}) {
                QualityClock c=new QualityClock();
                ok(c.configure(target,in,0,0)==0,"invalid input");
                ok(c.plan(0,1,0)==0 && c.plan(20*MS,20*MS,0)==0,"invalid plan");
            }
        }
        for(int bad:new int[]{0,-1,48,59,80,119,144,240}) {
            QualityClock c=new QualityClock();
            ok(c.configure(bad,30,0,0)==0,"unsupported target");
        }
        for(int i=0;i<=66;i++) {
            double fps=10+i*1.625;
            longRun(fps,fps,120,15);
        }
    }

    static void variableIntervals() {
        for (int target:new int[]{60,120}) {
            for (int fps:new int[]{10,12,15,18,24,30,36,45,50,60,72,90,100,117}) {
                QualityClock c=new QualityClock();
                if (c.configure(target,fps,0,0)==0) continue;
                long p=S, t=50*S, period=Math.round((double)S/fps);
                ok(c.plan(t,p,0)==0,"VFR prime");
                for (int i=0;i<600;i++) {
                    long dt=Math.round((i%2==0?.60:1.40)*period);
                    long jitter=(i%4==0 ? 1 : -1)*period/25;
                    int n=c.plan(t+=dt+jitter,p+=dt,0);
                    ok(n>0 && n<=12,"correlated variable intervals");
                    ok(c.due(0)>=t && c.due(n-1)<=t+period-MS,"VFR schedule bound");
                    ok(c.phase(n-1)==1,"VFR endpoint");
                }
                ok(c.plan(t+=period,p+=period,0)>0,"back to nominal");
                ok(c.plan(t+=period,p+=period*2,0)==0,"uncorrelated PTS");
                ok(c.plan(t+=period,p+=period,0)>0,"reprime after misaligned PTS");
                ok(c.plan(t+=period*2,p+=period*2,0)==0,"reject even correlated long jumps");
                ok(c.plan(t+=period,p+=period,0)>0,"reprime after gap");
                ok(c.plan(t+=period,p+=period,1)==0,"late merge");
                ok(c.plan(t+=period,p+=period,0)>0,"reprime after merge");
            }
        }
        QualityClock c=new QualityClock();
        c.configure(120,90,0,0);
        long t=S;
        c.plan(t,t,0);
        for (int i=1;i<=900;i++) {
            t+=S/90;
            ok(c.plan(t,t,0)==(i%3==0 ? 2:1),"exact 90 to 120 cadence");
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
        for (int hz:new int[]{60,120}) for(int fps:new int[]{10,12,15,18,24,25,30,50,60,72,90,100,117}) {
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
        for(int i=0;i<76;i++) {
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
            ok(c.configure(120,30,3,0)==0,"hot override");
        }
        c.configure(0,30,0,0);
        ok(c.configure(120,30,1,0)==120,"light heat");
        ok(c.configure(120,30,2,0)==60,"moderate heat");
        ok(c.configure(120,30,0,1)==60,"balanced");
        ok(c.configure(120,30,0,2)==0,"light");
        ok(c.configure(120,60,1,0)==120,"light heat at 60");
        ok(c.configure(120,60,2,0)==120,"moderate heat at 60");
    }

    static void pressureExtremes() {
        QualityClock c=new QualityClock();
        long t=0;
        // For a 10 fps clip the producer interrupts just before the 12th
        // swap on every pair. Cheap intermediate draws must not mask this.
        for (int i=0;i<70;i++) {
            if(c.configure(120,10,0,0)!=120) break;
            for(int k=0;k<11;k++) {
                if (k==0 && i>0) c.lateEndpoint();
                long when=t+k*S/120;
                c.record(when,when+MS,when+2*MS,true);
            }
            t+=S/10;
        }
        ok(c.rate()==60,"10 fps endpoint loss");
        ok(c.configure(120,10,3,0)==0,"10 fps hot");
        ok(c.configure(120,10,0,0)==60,"10 fps pressure limit held");
        for(int i=0;i<540;i++) {
            t+=S/60;
            c.record(t,t+MS,t+2*MS,i%6!=0);
            c.configure(120,10,0,0);
        }
        ok(c.rate()==120,"10 fps recovery");
        for(int i=0;i<90;i++) {
            t+=S/90;
            c.configure(120,90,0,0);
            if (c.rate()==0) break;
            c.missed(1);
            c.record(t,t+MS,t+2*MS,false);
        }
        ok(c.rate()==0,"do not reduce a 90 fps video to 60");
        for(int i=0;i<800;i++) {
            t+=S/90;
            c.record(t,t+MS,t+2*MS,false);
            c.configure(120,90,0,0);
        }
        ok(c.rate()==120,"90 fps recovery");
        ok(c.configure(120,90,1,0)==120,"90 fps warm");
        ok(c.configure(120,90,0,0)==120,"90 fps cool");
    }

    static void startupAndRecovery() {
        for (double fps:new double[]{10,23.976,24,25,29.97,30,48,50,58,58.9,59.94,60,90}) {
            for (int target:new int[]{60,120}) {
                if (target<=fps*1.02) continue;
                QualityClock c=new QualityClock();
                long period=Math.round(S/fps), origin=41*S, t=origin;
                boolean light=false, lighter=false;
                // Seconds of waiting on metadata or heat cannot consume grace.
                for (int i=0;i<200;i++) {
                    ok(c.configure(target,fps,3,0)==0,"startup hot");
                    c.record(t,t+MS,t+2*MS,false);
                    t+=period;
                    ok(!c.warming(),"grace consumed by disabled output");
                }
                origin=t;
                // A 1 s cold start previously disabled interpolation within
                // the first HUD refresh. Even recurring misses may only cut
                // analysis cost; a seek must not buy another 3 s of grace.
                boolean seek=false;
                while (t-origin<3*S) {
                    ok(c.configure(target,fps,0,0)==target,"early rate cut");
                    if (t-origin<S) c.missed(1);
                    if (t-origin>2*S && !seek) { c.reset(); seek=true; }
                    c.record(t,t+MS,t+2*MS,false);
                    ok(c.warming()==(t+2*MS-origin<3*S),"startup duration");
                    if(c.effort()==1) light=true;
                    if(c.effort()==2) lighter=true;
                    t+=period;
                }
                ok(light && lighter,"missing analysis stages");
                boolean sixty=false;
                while(t-origin<6*S) {
                    int hz=c.configure(target,fps,0,0);
                    if(hz==0)break;
                    if(hz==60)sixty=true;
                    if(hz<target)ok(c.effort()==2,"rate before effort");
                    c.missed(1);
                    c.record(t,t+MS,t+2*MS,false);
                    ok(!c.warming(),"seek restarted grace");
                    t+=period;
                }
                ok(sixty==(60>fps*1.02),"invalid 60 stage");
                ok(c.rate()==0 && c.throttled(),"sustained loss protection");
                includes(c,"処理遅延");
                for(int i=0;i<8;i++) {
                    c.record(t,t+MS,t+2*MS,false);
                    t+=period;
                }
                ok(c.recovering() && c.recoveryMs()>0,"missing recovery progress");
                c.lateEndpoint();
                c.record(t,t+MS,t+2*MS,false);
                ok(!c.recovering() && c.recoveryMs()==0,"loss must restart recovery");
                long clear=t;
                int remaining=2501;
                do {
                    t+=period;
                    c.record(t,t+MS,t+2*MS,false);
                    int hz=c.configure(target,fps,0,0);
                    if (t-clear<2500*MS) {
                        ok(hz==0 && c.recovering(),"premature recovery");
                        ok(c.recoveryMs()>0 && c.recoveryMs()<remaining,"recovery countdown");
                        remaining=c.recoveryMs();
                    }
                    ok(t-clear<2700*MS,"slow recovery");
                } while (c.rate()==0);
                ok(c.rate()==(sixty ? 60 : 120) && c.effort()==2,"first safe rate");
                // Healthy playback first recovers the target, then detail.
                clear=t;
                while(t-clear<9*S) {
                    int prior=c.rate();
                    t+=S/prior;
                    c.record(t,t+MS,t+2*MS,false);
                    int hz=c.configure(target,fps,0,0);
                    ok(hz>=prior,"rate flapping");
                    if(hz<target)ok(c.effort()==2,"search before rate");
                }
                ok(c.rate()==target && c.effort()==0 && !c.throttled() &&
                        !c.recovering(),"failed recovery");
            }
        }
    }

    static void priorityAndLimits() {
        for (double fps:new double[]{24,30,58.9,59.94,60,90}) {
            QualityClock c=new QualityClock();
            boolean lower=fps*1.02<60;
            ok(c.configure(120,fps,0,1)==(lower?60:120),"balanced rate");
            ok(c.effort()==(lower?1:2),"balanced cost");
            if(lower) includes(c,"描画負荷");
            ok(c.configure(120,fps,1,1)==(lower?60:120),"balanced with light heat");
            if(lower) includes(c,"描画負荷");
            ok(c.configure(120,fps,0,2)==0,"spatial protection");includes(c,"描画負荷");
            ok(c.configure(120,fps,2,2)==0,"spatial protection in moderate heat");includes(c,"描画負荷");
            ok(c.configure(120,fps,3,0)==0,"thermal protection");includes(c,"温度");
            ok(c.configure(120,fps,0,0)==120 && c.effort()==0,"sticky limit");
            // Sustained work longer than a source interval and two output
            // periods is exempt from grace; emergency thermal cap is instant.
            long t=0;
            for(int i=0;i<60;i++) {
                c.record(t,t+44*MS,t+=45*MS,false);
                if(c.configure(120,fps,0,0)==0)break;
            }
            ok(c.rate()==0 && t<3*S,"severe cold-start overload");
            ok(c.configure(120,fps,3,0)==0,"heat override");includes(c,"温度");
            ok(!c.recovering(),"recovery under heat");
        }
        // Oscillating cadence estimates may restart presentation, never
        // erase genuine overload or force indefinite suspension.
        QualityClock c=new QualityClock();
        long t=0;
        for(int i=0;i<420;i++) {
            double fps=(i/8)%2==0 ? 59.94 : 60;
            int active=c.configure(120,fps,0,0);
            ok(active!=60,"fractional invalid fallback");
            if(active==0)break;
            c.missed(1);
            c.record(t,t+MS,t+2*MS,false);
            t+=S/60;
        }
        ok(c.rate()==0,"VFR hid sustained loss");
        for(int i=0;i<175;i++) {
            c.record(t,t+MS,t+2*MS,false);
            c.configure(120,(i/8)%2==0 ? 59.94 : 60,0,0);
            t+=S/60;
        }
        ok(c.rate()==120,"VFR blocked recovery");
    }

    static void thermalTransitions() {
        for(double fps:new double[]{10,23.976,24,25,29.97,30,48,50,58.823,58.824,
                59.94,60,72,90,117.6,117.7,120}) {
            for(int goal:new int[]{0,60,120}) {
                QualityClock c=new QualityClock();
                int normal=goal==120 && fps<=117.6 ? 120 : goal==60 && fps<=58.823 ? 60 : 0;
                int moderate=normal==120 && fps<=58.823 ? 60 : normal;
                long t=S, step=Math.round(S/fps);
                for(int heat:new int[]{1,2,1,0,2,3,4,5,6,3,2,0,1,0}) {
                    int expected=heat>=3 ? 0 : heat==2 ? moderate : normal;
                    int synthetic=0;
                    for(int k=0;k<120;k++) {
                        int prev=c.rate();
                        ok(c.configure(goal,fps,heat,0)==expected,"incorrect thermal target");
                        ok(!c.throttled() && !c.recovering(),"thermal state leaked to timing");
                        if(expected!=0) ok(c.effort()==heat,"incorrect thermal effort");
                        t+=step;
                        int n=c.plan(t,t,0);
                        if(prev!=expected || expected==0) ok(n==0,"stale thermal transition");
                        if(n==0) c.record(t,t+MS,t+2*MS,false);
                        for (int j=0;j<n;j++) {
                            long when=c.due(j);
                            if(c.phase(j)<1f) synthetic++;
                            c.record(when,when+MS,when+2*MS,c.phase(j)<1f);
                        }
                    }
                    ok((synthetic>0)==(expected>0),"thermal state did not produce expected frames");
                    if(expected<normal) includes(c,"温度");
                }
            }
        }
    }

    static void thermalPressure() {
        for(double fps:new double[]{24,30,59.94,60}) for(int heat:new int[]{1,2}) {
            QualityClock c=new QualityClock();
            long t=S, step=Math.round(S/fps);
            int initial=heat==2 && fps<59 ? 60 : 120;
            for(int i=0;i<420;i++) {
                if(c.configure(120,fps,heat,0)==0) break;
                if(t<4*S) ok(c.rate()==initial,"light or moderate lost startup grace");
                c.lateEndpoint();
                c.record(t,t+MS,t+2*MS,false);
                t+=step;
            }
            ok(c.rate()==0 && c.throttled(),"heat masked real processing lag");
            includes(c,"処理遅延");
            ok(c.configure(120,fps,3,0)==0,"severe heat override");
            includes(c,"温度");
            ok(c.configure(120,fps,0,0)==0 && c.throttled(),"cooling erased real overload");
            includes(c,"処理遅延");
            long start=t;
            while(c.rate()==0) {
                c.record(t,t+MS,t+2*MS,false);
                int hz=c.configure(120,fps,heat,0);
                if(t-start<2500*MS) ok(hz==0,"thermal retry too early");
                ok(t-start<2700*MS,"thermal retry too late");
                t+=step;
            }
            ok(c.rate()==(fps<59?60:120) && c.effort()==2,"unsafe recovery effort");
        }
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
        variableIntervals();
        jitter();
        pressure();
        pressureExtremes();
        startupAndRecovery();
        priorityAndLimits();
        thermalTransitions();
        thermalPressure();
        meter();
        System.out.println("PASS "+checks+" timing checks, "+pairs+" source intervals, "+
                outputs+" scheduled outputs, 10–120 fps, 60/120 Hz, fractional timing, VFR, jitter, seek, recovery, heat and output meter");
    }
}
