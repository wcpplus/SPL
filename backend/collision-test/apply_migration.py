#!/usr/bin/env python3
# apply_migration.py <sql文件> —— 逐句执行版本化迁移脚本（PREPARE/EXECUTE 动态语句逐条提交）
import pathlib
import re
import sys

import pymysql

sql_file = pathlib.Path(sys.argv[1])
text = sql_file.read_text(encoding="utf-8")
#去注释行，按 ; 切句（字符串内无分号，本项目脚本风格保证）
lines = [l for l in text.splitlines() if not l.strip().startswith("--")]
statements = [s.strip() for s in "\n".join(lines).split(";") if s.strip()]

conn = pymysql.connect(host="127.0.0.1", port=3306, user="root",
                       password="root", database="spl_trunk",
                       autocommit=True, charset="utf8")
ok = 0
with conn.cursor() as cur:
    for s in statements:
        cur.execute(s)
        ok += 1
        head = re.sub(r"\s+", " ", s)[:76]
        print(f"[{ok:02d}] {head}")
conn.close()
print(f"done: {ok} statements")
