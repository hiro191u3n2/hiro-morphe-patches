set -eu
bash build/compile.sh
unzip -p base.mpp classes.dex >build/base.dex
java -cp prevwork:tc/morphe.jar MergeDex build/base.dex build/prdex/classes.dex build/merged.dex
python build/package.py
bash build/apply.sh
