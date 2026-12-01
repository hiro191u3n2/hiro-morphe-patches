package app.zipper.knot.utils;
import java.util.*;
public class LineDBUtils {
    public static String getMyMid(){return "u-self";}
    public static class MemberProfile {
        public final String name;
        MemberProfile(String name) {this.name=name;}
    }
    public static Map<String,MemberProfile> resolveMemberProfiles(Collection<String> ids) {
        return Collections.singletonMap("u-a",new MemberProfile("Alice"));
    }
}
