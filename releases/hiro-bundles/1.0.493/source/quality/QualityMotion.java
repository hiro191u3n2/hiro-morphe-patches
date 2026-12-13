package app.hiro.mxplay;

import android.opengl.GLES30;

/**
 * GL-thread-only motion pass. Two unblended spatial outputs alternate between
 * immutable RGBA8 textures. The third target contains one vector per 8x8 tile.
 * Units 0 (decoder) and 1 (ordinary temporal filtering) remain untouched.
 */
final class QualityMotion {
    private static final int FB = GLES30.GL_FRAMEBUFFER, TEX = GLES30.GL_TEXTURE_2D;
    private static final int GRID = 2;
    private final int[] textures = new int[3], targets = new int[3], check = new int[1];
    private int width, height, cols, rows, spatial, flow, mix, phase, index;
    private boolean allocated;

    private static void require(boolean ok) {
        if (!ok) throw new IllegalStateException("Motion rendering unavailable");
    }

    private static void verify() {
        require(GLES30.glGetError()==GLES30.GL_NO_ERROR);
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
        GLES30.glTexStorage2D(TEX,1,GLES30.GL_RGBA8,w,h);
        verify();
        GLES30.glBindFramebuffer(FB,targets[i]);
        GLES30.glFramebufferTexture2D(FB,GLES30.GL_COLOR_ATTACHMENT0,TEX,textures[i],0);
        require(GLES30.glCheckFramebufferStatus(FB)==GLES30.GL_FRAMEBUFFER_COMPLETE);
        verify();
    }

    void prepare(int originalProgram,int w,int h) {
        if (allocated) return;
        spatial=originalProgram;
        width=w; height=h;
        cols=(w+7)/8; rows=(h+7)/8;
        allocated=true;
        try {
            flow=GLES30.glCreateProgram();
            link(flow,QualityMotionShader.FLOW);
            mix=GLES30.glCreateProgram();
            link(mix,QualityMotionShader.MIX);
            GLES30.glUniform1i(location(mix,"uFlow"),4);
            phase=location(mix,"uPhase");
            GLES30.glGenTextures(3,textures,0);
            GLES30.glGenFramebuffers(3,targets,0);
            target(0,w,h);
            target(1,w,h);
            target(GRID,cols,rows);
        } finally { restore(); }
        verify();
    }

    private void restore() {
        GLES30.glBindFramebuffer(FB,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glViewport(0,0,width,height);
        GLES30.glUseProgram(spatial);
    }

    // Caller has already bound the decoded OES texture, transform and spatial program.
    void capture(boolean pair) {
        index^=1;
        try {
            GLES30.glBindFramebuffer(FB,targets[index]);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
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
        } finally { restore(); }
    }

    void draw(float factor) {
        try {
            GLES30.glUseProgram(mix);
            GLES30.glUniform1f(phase,factor);
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES,0,3);
            verify();
        } finally { GLES30.glUseProgram(spatial); }
    }

    void release() {
        if (!allocated) return;
        allocated=false;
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
