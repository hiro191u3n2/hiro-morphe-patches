#!/bin/bash
set -euo pipefail
cp ../maintenance/knot-qa/Boundary.java probe/
sed -i '/case "Sweep":/i\                        case "Boundary": Boundary.run(AuditProbe.this,getIntent().getIntExtra("seed",8191));break;' probe/AuditProbe.java
sed -i 's/suites=(Speed Stock List Extra)/suites=(Boundary Speed Stock List Extra)/' audit.sh
