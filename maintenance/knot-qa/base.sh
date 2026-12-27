#!/bin/bash
set -eu -o pipefail
cd baseline
bash ../maintenance/knot-qa/add.sh
bash assemble-probe.sh
bash ../maintenance/knot-qa/boot.sh
bash verify-probe.sh
bash audit.sh base593 8191
grep -q 'KnotAudit: Boundary seed=' base593-Boundary.log
grep -q 'KnotAudit: FAIL' base593-Boundary.log
