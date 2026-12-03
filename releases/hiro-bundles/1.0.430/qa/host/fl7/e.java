package fl7;
import android.content.*;
import android.app.PendingIntent;
public class e {
 public static boolean switchBeforeSend;
 public static PendingIntent d(Context c, gj7.c info) {
  if (switchBeforeSend) yj7.n.c.state=new mi7.c.a("replacement");
  return PendingIntent.getBroadcast(c,info.id.hashCode(),new Intent("test.hangup").setPackage(c.getPackageName())
    .putExtra("id",info.id),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
}
