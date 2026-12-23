#!/bin/bash
# collision.sh <轮数> —— 办理×停止 并发对撞（真实后端 + 真实 MySQL / HTTP 全链路）
# 每轮：启动正式实例 → 取支路待办 → fifo 屏障毫秒级同时发「办理提交」与「停止」
#       → 最终状态/孤儿待办/等待定时器核对 → 停止并删除清理
ROUNDS="${1:-30}"
DIR="$(cd "$(dirname "$0")" && pwd)"
JWT=$(cat "$DIR/jwt.txt")
BASE="http://127.0.0.1:8180/farm2"
W="$DIR/work"
mkdir -p "$W"

n_complete=0; n_stop=0; n_both=0; n_failboth=0
n_deadlock=0; n_bad=0; n_roundfail=0

jcode() { sed -n 's/.*"code":\(-\?[0-9]*\).*/\1/p' "$1" | head -1; }

for i in $(seq 1 "$ROUNDS"); do
  #1.启动正式实例
  curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowstart/start" \
    -d '{"flowkey":"DEMO_HHH","formData":{}}' > "$W/start.json"
  INS=$(sed -n 's/.*"data":{"id":"\([0-9a-f]\{32\}\)".*/\1/p' "$W/start.json")
  if [ -z "$INS" ]; then
    echo "R$i 启动失败: $(cat "$W/start.json")"; n_roundfail=$((n_roundfail+1)); continue
  fi

  #2.取支路A待办任务
  curl -s -H "token: $JWT" "$BASE/api/flowstart/test/status?instanceId=$INS" > "$W/status0.json"
  TASK=$(sed -n 's/.*"currentTasks":\[{"id":"\([0-9a-f]\{32\}\)".*/\1/p' "$W/status0.json")
  if [ -z "$TASK" ]; then
    echo "R$i 无待办: $(head -c 200 "$W/status0.json")"; n_roundfail=$((n_roundfail+1))
    curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowinstance/del" -d "{\"id\":\"$INS\"}" >/dev/null
    continue
  fi

  #3.fifo 屏障：两个子 shell 阻塞到同一释放信号后同时发请求
  F="$W/fifo"; rm -f "$F"; mkfifo "$F"
  ( read -r -n1 <>"$F"
    curl -s -H "token: $JWT" -H "Content-Type: application/json" \
      -X POST "$BASE/api/flowtask/complete" \
      -d "{\"taskid\":\"$TASK\",\"actionValue\":\"1\",\"formData\":{}}" ) > "$W/c_complete.json" &
  P1=$!
  ( read -r -n1 <>"$F"
    curl -s -H "token: $JWT" -H "Content-Type: application/json" \
      -X POST "$BASE/api/flowinstance/stop" -d "{\"id\":\"$INS\"}" ) > "$W/c_stop.json" &
  P2=$!
  sleep 0.3
  echo -n "xx" > "$F"
  wait "$P1" "$P2"
  rm -f "$F"

  CC=$(jcode "$W/c_complete.json"); CS=$(jcode "$W/c_stop.json")
  DEAD=""
  if grep -o "Deadlock" "$W/c_complete.json" "$W/c_stop.json" 2>/dev/null | grep -q .; then DEAD=1; fi

  #4.最终实例状态（instance 对象是扁平 JSON）
  curl -s -H "token: $JWT" "$BASE/api/flowinstance/detail?id=$INS" > "$W/detail.json"
  STATE=$(grep -o '"instance":{[^}]*}' "$W/detail.json" \
    | sed -n 's/.*"state":"\([0-9]\)".*/\1/p')

  #5.残留待办 / 等待中的定时器（对撞后的新状态）
  curl -s -H "token: $JWT" -H "Content-Type: application/json" \
    -X POST "$BASE/api/flowtask/todo/query" \
    -d "{\"rules\":[{\"key\":\"INSTANCEID\",\"value\":\"$INS\",\"compara\":\"=\"}],\"page\":1,\"pageSize\":50}" \
    > "$W/todos.json"
  NTODO=$(sed -n 's/.*"totalSize":\([0-9]*\).*/\1/p' "$W/todos.json")
  [ -z "$NTODO" ] && NTODO=$(grep -o '"data":\[.*\]' "$W/todos.json" | grep -o '"id"' | wc -l)
  curl -s -H "token: $JWT" "$BASE/api/flowstart/test/status?instanceId=$INS" > "$W/status1.json"
  NTIMER=$(grep -o '"awaitingTimers":\[[^]]*\]' "$W/status1.json" | grep -o '"id"' | wc -l)

  #6.完整性红线
  BAD=""
  if [ "$STATE" = "4" ] && [ "$NTODO" != "0" ]; then
    BAD="已取消但残留 ${NTODO} 条待办（孤儿）"
  elif [ "$STATE" = "1" ] && [ "$NTODO" = "0" ] && [ "$NTIMER" = "0" ]; then
    BAD="运行中但无待办无定时器（卡死）"
  elif [ -z "$STATE" ]; then
    BAD="取不到实例状态: $(head -c 200 "$W/detail.json")"
  fi

  #7.清理：运行中先停止，再删除
  if [ "$STATE" = "1" ]; then
    curl -s -H "token: $JWT" -H "Content-Type: application/json" \
      -X POST "$BASE/api/flowinstance/stop" -d "{\"id\":\"$INS\"}" >/dev/null
  fi
  curl -s -H "token: $JWT" -H "Content-Type: application/json" \
    -X POST "$BASE/api/flowinstance/del" -d "{\"id\":\"$INS\"}" >/dev/null

  #8.归类
  if [ "$CC" = 1 ] && [ "$CS" = 1 ]; then
    n_both=$((n_both+1)); TAG="办理+停止均成功（最终 state=$STATE）"
  elif [ "$CC" = 1 ]; then
    n_complete=$((n_complete+1)); TAG="办理赢"
  elif [ "$CS" = 1 ]; then
    n_stop=$((n_stop+1)); TAG="停止赢"
  else
    n_failboth=$((n_failboth+1)); TAG="双方均未成功"
  fi
  [ -n "$DEAD" ] && { n_deadlock=$((n_deadlock+1)); TAG="$TAG ☠死锁"; }
  if [ -n "$BAD" ]; then
    n_bad=$((n_bad+1)); echo "R$i ❌ $TAG｜$BAD [c=$CC s=$CS state=$STATE todos=$NTODO timers=$NTIMER]"
  else
    echo "R$i $TAG [c=$CC s=$CS state=$STATE todos=$NTODO timers=$NTIMER]"
  fi
done

echo
echo "===== 汇总（$ROUNDS 轮）====="
echo "办理赢:           $n_complete"
echo "停止赢:           $n_stop"
echo "均成功(最终取消): $n_both"
echo "双方均未成功:     $n_failboth"
echo "死锁响应:         $n_deadlock"
echo "完整性红线:       $n_bad"
echo "轮次启动失败:     $n_roundfail"
