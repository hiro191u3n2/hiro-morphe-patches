package app.zipper.knot;

final class CallBindings {
    final String flowOwner, flowField, connected, serviceField, freeCall, settings, key, locator, locate, keyType, read, write, impl, emptyType, emptyField, unitType, unitField;
    private CallBindings(String flowOwner, String flowField, String connected, String serviceField, String freeCall, String settings, String key, String locator, String locate, String keyType, String read, String write, String impl, String emptyType, String emptyField, String unitType, String unitField) {
        this.flowOwner = flowOwner;
        this.flowField = flowField;
        this.connected = connected;
        this.serviceField = serviceField;
        this.freeCall = freeCall;
        this.settings = settings;
        this.key = key;
        this.locator = locator;
        this.locate = locate;
        this.keyType = keyType;
        this.read = read;
        this.write = write;
        this.impl = impl;
        this.emptyType = emptyType;
        this.emptyField = emptyField;
        this.unitType = unitType;
        this.unitField = unitField;
    }
    static CallBindings forVersion(String version) {
        switch (version) {
            case "26.19.2":
                return new CallBindings("yj7.n", "c", "mi7.c$a", "b", "FREE_CALL", "yi7.b", "Vc",
                        "pj7.i", "a", "bd0.a", "a", "d", "m68.a", "qm8.j", "a", "lm8.j0", "a");
            case "26.19.1":
            case "26.19.0":
                return new CallBindings("yj7.n", "c", "mi7.c$a", "b", "FREE_CALL", "yi7.b", "Vc", "pj7.i", "a", "bd0.a", "a", "d", "m68.a", "qm8.i", "a", "lm8.i0", "a");
            case "26.18.2":
                return new CallBindings("ur7.n", "c", "iq7.c$a", "b", "FREE_CALL", "uq7.b", "Pb", "lr7.i", "a", "mc0.a", "a", "d", "je8.a", "pu8.h", "a", "ku8.i0", "a");
            case "26.17.1":
            case "26.17.0":
                return new CallBindings("qr7.n", "c", "eq7.c$a", "b", "FREE_CALL", "qq7.b", "O8", "hr7.i", "a", "pc0.a", "a", "d", "oe8.a", "su8.i", "a", "nu8.i0", "a");
            case "26.16.0":
                return new CallBindings("aq7.o", "c", "oo7.c$a", "b", "FREE_CALL", "ap7.b", "l0", "rp7.h", "a", "sc0.a", "a", "d", "yc8.a", "bt8.j", "a", "vs8.i0", "a");
            case "26.15.1":
                return new CallBindings("io7.n", "c", "wm7.c$a", "b", "FREE_CALL", "in7.b", "k5", "zn7.h", "a", "sc0.a", "a", "d", "m98.a", "op8.i", "a", "ip8.i0", "a");
            case "26.15.0":
                return new CallBindings("io7.o", "c", "wm7.c$a", "b", "FREE_CALL", "in7.b", "k5", "zn7.h", "a", "sc0.a", "a", "d", "m98.a", "op8.j", "a", "ip8.i0", "a");
            case "26.14.0":
                return new CallBindings("kh7.n", "c", "yf7.c$a", "b", "FREE_CALL", "kg7.b", "G5", "bh7.i", "a", "o70.a", "a", "d", "o28.a", "oi8.j", "a", "kotlin.Unit", "INSTANCE");
            case "26.13.1":
                return new CallBindings("rf7.n", "c", "fe7.c$a", "b", "FREE_CALL", "re7.b", "l9", "if7.h", "a", "r70.a", "a", "d", "v08.a", "vg8.j", "a", "kotlin.Unit", "INSTANCE");
            case "26.13.0":
                return new CallBindings("tf7.o", "c", "he7.c$a", "b", "FREE_CALL", "te7.b", "sa", "kf7.h", "a", "s70.a", "a", "d", "y08.a", "yg8.j", "a", "kotlin.Unit", "INSTANCE");
            default: return null;
        }
    }
}
