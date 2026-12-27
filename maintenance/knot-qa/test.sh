#!/bin/bash
set -eu -o pipefail
cd candidate
bash ../maintenance/knot-qa/boot.sh
bash verify-probe.sh
bash audit.sh initial 8191
