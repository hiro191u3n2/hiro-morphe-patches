package com.mxtech.media;
import android.view.SurfaceHolder;
// Compile-time contract. No stub is packaged into the application.
public final class FFPlayer implements a {
    public SurfaceHolder p;
    public boolean r;
    public double P = 1;
    public int x = -1;
    public boolean prepared, hardware;
    public int period;
    public boolean isPrepared() { return prepared; }
    public boolean isOMXVideoDecoderUsed() { return hardware; }
    public int frameTime() { return period; }
}
