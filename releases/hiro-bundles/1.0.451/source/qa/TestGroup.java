import org.junit.runner.Description;
import org.junit.runner.JUnitCore;
import org.junit.runner.Request;
import org.junit.runner.Result;
import org.junit.runner.manipulation.Filter;

/** Run the rendering and lifecycle suites in separate VMs to bound native graphics memory. */
public class TestGroup {
    public static void main(String[] args) throws Exception {
        String group = args[0];
        boolean wholeClass = group.equals("edge") || group.endsWith("Test");
        String suite = group.equals("edge") ? "MonitorEdgeTest" : wholeClass ? group : "VolumeTest";
        Request request = Request.aClass(Class.forName("app.hiro.volumeace."+suite));
        Result result = new JUnitCore().run(request.filterWith(new Filter() {
            public boolean shouldRun(Description d) {
                if (d.isSuite() || wholeClass) return true;
                String method = d.getMethodName();
                boolean rendering = method.startsWith("sixRealRows") || method.startsWith("blackSurface");
                if (group.equals("core")) return !rendering;
                return method.startsWith(group);
            }
            public String describe() {return group;}
        }));
        result.getFailures().forEach(f -> {
            System.out.println(f.getTestHeader());
            System.out.println(f.getTrace());
        });
        System.out.printf("%s: %d tested, %d failed%n",group,result.getRunCount(),result.getFailureCount());
        System.exit(result.wasSuccessful() && result.getRunCount()>0 ? 0 : 1);
    }
}
