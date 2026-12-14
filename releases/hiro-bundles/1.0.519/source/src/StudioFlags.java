package app.zipper.knot;

/** Stable per-route preference bits. No network or codec negotiation. */
final class StudioFlags {
    static final int AUTO_EQ=1, MUD=2, LEVEL=4, SIBILANCE=8, PEAK=16, ROOM=32,
        AIR=64, WIND=128, BREATH=256, EDGES=512, NATURAL=1024, ENV=2048,
        RXAI=4096, TXAI=8192, LITE=16384;
    private StudioFlags() {}
}
