package app.zipper.knot;

import java.util.Arrays;
import static app.zipper.knot.StudioFlags.*;

/**
 * Causal, in-place floating point voice finishing. Control signals are updated every ~4 ms
 * and interpolated sample by sample. No frame queue, FFT, locks or allocations in
 * process(). All state belongs to one direction of one call. The room control is a
 * late-tail attenuator, not an echo canceller or a room impulse response estimate.
 */
final class VoiceStudio {
    private final boolean tx, canExtend;
    private final int hop;
    private final float slew;
    private final Channel[] state;
    private int channel;
    private boolean activeFilters, activeAir;
    private final Filter rumble, body, presence, treble, airLow, airHigh;

    // TPT state variable filters. Band output has unity gain and zero phase at f0.
    // The low + band outputs are also used as the complement of the high pass.
    private static final class Filter {
        final float a, b, c, k;
        Filter(int rate, double f0, double q) {
            double g = Math.tan(Math.PI * Math.min(f0 / rate, .435));
            k = (float)(1.0/q);
            a = (float)(1.0 / (1.0 + g*(g+k)));
            b = (float)(g*a);
            c = (float)(g*b);
        }
        float band(float x, float[] s, int i) {
            float d = x-s[i+1];
            float mid = a*s[i]+b*d;
            float low = s[i+1]+b*s[i]+c*d;
            s[i] = 2*mid-s[i]; s[i+1] = 2*low-s[i+1];
            s[i+2] = low;
            return k*mid;
        }
        float high(float x, float[] s, int i) {
            return (x-band(x,s,i))-s[i+2];
        }
    }

    // State indices: six filters, five envelope powers, and smoothed gains.
    private static final int LF=0, BODY=3, PRES=6, TREB=9, ALO=12, AHI=15,
            FULL=18, VOICE=19, CHEST=20, MID=21, HISS=22,
            AVG=23, LAST=24, TOP=25, AGE=26, BOOST=27, FLOOR=28, SPEAK=29,
            PREV=30, DELTA=31, UNC=32,
            CUT=33, BOX=34, EQ=35, DEESS=36, SCALE=37, SYNTH=38, WIDTH=6;
    private static final class Channel {
        final float[] s = new float[CUT+2*WIDTH];
        int samples;
        Channel(){ reset(); }
        void reset() {
            samples=0;
            Arrays.fill(s,0f);
            s[SCALE]=s[SCALE+WIDTH]=1f;
            s[FLOOR]=50f;
        }
    }

    VoiceStudio(int rate, int channels, boolean tx) {
        this.tx=tx;
        canExtend=!tx && rate>=16000;
        hop=Math.max(1,(rate+125)/250);
        slew=(float)(1-Math.exp(-1.0/(.006*rate)));
        state=new Channel[channels];
        for(int i=0;i<channels;i++) state[i]=new Channel();
        rumble=new Filter(rate,130,.707);
        body=new Filter(rate,320,.89);
        presence=new Filter(rate,Math.min(1950,rate*.215),.84);
        treble=new Filter(rate,Math.min(5550,rate*.38),.75);
        airLow=new Filter(rate,3000,.65);
        airHigh=new Filter(rate,3900,.707);
    }

    void reset() {
        channel=0;
        activeFilters=activeAir=false;
        for(Channel ch:state) ch.reset();
    }

    void copyState(VoiceStudio source) {
        channel=source.channel;
        activeFilters=source.activeFilters;
        activeAir=source.activeAir;
        for(int i=0;i<state.length;i++) {
            Channel dest=state[i], from=source.state[i];
            dest.samples=from.samples;
            System.arraycopy(from.s,0,dest.s,0,dest.s.length);
        }
    }

    private static float unit(float v){ return v>1 ? 1 : v<0 ? 0 : v; }
    private static float ramp(float v,float start,float width){return unit((v-start)/width);}

    // Called every hop per channel. Compare relative band levels, so changing
    // manual gain won't cause the controls to fight the user's volume setting.
    private void steer(float[] s,int flags,float amount,boolean focus) {
        float all=(float)Math.sqrt(s[FULL]/hop);
        float voice=(float)Math.sqrt(s[VOICE]/hop);
        float chest=(float)Math.sqrt(s[CHEST]/hop);
        float mid=(float)Math.sqrt(s[MID]/hop);
        float hiss=(float)Math.sqrt(s[HISS]/hop);
        // First-difference power approaches twice total power on broadband
        // uncorrelated hiss. Do not increase its level during a pause in speech.
        float diff=s[DELTA]/(s[FULL]+1);
        s[UNC]+=.20f*(Math.min(diff,4f)-s[UNC]);
        s[FULL]=s[VOICE]=s[CHEST]=s[MID]=s[HISS]=s[DELTA]=0;
        float natural=(flags&NATURAL)!=0 ? (tx?.68f:.83f) : 1f;
        boolean edges=(flags&EDGES)!=0;
        // Rumble dominates only when very little signal survives a 130 Hz HPF.
        float wind=unit((.68f-voice/(all+1f))*2.3f)*ramp(all,75,200);
        float forward=mid/(voice+20f);
        float bright=hiss/(voice+20f);
        float speechShape=unit((chest+mid)/(all+30f)*2f-.35f);
        // A slow floor follower rejects sustained low background without
        // requiring the call to start with a noise calibration interval.
        float floor=s[FLOOR];
        floor+=(voice<floor?.18f:.0012f)*(Math.min(voice,450f)-floor);
        s[FLOOR]=Math.max(24f,floor);
        float speech=ramp(voice,105f+1.3f*floor,340f)*speechShape*(1f-wind);
        float sib=ramp(bright,.50f,.40f)*ramp(hiss,260f,1350f);
        speech*=(1f-sib)*unit((1.68f-s[UNC])*2f);
        s[SPEAK]=Math.max(speech,s[SPEAK]*(edges?.963f:.90f));
        float active=s[SPEAK];
        // Rising short-time energy conserves syllable onsets. Fade only a
        // decaying tail after a larger speech peak, with no hard noise gate.
        float last=s[LAST], peak=s[TOP];
        float onset=ramp(voice/(last+16f),1.12f,.7f);
        if (voice>=peak*.62f || onset>.50f) s[AGE]=0;
        else s[AGE]=Math.min(120f,s[AGE]+1);
        s[TOP]=Math.max(voice,peak*.986f);
        s[LAST]=voice;
        float tail=ramp(s[AGE],edges?18:9,22)*ramp(peak,260,800)
                *unit(1f-2.2f*voice/(peak+1f))*(1f-onset);
        // Gain rider: speech RMS with a dead band. Back off promptly at loud
        // syllables and raise quiet speech slowly; never ride the noise floor.
        float level=s[AVG];
        if(level==0f && speech>.35f) level=voice;
        level+=(voice>level?.23f:.028f)*(voice-level);
        s[AVG]=level;
        float goal=0;
        if(level>4600f) goal=-.43f*unit((level-4600f)/8200f);
        else if(level<1950f) goal=.48f*unit((1950f-level)/1470f)*speech;
        s[BOOST]+=(goal<s[BOOST]?.29f:.024f)*(goal-s[BOOST]);
        float volume=(flags&LEVEL)!=0 ? 1+amount*s[BOOST] : 1f;
        if((flags&ROOM)!=0) volume*=1f-.37f*amount*tail*natural;
        if(tx && (flags&BREATH)!=0) {
            // Leave loud fricatives and the first/last syllable alone.
            float breath=ramp(bright,.48f,.36f)*(1f-ramp(voice,330f,1150f))
                    *(1f-active)*(1f-onset)*ramp(voice,15f,120f);
            volume*=1-.38f*amount*breath*natural;
        }
        float mask=ramp(chest/(voice+25f),.39f,.50f);
        float need=unit(1.10f-.37f*forward-.75f*bright);
        s[CUT+WIDTH]=tx && (flags&WIND)!=0 ? amount*wind : 0f;
        s[BOX+WIDTH]=(flags&MUD)!=0 ? .275f*amount*mask*active*natural : 0f;
        s[EQ+WIDTH]=(flags&AUTO_EQ)!=0 ? .38f*amount*need*active*natural : 0f;
        s[DEESS+WIDTH]=(flags&SIBILANCE)!=0 ? .47f*amount*sib : 0f;
        s[SCALE+WIDTH]=volume;
        s[SYNTH+WIDTH]=canExtend && (flags&AIR)!=0 ?
                .11f*amount*active*unit((.78f-bright)*2.0f)/Math.max(850f,mid) : 0f;
        if (focus) {
            // Change spectral contrast rather than the manual gain. Pull back
            // on already bright syllables and never drive synthesis on hiss.
            float clean = (1f-sib)*unit((1.48f-s[UNC])*2.0f);
            float shape = active*clean*((flags&NATURAL)!=0 ? (tx?.83f:.93f) : 1f);
            if ((flags&MUD)!=0) s[BOX+WIDTH]=(.15f+.40f*mask)*shape;
            if ((flags&AUTO_EQ)!=0)
                s[EQ+WIDTH]=(.39f+.64f*need)*shape*unit((1.05f-bright)*1.6f);
            if ((flags&SIBILANCE)!=0) s[DEESS+WIDTH]=.57f*sib;
            if (canExtend && (flags&AIR)!=0)
                s[SYNTH+WIDTH]=.28f*shape*unit((.68f-bright)*2.25f)/Math.max(950f,mid);
        }
        // Avoid denormals in a long run of silent PCM.
        if (all==0f) {
            for(int i=0;i<FULL;i++) if(Math.abs(s[i])<1e-9f) s[i]=0;
            for(int i=AVG;i<s.length;i++) if(Math.abs(s[i])<1e-16f) s[i]=0;
        }
    }

    void process(byte[] data,int start,int count,int flags,int strength,float gain) {
        render(data,start,null,count/2,flags,strength,gain);
    }

    // Operate in PCM amplitude units. Float samples may exceed the 16-bit range
    // until the final level adjustment, soft knee and output conversion.
    void processFloat(float[] block,int size,int flags,int strength) {
        render(null,0,block,size,flags,strength,1f);
    }

    private void render(byte[] data,int start,float[] block,int size,int flags,int strength,float gain) {
        final float amount=strength<=1?.50f:strength==2?.79f:1f;
        final boolean air=canExtend && (flags&AIR)!=0;
        final boolean soft=gain>1f || (flags&PEAK)!=0;
        final boolean filters=air || (flags&(AUTO_EQ|MUD|LEVEL|SIBILANCE|ROOM))!=0
                || (tx && (flags&(WIND|BREATH))!=0);
        // A gain-only or peak-only profile is a cheap, exact path. Do not
        // reuse filter tails when re-enabling optional synthetic harmonics.
        if(activeFilters && !filters) {
            for(Channel ch:state) ch.reset();
        } else if(activeAir && !air) {
            for(Channel ch:state) {
                Arrays.fill(ch.s,ALO,FULL,0);
                ch.s[SYNTH]=ch.s[SYNTH+WIDTH]=0;
            }
        }
        activeFilters=filters;
        activeAir=air;
        for(int n=0,i=start;n<size;n++,i+=2) {
            float x=block!=null ? block[n] : (data[i]&255)|(data[i+1]<<8);
            Channel ch=state[channel];
            if(++channel==state.length) channel=0;
            float y=x;
            if(filters) {
                float[] s=ch.s;
                float voiced=rumble.high(x,s,LF);
                float bass=body.band(x,s,BODY);
                float mid=presence.band(x,s,PRES);
                float top=treble.band(x,s,TREB);
                float change=x-s[PREV];
                s[PREV]=x; s[DELTA]+=change*change;
                s[FULL]+=x*x; s[VOICE]+=voiced*voiced;
                s[CHEST]+=bass*bass; s[MID]+=mid*mid; s[HISS]+=top*top;
                if(++ch.samples==hop) {
                    ch.samples=0;
                    steer(s,flags,amount,strength==4);
                }
                for(int j=CUT;j<CUT+WIDTH;j++) s[j]+=slew*(s[j+WIDTH]-s[j]);
                y+=s[CUT]*(voiced-x)-s[BOX]*bass+s[EQ]*mid-s[DEESS]*top;
                if(air) {
                    // Optional, bounded second harmonic from band-limited
                    // presence content. This estimates, never recovers, highs.
                    airLow.band(mid,s,ALO);
                    float source=s[ALO+2];
                    float harmonic=airHigh.high(source*source,s,AHI);
                    y+=Math.max(-1250f,Math.min(1250f,harmonic*s[SYNTH]));
                }
                y*=s[SCALE];
            }
            if (block!=null) block[n]=y;
            else VoicePcm.store(data,i,y*gain,soft);
        }
    }
}
