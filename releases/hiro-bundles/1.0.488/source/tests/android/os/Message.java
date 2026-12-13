package android.os;

public final class Message {
    public int what, arg1;
    public Object obj;
    public Message(int event, int value) {
        what = event;
        arg1 = value;
    }
}
