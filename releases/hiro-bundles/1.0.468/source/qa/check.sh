set -eu
t=$1
piko=$3
mpp=$(realpath "$2")
ln -sf "$mpp" "$t/bundle.jar"
cp="$t/verify:$t/bundle.jar:tools/cli.jar"
tools/javac -cp "$cp" -d "$t/verify" qa/category/*.java video/qa/Video1250Test.java time/qa/Time1250Test.java back/qa/VerifyAppliedBack.java ui/qa/Ui1250Test.java count/qa/Count1250Test.java
function runjava(){ java -XX:+UseSerialGC -Xmx680m -cp "$cp" "$@"; }
runjava app.hiro.newx.patches.CategoryRetentionTest base.apk 242 16
function checkapk(){
 n=$1; f="$t/$n.apk"
 runjava VerifyPatchedApk base.apk "$f" focus
 runjava VerifyAppliedBack base.apk "$f" assets/extensions/newx_back_exit_1250.mpe
 ref="$piko"; if [ "$n" = solo ]; then ref=base.apk; fi
 runjava app.hiro.newx.patches.Time1250Test "$ref" "$t/time-$n.dex" "$f"
 runjava app.hiro.newxui.patches.Count1250Test "$f" --patched
 if [ "$n" != solo ]; then runjava app.hiro.newxui.patches.Ui1250Test "$f" --applied; fi
}
checkapk combined > "$t/verify-combined.log" 2>&1 & pid=$!
checkapk reverse-clone > "$t/verify-reverse-clone.log" 2>&1 & pid2=$!
checkapk solo > "$t/verify-solo.log" 2>&1 & pid3=$!
runjava app.hiro.newx.video.Video1250Test base.apk "$t/combined.apk" "$t/reverse-clone.apk" "$t/solo.apk"
wait $pid
wait $pid2
wait $pid3
