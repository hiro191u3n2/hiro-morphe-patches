set -euo pipefail
mkdir -p migrated classes340
unzip -qo old.mpp 'app/hiro/knot/patches/*class' 'classes.dex' -d raw
options=(--add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED --add-exports java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED)
javac -proc:none "${options[@]}" -d bin host/compat/Adapt.java
javac -g:none -proc:none -source 11 -target 11 -cp raw:morphe.jar -d migrated host/compat/Knot340.java
java "${options[@]}" -cp bin Adapt raw/app/hiro/knot/patches/*.class
