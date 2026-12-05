import android.database.sqlite.*;
import android.os.Looper;
import android.widget.Toast;
import java.lang.reflect.*;
import java.util.concurrent.CancellationException;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowToast;
import static org.junit.Assert.*;

/** Real receiver -> synthetic SMS -> APK's worker and continuation, with a controllable optional Room insert. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=37,manifest=Config.NONE,shadows=HistoryReplay.ToastFailure.class)
public class HistoryReplay {
 public static int mode;
 private static final int FULL=1, SUSPEND=2, CANCEL=3, HEALTHY=4;
 static Object continuation;
 static boolean toastUnavailable;
 static int toastAttempts, roomCalls;
 boolean revokeBeforeWorker;
 final OrderReplay pipeline = new OrderReplay();
 static final String WORKER="io.github.jd1378.otphelper.worker.CodeDetectedWorker";
 static final boolean BEFORE=Boolean.getBoolean("worker.old");

 @Implements(Toast.class) public static class ToastFailure extends ShadowToast {
  @Implementation protected void show(){
   toastAttempts++;
   if(toastUnavailable)throw new IllegalStateException("fixture toast unavailable");
   super.show();
  }
 }
 @Before public void setUp()throws Exception {
  mode=0; continuation=null;toastUnavailable=false;toastAttempts=0;roomCalls=0;
  pipeline.reset();pipeline.setup();
 }
 @After public void clear(){mode=0;continuation=null;toastUnavailable=false;}
 public static Object room(Object cont)throws Exception {
  roomCalls++;
  switch(mode){
   case FULL:throw new SQLiteFullException("fixture");
   case SUSPEND:continuation=cont;return suspended();
   case CANCEL:throw new CancellationException();
   case HEALTHY:return 41L;
   default:throw new AssertionError();
  }
 }
 static Object suspended()throws Exception{return QueueReplay.cl("x7.a").getField("d").get(null);}
 Object settings(Object initial,Object continuation)throws Exception {return initial;}
 Object start(int outcome,boolean toast)throws Exception {
  Object data=pipeline.receive("認証コード：123456");
  Object cfg=QueueReplay.cl("a7.d0").getConstructor().newInstance();
  QueueReplay.set(cfg,"a7.d0","modeOfOperation_",1);
  QueueReplay.set(cfg,"a7.d0","isHistoryDisabled_",false);
  QueueReplay.set(cfg,"a7.d0","isAutoCopyEnabled_",true);
  QueueReplay.set(cfg,"a7.d0","isPostNotifEnabled_",true);
  QueueReplay.set(cfg,"a7.d0","isShowToastEnabled_",toast);
  Class<?> repository=QueueReplay.cl("j7.e");
  Object prefs=Proxy.newProxyInstance(repository.getClassLoader(),new Class<?>[]{repository},(p,m,a)->{
   if(m.getName().equals("k"))return settings(cfg,a[0]);throw new AssertionError(m);
  });
  Object worker=QueueReplay.allocate(WORKER),params=QueueReplay.allocate("androidx.work.WorkerParameters");
  QueueReplay.set(params,"androidx.work.WorkerParameters","b",data);
  QueueReplay.set(worker,"b6.y","a",pipeline.context);QueueReplay.set(worker,"b6.y","b",params);
  QueueReplay.set(worker,WORKER,"h",prefs);QueueReplay.set(worker,WORKER,"i",pipeline.lastIgnored);
  QueueReplay.set(worker,WORKER,"j",pipeline.lastHolder);
  Object db=QueueReplay.cl("io.github.jd1378.otphelper.data.local.db.OtpHelperDatabase_Impl").getConstructor().newInstance();
  QueueReplay.set(worker,WORKER,"g",db);
  if(revokeBeforeWorker)Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(android.Manifest.permission.RECEIVE_SMS);
  mode=outcome;
  return QueueReplay.cl(WORKER).getMethod("c",QueueReplay.cl("w7.c")).invoke(worker,new Object[]{null});
 }
 Object resume(Throwable error)throws Exception{
  assertNotNull(continuation);
  Object failure=QueueReplay.cl("s7.j").getConstructor(Throwable.class).newInstance(error);
  return continuation.getClass().getMethod("u",Object.class).invoke(continuation,failure);
 }
 interface Attempt {Object run() throws Exception;}
 void fails(Class<?> type,Attempt attempt)throws Exception{
  try{attempt.run();fail("expected "+type.getName());}catch(InvocationTargetException e){assertTrue(e.getCause().toString(),type.isInstance(e.getCause()));}
  assertNull(pipeline.clipboard());assertEquals(0,pipeline.manager.getActiveNotifications().length);
 }
 void delivered(Object result,long row){
  assertEquals("b6.w",result.getClass().getName());
  assertEquals("123456",pipeline.clipboard());
  var records=pipeline.manager.getActiveNotifications();
  assertEquals(1, records.length);
  var n=records[0].getNotification();
  assertEquals("123456",n.extras.getString("code"));
  assertEquals(row,n.extras.getLong("historyId"));
 }
 @Test public void revokedPermissionBeforeWorkerSkipsHistory()throws Exception {
  revokeBeforeWorker=true;
  Object result=start(HEALTHY,false);
  if(Boolean.getBoolean("access.old")){delivered(result,41);assertEquals(1,roomCalls);}
  else{assertEquals("b6.w",result.getClass().getName());assertEquals(0,roomCalls);assertNull(pipeline.clipboard());}
 }
 @Test public void revokedPermissionDuringDatabaseInsertSuppressesRemainingEffects() throws Exception {
  assertSame(suspended(),start(SUSPEND,true));
  Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(android.Manifest.permission.RECEIVE_SMS);
  Object result=continuation.getClass().getMethod("u",Object.class).invoke(continuation,41L);
  if(Boolean.getBoolean("access.old"))delivered(result,41);
  else {
   assertEquals("b6.w",result.getClass().getName());
   assertNull(pipeline.clipboard());assertEquals(0,pipeline.manager.getActiveNotifications().length);
  }
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertEquals(Boolean.getBoolean("access.old")?1:0,toastAttempts);
 }
 @Test public void revokedPermissionBeforeQueuedToastSuppressesCodeText() throws Exception {
  delivered(start(HEALTHY,true),41);
  Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(android.Manifest.permission.RECEIVE_SMS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertEquals(Boolean.getBoolean("access.old")?1:0,toastAttempts);
 }
 @Test public void synchronousDiskFull()throws Exception {
  if(BEFORE)fails(SQLiteFullException.class,()->start(FULL,false));
  else delivered(start(FULL,false),0);
 }
 @Test public void diskErrorAfterSuspend()throws Exception {
  assertSame(suspended(),start(SUSPEND,false));assertNull(pipeline.clipboard());
  var error=new SQLiteDiskIOException("fixture");
  if(BEFORE)fails(SQLiteDiskIOException.class,()->resume(error));
  else delivered(resume(error),0);
 }
 @Test public void healthyHistoryKeepsRealRow()throws Exception {delivered(start(HEALTHY,false),41);}
 @Test public void synchronousCancellationRemainsCancellation()throws Exception {fails(CancellationException.class,()->start(CANCEL,false));}
 @Test public void resumedCancellationRemainsCancellation()throws Exception {
  assertSame(suspended(),start(SUSPEND,false));fails(CancellationException.class,()->resume(new CancellationException()));
 }
 @Test public void unavailableToastCannotCrashMainThread()throws Exception{
  toastUnavailable=true;delivered(start(HEALTHY,true),41);
  if(BEFORE){
   try{Shadows.shadowOf(Looper.getMainLooper()).idle();fail("expected vendor toast failure");}
   catch(IllegalStateException e){assertEquals("fixture toast unavailable",e.getMessage());}
  }else Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertEquals(1,toastAttempts);
 }
}
