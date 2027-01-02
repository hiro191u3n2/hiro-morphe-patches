set -euo pipefail
export PATH="$JAVA_HOME_21_X64/bin:$PATH"
run_partition(){
 local id=$1 a=$((25000*$1+1)) b=$((25000*($1+1)))
 sed -n "${a},${b}p;${b}q" train.keys > "part$id.keys"
 sed -n "${a},${b}p;${b}q" train.ref > "part$id.ref"
 test "$(wc -l <"part$id.keys")" = 25000
 java -Xverify:none -Xmx1750m -cp classes:before.jar hiro.swiftkey.Collect "part$id.keys" "part$id.menus"
 python3 learn270.py fit "part$id"
}
for i in 0 1 2 3; do run_partition "$((4*$1+i))" & jobs[$i]=$!; done
for pid in "${jobs[@]}"; do wait "$pid"; done
