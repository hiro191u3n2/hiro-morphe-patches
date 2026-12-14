package app.hiro.mxplay;

import android.graphics.Bitmap;
import android.graphics.PointF;
import android.media.FaceDetector;
import android.os.SystemClock;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import static android.opengl.GLES30.*;

/**
 * Occasional small, asynchronous detector input. Never retain a frame on disk.
 * The GL thread owns every GL handle. The CPU worker only gets a private RGB
 * copy of the reduced frame. Reject old results after a seek or format change.
 */
final class QualityPortrait {
    private final int[] id = new int[3], old = new int[4];
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean closed, failed;
    private volatile int epoch;
    private int pending, ow, oh, w, h;
    private long fence, due, issued;
    private ExecutorService worker;
    private volatile Hit hit;

    private static final class Hit {
        final int generation;
        final long at;
        final float[] oval;
        Hit(int generation, long at, float[] oval) {
            this.generation=generation;
            this.at=at;
            this.oval=oval;
        }
    }
    void reset() {
        epoch++;
        hit=null;
        due=0;
    }

    // glBlitFramebuffer reads bottom-up, so invert y in the destination.
    // An independent renderbuffer does not touch sample units or the viewport.
    float[] sample(int width,int height) {
        if (failed || closed || width<64 || height<64) return null;
        final long now=SystemClock.elapsedRealtime();
        if (ow!=width || oh!=height) {
            reset();
            ow=width;
            oh=height;
        }
        if (fence!=0 || now>=due && !busy.get()) {
            glGetIntegerv(GL_READ_FRAMEBUFFER_BINDING,old,0);
            glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING,old,1);
            glGetIntegerv(GL_RENDERBUFFER_BINDING,old,2);
            glGetIntegerv(GL_PIXEL_PACK_BUFFER_BINDING,old,3);
            try {
                if(glGetError()!=GL_NO_ERROR) throw new IllegalStateException("Playback GL before portrait");
                if (fence!=0) poll(now);
                if (!failed && fence==0 && !busy.get() && now>=due) {
                    issue(width,height,now);
                }
                if(glGetError()!=GL_NO_ERROR) failed=true;
            } catch (RuntimeException | OutOfMemoryError error) {
                failed=true;
            } finally {
                glBindFramebuffer(GL_READ_FRAMEBUFFER,old[0]);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER,old[1]);
                glBindRenderbuffer(GL_RENDERBUFFER,old[2]);
                glBindBuffer(GL_PIXEL_PACK_BUFFER,old[3]);
                if(failed) {
                    dispose();
                    for(int n=0;n<8 && glGetError()!=GL_NO_ERROR;n++) {}
                }
            }
        }
        Hit result=hit;
        return !failed && result!=null && result.generation==epoch && now-result.at<540 ? result.oval : null;
    }

    private void issue(int width,int height,long now) {
        float scale=288f/Math.max(width,height);
        int x=Math.max(2,Math.round(width*scale)&~1);
        int y=Math.max(2,Math.round(height*scale)&~1);
        if (id[0]==0) {
            glGenFramebuffers(1,id,0);
            glGenRenderbuffers(1,id,1);
            glGenBuffers(1,id,2);
            if(id[0]==0 || id[1]==0 || id[2]==0) {failed=true;return;}
        }
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,id[0]);
        glBindBuffer(GL_PIXEL_PACK_BUFFER,id[2]);
        if(w!=x || h!=y) {
            w=x; h=y;
            glBindRenderbuffer(GL_RENDERBUFFER,id[1]);
            glRenderbufferStorage(GL_RENDERBUFFER,GL_RGBA8,w,h);
            glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_RENDERBUFFER,id[1]);
            if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE) {failed=true;return;}
            glBufferData(GL_PIXEL_PACK_BUFFER,w*h*4,null,GL_STREAM_READ);
        }
        glBlitFramebuffer(0,0,width,height,0,h,w,0,GL_COLOR_BUFFER_BIT,GL_LINEAR);
        glBindFramebuffer(GL_READ_FRAMEBUFFER,id[0]);
        glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,0);
        fence=glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE,0);
        if (fence==0) failed=true;
        pending=epoch;
        issued=now;
        due=now+280;
    }

    private void poll(long now) {
        int status=glClientWaitSync(fence,0,0);
        if (status==GL_TIMEOUT_EXPIRED) return;
        glDeleteSync(fence); fence=0;
        if(status==GL_WAIT_FAILED){failed=true;return;}
        if(pending!=epoch || now-issued>420 || busy.get()) return;
        glBindBuffer(GL_PIXEL_PACK_BUFFER,id[2]);
        ByteBuffer buffer=(ByteBuffer)glMapBufferRange(GL_PIXEL_PACK_BUFFER,0,w*h*4,GL_MAP_READ_BIT);
        if(buffer==null){failed=true;return;}
        byte[] data;
        boolean ok;
        try { data=new byte[w*h*4]; buffer.get(data); }
        finally { ok=glUnmapBuffer(GL_PIXEL_PACK_BUFFER); }
        if(!ok){failed=true;return;}
        if(worker==null) worker=Executors.newSingleThreadExecutor();
        final int width=w, height=h, outW=ow, outH=oh, token=pending;
        final long timestamp=issued;
        busy.set(true);
        worker.execute(new Runnable() {
            public void run() {
                try {
                    if (!closed && token==epoch) detect(data,width,height,outW,outH,token,timestamp);
                } catch(RuntimeException | LinkageError | OutOfMemoryError unavailable) {
                    failed=true;
                } finally { busy.set(false); }
            }
        });
    }

    static float[] oval(float x,float y,float distance,int w,int h,int dw,int dh) {
        if(!(distance>=5 && distance<w*.55f && x>0 && x<w && y>0 && y<h)) return null;
        float rx=distance/.72f, ry=1.25f*rx;
        return new float[]{x*dw/w,(h-y-.18f*ry)*dh/h,rx*dw/w,ry*dh/h};
    }

    private void detect(byte[] data,int w,int h,int dw,int dh,int token,long timestamp) {
        int[] colors=new int[w*h];
        for(int i=0,j=0;i<colors.length;i++,j+=4)
            colors[i]=0xff000000|((data[j]&255)<<16)|((data[j+1]&255)<<8)|(data[j+2]&255);
        Bitmap image=Bitmap.createBitmap(colors,w,h,Bitmap.Config.RGB_565);
        float[] found=null;
        try {
            FaceDetector detector=new FaceDetector(w,h,3);
            FaceDetector.Face[] faces=new FaceDetector.Face[3];
            int n=detector.findFaces(image,faces);
            float best=0;
            PointF mid=new PointF();
            for(int i=0;i<n;i++) {
                FaceDetector.Face face=faces[i];
                float d=face.eyesDistance(), confidence=face.confidence();
                if(confidence<.45f || d*confidence<=best) continue;
                face.getMidPoint(mid);
                float[] box=oval(mid.x,mid.y,d,w,h,dw,dh);
                if(box!=null){found=box;best=d*confidence;}
            }
        } finally { image.recycle(); }
        if(!closed && epoch==token) hit=new Hit(token,timestamp,found);
    }

    private void dispose() {
        if(fence!=0) glDeleteSync(fence);
        fence=0;
        if(id[0]!=0) glDeleteFramebuffers(1,id,0);
        if(id[1]!=0) glDeleteRenderbuffers(1,id,1);
        if(id[2]!=0) glDeleteBuffers(1,id,2);
        id[0]=id[1]=id[2]=0;
    }

    void close() {
        closed=true;
        reset();
        if(worker!=null) worker.shutdownNow();
        dispose();
    }
}
