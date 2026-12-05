import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
public class SettingsRulesReplay {
    private Object owner, collector;
    private final CountDownLatch ready = new CountDownLatch(1);

    @Before public void setup() throws Exception {
        owner = QueueReplay.allocate("h7.a");
        QueueReplay.set(owner,"h7.a","b",ready);
        collector = QueueReplay.cl("d5.d").getConstructor(int.class,Object.class).newInstance(6,owner);
    }

    private void deliver(List<String> sensitive,List<String> ignored,List<String> cleanup,boolean dismiss,boolean read) throws Exception {
        Object proto = QueueReplay.cl("a7.d0").getConstructor().newInstance();
        list(proto,"sensitivePhrases_",sensitive);
        list(proto,"ignoredPhrases_",ignored);
        list(proto,"cleanupPhrases_",cleanup);
        QueueReplay.set(proto,"a7.d0","isAutoDismissEnabled_",dismiss);
        QueueReplay.set(proto,"a7.d0","isAutoMarkAsReadEnabled_",read);
        QueueReplay.set(proto,"a7.d0","modeOfOperation_",1);
        collector.getClass().getMethod("b",Object.class,QueueReplay.cl("w7.c")).invoke(collector,proto,null);
    }

    private void list(Object proto,String field,List<String> values) throws Exception {
        Object data = QueueReplay.cl("com.google.protobuf.o0").getConstructor(Object[].class,int.class,boolean.class)
                .newInstance(values.toArray(),values.size(),false);
        QueueReplay.set(proto,"a7.d0",field,data);
    }

    private String code(String message) throws Exception {
        Object engine = QueueReplay.get(owner,"c");
        return (String)engine.getClass().getMethod("b",String.class,boolean.class).invoke(engine,message,false);
    }

    private boolean ignored(String message) throws Exception {
        Object engine = QueueReplay.get(owner,"c");
        Object regex = QueueReplay.get(engine,"f");
        return (Boolean)regex.getClass().getMethod("a",CharSequence.class).invoke(regex,message);
    }

    private static final List<String> LABEL = List.of("verification code");
    private static final String SAMPLE = "Your verification code is 123456";

    private void paused() throws Exception {
        assertNull(code(SAMPLE));
        assertFalse((Boolean)QueueReplay.get(owner,"d"));
        assertFalse((Boolean)QueueReplay.get(owner,"e"));
        assertEquals(0,ready.getCount());
    }

    @Test public void invalidRestoredExclusionRecoversWithoutRestart() throws Exception {
        deliver(LABEL,List.of("["),List.of(),true,true);
        paused();
        deliver(LABEL,List.of("discount"),List.of(),true,false);
        assertEquals("123456",code(SAMPLE));
        assertTrue((Boolean)QueueReplay.get(owner,"d"));
        assertFalse((Boolean)QueueReplay.get(owner,"e"));
        assertTrue(ignored("discount: "+SAMPLE));
    }

    @Test public void individuallyValidExclusionsCanConflictAsASet() throws Exception {
        String first = "(?<shop>promo)", second = "(?<shop>sale)";
        deliver(LABEL,List.of(first),List.of(),true,true);
        assertEquals("123456",code(SAMPLE));
        deliver(LABEL,List.of(second),List.of(),true,true);
        assertTrue(ignored("sale: "+SAMPLE));
        deliver(LABEL,List.of(first,second),List.of(),true,true);
        paused();
        deliver(LABEL,List.of("promo|sale"),List.of(),false,true);
        assertFalse((Boolean)QueueReplay.get(owner,"d"));
        assertTrue((Boolean)QueueReplay.get(owner,"e"));
        assertEquals("123456",code(SAMPLE));
        assertTrue(ignored("promo: "+SAMPLE));
    }

    @Test public void invalidSensitiveAndCleanupListsBothPausePreviouslyWorkingRules() throws Exception {
        deliver(LABEL,List.of(),List.of(),true,true);
        assertEquals("123456",code(SAMPLE));
        deliver(List.of("["),List.of(),List.of(),true,true);
        paused();
        deliver(LABEL,List.of(),List.of("["),true,true);
        paused();
        deliver(LABEL,List.of(),List.of(),true,true);
        assertEquals("123456",code(SAMPLE));
    }
}
