package hiro.berry;

/** Implemented by the activity's tab-startup continuation in Berry 3.84.37. */
public interface StartupSignal {
    void hiroReleaseWebViewWait(boolean early);
}
