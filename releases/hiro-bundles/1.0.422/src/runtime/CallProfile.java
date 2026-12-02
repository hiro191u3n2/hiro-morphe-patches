package app.zipper.knot;

import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

final class CallProfile {
    final SharedPreferences prefs;
    final String peer;
    private String routeKey;
    String routeName;
    boolean speaker;
    int tx, rx, trim;
    enum NoiseMode { OFF, DEVICE, RNNOISE }
    NoiseMode noiseMode;
    boolean clarity, echo;
    volatile Tuning tuning;
    static final class Tuning {
        final float send, receive;
        final NoiseMode noiseMode;
        final boolean clear, cancel;
        Tuning(int tx, int rx, NoiseMode mode, boolean clear, boolean cancel) {
            send=VoicePcm.gain(tx); receive=VoicePcm.gain(rx);
            this.noiseMode=mode; this.clear=clear; this.cancel=cancel;
        }
    }

    CallProfile(SharedPreferences prefs, String mid) {
        this.prefs = prefs;
        peer = mid != null && mid.matches("u[0-9a-fA-F]{32}") ? digest(mid) : null;
        select("unknown","確認中",false);
    }

    static String digest(String s) {
        try {
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            char[] hex="0123456789abcdef".toCharArray(); StringBuilder result=new StringBuilder(32);
            for (int i=0;i<16;i++) result.append(hex[(hash[i]&255)>>>4]).append(hex[hash[i]&15]);
            return result.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    boolean route(AudioManager manager, AudioDeviceInfo actual) {
        AudioDeviceInfo d=actual;
        if (d==null && Build.VERSION.SDK_INT>=31) d=manager.getCommunicationDevice();
        if (d==null) {
            if (manager.isBluetoothScoOn()) return select("bluetooth","Bluetooth",false);
            if (manager.isSpeakerphoneOn()) return select("speaker","スピーカー",true);
            if (manager.isWiredHeadsetOn()) return select("wired","有線イヤホン",false);
            return select("earpiece","受話口",false);
        }
        int type=d.getType();
        if (type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || type==24) return select("speaker","スピーカー",true);
        if (type==AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) return select("earpiece","受話口",false);
        String group=(type==7 || type==8 || type==26 || type==27 || type==23) ? "Bluetooth" :
                (type==3 || type==4) ? "有線イヤホン" : (type==11 || type==12 || type==22) ? "USB" : "外部出力";
        String name=String.valueOf(d.getProductName());
        String address=Build.VERSION.SDK_INT>=28 ? d.getAddress() : "";
        return select("device_"+type+"_"+digest(address.isEmpty()?name:address),
                name.isEmpty() || group.equals(name) ? group : group+" ("+name+")",false);
    }

    boolean select(String key,String name,boolean onSpeaker) {
        if (key.equals(routeKey)) return false;
        routeKey=key; routeName=name; speaker=onSpeaker;
        tx=number("tx"); rx=number("rx"); trim=peer==null ? 0 : VoicePcm.bound(prefs.getInt("peer."+peer,0));
        String savedMode=prefs.getString(key("noiseMode"),"");
        if ("device".equals(savedMode)) noiseMode=NoiseMode.DEVICE;
        else if ("off".equals(savedMode) || (savedMode.isEmpty() && prefs.contains(key("noise")) && !flag("noise")))
            noiseMode=NoiseMode.OFF;
        else noiseMode=NoiseMode.RNNOISE;
        clarity=flag("clarity"); echo=flag("echo");
        update(); return true;
    }
    void save() {
        SharedPreferences.Editor e=prefs.edit().putInt(key("tx"),tx).putInt(key("rx"),rx)
                .putString(key("noiseMode"),noiseMode==NoiseMode.DEVICE?"device":noiseMode==NoiseMode.OFF?"off":"rnnoise").putBoolean(key("clarity"),clarity).putBoolean(key("echo"),echo);
        if (peer!=null) e.putInt("peer."+peer,trim);
        e.apply(); update();
    }
    private String key(String field){return routeKey+"."+field;}
    private int number(String field){return VoicePcm.bound(prefs.getInt(key(field),0));}
    private boolean flag(String field){return prefs.getBoolean(key(field),false);}
    private void update(){tuning=new Tuning(tx,VoicePcm.bound(rx+trim),noiseMode,clarity,speaker && echo);}
}
