package android.os;
import java.util.ArrayList;
import java.util.List;

public final class Handler {
    public final List<Message> waiting = new ArrayList<>();
    public boolean accepting = true;
    public void removeMessages(int what) {
        waiting.removeIf(m -> m.what == what);
    }
    public boolean sendMessage(Message m) {
        return accepting && waiting.add(m);
    }
}
