package android.net;

public final class Uri {
    private final String scheme, path;
    public Uri(String scheme, String path) {
        this.scheme = scheme;
        this.path = path;
    }
    public String getScheme() { return scheme; }
    public String getPath() { return path; }
}
