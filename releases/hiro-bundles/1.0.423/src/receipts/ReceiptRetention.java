package app.zipper.knot;

import app.zipper.knot.utils.LineDBUtils;
import java.util.Date;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import org.json.JSONObject;

public final class ReceiptRetention {
    static final long WINDOW = 5L * 24 * 60 * 60 * 1000;
    private static JSONObject checked;
    private static long nextSweep;
    private static long checkedAt;

    public static JSONObject read() {
        synchronized (SettingsStore.class) {
            JSONObject root = SettingsStore.loadReadHistory();
            long now = System.currentTimeMillis();
            if (root != checked || now < checkedAt || now >= nextSweep) {
                Result r = prune(root, now);
                checked = root;
                checkedAt = now;
                nextSweep = r.next;
                if (r.changed) SettingsStore.saveReadHistory(root);
            }
            return root;
        }
    }

    // Called with the original event timestamp before adding remote receipt records.
    public static boolean accept(long stamp) {
        long now = System.currentTimeMillis();
        if (stamp <= now - WINDOW || stamp <= 0) return false;
        synchronized (SettingsStore.class) {
            // The stock format stores timestamps with one-second precision.
            nextSweep = Math.min(nextSweep, (stamp / 1000) * 1000 + WINDOW);
        }
        return true;
    }

    static final class Result {
        long next = Long.MAX_VALUE;
        boolean changed;
    }

    static Result prune(JSONObject root, long now) {
        Result result = new Result();
        JSONObject rooms = root.optJSONObject("c");
        if (rooms == null) return result;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        format.setLenient(false);
        for (Iterator<String> ci = rooms.keys(); ci.hasNext();) {
            JSONObject room = rooms.optJSONObject(ci.next());
            JSONObject messages = room == null ? null : room.optJSONObject("m");
            Set<String> active = new HashSet<>();
            long firstRetained = Long.MAX_VALUE;
            if (messages != null) {
                for (Iterator<String> mi = messages.keys(); mi.hasNext();) {
                    String messageId = mi.next();
                    JSONObject message = messages.optJSONObject(messageId);
                    JSONObject readers = message == null ? null : message.optJSONObject("r");
                    boolean hadReaders = readers != null && readers.length() > 0;
                    if (readers != null) {
                        for (Iterator<String> ri = readers.keys(); ri.hasNext();) {
                            String reader = ri.next();
                            if (retain(readers.optJSONObject(reader), "t", format, now, result)) active.add(reader);
                            else { ri.remove(); result.changed = true; }
                        }
                    }
                    if ((readers == null || readers.length() == 0) &&
                            (hadReaders || !retain(message, "ct", format, now, result))) {
                        mi.remove();
                        result.changed = true;
                    } else { firstRetained = Math.min(firstRetained, numeric(messageId, Long.MAX_VALUE)); }
                }
            }
            if (messages == null || messages.length() == 0) {
                ci.remove();
                result.changed = true;
            } else {
                JSONObject marks = room.optJSONObject("rh");
                if (marks != null) for (Iterator<String> ri = marks.keys(); ri.hasNext();) {
                    String reader=ri.next();
                    // Keep just the cursor while it covers a retained group message. Without it
                    // a later group receipt could recreate an expired time on that old message.
                    if (!active.contains(reader) && marks.optLong(reader,0) < firstRetained) {
                        ri.remove(); result.changed = true;
                    }
                }
            }
        }
        return result;
    }

    private static long numeric(String value,long fallback) {
        try { return Long.parseLong(value); } catch(NumberFormatException e) { return fallback; }
    }

    public static boolean mark(JSONObject room,String reader,long at,long hi) throws org.json.JSONException {
        JSONObject messages=room.optJSONObject("m");
        if(messages==null) return false;
        JSONObject marks=room.optJSONObject("rh");
        long previous=marks==null ? 0 : marks.optLong(reader,0);
        String name=null, time=null;
        boolean changed=false;
        for(Iterator<String> i=messages.keys();i.hasNext();) {
            String key=i.next();
            long id=numeric(key,-1);
            if(id<=previous || id>hi) continue;
            JSONObject message=messages.optJSONObject(key);
            if(message==null) continue;
            JSONObject reads=message.optJSONObject("r");
            if(reads==null) message.put("r",reads=new JSONObject());
            if(reads.has(reader)) continue;
            if(time==null) {
                name=LineDBUtils.resolveMemberName(reader);
                if(name==null) name="Unknown";
                time=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.getDefault()).format(new Date(at));
            }
            reads.put(reader,new JSONObject().put("n",name).put("t",time));
            changed=true;
        }
        return changed;
    }

    private static boolean retain(JSONObject entry, String key, SimpleDateFormat format, long now, Result result) {
        if (entry == null) return false;
        try {
            long timestamp = format.parse(entry.optString(key)).getTime();
            if (timestamp <= now - WINDOW) return false;
            result.next = Math.min(result.next, timestamp + WINDOW);
            return true;
        } catch (ParseException e) { return false; }
    }
}
