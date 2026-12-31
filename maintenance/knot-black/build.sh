#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
sha256sum -c inputs.sha256
bash make-stubs.sh
bash host.sh
bash runtime.sh
bash pack.sh
