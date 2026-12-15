package app.zipper.knot;

import android.content.Context;
import java.util.List;

/** Knot supplies storage, locale selection and the parent switch for protecting recalls. */
public final class RecallOptions {
    static final String PEER = "hiro_recall_peer_red";
    static final String OWN = "hiro_recall_own_silent";
    private static final int FIRST = -63250;
    private static final String[] STRINGS = {
        "相手の送信取消を赤く表示",
        "取り消された吹き出しを薄い赤色にし、従来のマークを「送信取消」の表示に置き換えます。「送信取消を無効化」をオンにしてください。",
        "自分の通知なし取消で吹き出しを消す",
        "自分が通知なしで取り消したときだけLINE標準の処理で消します。通常の送信取消は変わりません。後でオフにしても本文は戻りません。"
    };
    public static void register(List<KnotConfig.Item> items) {
        int at=items.size();
        for(int n=0;n<items.size();n++)
            if("prevent_unsend_message".equals(items.get(n).key)){ at=n+1; break; }
        items.add(at,new KnotConfig.Item(PEER,FIRST,FIRST+1,true,KnotConfig.Category.PRIVACY,R.string.sec_privacy_message));
        items.add(at+1,new KnotConfig.Item(OWN,FIRST+2,FIRST+3,true,KnotConfig.Category.PRIVACY,R.string.sec_privacy_message));
    }
    public static String customText(int id) {
        int offset=id-FIRST;
        return offset>=0 && offset<STRINGS.length ? STRINGS[offset] : null;
    }
    public static boolean owns(String key) { return PEER.equals(key)||OWN.equals(key); }
    public static void install(Context c) { if(c!=null) RecallRows.configure(c); }
    static boolean enabled(String key) {
        try { return SettingsStore.get(key,true); }
        catch(Throwable e) { return false; }
    }
}
