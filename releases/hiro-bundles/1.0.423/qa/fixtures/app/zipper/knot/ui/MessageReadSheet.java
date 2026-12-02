package app.zipper.knot.ui;
public final class MessageReadSheet {
    public static int calls;
    public static String last;
    public static void show(android.content.Context context,String room,String message) {
        calls++;
        last=room+"/"+message;
    }
}
