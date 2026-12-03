package app.zipper.knot;

/** LINE search-row bindings verified against the distributed base APK for each version. */
final class SearchBindings {
    final String owner;
    final String parent;
    final String row;
    final String model;
    final String flow;
    final String collectOwner;
    final String collect;
    final String snapshot;
    final String pageState;
    final String selected;
    final String boxOwner;
    final String box;
    final int callbackIndex;
    final int modifierIndex;
    final int composerIndex;
    final String callable;
    final String tabType;

    private SearchBindings(String owner, String parent, String row, String model,
            String flow, String collectOwner, String collect, String snapshot,
            String pageState, String selected, String boxOwner, String box,
            int callbackIndex, int modifierIndex, int composerIndex, String callable,
            String tabType) {
        this.owner = owner;
        this.parent = parent;
        this.row = row;
        this.model = model;
        this.flow = flow;
        this.collectOwner = collectOwner;
        this.collect = collect;
        this.snapshot = snapshot;
        this.pageState = pageState;
        this.selected = selected;
        this.boxOwner = boxOwner;
        this.box = box;
        this.callbackIndex = callbackIndex;
        this.modifierIndex = modifierIndex;
        this.composerIndex = composerIndex;
        this.callable = callable;
        this.tabType = tabType;
    }

    static SearchBindings forVersion(String version) {
        if (version == null) return null;
        switch (version) {
            case "26.19.2":
                return new SearchBindings("com.linecorp.line.chat.tab.ui.a", "b", "f", "h81.y0", "i",
                        "u3.y4", "b", "u3.a5", "d81.a", "a",
                        "k2.q", "a", 1, 4, 5, "kotlin.jvm.internal.f", "toChatTabSubTabType");
            case "26.19.1":
            case "26.19.0":
                return new SearchBindings("com.linecorp.line.chat.tab.ui.a", "b", "f", "h81.w0", "i",
                        "u3.z4", "b", "u3.b5", "d81.a", "a",
                        "k2.r", "a", 1, 4, 5,
                        "kotlin.jvm.internal.f", "toChatTabSubTabType");
            case "26.18.2":
                return new SearchBindings("com.linecorp.line.chat.tab.ui.a", "b", "f", "x71.m0", "k",
                        "di3.w", "b", "j3.e5", "t71.a", "a",
                        "c2.q", "a", 2, 1, 5,
                        "kotlin.jvm.internal.f", "toChatTabSubTabType");
            case "26.17.1":
            case "26.17.0":
                return new SearchBindings("com.linecorp.line.chat.tab.ui.a", "b", "f", "b71.b1", "j",
                        "ap4.c", "c", "j3.b5", "x61.a", "a",
                        "c2.r", "a", 2, 1, 5,
                        "kotlin.jvm.internal.f", "toChatTabSubTabType");
            case "26.16.0":
                return new SearchBindings("com.linecorp.line.chat.tab.ui.a", "b", "f", "o61.r0", "j",
                        "j3.h5", "b", "j3.j5", "k61.a", "a",
                        "c2.n", "a", 3, 1, 2,
                        "kotlin.jvm.internal.f", "toChatTabSubTabType");
            case "26.15.1":
                return new SearchBindings("com.linecorp.line.chat.tab.ui.a", "b", "f", "a71.b1", "j",
                        "j3.c5", "b", "j3.e5", "w61.a", "a",
                        "c2.p", "a", 1, 4, 5,
                        "kotlin.jvm.internal.f", "toChatTabSubTabType");
            case "26.15.0":
                return new SearchBindings("com.linecorp.line.chat.tab.ui.a", "b", "f", "a71.b1", "j",
                        "j3.b5", "b", "j3.d5", "w61.a", "a",
                        "c2.p", "a", 1, 4, 5,
                        "kotlin.jvm.internal.f", "toChatTabSubTabType");
            case "26.14.0":
                return new SearchBindings("m11.v0", "b", "f", "q11.t0", "j",
                        "h3.h5", "b", "h3.j5", "m11.a", "a",
                        "c2.p", "a", 1, 5, 4,
                        "kotlin.jvm.internal.f", "d");
            case "26.13.1":
                return new SearchBindings("r01.n0", "b", "f", "v01.q0", "i",
                        "h3.x4", "b", "h3.f5", "r01.a", "a",
                        "c2.p", "a", 2, 5, 1,
                        "kotlin.jvm.internal.f", "d");
            case "26.13.0":
                return new SearchBindings("s01.s0", "b", "f", "w01.o0", "j",
                        "h3.y4", "b", "h3.g5", "s01.a", "a",
                        "c2.p", "a", 2, 5, 1,
                        "kotlin.jvm.internal.f", "e");
            default: return null;
        }
    }
}
