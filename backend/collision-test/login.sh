#!/bin/bash
# login.sh <明文密码> — 登录 sysadmin，JWT 第一段存入脚本同目录 jwt.txt
RAW_PWD="$1"
DIR="$(cd "$(dirname "$0")" && pwd)"
BASE="http://127.0.0.1:8180/farm2"
INFO=$(curl -s -X POST $BASE/api/login/info -H "Content-Type: application/json" -d '{"loginname":"sysadmin"}')
SYSCODE=$(echo "$INFO" | sed -n 's/.*"syscode":"\([^"]*\)".*/\1/p')
WEBVAL=$(echo "$INFO" | sed -n 's/.*"webcode":{"val":"\([^"]*\)".*/\1/p')
WEBCODE=$(echo "$INFO" | sed -n 's/.*"val":"[A-Za-z0-9]*","code":"\([a-f0-9]*\)".*/\1/p')
INNER=$(echo -n "${SYSCODE}${RAW_PWD}" | sha256sum | cut -d' ' -f1)
WEBPASS=$(echo -n "${WEBVAL}${SYSCODE}${INNER}" | sha256sum | cut -d' ' -f1)
RESP=$(curl -s -X POST $BASE/api/login/auth -H "Content-Type: application/json" \
  -d "{\"loginname\":\"sysadmin\",\"password\":\"$WEBPASS\",\"code\":\"$WEBCODE\"}")
echo "$RESP" | sed -n 's/.*"token":"\([^"|]*\)|.*/\1/p' > "$DIR/jwt.txt"
test -s "$DIR/jwt.txt" && echo "login OK" || echo "login FAIL: $RESP"
