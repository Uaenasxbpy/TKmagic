#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PYTHONUTF8=1

base="${BASE_URL:-http://127.0.0.1:8080}/api/v1/products"
tmp=$(mktemp -d)
trace="verify-phase1-$(date +%s)-$$"
med=PROD_MED_STD_001${VERIFY_PRODUCT_SUFFIX:-}
acc=PROD_ACC_SPC_002${VERIFY_PRODUCT_SUFFIX:-}
damaged_key=
python=${PYTHON:-python3}
if ! "$python" -c 'import json' >/dev/null 2>&1; then python=python; fi

redis() {
  if [[ -n "${REDIS_CLI:-}" ]]; then
    "$REDIS_CLI" -h "${REDIS_HOST:-127.0.0.1}" -p "${REDIS_PORT:-6379}" "$@"
  else
    docker compose exec -T redis redis-cli --raw "$@"
  fi
}
cleanup() {
  if [[ -n "$damaged_key" ]]; then
    redis DEL "$damaged_key" >/dev/null || true
    redis PUBLISH product:config:evict "$med" >/dev/null || true
  fi
  rm -rf -- "$tmp"
}
trap cleanup EXIT
trap 'echo "FAIL (line $LINENO)" >&2' ERR
fail() { echo "FAIL  $*" >&2; exit 1; }
pass() { echo "PASS  $*"; }

request() {
  local method=$1 path=$2 expected=$3
  shift 3
  local status
  status=$(curl --silent --show-error --max-time 12 -X "$method" \
    -H "X-Trace-Id: $trace" -H 'Content-Type: application/json' \
    -D "$tmp/headers" -o "$tmp/body" -w '%{http_code}' "$@" "$base$path")
  if [[ "$status" != "$expected" ]]; then
    cat "$tmp/body" >&2
    fail "$method $path: HTTP $status (expected $expected)"
  fi
  tr -d '\r' < "$tmp/headers" | grep -iqx "X-Trace-Id: $trace" || fail "X-Trace-Id missing"
  "$python" -c 'import json,sys; assert json.load(sys.stdin)["traceId"] == sys.argv[1]' "$trace" < "$tmp/body"
}
check() {
  # 断言来自下方固定用例，接口 JSON 作为标准输入读取。
  "$python" -c "import json,sys; r=json.load(sys.stdin); d=r['data']; assert $1, r" < "$tmp/body"
}
sample() {
  "$python" -c 'import json,sys
d=json.load(sys.stdin); d["productCode"]=sys.argv[1]
if sys.argv[2]=="v2": d["productName"]+=" V2"
if sys.argv[2]=="invalid": del d["rateConfig"]
print(json.dumps(d))' "$2" "${3:-v1}" < "scripts/samples/$1.json"
}

# 重跑时使用新的测试产品编码，避免发布或回滚影响已有产品历史。
for code in "$med" "$acc"; do
  request GET "/$code/versions" 200
  if ! check "r['code']==0 and d==[]" 2>/dev/null; then
    suffix="T$(date +%s)_$$"
    med="${med}_$suffix"
    acc="${acc}_$suffix"
    break
  fi
done
echo "Products: $med, $acc"
sample prod_med_std_001 "$med" > "$tmp/med.json"
sample prod_acc_spc_002 "$acc" > "$tmp/acc.json"
for kind in med acc; do
  request POST /configs/publish 200 --data-binary "@$tmp/$kind.json"
  check "r['code']==0 and d['version']==1 and d['status']=='PUBLISHED'"
done
pass "1 / publish both v1 samples"

request GET "/$med/active" 200
check "r['code']==0 and d['version']==1 and d['config']['productCode']=='$med'"
request GET "/$med/active" 200
check "d['version']==1 and d['source']=='L1_CAFFEINE'"
pass "2 / active v1, trace header and L1 hit"

sample prod_med_std_001 "$med" invalid > "$tmp/invalid.json"
request POST /configs/publish 400 --data-binary "@$tmp/invalid.json"
check "r['code']!=0 and 'rateConfig' in r['message']"
pass "3 / reject incomplete config"

sample prod_med_std_001 "$med" v2 > "$tmp/v2.json"
request POST /configs/publish 200 --data-binary "@$tmp/v2.json"
check "d['version']==2"
request GET "/$med/active" 200
check "d['version']==2 and d['config']['productName'].endswith(' V2')"
pass "4 / immediate read after publish v2"

request POST "/$med/rollback/1" 200
check "d['version']==1"
request GET "/$med/active" 200
check "d['version']==1 and d['config']['version']==1 and not d['config']['productName'].endswith(' V2')"
request GET "/$med/versions" 200
check "{v['version']:v['status'] for v in d}=={1:'PUBLISHED',2:'ARCHIVED'}"
pass "5 / rollback to v1 and verify both history rows"

damaged_key="product:config:active:$med"
redis SET "$damaged_key" '{broken' EX 60 >/dev/null
redis PUBLISH product:config:evict "$med" >/dev/null
for attempt in {1..30}; do
  request GET "/$med/active" 200
  if check "d['source']=='FALLBACK_SNAPSHOT' and d['config']['version']==1" 2>/dev/null; then break; fi
  sleep 0.2
done
check "d['source']=='FALLBACK_SNAPSHOT' and d['version']==1"
if [[ -n "${APP_LOG:-}" ]]; then
  cat "$APP_LOG" > "$tmp/log"
else
  docker compose logs --no-color product-config-center > "$tmp/log"
fi
grep -F "$trace" "$tmp/log" | grep -F '[CONFIG_DEGRADED]' >/dev/null || fail "degradation log with trace ID missing"
pass "6 / corrupt Redis value, evict L1, serve snapshot, correlate warning"
