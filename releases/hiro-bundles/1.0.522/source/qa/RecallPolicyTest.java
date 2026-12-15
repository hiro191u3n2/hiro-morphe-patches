package app.zipper.knot;
import app.zipper.knot.utils.LineDBUtils;
import java.util.*;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RecallPolicyTest {
    private final LineVersion.Config config=new LineVersion.Config();
    private enum Kind {DESTROY_MESSAGE,NOTIFIED_DESTROY_MESSAGE,OTHER}
    private static class Op {
        final Kind c; final String i;
        Op(Kind op,String param3){c=op;i=param3;}
    }
    @Before public void setup(){SettingsStore.settings.clear();LineDBUtils.mid="self";}
    @Test public void fourOptionCombinations() {
        for(boolean peer:new boolean[]{false,true}) for(boolean own:new boolean[]{false,true}){
            SettingsStore.settings.put(RecallOptions.PEER,peer);
            SettingsStore.settings.put(RecallOptions.OWN,own);
            for(Kind kind:Kind.values()) for(String param:new String[]{null,"","1","2","0","-1","true","1.0","bad","2147483648"}){
                boolean expected=own && kind==Kind.DESTROY_MESSAGE && ("1".equals(param)||"2".equals(param));
                Op op=new Op(kind,param);
                assertEquals(expected,RecallPolicy.nativeOperation(op,config,"78234"));
                assertEquals(param,op.i);assertSame(kind,op.c);
                assertEquals(peer,RecallOptions.enabled(RecallOptions.PEER));
            }
        }
    }
    @Test public void invalidAndUnknownDoNotClear() {
        Op op=new Op(Kind.DESTROY_MESSAGE,"1");
        for(String id:new String[]{null,"","0","x","-1","99999999999999999999999999999"})
            assertFalse(RecallPolicy.nativeOperation(op,config,id));
        assertFalse(RecallPolicy.nativeOperation(null,config,"32"));
        config.unsend.operationParam3Field="missing";
        assertFalse(RecallPolicy.nativeOperation(op,config,"32"));
    }
    @Test public void distinguishSilentFromNoMarkAndRegular() {
        for(String who:new String[]{"self","peer","",null}){
            hi8.i msg=new hi8.i(who);
            boolean own="self".equals(who);
            assertEquals(own,RecallPolicy.nativeType(msg,"913","UNSENT_SILENT"));
            for(String type:new String[]{"UNSENT","UNSENT_NO_MARK","MESSAGE",null})
                assertFalse(RecallPolicy.nativeType(msg,"913",type));
            for(String value:new String[]{"1","true","false","0","",null}){
                Map<String,String> map=Collections.singletonMap("SILENTLY_UNSENT",value);
                assertEquals(own&&("1".equals(value)||"true".equals(value)),RecallPolicy.nativeMap(msg,"913",map));
                assertFalse(RecallPolicy.nativeMap(msg,"913",Collections.singletonMap("UNSENT",value)));
            }
        }
        LineDBUtils.mid=null;
        assertFalse(RecallPolicy.nativeType(new hi8.i("self"),"913","UNSENT_SILENT"));
    }
    @Test public void conversionCanFollowConfirmedOperation() {
        assertTrue(RecallPolicy.nativeOperation(new Op(Kind.DESTROY_MESSAGE,"1"),config,"112233"));
        assertTrue(RecallPolicy.nativeType(new Object(),"112233","UNSENT_SILENT"));
        assertFalse(RecallPolicy.nativeType(new Object(),"112232","UNSENT_SILENT"));
        assertFalse(RecallPolicy.nativeType(new Object(),"112233","UNSENT_NO_MARK"));
        SettingsStore.settings.put(RecallOptions.OWN,false);
        assertFalse(RecallPolicy.nativeType(new Object(),"112233","UNSENT_SILENT"));
        assertFalse(RecallPolicy.nativeMap(new hi8.i("self"),"112233",Collections.singletonMap("SILENTLY_UNSENT","1")));
    }
    @Test public void independentKnotSwitches(){
        List<KnotConfig.Item> items=new ArrayList<>();
        for(String k:new String[]{"prev","prevent_unsend_message","next"}) items.add(new KnotConfig.Item(k,2,3,false,KnotConfig.Category.PRIVACY,42));
        RecallOptions.register(items);
        assertEquals(5,items.size());
        assertEquals(RecallOptions.PEER,items.get(2).key);
        assertEquals(RecallOptions.OWN,items.get(3).key);
        Set<Integer> res=new HashSet<>();
        for(KnotConfig.Item x:items.subList(2,4)){
            assertTrue(x.enabled);assertTrue(RecallOptions.owns(x.key));assertEquals(42,x.section);
            assertEquals(KnotConfig.Category.PRIVACY,x.category);
            assertNotNull(RecallOptions.customText(x.label));assertNotNull(RecallOptions.customText(x.desc));
            res.add(x.label);res.add(x.desc);
        }
        assertEquals(4,res.size());
        assertNull(RecallOptions.customText(-4213));assertNull(RecallOptions.customText(1));
        assertFalse(RecallOptions.owns("prevent_unsend_message"));
    }
}
