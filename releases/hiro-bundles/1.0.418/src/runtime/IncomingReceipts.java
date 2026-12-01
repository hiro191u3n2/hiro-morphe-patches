package app.zipper.knot;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;

final class IncomingReceipts implements AutoCloseable {
    private final SQLiteDatabase db;

    IncomingReceipts(Context context) {
        File file = new File(context.getNoBackupFilesDir(), "knot_local_receipts_v1.db");
        db = SQLiteDatabase.openOrCreateDatabase(file, null);
        db.execSQL("CREATE TABLE IF NOT EXISTS receipts(account TEXT NOT NULL,room TEXT NOT NULL," +
                "hi INTEGER NOT NULL,lo INTEGER NOT NULL,observed INTEGER NOT NULL,since INTEGER NOT NULL," +
                "PRIMARY KEY(account,room,hi))");
        db.execSQL("CREATE INDEX IF NOT EXISTS receipt_expiry ON receipts(observed)");
    }

    void expire(long now) {
        db.delete("receipts", "observed <= ?", new String[]{Long.toString(now - ReceiptRetention.WINDOW)});
    }

    void record(String account, String room, long hi, long now, long start) {
        if (hi <= 0 || account == null || account.isEmpty() || room == null || room.isEmpty()) return;
        db.beginTransaction();
        try {
            expire(now);
            long previous = 0;
            try (Cursor c = db.rawQuery("SELECT hi FROM receipts WHERE account=? AND room=? ORDER BY hi DESC LIMIT 1",
                    new String[]{account, room})) {
                if (c.moveToFirst()) previous = c.getLong(0);
            }
            if (hi > previous) {
                db.execSQL("INSERT INTO receipts(account,room,hi,lo,observed,since) VALUES(?,?,?,?,?,?)",
                        new Object[]{account,room,hi,previous,now,previous == 0 ? Math.max(start,now-ReceiptRetention.WINDOW) : 0});
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    long lookup(String account, String room, long id, long created, long now) {
        if (account == null || id <= 0) return 0;
        try (Cursor c = db.rawQuery("SELECT lo,hi,observed,since FROM receipts WHERE account=? AND room=? AND hi>=? ORDER BY hi LIMIT 1",
                new String[]{account,room,Long.toString(id)})) {
            if (!c.moveToFirst() || id <= c.getLong(0) || c.getLong(2) <= now-ReceiptRetention.WINDOW) return 0;
            // Without a prior watermark, only the endpoint and messages created since observation began are known.
            if (id != c.getLong(1) && c.getLong(0) == 0 && (created <= 0 || created < c.getLong(3) || created > c.getLong(2))) return 0;
            return c.getLong(2);
        }
    }

    void clear(String account, String room) {
        if(account != null) db.delete("receipts", "account=? AND room=?", new String[]{account,room});
    }

    public void close() { db.close(); }
}
