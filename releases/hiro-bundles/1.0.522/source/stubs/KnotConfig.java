package app.zipper.knot;
public class KnotConfig {
    public enum Category { PRIVACY }
    public static class Item {
        public final String key;
        public int label,desc,section;
        public Category category;
        public boolean enabled;
        Item(String k,int l,int d,boolean b,Category c,int s) {
            key=k; label=l; desc=d; enabled=b; category=c; section=s;
        }
    }
}
