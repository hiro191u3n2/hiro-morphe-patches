import android.Manifest;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.service.notification.NotificationListenerService;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE, shadows={RebindReplay.Approval.class,RebindReplay.Bind.class})
public class RebindReplay {
    @Implements(NotificationManager.class)
    public static class Approval {
        static boolean allowed, blocked;
        @Implementation protected boolean isNotificationListenerAccessGranted(ComponentName requested) {
            if (blocked) throw new SecurityException("fixture: restricted listener query");
            return allowed && requested.getClassName().equals("io.github.jd1378.otphelper.NotificationListener");
        }
    }
    @Implements(NotificationListenerService.class)
    public static class Bind {
        static int count;
        @Implementation protected static void requestRebind(ComponentName component) { count++; }
    }
    static Class<?> cl(String name) throws Exception { return Class.forName(name); }
    static Object allocate(String name) throws Exception {
        var unsafe = cl("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return unsafe.getType().getMethod("allocateInstance",Class.class).invoke(unsafe.get(null),cl(name));
    }
    static void set(Object self, String owner, String key, Object value) throws Exception {
        var field = cl(owner).getDeclaredField(key);
        field.setAccessible(true);
        field.set(self,value);
    }

    void run(boolean sms,boolean receive,boolean allowed,boolean dismiss,boolean read,
             int originalState,int expectedState,int expectedRebinds) throws Exception {
        Approval.allowed=allowed;
        Bind.count=0;
        Context app = new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public int checkSelfPermission(String name) {
                if (Manifest.permission.RECEIVE_SMS.equals(name)) return receive ? 0 : -1;
                if (Manifest.permission.READ_SMS.equals(name)) throw new AssertionError("Unexpected inbox grant check");
                return super.checkSelfPermission(name);
            }
        };
        ComponentName receiver = new ComponentName(app,"io.github.jd1378.otphelper.SmsListener");
        app.getPackageManager().setComponentEnabledSetting(receiver,originalState,PackageManager.DONT_KILL_APP);
        Object workerSettings=cl("a7.d0").getConstructor().newInstance();
        set(workerSettings,"a7.d0","isSetupFinished_", true);
        set(workerSettings,"a7.d0","modeOfOperation_", sms?1:0);
        set(workerSettings,"a7.d0","isAutoDismissEnabled_",dismiss);
        set(workerSettings,"a7.d0","isAutoMarkAsReadEnabled_",read);
        assertSame(cl("a7.t").getField(sms?"f":"e").get(null),cl("a7.d0").getMethod("a0").invoke(workerSettings));
        Object repository=Proxy.newProxyInstance(cl("j7.e").getClassLoader(),new Class<?>[]{cl("j7.e")},(p,m,a)->{
            if (m.getName().equals("k")) return workerSettings;
            throw new UnsupportedOperationException(m.toString());
        });
        Object data=allocate("b6.j");
        HashMap<String,Object> inputs=new HashMap<>();
        inputs.put("silent",true);
        set(data,"b6.j","a",inputs);
        String type="io.github.jd1378.otphelper.worker.RebindListenersWorker";
        Object worker=allocate(type), params=allocate("androidx.work.WorkerParameters");
        set(worker,type,"g",repository);
        set(params,"androidx.work.WorkerParameters","b",data);
        set(worker,"b6.y","a",app);
        set(worker,"b6.y","b",params);
        Object result=cl(type).getMethod("c",cl("w7.c")).invoke(worker,new Object[]{null});
        assertEquals("b6.w",result.getClass().getName());
        assertEquals(expectedState,app.getPackageManager().getComponentEnabledSetting(receiver));
        assertEquals(expectedRebinds, Bind.count);
    }
    @Test public void restrictedListenerStatusCannotDisablePermittedSmsReception() throws Exception {
        Approval.blocked=true;
        try {run(true,true,false,false,false,2,0,0);}
        finally {Approval.blocked=false;}
    }
    @Test public void smsDoesNotRequireNotificationAccessForDetection() throws Exception {run(true,true,false,false,false,2,0,0);}
    @Test public void grantViaSettingsAfterSelectingSmsCanActivateReceiver() throws Exception {run(true,false,false,false,false,2,0,0);}
    @Test public void readUsesOnlyTheGrantedListener() throws Exception {run(true,true,true,false,true,2,0,1);}
    @Test public void dismissUsesOnlyTheGrantedListener() throws Exception {run(true,true,true,true,false,2,0,1);}
    @Test public void neitherActionGrantsAccess() throws Exception {run(true,true,false,true,true,0,0,0);}
    @Test public void notificationModeDisablesSmsReceiver() throws Exception {run(false,true,true,false,false,0,2,1);}

    boolean setup(boolean receive, boolean inbox, boolean listener, boolean readAction, boolean dismissAction) throws Exception {
        Object prefs=cl("a7.d0").getConstructor().newInstance();
        set(prefs,"a7.d0","modeOfOperation_",1);
        set(prefs,"a7.d0","isAutoMarkAsReadEnabled_",readAction);
        set(prefs,"a7.d0","isAutoDismissEnabled_",dismissAction);
        Object[] input = {prefs, true, listener, receive, inbox, true, false, false, false};
        Object[] result = new Object[1];
        Object emitter = Proxy.newProxyInstance(cl("y8.i").getClassLoader(),new Class<?>[]{cl("y8.i")},(proxy,m,args)->{
            result[0] = args[0];
            return null;
        });
        Object combined = allocate("f6.k");
        set(combined,"f6.k","h",1);
        set(combined,"f6.k","j",emitter);
        set(combined,"f6.k","k",input);
        cl("f6.k").getMethod("u",Object.class).invoke(combined,new Object[]{null});
        assertNotNull(result[0]);
        assertEquals(inbox,result[0].getClass().getField("d").getBoolean(result[0]));
        return result[0].getClass().getField("i").getBoolean(result[0]);
    }
    @Test public void setupChecksOnlyThePermissionsOfTheEnabledActions() throws Exception {
        for (boolean receive:new boolean[]{false,true}) for (boolean inbox:new boolean[]{false,true})
        for (boolean listener:new boolean[]{false,true}) for (boolean mark:new boolean[]{false,true})
        for (boolean dismiss:new boolean[]{false,true}) {
            assertEquals(receive && ((!mark && !dismiss) || listener), setup(receive,inbox,listener,mark,dismiss));
        }
    }
}
