#!/bin/bash
# join_collision.sh <轮数> —— 多支路同时到 join 的屏障对撞（v0.10.1 回归）
# 每轮：启动实例 → 等两条支路待办齐 → fifo 屏障毫秒级同时办理两任务
#       → 期望恰一个 JOIN 作业续跑、实例办结(state=2)；实例卡 state=1 无待办=RR stale-count 缺陷
ROUNDS="${1:-20}"
DIR="$(cd "$(dirname "$0")" && pwd)"
JWT=$(cat "$DIR/jwt.txt")
BASE="http://127.0.0.1:8180/farm2"
W="$DIR/work"
source "$W/join_flow.env"

n_pass=0; n_hang=0; n_other=0

#等文件可读（本机偶现 curl 返回时文件尚未落盘可见）
wait_file() {
  for w in $(seq 1 50); do [ -s "$1" ] && return 0; sleep 0.2; done
  return 1
}

#实例状态（管道解析，不落临时文件）
state_of() {
  curl -s -H "token: $JWT" "$BASE/api/flowinstance/detail?id=$1" \
    | grep -o '"state":"[0-9]"' | head -1 | grep -o '[0-9]'
}

for i in $(seq 1 "$ROUNDS"); do
  #1.启动
  curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowstart/start" \
    -d "{\"flowkey\":\"$FLOWKEY\",\"formData\":{}}" > "$W/js.json"
  wait_file "$W/js.json" || { echo "R$i 启动无响应"; n_other=$((n_other+1)); continue; }
  INS=$(grep -o '"id":"[0-9a-f]\{32\}"' "$W/js.json" | grep -o '[0-9a-f]\{32\}' | head -1)
  if [ -z "$INS" ]; then echo "R$i 启动失败: $(cat "$W/js.json")"; n_other=$((n_other+1)); continue; fi

  #2.等两条支路待办（轮询 15s；管道 grep 解析）
  T1=""; T2=""
  for w in $(seq 1 30); do
    IDS=$(curl -s -H "token: $JWT" "$BASE/api/flowstart/test/status?instanceId=$INS" \
      | grep -A2 '"currentTasks"' | grep -o '"id":"[0-9a-f]\{32\}"' | grep -o '[0-9a-f]\{32\}')
    T1=$(echo "$IDS" | sed -n 1p); T2=$(echo "$IDS" | sed -n 2p)
    [ -n "$T2" ] && break
    sleep 0.5
  done
  if [ -z "$T2" ]; then
    echo "R$i 待办未齐"; n_other=$((n_other+1))
    curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowinstance/stop" -d "{\"id\":\"$INS\"}" >/dev/null
    curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowinstance/del" -d "{\"id\":\"$INS\"}" >/dev/null
    continue
  fi

  #3.屏障同时办理
  F="$W/fifo"; rm -f "$F"; mkfifo "$F"
  ( read -r -n1 <>"$F"
    curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowtask/complete" \
      -d "{\"taskid\":\"$T1\",\"actionValue\":\"1\",\"formData\":{}}" ) > "$W/jc1.json" &
  P1=$!
  ( read -r -n1 <>"$F"
    curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowtask/complete" \
      -d "{\"taskid\":\"$T2\",\"actionValue\":\"1\",\"formData\":{}}" ) > "$W/jc2.json" &
  P2=$!
  sleep 0.3
  echo -n "xx" > "$F"
  wait "$P1" "$P2"
  rm -f "$F"

  #4.等终态（JOIN 作业→END，10s）
  STATE=""
  for w in $(seq 1 20); do
    STATE=$(state_of "$INS")
    [ "$STATE" != "1" ] && break
    sleep 0.5
  done

  wait_file "$W/jc1.json"; wait_file "$W/jc2.json"
  C1=$(grep -o '"code":-*[0-9]*' "$W/jc1.json" | grep -o '[0-9]*$')
  C2=$(grep -o '"code":-*[0-9]*' "$W/jc2.json" | grep -o '[0-9]*$')

  #5.残票核对（管道解析）
  NTODO=$(curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowtask/todo/query" \
    -d "{\"rules\":[{\"key\":\"INSTANCEID\",\"value\":\"$INS\",\"compara\":\"=\"}],\"page\":1,\"pageSize\":50}" \
    | grep -o '"totalSize":[0-9]*' | grep -o '[0-9]*')
  [ -z "$NTODO" ] && NTODO=0

  #6.清理
  if [ "$STATE" = "1" ]; then
    curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowinstance/stop" -d "{\"id\":\"$INS\"}" >/dev/null
  fi
  curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowinstance/del" -d "{\"id\":\"$INS\"}" >/dev/null

  if [ "$STATE" = "2" ] && [ "$NTODO" = "0" ]; then
    n_pass=$((n_pass+1)); echo "R$i OK 办结 [c=$C1/$C2 state=$STATE]"
  elif [ "$STATE" = "1" ]; then
    n_hang=$((n_hang+1)); echo "R$i FAIL 卡死（RR stale-count：无人触发 JOIN）[c=$C1/$C2]"
  else
    n_other=$((n_other+1)); echo "R$i WARN 异常 state=$STATE todos=$NTODO [c=$C1/$C2]"
  fi
done

echo
echo "===== 汇总（$ROUNDS 轮）====="
echo "办结:     $n_pass"
echo "卡死:     $n_hang"
echo "其他异常: $n_other"
