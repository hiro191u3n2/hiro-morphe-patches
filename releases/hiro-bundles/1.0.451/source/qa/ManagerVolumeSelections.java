import app.morphe.manager.util.ChangelogEntry;
import app.morphe.manager.util.ChangelogParser;
import app.morphe.manager.util.ChangelogSubject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

public class ManagerVolumeSelections {
    public static void main(String[] args) throws Exception {
        String text = Files.readString(Path.of(args[0]));
        String current = args[1];
        String previous = args[2];
        String patch = Files.readAllLines(Path.of(args[3])).get(0);
        ChangelogParser parser = ChangelogParser.INSTANCE;
        List<ChangelogEntry> stable = parser.parse(text, false);
        int checks = 0;
        for (boolean dev : new boolean[]{false, true}) {
            List<ChangelogEntry> channel = dev ? parser.parse(text,true) : stable;
            for (String version : List.of(current, previous, "1.0.439")) {
                var entries = parser.entriesSince(channel, version, dev ? stable : List.of());
                for (String name : List.of("Volume Ace", "音量", "Volume Ace (Clone)")) {
                    for (String pkg : List.of("it.braincrash.volumeace", "example.user.clone")) {
                        for (Set<String> selected : List.<Set<String>>of(Set.of(),Set.of(patch),Set.of("別の選択"))) {
                            var subject = new ChangelogSubject(Set.of(name),selected,pkg,Set.of("Yahoo!天気","LINE","X"));
                            boolean expected = !version.equals(current) && selected.contains(patch);
                            boolean actual = parser.hasChangesFor(entries,version,subject);
                            if (expected != actual) throw new AssertionError(List.of(dev,version,name,pkg,selected,actual));
                            checks++;
                        }
                    }
                }
            }
        }
        System.out.println("Verified " + checks + " Manager clone, renamed app, and patch-selection cases");
    }
}
