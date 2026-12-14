"""Host tests for GL ownership, timing, event bursts and failures with Android fakes.
Usage: python3 test_lifecycle.py QualityGl.java QualityShader.java
"""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
import sys

sources = {
'app.hiro.mxplay.QualityPortrait':'''
    public static int probes, resets, closes;
    public float[] sample(int width,int height){
        assert android.opengl.GLES30.pr==1 && android.opengl.GLES30.boost!=0;
        assert android.opengl.GLES30.fb!=15;
        probes++;
        return new float[]{width*.5f,height*.5f,120,154};
    }
    public void close(){closes++;}
    public void reset(){resets++;}
''',
'app.hiro.mxplay.System':'''
    public static long now=1_000_000_000L, draw, swap;
    public static long nanoTime(){return now;}
''',
'android.os.Looper': '''
    static final Looper thread = new Looper();
    public static Looper myLooper(){return thread;}
''',
'android.os.Handler': '''
    public Runnable job, delayed; public long due;
    public boolean allow = true;
    public Looper getLooper(){return Looper.myLooper();}
    public boolean post(Runnable q){assert job==null; if(allow)job=q;return allow;}
    public void drain(){ Runnable r=job; job=null; if(r!=null)r.run(); }
    public boolean postDelayed(Runnable q,long delay) {
        assert delayed==null&&delay>=0;
        if(allow){delayed=q;due=app.hiro.mxplay.System.now+delay*1_000_000L;}
        return allow;
    }
    public void tick(){
        Runnable r=delayed;delayed=null;
        app.hiro.mxplay.System.now=Math.max(app.hiro.mxplay.System.now,due);
        if(r!=null)r.run();
    }
    public void removeCallbacks(Runnable q){if(job==q)job=null;if(delayed==q)delayed=null;}
''',
'android.opengl.EGLContext':'',
'android.opengl.EGLDisplay':'',
'android.opengl.EGLSurface':'',
'android.opengl.EGLConfig':'',
'android.graphics.PixelFormat':'public static final int RGBA_1010102=43;',
'android.opengl.EGLExt':'''
    public static final int EGL_OPENGL_ES3_BIT_KHR=64;
    public static long target;
    public static boolean eglPresentationTimeANDROID(EGLDisplay d,EGLSurface s,long n){target=n;return true;}
''',
'android.opengl.EGL14':'''
    public static final int EGL_DEFAULT_DISPLAY=0,EGL_OPENGL_ES_API=1,EGL_SURFACE_TYPE=2,
        EGL_WINDOW_BIT=4,EGL_RENDERABLE_TYPE=8,EGL_RED_SIZE=11,EGL_GREEN_SIZE=12,
        EGL_BLUE_SIZE=13,EGL_DEPTH_SIZE=14,EGL_STENCIL_SIZE=16,EGL_NONE=0,
        EGL_CONTEXT_CLIENT_VERSION=5,EGL_EXTENSIONS=7,EGL_WIDTH=8,EGL_HEIGHT=9,
        EGL_ALPHA_SIZE=17,EGL_NATIVE_VISUAL_ID=18;
    public static final EGLDisplay EGL_NO_DISPLAY=new EGLDisplay();
    public static final EGLSurface EGL_NO_SURFACE=new EGLSurface();
    public static final EGLContext EGL_NO_CONTEXT=new EGLContext();
    public static int active,surfaces,contexts,swaps,width=1920,height=1080;
    public static boolean swap=true, setup=true;
    public static boolean hlg;
    public static int fault;
    static EGLConfig packed;
    public static EGLDisplay eglGetDisplay(int i){return new EGLDisplay();}
    public static boolean eglInitialize(Object... args){active++;return true;}
    public static boolean eglBindAPI(int i){return true;}
    public static boolean eglChooseConfig(EGLDisplay d,int[]a,int o,EGLConfig[]c,int j,int n,int[]b,int k){
        int fields=0;
        for(int i=o;a[i]!=EGL_NONE;i+=2) {
            if(a[i]==EGL_RED_SIZE||a[i]==EGL_GREEN_SIZE||a[i]==EGL_BLUE_SIZE){
                assert a[i+1]==(hlg?10:8);fields++;
            }
            if(a[i]==EGL_ALPHA_SIZE){assert a[i+1]==(hlg?2:0);fields++;}
        }
        assert fields==4;
        if(fault==2) {b[k]=0;return false;}
        // An unsuitable FP16 window appears before the real packed format.
        b[k]=hlg?2:1;assert n>=b[k];c[j]=new EGLConfig();
        if(hlg) c[j+1]=packed=new EGLConfig();
        return true;
    }
    public static boolean eglGetConfigAttrib(EGLDisplay d,EGLConfig c,int key,int[]b,int i){
        assert hlg;
        if(key==EGL_NATIVE_VISUAL_ID)b[i]=c!=packed?22:fault==3?1:43;
        else if(key==EGL_ALPHA_SIZE)b[i]=fault==4?8:2;
        else b[i]=fault==5&&key==EGL_GREEN_SIZE?8:10;
        return true;
    }
    public static EGLContext eglCreateContext(Object... args){contexts++;GLES30.begin();return new EGLContext();}
    public static EGLSurface eglCreateWindowSurface(EGLDisplay d,EGLConfig c,Object out,int[]a,int i){
        if(hlg){assert c==packed&&a[i]==0x309D&&a[i+1]==0x3540&&a[i+2]==EGL_NONE;}
        else assert a[i]==EGL_NONE;
        if(!setup||fault==6)return EGL_NO_SURFACE;surfaces++;return new EGLSurface();
    }
    public static String eglQueryString(Object... args){
        return "EGL_ANDROID_presentation_time EGL_EXT_gl_colorspace_bt2020_hlg"+(fault==1?"_other":"");
    }
    public static boolean eglMakeCurrent(Object... args){return true;}
    public static boolean eglQuerySurface(EGLDisplay d,EGLSurface s,int key,int[]v,int off){
        if(key==0x309D){assert hlg;v[off]=fault==7?0x308A:0x3540;return fault!=8;}
        v[off]=key==EGL_WIDTH?width:height;return true;
    }
    public static boolean eglSwapBuffers(Object... args){swaps++;app.hiro.mxplay.System.now+=app.hiro.mxplay.System.swap;return swap;}
    public static void eglDestroySurface(Object... args){surfaces--;}
    public static void eglDestroyContext(Object... args){contexts--;}
    public static void eglTerminate(Object... args){active--;}
    public static void eglReleaseThread(){}
''',
'android.opengl.GLES11Ext':'''public static final int GL_TEXTURE_EXTERNAL_OES=36197;''',
'android.opengl.GLES30':'''
    public static final int GL_VERTEX_SHADER=1,GL_FRAGMENT_SHADER=2,GL_LINK_STATUS=3,GL_TRUE=1,
        GL_TEXTURE0=4,GL_TEXTURE_MIN_FILTER=5,GL_LINEAR=6,GL_TEXTURE_MAG_FILTER=7,
        GL_TEXTURE_WRAP_S=8,GL_TEXTURE_WRAP_T=9,GL_CLAMP_TO_EDGE=10,GL_NO_ERROR=0,
        GL_COMPILE_STATUS=11,GL_TRIANGLES=12,GL_DITHER=13,GL_TEXTURE1=GL_TEXTURE0+1,
        GL_TEXTURE_2D=15, GL_NEAREST=16, GL_RGB8=17,GL_FRAMEBUFFER=18,GL_COLOR_ATTACHMENT0=19,GL_FRAMEBUFFER_COMPLETE=20,GL_RGBA8=21,
        GL_MAX_TEXTURE_SIZE=22,GL_MAX_VIEWPORT_DIMS=23,GL_RGB10_A2=0x8059,
        GL_RED_BITS=3410,GL_GREEN_BITS=3411,GL_BLUE_BITS=3412,GL_ALPHA_BITS=3413;
    public static int cap=4096,capW=4096,capH=4096;
    public static void glGetIntegerv(int key,int[] a,int i) {
        if(key==GL_MAX_TEXTURE_SIZE)a[i]=cap;
        else if(key>=GL_RED_BITS&&key<=GL_ALPHA_BITS){
            assert EGL14.hlg;
            a[i]=EGL14.fault==9+key-GL_RED_BITS?8:key==GL_ALPHA_BITS?2:10;
        }
        else {assert key==GL_MAX_VIEWPORT_DIMS;a[i]=capW;a[i+1]=capH;}
    }
    public static int nextProgram,pr,fb,prev,curr,grid,captures,flows,mixes,generated,allocs,textures,buffers,last,programs;
    public static float phase;
    public static int effort,cols,rows;
    static int tile(int level){
        return (8+4*level)*(EGL14.width*EGL14.height>2560*1440?2:1);
    }
    public static int boost,prior,extra,stamp,ringMode,flowBoundary,mixBoundary;
    public static float split,faceRadius;
    public static final int[] ancestors=new int[3], attachment=new int[16], age=new int[32];
    public static final boolean[] live=new boolean[32];
    public static void begin(){
        for(boolean x:live)assert !x;
        stamp=boost=prior=extra=ringMode=0;split=faceRadius=0;
        multi=ai=0;enhanced=false;nextProgram=pr=fb=last=0;prev=curr=grid=0;}
    public static void glGenFramebuffers(int n,int[] a,int i){
        assert n==3&&buffers==0;buffers=3;
        for(int k=0;k<n;k++)a[i+k]=k+13;
    }
    public static void glBindFramebuffer(int target,int id){
        assert target==GL_FRAMEBUFFER&&(id==0||id>=13&&id<=15);
        fb=id;
    }
    public static void glFramebufferTexture2D(int target,int attachment,int tex,int id,int level){
        assert target==GL_FRAMEBUFFER&&attachment==GL_COLOR_ATTACHMENT0&&tex==GL_TEXTURE_2D&&level==0;
        assert id==fb-10 || (ringMode==2 && live[id] && fb!=15);
        GLES30.attachment[fb]=id;
    }
    public static int glCheckFramebufferStatus(int target){return simulate==5?0:GL_FRAMEBUFFER_COMPLETE;}
    public static void glDeleteFramebuffers(int n,int[] a,int i){
        assert n==3&&fb==0;
        if(a[i]!=0){assert buffers==3;buffers=0;}
    }
    public static void glDeleteProgram(int p){
        if(p==1){assert pr==0 && nextProgram==1 && enhanced && simulate>=9;nextProgram=0;enhanced=false;retries++;return;}
        assert p>1&&p!=pr;programs--;
    }
    public static int sharedHistory,reuses,multi,ai,srPass,aiPass,retries;
    public static boolean enhanced;
    public static float restore;
    public static int unit,historyId,created,deleted,writes,matrixUpdates,video,history,historyMode,
       anime,tier,glError,draws,writtenDraw;
    public static int simulate;  // 1 storage, 2 copy, 3 name, 4 pair storage, 5 FBO,
                                 // 6 motion shader, 7 flow, 8 mix
    public static boolean written;
    static void sameWindow(int w,int h){assert w==EGL14.width&&h==EGL14.height;}
    public static float dx,dy,x0,y0,x1,y1,rx,ry,gain;
    public static boolean compile=true, driverDither;
    public static void glViewport(int x,int y,int w,int h){
        if(fb==15){
            int s=tile(effort);
            assert x==0&&y==0&&w==cols&&h==rows;
            assert w==(EGL14.width+s-1)/s&&h==(EGL14.height+s-1)/s;
            return;
        }
        sameWindow(w,h);
        if(pr!=0)return;
        driverDither=true;
        assert historyId==0;
        video=history=historyMode=anime=tier=-1;
        written=false;
    }
    public static void glDisable(int cap){assert cap==GL_DITHER;driverDither=false;}
    public static int glCreateProgram(){
        if(nextProgram>0)programs++;
        int id=++nextProgram;
        if(id>1){if((id&1)==0)flowBoundary=0;else mixBoundary=0;}
        return id;
    }
    public static int glCreateShader(int type){return 1;}
    public static void glShaderSource(int id,String code){
        if(code.contains("samplerExternalOES")) {
            assert code.contains("#define HIRO_HLG")==EGL14.hlg;
            enhanced=!EGL14.hlg && !code.contains("#define HIRO_BASE");
            if(enhanced) assert code.contains("hiroAi(")&&code.contains("hiroMulti(");
            for(String name:new String[]{"uTexel","uBounds","uRatio","uStrength","uVideo","uHistory","uUseHistory","uAnime","uTier"})assert code.contains(name);
        }
    }
    public static void glCompileShader(Object... args){}
    public static void glGetShaderiv(int p,int s,int[]o,int i){o[i]=compile&&(simulate!=6||nextProgram<=1)&&!(enhanced&&simulate==9)?1:0;}
    public static void glAttachShader(Object... args){}
    public static void glDeleteShader(Object... args){}
    public static void glLinkProgram(Object... args){}
    public static void glGetProgramiv(int p,int s,int[]o,int i){o[i]=enhanced&&simulate==10?0:1;}
    public static void glUseProgram(int id){pr=id;}
    public static int glGetUniformLocation(int pr,String name){
        switch(name){
            case "uRatio":return 2;
            case "uStrength":return 3;
            case "uTexel":return 4;
            case "uTransform":case "uBounds":return 1;
            case "uVideo":return 5;
            case "uHistory":return 6;
            case "uUseHistory":return 7;
            case "uAnime":return 8;
            case "uTier":return 9;
            case "uPrev":return 10;
            case "uNext":return 11;
            case "uFlow":return 12;
            case "uPhase":return 13;
            case "uEffort":return 14;
            case "uExtent":return 15;
            case "uRestore":assert !EGL14.hlg;return 16;
            case "uBoost":assert !EGL14.hlg;return 19;
            case "uCompareX":assert !EGL14.hlg;return 20;
            case "uBoundary":assert pr>=2;return 26;
            case "uFace":assert enhanced;return 21;
            case "uPastCount":assert enhanced;return 22;
            case "uPast2":assert enhanced;return 23;
            case "uPast3":assert enhanced;return 24;
            case "uPast4":assert enhanced;return 25;
            case "uMultiSr":assert enhanced;return 17;
            case "uAiSr":assert enhanced;return simulate==11?-1:18;
            default:return -1;
        }
    }
    public static void glUniform1i(int u,int k){
        if (u==5) video=k;
        else if(u==6) history=k;
        else if(u==7) historyMode=k;
        else if(u==8) anime=k;
        else if(u==9) tier=k;
        else if(u==26){
            assert pr>=2&&(k==0||k==EGL14.width/2);
            if((pr&1)==0)flowBoundary=k;else mixBoundary=k;
        }
        else if(u==19){assert pr==1&&k>=0&&k<=2;boost=k;}
        else if(u==22){assert pr==1&&k>=0&&k<=4;prior=k;}
        else if(u>=23&&u<=25){assert pr==1&&k==u-18;}
        else if(u==17) {assert enhanced && pr==1;multi=k;}
        else if(u==18) {assert enhanced && pr==1;ai=k;}
        else if(u>=10&&u<=12){assert k==u-8&&pr>=2;}
        else if(u==14){assert k>=0&&k<=2&&pr>=2&&pr%2==0;effort=k;}
        else throw new AssertionError();
    }
    public static void glUniform1f(int u,float k){
        if(u==20){assert k==0||k==EGL14.width/2;split=k;return;}
        if(u==16){assert pr==1&&k>=0&&k<=1;restore=k;return;}
        if(u==13){assert pr>=3&&k>0&&k<=1;phase=k;return;}
        assert u==3&&k>=.35f&&k<=1;gain=k;
    }
    public static final float[] lastUV=new float[16];
    public static void glUniformMatrix4fv(int u,int count,boolean transposed,float[] values,int i){
        assert u==1&&count==1&&!transposed;
        java.lang.System.arraycopy(values,i,lastUV,0,16);
        matrixUpdates++;
    }
    public static void glUniform2f(int u,float x,float y){
        if(u==15){assert pr>=3&&pr%2==1;cols=(int)x;rows=(int)y;return;}
        if(u==2){rx=x;ry=y;}else{assert u==4;dx=x;dy=y;}
    }
    public static void glUniform4f(int u,float x,float y,float z,float w){if(u==21){faceRadius=z;return;}x0=x;y0=y;x1=z;y1=w;}
    public static void glActiveTexture(int i){assert i==GL_TEXTURE0||i==GL_TEXTURE1||i>=GL_TEXTURE0+2&&i<=GL_TEXTURE0+7;unit=i;}
    public static void glGenTextures(int n,int[]a,int i){
        if(n==3 && (textures!=0 || historyId!=0)){
            assert extra==0 && boost>0;
            extra=3;ringMode=textures!=0?2:1;
            int id=6;
            for(int k=0;k<n;k++) {
                while(live[id])id++;
                a[i+k]=id;live[id]=true;
            }
            return;
        }
        if(n==3){
            assert textures==0&&historyId==0;
            int id=3;
            for(int k=0;k<n;k++){
                assert !live[id];a[i+k]=id;live[id++]=true;
            }
            textures=3;last=0;allocs++;return;
        }
        assert n==1&&textures==0;
        if(unit==GL_TEXTURE0){a[i]=1;return;}
        assert unit==GL_TEXTURE1&&historyId==0;
        if(simulate==3){a[i]=0;glError=1285;return;}
        created++;
        int name=2;
        while(live[name]) name++;
        a[i]=historyId=name;live[name]=true;
    }
    public static void glDeleteTextures(int n,int[]a,int i){
        if(n==3){
            if(a[i]!=0){
                if(a[i+2]==5){assert textures==3;textures=0;}
                else {assert extra==3;extra=ringMode=0;}
                for(int k=0;k<3;k++){assert live[a[i+k]];live[a[i+k]]=false;}
            }
            return;
        }
        assert n==1&&historyId!=0&&a[i]==historyId && live[a[i]];
        live[a[i]]=false;
        historyId=0;deleted++;written=false;
    }
    public static void glBindTexture(int target,int id){
        if(target==GL_TEXTURE_2D){
            if(unit==GL_TEXTURE1){
                if (historyId!=0){
                    assert (id==historyId || ringMode==1)&&live[id] && sharedHistory==0;
                    historyId=id;return;
                }
                assert historyId==0 && textures==3 && (id==0 || live[id]);
                sharedHistory=id; return;
            }
            if(unit>=GL_TEXTURE0+5){
                assert live[id] && extra==3;
                ancestors[unit-GL_TEXTURE0-5]=id;return;
            }
            assert textures==3&&live[id];
            if(unit==GL_TEXTURE0+2)prev=id;
            else if(unit==GL_TEXTURE0+3)curr=id;
            else {assert unit==GL_TEXTURE0+4;grid=id;}
        }
        else assert target==36197&&id==1&&unit==GL_TEXTURE0;
    }
    public static void glTexParameteri(int target,int key,int value){
        if(target==GL_TEXTURE_2D){
            assert value==((key==GL_TEXTURE_WRAP_S||key==GL_TEXTURE_WRAP_T)?GL_CLAMP_TO_EDGE:
                    unit==GL_TEXTURE1||unit>=GL_TEXTURE0+5&&ringMode==1?GL_NEAREST:GL_LINEAR);
        }
    }
    public static void glTexStorage2D(int target,int levels,int format,int w,int h){
        if(unit>=GL_TEXTURE0+5){
            assert extra==3&&levels==1&&format==(ringMode==1?GL_RGB8:GL_RGBA8);
            sameWindow(w,h);
            if(simulate==12)glError=1285;
            return;
        }
        if(unit!=GL_TEXTURE1){
            assert target==GL_TEXTURE_2D&&levels==1&&textures==3;
            assert format==(EGL14.hlg&&unit!=GL_TEXTURE0+4?GL_RGB10_A2:GL_RGBA8);
            if(unit==GL_TEXTURE0+4){
                int s=tile(0);
                assert w==(EGL14.width+s-1)/s&&h==(EGL14.height+s-1)/s;
            }
            else sameWindow(w,h);
            if(simulate==4)glError=1285;
            return;
        }
        assert target==GL_TEXTURE_2D&&levels==1&&format==(EGL14.hlg?GL_RGB10_A2:GL_RGB8)&&live[historyId];
        sameWindow(w,h);
        if(simulate==1)glError=1285;
    }
    public static void glCopyTexSubImage2D(int target,int level,int a,int b,int x,int y,int w,int h){
        assert target==GL_TEXTURE_2D&&level==0&&a==0&&b==0&&x==0&&y==0;
        assert tier==0&&unit==GL_TEXTURE1&&live[historyId]&&writtenDraw!=draws;
        assert draws==EGL14.swaps+1;
        age[historyId]=stamp;
        sameWindow(w,h);
        if(simulate==2){glError=1282;return;}
        writes++;writtenDraw=draws;written=true;
    }
    public static int glGetError(){int e=glError;glError=0;return e;}
    public static void glDrawArrays(Object... args){
        assert !driverDither&&video==0&&history==1;
        if (pr==1) {
            if(enhanced && boost!=0 && historyMode!=0){
                assert prior>=1;
                int first=fb==0?historyId:sharedHistory;
                assert live[first]&&age[first]==stamp;
                for(int a=0;a<prior-1;a++){
                    int id=ancestors[a];
                    assert live[id]&&age[id]==stamp-1-a;
                    assert fb==0 || attachment[fb]!=id;
                }
            }
            stamp++;
        }
        if (pr==1 && (multi!=0 || ai!=0)) {
            assert enhanced && !EGL14.hlg && restore>0 && tier==0 && rx<=.800001f && ry<=.800001f;
            if (multi==1 && historyMode==1) srPass++;
            if (ai==1) aiPass++;
        }
        if(pr>=2)assert flowBoundary==split && mixBoundary==split;
        if(pr>=2&&pr%2==0){
            assert fb==15&&prev!=curr&&last==curr&&grid==5&&textures==3&&buffers==3;
            if(simulate==7){glError=1282;return;}
            flows++;app.hiro.mxplay.System.now+=app.hiro.mxplay.System.draw;return;
        }
        assert unit==GL_TEXTURE0;
        if(pr>=3){
            assert fb==0&&last==curr&&grid==5&&textures==3&&buffers==3;
            if(simulate==8){glError=1282;return;}
            mixes++;if(phase<1){assert prev!=curr;generated++;}
        }else if(fb!=0){
            assert pr==1&&(fb==13||fb==14)&&last!=attachment[fb];
            if (historyMode!=0) {
                assert historyMode==1 && sharedHistory==last && historyId==0 && tier==0 && restore>0;
                assert !EGL14.hlg && sharedHistory!=attachment[fb];
                reuses++;
            } else assert sharedHistory==0;
            last=attachment[fb];age[last]=stamp;captures++;
            app.hiro.mxplay.System.now+=app.hiro.mxplay.System.draw;return;
        }
        assert anime>=0&&anime<=1&&tier>=0&&tier<=2;
        assert historyMode==0||(historyMode==1&&written&&live[historyId]&&tier==0);
        draws++;app.hiro.mxplay.System.now+=app.hiro.mxplay.System.draw;
    }
''',
'android.graphics.SurfaceTexture':'''
    public interface OnFrameAvailableListener {void onFrameAvailable(SurfaceTexture t);}
    public OnFrameAvailableListener listener;
    public int updates, released, tag=281083904;
    public boolean flip;
    public float[] producer;
    public int encodedW,encodedH;
    public SurfaceTexture(int id){}
    public void setDefaultBufferSize(int w,int h){
        assert w==1280&&h==720||w==3840&&h==2160||w==2160&&h==3840||w==1080&&h==1920;
        encodedW=w;encodedH=h;
    }
    public void setOnFrameAvailableListener(OnFrameAvailableListener l,android.os.Handler h){listener=l;}
    public void setOnFrameAvailableListener(OnFrameAvailableListener l){listener=l;}
    public void updateTexImage(){assert android.opengl.GLES30.unit==android.opengl.GLES30.GL_TEXTURE0;updates++;}
    public void release(){released++;}
    public int getDataSpace(){return tag;}
    public long pts=12; public long getTimestamp(){return pts;}
    public void getTransformMatrix(float[]m){
        if(producer!=null){java.lang.System.arraycopy(producer,0,m,0,16);return;}
        java.util.Arrays.fill(m,0);
        if(!flip){m[0]=1;m[5]=-1;m[13]=1;}
        else {m[1]=0.5f;m[4]=-0.5f;m[12]=.75f;m[13]=.25f;}
        m[10]=m[15]=1;
    }
''',
'android.view.Surface':'''
    public android.graphics.SurfaceTexture t;
    public int releases;
    public Surface(android.graphics.SurfaceTexture t){this.t=t;}
    public boolean isValid(){return releases==0;}
    public void release(){releases++;}
''',
'android.hardware.DataSpace':'''
    public static final int STANDARD_BT2020=393216,TRANSFER_HLG=33554432;
    public static final int STANDARD_BT601_625=131072,STANDARD_BT601_625_UNADJUSTED=196608,
        STANDARD_BT601_525=262144,STANDARD_BT601_525_UNADJUSTED=327680;
    public static final int STANDARD_BT709=65536,STANDARD_UNSPECIFIED=0,TRANSFER_SMPTE_170M=12582912,
      TRANSFER_SRGB=8388608,TRANSFER_GAMMA2_2=16777216,TRANSFER_UNSPECIFIED=0,
      RANGE_FULL=134217728,RANGE_LIMITED=268435456,RANGE_UNSPECIFIED=0;
    public static int getRange(int d){return d&(7<<27);}
    public static int getTransfer(int d){return d&(31<<22);}
    public static int getStandard(int d){return d&(63<<16);}
''',
'app.hiro.mxplay.TestGl':'''
    static final android.os.Handler handler=new android.os.Handler();
    static final android.view.Surface output=new android.view.Surface(null);
    static int errors, first;
    static android.view.Surface open(QualityGl q){
        errors=first=0;
        return q.open(output,1280,720,handler,()->errors++,()->first++);
    }
    static void closed(QualityGl q) {
        q.close();q.close();
        assert android.opengl.EGL14.surfaces==0&&android.opengl.EGL14.contexts==0&&android.opengl.EGL14.active==0;
        assert output.releases==0 && handler.job==null && handler.delayed==null;
        assert android.opengl.GLES30.textures==0&&android.opengl.GLES30.buffers==0&&android.opengl.GLES30.programs==0;
        assert q.motionRate()==0 && !q.detailEligible();
        for(boolean used:android.opengl.GLES30.live)assert !used;
        assert android.opengl.GLES30.historyId==0&&android.opengl.GLES30.created==android.opengl.GLES30.deleted;
    }
    static void near(float a,float b){assert Math.abs(a-b)<0.000001;}
    static void stop(QualityGl q,android.view.Surface in){
        closed(q);
        assert in.releases==1&&in.t.released==1&&in.t.listener==null;
    }
    static void pump(QualityGl q,android.view.Surface in,int count,int callbacks,long workMs,long waitMs,long idleMs) {
        System.draw=workMs*1_000_000L;System.swap=waitMs*1_000_000L;
        for(int i=0;i<count;i++){
            System.now+=idleMs*1_000_000L;
            in.t.pts+=(idleMs+workMs+waitMs)*1_000_000L;
            for(int j=0;j<callbacks;j++)q.onFrameAvailable(in.t);
            handler.drain();
        }
    }
    static void overload(){
        QualityGl q=new QualityGl(); q.cadence(60);
        android.view.Surface in=open(q);
        pump(q,in,120,1,2,80,0);   // VSync-only waits.
        pump(q,in,80,2,2,14,0);    // Fast burst handling.
        pump(q,in,80,2,16,19,50);  // Idle between frames.
        pump(q,in,9,2,20,7,1);
        pump(q,in,1,2,20,7,2_000); // Pause then resume.
        pump(q,in,9,2,20,7,1);
        assert first==1&&errors==0&&q.tier()==0;
        pump(q,in,12,2,20,7,1);
        assert q.tier()==1&&android.opengl.GLES30.tier==1&&android.opengl.GLES30.historyMode==0&&errors==0;
        int copies=android.opengl.GLES30.writes;
        pump(q,in,28,2,20,7,1);
        assert q.tier()==2&&android.opengl.GLES30.tier==2&&android.opengl.GLES30.historyMode==0&&errors==0;
        pump(q,in,80,2,20,7,1);
        assert errors==1&&android.opengl.GLES30.writes==copies;
        int count=in.t.updates;
        pump(q,in,8,2,12,15,1);
        assert errors==1&&first==1&&in.t.updates==count;
        stop(q,in);
        q=new QualityGl();q.cadence(60);in=open(q);
        pump(q,in,1,1,110,0,0);    // Cold start.
        for(int i=0;i<20;i++){
            pump(q,in,1,1,70,0,1);
            pump(q,in,18,1,5,2,9); // Allow recovery from each stall.
        }
        assert errors==0&&first==1&&q.tier()==0;
        pump(q,in,60,1,68,0,1);
        assert errors==1&&first==1;
        stop(q,in);
        System.draw=System.swap=0;
    }
    static void history(){
        int allocated=android.opengl.GLES30.created, matrices=android.opengl.GLES30.matrixUpdates;
        QualityGl q=new QualityGl();q.cadence(30);
        android.view.Surface in=open(q);
        pump(q,in,1,1,3,2,28);
        assert android.opengl.GLES30.historyMode==0&&android.opengl.GLES30.anime==0;
        pump(q,in,50,1,3,2,28);
        assert android.opengl.GLES30.historyMode==1&&android.opengl.GLES30.created==allocated+1&&android.opengl.GLES30.matrixUpdates==matrices+1;
        assert q.stats().contains(" fps")&&q.stats().contains("GPU");
        q.resetHistory();
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        q.anime(true);
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0&&android.opengl.GLES30.anime==1;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        in.t.pts-=200_000_000L;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        in.t.pts+=400_000_000L;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        System.now+=500_000_000L;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        in.t.flip=true;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0&&android.opengl.GLES30.matrixUpdates==matrices+2;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        in.t.tag=142671872;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        pump(q,in,1,2,3,2,28);assert android.opengl.GLES30.historyMode==0;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        q.cadence(0);q.cadence(30);
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==0;
        pump(q,in,1,1,3,2,28);assert android.opengl.GLES30.historyMode==1;
        int written=android.opengl.GLES30.writes;
        q.cadence(0);pump(q,in,1,1,3,2,28);
        assert android.opengl.GLES30.historyMode==0&&android.opengl.GLES30.writes==written;
        q.cadence(30);q.thermal(1);pump(q,in,1,1,3,2,28);
        assert android.opengl.GLES30.historyMode==0&&android.opengl.GLES30.tier==1&&android.opengl.GLES30.writes==written;
        q.thermal(2);pump(q,in,400,1,3,2,28);
        assert android.opengl.GLES30.tier==2&&q.tier()==2&&android.opengl.GLES30.writes==written;
        q.thermal(0);pump(q,in,180,1,3,2,28);
        assert q.tier()==0&&android.opengl.GLES30.writes>written; // thermal limits lifted independently
        pump(q,in,160,1,3,2,28);
        assert android.opengl.GLES30.tier==0&&android.opengl.GLES30.historyMode==1&&android.opengl.GLES30.writes>written&&android.opengl.GLES30.created==allocated+1;
        assert first==1&&errors==0;
        stop(q,in);
        for(int i=1;i<=3;i++){
            q=new QualityGl();q.cadence(30); android.opengl.GLES30.simulate=i;in=open(q);
            allocated=android.opengl.GLES30.created; written=android.opengl.GLES30.writes;
            pump(q,in,160,1,3,2,28);
            assert first==1&&errors==0&&android.opengl.GLES30.tier==1&&android.opengl.GLES30.historyMode==0;
            assert android.opengl.GLES30.writes==written&&android.opengl.GLES30.created==(allocated+(i==3?0:1));
            stop(q,in);
        }
        android.opengl.GLES30.simulate=0;
        q=new QualityGl();q.thermal(1);in=open(q);
        allocated=android.opengl.GLES30.created; written=android.opengl.GLES30.writes;
        pump(q,in,40,1,3,2,28);
        assert android.opengl.GLES30.tier==1&&android.opengl.GLES30.historyMode==0&&android.opengl.GLES30.writes==written&&android.opengl.GLES30.created==allocated;
        stop(q,in);
    }
    static void feed(QualityGl q,android.view.Surface in,long when,long pts){
        assert when>=System.now;
        System.now=when;in.t.pts=pts;
        q.onFrameAvailable(in.t);handler.drain();
    }
    static void superResolution() {
        for(int w:new int[]{1280,1599,1600,1920,2560}) {
            android.opengl.EGL14.width=w;android.opengl.EGL14.height=(int)Math.round(720.0*w/1280);
            QualityGl q=new QualityGl();q.cadence(30);q.monitor(true);q.restoration(.8f);
            android.view.Surface in=open(q);
            boolean scaled=w>=1600;
            assert android.opengl.GLES30.enhanced==scaled;
            int old=android.opengl.GLES30.srPass, ai=android.opengl.GLES30.aiPass;
            pump(q,in,1,1,3,2,28);
            assert android.opengl.GLES30.srPass==old && !q.hud(0).contains("複数フレーム");
            pump(q,in,2,1,3,2,28);
            assert android.opengl.GLES30.srPass==old+(scaled?2:0) && android.opengl.GLES30.aiPass==ai;
            assert q.hud(0).contains("複数フレーム超解像")==scaled:q.hud(0);
            q.superResolution(true,true);
            pump(q,in,1,1,3,2,28);
            assert android.opengl.GLES30.historyMode==0 && !q.hud(0).contains("複数フレーム");
            assert q.hud(0).contains("AI超解像")==scaled;
            pump(q,in,1,1,3,2,28);
            assert q.hud(0).contains("複数フレーム＋AI超解像")==scaled;
            q.superResolution(false,true);
            pump(q,in,2,1,3,2,28);
            assert android.opengl.GLES30.aiPass==ai+(scaled?4:0);
            assert android.opengl.GLES30.srPass==old+(scaled?3:0);
            q.thermal(1);pump(q,in,1,1,3,2,28);
            assert android.opengl.GLES30.multi==0 && android.opengl.GLES30.ai==0 && !q.hud(0).contains("AI超解像");
            q.thermal(0);q.superResolution(false,false);
            pump(q,in,3,1,3,2,28);
            assert android.opengl.GLES30.aiPass==ai+(scaled?4:0) && !q.hud(0).contains("超解像");
            assert first==1 && errors==0;stop(q,in);
        }
        android.opengl.EGL14.width=1920;android.opengl.EGL14.height=1080;
        for(int failure=9;failure<12;failure++){
            int old=android.opengl.GLES30.retries;
            android.opengl.GLES30.simulate=failure;
            QualityGl q=new QualityGl();q.cadence(30);q.monitor(true);q.restoration(1f);
            q.superResolution(true,true);
            android.view.Surface in=open(q);
            pump(q,in,3,1,3,2,28);
            assert android.opengl.GLES30.retries==old+1 && !android.opengl.GLES30.enhanced;
            assert first==1 && errors==0 && q.hud(0).contains("超解像非対応") && q.hud(0).contains("強め");
            stop(q,in);
        }
        android.opengl.GLES30.simulate=0;
    }
    static void restorePlayback() {
        System.draw=System.swap=0;
        for(int goal:new int[]{60,120}) {
            QualityGl q=new QualityGl();q.restoration(.9f);q.motion(goal);q.monitor(true);q.cadence(30);
            android.view.Surface in=open(q);
            int history=android.opengl.GLES30.reuses;
            int sr=android.opengl.GLES30.srPass,ai=android.opengl.GLES30.aiPass;
            q.superResolution(true,true);
            int allocations=android.opengl.GLES30.created;
            long anchor=System.now+100_000_000L;
            int n=0;
            for(;n<35;n++){
                feed(q,in,anchor+33333333L*n,500000000000L+33333333L*n);
                while(handler.delayed!=null) handler.tick();
                assert android.opengl.GLES30.historyMode==0 && android.opengl.GLES30.sharedHistory==0;
            }
            near(android.opengl.GLES30.restore,.9f);
            assert android.opengl.GLES30.reuses==history+34 && allocations==android.opengl.GLES30.created;
            assert android.opengl.GLES30.srPass==sr+34 && android.opengl.GLES30.aiPass==ai+35;
            assert q.hud(goal).contains("複数フレーム＋AI超解像");
            String status=q.hud(goal);
            assert status.contains("低画質補正　強め") && status.contains("動作中") && status.split("\\n").length<=6:status;
            q.resetHistory();
            int old=android.opengl.GLES30.reuses;
            for(int heat:new int[]{0,1,2,0,0}) {
                q.thermal(heat);
                feed(q,in,anchor+33333333L*n,500000000000L+33333333L*n);n++;
                while(handler.delayed!=null) handler.tick();
                near(android.opengl.GLES30.restore,heat==0?.9f:heat==1?.495f:0f);
                if(n<40)assert android.opengl.GLES30.reuses==old;
            }
            assert android.opengl.GLES30.reuses==old+1;
            assert android.opengl.GLES30.srPass==sr+35 && android.opengl.GLES30.aiPass==ai+38;
            assert errors==0 && first==1;
            stop(q,in);
        }
    }
    static void detail(){
        System.draw=System.swap=0;
        for (int requested:new int[]{0,60,120})
        for (int fault:new int[]{0,12}) {
            android.opengl.GLES30.simulate=fault;
            for (int initial:new int[]{1,2}){
                QualityGl q=new QualityGl();q.restoration(1f);q.motion(requested);q.monitor(true);q.cadence(30);
                q.superResolution(true,true);q.superDetail(initial,false);
                android.view.Surface in=open(q);
                assert q.detailEligible();
                long time=System.now+100000000L;
                int level=initial;
                int start=0;
                int closed=QualityPortrait.closes;
                for(int k=0;k<72;k++){
                    boolean split=k>=24&&k<36;
                    if(k==12 || k==36 || k==48 || k==60){
                        level=k==48 ? 0 : k==60 ? 1 : 3-level;
                    }
                    if(k==6 || k==18 || k==27) q.resetHistory();
                    if(k==40 || k==45) in.t.tag=k==40 ? 142671872 : 281083904;
                    if(k==66||k==68)q.thermal(k==66?1:0);
                    if(k==6||k==12||k==18||k==24||k==27||k==36||k==40||k==45||k==48||k==60||k==66||k==68)start=k;
                    q.superDetail(level,split);
                    int target=requested;
                    feed(q,in,time+33333333L*k,10000000000L+33333333L*k);
                    while(handler.delayed!=null) handler.tick();
                    assert errors==0&&q.motionRate()==target:q.hud(120);
                    assert android.opengl.GLES30.split==(split?960:0);
                    boolean warm=k==66||k==67;
                    if(warm){
                        assert android.opengl.GLES30.boost==level && android.opengl.GLES30.tier==1;
                        assert q.hud(120).contains("輪郭のみ") && android.opengl.GLES30.faceRadius==0;
                        continue;
                    }
                    assert android.opengl.GLES30.boost==level;
                    int prior=Math.min(k-start,level!=0 && fault==0?4:1);
                    assert android.opengl.GLES30.prior==prior:k+" prior "+android.opengl.GLES30.prior+" expected "+prior;
                    assert (android.opengl.GLES30.faceRadius>0)==(level!=0&&prior>0):k;
                    if(prior==4) assert q.hud(120).contains("5枚"):q.hud(120);
                    if(split)assert q.hud(requested).contains("左右比較"):q.hud(requested);
                }
                stop(q,in);
                assert QualityPortrait.closes==closed+1;
            }
        }
        android.opengl.GLES30.simulate=0;
        java.lang.System.out.println("PASS priority 120/60/off, live split, five real frames, age & texture ownership, seeks, colors, thermal, portrait reset and allocation fallback");
    }
    static void detailRecovery(){
        System.draw=System.swap=0;
        for(int boost:new int[]{1,2}){
            QualityGl q=new QualityGl();q.restoration(1f);q.motion(60);q.monitor(true);q.cadence(30);
            q.superResolution(true,true);q.superDetail(boost,false);
            android.view.Surface in=open(q);
            long time=System.now+100000000L,pts=10000000000L;
            for(int heat:new int[]{0,1,2,3,1,0}){
                int old=QualityPortrait.probes;
                q.thermal(heat);
                for(int i=0;i<10;i++){
                    feed(q,in,time+=33333333L,pts+=33333333L);
                    while(handler.delayed!=null) handler.tick();
                    assert android.opengl.GLES30.boost==(heat<3?boost:0);
                    if(heat>0){
                        assert android.opengl.GLES30.ai==0 && android.opengl.GLES30.multi==0;
                        assert android.opengl.GLES30.faceRadius==0 && android.opengl.GLES30.extra==0;
                        assert android.opengl.GLES30.prior==0 && QualityPortrait.probes==old;
                    }
                    String label=q.hud(60);
                    if(heat==1||heat==2) assert label.contains((boost==2?"最大":"強")+"・輪郭のみ") && !label.contains("顔補正"):label;
                    if(heat>=3) assert !label.contains("輪郭のみ") && label.contains("負荷軽減中"):label;
                }
                if(heat==0) assert q.hud(60).contains("5枚"):q.hud(60);
            }
            {
                // Lose only synthesized deadlines. Actual source frames stay timely.
                for(int i=0;i<130 && q.motionRate()>0;i++)
                    feed(q,in,time+=33333333L,pts+=33333333L);
                assert q.motionRate()==0 && q.hud(60).contains("画質優先・処理遅延"):q.hud(60);
                assert android.opengl.GLES30.tier==1 && android.opengl.GLES30.ai==0;
                for(int i=0;i<260;i++){
                    if(i==8) q.resetHistory();
                    feed(q,in,time+=33333333L,pts+=33333333L);
                    while(handler.delayed!=null)handler.tick();
                    if(i<28) assert android.opengl.GLES30.tier==1 && android.opengl.GLES30.boost==boost;
                    if(i==45) assert q.motionRate()==0 && q.hud(60).contains("5枚") && android.opengl.GLES30.ai==1:q.hud(60);
                    if(i<209) assert q.motionRate()==0;
                }
                assert q.motionRate()==60 && q.hud(60).contains("5枚"):q.hud(60);
            }
            assert errors==0;
            stop(q,in);
        }
        java.lang.System.out.println("PASS strong/maximum outline in tiers 1 and 2 without AI, temporal or portrait work, severe heat bypass, real quality first and 60fps retry");
    }
    static void adaptiveDetailRecovery(){
        System.draw=System.swap=0;
        for(int source:new int[]{24,30,60}) for(int boost:new int[]{1,2})
        for(boolean split:new boolean[]{false,true}){
            QualityGl q=new QualityGl();q.restoration(1f);q.motion(120);q.monitor(true);q.cadence(source);
            q.superResolution(true,true);q.superDetail(boost,split);
            android.view.Surface in=open(q);
            long time=System.now+100000000L,step=Math.round(1e9/source),pts=10000000000L;
            int generated=android.opengl.GLES30.generated;
            for(int i=0;i<source;i++){
                feed(q,in,time+=step,pts+=step);
                while(handler.delayed!=null)handler.tick();
            }
            assert q.motionRate()==120 && q.hud(120).contains("5枚"):q.hud(120);
            assert android.opengl.GLES30.generated-generated>=120-source-6;
            for(boolean prolonged:new boolean[]{false,true}){
                // Suppress synthetic deadlines but keep decoded frames on time.
                int firstStep=source==60?0:60;
                for(int i=0;i<source*7 && q.motionRate()==120;i++)feed(q,in,time+=step,pts+=step);
                assert q.motionRate()==firstStep && q.tier()==0:q.hud(120);
                assert !q.hud(120).contains("画質優先・処理遅延") && !q.hud(120).contains("画面の上限");
                if(prolonged){
                    for(int i=0;i<source*4 && q.motionRate()>0;i++)feed(q,in,time+=step,pts+=step);
                    assert q.motionRate()==0 && q.tier()==0:q.hud(120);
                }
                while(handler.delayed!=null)handler.tick();
                int rate=q.motionRate();
                long since=time;
                for(int i=0;i<source*9;i++){
                    feed(q,in,time+=step,pts+=step);
                    while(handler.delayed!=null)handler.tick();
                    if(q.motionRate()!=rate){
                        assert time-since>=2_400_000_000L && time-since<2_800_000_000L:time-since;
                        assert q.motionRate()==(rate==0 && source<60 ?60:120):q.hud(120);
                        rate=q.motionRate();
                        since=time;
                    }
                    if(time-since>step*8){
                        assert q.hud(120).contains("5枚") && android.opengl.GLES30.ai==1:q.hud(120);
                        assert android.opengl.GLES30.multi==1 && android.opengl.GLES30.prior==4;
                        assert android.opengl.GLES30.split==(split?960:0);
                    }
                }
                assert q.motionRate()==120 && q.hud(120).contains("動作中 120fps"):q.hud(120);
            }
            for(int heat:new int[]{2,3,0}){
                q.thermal(heat);
                for(int i=0;i<12;i++){
                    feed(q,in,time+=step,pts+=step);
                    while(handler.delayed!=null)handler.tick();
                }
                assert q.motionRate()==(heat>=3?0:heat==2&&source<60?60:120):q.hud(120);
                assert android.opengl.GLES30.ai==(heat==0?1:0);
            }
            assert errors==0 && first==1;
            stop(q,in);
        }
        java.lang.System.out.println("PASS 24/30/60p adaptive 120 at strong/max, split on/off, SR retained, persistent misses, timed recovery and heat");
    }
    static void splitContinuity(){
        System.draw=System.swap=0;
        for(int test:new int[]{0,1,2,3,4,5,6,7,8}){
            boolean portrait=test==1, uhd=test==2;
            int w=portrait?1080:uhd?3840:1280, h=portrait?1920:uhd?2160:720;
            int scale=test<3?1:2;
            android.opengl.EGL14.width=w*scale;
            android.opengl.EGL14.height=h*scale;
            android.opengl.GLES30.simulate=test==3?9:test==4?10:test==5?11:test==6?12:test==8?1:0;
            QualityGl q=new QualityGl();
            q.restoration(uhd||portrait?0f:1f);
            q.superResolution(true,true);
            q.superDetail(2,true);
            int hz=test==8?0:120;
            q.motion(hz);q.monitor(true);q.cadence(30);
            errors=first=0;
            android.view.Surface in=q.open(output,w,h,handler,()->errors++,()->first++);
            assert q.detailEligible();
            long time=System.now+100000000L,pts=10000000000L;
            int old=android.opengl.GLES30.generated;
            for(int k=0;k<27;k++){
                boolean split=k<12||k>=19;
                q.superDetail(2,split);
                q.thermal(k==8?1:k==9?2:0);
                feed(q,in,time+=33333333L,pts+=33333333L);
                while(handler.delayed!=null)handler.tick();
                assert errors==0&&first==1;
                assert q.motionRate()==(hz==0?0:k==9?60:120):q.hud(hz);
                assert android.opengl.GLES30.split==(split?w*scale/2:0);
                assert android.opengl.GLES30.boost==(uhd?0:2);
                assert q.hud(hz).contains("左 元映像")==split:q.hud(hz);
                if(!uhd && (k==8||k==9 || test<6 || test==8)) assert q.hud(hz).contains("輪郭のみ"):q.hud(hz);
            }
            if(hz>0)assert android.opengl.GLES30.generated>old;
            int updates=in.t.updates;
            int swaps=android.opengl.EGL14.swaps;
            int copies=android.opengl.GLES30.writes;
            q.cadence(0);
            for(int k=0;k<4;k++){
                q.superDetail(2,k%2!=0);
                q.refreshComparison();handler.drain();
                assert in.t.updates==updates && android.opengl.EGL14.swaps==swaps+k+1;
                assert android.opengl.GLES30.writes==copies;
                assert android.opengl.GLES30.split==(k%2!=0?w*scale/2:0);
                assert q.hud(hz).contains("静止画") && !q.hud(hz).contains("停止（");
            }
            q.cadence(30);
            feed(q,in,time+=33333333L,pts+=33333333L);
            assert errors==0&&first==1&&!q.hud(hz).contains("静止画");
            q.refreshComparison();
            stop(q,in);
        }
        android.opengl.GLES30.simulate=0;
        android.opengl.EGL14.width=1920;android.opengl.EGL14.height=1080;
        java.lang.System.out.println("PASS SDR split: native, portrait, fallback, UHD, low memory, all tiers, interpolated, paused redraw without decoder input");
    }
    static void interpolation(){
        System.draw=System.swap=0;
        for(int source:new int[]{10,12,15,18,20,24,30,40,60,72,75,90,100,120})for(int goal:new int[]{60,120}){
            QualityGl q=new QualityGl();
            int[] signals={0};
            q.onMotionRateChanged(()->signals[0]++);
            q.motion(goal);q.cadence(source);
            android.view.Surface in=open(q);
            int swaps=android.opengl.EGL14.swaps, extra=android.opengl.GLES30.generated;
            int allocs=android.opengl.GLES30.allocs,captures=android.opengl.GLES30.captures;
            long anchor=System.now+100_000_000L,period=Math.round(1e9/source);
            for(int i=0;i<=source;i++){
                long now=anchor+i*period;
                feed(q,in,now,500_000_000_000L+i*period);
                q.motion(goal);q.cadence(source);
                assert android.opengl.EGLExt.target>=now&&android.opengl.EGLExt.target<now+period;
                int n=0;
                while(handler.delayed!=null){
                    assert ++n<12;
                    handler.tick();
                    assert android.opengl.EGLExt.target>=System.now&&android.opengl.EGLExt.target<now+period;
                }
                if(source<goal)near(android.opengl.GLES30.phase,1f);
            }
            assert q.motionRate()==(source>=goal?0:goal);
            assert signals[0]==(source>=goal?0:1);
            assert android.opengl.EGL14.swaps==swaps+Math.max(goal,source)+1 : source+" -> "+goal+" "+(android.opengl.EGL14.swaps-swaps);
            assert android.opengl.GLES30.generated==extra+Math.max(0,goal-source);
            assert android.opengl.GLES30.allocs==allocs+(source>=goal?0:1);
            assert android.opengl.GLES30.captures==captures+(source>=goal?0:source+1);
            if(source<goal)assert q.stats().contains("生成")&&q.stats().contains("GPU出力");
            assert first==1&&errors==0;
            stop(q,in);
        }
    }
    static void hud(){
        System.draw=System.swap=0;
        QualityGl q=new QualityGl();
        q.motion(120);q.cadence(30);
        android.view.Surface in=open(q);
        long now=System.now,pts=0;
        for(int i=0;i<75;i++){
            feed(q,in,now+=33_333_333,pts+=33_333_333);
            while(handler.delayed!=null)handler.tick();
            if(i==31){
                assert !q.hud(120).contains("有効")&&!q.hud(120).contains("生成");
                q.monitor(true);
                assert q.hud(120).contains("出力待ち");
            }
        }
        String live=q.hud(120);
        assert live.contains("シャープネス　有効（高画質）")&&live.contains("動作中 120fps目標・生成90コマ"):live;
        assert live.contains("入力 30.0fps")&&live.contains("GPU 120.0fps"):live;
        q.monitor(true);
        assert q.hud(120).equals(live);
        System.now+=410_000_000L;
        assert q.hud(120).contains("シャープネス　待機")&&q.hud(120).contains("出力待ち");
        q.resetHistory();
        feed(q,in,now=System.now+33_333_333,pts+=33_333_333);
        assert q.hud(120).contains("生成0コマ");
        feed(q,in,now+=33_333_333,pts+=33_333_333);
        assert handler.delayed!=null&&q.hud(120).contains("生成1コマ");
        // Drop two pending synthetic positions and present only the endpoint.
        System.now=now+27_000_000;handler.tick();
        assert handler.delayed==null&&q.hud(120).contains("生成1コマ");
        q.thermal(2);
        feed(q,in,now+=33_333_333,pts+=33_333_333);
        assert q.motionRate()==60 && q.hud(120).contains("温度制限　中程度"):q.hud(120);
        q.thermal(3);
        assert q.hud(120).contains("停止（高温）"):q.hud(120);
        feed(q,in,now+=33_333_333,pts+=33_333_333);
        assert q.hud(120).contains("軽量")&&q.hud(120).contains("停止（高温）"):q.hud(120);
        q.monitor(false);
        assert !q.hud(120).contains("有効");
        q.monitor(true);
        assert q.hud(120).contains("待機");
        assert first==1&&errors==0;
        stop(q,in);

        // A failed EGL swap must never be reported as a submitted image.
        q=new QualityGl();q.monitor(true);q.motion(120);q.cadence(30);
        in=open(q);
        feed(q,in,System.now+33_333_333,33_333_333);
        android.opengl.EGL14.swap=false;
        feed(q,in,System.now+33_333_333,66_666_666);
        android.opengl.EGL14.swap=true;
        assert first==1&&errors==1&&!q.hud(120).contains("動作中"):q.hud(120);
        stop(q,in);
    }
    static void observed(){
        System.draw=System.swap=0;
        for (int source:new int[]{10,12,15,24,25,30,50,60,90,120}) {
            QualityGl q=new QualityGl();q.motion(120);q.cadence(-1);
            android.view.Surface in=open(q);
            long step=Math.round(1e9/source),now=System.now+200_000_000L;
            int signals=android.opengl.GLES30.generated;
            for(int i=0;i<=24;i++){
                q.cadence(-1); // periodic UI checks must not interrupt the estimator
                feed(q,in,now+=step,19_000_000_000L+i*step);
                while(handler.delayed!=null)handler.tick();
                if(i<8){
                    assert q.motionRate()==0 && q.stats().contains("入力fps");
                    assert android.opengl.GLES30.generated==signals;
                } else assert q.motionRate()==(source==120?0:120) : source+" "+i+" "+q.stats();
            }
            assert (android.opengl.GLES30.generated>signals)==(source<120);
            q.resetHistory();
            feed(q,in,now+=step,100L);
            assert q.motionRate()==0&&handler.delayed==null;
            for(int i=1;i<=7;i++)feed(q,in,now+=step,100L+i*step);
            assert q.motionRate()==0;
            q.cadence(0);q.cadence(-1);
            for(int i=8;i<16;i++)feed(q,in,now+=step,100L+i*step);
            assert q.motionRate()==0;
            feed(q,in,now+=step,100L+16*step);
            assert q.motionRate()==(source==120?0:120);
            feed(q,in,now+=300_000_000L,100L+17*step);
            assert q.motionRate()==0; // stall and malformed timestamps
            for(int i=1;i<24;i++)feed(q,in,now+=step,0);
            assert q.motionRate()==0&&first==1&&errors==0;
            stop(q,in);
        }
        QualityGl q=new QualityGl();q.motion(60);q.cadence(-1);
        android.view.Surface in=open(q);
        long now=System.now+1_000_000_000L;
        for(int i=0;i<40;i++) {
            feed(q,in,now+=i%2==0?8_000_000L:58_000_000L,now);
            assert q.motionRate()==0;
        }
        q.resetHistory();
        for(int i=0;i<40;i++) {
            System.now=now+=33_333_333L;
            in.t.pts=now;
            q.onFrameAvailable(in.t);q.onFrameAvailable(in.t);handler.drain();
            assert q.motionRate()==0; // merged calls during warm-up
        }
        q.resetHistory();
        for(int i=0;i<40;i++) {
            feed(q,in,now+=i%2==0?32_333_333L:34_333_333L,now/2);
            while(handler.delayed!=null)handler.tick();
            assert q.motionRate()==(i>=8?60:0);
        }
        q.cadence(0);
        for(int i=0;i<40;i++)feed(q,in,now+=33_333_333L,now);
        assert q.motionRate()==0;
        q.cadence(25);
        // An eight-frame burst at a different rate must not override 25p.
        for(int i=0;i<=32;i++){
            feed(q,in,now+=i<=8?16_666_667L:40_000_000L,now);
            while(handler.delayed!=null&&handler.due<now+(i<8||i==32?16_666_667L:40_000_000L))handler.tick();
            assert q.motionRate()==60;
        }
        // 40ms can be a sentinel. Two stable windows confirm actual 60p.
        for(int i=1;i<=32;i++){
            feed(q,in,now+=16_666_667L,now);
            while(handler.delayed!=null&&handler.due<now+16_666_667L)handler.tick();
            assert q.motionRate()==(i<16?60:0);
        }
        q.cadence(30);
        feed(q,in,now+=33_333_333L,now);
        assert q.motionRate()==60;
        q.cadence(120.01);feed(q,in,now+=8_333_333L,now);
        assert q.motionRate()==0&&first==1&&errors==0;
        stop(q,in);
    }
    static void invalidation(){
        final long step=33_333_333L;
        for(int cause=0;cause<9;cause++){
            QualityGl q=new QualityGl();
            q.motion(120);q.cadence(30);
            android.view.Surface in=open(q);
            long now=System.now+100_000_000L;
            feed(q,in,now,step);
            feed(q,in,now+=step,2*step);
            assert handler.delayed!=null;
            near(android.opengl.GLES30.phase,0.25f);
            int swaps=android.opengl.EGL14.swaps;
            switch(cause){
                case 0:q.resetHistory();break;
                case 1:q.cadence(0);break;
                case 2:q.thermal(3);break;
                case 3:q.anime(true);break;
                case 4:q.motion(0);break;
                case 5:stop(q,in);continue;
                case 6:
                    System.now+=40_000_000L;
                    handler.tick();            // Already late, flush only the newest original.
                    assert android.opengl.EGL14.swaps==swaps+1&&handler.delayed==null;
                    near(android.opengl.GLES30.phase,1f);stop(q,in);continue;
                case 7:
                    q.onFrameAvailable(in.t);  // New real input cancels every queued phase.
                    assert handler.delayed==null&&handler.job!=null;
                    q.onFrameAvailable(in.t);
                    System.now=now+step;in.t.pts+=step;handler.drain();
                    assert android.opengl.EGL14.swaps==swaps+1&&handler.delayed==null;
                    near(android.opengl.GLES30.phase,1f);stop(q,in);continue;
                case 8:q.motion(60);break;
            }
            handler.tick();
            assert android.opengl.EGL14.swaps==swaps&&handler.delayed==null;
            q.cadence(30);
            feed(q,in,now+=step,3*step);
            assert android.opengl.EGL14.swaps==swaps+1&&handler.delayed==null;
            assert q.motionRate()==(cause==2||cause==4?0:cause==8?60:120);
            if(q.motionRate()!=0)near(android.opengl.GLES30.phase,1f);
            assert errors==0&&first==1;stop(q,in);
        }
        QualityGl q=new QualityGl();q.motion(120);q.cadence(30);
        android.view.Surface in=open(q);
        long now=System.now;
        for(int i=1;i<=5;i++){
            if(i==2)in.t.flip=true;
            if(i==3)in.t.tag=142671872;
            feed(q,in,now+=step,i==4?step:i==5?0:i*step);
            assert handler.delayed==null;
            near(android.opengl.GLES30.phase,1f);
        }
        assert errors==0&&first==1;stop(q,in);
    }
    static void motionFailure(){
        final long step=33_333_333L;
        for(int error=4;error<=8;error++){
            QualityGl q=new QualityGl();q.motion(120);q.cadence(30);
            android.view.Surface in=open(q);
            android.opengl.GLES30.simulate=error; q.monitor(true);
            int swaps=android.opengl.EGL14.swaps;
            for(int i=1;i<=4;i++)feed(q,in,System.now+step,i*step);
            assert handler.delayed==null&&android.opengl.EGL14.swaps==swaps+4;
            assert q.motionRate()==0&&first==1&&errors==0&&android.opengl.GLES30.historyMode==(error==4?0:1);
            assert q.hud(120).contains(error==4 ? "停止（メモリ不足）" : "停止（GPUエラー）"):q.hud(120);
            assert q.stats().contains("補間を使用できません");
            stop(q,in);
        }
        android.opengl.GLES30.simulate=0;
    }
    static void heat(){
        System.draw=System.swap=0;
        // Exercise the render thread, successful swaps and actual HUD values.
        for(double src:new double[]{23.976,30,50,59.94,60,90}) {
            QualityGl q=new QualityGl();
            q.motion(120);q.cadence(src);q.monitor(true);
            android.view.Surface in=open(q);
            long step=Math.round(1e9/src), now=System.now, pts=0;
            int alloc=android.opengl.GLES30.allocs;
            String[] name={"なし","軽度","中程度","高温"};
            String[] effort={"標準","軽量","最軽量"};
            boolean suspended=false;
            for(int level:new int[]{0,1,2,1,0,2,0,3,4,6,2,1,0}){
                q.thermal(level);
                int expected=level>=3 ? 0 : level==2 && src*1.02<60 ? 60 : 120;
                int generated=android.opengl.GLES30.generated;
                for(int i=0;i<32;i++){
                    feed(q,in,now+=step,pts+=step);
                    while(handler.delayed!=null)handler.tick();
                    assert q.motionRate()==expected:src+" "+level+" "+q.hud(120);
                }
                String state=q.hud(120);
                String label="温度制限　"+name[Math.min(3,level)];
                assert state.contains(label)&&q.stats().contains(label):state;
                assert q.tier()==Math.min(2,level)&&state.split("\\n").length<=5;
                if(level>=3) {
                    assert state.contains("停止（高温）") && generated==android.opengl.GLES30.generated;
                    assert android.opengl.GLES30.textures==0;
                    suspended=true;
                } else {
                    assert state.contains("動作中 "+expected+"fps")&&state.contains("動き検出 "+effort[level]):state;
                    assert android.opengl.GLES30.generated>generated;
                    assert android.opengl.GLES30.allocs==alloc+(suspended?2:1);
                }
            }
            assert errors==0&&first==1;
            stop(q,in);
        }
        // Without a nominal FPS, repeated light/moderate events must not put
        // the estimator back into the initial eight-interval waiting window.
        QualityGl q=new QualityGl();q.motion(120);q.cadence(-1);q.monitor(true);
        android.view.Surface in=open(q);
        long now=System.now,step=16_666_667L;
        for(int i=1;i<=150;i++){
            feed(q,in,now+=step,i*step);
            if(i>=12) {
                assert q.motionRate()==120 && handler.delayed!=null:q.hud(120);
                q.thermal(i%3);
            }
            while(handler.delayed!=null) handler.tick();
        }
        assert q.hud(120).contains("動作中 120fps") && errors==0;
        stop(q,in);
    }
    static void startup(){
        for(int source:new int[]{24,30,60}){
            QualityGl q=new QualityGl();q.motion(120);q.monitor(true);q.cadence(source);
            android.view.Surface in=open(q);
            long now=System.now, step=Math.round(1e9/source);
            for(int i=1;i<=source*9;i++){
                feed(q,in,now+=step,i*step);
                if(i>source)while(handler.delayed!=null) handler.tick();
                assert q.motionRate()==120:q.hud(120);
            }
            assert q.hud(120).contains("動作中 120fps")&&q.hud(120).contains("動き検出 標準"):q.hud(120);
            stop(q,in);
        }
        // Light thermal state before the first frame and initial unknown input.
        for(int source:new int[]{30,60}){
            QualityGl q=new QualityGl();q.motion(120);q.monitor(true);q.cadence(-1);q.thermal(1);
            android.view.Surface in=open(q);
            long now=System.now, step=Math.round(1e9/source);
            for(int i=1;i<=60;i++) {
                if(i==32) q.thermal(0);
                feed(q,in,now+=step,i*step);
                while(handler.delayed!=null) handler.tick();
                if(i==1) assert q.hud(120).contains("計測中");
                if(i==26) {
                    assert q.motionRate()==120:q.hud(120);
                    assert q.hud(120).contains("温度制限　軽度") && q.hud(120).contains("動作中 120fps"):q.hud(120);
                }
            }
            assert q.motionRate()==120&&q.hud(120).contains("動作中 120fps"):q.hud(120);
            stop(q,in);
        }
    }
    static void pressure(){
        // A blocked worker can still receive each real frame while every pending
        // deadline is lost. This includes losing only endpoints at 60 -> 120.
        for(int source:new int[]{30,60}){
            QualityGl q=new QualityGl();
            int[] changes={0};
            q.onMotionRateChanged(()->changes[0]++);
            q.motion(120);q.cadence(source);
            android.view.Surface in=open(q);
            long now=System.now, step=Math.round(1e9/source);
            q.monitor(true);
            int allocs=android.opengl.GLES30.allocs;
            int i=1;
            for(;i<=source*2;i++)feed(q,in,now+=step,i*step);
            assert q.motionRate()==120&&q.hud(120).contains("最軽量")&&q.hud(120).contains("開始調整中"):q.hud(120);
            assert android.opengl.GLES30.allocs==allocs+1;
            for(;i<=source*6 && q.motionRate()>0;i++)feed(q,in,now+=step,i*step);
            assert q.motionRate()==0&&handler.delayed==null&&q.tier()==0:q.hud(120);
            assert q.hud(120).contains("停止（処理遅延）"):q.hud(120);
            assert changes[0]==(source==30?3:2);
            assert first==1&&errors==0&&android.opengl.GLES30.historyId==0;
            long stopped=now, resumed=0;
            for(;i<=source*18;i++){
                feed(q,in,now+=step,i*step);
                if(resumed==0 && q.motionRate()!=0) {
                    resumed=now;
                    assert handler.delayed==null;
                    assert q.motionRate()==(source==30?60:120);
                }
                while(handler.delayed!=null)handler.tick();
            }
            assert resumed-stopped>=2_500_000_000L&&resumed-stopped<2_700_000_000L:resumed-stopped;
            assert android.opengl.GLES30.allocs==allocs+1;
            assert q.hud(120).contains("動き検出 標準"):q.hud(120);
            assert changes[0]==(source==30?5:3)&&q.motionRate()==120&&errors==0&&first==1;
            stop(q,in);
        }
    }
    static void delayedFault(){
        for(int reason=0;reason<2;reason++){
            QualityGl q=new QualityGl();
            q.motion(120);q.cadence(30);
            android.view.Surface in=open(q);
            long now=System.now,step=33_333_333L;
            feed(q,in,now+=step,step);
            feed(q,in,now+=step,step*2);
            assert handler.delayed!=null;
            if(reason==0)handler.allow=false;
            else android.opengl.EGL14.swap=false;
            handler.tick();
            assert handler.delayed==null&&first==1&&errors==reason;
            handler.allow=android.opengl.EGL14.swap=true;
            if(reason==0){
                feed(q,in,now+=step,step*3);
                assert q.motionRate()==0&&errors==0&&first==1;
            }
            stop(q,in);
        }
    }
    // Crop preserves 3/4 of the texture width and 1/2 of the height.
    // Android producer transform includes the final OES vertical inversion.
    static float[] oriented(int rotation) {
        float[] m=new float[16];
        m[10]=m[15]=1;
        if(rotation==0){m[0]=.75f;m[5]=-.5f;m[12]=.0625f;m[13]=.75f;}
        if(rotation==90){m[1]=-.5f;m[4]=-.75f;m[12]=.8125f;m[13]=.75f;}
        if(rotation==180){m[0]=-.75f;m[5]=.5f;m[12]=.8125f;m[13]=.25f;}
        if(rotation==270){m[1]=.5f;m[4]=.75f;m[12]=.0625f;m[13]=.25f;}
        return m;
    }
    static void nativeTurns() {
        for(int sourceW:new int[]{3840,2160})for(int angle:new int[]{0,90,180,270}) {
            int sourceH=6000-sourceW;
            boolean swap=(angle==90||angle==270);
            int w=android.opengl.EGL14.width=swap?sourceH:sourceW;
            int h=android.opengl.EGL14.height=swap?sourceW:sourceH;
            QualityGl q=new QualityGl();
            q.layout(angle,w,h);q.cadence(30);first=errors=0;
            android.view.Surface in=q.open(output,sourceW,sourceH,handler,()->errors++,()->first++);
            assert in.t.encodedW==sourceW&&in.t.encodedH==sourceH;
            try{q.layout(0,w,h);throw new AssertionError();}catch(IllegalStateException expected){}
            // Metadata only, producer also rotated, then metadata only again.
            for(int producer:new int[]{0,angle,0}) {
                in.t.producer=oriented(producer);
                int n=android.opengl.GLES30.matrixUpdates;
                pump(q,in,2,1,2,4,27);
                assert android.opengl.GLES30.matrixUpdates<=n+1;
                assert first==1&&errors==0;
                for(int j=0;j<16;j++)near(android.opengl.GLES30.lastUV[j],oriented(angle)[j]);
                float dx=.75f/sourceW,dy=.5f/sourceH;
                near(android.opengl.GLES30.dx,dx);near(android.opengl.GLES30.dy,dy);
                near(android.opengl.GLES30.rx,1);near(android.opengl.GLES30.ry,1);
                near(android.opengl.GLES30.x0,.0625f+dx/2);near(android.opengl.GLES30.x1,.8125f-dx/2);
                near(android.opengl.GLES30.y0,.25f+dy/2);near(android.opengl.GLES30.y1,.75f-dy/2);
                near(android.opengl.GLES30.gain,.35f);
                assert android.opengl.GLES30.historyMode==1;
                if(swap) {
                    // A float quarter turn can leave tiny terms on the unused
                    // axes. They must not change UVs or invalidate history.
                    int updates=android.opengl.GLES30.matrixUpdates;
                    in.t.producer[producer==0?1:0]=6e-8f;
                    in.t.producer[producer==0?4:5]=-1.2e-7f;
                    pump(q,in,1,1,2,4,27);
                    assert errors==0&&android.opengl.GLES30.matrixUpdates==updates;
                    assert android.opengl.GLES30.historyMode==1;
                }
            }
            q.motion(120);
            int generated=android.opengl.GLES30.generated;
            long start=System.now,pts=in.t.pts;
            for(int i=0;i<3;i++){
                feed(q,in,start+=33_333_333,pts+=33_333_333);
                while(handler.delayed!=null)handler.tick();
            }
            assert errors==0&&q.motionRate()==120&&android.opengl.GLES30.generated>generated;
            stop(q,in);
        }
        // Intermediate expansion preserves source texels along rotated axes.
        android.opengl.EGL14.width=1080;android.opengl.EGL14.height=1920;
        QualityGl q=new QualityGl();q.layout(90,1080,1920);
        android.view.Surface in=open(q);
        pump(q,in,1,1,0,0,33);
        near(android.opengl.GLES30.dx,1f/1280);near(android.opengl.GLES30.dy,1f/720);
        near(android.opengl.GLES30.rx,2f/3);near(android.opengl.GLES30.ry,2f/3);
        assert first==1&&errors==0;
        in.t.producer=oriented(0);in.t.producer[1]=.1f;
        pump(q,in,2,1,0,0,33);assert errors==1;
        stop(q,in);
        q=new QualityGl();q.layout(270,1080,1920);in=open(q);
        in.t.producer=oriented(270);in.t.producer[5]=-2e-6f;
        pump(q,in,1,1,0,0,33);assert errors==1&&first==0;
        stop(q,in);
        // Undersized actual surface, undersized request, wrong orientation
        // and texture/viewport caps all fail before any decoder handoff.
        for(int failure=0;failure<7;failure++){
            q=new QualityGl();first=errors=0;
            int w=android.opengl.EGL14.width=failure==0||failure==1?2560:3840;
            int h=android.opengl.EGL14.height=failure==0||failure==1?1440:2160;
            android.opengl.GLES30.cap=failure==3?2048:4096;
            android.opengl.GLES30.capW=failure==4?3839:4096;
            android.opengl.GLES30.capH=failure==5?2159:4096;
            try{
                q.layout(failure==6?45:failure==2?90:0,failure==0?3840:w,failure==0?2160:h);
                q.open(output,3840,2160,handler,()->errors++,()->first++);
                throw new AssertionError();
            }catch(IllegalStateException expected){}
            assert first==0&&errors==0;closed(q);
        }
        android.opengl.EGL14.width=1920;android.opengl.EGL14.height=1080;
    }
    static void hlgOutput() {
        android.opengl.EGL14.hlg=true;
        for(int fault=1;fault<=12;fault++){
            android.opengl.EGL14.fault=fault;
            QualityGl q=new QualityGl();q.hlg(true);
            try {open(q);throw new AssertionError("accepted HLG fault "+fault);}
            catch(IllegalStateException expected){}
            assert first==0&&errors==0&&q.hlgFailure()!=null;
            assert q.hlgFailure().contains(fault==1||fault>=6&&fault<=8?"HLG":"10bit");
            closed(q);
        }
        android.opengl.EGL14.fault=0;
        for(int tag:new int[]{0,281083904,163971072,147193856,168165376 & ~(7<<27)}) {
            QualityGl q=new QualityGl();q.hlg(true);android.view.Surface in=open(q);
            int before=android.opengl.EGL14.swaps;
            in.t.tag=tag;
            pump(q,in,2,1,2,4,27);
            assert first==0&&errors==1&&android.opengl.EGL14.swaps==before;
            assert q.hlgFailure().contains(tag==281083904?"SDR":"HLG");
            stop(q,in);
        }
        android.opengl.EGL14.width=2160;android.opengl.EGL14.height=3840;
        for(int angle:new int[]{0,90,270})for(int range:new int[]{1,2}) {
            QualityGl q=new QualityGl();q.hlg(true);q.layout(angle,2160,3840);q.cadence(30);
            errors=first=0;
            android.view.Surface in=q.open(output,angle==0?2160:3840,angle==0?3840:2160,handler,()->errors++,()->first++);
            try{q.hlg(false);throw new AssertionError();}catch(IllegalStateException expected){}
            in.t.tag=(6<<16)|(8<<22)|(range<<27);
            pump(q,in,3,1,2,4,27);
            assert errors==0&&first==1&&q.hlgFailure()==null&&android.opengl.GLES30.historyMode==1;
            q.motion(120);
            int generated=android.opengl.GLES30.generated;
            long start=System.now,pts=in.t.pts;
            for(int i=0;i<3;i++){
                feed(q,in,start+=33_333_333,pts+=33_333_333);
                while(handler.delayed!=null)handler.tick();
            }
            assert errors==0&&q.motionRate()==120&&android.opengl.GLES30.generated>generated;
            int before=android.opengl.EGL14.swaps;
            in.t.tag=281083904;
            pump(q,in,1,1,2,4,27);
            assert first==1&&errors==1&&android.opengl.EGL14.swaps==before&&q.hlgFailure().contains("SDR");
            stop(q,in);
        }
        android.opengl.EGL14.width=1920;android.opengl.EGL14.height=1080;android.opengl.EGL14.hlg=false;
        java.lang.System.out.println("PASS HLG host fakes: portrait 4K full/limited, RGB10_A2 history and motion, 12 output faults, invalid and changed decoder tags");
    }
    static void scaling(){
        near(QualityGl.gain(1),.35f);
        near(QualityGl.gain(.75f),.8f);
        near(QualityGl.gain(.5f),1f);
        near(QualityGl.gain(1.5f),.4f);
        near(QualityGl.gain(2f),.4f);
        android.opengl.EGL14.width=2560;android.opengl.EGL14.height=1440;
        QualityGl q=new QualityGl();first=errors=0;
        android.view.Surface in=q.open(output,3840,2160,handler,()->errors++,()->first++);
        pump(q,in,1,1,2,12,0);
        near(android.opengl.GLES30.rx,1.5f);near(android.opengl.GLES30.ry,1.5f);
        near(android.opengl.GLES30.gain,.4f);
        assert errors==0&&first==1;
        stop(q,in);
        android.opengl.EGL14.width=1440;android.opengl.EGL14.height=2560;
        q=new QualityGl();first=errors=0;
        in=q.open(output,2160,3840,handler,()->errors++,()->first++);
        in.t.tag=281280512; // BT.601-525
        pump(q,in,1,1,2,12,0);
        near(android.opengl.GLES30.rx,1.5f);near(android.opengl.GLES30.ry,1.5f);
        near(android.opengl.GLES30.gain,.4f);
        assert errors==0&&first==1;
        stop(q,in);
        android.opengl.EGL14.width=1920;android.opengl.EGL14.height=960;
        q=new QualityGl();in=open(q);
        pump(q,in,1,1,2,12,0);
        near(android.opengl.GLES30.rx,1280f/1920);near(android.opengl.GLES30.ry,720f/960);
        in.t.flip=true;
        pump(q,in,1,1,2,12,0);
        near(android.opengl.GLES30.rx,720f/960);near(android.opengl.GLES30.ry,1280f/1920);
        near(android.opengl.GLES30.gain,.8f);
        assert errors==0&&first==1;
        stop(q,in);
        android.opengl.EGL14.height=1080;
    }
    public static void main(String[] args) {
        assert QualityGl.presentation(2000,1000)==2000;
        assert QualityGl.presentation(0,1000)==1000;
        assert QualityGl.presentation(1700000000L,1000)==1000;
        for(int tag:new int[]{0,281083904,142671872,281280512})assert QualityGl.sdr(tag);
        for(int standard=0;standard<16;standard++)for(int transfer=0;transfer<10;transfer++)
            for(int range=0;range<4;range++) {
                int tag=(standard<<16)|(transfer<<22)|(range<<27);
                assert QualityGl.sdr(tag)==(standard<=5&&range<=2&&(transfer==0||transfer==2||transfer==3||transfer==4));
                assert QualityGl.hlgInput(tag)==(standard==6&&transfer==8&&(range==1||range==2));
            }
        for(int tag:new int[]{163971072,168165376,147193856,29360128,402653184})assert !QualityGl.sdr(tag);
        QualityGl q=new QualityGl();android.view.Surface in=open(q);
        for(int j=0;j<32;j++)q.onFrameAvailable(in.t);
        assert first==0;
        handler.drain();
        assert first==1 && errors==0 && in.t.updates==1;
        assert android.opengl.EGLExt.target>12;
        near(android.opengl.GLES30.dx,1f/1280); near(android.opengl.GLES30.dy,1f/720);
        near(android.opengl.GLES30.rx,2f/3);near(android.opengl.GLES30.ry,2f/3);
        near(android.opengl.GLES30.gain,.85f);
        near(android.opengl.GLES30.x0,.5f/1280); near(android.opengl.GLES30.y1,1f-.5f/720);
        in.t.flip=true;
        q.onFrameAvailable(in.t);handler.drain();
        near(android.opengl.GLES30.dx,.5f/720);near(android.opengl.GLES30.dy,.5f/1280);
        near(android.opengl.GLES30.x0,.25f+.25f/720);near(android.opengl.GLES30.y1,.75f-.25f/1280);
        assert first==1&&errors==0;
        in.t.tag=168165376;
        q.onFrameAvailable(in.t);handler.drain();
        q.onFrameAvailable(in.t);handler.drain();
        assert errors==1 && first==1 && android.opengl.EGL14.swaps==2;
        stop(q,in);
        q=new QualityGl();in=open(q);q.onFrameAvailable(in.t);stop(q,in);
        assert first==0 && errors==0;
        q=new QualityGl();in=open(q);
        android.opengl.EGL14.swap=false;
        q.onFrameAvailable(in.t);handler.drain();
        assert first==0 && errors==1;
        stop(q,in);android.opengl.EGL14.swap=true;
        q=new QualityGl();in=open(q);handler.allow=false;
        q.onFrameAvailable(in.t);q.onFrameAvailable(in.t);
        assert first==0 && errors==1;
        stop(q,in);handler.allow=true;
        for(int i=0;i<2;i++){
            q=new QualityGl();
            android.opengl.EGL14.setup=i!=0;android.opengl.GLES30.compile=i==0;
            try{open(q);throw new AssertionError();}catch(IllegalStateException expected){}
            assert first==0 && errors==0;
            closed(q);
        }
        android.opengl.EGL14.setup=android.opengl.GLES30.compile=true;
        scaling();
        nativeTurns();
        hlgOutput();
        overload();
        history();
        interpolation();
        hud();
        observed();
        invalidation();
        motionFailure();
        heat();
        startup();pressure();
        delayedFault();
        superResolution();
        restorePlayback();
        detail();
        detailRecovery();
        adaptiveDetailRecovery();
        splitContinuity();
        java.lang.System.out.println("PASS SR activation, live settings, shader fallback, real history only, 60/120, seek, thermal recovery");
        java.lang.System.out.println("PASS GL host fakes: live HUD and stale/partial/failed output, native UHD both axes, 0/90/180/270 metadata and producer, texture/viewport limits, BT.601/709, portrait, observed cadence, 25p fallback, 10–120 to 60/120, delayed frames, endpoint, cancellation, motion fallback, 120→60→off→recovery, delayed failures, memory ownership, persistent history, timing resets, anime, memory downgrade, LIGHT/MODERATE/SEVERE, mid-pair heat changes, recovery, 4K, scale/gain, dither, viewport, coalescing, sustained backlog, pauses, VSync, crop/rotation, timestamps, color, callbacks, cancellation, ownership, setup/compile/swap/handler failures");
    }
'''
}
with TemporaryDirectory() as d:
    files = []
    for name, body in sources.items():
        package, cls = name.rsplit('.',1)
        path = Path(d)/(cls+'.java')
        path.write_text('package '+package+'; public class '+cls+' {\n'+body+'\n}\n')
        files.append(str(path))
    inputs=sys.argv[1:]
    for name in ('QualityLoad', 'QualityMotion', 'QualityMotionShader', 'QualityClock', 'QualityMeter'):
        dependency=str(Path(inputs[0]).with_name(name+'.java'))
        if dependency not in inputs: inputs.append(dependency)
    run(['javac','--release','11','-d',d]+files+inputs,check=True)
    run(['java','-ea','-cp',d,'app.hiro.mxplay.TestGl'],check=True)
