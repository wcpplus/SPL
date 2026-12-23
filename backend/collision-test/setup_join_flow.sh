#!/bin/bash
# setup_join_flow.sh —— 创建「join 对撞」专用最小并行流程并发布（仅需一次）：
# START → fork(VAR_SET) ⇒ 两条并行实线 → a/b (USER_FORM, STARTER) ⇒ 并行实线 → join(VAR_SET) → END
# USER_FORM 复用 DEMO_HHH 已发布内联表单（发布校验要求表单存在）。
# 产物：work/join_flow.env（DEFINEID/FLOWKEY）
DIR="$(cd "$(dirname "$0")" && pwd)"
JWT=$(cat "$DIR/jwt.txt")
BASE="http://127.0.0.1:8180/farm2"
W="$DIR/work"
mkdir -p "$W"

FK="FLOW_MIJOIN$(head -c4 /dev/urandom | od -An -tx1 | tr -d ' \n' | tr a-f A-F)"

#等待输出文件可读（本机环境偶现 curl 刚返回时文件尚未落盘可见，轮询 10s）
wait_file() {
  for w in $(seq 1 50); do [ -s "$1" ] && return 0; sleep 0.2; done
  return 1
}

#1.建定义
curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST "$BASE/api/flowdefine" \
  -d "{\"name\":\"JOIN-collision-temp\",\"flowkey\":\"$FK\",\"scopetype\":\"0\",\"categoryid\":\"NONE\"}" \
  > "$W/define_new.json"
wait_file "$W/define_new.json" || { echo "建定义无响应"; exit 1; }
DEFID=$(grep -o '"msg":"[0-9a-f]\{32\}"' "$W/define_new.json" | grep -o '[0-9a-f]\{32\}')
if [ -z "$DEFID" ]; then echo "建定义失败: $(cat "$W/define_new.json")"; exit 1; fi
echo "define=$DEFID flowkey=$FK"

#2.构造草稿（flowjson + nodes）
python -X utf8 - "$W" "$FK" <<'EOF'
import json,sys
W,FK=sys.argv[1],sys.argv[2]
def node(id,type,title,x,y):
    return {"id":id,"type":type,"position":{"x":x,"y":y},
            "data":{"title":title,"nodetype":type}}
nodes=[node("s","START","启动",40,140), node("f","VAR_SET","分叉",180,140),
       node("a","USER_FORM","审批A",360,60), node("b","USER_FORM","审批B",360,240),
       node("j","VAR_SET","汇合",560,140), node("e","END","结束",720,140)]
def edge(id,s,t,parallel):
    d={"condition":"","groupRelation":"or"}
    if parallel: d["parallel"]=True
    return {"id":id,"source":s,"target":t,"type":"smoothstep",
            "style":{"stroke":"#435ebe","strokeWidth":2},"markerEnd":"url(#flowarrowhead)","data":d}
edges=[edge("esf","s","f",False), edge("efa","f","a",True), edge("efb","f","b",True),
       edge("eaj","a","j",True), edge("ebj","b","j",True), edge("eje","j","e",False)]
flowjson=json.dumps({"nodes":nodes,"edges":edges},ensure_ascii=False)

def uparas(formid,formkey,formname):
    return {"formDefineId":formid,"formKey":formkey,"formName":formname,
            "actions":[{"label":"提交","value":"1"}],"assigneeRule":"STARTER","allowTransfer":"0"}
pnode=[
  {"nodeid":"s","nodetype":"START","paras":json.dumps({"formDefineId":"","formKey":"FLOW_"+FK+"_s"})},
  {"nodeid":"f","nodetype":"VAR_SET","paras":"{}"},
  {"nodeid":"a","nodetype":"USER_FORM","paras":json.dumps(uparas(
      "01a11c0cf637793e8df6fda997147a63","FLOW_DEMO_HHH_NMUZO557D1","D1表单"))},
  {"nodeid":"b","nodetype":"USER_FORM","paras":json.dumps(uparas(
      "01a11c0cf63c7a38ab1f2793f6161688","FLOW_DEMO_HHH_NMUZO5D092","D092表单"))},
  {"nodeid":"j","nodetype":"VAR_SET","paras":"{}"},
  {"nodeid":"e","nodetype":"END","paras":"{}"},
]
json.dump({"flowjson":flowjson,"nodes":pnode}, open(W+"/draft.json","w",encoding="utf-8"),
          ensure_ascii=False)
EOF

#3.存草稿 → 发布
curl -s -H "token: $JWT" -H "Content-Type: application/json" -X PUT \
  "$BASE/api/flowdesign/draft?defineid=$DEFID" --data-binary "@$W/draft.json" > "$W/draft_put.json"
curl -s -H "token: $JWT" -H "Content-Type: application/json" -X POST \
  "$BASE/api/flowdesign/publish?defineid=$DEFID" --data-binary "@$W/draft.json" > "$W/publish.json"
wait_file "$W/publish.json" || { echo "发布无响应"; exit 1; }

PUBFAIL=$(grep -o '"code":0' "$W/publish.json")
if [ -n "$PUBFAIL" ]; then echo "发布失败: $(cat "$W/publish.json")"; exit 1; fi
echo "publish OK"
echo "DEFINEID=$DEFID" > "$W/join_flow.env"
echo "FLOWKEY=$FK" >> "$W/join_flow.env"
