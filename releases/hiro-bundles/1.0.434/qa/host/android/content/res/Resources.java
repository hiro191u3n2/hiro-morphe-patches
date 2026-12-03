package android.content.res;
import java.util.Map;
public class Resources {
    private final Map<String,Integer> ids;
    public Resources(Map<String,Integer> ids){this.ids=ids;}
    public int getIdentifier(String name,String type,String pkg){return ids.getOrDefault(type+"/"+name,0);}
}
