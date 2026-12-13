package android.view;

public final class Surface {
    public static final int FRAME_RATE_COMPATIBILITY_DEFAULT = 0;
    public static final int FRAME_RATE_COMPATIBILITY_FIXED_SOURCE = 1;
    public boolean valid = true;
    public boolean reject;
    public int count;
    public float rate;
    public int compatibility;
    public boolean isValid() { return valid; }
    public void setFrameRate(float fps, int mode) {
        if (!valid) throw new AssertionError("Invalid surface received a vote");
        if (reject) throw new IllegalStateException("Surface detached");
        count++;
        rate = fps;
        compatibility = mode;
    }
}
