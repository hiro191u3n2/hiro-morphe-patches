package app.zipper.knot;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import android.app.*;
import android.database.sqlite.SQLiteDatabase;
import android.content.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public class PickerUiTest {
    private Activity activity;
    private SharedPreferences prefs;
    private static <T> T find(View v,Class<T> type){
        if(type.isInstance(v))return type.cast(v);
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
            T found=find(((ViewGroup)v).getChildAt(i),type);
            if(found!=null)return found;
        }
        return null;
    }
    private AlertDialog open() throws Exception {
        TalkOrderEditor.open(activity);
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);
        for(int n=0;n<400&&!d.getButton(-1).isEnabled();n++){
            Thread.sleep(10);
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
        }
        assertTrue(d.getButton(-1).isEnabled());
        return d;
    }
    private LinearLayout row(ListView list,int i){return (LinearLayout)list.getAdapter().getView(i,null,list);}
    private String label(ListView list,int i){return ((CheckBox)row(list,i).getChildAt(0)).getText().toString();}
    @Before public void setup(){
        activity=Robolectric.buildActivity(Activity.class).setup().get();
        SettingsStore.testContext=activity.getApplicationContext();
        prefs=activity.getSharedPreferences(FixedTalkOrderOption.SELECTED_PREFS,0);
        prefs.edit().clear().commit();
        activity.getSharedPreferences("hiro_fixed_talk_order",0).edit().putString("u-self","u-b\nu-a").commit();
        activity.deleteDatabase("naver_line");
        try(SQLiteDatabase db=activity.openOrCreateDatabase("naver_line",0,null)){
            db.execSQL("CREATE TABLE chat(chat_id TEXT,chat_name TEXT,is_archived INTEGER)");
            db.execSQL("INSERT INTO chat VALUES ('u-a','old name',0),('u-b','Bob',0),('u-c','Cathy',0),('u-h','Hidden',1),('c-room','Group',0),('u-self','Self',0)");
        }
    }
    @Test public void selectMoveSearchSaveCancelAndUnpin()throws Exception{
        AlertDialog d=open();
        ListView list=find(d.getWindow().getDecorView(),ListView.class);
        assertEquals(3,list.getCount());assertEquals("Alice",label(list,0));assertEquals("Bob",label(list,1));
        ((CheckBox)row(list,1).getChildAt(0)).performClick();
        assertEquals("1. Bob",label(list,0));
        EditText search=find(d.getWindow().getDecorView(),EditText.class);
        search.setText("ali");assertEquals(2,list.getCount());
        ((CheckBox)row(list,1).getChildAt(0)).performClick();
        ((Button)row(list,1).getChildAt(1)).performClick();
        assertEquals("1. Alice",label(list,0));assertEquals("2. Bob",label(list,1));
        assertFalse(row(list,0).getChildAt(1).isEnabled());
        d.getButton(-1).performClick();
        assertEquals("u-a\nu-b",prefs.getString("u-self",null));
        d=open();list=find(d.getWindow().getDecorView(),ListView.class);
        ((Button)row(list,0).getChildAt(2)).performClick();
        assertEquals("1. Bob",label(list,0));d.getButton(-2).performClick();
        assertEquals("u-a\nu-b",prefs.getString("u-self",null));
        d=open();list=find(d.getWindow().getDecorView(),ListView.class);
        ((CheckBox)row(list,0).getChildAt(0)).performClick();
        d.getButton(-1).performClick();assertEquals("u-b",prefs.getString("u-self",null));
    }
}
