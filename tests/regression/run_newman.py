"""从宿主机运行官方 Newman 容器，同时生成 CLI 和可离线打开的 HTML 报告。"""
from collections import Counter
from html import escape
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent
REPO_ROOT = ROOT.parent.parent
REPORTS = ROOT / "reports"


def docker(*args):
    return subprocess.check_output(["docker", *args], cwd=REPO_ROOT, text=True).strip()


def report(data):
    run = data["run"]
    totals = run["stats"]
    rows = []
    for item in run["executions"]:
        counts = Counter("失败" if "error" in t else "通过" for t in item.get("assertions", []))
        rows.append("<tr><td>{}</td><td>{}</td><td>{}</td><td>{}</td></tr>".format(
            escape(item["item"]["name"]), item.get("response", {}).get("code", "—"), counts["通过"], counts["失败"]))
    errors = "".join("<li>" + escape(e.get("error", {}).get("message", "请求失败")) + "</li>" for e in run["failures"])
    summary = f'请求 {totals["requests"]["total"]} 次，断言 {totals["assertions"]["total"]} 项，失败 {len(run["failures"])} 项。'
    html = '''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>MetaInsure 回归报告</title>
<style>body{font:16px system-ui;max-width:900px;margin:3rem auto;padding:0 1rem;color:#173b32}
table{border-collapse:collapse;width:100%}td,th{border-bottom:1px solid #ccc;text-align:left;padding:.45rem}</style>
<h1>MetaInsure · Newman 回归报告</h1>'''
    html += f"<p>{summary}</p><table><tr><th>请求</th><th>HTTP</th><th>通过</th><th>失败</th></tr>"
    (REPORTS / "index.html").write_text(html + "".join(rows) + "</table><ul>" + errors + "</ul></html>", encoding="utf-8")
    print(summary, flush=True)


def main():
    REPORTS.mkdir(exist_ok=True)
    cid = docker("compose", "ps", "-q", "metainsure-app")
    networks = json.loads(docker("inspect", "-f", "{{json .NetworkSettings.Networks}}", cid))
    network = next(iter(networks))
    result = REPORTS / "newman.json"
    result.unlink(missing_ok=True)
    user = ["--user", f"{os.getuid()}:{os.getgid()}"] if hasattr(os, "getuid") else []
    cmd = ["docker", "run", "--rm", *user, "--network", network, "--mount", f"type=bind,src={ROOT},dst=/etc/newman",
           "postman/newman:6-alpine", "run", "MetaInsure.postman_collection.json",
           "-e", "docker.postman_environment.json", "--delay-request", "200", "--timeout-request", "15000",
           "--color", "off", "--reporters", "cli,json", "--reporter-json-export", "/etc/newman/reports/newman.json"]
    with (REPORTS / "cli.txt").open("wb") as log, subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT) as job:
        for line in job.stdout:
            log.write(line)
            sys.stdout.buffer.write(line)
            sys.stdout.buffer.flush()
        status = job.wait()
    if result.is_file():
        report(json.loads(result.read_text(encoding="utf-8")))
    return status


if __name__ == "__main__":
    raise SystemExit(main())
