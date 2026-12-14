package com.mxtech.media;
import android.view.*;
public class FFPlayer implements a {
    public SurfaceHolder p;
    public android.net.Uri N;
    public double P;
    public boolean r,y;
    public native boolean hasVideoTrack();
    public native boolean isPrepared();
    public native boolean isOMXVideoDecoderUsed();
    public native boolean isMXD();
    public native boolean isMXV();
    public native int pixelFormat();
    public native int getVideoStreamIndex();
    public native String getStreamCodec(int index,int flags);
    public native int frameTime();
    public native int c();
    public native int a();
    public native boolean l0(SurfaceHolder holder, Display display, int flags);
}
