package app.zipper.knot;

/** Extracted from LINE release DEX files. Older chat search headers have no assist row. */
final class RoomBindings {
    final String assist;
    final String header;
    final String bindButton;
    final String slot;
    final String action;
    final String helper;
    final String getButton;
    final String input;
    final String bindInput;
    final String state;
    final String icon;
    final String record;
    RoomBindings(String assist, String header, String bindButton, String slot, String action, String helper, String getButton, String input, String bindInput, String state, String icon, String record) {
        this.assist = assist;
        this.header = header;
        this.bindButton = bindButton;
        this.slot = slot;
        this.action = action;
        this.helper = helper;
        this.getButton = getButton;
        this.input = input;
        this.bindInput = bindInput;
        this.state = state;
        this.icon = icon;
        this.record = record;
    }
    static RoomBindings forVersion(String version) {
        switch (version) {
            case "26.19.2":
                return new RoomBindings("u12.a", "tm1.p0", "f", "rf8.e", "tm1.h0", "e",
                        "h", "com.linecorp.line.chat.ui.impl.message.input.send.c", "a", "com.linecorp.line.chat.ui.impl.message.input.send.b", "t", "com.linecorp.line.chat.ui.impl.message.input.send.b$d");
            case "26.19.1":
            case "26.19.0":
                return new RoomBindings("u12.c", "tm1.n0", "f", "rf8.e", "tm1.g0", "e",
                        "h", "com.linecorp.line.chat.ui.impl.message.input.send.c", "a", "com.linecorp.line.chat.ui.impl.message.input.send.b", "t", "com.linecorp.line.chat.ui.impl.message.input.send.b$d");
            case "26.18.2":
                return new RoomBindings("d12.d", "im1.u0", "g", "pn8.e", "im1.m0", "e",
                        "h", "com.linecorp.line.chat.ui.impl.message.input.send.c", "a", "com.linecorp.line.chat.ui.impl.message.input.send.b", "t", "com.linecorp.line.chat.ui.impl.message.input.send.b$d");
            case "26.17.1":
            case "26.17.0":
                return new RoomBindings("wz1.c", "nl1.o0", "f", "tn8.e", "nl1.g0", "e",
                        "h", "com.linecorp.line.chat.ui.impl.message.input.send.c", "a", "com.linecorp.line.chat.ui.impl.message.input.send.b", "t", "com.linecorp.line.chat.ui.impl.message.input.send.b$d");
            case "26.16.0":
                return new RoomBindings("hy1.c", "wk1.t0", "g", "cm8.d", "wk1.o0", "e",
                        "h", "com.linecorp.line.chat.ui.impl.message.input.send.c", "a", "com.linecorp.line.chat.ui.impl.message.input.send.b", "r", "com.linecorp.line.chat.ui.impl.message.input.send.b$d");
            case "26.15.1":
                return new RoomBindings("ry1.d", "il1.z0", "g", "qi8.d", "il1.q0", "e",
                        "h", "com.linecorp.line.chat.ui.impl.message.input.send.c", "a", "com.linecorp.line.chat.ui.impl.message.input.send.b", "p", "com.linecorp.line.chat.ui.impl.message.input.send.b$d");
            case "26.15.0":
                return new RoomBindings("ry1.d", "il1.c1", "g", "qi8.d", "il1.t0", "e",
                        "h", "com.linecorp.line.chat.ui.impl.message.input.send.c", "a", "com.linecorp.line.chat.ui.impl.message.input.send.b", "p", "com.linecorp.line.chat.ui.impl.message.input.send.b$d");
            case "26.14.0":
                return new RoomBindings(null, "ag1.t1", "g", "rb8.d", "ag1.i1", "e",
                        "h", "dl1.r", "a", "dl1.d", "p", "dl1.d$d");
            case "26.13.1":
                return new RoomBindings(null, "ff1.q1", "g", "y98.d", "ff1.g1", "e",
                        "h", "hk1.q", "a", "hk1.d", "p", "hk1.d$d");
            case "26.13.0":
                return new RoomBindings(null, "gf1.k1", "g", "ba8.d", "gf1.e1", "e",
                        "h", "ik1.p", "a", "ik1.d", "p", "ik1.d$d");
            default: return null;
        }
    }
}
