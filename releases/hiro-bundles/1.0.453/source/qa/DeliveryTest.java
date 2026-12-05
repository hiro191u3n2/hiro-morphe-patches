import app.hiro.copysms.DeliveryRules;
import java.util.Objects;

final class DeliveryTest {
    private static void expect(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) {
        expect("SMS", DeliveryRules.sourceForWorker(null, true));
        expect("SMS", DeliveryRules.sourceForWorker("", true));
        expect("SMS", DeliveryRules.sourceForWorker(" \t", true));
        expect("com.example.sms", DeliveryRules.sourceForWorker("com.example.sms", true));
        expect(null, DeliveryRules.sourceForWorker(null, false));
        expect("", DeliveryRules.sourceForWorker("", false));
        expect("com.example.app", DeliveryRules.sourceForWorker("com.example.app", false));
        expect(false, DeliveryRules.expedite(24));
        expect(false, DeliveryRules.expedite(31));
        expect(false, DeliveryRules.expedite(36));
        expect(true, DeliveryRules.expedite(37));
        expect(true, DeliveryRules.expedite(38));
        System.out.println("Delivery rules: 12 cases passed");
    }
}
