package app.zipper.knot;

final class TalkOrderBindings {
    static String[] forVersion(String version) {
        if (version == null) return null;
        switch (version) {
            case "26.19.2":
                return new String[] {"s52.s0", "x52.b", "jp.naver.line.android.model.c", "s52.t0", "b"};
            case "26.19.1":
            case "26.19.0":
                return new String[] {"s52.v0", "x52.b", "jp.naver.line.android.model.c", "s52.w0", "b"};
            case "26.18.2":
                return new String[] {"z42.q0", "e52.b", "jp.naver.line.android.model.c", "z42.r0", "b"};
            case "26.17.1":
            case "26.17.0":
                return new String[] {"s32.r0", "x32.b", "jp.naver.line.android.model.c", "s32.s0", "b"};
            case "26.16.0":
                return new String[] {"d22.z0", "i22.b", "jp.naver.line.android.model.c", "d22.a1", "b"};
            case "26.15.1":
            case "26.15.0":
                return new String[] {"m22.u0", "r22.b", "jp.naver.line.android.model.c", "m22.v0", "b"};
            case "26.14.0":
                return new String[] {"qw1.u0", "vw1.b", "jp.naver.line.android.model.c", "qw1.v0", "b"};
            case "26.13.1":
                return new String[] {"jv1.u0", "ov1.b", "jp.naver.line.android.model.c", "jv1.v0", "b"};
            case "26.13.0":
                return new String[] {"kv1.s0", "pv1.b", "jp.naver.line.android.model.c", "kv1.t0", "b"};
            default: return null;
        }
    }
}
