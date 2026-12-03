set -euo pipefail
source env.sh
b=next/build
mkdir -p "$b"/{abi,provider,runtime,header,pdex,rdex,hdex}
"${jc[@]}" -cp "$T/android.jar" -d "$b/abi" $(find next/qa/abi -name '*.java')
libs="$b/abi:build/cold:build/resolve:$W/build/abi:$T/android.jar:$X"
for part in runtime header provider; do
  case "$part" in
    runtime) out=rdex; cls="$libs";;
    header) out=hdex; cls="$libs";;
    provider) out=pdex; cls="$M";;
  esac
  "${jc[@]}" -cp "$cls" -d "$b/$part" next/src/$part/*.java
  java -m jdk.jartool/sun.tools.jar.Main cf "$b/$part.jar" -C "$b/$part" .
  java -Xmx650m -cp "$T/r8-8.7.18.jar" com.android.tools.r8.D8 --min-api 26 --lib "$T/java-base.jar" --lib "$T/android.jar" --classpath "$M" --classpath "$b/abi" --classpath "$X" --classpath build/cold --classpath build/resolve --classpath "$W/build/abi" --output "$b/$out" "$b/$part.jar"
done
python next/qa/package.py "$M"
