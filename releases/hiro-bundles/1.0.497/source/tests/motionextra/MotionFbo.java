package app.hiro.mxplay;

import static android.opengl.GLES30.*;
import java.lang.foreign.*;
import static java.lang.foreign.ValueLayout.*;
import static java.lang.foreign.MemorySegment.NULL;
import java.util.Arrays;

/** Exercise the production Java render passes and real OES input on a surfaceless EGL display. */
public final class MotionFbo {
    static final int W=Integer.getInteger("width",321),H=Integer.getInteger("height",181);
    static final int OES=0x8d65,RGBA=0x1908,UBYTE=0x1401;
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
            0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038),config,1,count);
        expect(count.get(JAVA_INT,0)==1,"ES3 pbuffer config");
        MemorySegment cfg=config.get(ADDRESS,0);
        context=ptr("eglCreateContext",display,cfg,NULL,mem.allocateArray(JAVA_INT,0x3098,3,0x3038));
        surface=ptr("eglCreatePbufferSurface",display,cfg,mem.allocateArray(JAVA_INT,0x3057,W,0x3056,H,0x3038));
        egl("eglMakeCurrent",display,surface,surface,context);
        System.out.println(ptr("glGetString",0x1f01).reinterpret(512).getUtf8String(0));
        run("glDisable",0x0bd0); // Dither disabled as in QualityGl
        glViewport(0,0,W,H);
        glGenTextures(3,tex,0);
        bind(5,GL_TEXTURE_2D,tex[0]);
        glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,W,H);
        image=ptr("eglCreateImageKHR",display,context,0x30B1,MemorySegment.ofAddress(tex[0]),
            mem.allocateArray(JAVA_INT,0x30D2,1,0x3038));
        expect(image.address()!=0,"EGL image");
        history=tex[1];
        bind(1,GL_TEXTURE_2D,history);
        glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,1,1);
        bind(0,OES,tex[2]);
        run("glEGLImageTargetTexture2DOES",OES,image);
        program=glCreateProgram();
        compile(GL_VERTEX_SHADER,Vertex.CODE);
        compile(GL_FRAGMENT_SHADER,QualityShader.FRAGMENT);
        glLinkProgram(program);
        glGetProgramiv(program,GL_LINK_STATUS,new int[1],0);
        glUseProgram(program);
        glUniform1i(loc("uVideo"),0);
        glUniform1i(loc("uHistory"),1);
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
        get(0x0ba2);
        expect(Arrays.equals(state.toArray(JAVA_INT),new int[]{0,0,W,H}),"viewport");
        expect(glGetError()==0,"GL error");
    }
    static byte[] direct(int shift) {
        for(int y=0;y<H;y++) for(int i=0;i<W;i++){
            int x=i-shift,off=4*(y*W+i);
            int v=(int)(116+36*Math.sin(x*.193+y*.031)+25*Math.cos(y*.259+x*.066)
                +30*Math.sin(.32*x-.421*y)+19*Math.cos(.483*x+.38*y));
            for(int k=0;k<3;k++) pixels.set(JAVA_BYTE,off+k,(byte)v);
            pixels.set(JAVA_BYTE,off+3,(byte)255);
        }
        glActiveTexture(GL_TEXTURE0+5);
        run("glTexSubImage2D",GL_TEXTURE_2D,0,0,0,W,H,RGBA,UBYTE,pixels);
        glActiveTexture(GL_TEXTURE0);
        glDrawArrays(GL_TRIANGLES,0,3);
        return read();
    }
    static byte[] read() {
        run("glReadPixels",0,0,W,H,RGBA,UBYTE,pixels);
        restored();
        return pixels.toArray(JAVA_BYTE);
    }
    static double rms(byte[] previous,byte[] output,int shift) {
        double sum=0;
        for(int y=16;y<H-16;y++) for(int x=16;x<W-16;x++){
            int i=4*(y*W+x);
            int d=(previous[i-4*shift]&255)-(output[i]&255);
            sum+=d*d;
        }
        return Math.sqrt(sum/((H-32)*(W-32)));
    }
    static Object field(QualityMotion motion,String key) throws ReflectiveOperationException {
        var f=QualityMotion.class.getDeclaredField(key);
        f.setAccessible(true);
        return f.get(motion);
    }
    static void brokenTarget(QualityMotion motion) throws ReflectiveOperationException {
        motion.prepare(program,W,H);
        byte[] reference=direct(0);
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
            motion.capture(false);
            throw new AssertionError("bad target was not detected");
        } catch (IllegalStateException expected) {
            restored();
            motion.release();
        }
        restored();
        glDrawArrays(GL_TRIANGLES,0,3);
        expect(Arrays.equals(read(),reference),"spatial fallback");
    }
    static void cycle(QualityMotion motion,int dir) throws ReflectiveOperationException {
        motion.prepare(program,W,H,2);
        restored();
        expect(motion.allocated(),"storage should be live");
        int[] t=((int[])field(motion,"textures")).clone(),f=((int[])field(motion,"targets")).clone();
        int flow=(int)field(motion,"flow"),mix=(int)field(motion,"mix");
        for(int i=0;i<3;i++) expect(valid("Texture",t[i])&&valid("Framebuffer",f[i]),"allocated");
        expect(valid("Program",flow)&&valid("Program",mix),"programs");
        byte[] previous=null;
        for(int step=0;step<7;step++) {
            int effort=new int[]{2,0,1,2,1,2,0}[step];
            motion.prepare(program,W,H,effort);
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
            expect(Arrays.equals(read(),pair?previous:current),"previous endpoint "+step);
            if(pair) {
                motion.draw(.5f);
                double baseline=rms(previous,current,dir*2),mid=rms(previous,read(),dir*2);
                System.out.printf("dx=%d step=%d direct RMSE %.4f interpolated %.4f%n",4*dir,step,baseline,mid);
                expect(baseline>5 && mid<baseline*.4,"motion compensation");
            } else {
                motion.draw(.5f);
                expect(Arrays.equals(read(),current),"stale vectors after reset");
            }
            motion.draw(1f);
            expect(Arrays.equals(read(),current),"current endpoint "+step);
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
    static void nativeFrame(QualityMotion motion) throws ReflectiveOperationException {
        byte[] previous=direct(0);
        motion.prepare(program,W,H,0);
        motion.capture(false);
        byte[] current=direct(4);
        int[] ids=((int[])field(motion,"textures")).clone();
        for(int effort=0;effort<=2;effort++){
            motion.prepare(program,W,H,effort);
            expect(Arrays.equals(ids,(int[])field(motion,"textures")),"UHD storage reuse");
            int w=(int)field(motion,"cols"), h=(int)field(motion,"rows");
            int size=16+8*effort;
            expect(w==(W+size-1)/size && h==(H+size-1)/size,"UHD grid");
            // Alternate the direction on the same two source frames.
            int dx=effort==1?-4:4;
            if(effort!=0)direct(effort==1?0:4);
            motion.capture(true);
            motion.draw(0f);
            expect(Arrays.equals(read(),previous),"previous full-resolution endpoint");
            motion.draw(.5f);
            double baseline=rms(previous,current,dx/2), mid=rms(previous,read(),dx/2);
            expect(baseline>5 && mid<baseline*.4,"UHD interpolation");
            motion.draw(1f);
            expect(Arrays.equals(read(),current),"current full-resolution endpoint");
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
            cycle(motion,1);
            // Production drops its optional history texture when switching modes.
            glDeleteTextures(1,tex,1);
            history=tex[1]=0;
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
        System.out.println("PASS production QualityMotion + OES + QualityShader, grid changes, full endpoints, state, release");
    }
}
