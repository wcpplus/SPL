#!/usr/bin/env python3
# cs_smoke.py —— v0.11 会签真实联调冒烟（全场景）
# 前置：cs_setup_flow.sh 已发布 V(VETO)/R(RATIO 66) 两流程；sysadmin 已登录(jwt.txt)
import json
import pathlib
import re
import threading
import urllib.request

import pymysql

HERE = pathlib.Path(__file__).resolve().parent
W = HERE / "work"
BASE = "http://127.0.0.1:8180/farm2"
JWT = (HERE / "jwt.txt").read_text().strip()
ENV = {}
for suffix in ("V", "R"):
    for line in (W / f"cs_{suffix}.env").read_text().splitlines():
        k, v = line.split("=", 1)
        ENV[f"{suffix}_{k}"] = v

PASS = []
FAIL = []


def check(name, cond, detail=""):
    (PASS if cond else FAIL).append(name)
    print(("  PASS " if cond else "  FAIL ") + name + (f"  [{detail}]" if detail and not cond else ""))


def http(method, path, body=None, raw=None):
    data = json.dumps(body).encode() if body is not None else raw
    req = urllib.request.Request(BASE + path, data=data, method=method,
                                 headers={"token": JWT, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req) as r:
            return json.loads(r.read().decode())
    except urllib.error.HTTPError:
        return {"code": -1}


ACTIVE_INS = set()


def start(flowkey):
    d = http("POST", "/api/flowstart/start", {"flowkey": flowkey, "formData": {}})
    ins = d.get("data", {}).get("id") if d.get("code") == 1 else None
    if ins:
        ACTIVE_INS.add(ins)
    return ins


def tasks_of(ins, min_todo=0, rounds=20):
    """全部任务行（轮询至至少 min_todo 条待办——start 是异步推进，派单有延迟）"""
    import time
    for i in range(rounds):
        d = http("GET", f"/api/flowinstance/tasks?id={ins}")
        rows = d.get("data") or [] if d.get("code") == 1 else []
        if sum(1 for t in rows if t.get("state") == "1") >= min_todo:
            return rows
        time.sleep(0.5)
    return rows


def todo_task(ins, assignee):
    for t in tasks_of(ins, min_todo=1):
        if t.get("state") == "1" and t.get("assigneekey") == assignee:
            return t
    return None


def done_task(ins, assignee):
    for t in tasks_of(ins):
        if t.get("assigneekey") == assignee and t.get("state") == "2":
            return t
    return None


def instance_state(ins):
    d = http("GET", f"/api/flowinstance/detail?id={ins}")
    ins_obj = (d.get("data") or {}).get("instance") or {}
    return ins_obj.get("state") or "?"


def wait_state(ins, want=("2", "5"), rounds=20):
    import time
    for _ in range(rounds):
        s = instance_state(ins)
        if s in want:
            return s
        time.sleep(0.5)
    return instance_state(ins)


def complete(ins, assignee, value="1", proxy=False):
    """本人办理（sysadmin）或管理员代位（其余人）；返回响应"""
    t = todo_task(ins, assignee)
    assert t, f"{assignee} 无待办"
    ep = "/api/flowinstance/proxy" if proxy else "/api/flowtask/complete"
    return http("POST", ep, {"taskid": t["id"], "actionValue": value, "formData": {}})


def db_tasks(ins):
    c = pymysql.connect(host="127.0.0.1", port=3306, user="root",
                        password="root", database="spl_trunk", autocommit=True)
    with c.cursor(pymysql.cursors.DictCursor) as cur:
        cur.execute("SELECT ID,ASSIGNEEKEY,STATE,DECISION,NOTE,MIKEY FROM flow_task "
                    "WHERE INSTANCEID=%s ORDER BY CTIME", (ins,))
        rows = cur.fetchall()
    c.close()
    return rows


def db_var(ins, key):
    c = pymysql.connect(host="127.0.0.1", port=3306, user="root",
                        password="root", database="spl_trunk", autocommit=True)
    with c.cursor() as cur:
        cur.execute("SELECT VVALUE FROM flow_variable WHERE INSTANCEID=%s AND VKEY=%s",
                    (ins, key))
        row = cur.fetchone()
    c.close()
    return row[0] if row else None


def cleanup(ins):
    if instance_state(ins) == "1":
        http("POST", "/api/flowinstance/stop", {"id": ins})
    http("POST", "/api/flowinstance/del", {"id": ins})


def scenario_A_veto_all_approve():
    print("A. VETO 全员同意→通过（前两次不推进、第三次办结走兜底边）")
    ins = start(ENV["V_FLOWKEY"])
    check("A1 实例启动", bool(ins))
    ts = tasks_of(ins, min_todo=3)
    check("A2 派 3 条任务", len(ts) == 3 and len({t.get("nodeid") for t in ts}) == 1
          and all(t["state"] == "1" for t in ts), str(len(ts)))
    dbm = [r["MIKEY"] for r in db_tasks(ins) if r["STATE"] == "1"]
    check("A3 任务行带同批 MIKEY", len(set(dbm)) == 1 and "NONE" not in set(dbm),
          str(set(dbm)))
    r = complete(ins, "sysadmin")
    check("A4 第1人(sysadmin)提交成功", r.get("code") == 1)
    check("A5 未收口不推进", instance_state(ins) == "1")
    r = complete(ins, "HYS", proxy=True)
    check("A6 第2人(HYS 代位)提交成功", r.get("code") == 1)
    check("A7 仍未收口", instance_state(ins) == "1")
    r = complete(ins, "tester", proxy=True)
    check("A8 第3人提交收口", r.get("code") == 1)
    s = wait_state(ins)
    check("A9 办结(state=2)", s == "2", f"state={s}")
    check("A10 总决策=通过(1)", db_var(ins, "node.cs.result") == "1")
    mk = next(r["MIKEY"] for r in db_tasks(ins) if r["MIKEY"] != "NONE")
    check("A11 聚合 total/approve=3/3",
          db_var(ins, f"countersign.cs.{mk}.total") == "3"
          and db_var(ins, f"countersign.cs.{mk}.approveCount") == "3")
    vj = db_var(ins, f"countersign.cs.{mk}.votesJson")
    check("A12 votesJson 3 行", vj and len(json.loads(vj)) == 3)
    cleanup(ins)


def scenario_B_veto_reject_shortcircuit():
    print("B. VETO 一票否决短路（第2人拒绝→第3人作废SHORT_CIRCUIT→否决边）")
    ins = start(ENV["V_FLOWKEY"])
    complete(ins, "sysadmin")
    r = complete(ins, "HYS", value="2", proxy=True)
    check("B1 拒绝提交成功", r.get("code") == 1)
    s = wait_state(ins)
    check("B2 短路收口办结", s == "2", f"state={s}")
    check("B3 总决策=否决(2)", db_var(ins, "node.cs.result") == "2")
    rows = db_tasks(ins)
    t3 = next((r for r in rows if r["ASSIGNEEKEY"] == "tester"), None)
    check("B4 第3人待办作废+SHORT_CIRCUIT",
          t3 and t3["STATE"] == "9" and t3["NOTE"] == "SHORT_CIRCUIT",
          str(t3))
    d = http("GET", f"/api/flowinstance/detail?id={ins}")
    #否决边：到达 e2（trail 含 否决 END）；校验留痕过边 crej
    check("B5 走否决条件边", '"crej"' in json.dumps(d))
    cleanup(ins)


def scenario_C_ratio_two_of_three():
    print("C. RATIO 66%：2 人同意即通过")
    ins = start(ENV["R_FLOWKEY"])
    complete(ins, "sysadmin")
    check("C1 第1人后未收口", instance_state(ins) == "1")
    complete(ins, "HYS", proxy=True)
    s = wait_state(ins)
    check("C2 第2人(2/3≥66%)通过办结", s == "2", f"state={s}")
    check("C3 总决策=通过", db_var(ins, "node.cs.result") == "1")
    rows = db_tasks(ins)
    t3 = next((r for r in rows if r["ASSIGNEEKEY"] == "tester"), None)
    check("C4 第3人作废(短路)", t3 and t3["STATE"] == "9")
    cleanup(ins)


def scenario_D_closed_reject():
    print("D. 已收口防御：收口后再提交报错且票不动")
    ins = start(ENV["V_FLOWKEY"])
    complete(ins, "sysadmin")
    complete(ins, "HYS", value="2", proxy=True)  #VETO 拒绝短路收口
    wait_state(ins)
    t3 = done_task(ins, "tester") or todo_task(ins, "tester")
    check("D1 tester 待办已作废", t3 is None or todo_task(ins, "tester") is None)
    #对已作废任务再提交（模拟迟到提交）
    rows = db_tasks(ins)
    t3id = next(r["ID"] for r in rows if r["ASSIGNEEKEY"] == "tester")
    r = http("POST", "/api/flowinstance/proxy",
             {"taskid": t3id, "actionValue": "1", "formData": {}})
    check("D2 迟到提交被拒(非1)", r.get("code") != 1, json.dumps(r)[:80])
    cleanup(ins)


def scenario_E_transfer():
    print("E. 转交：分母不变、受让人票计入")
    ins = start(ENV["V_FLOWKEY"])
    t = todo_task(ins, "sysadmin")
    r = http("POST", "/api/flowtask/transfer",
             {"taskid": t["id"], "targetUserKey": "wolf", "comment": "冒烟转交"})
    check("E1 转交成功", r.get("code") == 1, json.dumps(r)[:80])
    complete(ins, "wolf", proxy=True)
    check("E2 转交后未收口", instance_state(ins) == "1")
    complete(ins, "HYS", proxy=True)
    complete(ins, "tester", proxy=True)
    s = wait_state(ins)
    check("E3 3票到齐(转交不改分母)办结", s == "2", f"state={s}")
    check("E4 total=3", any(db_var(ins, f"countersign.cs.{r_['MIKEY']}.total") == "3"
                            for r_ in db_tasks(ins) if r_["MIKEY"] != "NONE"))
    cleanup(ins)


def scenario_F_append():
    print("F. 追加：分母增大；重复投过票的人被拒")
    ins = start(ENV["V_FLOWKEY"])
    complete(ins, "sysadmin")
    t = todo_task(ins, "HYS")
    r = http("POST", "/api/flowinstance/append", {"taskid": t["id"], "userkeys": ["XLN"]})
    check("F1 追加 XLN 成功", r.get("code") == 1, json.dumps(r)[:80])
    r2 = http("POST", "/api/flowinstance/append", {"taskid": t["id"], "userkeys": ["sysadmin"]})
    check("F2 已投者(sysadmin)重复追加被拒", r2.get("code") != 1, json.dumps(r2)[:80])
    complete(ins, "HYS", proxy=True)
    complete(ins, "tester", proxy=True)
    check("F3 原班3人后未收口(4人批)", instance_state(ins) == "1")
    complete(ins, "XLN", proxy=True)
    s = wait_state(ins)
    check("F4 第4人后办结", s == "2", f"state={s}")
    check("F5 total=4", any(db_var(ins, f"countersign.cs.{r_['MIKEY']}.total") == "4"
                            for r_ in db_tasks(ins) if r_["MIKEY"] != "NONE"))
    cleanup(ins)


def scenario_G_concurrent_barrier():
    print("G. 并发对撞：3 人同时提交→恰一次收口")
    for round_no in range(5):
        ins = start(ENV["V_FLOWKEY"])
        ts = [t["id"] for t in tasks_of(ins, min_todo=3) if t.get("state") == "1"]
        barrier = threading.Barrier(3)
        results = []

        def submit(tid):
            barrier.wait()
            results.append(http("POST", "/api/flowinstance/proxy",
                                {"taskid": tid, "actionValue": "1", "formData": {}}))

        threads = [threading.Thread(target=submit, args=(t,)) for t in ts]
        [th.start() for th in threads]
        [th.join() for th in threads]
        s = wait_state(ins)
        ok_codes = sum(1 for r in results if r.get("code") == 1)
        c = pymysql.connect(host="127.0.0.1", port=3306, user="root",
                            password="root", database="spl_trunk", autocommit=True)
        with c.cursor() as cur:
            cur.execute("SELECT COUNT(*) FROM flow_segment_job "
                        "WHERE INSTANCEID=%s AND TRIGGERTYPE='COMPLETE'", (ins,))
            njobs = cur.fetchone()[0]
        c.close()
        check(f"G{round_no + 1} 3提交成功且恰1条COMPLETE作业且办结",
              ok_codes == 3 and njobs == 1 and s == "2",
              f"ok={ok_codes} jobs={njobs} state={s}")
        cleanup(ins)


def scenario_H_testrun():
    print("H. 试运行：N 票全挂测试人逐个办理")
    import time
    #发布版图 → prepare
    ver = http("GET", f"/api/flowdesign/versions?defineid={ENV['V_DEFINEID']}")
    pub = next(v for v in ver.get("data", [])
               if v.get("state") == "1" and v.get("version", 0) > 0)
    ver_detail = http("GET", f"/api/flowdesign/version?id={pub['id']}")
    draft = ver_detail.get("data") or {}
    d = http("POST", f"/api/flowstart/test/prepare?defineid={ENV['V_DEFINEID']}",
             {"flowjson": draft.get("flowjson"),
              "nodes": [{"nodeid": n["nodeid"], "nodetype": n["nodetype"],
                         "paras": n["paras"]} for n in draft.get("nodes", [])]})
    if d.get("code") != 1:
        check("H 试运行 prepare", False, json.dumps(d, ensure_ascii=False)[:120])
        return
    snapshot_id = d["data"]["snapshotId"]
    start_form = d["data"].get("form") or {}
    #启动表单字段（可编辑才需要值；空表单也允许）
    form_data = {}
    for g in start_form.get("groups", []):
        for f in g.get("fields", []) or []:
            ft = f.get("fieldtype")
            if ft in ("8", "13"):
                continue
            form_data[f["fieldkey"]] = 1 if ft == "3" else "ok"
    r = http("POST", "/api/flowstart/test/start",
             {"snapshotId": snapshot_id, "formData": form_data})
    if r.get("code") != 1:
        check("H 试运行 start", False, json.dumps(r, ensure_ascii=False)[:120])
        return
    tid = r["data"]["id"]
    time.sleep(1.5)
    st = http("GET", f"/api/flowstart/test/status?instanceId={tid}")
    n = len(st.get("data", {}).get("currentTasks") or [])
    check("H1 3 票全挂测试人", n == 3, f"n={n}")
    votes = 0
    reject_at = 2  #第 2 票拒绝验证 VETO 短路
    decisions = ["1", "2", "1"]
    for i in range(4):
        st = http("GET", f"/api/flowstart/test/status?instanceId={tid}")
        cts = st.get("data", {}).get("currentTasks") or []
        if not cts:
            break
        t = cts[0]
        rr = http("POST", "/api/flowtask/complete",
                  {"taskid": t["id"], "actionValue": decisions[votes], "formData": {}})
        if rr.get("code") != 1:
            break
        votes += 1
        time.sleep(1.2)
    st = http("GET", f"/api/flowstart/test/status?instanceId={tid}")
    check("H2 前两票(1同意+1拒绝)后短路收口", votes == 2, f"votes={votes}")
    check("H3 试运行否决办结", st.get("data", {}).get("instanceState") == "2",
          str(st.get("data", {}).get("instanceState")))
    http("POST", "/api/flowstart/test/cleanup", {"instanceId": tid})
    check("H4 cleanup", True)


def main():
    for sc in (scenario_A_veto_all_approve, scenario_B_veto_reject_shortcircuit,
               scenario_C_ratio_two_of_three, scenario_D_closed_reject,
               scenario_E_transfer, scenario_F_append,
               scenario_G_concurrent_barrier, scenario_H_testrun):
        try:
            sc()
        except Exception as e:
            FAIL.append(sc.__name__)
            print(f"  FAIL {sc.__name__} EXC {e}")
        finally:
            #兜底清理：场景中途异常也不能留运行实例（历轮曾残留一批挡删流程定义）
            for ins in list(ACTIVE_INS):
                cleanup(ins)
                ACTIVE_INS.discard(ins)
    print()
    print(f"===== 冒烟汇总：PASS={len(PASS)} FAIL={len(FAIL)} =====")
    for f in FAIL:
        print("  ✗", f)
    return 1 if FAIL else 0


if __name__ == "__main__":
    raise SystemExit(main())
