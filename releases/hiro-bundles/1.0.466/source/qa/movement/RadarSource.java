package app.hiro.yradar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Native weather/location responses stop here; Area and Renderer run without substitutions. */
final class RadarSource implements AutoCloseable {
    static Object currentUpdater;
    static LocalDateTime observation;
    static final List<RadarArea> snapshots = new ArrayList<>();
    private final CancellationSignal signal;

    RadarSource(Context context, CancellationSignal signal) { this.signal=signal; }
    static Object field(Object target,String name) throws Exception {
        return target.getClass().getField(name).get(target);
    }
    Object updater() { check(); return currentUpdater; }
    Object await(Object receiver,String method) throws Exception { return awaitBounded(receiver,method,1000); }
    Object awaitBounded(Object receiver,String method,int budget) throws Exception {
        check();
        Object value=receiver.getClass().getMethod(method).invoke(receiver);
        check();
        return value;
    }
    static final class Stamp { public LocalDateTime a; Stamp(LocalDateTime value) { a=value; } }
    static final class Frame { public Stamp b; Frame(LocalDateTime value) { b=new Stamp(value); } }
    Object observedFrame(Object updater) { check(); return new Frame(observation); }
    Bitmap snapshot(Object frame,RadarArea area,int width,int height,float ratio) {
        check();
        snapshots.add(area);
        Bitmap map=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        map.eraseColor(mapColor(area.latitude,area.longitude));
        return map;
    }
    static int mapColor(double latitude,double longitude) {
        return Color.rgb((int)Math.round(Math.abs(latitude)*10000)%255,(int)Math.round(Math.abs(longitude)*10000)%255,60);
    }
    void check() { if(signal.isCanceled()) throw new OperationCanceledException(); }
    @Override public void close() { }
}
