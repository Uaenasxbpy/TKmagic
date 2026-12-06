#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
unset PYTHONOPTIMIZE
export PYTHONUTF8=1
python=${PYTHON:-python3}
if ! "$python" -c 'import json' >/dev/null 2>&1; then python=python; fi
exec "$python" tests/e2e/verify_phase3.py
