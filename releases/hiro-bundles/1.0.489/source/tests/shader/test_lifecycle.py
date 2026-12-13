"""Host tests for GL ownership, timing, event bursts and failures with Android fakes.
Usage: python3 test_lifecycle.py QualityGl.java QualityShader.java
"""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
import sys

sources = {
'android.os.Looper': '''
    static final Looper thread = new Looper();
    public static Looper myLooper(){return thread;}
''',
'android.os.Handler': '''
    public Runnable job;
    public boolean allow = true;
    public Looper getLooper(){return Looper.myLooper();}
    public boolean post(Runnable q){assert job==null; if(allow)job=q;return allow;}
    public void drain(){ Runnable r=job; job=null; if(r!=null)r.run(); }
    public void removeCallbacks(Runnable q){if(job==q)job=null;}
''',
'android.opengl.EGLContext':'',
'android.opengl.EGLDisplay':'',
'android.opengl.EGLSurface':'',
'android.opengl.EGLConfig':'',
'android.opengl.EGLExt':'''
    public static final int EGL_OPENGL_ES3_BIT_KHR=64;
    public static long target;
    public static boolean eglPresentationTimeANDROID(EGLDisplay d,EGLSurface s,long n){target=n;return true;}
''',
'android.opengl.EGL14':'''
    public static final int EGL_DEFAULT_DISPLAY=0,EGL_OPENGL_ES_API=1,EGL_SURFACE_TYPE=2,
        EGL_WINDOW_BIT=4,EGL_RENDERABLE_TYPE=8,EGL_RED_SIZE=11,EGL_GREEN_SIZE=12,
        EGL_BLUE_SIZE=13,EGL_DEPTH_SIZE=14,EGL_STENCIL_SIZE=16,EGL_NONE=0,
        EGL_CONTEXT_CLIENT_VERSION=5,EGL_EXTENSIONS=7,EGL_WIDTH=8,EGL_HEIGHT=9;
    public static final EGLDisplay EGL_NO_DISPLAY=new EGLDisplay();
    public static final EGLSurface EGL_NO_SURFACE=new EGLSurface();
    public static final EGLContext EGL_NO_CONTEXT=new EGLContext();
    public static int active,surfaces,contexts,swaps;
    public static boolean swap=true, setup=true;
    public static EGLDisplay eglGetDisplay(int i){return new EGLDisplay();}
    public static boolean eglInitialize(Object... args){active++;return true;}
    public static boolean eglBindAPI(int i){return true;}
    public static boolean eglChooseConfig(EGLDisplay d,int[]a,int o,EGLConfig[]c,int j,int n,int[]b,int k){b[0]=1;c[0]=new EGLConfig();return true;}
    public static EGLContext eglCreateContext(Object... args){contexts++;return new EGLContext();}
    public static EGLSurface eglCreateWindowSurface(Object... args){if(!setup)return EGL_NO_SURFACE;surfaces++;return new EGLSurface();}
    public static String eglQueryString(Object... args){return "EGL_ANDROID_presentation_time";}
    public static boolean eglMakeCurrent(Object... args){return true;}
    public static boolean eglQuerySurface(EGLDisplay d,EGLSurface s,int key,int[]v,int off){v[off]=key==EGL_WIDTH?1920:1080;return true;}
    public static boolean eglSwapBuffers(Object... args){swaps++;return swap;}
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
        GL_COMPILE_STATUS=11,GL_TRIANGLES=12;
    public static float dx,dy,x0,y0,x1,y1;
    public static boolean compile=true;
    public static void glViewport(int x,int y,int w,int h){assert w==1920&&h==1080;}
    public static int glCreateProgram(){return 1;}
    public static int glCreateShader(int type){return 1;}
    public static void glShaderSource(Object... args){}
    public static void glCompileShader(Object... args){}
    public static void glGetShaderiv(int p,int s,int[]o,int i){o[i]=compile?1:0;}
    public static void glAttachShader(Object... args){}
    public static void glDeleteShader(Object... args){}
    public static void glLinkProgram(Object... args){}
    public static void glGetProgramiv(int p,int s,int[]o,int i){o[i]=1;}
    public static void glUseProgram(Object... args){}
    public static int glGetUniformLocation(Object... args){return 1;}
    public static void glUniform1i(Object... args){}
    public static void glUniform1f(int u,float gain){assert gain==0.7f;}
    public static void glUniformMatrix4fv(Object... args){}
    public static void glUniform2f(int u,float x,float y){dx=x;dy=y;}
    public static void glUniform4f(int u,float x,float y,float z,float w){x0=x;y0=y;x1=z;y1=w;}
    public static void glActiveTexture(Object... args){}
    public static void glGenTextures(int n,int[]a,int i){a[i]=1;}
    public static void glBindTexture(Object... args){}
    public static void glTexParameteri(Object... args){}
    public static int glGetError(){return 0;}
    public static void glDrawArrays(Object... args){}
''',
'android.graphics.SurfaceTexture':'''
    public interface OnFrameAvailableListener {void onFrameAvailable(SurfaceTexture t);}
    public OnFrameAvailableListener listener;
    public int updates, released, tag=281083904;
    public boolean flip;
    public SurfaceTexture(int id){}
    public void setDefaultBufferSize(int w,int h){assert w==1280&&h==720;}
    public void setOnFrameAvailableListener(OnFrameAvailableListener l,android.os.Handler h){listener=l;}
    public void setOnFrameAvailableListener(OnFrameAvailableListener l){listener=l;}
    public void updateTexImage(){updates++;}
    public void release(){released++;}
    public int getDataSpace(){return tag;}
    public long getTimestamp(){return 12;}
    public void getTransformMatrix(float[]m){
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
        assert output.releases==0 && handler.job==null;
    }
    static void near(float a,float b){assert Math.abs(a-b)<0.000001;}
    static void stop(QualityGl q,android.view.Surface in){
        closed(q);
        assert in.releases==1&&in.t.released==1&&in.t.listener==null;
    }
    public static void main(String[] args) {
        assert QualityGl.presentation(2000,1000)==2000;
        assert QualityGl.presentation(0,1000)==1000;
        assert QualityGl.presentation(1700000000L,1000)==1000;
        for(int tag:new int[]{0,281083904,142671872})assert QualityGl.sdr(tag);
        for(int tag:new int[]{163971072,168165376,147193856,281280512,29360128,402653184})assert !QualityGl.sdr(tag);
        QualityGl q=new QualityGl();android.view.Surface in=open(q);
        for(int j=0;j<32;j++)q.onFrameAvailable(in.t);
        assert first==0;
        handler.drain();
        assert first==1 && errors==0 && in.t.updates==1;
        assert android.opengl.EGLExt.target>12;
        near(android.opengl.GLES30.dx,1f/1280); near(android.opengl.GLES30.dy,1f/720);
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
        System.out.println("PASS GL host fakes: viewport, coalescing, crop/rotation, timestamps, color, callbacks, cancellation, ownership, setup/compile/swap/handler failures");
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
    run(['javac','--release','11','-d',d]+files+sys.argv[1:],check=True)
    run(['java','-ea','-cp',d,'app.hiro.mxplay.TestGl'],check=True)
