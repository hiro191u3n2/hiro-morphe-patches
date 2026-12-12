package app.zipper.knot;

// Used for host tests and compilation only.
public class KnotConfig {
    public enum Category {DISPLAY, NOTIFICATION}
    public static final class Item {
        public final String key;
        public final Category category;
        public final int sectionRes;

        public Item(String key, Category category, int sectionRes) {
            this.key = key;
            this.category = category;
            this.sectionRes = sectionRes;
        }
    }
}
