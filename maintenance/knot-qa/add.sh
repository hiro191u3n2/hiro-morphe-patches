#!/bin/bash
set -euo pipefail
cp ../maintenance/knot-qa/Handoff.java probe/
sed -i '/case "Boundary":/i\                        case "Handoff": Handoff.run(AuditProbe.this,getIntent().getIntExtra("seed",8191));break;' probe/AuditProbe.java
sed -i 's/suites=(Boundary /suites=(Handoff Boundary /' audit.sh
grep 'case "Handoff"' probe/AuditProbe.java
