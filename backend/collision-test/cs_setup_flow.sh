#!/bin/bash
# cs_setup_flow.sh —— 创建会签冒烟流程并发布（可多次调用换不同模式）：
#   用法: cs_setup_flow.sh <nameSuffix> <csMode> [csRatio]
#   图：START → cs(USER_FORM 会签 3人: sysadmin/HYS/tester) → END2(拒绝条件) / END1(兜底)
# 产物 work/cs_<suffix>.env（DEFINEID/FLOWKEY）
SUFFIX="$1"; MODE="${2:-VETO}"; RATIO="${3:-}"
DIR="$(cd "$(dirname "$0")" && pwd)"
JWT=$(cat "$DIR/jwt.txt")
BASE="http://127.0.0.1:8180/farm2"
W="$DIR/work"

wait_file() { for w in $(seq 1 50); do [ -s "$1" ] && return 0; sleep 0.2; done; return 1; }

FK="FLOW_CS${SUFFIX}$(head -c4 /dev/urandom | od -An -tx1 | tr -d ' \n' | tr a-f A-F)"

curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowdefine" \
  -d "{\"name\":\"CS-smoke-$SUFFIX\",\"flowkey\":\"$FK\",\"scopetype\":\"0\",\"categoryid\":\"NONE\"}" \
  > "$W/cs_def_$SUFFIX.json"
wait_file "$W/cs_def_$SUFFIX.json" || { echo "define no resp"; exit 1; }
DEFID=$(grep -o '"msg":"[0-9a-f]\{32\}"' "$W/cs_def_$SUFFIX.json" | grep -o '[0-9a-f]\{32\}')
[ -z "$DEFID" ] && { echo "define fail: $(cat "$W/cs_def_$SUFFIX.json")"; exit 1; }

python -X utf8 - "$W" "$FK" "$MODE" "$RATIO" <<'EOF'
import json,sys
W,FK,MODE,RATIO=sys.argv[1],sys.argv[2],sys.argv[3],sys.argv[4]
def node(id,type,title,x,y):
    return {"id":id,"type":type,"position":{"x":x,"y":y},"data":{"title":title,"nodetype":type}}
nodes=[node("s","START","启动",40,140), node("cs","USER_FORM","会签审批",220,140),
       node("e1","END","通过",460,60), node("e2","END","否决",460,240)]
def edge(id,s,t,cond):
    d={"condition":cond,"groupRelation":"or"}
    return {"id":id,"source":s,"target":t,"type":"smoothstep",
            "style":{"stroke":"#435ebe","strokeWidth":2},"markerEnd":"url(#flowarrowhead)","data":d}
#多出线须有无条件兜底：cs→e1 无条件；拒绝条件走 e2
edges=[edge("es","s","cs",""), edge("crej","cs","e2",'node.cs.result == "2"'),
       edge("cok","cs","e1","")]
flowjson=json.dumps({"nodes":nodes,"edges":edges},ensure_ascii=False)

cs_paras={"formDefineId":"01a115baa6977701b7614835b621abb0","formKey":"FLOW_DEMO_HHH_NMUXX0C1P1",
          "formName":"测试DEMO-人工表单",
          "actions":[{"label":"同意","value":"1","vote":"approve"},
                     {"label":"拒绝","value":"2","vote":"reject"}],
          "assigneeRule":"USER","assigneeKeys":["sysadmin","HYS","tester"],
          "allowTransfer":"1","countersign":"1","csMode":MODE}
if RATIO: cs_paras["csRatio"]=RATIO
pnode=[{"nodeid":"s","nodetype":"START","paras":json.dumps({"formDefineId":"01a111a11d1b777c92749762eafb3f52","formKey":"FLOW_DEMO_HHH_NMUWS26PF1"})},
       {"nodeid":"cs","nodetype":"USER_FORM","paras":json.dumps(cs_paras)},
       {"nodeid":"e1","nodetype":"END","paras":"{}"},
       {"nodeid":"e2","nodetype":"END","paras":"{}"}]
json.dump({"flowjson":flowjson,"nodes":pnode}, open(W+"/cs_draft.json","w",encoding="utf-8"), ensure_ascii=False)
EOF

curl -s -H "token: $JWT" -H "Content-Type: application/json" -X PUT \
  "$BASE/api/flowdesign/draft?defineid=$DEFID" --data-binary "@$W/cs_draft.json" > "$W/cs_put_$SUFFIX.json"
curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST \
  "$BASE/api/flowdesign/publish?defineid=$DEFID" --data-binary "@$W/cs_draft.json" > "$W/cs_pub_$SUFFIX.json"
wait_file "$W/cs_pub_$SUFFIX.json"
grep -q '"code":0' "$W/cs_pub_$SUFFIX.json" && { echo "publish fail: $(cat "$W/cs_pub_$SUFFIX.json")"; exit 1; }

echo "DEFINEID=$DEFID" > "$W/cs_$SUFFIX.env"
echo "FLOWKEY=$FK" >> "$W/cs_$SUFFIX.env"
echo "publish OK: $FK mode=$MODE ratio=$RATIO"
