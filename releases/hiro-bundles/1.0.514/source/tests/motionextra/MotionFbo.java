package app.hiro.mxplay;

import static android.opengl.GLES30.*;
import java.lang.foreign.*;
import static java.lang.foreign.ValueLayout.*;
import static java.lang.foreign.MemorySegment.NULL;
import java.util.Arrays;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Exercise the production Java render passes and real OES input on a surfaceless EGL display. */
public final class MotionFbo {
    static final int W=Integer.getInteger("width",321),H=Integer.getInteger("height",181);
    static final boolean HLG=Boolean.getBoolean("hlg");
    static final int OES=0x8d65,RGBA=0x1908;
    static final int PIXEL_TYPE=HLG?0x8368:0x1401; // GL_UNSIGNED_INT_2_10_10_10_REV or GL_UNSIGNED_BYTE
    static final int FORMAT=HLG?GL_RGB10_A2:GL_RGBA8;
    static final int[] tex=new int[3];
    static final MemorySegment pixels=mem.allocate(W*H*4), state=mem.allocateArray(JAVA_INT,4L);
    static MemorySegment display,context,surface,image;
    static int program,history;
    static void expect(boolean ok, String message) {
        if(!ok) throw new AssertionError(message);
    }
    static void egl(String name,Object... args) {
        expect(num(name,args)==1,name);
    }
    static void start() {
        display=ptr("eglGetDisplay",NULL);
        egl("eglInitialize",display,NULL,NULL);
        egl("eglBindAPI",0x30A0);
        MemorySegment config=mem.allocate(ADDRESS),count=mem.allocate(JAVA_INT);
        egl("eglChooseConfig",display,mem.allocateArray(JAVA_INT,0x3033,1,0x3040,64,
            0x3024,HLG?10:8,0x3023,HLG?10:8,0x3022,HLG?10:8,0x3021,HLG?2:8,0x3038),config,1,count);
        expect(count.get(JAVA_INT,0)==1,"ES3 pbuffer config");
        MemorySegment cfg=config.get(ADDRESS,0);
        context=ptr("eglCreateContext",display,cfg,NULL,mem.allocateArray(JAVA_INT,0x3098,3,0x3038));
        surface=ptr("eglCreatePbufferSurface",display,cfg,mem.allocateArray(JAVA_INT,0x3057,W,0x3056,H,0x3038));
        egl("eglMakeCurrent",display,surface,surface,context);
        System.out.println(ptr("glGetString",0x1f01).reinterpret(512).getUtf8String(0));
        if(HLG) expect(get(0x0D52)==10 && get(0x0D53)==10 && get(0x0D54)==10 && get(0x0D55)==2,"RGB10_A2 output");
        run("glDisable",0x0bd0); // Dither disabled as in QualityGl
        glViewport(0,0,W,H);
        glGenTextures(3,tex,0);
        bind(8,GL_TEXTURE_2D,tex[0]);
        glTexStorage2D(GL_TEXTURE_2D,1,FORMAT,W,H);
        image=ptr("eglCreateImageKHR",display,context,0x30B1,MemorySegment.ofAddress(tex[0]),
            mem.allocateArray(JAVA_INT,0x30D2,1,0x3038));
        expect(image.address()!=0,"EGL image");
        history=tex[1];
        bind(1,GL_TEXTURE_2D,history);
        glTexStorage2D(GL_TEXTURE_2D,1,FORMAT,1,1);
        bind(0,OES,tex[2]);
        run("glEGLImageTargetTexture2DOES",OES,image);
        program=glCreateProgram();
        compile(GL_VERTEX_SHADER,Vertex.CODE);
        compile(GL_FRAGMENT_SHADER,QualityShader.fragment(HLG));
        glLinkProgram(program);
        glGetProgramiv(program,GL_LINK_STATUS,new int[1],0);
        glUseProgram(program);
        glUniform1i(loc("uVideo"),0);
        glUniform1i(loc("uHistory"),1);
        if (!HLG) for(int i=0;i<3;i++) glUniform1i(loc("uPast"+(i+2)),5+i);
        glUniform1i(loc("uUseHistory"),0);
        glUniform1i(loc("uAnime"),0);
        glUniform1i(loc("uTier"),0);
        glUniform1f(loc("uStrength"),.35f);
        run("glUniform2f",loc("uTexel"),1f/W,1f/H);
        run("glUniform2f",loc("uRatio"),1f,1f);
        run("glUniformMatrix4fv",loc("uTransform"),1,(byte)0,
            mem.allocateArray(JAVA_FLOAT,1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1));
        restored();
    }
    static void bind(int unit,int type,int id) {
        glActiveTexture(GL_TEXTURE0+unit);
        glBindTexture(type,id);
        glTexParameteri(type,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(type,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(type,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(type,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
    }
    static void compile(int type,String code) {
        int shader=glCreateShader(type);
        glShaderSource(shader,code);
        glCompileShader(shader);
        glGetShaderiv(shader,GL_COMPILE_STATUS,new int[1],0);
        glAttachShader(program,shader);
        glDeleteShader(shader);
    }
    static int loc(String name){return glGetUniformLocation(program,name);}
    static int get(int key) {
        run("glGetIntegerv",key,state);
        return state.get(JAVA_INT,0);
    }
    static void restored(){
        expect(get(0x8ca6)==0 && get(0x8b8d)==program,"output FBO and spatial program");
        expect(get(0x84e0)==GL_TEXTURE0 && get(0x8d67)==tex[2],"active unit and OES input");
        glActiveTexture(GL_TEXTURE0+1);
        expect(get(0x8069)==history,"history binding");
        glActiveTexture(GL_TEXTURE0);
        run("glGetUniformiv",program,loc("uUseHistory"),state);
        expect(state.get(JAVA_INT,0)==0,"history sampling still active");
        get(0x0ba2);
        expect(Arrays.equals(state.toArray(JAVA_INT),new int[]{0,0,W,H}),"viewport");
        expect(glGetError()==0,"GL error");
    }
    static byte[] direct(int shift) {
        for(int y=0;y<H;y++) for(int i=0;i<W;i++){
            int x=i-shift,off=4*(y*W+i);
            double v=116+36*Math.sin(x*.193+y*.031)+25*Math.cos(y*.259+x*.066)
                +30*Math.sin(.32*x-.421*y)+19*Math.cos(.483*x+.38*y);
            if(HLG) {
                int r=(int)(v*4), g=(int)(v*3+120), b=(int)(1023-v*4);
                pixels.set(JAVA_INT,off,r|(g<<10)|(b<<20)|0xc0000000);
            } else {
                for(int k=0;k<3;k++) pixels.set(JAVA_BYTE,off+k,(byte)v);
                pixels.set(JAVA_BYTE,off+3,(byte)255);
            }
        }
        glActiveTexture(GL_TEXTURE0+8);
        run("glTexSubImage2D",GL_TEXTURE_2D,0,0,0,W,H,RGBA,PIXEL_TYPE,pixels);
        glActiveTexture(GL_TEXTURE0);
        glDrawArrays(GL_TRIANGLES,0,3);
        return read();
    }
    static byte[] read() {
        run("glReadPixels",0,0,W,H,RGBA,PIXEL_TYPE,pixels);
        restored();
        return pixels.toArray(JAVA_BYTE);
    }
    // Quantization near half-code boundaries can differ by one between an
    // RGB10_A2 texture and the default pbuffer. Check all RGB channels.
    // The separate unsharpened ramp test still requires exact equality.
    static int maxDelta,maxCount;
    static boolean endpoint(byte[] a, byte[] b) {
        if (Arrays.equals(a,b)) return true;
        if(!HLG) return false;
        ByteBuffer ra=ByteBuffer.wrap(a).order(ByteOrder.nativeOrder());
        ByteBuffer rb=ByteBuffer.wrap(b).order(ByteOrder.nativeOrder());
        int count=0, peak=0;
        for(int i=0; i<W*H; i++) {
            int r=ra.getInt(),s=rb.getInt();
            if(r==s)continue;
            count++;
            for(int c=0;c<30;c+=10)
                peak=Math.max(peak,Math.abs(((r>>c)&1023)-((s>>c)&1023)));
            if(r>>>30!=s>>>30)return false;
        }
        maxDelta=Math.max(maxDelta,peak);
        maxCount=Math.max(maxCount,count);
        return peak<=1 && count*100<=W*H;
    }
    static double rms(byte[] previous,byte[] output,int shift) {
        double sum=0;
        ByteBuffer a=ByteBuffer.wrap(previous).order(ByteOrder.nativeOrder());
        ByteBuffer b=ByteBuffer.wrap(output).order(ByteOrder.nativeOrder());
        for(int y=16;y<H-16;y++) for(int x=16;x<W-16;x++){
            int i=4*(y*W+x);
            int d=HLG ? (a.getInt(i-4*shift)&1023)-(b.getInt(i)&1023) :
                    (previous[i-4*shift]&255)-(output[i]&255);
            sum+=d*d;
        }
        return Math.sqrt(sum/((H-32)*(W-32)));
    }
    static Object field(QualityMotion motion,String key) throws ReflectiveOperationException {
        var f=QualityMotion.class.getDeclaredField(key);
        f.setAccessible(true);
        return f.get(motion);
    }
    static void tenBitRamp(QualityMotion motion) {
        // Exercise all 1024 levels on each channel of the OES image and each
        // endpoint. Include a deliberately different RGB value at each pixel.
        expect(W*H>=1024,"ramp bounds");
        for(int i=0;i<W*H;i++) {
            int r=i&1023,g=1023-r,b=(r*13)&1023;
            pixels.setAtIndex(JAVA_INT,i,r|(g<<10)|(b<<20)|0xc0000000);
        }
        byte[] original=pixels.toArray(JAVA_BYTE);
        glActiveTexture(GL_TEXTURE0+8);
        run("glTexSubImage2D",GL_TEXTURE_2D,0,0,0,W,H,RGBA,PIXEL_TYPE,pixels);
        glActiveTexture(GL_TEXTURE0);
        glUniform1f(loc("uStrength"),0f);
        motion.prepare(program,W,H,0,false);
        motion.prepare(program,W,H,0,true); // mode change forces new color storage
        motion.capture(false);
        motion.capture(true);
        for(float phase:new float[]{0f,.5f,1f}){
            motion.draw(phase);
            expect(Arrays.equals(original,read()),"10-bit ramp lost precision at "+phase);
        }
        glUniform1f(loc("uStrength"),.35f);
        motion.release();
        System.out.println("PASS HLG OES to RGB10_A2, 1024 levels/channel, endpoints and identical pair");
    }
    static void brokenTarget(QualityMotion motion) throws ReflectiveOperationException {
        motion.prepare(program,W,H,0,HLG);
        byte[] reference=direct(0);
        motion.capture(false);
        // Force a real GL_INVALID_FRAMEBUFFER_OPERATION on the next capture.
        int[] targets=(int[])field(motion,"targets");
        for(int i=0;i<2;i++){
            glBindFramebuffer(GL_FRAMEBUFFER,targets[i]);
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,0,0);
            expect(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE,"bad target");
        }
        glBindFramebuffer(GL_FRAMEBUFFER,0);
        restored();
        try {
            motion.capture(true,true);
            throw new AssertionError("bad target was not detected");
        } catch (IllegalStateException expected) {
            restored();
            motion.release();
        }
        restored();
        glDrawArrays(GL_TRIANGLES,0,3);
        expect(Arrays.equals(read(),reference),"spatial fallback");
    }
    static void noise(int seed, int base) {
        java.util.Random rng=new java.util.Random(seed);
        for (int i=0;i<W*H;i++) {
            byte level=(byte)(base+rng.nextInt(9)-4);
            for(int c=0;c<3;c++)pixels.set(JAVA_BYTE,4*i+c,level);
            pixels.set(JAVA_BYTE,4*i+3,(byte)255);
        }
        glActiveTexture(GL_TEXTURE0+8);
        run("glTexSubImage2D",GL_TEXTURE_2D,0,0,0,W,H,RGBA,PIXEL_TYPE,pixels);
        glActiveTexture(GL_TEXTURE0);
    }
    static byte[] plain(QualityMotion motion,int seed,int base) {
        // Compare exactly the same FBO path. Offscreen and window
        // rasterization may disagree at half-code rounding boundaries.
        noise(seed,base);
        motion.capture(false,false);
        motion.draw(1f);
        return read();
    }
    static long error(byte[] frame,int base) {
        long total=0;
        for (int i=0;i<W*H;i++) {
            int d=(frame[4*i]&255)-base;
            total+=d*d;
        }
        return total;
    }
    static void crop(int scale) {
        // Generate source and output at different resolutions by cropping
        // the visible OES image. History remains in output coordinates.
        float sx=(W/scale)/(float)W,sy=(H/scale)/(float)H;
        glUniform2f(loc("uRatio"),sx,sy);
        glUniform1f(loc("uStrength"),scale==1?.35f:1f);
        run("glUniformMatrix4fv",loc("uTransform"),1,(byte)0,
            mem.allocateArray(JAVA_FLOAT,sx,0,0,0, 0,sy,0,0, 0,0,1,0, 0,0,0,1));
        run("glUniform4f",loc("uBounds"),.5f/W,.5f/H,sx-.5f/W,sy-.5f/H);
    }
    static void temporal(QualityMotion motion,int scale) throws ReflectiveOperationException {
        // An independently changing noise field over flat material. Compare
        // against exactly the same spatial pass with temporal filtering off.
        crop(scale);
        glUniform1f(loc("uRestore"),1f);
        motion.prepare(program,W,H,0,false);
        int[] ids=((int[])field(motion,"textures")).clone();
        byte[] afterCut=plain(motion,314,217), afterDisable=plain(motion,478,217);
        for(int base:new int[]{36,115}) {
            byte[][] reference=new byte[7][];
            for(int i=0;i<7;i++)reference[i]=plain(motion,5700+i,base);
            motion.clearPair();
            byte[] previous=null;
            long direct=0,filtered=0;
            for(int i=0;i<7;i++) {
                noise(5700+i,base);
                byte[] raw=reference[i];
                boolean pair=i!=3;
                motion.capture(pair,true);
                restored();
                if(i!=0 && pair) {
                    motion.draw(0f);
                    expect(Arrays.equals(previous,read()),"only the previous corrected source may be sampled");
                    motion.draw(.5f);
                    read(); // Rendering a synthetic image must not overwrite either source.
                }
                motion.draw(1f);
                previous=read();
                if(i==0)expect(Arrays.equals(raw,previous),"stale image after clearPair");
                else {
                    direct+=error(raw,base); filtered+=error(previous,base);
                    if(!pair)expect(!Arrays.equals(previous,raw),"history on endpoint-only slot");
                }
                expect(ids.length==3 && Arrays.equals(ids,(int[])field(motion,"textures")),"no extra history target");
            }
            double n=(double)W*H*6;
            System.out.printf("SDR %dx%d to %dx%d level %d temporal noise RMS %.3f -> %.3f%n",
                    W/scale,H/scale,W,H,base,Math.sqrt(direct/n),Math.sqrt(filtered/n));
            expect(filtered<direct*.94,"noise reduction during interpolation");
            noise(314,217);
            motion.capture(true,true);motion.draw(1f);
            expect(Arrays.equals(read(),afterCut),"scene cut must reject earlier source");
            noise(478,217);
            motion.capture(true,false);motion.draw(1f);
            expect(Arrays.equals(read(),afterDisable),"disabled history");
        }
        motion.release();restored();
        glUniform1f(loc("uRestore"),0f);
        crop(1);
    }
    static void cycle(QualityMotion motion,int dir) throws ReflectiveOperationException {
        motion.prepare(program,W,H,2,HLG);
        restored();
        expect(motion.allocated(),"storage should be live");
        int[] t=((int[])field(motion,"textures")).clone(),f=((int[])field(motion,"targets")).clone();
        int flow=(int)field(motion,"flow"),mix=(int)field(motion,"mix");
        for(int i=0;i<3;i++) expect(valid("Texture",t[i])&&valid("Framebuffer",f[i]),"allocated");
        expect(valid("Program",flow)&&valid("Program",mix),"programs");
        byte[] previous=null;
        for(int step=0;step<7;step++) {
            int effort=new int[]{2,0,1,2,1,2,0}[step];
            motion.prepare(program,W,H,effort,HLG);
            int size=8+4*effort;
            expect((int)field(motion,"cols")==(W+size-1)/size &&
                   (int)field(motion,"rows")==(H+size-1)/size,"adaptive grid");
            expect(Arrays.equals(t,(int[])field(motion,"textures")) &&
                   Arrays.equals(f,(int[])field(motion,"targets")) &&
                   flow==(int)field(motion,"flow") && mix==(int)field(motion,"mix"),"storage reuse");
            if(step==4) motion.clearPair();
            boolean pair=step!=0 && step!=4;
            byte[] current=direct(dir*(4*step+(step>=4?100:0)));
            motion.capture(step!=0); // ask for a pair even after clearPair()
            restored();
            motion.draw(0f);
            expect(endpoint(read(),pair?previous:current),"previous endpoint "+step);
            if(pair) {
                motion.draw(.5f);
                double baseline=rms(previous,current,dir*2),mid=rms(previous,read(),dir*2);
                System.out.printf("dx=%d step=%d direct RMSE %.4f interpolated %.4f%n",4*dir,step,baseline,mid);
                expect(baseline>5 && mid<baseline*.4,"motion compensation");
            } else {
                motion.draw(.5f);
                expect(endpoint(read(),current),"stale vectors after reset");
            }
            motion.draw(1f);
            expect(endpoint(read(),current),"current endpoint "+step);
            egl("eglSwapBuffers",display,surface);
            previous=current;
        }
        motion.release();
        motion.release();
        expect(!motion.allocated(),"storage freed");
        restored();
        for(int i=0;i<3;i++) expect(!valid("Texture",t[i])&&!valid("Framebuffer",f[i]),"released");
        expect(!valid("Program",flow)&&!valid("Program",mix),"program cleanup");
    }
    static void fiveImages(QualityMotion motion) throws ReflectiveOperationException {
        expect(!motion.allocated(),"fresh motion ring");
        crop(2);
        glUniform1f(loc("uRestore"),1f);
        glUniform1i(loc("uBoost"),1);
        glUniform1i(loc("uMultiSr"),1);
        glUniform1i(loc("uAiSr"),1);
        motion.prepare(program,W,H,0,false);
        int[] old=new int[3],checker=new int[1];
        glGenFramebuffers(1,checker,0);
        glGenTextures(3,old,0);
        for(int i=0;i<3;i++){
            bind(5+i,GL_TEXTURE_2D,old[i]);
            glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,W,H);
        }
        glActiveTexture(GL_TEXTURE0);
        byte[][] expected=new byte[12][];
        for (int k=0;k<12;k++) {
            expect(motion.hasSource()==(k!=0),"real predecessor");
            if(k>=2) {
                int old2=motion.replaceDestination(old[2]);
                expect(old2!=0,"rotate");
                old[2]=old[1];old[1]=old[0];old[0]=old2;
            }
            int priors=Math.min(4,k);
            for(int i=0;i<3;i++){
                bind(5+i,GL_TEXTURE_2D,old[i]);
                if (i+2<=priors) {
                    glBindFramebuffer(GL_FRAMEBUFFER,checker[0]);
                    glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,old[i],0);
                    run("glReadPixels",0,0,W,H,RGBA,PIXEL_TYPE,pixels);
                    expect(Arrays.equals(expected[k-i-2],pixels.toArray(JAVA_BYTE)),"past real source "+(i+2));
                    glBindFramebuffer(GL_FRAMEBUFFER,0);
                }
            }
            glActiveTexture(GL_TEXTURE0);
            noise(200+k,96+k*2);
            glUniform1i(loc("uPastCount"),priors);
            expect(motion.capture(k>0,k>0)==(k>0),"history age one");
            motion.bindSource();
            run("glReadPixels",0,0,W,H,RGBA,PIXEL_TYPE,pixels);
            glBindFramebuffer(GL_FRAMEBUFFER,0);
            expected[k]=pixels.toArray(JAVA_BYTE);
            if(k>0){
                motion.draw(0);
                expect(Arrays.equals(expected[k-1],read()),"previous genuine source");
                motion.draw(.5f);
                read();
            }
            motion.draw(1);
            expect(Arrays.equals(expected[k],read()),"current genuine source");
        }
        glDeleteFramebuffers(1,checker,0);
        motion.release();
        glDeleteTextures(3,old,0);
        glUniform1i(loc("uBoost"),0);
        glUniform1i(loc("uMultiSr"),0);
        glUniform1i(loc("uAiSr"),0);
        glUniform1i(loc("uPastCount"),0);
        glUniform1f(loc("uRestore"),0);
        crop(1);
        restored();
        System.out.println("PASS rolling five real frames with interpolation and endpoint identity");
    }
    static void exactEndpoint(QualityMotion motion,boolean previous) throws ReflectiveOperationException {
        // The code ramp is a pass-through test. Also check moving, sharpened
        // full-size frames against the actual draw target, independent of the
        // slight texcoord difference between pbuffer and offscreen OES draws.
        if(!HLG) return;
        int[] targets=(int[])field(motion,"targets");
        int current=(int)field(motion,"index");
        byte[] output=read();
        glBindFramebuffer(GL_FRAMEBUFFER,targets[previous?1-current:current]);
        run("glReadPixels",0,0,W,H,RGBA,PIXEL_TYPE,pixels);
        glBindFramebuffer(GL_FRAMEBUFFER,0);
        restored();
        expect(Arrays.equals(output,pixels.toArray(JAVA_BYTE)),"motion altered 10-bit endpoint");
    }
    static void nativeFrame(QualityMotion motion) throws ReflectiveOperationException {
        byte[] previous=direct(0);
        motion.prepare(program,W,H,0,HLG);
        motion.capture(false);
        byte[] current=direct(4);
        int[] ids=((int[])field(motion,"textures")).clone();
        for(int effort=0;effort<=2;effort++){
            motion.prepare(program,W,H,effort,HLG);
            expect(Arrays.equals(ids,(int[])field(motion,"textures")),"UHD storage reuse");
            int w=(int)field(motion,"cols"), h=(int)field(motion,"rows");
            int size=16+8*effort;
            expect(w==(W+size-1)/size && h==(H+size-1)/size,"UHD grid");
            // Alternate the direction on the same two source frames.
            int dx=effort==1?-4:4;
            if(effort!=0)direct(effort==1?0:4);
            motion.capture(true);
            motion.draw(0f);
            exactEndpoint(motion,true);
            expect(endpoint(read(),previous),"previous full-resolution endpoint");
            motion.draw(.5f);
            double baseline=rms(previous,current,dx/2), mid=rms(previous,read(),dx/2);
            expect(baseline>5 && mid<baseline*.4,"UHD interpolation");
            motion.draw(1f);
            exactEndpoint(motion,false);
            expect(endpoint(read(),current),"current full-resolution endpoint");
            System.out.printf("%dx%d vectors %dx%d effort=%d direct %.4f midpoint %.4f%n",
                    W,H,w,h,effort,baseline,mid);
            byte[] tmp=previous;previous=current;current=tmp;
        }
        motion.release();
        restored();
    }
    public static void main(String[] args) throws ReflectiveOperationException {
        start();
        QualityMotion motion=new QualityMotion();
        if((long)W*H>2560L*1440)nativeFrame(motion);
        else {
            if(HLG) tenBitRamp(motion);
            cycle(motion,1);
            // Production drops its optional history texture when switching modes.
            glDeleteTextures(1,tex,1);
            history=tex[1]=0;
            if(!HLG)for(int scale=1;scale<=3;scale++)temporal(motion,scale);
            if(!HLG) fiveImages(motion);
            brokenTarget(motion);
            cycle(motion,-1);
        }
        glUseProgram(0);
        glDeleteProgram(program);
        glDeleteTextures(3,tex,0);
        egl("eglDestroyImageKHR",display,image);
        egl("eglMakeCurrent",display,NULL,NULL,NULL);
        egl("eglDestroySurface",display,surface);
        egl("eglDestroyContext",display,context);
        egl("eglTerminate",display);
        mem.close();
        if(HLG) System.out.printf("10-bit endpoint peak difference %d, max %d/%d pixels%n",maxDelta,maxCount,W*H);
        System.out.println("PASS "+(HLG?"HLG RGB10_A2":"SDR RGBA8")+" production QualityMotion + OES + QualityShader, grid changes, full endpoints, state, release");
    }
}
