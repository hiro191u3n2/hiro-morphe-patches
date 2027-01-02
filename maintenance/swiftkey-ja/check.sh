set -euo pipefail
cd "$1"/original/hiro/swiftkey
for f in Decoder219 RankLex Shared263 Assist262 RankPanel RankState RankProbe TapRank RankRecovery Lex219 Lex266 Beam260 Pool219 Search218 Lattice236 Paths261 Retry260 Extend266 Recover262 TapKana; do
 test -f "$f.smali" || continue
 echo ==$f
 grep -E '^\.method |^\.field ' "$f.smali" | grep -v ' final .* = ' | sed -E 's#L(hiro/swiftkey/|java/(lang|util)/)##g;s/\.method /M /g;s/\.field /F /g'
done
for f in Decoder219 Shared263; do echo ==$f; grep -A125 '^.method .*\(compare\|read\)(' "$f.smali" | head -120; done
grep -nH 'new-instance .*Decoder219;\|new-instance .*RankLex;\|-><init>(Ljava/lang/String;J)V' *.smali | grep -E '(Decoder219|RankLex)'|head -40
