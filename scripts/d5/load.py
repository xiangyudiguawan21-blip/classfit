"""D-5 acceptance probes for a disposable ClassFit deployment."""
import argparse
import collections
import concurrent.futures
import json
import os
import re
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path


def api(base, path, token=None, data=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if data is not None:
        headers["Idempotency-Key"] = str(uuid.uuid4())
    request = urllib.request.Request(base.rstrip("/") + path, headers=headers,
                                     data=None if data is None else json.dumps(data).encode())
    started = time.monotonic()
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            body = json.load(response)
            code = body.get("code")
            return {"http": response.status, "code": code, "data": body.get("data"),
                    "ms": round((time.monotonic() - started) * 1000, 2)}
    except urllib.error.HTTPError as error:
        return {"http": error.code, "code": None, "ms": round((time.monotonic()-started)*1000, 2)}
    except (OSError, ValueError):
        return {"http": 0, "code": None, "ms": round((time.monotonic()-started)*1000, 2)}


def mysql(args, sql):
    cmd = ["mysql", "--login-path=" + args.login_path, "--host=" + args.db_host,
           "--port=" + str(args.db_port), "--batch", "--skip-column-names",
           "--database=" + args.database, "--execute=" + sql]
    return subprocess.check_output(cmd, text=True, stderr=subprocess.DEVNULL).strip()


def counts(args):
    sql = ("SELECT capacity,booked_count,(SELECT COUNT(*) FROM booking WHERE schedule_id="
           + args.schedule_id + " AND deleted=0 AND status IN (0,1,3)) FROM course_schedule WHERE id="
           + args.schedule_id + " AND deleted=0")
    row = mysql(args, sql).split("\t")
    if len(row) != 3:
        raise RuntimeError("schedule missing from isolated database")
    return [int(v) for v in row]


def snapshot(value):
    return {"capacity": value[0], "booked_count": value[1], "active_bookings": value[2]}


def booking(base, schedule, token):
    result = api(base, "/booking", token, {"scheduleId": schedule, "source": "web"})
    return {k: result[k] for k in ("http", "code", "ms")}


def race(args, tokens):
    if len(tokens) < 50 or len(set(tokens)) != len(tokens):
        raise ValueError("provide at least 50 distinct member tokens")
    before = counts(args)
    if before != [5, 0, 0]:
        raise ValueError("isolated schedule must have capacity 5 and no bookings")
    barrier = threading.Barrier(len(tokens))
    def run(token):
        barrier.wait(timeout=30)
        return booking(args.base, args.schedule_id, token)
    with concurrent.futures.ThreadPoolExecutor(max_workers=len(tokens)) as pool:
        results = list(pool.map(run, tokens))
    after = counts(args)
    histogram = collections.Counter(str(row["code"]) for row in results)
    passed = (all(row["http"] == 200 for row in results)
              and histogram == {"0": 5, "1201": len(tokens)-5}
              and after == [5, 5, 5])
    return {"scenario":"zero-oversell","before":snapshot(before),"after":snapshot(after),
            "requests":len(tokens),"codes":dict(histogram),"max_ms":max(row["ms"] for row in results),
            "passed":passed,"requests_without_http_200":sum(row["http"]!=200 for row in results)}


def rate(args, tokens):
    if len(tokens) != 1:
        raise ValueError("provide exactly one fresh dedicated member token")
    # A dedicated valid schedule; subsequent duplicate requests still count toward the limit.
    # Send ten attempts immediately before a wall-clock minute boundary and the eleventh after it.
    # Server time, not client local time, determines the boundary.
    now = api(args.base, "/common/time")
    if now["http"] != 200 or now["code"] != 0:
        raise RuntimeError("server time unavailable")
    stamp = now["data"]["timestamp"] / 1000
    seconds = 60 - stamp % 60
    wait = (seconds - 15) % 60
    time.sleep(wait)
    start = time.monotonic()
    first = [booking(args.base,args.schedule_id,tokens[0]) for _ in range(10)]
    latest = api(args.base,"/common/time")
    stamp = latest["data"]["timestamp"] / 1000
    time.sleep(60-stamp%60+0.25)
    eleventh = booking(args.base,args.schedule_id,tokens[0])
    elapsed = time.monotonic()-start
    health = api(args.base,"/common/time")
    passed = (elapsed < 60 and all(row["http"]==200 and row["code"] in (0,1201,1203) for row in first)
              and eleventh["http"]==200 and eleventh["code"]==1202
              and health["http"]==200 and health["code"]==0)
    # Allow all prior attempts to age out before verifying recovery.
    time.sleep(61)
    recovered = booking(args.base,args.schedule_id,tokens[0])
    passed = passed and recovered["http"]==200 and recovered["code"] in (0,1201,1203)
    return {"scenario":"sliding-window","first_codes":[r["code"] for r in first],
            "eleventh_code":eleventh["code"],"elapsed_seconds":round(elapsed,3),
            "health_code":health["code"],"recovery_code":recovered["code"],"passed":passed}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scenario",choices=["race","rate"])
    parser.add_argument("--base",required=True)
    parser.add_argument("--schedule-id",required=True)
    parser.add_argument("--database",required=True)
    parser.add_argument("--db-host",required=True)
    parser.add_argument("--db-port",type=int,required=True)
    parser.add_argument("--login-path",required=True)
    parser.add_argument("--output",required=True,type=Path)
    parser.add_argument("--confirm-isolated",action="store_true")
    args=parser.parse_args()
    if not args.confirm_isolated or not re.fullmatch(r"classfit_d5_[a-zA-Z0-9_]+",args.database):
        parser.error("use a disposable classfit_d5_* database and confirm isolation")
    if not re.fullmatch(r"[1-9][0-9]{0,18}",args.schedule_id):
        parser.error("schedule ID must be a decimal string")
    if not args.base.startswith(("http://","https://")):
        parser.error("base must be HTTP(S)")
    # Read tokens from the process environment, never write them to results.
    try:
        tokens=json.loads(os.environ.get("CLASSFIT_D5_TOKENS","[]"))
        if not isinstance(tokens,list) or not all(isinstance(t,str) and t for t in tokens):
            raise ValueError("invalid token list")
        result=(race if args.scenario=="race" else rate)(args,tokens)
    except Exception as error:
        result={"scenario":args.scenario,"passed":False,"error_type":type(error).__name__}
    args.output.write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding="utf-8")
    print(json.dumps(result,ensure_ascii=False))
    return 0 if result["passed"] else 1


if __name__=="__main__":
    sys.exit(main())
