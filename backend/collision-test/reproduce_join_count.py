#!/usr/bin/env python3
# reproduce_join_count.py —— 在【真实实例的 flow_branch 令牌行】上精确复现
# v0.10.1 修复的 RR stale-count 交错（不依赖 HTTP 线程时序运气）：
#
#   两个事务快照都建立于双方令牌 STATE=0 时 →
#   A: FOR UPDATE 锁集 → arrive 0→1 → COUNT(余1) → 提交
#   B: FOR UPDATE 等锁 → arrive 0→1 →
#      旧口径=普通 COUNT（RR 快照 stale）          期望=1（误判还有人，无人触发 JOIN=卡死）
#      新口径=从 FOR UPDATE 锁集当前版本 Java 计数  期望=0（最后到达，触发 JOIN）
#
# 用 HTTP 启动实例并停到两条支路待办；结束后 stop+delete 清理。
import json
import re
import subprocess
import threading
import pathlib
import urllib.request

import pymysql

HERE = pathlib.Path(__file__).resolve().parent
BASE = "http://127.0.0.1:8180/farm2"
JWT = (HERE / "jwt.txt").read_text().strip()
ENV = {}
for line in (HERE / "work" / "join_flow.env").read_text().splitlines():
    k, v = line.split("=", 1)
    ENV[k] = v
FLOWKEY = ENV["FLOWKEY"]


def http(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method,
                                 headers={"token": JWT,
                                          "Content-Type": "application/json"})
    with urllib.request.urlopen(req) as r:
        return json.loads(r.read().decode())


def wait_two_tasks(ins, rounds=40):
    for _ in range(rounds):
        d = http("GET", f"/api/flowstart/test/status?instanceId={ins}")
        text = json.dumps(d)
        m = re.search(r'"currentTasks":\s*\[(.*?)\](?=,|})', text)
        ids = re.findall(r'"id":\s*"([0-9a-f]{32})"', m.group(1)) if m else []
        if len(ids) >= 2:
            return ids[:2]
        import time
        time.sleep(0.5)
    raise RuntimeError("两条支路待办未齐")


def main():
    #1.启动实例、等两条支路待办
    ins = http("POST", "/api/flowstart/start",
               {"flowkey": FLOWKEY, "formData": {}})["data"]["id"]
    print("instance:", ins)
    wait_two_tasks(ins)

    conn_args = dict(host="127.0.0.1", port=3306, user="root", password="root",
                     database="spl_trunk", autocommit=False)  #服务器默认 RR

    db = pymysql.connect(**conn_args)
    with db.cursor() as cur:
        cur.execute("SELECT ID,EDGEID FROM flow_branch "
                    "WHERE INSTANCEID=%s AND STATE='0' ORDER BY EDGEID", (ins,))
        tokens = cur.fetchall()
    assert len(tokens) == 2, f"期望2个本轮令牌: {tokens}"
    db.close()
    (id_a, edge_a), (id_b, edge_b) = tokens
    print("tokens:", edge_a, edge_b)

    barrier_views = threading.Barrier(2)
    a_committed = threading.Event()
    result = {}

    def session(name, own_id, is_first):
        conn = pymysql.connect(**conn_args)
        try:
            with conn.cursor() as cur:
                #快照在建任何锁之前建立（此时两行 STATE=0）
                cur.execute("SELECT ID FROM flow_branch WHERE INSTANCEID=%s", (ins,))
                cur.fetchall()
                barrier_views.wait()

                #严格顺序：A 先锁并提交，B 待 A 提交后再锁（B 的快照仍是旧的——
                #正是要证明的：锁读最新、普通COUNT读快照）
                if not is_first:
                    a_committed.wait()

                cur.execute("SELECT * FROM flow_branch WHERE INSTANCEID=%s "
                            "AND JOINNODEID=(SELECT JOINNODEID FROM flow_branch "
                            "WHERE ID=%s) ORDER BY EDGEID FOR UPDATE", (ins, own_id))
                locked = cur.fetchall()

                #arrive 0→1
                cur.execute("UPDATE flow_branch SET STATE='1' WHERE ID=%s AND STATE='0'",
                            (own_id,))
                assert cur.rowcount == 1

                if is_first:
                    cur.execute("SELECT COUNT(*) FROM flow_branch WHERE INSTANCEID=%s "
                                "AND STATE='0'", (ins,))
                    result["a_count"] = cur.fetchone()[0]
                else:
                    #旧口径：普通 COUNT（RR 快照）
                    cur.execute("SELECT COUNT(*) FROM flow_branch WHERE INSTANCEID=%s "
                                "AND STATE='0'", (ins,))
                    result["b_old_count"] = cur.fetchone()[0]
                    #新口径：锁集当前版本计数（FOR UPDATE 已锁，重读为当前）
                    cur.execute("SELECT STATE FROM flow_branch WHERE INSTANCEID=%s "
                                "AND JOINNODEID=(SELECT JOINNODEID FROM flow_branch "
                                "WHERE ID=%s) FOR UPDATE", (ins, own_id))
                    pending = sum(1 for (st,) in cur.fetchall() if st == "0")
                    result["b_new_count"] = pending
            conn.commit()
            if is_first:
                a_committed.set()
        finally:
            conn.close()

    t_a = threading.Thread(target=session, args=("A", id_a, True))
    t_b = threading.Thread(target=session, args=("B", id_b, False))
    t_a.start()
    t_b.start()
    t_a.join()
    t_b.join()

    print("A 到达后普通COUNT余:", result["a_count"], "(期望1: B未到)")
    print("B 旧口径COUNT:", result["b_old_count"],
          "期望1 → 误判非最后，无人enqueue JOIN，卡死")
    print("B 新口径锁集计数:", result["b_new_count"],
          "期望0 → 判最后，enqueue JOIN（v0.10.1修复）")

    ok = (result["a_count"] == 1 and result["b_old_count"] == 1
          and result["b_new_count"] == 0)
    print("RESULT:", "BUG REPRODUCED + FIX PATTERN VERIFIED" if ok else "UNEXPECTED")

    #清理：此时两行均 STATE=1（卡死态）→ stop → delete
    http("POST", "/api/flowinstance/stop", {"id": ins})
    http("POST", "/api/flowinstance/del", {"id": ins})
    print("cleanup done")
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
