package app.hiro.mxplay;

import android.opengl.GLES30;

/**
 * GL-thread-only motion pass. Two corrected source images alternate between
 * immutable RGBA8 (SDR) or RGB10_A2 (HLG) textures. The third target contains the motion vectors.
 * Only the vector grid and search effort vary. Neither image changes size.
 * The decoder stays on unit 0. Once the ordinary history has been released,
 * unit 1 can temporarily sample the preceding source during the spatial pass.
 */
final class QualityMotion {
    private static final int FB = GLES30.GL_FRAMEBUFFER, TEX = GLES30.GL_TEXTURE_2D;
    private static final int GRID = 2;
    private final int[] textures = new int[3], targets = new int[3], check = new int[1];
    private int width, height, cols, rows, spatial, flow, mix, phase, index;
    private int flowBoundary, mixBoundary, sentBoundary;
    private int effortLocation, extentLocation, historyLocation, currentEffort=-1;
    private boolean allocated, hasFrame, hasPair, hlg;

    private static void require(boolean ok) {
        if (!ok) {
            verify();
            throw new IllegalStateException("Motion rendering unavailable");
        }
    }

    private static void verify() {
        int error=GLES30.glGetError();
        if (error==0x0505) throw new OutOfMemoryError("GL_OUT_OF_MEMORY");
        if (error!=GLES30.GL_NO_ERROR) throw new IllegalStateException("Motion GL failure");
    }

    private void compile(int program, int kind, String source) {
        int shader = GLES30.glCreateShader(kind);
        require(shader != 0);
        try {
            GLES30.glShaderSource(shader,source);
            GLES30.glCompileShader(shader);
            GLES30.glGetShaderiv(shader,GLES30.GL_COMPILE_STATUS,check,0);
            require(check[0]==GLES30.GL_TRUE);
            GLES30.glAttachShader(program,shader);
        } finally { GLES30.glDeleteShader(shader); }
    }

    private static int location(int program,String key) {
        int value=GLES30.glGetUniformLocation(program,key);
        require(value>=0);
        return value;
    }

    private void link(int program,String fragment) {
        require(program!=0);
        compile(program,GLES30.GL_VERTEX_SHADER,QualityMotionShader.VERTEX);
        compile(program,GLES30.GL_FRAGMENT_SHADER,fragment);
        GLES30.glLinkProgram(program);
        GLES30.glGetProgramiv(program,GLES30.GL_LINK_STATUS,check,0);
        require(check[0]==GLES30.GL_TRUE);
        GLES30.glUseProgram(program);
        GLES30.glUniform1i(location(program,"uPrev"),2);
        GLES30.glUniform1i(location(program,"uNext"),3);
    }

    private static void texture(int slot,int name) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0+slot);
        GLES30.glBindTexture(TEX,name);
    }

    private void target(int i,int w,int h) {
        require(textures[i]!=0 && targets[i]!=0);
        texture(2+i,textures[i]);
        GLES30.glTexParameteri(TEX,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR);
        GLES30.glTexParameteri(TEX,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR);
        GLES30.glTexParameteri(TEX,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(TEX,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_CLAMP_TO_EDGE);
        // The vector field encodes displacement, confidence and error. Its
        // alpha channel requires eight bits. Only the two video attachments
        // carry a ten-bit signal, kept in the same transfer as the input.
        int format = hlg && i != GRID ? GLES30.GL_RGB10_A2 : GLES30.GL_RGBA8;
        GLES30.glTexStorage2D(TEX,1,format,w,h);
        verify();
        GLES30.glBindFramebuffer(FB,targets[i]);
        GLES30.glFramebufferTexture2D(FB,GLES30.GL_COLOR_ATTACHMENT0,TEX,textures[i],0);
        require(GLES30.glCheckFramebufferStatus(FB)==GLES30.GL_FRAMEBUFFER_COMPLETE);
        verify();
    }

    // One vector per 16, 24 or 32 pixels on UHD sources, otherwise 8, 12
    // or 16. Resolution is chosen by area so rotated media scales identically.
    static int tileSize(int w,int h,int effort) {
        return (8+4*effort)*((long)w*h>2560L*1440 ? 2 : 1);
    }

    private void tune(int effort) {
        int tile=tileSize(width,height,effort);
        cols=(width+tile-1)/tile;
        rows=(height+tile-1)/tile;
        GLES30.glUseProgram(flow);
        GLES30.glUniform1i(effortLocation,effort);
        GLES30.glUseProgram(mix);
        GLES30.glUniform2f(extentLocation,cols,rows);
        verify();
        currentEffort=effort;
    }

    boolean allocated() { return allocated; }
    boolean hasSource() { return hasFrame; }

    void bindSource() {
        require(allocated && hasFrame);
        GLES30.glBindFramebuffer(FB,targets[index]);
    }

    // Swap the next write attachment for an equally sized spare. Only on
    // success does ownership of the evicted real image pass to the caller.
    int replaceDestination(int spare) {
        if (!allocated || hlg || !hasFrame || spare==0) return 0;
        int to=1-index;
        int old=textures[to];
        try {
            GLES30.glBindFramebuffer(FB,targets[to]);
            GLES30.glFramebufferTexture2D(FB,GLES30.GL_COLOR_ATTACHMENT0,TEX,spare,0);
            if (GLES30.glCheckFramebufferStatus(FB)==GLES30.GL_FRAMEBUFFER_COMPLETE &&
                    GLES30.glGetError()==GLES30.GL_NO_ERROR) {
                textures[to]=spare;
                return old;
            }
            GLES30.glFramebufferTexture2D(FB,GLES30.GL_COLOR_ATTACHMENT0,TEX,old,0);
            return 0;
        } finally { GLES30.glBindFramebuffer(FB,0); }
    }

    // Discard temporal continuity on suspension, preserve the GPU storage.
    void clearPair() { hasFrame=hasPair=false; }

    void prepare(int originalProgram,int w,int h) {
        prepare(originalProgram,w,h,0);
    }

    void prepare(int originalProgram,int w,int h,int effort) {
        prepare(originalProgram,w,h,effort,false);
    }

    void prepare(int originalProgram,int w,int h,int effort,boolean useHlg) {
        effort=Math.max(0,Math.min(2,effort));
        if (allocated && (originalProgram!=spatial || width!=w || height!=h || hlg!=useHlg)) release();
        if (allocated) {
            if (currentEffort!=effort) {
                try { tune(effort); }
                finally { GLES30.glUseProgram(spatial); }
            }
            return;
        }
        hlg=useHlg;
        spatial=originalProgram;
        width=w; height=h;
        allocated=true;
        try {
            historyLocation=hlg ? -1 : GLES30.glGetUniformLocation(spatial,"uUseHistory");
            flow=GLES30.glCreateProgram();
            link(flow,QualityMotionShader.flow(hlg));
            effortLocation=location(flow,"uEffort");
            flowBoundary=location(flow,"uBoundary");
            mix=GLES30.glCreateProgram();
            link(mix,QualityMotionShader.MIX);
            GLES30.glUniform1i(location(mix,"uFlow"),4);
            phase=location(mix,"uPhase");
            mixBoundary=location(mix,"uBoundary");
            sentBoundary=0;
            extentLocation=location(mix,"uExtent");
            GLES30.glGenTextures(3,textures,0);
            GLES30.glGenFramebuffers(3,targets,0);
            target(0,w,h);
            target(1,w,h);
            int tile=tileSize(w,h,0);
            target(GRID,(w+tile-1)/tile,(h+tile-1)/tile);
            tune(effort);
        } finally { restore(); }
        verify();
    }

    void comparison(int next) {
        if (sentBoundary==next) return;
        try {
            GLES30.glUseProgram(flow);
            GLES30.glUniform1i(flowBoundary,next);
            GLES30.glUseProgram(mix);
            GLES30.glUniform1i(mixBoundary,next);
            verify();
            sentBoundary=next;
        } finally { GLES30.glUseProgram(spatial); }
    }

    private void restore() {
        GLES30.glBindFramebuffer(FB,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glViewport(0,0,width,height);
        GLES30.glUseProgram(spatial);
    }

    void capture(boolean pair) {
        capture(pair,false);
    }

    // The caller has configured the OES source, the spatial program and a
    // disabled history uniform. An endpoint-only slot (e.g. 50 to 60 fps)
    // can still use history if the source clock confirmed continuity.
    boolean capture(boolean pair,boolean reuseHistory) {
        boolean use=reuseHistory && hasFrame && historyLocation>=0;
        pair=pair && hasFrame;
        clearPair();
        index^=1;
        try {
            GLES30.glBindFramebuffer(FB,targets[index]);
            if (use) {
                // This read target is never the current draw attachment.
                // Synthetic frames only reach the window, never either FBO.
                try {
                    texture(1,textures[1-index]);
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
                    GLES30.glUniform1i(historyLocation,1);
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
                } finally {
                    // The direct fallback uses this same spatial program.
                    GLES30.glUniform1i(historyLocation,0);
                    texture(1,0);
                }
            } else GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
            verify();
            texture(2,textures[pair ? 1-index : index]);
            texture(3,textures[index]);
            if (pair) {
                GLES30.glBindFramebuffer(FB,targets[GRID]);
                GLES30.glViewport(0,0,cols,rows);
                GLES30.glUseProgram(flow);
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
                verify();
            }
            hasFrame=true;
            hasPair=pair;
            return use;
        } finally { restore(); }
    }

    void draw(float factor) {
        require(hasFrame);
        try {
            GLES30.glUseProgram(mix);
            GLES30.glUniform1f(phase,hasPair ? factor : 1f);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
            verify();
        } finally { GLES30.glUseProgram(spatial); }
    }

    void release() {
        if (!allocated) return;
        allocated=false;
        clearPair();
        currentEffort=-1;
        restore();
        GLES30.glDeleteFramebuffers(3,targets,0);
        GLES30.glDeleteTextures(3,textures,0);
        if (flow!=0) GLES30.glDeleteProgram(flow);
        if (mix!=0) GLES30.glDeleteProgram(mix);
        flow=mix=index=0;
        for(int i=0;i<3;i++) textures[i]=targets[i]=0;
        // Drop any GL errors attributable to a failed optional setup only.
        for(int i=0;i<8 && GLES30.glGetError()!=GLES30.GL_NO_ERROR;i++) {}
    }
}
