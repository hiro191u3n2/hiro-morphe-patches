package android.opengl;

import java.lang.foreign.*;
import static java.lang.foreign.ValueLayout.*;
import java.lang.invoke.MethodHandle;
import java.util.*;

/**
 * Test-only GLES adapter. Each Android call dispatches to the real Mesa
 * implementation through the preview foreign-function API in OpenJDK 21.
 */
public final class GLES30 {
    public static final int GL_CLAMP_TO_EDGE=0x812F, GL_COLOR_ATTACHMENT0=0x8CE0,
        GL_COMPILE_STATUS=0x8B81, GL_FRAGMENT_SHADER=0x8B30, GL_FRAMEBUFFER=0x8D40,
        GL_FRAMEBUFFER_COMPLETE=0x8CD5, GL_LINEAR=0x2601, GL_LINK_STATUS=0x8B82,
        GL_NO_ERROR=0, GL_RGBA8=0x8058, GL_RGB10_A2=0x8059, GL_TEXTURE0=0x84C0, GL_TEXTURE_2D=0x0DE1,
        GL_TEXTURE_MAG_FILTER=0x2800, GL_TEXTURE_MIN_FILTER=0x2801,
        GL_TEXTURE_WRAP_S=0x2802, GL_TEXTURE_WRAP_T=0x2803, GL_TRIANGLES=4,
        GL_TRUE=1, GL_VERTEX_SHADER=0x8B31;
    public static final Arena mem=Arena.ofConfined();
    private static final Linker linker=Linker.nativeLinker();
    private static final SymbolLookup lib=SymbolLookup.libraryLookup("libEGL.so.1",mem)
        .or(SymbolLookup.libraryLookup("libGLESv2.so.2",mem));
    private static final Map<String,MethodHandle> handles=new HashMap<>();
    private static Object call(String name,MemoryLayout result,Object... args) {
        MethodHandle handle=handles.get(name);
        if(handle==null) {
            MemoryLayout[] signature=new MemoryLayout[args.length];
            for(int n=0;n<args.length;n++) {
                signature[n]=args[n] instanceof Integer ? JAVA_INT :
                    args[n] instanceof Float ? JAVA_FLOAT : args[n] instanceof Byte ? JAVA_BYTE : ADDRESS;
            }
            FunctionDescriptor d=result==null?FunctionDescriptor.ofVoid(signature):
                FunctionDescriptor.of(result,signature);
            MemorySegment symbol=lib.find(name).orElseGet(()->ptr("eglGetProcAddress",mem.allocateUtf8String(name)));
            if(symbol.address()==0) throw new AssertionError("No entry point "+name);
            handle=linker.downcallHandle(symbol,d);
            handles.put(name,handle);
        }
        try { return handle.invokeWithArguments(args); }
        catch(Throwable t) { throw new AssertionError(name,t); }
    }
    public static int num(String name,Object... args){return (int)call(name,JAVA_INT,args);}
    public static MemorySegment ptr(String name,Object... args){return (MemorySegment)call(name,ADDRESS,args);}
    public static void run(String name,Object... args){call(name,null,args);}
    public static boolean valid(String kind,int id){return (byte)call("glIs"+kind,JAVA_BYTE,id)!=0;}
    public static int glCreateProgram(){return num("glCreateProgram");}
    public static int glCreateShader(int kind){return num("glCreateShader",kind);}
    public static void glShaderSource(int shader,String source) {
        run("glShaderSource",shader,1,mem.allocate(ADDRESS,mem.allocateUtf8String(source)),MemorySegment.NULL);
    }
    public static void glCompileShader(int shader){run("glCompileShader",shader);}
    public static void glDeleteShader(int shader){run("glDeleteShader",shader);}
    public static void glAttachShader(int p,int s){run("glAttachShader",p,s);}
    public static void glLinkProgram(int p){run("glLinkProgram",p);}
    public static void glUseProgram(int p){run("glUseProgram",p);}
    public static void glDeleteProgram(int p){run("glDeleteProgram",p);}
    public static int glGetError(){return num("glGetError");}
    private static void check(String kind,int id,int key,int[] a,int off) {
        MemorySegment result=mem.allocate(JAVA_INT);
        run("glGet"+kind+"iv",id,key,result);
        a[off]=result.get(JAVA_INT,0);
        if(a[off]==0) {
            MemorySegment message=mem.allocate(4096);
            run("glGet"+kind+"InfoLog",id,4096,MemorySegment.NULL,message);
            throw new AssertionError(message.getUtf8String(0));
        }
    }
    public static void glGetShaderiv(int id,int key,int[] a,int off){check("Shader",id,key,a,off);}
    public static void glGetProgramiv(int id,int key,int[] a,int off){check("Program",id,key,a,off);}
    public static int glGetUniformLocation(int p,String s){return num("glGetUniformLocation",p,mem.allocateUtf8String(s));}
    public static void glUniform1i(int location,int value){run("glUniform1i",location,value);}
    public static void glUniform1f(int location,float value){run("glUniform1f",location,value);}
    public static void glUniform2f(int location,float x,float y){run("glUniform2f",location,x,y);}
    public static void glActiveTexture(int unit){run("glActiveTexture",unit);}
    public static void glBindTexture(int type,int id){run("glBindTexture",type,id);}
    public static void glTexParameteri(int t,int key,int value){run("glTexParameteri",t,key,value);}
    public static void glTexStorage2D(int t,int n,int fmt,int w,int h){run("glTexStorage2D",t,n,fmt,w,h);}
    public static void glBindFramebuffer(int t,int id){run("glBindFramebuffer",t,id);}
    public static void glFramebufferTexture2D(int t,int attachment,int type,int id,int level){
        run("glFramebufferTexture2D",t,attachment,type,id,level);
    }
    public static int glCheckFramebufferStatus(int target){return num("glCheckFramebufferStatus",target);}
    public static void glDrawArrays(int mode,int first,int n){run("glDrawArrays",mode,first,n);}
    public static void glViewport(int x,int y,int w,int h){run("glViewport",x,y,w,h);}
    private static void objects(String kind,boolean create,int n,int[] ids,int off) {
        MemorySegment data=mem.allocateArray(JAVA_INT,n);
        if(!create) for(int i=0;i<n;i++) data.setAtIndex(JAVA_INT,i,ids[i+off]);
        run((create?"glGen":"glDelete")+kind,n,data);
        if(create) for(int i=0;i<n;i++) ids[off+i]=data.getAtIndex(JAVA_INT,i);
    }
    public static void glGenTextures(int n,int[] a,int o){objects("Textures",true,n,a,o);}
    public static void glGenFramebuffers(int n,int[] a,int o){objects("Framebuffers",true,n,a,o);}
    public static void glDeleteTextures(int n,int[] a,int o){objects("Textures",false,n,a,o);}
    public static void glDeleteFramebuffers(int n,int[] a,int o){objects("Framebuffers",false,n,a,o);}
}
