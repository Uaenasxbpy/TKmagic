#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PYTHONUTF8=1
unset PYTHONOPTIMIZE
python=${PYTHON:-python3}
if ! "$python" -c 'import json' >/dev/null 2>&1; then python=python; fi

# 用标准库发真实 HTTP 请求。按 Decimal 读取响应，保费比较和两位小数断言不会受浮点误差影响。
"$python" - <<'PY'
import json
import os
import sys
import uuid
from decimal import Decimal
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

base = os.getenv("BASE_URL", "http://127.0.0.1:8080").rstrip("/") + "/api/v1"

def http(path, payload=None, status=200):
    trace = "phase2-" + uuid.uuid4().hex
    data = json.dumps(payload).encode() if payload is not None else None
    req = Request(base + path, data=data, headers={"Content-Type": "application/json", "X-Trace-Id": trace})
    try:
        response = urlopen(req, timeout=12)
    except HTTPError as error:
        response = error
    with response:
        body = json.load(response, parse_float=Decimal)
        assert response.status == status, (path, response.status, body)
        assert response.headers["X-Trace-Id"] == body["traceId"] == trace, path
        if status != 200:
            return body
        assert body["code"] == 0, body
        data = body["data"]
        if isinstance(data, dict) and "configSource" in data:
            assert data["traceId"] == trace and data["configSource"], path
        return data

def publish(config):
    return http("/products/configs/publish", config)["version"]

def quote(data):
    result = http("/insure/quote", data)
    assert result["productCode"] == data["productCode"] and not result["rateDegraded"], result
    for key in ("rawPremium", "finalPremium"):
        assert isinstance(result[key], Decimal) and result[key].as_tuple().exponent == -2, (key, result)
    return result

def reject(data, expected_code, message, exact=True):
    error = http("/insure/quote", data, 422)
    assert error["code"] == expected_code, error
    assert (error["message"] == message if exact else message in error["message"]), error

def rule(config, field, kind):
    return next(r for r in config["validators"] if r["fieldKey"] == field and r["ruleType"] == kind)

def run():
    samples = Path("scripts/samples")
    med = json.loads((samples / "prod_med_std_001.json").read_text(encoding="utf-8"))
    acc = json.loads((samples / "prod_acc_spc_002.json").read_text(encoding="utf-8"))
    if any(http("/products/" + p["productCode"] + "/versions") for p in (med, acc)):
        suffix = "_T" + uuid.uuid4().hex[:12]
        for p in (med, acc):
            p["productCode"] += suffix
    for config in (med, acc):
        version = publish(config)
        assert version == 1, (config["productCode"], version)
    print("PASS  1 双产品发布 v1", med["productCode"], acc["productCode"])

    for p in (med, acc):
        form = http("/insure/products/" + p["productCode"] + "/form?terminal=APP")
        assert form["configVersion"] == 1 and form["productCode"] == p["productCode"], form
        assert [f["fieldKey"] for f in form["uiFields"]] == [f["fieldKey"] for f in p["uiFields"]], form
        assert form["customExtHooks"] == p["customExtHooks"] and not form["appliedHooks"], form
    print("PASS  2 动态表单、版本和扩展声明")

    # 仅用于验证日期与校验位算法的测试串，无需真实投保人资料。
    stem = "11010119960101001"
    weights = [7,9,10,5,8,4,2,1,6,3,7,9,10,5,8,4,2]
    check = "10X98765432"[sum(int(x)*y for x,y in zip(stem, weights)) % 11]
    medical = dict(productCode=med["productCode"], terminal="APP", insuredAge=30, idCard=stem+check,
                   coverageAmount=1000000, hasSocialSecurity=True, extFields={})
    insured = quote(medical)
    uninsured = quote(dict(medical, hasSocialSecurity=False))
    assert insured["configVersion"] == uninsured["configVersion"] == 1
    assert insured["appliedHooks"] == uninsured["appliedHooks"] == []
    assert insured["finalPremium"] == Decimal("220.00")
    assert uninsured["finalPremium"] == insured["finalPremium"] * Decimal("1.8")
    assert insured["executedValidators"] == [r["fieldKey"] + ":" + r["ruleType"] for r in med["validators"]]
    print("PASS  3 有社保与无社保", insured["finalPremium"], uninsured["finalPremium"])

    age = rule(med, "insuredAge", "RANGE")
    reject(dict(medical, insuredAge=70), 42201, age["errorMsg"])
    reject(dict(medical, idCard="invalid"), 42201, rule(med, "idCard", "ID_CARD_FORMAT")["errorMsg"])
    print("PASS  4 超龄和身份证格式按配置文案拦截")

    accident = dict(productCode=acc["productCode"], terminal="H5", insuredAge=8, coverageAmount=200000,
                    extFields={"occupationClass": 1, "familyCount": 2})
    reject(dict(accident, extFields={"occupationClass": 5}), 42202, "HIGH_RISK_JOB_CHECK", False)
    print("PASS  5 高危职业拒保")

    reject(dict(accident, coverageAmount=500000), 42202, "MINOR_AMOUNT_LIMIT", False)
    family = quote(accident)
    assert family["appliedHooks"] == acc["customExtHooks"]
    assert family["baseRate"] == 50 and family["rawPremium"] == Decimal("100.00")
    assert family["finalPremium"] == family["rawPremium"] * Decimal("0.90")
    assert family["discounts"] == [dict(hook="FAMILY_DISCOUNT_EXT", multiplier=Decimal("0.90"), amount=Decimal("10.00"))]
    print("PASS  6 未成年人保额限制与家庭折扣", family["rawPremium"], family["finalPremium"])

    age["params"]["max"] = 55
    age["errorMsg"] = "新版医疗险投保年龄须为 0 至 55 周岁"
    med["rateConfig"]["formula"] = "(" + med["rateConfig"]["formula"] + ") * 1.25"
    new_version = publish(med)
    assert new_version == 2, new_version
    reject(dict(medical, insuredAge=58), 42201, age["errorMsg"])
    updated = quote(medical)
    assert updated["configVersion"] == 2 and updated["finalPremium"] == Decimal("275.00")
    print("PASS  7 热发布 v2 后新规则、新费率立即生效", updated["finalPremium"])

try:
    run()
except Exception as error:
    print("FAIL", str(error) or type(error).__name__, file=sys.stderr)
    raise
PY
