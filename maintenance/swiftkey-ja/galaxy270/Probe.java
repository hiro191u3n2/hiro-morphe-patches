package org.hirotests.galaxy270;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.*;

public final class Probe extends Instrumentation {
    private static final String IME = "com.touchtype.swiftkey.beta";
    // Only literal public test cases are accepted. No command line input text.
    private static final String[][] CASES = {
        {"ashitahahare","明日は晴れ"}, {"soragaaoi","空が青い"},
        {"yasaiwoarau","野菜を洗う"}, {"chizuwomiru","地図を見る"},
        {"amegayanda","雨がやんだ"}, {"asgitahahare","明日は晴れ"},
        {"ashitahhare","明日は晴れ"}, {"ashittahahare","明日は晴れ"},
        {"ashtiahahare","明日は晴れ"},
        {"asgitahajare","明日は晴れ"}, {"asgitahajsre","明日は晴れ"}
    };
    private Field field;
    private UiAutomation ui;
    private String slotId;
    private boolean discover;
    private int phase;
    private final TreeSet<String> ids = new TreeSet<>();

    @Override public void onCreate(Bundle extras) {
        super.onCreate(extras);
        slotId = extras == null ? "" : extras.getString("slot", "");
        discover = slotId.isEmpty();
        start();
    }
    private void report(String value) {
        Bundle result = new Bundle();
        result.putString("GALAXY270", value);
        sendStatus(1, result);
    }
    private static void require(boolean ok) {
        if (!ok) throw new IllegalStateException();
    }
    private static String pkg(AccessibilityNodeInfo n) {
        return n == null ? "" : String.valueOf(n.getPackageName());
    }
    private AccessibilityNodeInfo keyboard() {
        require(field.hasWindowFocus() && field.editor.hasFocus() && !field.isFinishing());
        boolean focused = false;
        AccessibilityNodeInfo root = null;
        for (AccessibilityWindowInfo w : ui.getWindows()) {
            if (w.isFocused() && w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION)
                focused = getTargetContext().getPackageName().equals(pkg(w.getRoot()));
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                require(root == null);
                root = w.getRoot();
                require(IME.equals(pkg(root)) && root.isVisibleToUser());
            }
        }
        require(focused && root != null && root.refresh());
        return root;
    }
    private static Rect bounds(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }
    private Map<Character,Rect> keys;
    private int visited, firstRowY = Integer.MAX_VALUE;
    private void scan(AccessibilityNodeInfo n, Rect frame) {
        require(++visited <= 1600);
        if (n == null || !IME.equals(pkg(n))) return;
        if (n.isVisibleToUser()) {
            String id = n.getViewIdResourceName();
            if (discover && id != null && id.startsWith(IME + ":id/")) {
                String part = id.substring(id.indexOf('/') + 1);
                if (part.matches("[A-Za-z0-9_]{1,80}")) ids.add(part);
            }
            CharSequence t = n.getText();
            if (t == null || t.length() == 0) t = n.getContentDescription();
            if (n.isEnabled() && t != null && t.length() == 1) {
                char letter = Character.toLowerCase(t.charAt(0));
                Rect r = bounds(n);
                if (letter >= 'a' && letter <= 'z' && !r.isEmpty() && frame.contains(r)
                        && r.centerY() > frame.top + frame.height()/5) {
                    Rect previous = keys.put(letter,r);
                    require(previous == null || previous.equals(r));
                }
            }
        }
        for (int i=0; i<n.getChildCount(); ++i) scan(n.getChild(i), frame);
    }
    private Rect position(char c) {
        AccessibilityNodeInfo root = keyboard();
        keys = new HashMap<>(); visited = 0;
        Rect frame = bounds(root);
        scan(root,frame);
        if (discover) for (String id : ids) report("ID " + id);
        require(keys.size()==26);
        firstRowY = keys.get('q').centerY();
        int prevY = -1;
        for (String row : new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"}) {
            int x = -1, y = keys.get(row.charAt(0)).centerY();
            require(y > prevY);
            for (char key : row.toCharArray()) {
                Rect r = keys.get(key);
                require(r.centerX()>x && Math.abs(r.centerY()-y)<r.height()/3);
                x = r.centerX();
            }
            prevY = y;
        }
        return keys.get(c);
    }
    private long tap(char letter) {
        Rect r = position(letter);
        keyboard(); // Check focus again after traversing the IME.
        long start = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}) {
            MotionEvent m = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                    r.centerX(),r.centerY(),0);
            m.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try { require(ui.injectInputEvent(m,true)); } finally { m.recycle(); }
        }
        return start;
    }
    // Return left-to-right text in RAM only. No screenshots, input dumps or labels emitted.
    private List<String> row() {
        AccessibilityNodeInfo root = keyboard();
        Rect frame = bounds(root);
        List<AccessibilityNodeInfo> slots = new ArrayList<>();
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(IME + ":id/" + slotId)) {
            if (n.isVisibleToUser() && IME.equals(pkg(n))) slots.add(n);
        }
        if (slots.size() != 3) return null;
        slots.sort(Comparator.comparingInt(n -> bounds(n).left));
        List<String> text = new ArrayList<>();
        Rect prev = null;
        for (AccessibilityNodeInfo n : slots) {
            Rect r = bounds(n);
            if (r.isEmpty() || !frame.contains(r) || r.centerY() >= firstRowY
                    || (prev != null && (r.left<prev.right || r.top>=prev.bottom || r.bottom<=prev.top)))
                return null;
            CharSequence s = n.getText();
            if (s==null || s.length()==0) return null;
            text.add(s.toString());
            prev = r;
        }
        return text;
    }
    private void trial(int id) {
        String keys = CASES[id][0], target = CASES[id][1];
        runOnMainSync(() -> field.resetInput());
        SystemClock.sleep(650);
        boolean priorHit = false;
        for (int i=0; i<keys.length(); i++) {
            phase = 3;
            if (i==0) position(keys.charAt(i));
            List<String> before = row();
            require(i==0 || before!=null);
            phase = 4;
            long start = tap(keys.charAt(i)), first = -1, since = -1, elapsed;
            List<String> last = null;
            int samples = 0;
            phase = 5;
            while (true) {
                List<String> current = row();
                elapsed = SystemClock.uptimeMillis() - start;
                require(elapsed < 2000);
                if (!Objects.equals(current,last)) { since = elapsed; samples = 0; }
                last = current;
                if (last!=null && first==-1 && !last.equals(before)) first=elapsed;
                if (last!=null && ++samples>=3 && elapsed-since>=150
                        && elapsed>=(first<0 ? 600 : 300)) break;
                SystemClock.sleep(16);
            }
            int slot = last.indexOf(target) + 1;
            int lost = priorHit && slot==0 ? 1 : 0;
            priorHit = slot>0;
            report("KEY " + id + " " + (i+1) + " " + keys.length() + " " + slot + " "
                   + lost + " " + first + " " + elapsed);
        }
    }
    @Override public void onStart() {
        boolean ok = false;
        try {
            phase = 1;
            require(discover || slotId.matches("[A-Za-z0-9_]{1,80}"));
            ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo info = ui.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            ui.setServiceInfo(info);
            field = (Field)startActivitySync(new Intent(getTargetContext(),Field.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            runOnMainSync(() -> field.resetInput());
            SystemClock.sleep(1100);
            phase = 2;
            if (discover) {
                tap('a');
                SystemClock.sleep(600);
                position('a');
                report("DISCOVERED");
            } else {
                for (int i=0; i<CASES.length; ++i) trial(i);
                report("DONE " + CASES.length);
            }
            ok = true;
        } catch (RuntimeException | AssertionError e) {
            report("STOP " + phase);
        } finally {
            if (field!=null) runOnMainSync(() -> { field.editor.setText(""); field.finishAndRemoveTask(); });
            finish(ok ? -1 : 0, new Bundle());
        }
    }
}
