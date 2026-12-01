package app.zipper.knot;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import app.zipper.knot.utils.LineDBUtils;
import app.zipper.knot.utils.LineTheme;
import java.io.File;
import java.text.Collator;
import java.util.*;
import static app.zipper.knot.FixedTalkOrderOption.text;

final class TalkOrderEditor {
    private final Context context;
    private final SharedPreferences prefs;
    private final String account, before;
    private final List<String> selected, available = new ArrayList<>();
    private final Map<String,String> names = new LinkedHashMap<>();
    private final List<String> visible = new ArrayList<>();
    private final Rows adapter = new Rows();
    private final EditText search;
    private final ListView list;
    private final TextView status;
    private final AlertDialog dialog;

    static void open(Context context) {
        String account = LineDBUtils.getMyMid();
        if (account == null || account.isEmpty()) {
            Toast.makeText(context, text("LINEのトーク一覧を開いてから、もう一度お試しください。",
                    "Open your LINE chats, then try again.", "請先開啟 LINE 聊天列表，再試一次。"), Toast.LENGTH_LONG).show();
            return;
        }
        new TalkOrderEditor(context, account).show();
    }

    private TalkOrderEditor(Context host, String account) {
        this.account = account;
        prefs = SettingsStore.getContext().getSharedPreferences(FixedTalkOrderOption.SELECTED_PREFS, Context.MODE_PRIVATE);
        before = prefs.getString(account, "");
        selected = TalkOrder.decode(before);
        AlertDialog.Builder builder = new AlertDialog.Builder(host, LineTheme.dialogTheme(host));
        context = builder.getContext();
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), 0, dp(12), 0);
        search = new EditText(context);
        search.setSingleLine(true);
        search.setHint(text("友達の名前で検索", "Search friends by name", "搜尋好友名稱"));
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        body.setFocusableInTouchMode(true);
        body.addView(search);
        status = new TextView(context);
        status.setPadding(dp(6), dp(8), dp(6), dp(8));
        status.setText(text("トークを読み込み中…", "Loading chats…", "正在載入聊天室…"));
        body.addView(status);
        list = new ListView(context);
        list.setAdapter(adapter);
        body.addView(list, new LinearLayout.LayoutParams(-1, -2));
        dialog = builder.setTitle(FixedTalkOrderOption.customText(-41603)).setView(body)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(text("保存", "Save", "儲存"), null).create();
    }

    private void show() {
        dialog.show();
        LineTheme.applyDialogColors(dialog, context);
        Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setEnabled(false);
        save.setOnClickListener(v -> {
            if (!account.equals(LineDBUtils.getMyMid()) || !before.equals(prefs.getString(account, ""))) {
                Toast.makeText(context, text("一覧を開き直してください。", "Reopen the list.", "請重新開啟列表。"), Toast.LENGTH_LONG).show();
                dialog.dismiss();
                return;
            }
            prefs.edit().putString(account, String.join("\n", selected)).apply();
            dialog.dismiss();
            TalkOrderRefresh.request();
        });
        list.setOnItemClickListener((parent, view, index, rowId) -> toggle(visible.get(index)));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { render(); }
            public void afterTextChanged(Editable e) {}
        });
        new Thread(() -> {
            try {
                Map<String,String> loaded = readRooms();
                Collator collator = Collator.getInstance();
                List<String> ordered = new ArrayList<>(loaded.keySet());
                ordered.sort((a,b) -> collator.compare(loaded.get(a), loaded.get(b)));
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (!dialog.isShowing()) return;
                    names.putAll(loaded);
                    available.addAll(ordered);
                    render();
                    save.setEnabled(true);
                });
            } catch (RuntimeException e) {
                Knot.log("Knot: Cannot load talk order choices", e);
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (dialog.isShowing()) {
                        search.setEnabled(false);
                        status.setText(text("トーク一覧を読み込めませんでした。LINEのトーク一覧を開いてから、もう一度お試しください。",
                                "Could not load chats. Open the LINE chat list and try again.", "無法載入聊天室。請先開啟 LINE 聊天列表再試一次。"));
                    }
                });
            }
        }, "Knot-talk-picker").start();
    }

    private Map<String,String> readRooms() {
        File file = SettingsStore.getContext().getDatabasePath("naver_line");
        Map<String,String> rooms = new LinkedHashMap<>();
        // The same local chat table and archive flag used by Knot's chat-list features.
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
             Cursor c = db.rawQuery("SELECT chat_id, chat_name FROM chat WHERE chat_id LIKE 'u%' AND COALESCE(is_archived, 0) = 0", null)) {
            while (c.moveToNext()) {
                String id = c.getString(0);
                if (!account.equals(id)) rooms.put(id, c.getString(1));
            }
        }
        Map<String,LineDBUtils.MemberProfile> profiles = LineDBUtils.resolveMemberProfiles(rooms.keySet());
        for (Map.Entry<String,String> room : rooms.entrySet()) {
            LineDBUtils.MemberProfile profile = profiles.get(room.getKey());
            if (profile != null && profile.name != null && !profile.name.trim().isEmpty()) room.setValue(profile.name);
            if (room.getValue() == null || room.getValue().trim().isEmpty()) room.setValue(room.getKey());
        }
        return rooms;
    }

    private void toggle(String id) {
        if (!selected.remove(id)) selected.add(id);
        render();
    }

    private void render() {
        String query = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        visible.clear();
        visible.addAll(selected);
        Set<String> chosen = new HashSet<>(selected);
        for (String id : available) {
            if (!chosen.contains(id) && names.get(id).toLowerCase(Locale.getDefault()).contains(query)) visible.add(id);
        }
        status.setText(text("固定中 " + selected.size() + "件　↑↓で順番を変更",
                selected.size() + " pinned · Use arrows to reorder", "已固定 " + selected.size() + " 個　使用箭頭排序"));
        if (visible.isEmpty()) status.setText(text("該当するトークがありません", "No matching chats", "沒有符合的聊天室"));
        adapter.notifyDataSetChanged();
    }

    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    private final class Rows extends BaseAdapter {
        public int getCount() { return visible.size(); }
        public Object getItem(int i) { return visible.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int index, View recycled, ViewGroup parent) {
            String id = visible.get(index), name = names.getOrDefault(id, id);
            boolean fixed = index < selected.size();
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(48));
            CheckBox choice = new CheckBox(context);
            choice.setText(fixed ? (index + 1) + ". " + name : name);
            choice.setChecked(fixed);
            choice.setOnClickListener(v -> toggle(id));
            row.addView(choice, new LinearLayout.LayoutParams(0, -2, 1f));
            if (fixed) {
                arrow(row, id, name, -1, index > 0);
                arrow(row, id, name, 1, index + 1 < selected.size());
            }
            return row;
        }
        private void arrow(LinearLayout row, String id, String name, int step, boolean enabled) {
            Button button = new Button(context, null, android.R.attr.borderlessButtonStyle);
            button.setText(step < 0 ? "↑" : "↓");
            button.setPadding(0,0,0,0);
            String direction = step < 0 ? text("を上へ", " · move up", " 上移") : text("を下へ", " · move down", " 下移");
            button.setContentDescription(name + direction);
            button.setEnabled(enabled);
            button.setOnClickListener(v -> { if (TalkOrder.move(selected, id, step)) render(); });
            row.addView(button, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
    }
}
