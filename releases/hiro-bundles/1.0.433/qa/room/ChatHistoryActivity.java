package jp.naver.line.android.activity.chathistory;
import android.app.Activity;
import android.content.res.Resources;
public class ChatHistoryActivity extends Activity {
    public static final int HEADER = 0x0102ff10;
    public static final int INPUT = 0x0102ff11;
    public static final int MESSAGES = 0x0102ff12;
    private Resources testResources;
    @Override public Resources getResources(){
        Resources original=super.getResources();
        if(testResources==null) testResources=new Resources(original.getAssets(),original.getDisplayMetrics(),original.getConfiguration()){
            @Override public int getIdentifier(String name,String type,String pkg){
                if (name.equals("chat_ui_main_header")) return HEADER;
                if (name.equals("chat_ui_message")) return INPUT;
                if (name.equals("chat_ui_main_content_area")) return MESSAGES;
                return super.getIdentifier(name,type,pkg);
            }
        };
        return testResources;
    }
}
