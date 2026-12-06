"""在正在运行的 Compose 环境验证真实 HTTP、网关回调和数据库唯一记录。"""
import json
import os
import re
import subprocess
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

API = os.getenv("BASE_URL", "http://127.0.0.1:8080").rstrip("/") + "/api/v1"
MOCK = os.getenv("MOCK_URL", "http://127.0.0.1:8081").rstrip("/")
RUN = uuid.uuid4().hex[:12]
USER = "demo-" + RUN


def http(url, body=None, headers=None):
    raw = json.dumps(body).encode() if body is not None else None
    req = Request(url, data=raw, headers={"Content-Type": "application/json", **(headers or {})})
    try:
        with urlopen(req, timeout=20) as res:
            return json.load(res, parse_float=Decimal)
    except HTTPError as error:
        raise AssertionError((req.method if hasattr(req, "method") else req.get_method(),
                              url, error.code, error.read().decode())) from None


def api(path, body=None, terminal=None):
    trace = "p3-" + uuid.uuid4().hex
    headers = {"X-Trace-Id": trace}
    if terminal:
        headers["X-Terminal"] = terminal
    result = http(API + path, body, headers)
    assert result["code"] == 0 and result["traceId"] == trace, result
    return result["data"]


def mode(value):
    assert http(MOCK + "/mock/admin/fault-mode", {"mode": value})["mode"] == value


def seed(name):
    cfg = json.loads(Path("tests/e2e/samples", name + ".json").read_text(encoding="utf-8"))
    cfg["productCode"] += "_P3_" + RUN
    return api("/products/configs/publish", cfg)["productCode"]


def order(code):
    data = api("/insure/orders", {"productCode": code, "userId": USER, "insuredName": "演示投保人",
               "idCard": "11010519491231002X", "insuredAge": 8, "coverageAmount": 200000,
               "extFields": {"occupationClass": 1, "familyCount": 2}}, "H5")
    assert data["orderStatus"] == "WAIT_PAY" and data["premium"] == 90, data
    assert data["underwriteNo"] and re.fullmatch(r"[A-Za-z0-9_-]{1,64}", data["orderNo"]), data
    return data["orderNo"]


def pay(order_no, channel="JD_PAY", agreement=None):
    return api("/pay/unified", {"bizOrderNo": order_no, "channelCode": channel, "agreementNo": agreement})


def wait_for(fetch, predicate, timeout=14):
    end = time.monotonic() + timeout
    while True:
        value = fetch()
        if predicate(value):
            return value
        if time.monotonic() >= end:
            raise AssertionError(("等待状态超时", value))
        time.sleep(0.15)


def payment(order_no):
    return api("/pay/orders/" + order_no)


def issued(order_no):
    data = wait_for(lambda: api("/insure/orders/" + order_no), lambda d: d["orderStatus"] == "ISSUED")
    assert data["policyNo"].startswith("POL_") and data["payStatus"] == "SUCCESS", data
    return data


def sql_count(statement, database="insure_platform"):
    cmd = ["docker", "compose", "exec", "-T", "mysql", "sh", "-c",
           f'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -N -u "$MYSQL_USER" "{database}"']
    return int(subprocess.run(cmd, input=statement.encode(), capture_output=True, check=True).stdout)


def run():
    mode("NORMAL")
    product = seed("prod_acc_spc_002")
    for terminal, prefix in {"APP": "native-", "H5": "html-", "MINI_APP": "wx-", "WECHAT_OFFICIAL": "wechat-"}.items():
        form = api("/insure/products/" + product + "/form", terminal=terminal)
        assert form["terminal"] == terminal and form["amountUnit"] == "元" and form["dateFormat"] == "yyyy-MM-dd"
        assert form["uiFields"] and all(f["componentId"].startswith(prefix) for f in form["uiFields"]), form
        fields = {f["fieldKey"] for f in form["uiFields"]}
        assert ("deliveryEmail" in fields) == (terminal in ("APP", "H5")), fields
        assert bool(form["authorizationHint"]) == (terminal in ("MINI_APP", "WECHAT_OFFICIAL"))
    print("PASS 1 四端字段可见性、组件标识和微信授权提示", flush=True)

    agreement = api("/pay/bank/bind", {"userId": USER, "bankCode": "TEST_BANK", "cardNo": "6222020200000012345"})
    bank_order = order(product)
    pay(bank_order, "BANK_BIND_PAY", agreement["agreementNo"])
    bank = issued(bank_order)
    bank_audit = payment(bank_order)["callbacks"]
    assert any(x["verifyStatus"] == "PASS" and x["handleStatus"] == "SUCCESS" for x in bank_audit), bank_audit
    print("PASS 2 银行签约、RSA2 回调和异步签发", bank["policyNo"], flush=True)

    jd_order = order(product)
    jd = pay(jd_order)
    issued(jd_order)
    wire = http(MOCK + "/mock/jd/query/" + jd["payNo"])
    assert wire["amount_fen"] == 9000 and wire["trade_status"] == "TRADE_SUCCESS"
    assert any(x["verifyStatus"] == "PASS" for x in payment(jd_order)["callbacks"])
    print("PASS 3 京东 HMAC、家庭折扣后 90 元转 9000 分并出单", flush=True)

    mode("DUPLICATE_CALLBACK")
    duplicate = order(product)
    barrier = threading.Barrier(10)

    def click(_):
        barrier.wait(timeout=10)
        return pay(duplicate)["payNo"]

    with ThreadPoolExecutor(max_workers=10) as pool:
        numbers = list(pool.map(click, range(10)))
    assert len(set(numbers)) == 1, numbers
    issued(duplicate)
    audits = wait_for(lambda: payment(duplicate)["callbacks"], lambda records:
                      len(records) >= 5 and all(x["handleStatus"] in ("DUPLICATE", "SUCCESS") for x in records))
    assert sorted(x["handleStatus"] for x in audits) == ["DUPLICATE"] * 4 + ["SUCCESS"], audits
    assert all(x["verifyStatus"] == "PASS" for x in audits)
    assert sql_count(f"SELECT COUNT(*) FROM t_payment_order WHERE biz_order_no='{duplicate}';", "insure_platform") == 1
    assert sql_count(f"SELECT COUNT(*) FROM mock_insurance_receipt WHERE operation_type='POLICY' AND order_no='{duplicate}';", "insure_mock") == 1
    print("PASS 4 同步点击 10 次、回调 5 次，1 条支付流水、1 次承保、4 次重复确认", flush=True)

    mode("TAMPER_SIGNATURE")
    tampered = order(product)
    pay(tampered)
    rejected = wait_for(lambda: payment(tampered), lambda row: bool(row["callbacks"]))
    assert rejected["payStatus"] == "PAYING" and all(
        x["verifyStatus"] == "FAIL" and x["handleStatus"] == "ERROR" for x in rejected["callbacks"]), rejected
    assert api("/insure/orders/" + tampered)["orderStatus"] == "WAIT_PAY"
    print("PASS 5 篡改回调被拒绝，审计留痕，回调未推进订单", flush=True)

    mode("DROP_CALLBACK")
    lost = order(product)
    start = time.monotonic()
    assert pay(lost)["payStatus"] == "PAYING"
    assert payment(lost)["callbacks"] == []
    issued(lost)
    elapsed = time.monotonic() - start
    assert payment(lost)["callbacks"] == [] and elapsed >= 4, elapsed
    print(f"PASS 6 无回调，{elapsed:.1f} 秒后查单补偿并出单", flush=True)


if __name__ == "__main__":
    try:
        run()
    except Exception as exc:
        print("FAIL", repr(exc), flush=True)
        raise
    finally:
        mode("NORMAL")
