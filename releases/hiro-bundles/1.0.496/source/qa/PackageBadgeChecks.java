import app.morphe.manager.util.*;
import java.nio.file.*;
import java.util.*;

/** Evaluate the published Manager history for the global TikTok migration. The
 * changelog matches "TikTok" in backticks as an app name, even for the other
 * TikTok package. Global-only change lines use the musically segment instead. */
public final class PackageBadgeChecks {
    static final String GLOBAL = "com.zhiliaoapp.musically";
    static final String TRILL = "com.ss.android.ugc.trill";
    static final String BACK = "戻る1回で終了・履歴削除";
    static final String SCROLL = "スクロール中の文字とアイコンの描画を安定させる";
    static final String SUFFIX = "（TikTok 48.1.3）";
    static final ChangelogParser PARSER = ChangelogParser.INSTANCE;
    static int checks;
    static void require(boolean b, String s) {
        if (!b) throw new AssertionError(s);
    }
    static void check(List<ChangelogEntry> entries, String installed, String pkg,
                      Set<String> names, Set<String> choices, Set<String> others, boolean expected) {
        ChangelogSubject subject = new ChangelogSubject(names, choices, pkg, others);
        boolean got = PARSER.hasChangesFor(entries, installed, subject);
        require(expected == got, installed+" "+subject+" expected="+expected+" got="+got);
        checks++;
    }
    public static void main(String[] args) throws Exception {
        String changes = Files.readString(Path.of(args[1]));
        String cur = args[2], prev=args[3];
        List<ChangelogEntry> full = PARSER.parse(changes, false);
        require(full.get(0).getVersion().equals(cur), "Expected current release");
        require(full.get(1).getVersion().equals(prev), "Expected previous release");
        Map<String,Set<String>> aliases = new LinkedHashMap<>(), choices = new LinkedHashMap<>();
        Set<String> labels = new LinkedHashSet<>();
        for(String line : Files.readAllLines(Path.of(args[0]))) {
            String[] cols = line.split("\t", -1);
            Set<String> names = aliases.computeIfAbsent(cols[0], k->new LinkedHashSet<>());
            if (!cols[1].isBlank()) {names.add(cols[1]);labels.add(cols[1]);}
            choices.computeIfAbsent(cols[0], k->new LinkedHashSet<>()).add(cols[2]);
        }
        require(aliases.containsKey(TRILL) && aliases.containsKey(GLOBAL), "Missing TikTok packages");
        require(choices.get(GLOBAL).containsAll(Set.of(SCROLL,SCROLL+SUFFIX,BACK,BACK+SUFFIX)), "Missing saved names");
        require(choices.get(TRILL).contains(BACK), "Missing same-name selection");
        for(boolean dev : List.of(false,true)) {
            List<ChangelogEntry> source = dev ? PARSER.parse(changes,true) : full;
            for (String ver : List.of(cur,prev)) {
                List<ChangelogEntry> items = PARSER.entriesSince(source, ver, full);
                require(items.size()==(ver.equals(cur)?0:1), "Unexpected direct upgrade window");
                for (String pkg : aliases.keySet()) {
                    Set<String> names = new LinkedHashSet<>(aliases.get(pkg));
                    names.add("ローカライズ名");
                    Set<String> others = new LinkedHashSet<>(labels);
                    others.removeAll(names);
                    List<Set<String>> tests = new ArrayList<>();
                    tests.add(Set.of()); tests.add(Set.of("Settings")); tests.add(Set.of(BACK));
                    tests.add(choices.get(pkg));
                    for (String name : choices.get(pkg)) tests.add(Set.of(name));
                    if(pkg.equals(GLOBAL)) tests.add(Set.of(SCROLL,SCROLL+SUFFIX,BACK,BACK+SUFFIX));
                    for(String id : List.of(pkg,pkg+".clone")) for(String name : names)
                        for(Set<String> selection : tests)
                            check(items, ver, id, Set.of(name), selection, others, pkg.equals(GLOBAL) && ver.equals(prev));
                }
            }
            // Older installs catch up on the new 48.1.3 selections from 495.
            for(String ver : List.of("1.0.494","1.0.487","1.0.483")) {
                List<ChangelogEntry> items = PARSER.entriesSince(source,ver,full);
                require(items.stream().anyMatch(e->e.getVersion().equals("1.0.495")), "Missing skipped release");
                for(String pkg : List.of(GLOBAL,TRILL)) for(String id : List.of(pkg,pkg+".clone"))
                    for(String label : List.of("TikTok","ローカライズ名"))
                        for(Set<String> selection : List.of(Set.of(BACK),Set.of("Settings"),Set.of(SCROLL+SUFFIX),Set.<String>of()))
                            check(items,ver,id,Set.of(label),selection,Set.of(),pkg.equals(GLOBAL));
            }
        }
        System.out.println(checks+" checks passed for direct, same-version, skipped upgrades, aliases, clones and overlapping names.");
    }
}
