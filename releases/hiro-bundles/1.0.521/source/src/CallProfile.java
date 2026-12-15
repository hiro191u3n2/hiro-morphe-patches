package app.zipper.knot;

import static app.zipper.knot.StudioFlags.*;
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
    // Route settings are independent. Bypass is temporary, even when the user closes the panel.
    // Stored values 0..4 are shared with older installations.
    static final int SOFT=0, HIGH=1, MAX=2, NOISY=3, CUSTOM=4, FOCUS=5;
    private static final int BOTH=AUTO_EQ|MUD|LEVEL|SIBILANCE|PEAK|ROOM|EDGES|NATURAL|ENV|LITE;
    private static final int TX_MASK=BOTH|TXAI|WIND|BREATH, RX_MASK=BOTH|RXAI|AIR;
    int preset, strength, txFlags, rxFlags;
    boolean metrics, bypass;
    volatile Tuning tuning;
    static final class Tuning {
        final float send, receive;
        final NoiseMode noiseMode;
        final boolean clear, cancel;
        final int txFlags, rxFlags, strength;
        Tuning(int tx, int rx, NoiseMode mode, boolean clear, boolean cancel) {
            this(tx,rx,mode,clear,cancel,0,0,2);
        }
        Tuning(int tx, int rx, NoiseMode mode, boolean clear, boolean cancel,
               int txFlags, int rxFlags, int strength) {
            send=VoicePcm.gain(tx); receive=VoicePcm.gain(rx);
            this.txFlags=txFlags; this.rxFlags=rxFlags; this.strength=strength;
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
        clarity=flag("clarity"); echo=flag("echo"); metrics=flag("metrics");
        if (prefs.contains(key("preset"))) {
            readStudio("");
        } else if (!savedMode.isEmpty() || prefs.contains(key("noise")) || prefs.contains(key("clarity"))
                || prefs.contains(key("tx")) || prefs.contains(key("rx")) || prefs.contains(key("echo"))) {
            // Do not turn on new playback effects over an existing installation.
            preset=CUSTOM; strength=2; rxFlags=txFlags=0;
        } else {
            preset=HIGH;
            choose(HIGH);
        }
        update(); return true;
    }

    private void readStudio(String prefix) {
        preset=prefs.getInt(key(prefix+"preset"),CUSTOM);
        if (preset<SOFT || preset>FOCUS) preset=CUSTOM;
        txFlags=prefs.getInt(key(prefix+"txFlags"),0)&TX_MASK;
        rxFlags=prefs.getInt(key(prefix+"rxFlags"),0)&RX_MASK;
        strength=Math.max(1,Math.min(4,prefs.getInt(key(prefix+"strength"),2)));
        if (!prefix.isEmpty()) {
            clarity=flag(prefix+"clarity");
            String mode=prefs.getString(key(prefix+"noiseMode"),"off");
            noiseMode="rnnoise".equals(mode)?NoiseMode.RNNOISE:"device".equals(mode)?NoiseMode.DEVICE:NoiseMode.OFF;
        }
    }

    void choose(int choice) {
        if (choice==CUSTOM) {
            if (prefs.contains(key("custom.preset"))) readStudio("custom.");
            preset=CUSTOM;
            return;
        }
        if (choice<SOFT || choice>FOCUS) return;
        if (preset==CUSTOM) writeStudio(prefs.edit(),"custom.").apply();
        preset=choice;
        noiseMode=NoiseMode.RNNOISE;
        clarity=false;
        int basic=PEAK|EDGES|NATURAL|ENV;
        int balanced=basic|AUTO_EQ|MUD|LEVEL|SIBILANCE;
        strength=choice==SOFT?1:choice==HIGH?2:choice==FOCUS?4:3;
        txFlags=TXAI|(choice==SOFT?basic:balanced|WIND);
        rxFlags=choice==SOFT?basic:balanced|RXAI;
        if (choice==MAX || choice==FOCUS) {
            txFlags|=ROOM|BREATH;
            rxFlags|=ROOM;
            if (choice==FOCUS) rxFlags|=AIR;
        } else if (choice==NOISY) {
            // Avoid raising quiet background noise. Favor isolation over loudness.
            txFlags=(txFlags|BREATH|ROOM)&~(LEVEL|NATURAL);
            rxFlags=(rxFlags|ROOM)&~LEVEL;
        }
    }
    void toggle(boolean txSide,int bit,boolean on) {
        preset=CUSTOM;
        if (bit==LITE || txSide) txFlags=on?txFlags|bit:txFlags&~bit;
        if (bit==LITE || !txSide) rxFlags=on?rxFlags|bit:rxFlags&~bit;
        if (!txSide && on && (bit==AUTO_EQ || bit==MUD)) clarity=false;
    }
    void fixedClarity(boolean on) {
        preset=CUSTOM; clarity=on;
        if (on) rxFlags&=~(AUTO_EQ|MUD);
    }
    boolean lite() {return ((txFlags|rxFlags)&LITE)!=0;}
    private SharedPreferences.Editor writeStudio(SharedPreferences.Editor e,String prefix) {
        return e.putInt(key(prefix+"preset"),preset).putInt(key(prefix+"strength"),strength)
                .putInt(key(prefix+"txFlags"),txFlags).putInt(key(prefix+"rxFlags"),rxFlags)
                .putBoolean(key(prefix+"clarity"),clarity)
                .putString(key(prefix+"noiseMode"),noiseMode==NoiseMode.DEVICE?"device":noiseMode==NoiseMode.OFF?"off":"rnnoise");
    }
    void save() {
        update();
        SharedPreferences.Editor e=writeStudio(prefs.edit(),"").putInt(key("tx"),tx).putInt(key("rx"),rx)
                .putBoolean(key("echo"),echo).putBoolean(key("metrics"),metrics);
        if (preset==CUSTOM) writeStudio(e,"custom.");
        if (peer!=null) e.putInt("peer."+peer,trim);
        e.apply();
    }
    private String key(String field){return routeKey+"."+field;}
    private int number(String field){return VoicePcm.bound(prefs.getInt(key(field),0));}
    private boolean flag(String field){return prefs.getBoolean(key(field),false);}
    private void update(){
        txFlags=noiseMode==NoiseMode.RNNOISE?txFlags|TXAI:txFlags&~TXAI;
        if (bypass) {
            tuning=new Tuning(0,0,NoiseMode.OFF,false,false);
            return;
        }
        boolean low=lite();
        NoiseMode effective=low && noiseMode==NoiseMode.RNNOISE?NoiseMode.OFF:noiseMode;
        tuning=new Tuning(tx,VoicePcm.bound(rx+trim),effective,clarity,speaker && echo,
                low?txFlags&~TXAI:txFlags,low?rxFlags&~RXAI:rxFlags,strength);
    }
}
