set -euo pipefail
cd candidate
export PATH="$ANDROID_HOME/platform-tools:$PATH"
bash ../maintenance/knot-qa/boot.sh
bash verify-probe.sh
sed -i 's/suites=(Handoff/suites=(Scroll Handoff/' audit.sh
bash audit.sh beta 1883
