# SPL 考核方案包生成指南（v1，面向 AI）

> 本文件供 AI 阅读：照本文件生成的单个 JSON 文件，可直接在 SPL 系统「考核项目 → 导入考核方案」窗口通过预检并导入。
> 适用格式：方案包 `formatVersion = 1`。系统导出的方案包与本文件同格式，可作为对照样例。
> 迭代方式（二选一，校验口径完全相同）：
> 1. **API 自验（推荐，AI 可独立闭环）**：调 `POST /api/v1/perf/package/validate`（Bearer Token，见下节），按响应 `data.errors` 修正后重新提交，直到 `canImport=true`；
> 2. **窗口预检**：用户在导入窗口选文件，若有阻断问题让用户点「复制全部报错」把反馈贴回，按第 10 节对照表修正后重新生成。

## 0. 开放校验接口（AI 自验闭环）

- 本说明书的获取方式：`GET /api/v1/perf/package/guide`（Bearer Token，含 IP 白名单），响应即本 Markdown 文件流（text/markdown 附件），与系统导入窗口提供的是同一份内容。
- 端点：`POST /api/v1/perf/package/validate`
- 认证：`Authorization: Bearer <accessToken>`（令牌由 `POST /api/v1/auth/token` 用接口账号换取，且调用方 IP 须在账号白名单内）。
- 请求体：**完整方案包 JSON 本身**，不要套外层参数对象，不要用 multipart。
- 响应：调用成功恒为 `code=1`；方案包能否导入看 `data.canImport`（布尔）。`data.errors[]` 是阻断问题中文清单、`data.errorCodes[]` 是与其中文清单**等长同序、按下标一一对应**的稳定机器码（码表与修法见第 10 节，自动修包优先按码定位）、`data.warnings[]` 是可恢复警告（暂无机器码）、`data.summary` 是各段计数；仅鉴权失败/空请求体/服务端异常才返回 `code=0`（`data.errorCode`：AUTH_FAILED/IP_DENIED/EMPTY_BODY/INTERNAL_ERROR）。
- curl 示例：

```bash
curl -X POST http://your-server/farm2/api/v1/perf/package/validate \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
  --data-binary @pro_demo_ai-20261207.json
```

- 本接口纯只读，不创建项目；`canImport=true` 后再由用户在导入窗口完成正式导入（正式导入时可改新项目名/标识）。

### 0.1 成功响应（code=1）的 data 字段

| 字段 | 类型 | 含义 |
|---|---|---|
| canImport | boolean | false=有硬错误不可导入；按 errors 修正后重新提交整包 |
| errors | string[] | 阻断问题中文清单（定位方式见 0.3） |
| errorCodes | string[] | 阻断问题机器码清单，与 errors 等长同序、按下标对应；`PKG_` 前缀稳定标识，只增不改不删，码表见第 10 节 |
| warnings | string[] | 可恢复警告，不阻断，导入时按既定策略跳过/解绑（暂无机器码） |
| formatVersion | integer | 回显包格式版本，当前为 1 |
| sourceProkey | string | 回显包内项目标识 |
| sourceName | string | 回显包内项目名称 |
| prokeyConflict | boolean | 项目标识与目标库撞名标志（errors 同时给中文说明） |
| summary | object | 各段计数，字段见下表 |

summary 各计数（均为整数）：

| 字段 | 含义 |
|---|---|
| groups / raterGroups / gitems / units / refLines / rules | 包内对应段的条数 |
| indicatorsNew | 目标库不存在、导入时将新建的指标数 |
| indicatorsReused | 目标库已存在、将复用且不覆盖的指标数 |
| skippedRefs / skippedRules | 预计跳过的悬空引用行数 / 未登记事件规则数 |
| testDataSets | 包内试算测试数据套数（AI 包约定不输出，通常为 0） |

### 0.2 请求级失败（code=0）的错误码

仅下表四种情况返回 code=0，`data.errorCode` 是稳定机器码、`msg` 是对应中文文案；**方案包自身的问题永远不走进这里**（恒为 code=1，看 canImport）。

| errorCode | 含义与处理 |
|---|---|
| AUTH_FAILED | 令牌缺失/失效或接口账号不存在；重新调 `/auth/token` 换发后重试 |
| IP_DENIED | 来源 IP 不在该账号白名单；联系管理员加白名单 |
| EMPTY_BODY | 请求体为空或不可读；检查是否正确提交了 JSON 文本（这是请求发送问题，重发即可，不是改方案包内容） |
| INTERNAL_ERROR | 服务端未预期异常；保留请求信息联系管理员，不要据此改包 |

### 0.3 errors 的定位方式（自动修正必读）

每条阻断问题在响应里成对出现：`errors[i]` 是中文文案、`errorCodes[i]` 是稳定机器码（同一下标 i）。自动修正时应：

1. **先看机器码**：按 `errorCodes[i]` 到第 10 节「预检报错对照表」查成因与修法。机器码是稳定契约，只许新增、不会改名或删除，可放心硬编码匹配；
2. **再用中文文案里的业务键定位对象**：文案会把问题主体写进句子（如「单元「u002」类型 7 不是 v1 支持的 1/2/6 型」「挂接引用了包内不存在的 grpkey:g999」），从句中提取 grpkey / unitkey / indkey / prokey 等业务键，找到包内对应对象；
3. 修正后**整包重新提交**校验——本接口没有增量校验概念，每次都是完整包。

注意：中文文案可能随版本微调，不要依赖整句精确匹配；机器码管"是什么问题、怎么修"，业务键管"改哪个对象"。`warnings[]` 目前只有中文文案，按句中业务键处理即可。

---

## 1. 十条铁律

标注【预检硬拦】的规则由 validate/导入预检机器校验，违反即 `canImport=false`；标注【生成纪律】的规则不做机器校验，但违反会导致导入后返工或语义静默错误，必须照做。

1. 【预检硬拦】输出**一个 UTF-8（无 BOM）编码的合法 JSON 文件**，根节点是对象，不要输出 Markdown 代码围栏以外的解释文字（文件本身只放 JSON）。
2. 【预检硬拦】`manifest.formatVersion` 必须是数字 `1`；缺失或高于 1 直接拒读。
3. 【预检硬拦】**禁止出现任何 32 位小写十六进制串**（形态：独立的 32 个 `0-9a-f` 字符，即系统库内 ID 的样子）。包内一切引用只许用业务键（grpkey / unitkey / indkey / valuekey / prokey / 360 组名），正则口径：`(?<![0-9a-f])[0-9a-f]{32}(?![0-9a-f])`。
4. 【预检硬拦】评价单元 `evaltype` 只允许 `"1"`（本人）、`"2"`（直属上级）、`"6"`（360 评价组）；3/4/5/7 型 v1 不支持。
5. 【预检硬拦】所有引用必须**包内闭合**：父 grpkey、挂接/单元所属 grpkey、挂接 indkey 与 indicators 定义、ratablejson/showvaluejson 的 indkey、vetojson 的作用域 grpkey、6 型单元的评价人组名，都必须能在本文件内找到对应定义（详见第 6 节）。
6. 【预检硬拦】key 命名规则（小写世界，R27/R28）：
   - `grpkey`、`unitkey`：小写字母开头，仅含小写字母/数字/下划线，**2~16 位**，正则 `^[a-z][a-z0-9_]{1,15}$`；
   - `prokey`、`indkey`、`valuekey`：同规则但放宽到 **2~64 位**，正则 `^[a-z][a-z0-9_]{1,63}$`；
   - 保留词黑名单（禁止作为任何 key，不区分大小写）：`param`、`sheet`、`grp`、`unit`、`item`、`total`、`maxscore`、`initscore`、`targetval`、`baseval`、`stretchval`、`coef`、`none`、`sum`、`avg`、`max`、`min`、`count`、`if`、`case_range`、`trimmean`、`median`、`count_ratio`、`indicator_name`、`indicator_score`、`org`、`history`。
7. 【预检硬拦】唯一性范围：`grpkey` 包内唯一；`unitkey` 项目内唯一；360 评价人组 `name` 项目内唯一；挂接按 `grpkey + indkey` 复合定位（同一 indkey 可挂到不同组，同组内不可重复）。作用域说明：`indkey`/`prokey` 是**全局**键——目标库已存在同名指标时复用库内指标、不覆盖；`valuekey` 只要求**同一指标内唯一**，不是全局键，不同指标的值槽可以都用单值惯例键 `value`（如 10 条指标各带一个 valuekey=`value` 的值槽完全合法）。
8. 【生成纪律】空值约定用字符串 `"NONE"`：根分组的 `parentGrpkey`、1/2 型单元的 `evalref` 都是 `"NONE"`；可空 JSON 字段没有内容时给 `null` 或省略，不要给裸 ID。
9. 【预检硬拦+生成纪律】**不要输出 `manifest.integrity` 字段**（系统导出包自带 SHA-256 指纹，AI 无法可靠复现其序列化口径；误输出且对不上会被指纹校验硬拦，无指纹的包按兼容包自动跳过）。**不要输出 `testData` 段**（试算测试数据结构复杂，本指南 v1 不覆盖；输出不阻断但会触发漂移警告，AI 包一律缺省）。`diagnostics` 段导入端不读取，可省略。
10. 【生成纪律】包是「纯模板」：不含任何组织/人员数据。`project.postscope` 恒为 `null`（导入端也会强制覆盖为 null）；raterGroups 不带候选人范围；`gradejson.segmentOrgs` 恒为空数组；面谈模式恒为 `"0"`。这些在目标库由管理员导入后手工补配。

---

## 2. 顶层结构与固定键序

```json
{
  "manifest": { ... },
  "project": { ... },
  "ptypePath": null,
  "groups": [ ... ],
  "raterGroups": [ ... ],
  "gitems": [ ... ],
  "units": [ ... ],
  "refLines": [ ... ],
  "rules": [ ... ],
  "indicators": [ ... ]
}
```

| 段 | 必选 | 说明 |
|---|---|---|
| manifest | 必选 | 包元信息，formatVersion 是唯一强制字段 |
| project | 必选 | 项目主参数；缺此段预检直接阻断 |
| ptypePath | 可省略/null | 项目分类名称路径，**导入端不读取**（分类在导入窗口另选），给 `null` 即可 |
| groups | 建议必选 | 考核分组树，根组 parentGrpkey=`"NONE"` |
| raterGroups | 有 6 型单元时必选 | 360 评价人组定义（空壳，无候选人） |
| gitems | 建议必选 | 指标挂接（哪个组挂哪个指标） |
| units | 建议必选 | 评价单元（谁来评、怎么聚合） |
| refLines | 可空数组 | 跨项目引用行；不确定目标库有没有被引项目时给 `[]`，否则悬空只警告并跳过 |
| rules | 可空数组 | 结果规则；`actiontype` 须在目标库事件目录登记，否则跳过并警告。无把握一律 `[]` |
| indicators | 有挂接时必选 | 指标库条目（含值槽），gitems 引用的每个 indkey 都要在此定义 |
| testData | **禁止输出** | 见铁律 9 |
| diagnostics | 可省略 | 导出器自用，导入端不读取 |

JSON 对象键序理论上不影响解析，但请按上表顺序输出，便于人工 diff。

## 3. manifest 段

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| formatVersion | integer | 必选 | 固定 `1` |
| sourceProkey | string | 强烈建议 | 源项目标识，须符合 2~64 位 key 规则；导入窗口默认把它作为新项目标识，目标库撞名时预检报错，可在窗口直接改新标识（不必改文件） |
| sourceName | string | 强烈建议 | 源项目名称；导入窗口默认项目名为「该名称-导入」 |
| exportedAt | string | 可选 | 14 位时间串 `yyyyMMddHHmmss`，导入端不读取 |
| serverVersion | string | 可选 | 导出版本号，导入端不读取 |
| integrity | object | **禁止输出** | 见铁律 9 |

## 4. project 段

| 字段 | 类型 | 导入是否消费 | 说明 |
|---|---|---|---|
| prokey | string | 否（窗口表单为准） | 与 manifest.sourceProkey 保持一致 |
| name | string | 否（窗口表单为准） | 项目显示名 |
| postscope | null | 强制 null | 考核范围不跨库，导入后默认全员 |
| cycletype | string | 是 | 周期节奏码（预检白名单，越界即拦）：`"0"`周度 / **`"1"`月度** / `"2"`季度 / `"3"`半年 / `"4"`年度 / `"5"`不定期（不定期=实例手工建档，锚点必须 null）。**月度考核填 `"1"`，不要照抄本指南样例的 `"2"`（那是季度）** |
| cycleanchor | string/null | 是 | 周期锚点，随 cycletype 变化，给 null 取默认值：周度=`"1"`~`"7"`（周几，留空=周一）；月度=`"1"`~`"31"`（每月起算日，29~31 遇短月自动取月末，留空=1 日）；季度/半年/年度=`"MM-DD"`（如 `"07-01"`，留空=1 月 1 日）；不定期恒为 null |
| nograde | string | 是 | 是否不评等次标志（字符串态，如 `"1"`），取值同设计器 |
| needconfirm | string/null | 是 | 是否需要员工确认 |
| needmgrconfirm | string/null | 是 | 是否需要主管确认 |
| confirmdays | integer/null | 是 | 确认天数 |
| gradejson | string(JSON) | 是 | **是 JSON 字符串不是对象**。纯模板口径：`distScope` 固定 `"1"`（全体）、`segmentOrgs` 固定 `[]`，无等次配置时给 `"{\"distScope\":\"1\",\"segmentOrgs\":[],\"grades\":[]}"` |
| publishdays | integer/null | 是 | 结果公示天数 |
| appealdays | integer/null | 是 | 申诉天数 |
| interviewmode | string | 强制 `"0"` | 面谈不指定人；`interviewkey`/`interviewname` 给 null |
| interviewkey / interviewname | null | 强制 null | 面谈账号绑定客户环境，不跨库 |
| warnjson | string(JSON)/null | 是 | 预警配置 JSON 字符串，结构同设计器；无配置给 null |

## 5. 各数组段字段表

### 5.1 groups[]（考核分组树）

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| grpkey | string | 必选 | 包内唯一，2~16 位短码 |
| parentGrpkey | string | 必选 | 父组 grpkey；根组给 `"NONE"`，且必须包内闭合 |
| name | string | 必选 | 分组显示名 |
| grouptype | string | 建议 | 组类型码（预检白名单，给了就必须合法）：`"1"`聚合组（结构节点，根组恒为 1）/ `"2"`环评组（每人一票，可挂评价单元与指标，360 单元的常规承载组）/ `"3"`引用组 / `"4"`共评组（全组共填一张当前表的特殊形态）。普通考核分组用 `"1"`、承载评分的叶组用 `"2"`，拿不准就照第 7 节样例 |
| weight / maxscore / minscore / capplus / capminus / initscore | number/null | 可选 | 权重、满分、下限、加减分上下限、初始分。**根组（parentGrpkey=NONE）没有上级，weight 无人消费，给 null 即可**；非根组的 weight 仅在父级用 weighted_sum 普通聚合、或父级公式显式取 `.weight` 时参与 |
| formula | string/null | 可选 | 组公式（纯公式文本，非 JSON），文法见第 8 章；仅 `childaggr="formula"` 时生效，不配对预检报错 |
| childaggr | string/null | 可选 | 子组聚合方式，如 `weighted_sum`/`avg`/`sum`/`formula`，取值同设计器；选 `formula` 时 formula 必填 |
| refgroups | string(JSON)/null | 可选 | **JSON 字符串**，内容为 grpkey 数组，如 `"[\"g001\"]"` |
| paramjson | string(JSON)/null | 可选 | 引用参数，JSON 字符串数组，元素结构 `{"key":"...","prokey":"...","refProkey":"...","selfReference":true,"instaggr":"...","missingpolicy":"..."}`；自引用用 `selfReference:true`，无引用给 null |
| sortcode | integer/null | 可选 | 排序号 |

### 5.2 raterGroups[]（360 评价人组，空壳）

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| name | string | 必选 | 项目内唯一，6 型单元靠它锚定 |
| pickmode | string/null | 可选 | 抽签模式，取值同设计器 |
| ratercount | integer/null | 可选 | 评价人数 |
| minrater | integer/null | 可选 | 最少评价人数 |
| sortcode | integer/null | 可选 | 排序号 |

注意：**没有**候选人范围字段（系统导出时已剥离），导入后管理员重新配置候选人。

### 5.3 gitems[]（指标挂接）

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| grpkey | string | 必选 | 所属组，必须在 groups 中存在 |
| indkey | string | 必选 | 指标键，必须在 indicators 中定义；同组内不可重复 |
| weight | number/null | 可选 | 挂接权重 |
| dynamicadd | string/null | 可选 | 动态加减分标志 |
| aggrfunc | string/null | 可选 | 聚合函数，取值同设计器 |
| targetjson | string(JSON)/null | 可选 | 目标值配置 JSON 字符串，内部用 valuekey 业务键，无库 ID |
| mapjson | string(JSON)/null | 可选 | 映射配置 JSON 字符串，内部用 valuekey/选项值业务键 |
| veto | string/null | 可选 | 是否启用跨级加减分（如 `"0"`） |
| vetojson | string(JSON)/null | 可选 | 加减分规则 JSON 字符串；`action.scope` 是 **grpkey**（祖先组）或省略，示例：`"{\"trigger\":{},\"review\":true}"`、`"{\"action\":{\"scope\":\"g001\"}}"` |
| scoreformula | string/null | 可选 | 挂接级得分公式（五段式坐标，文法见第 8 章）；非空时覆盖指标库公式，引用的指标必须同组挂接且在 indicators 段闭合 |
| sortcode | integer/null | 可选 | 排序号 |

### 5.4 units[]（评价单元）

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| grpkey | string | 必选 | 所属组，必须闭合 |
| unitkey | string | 必选 | 项目内唯一，2~16 位短码 |
| name | string | 必选 | 单元显示名 |
| evaltype | string | 必选 | 仅 `"1"` / `"2"` / `"6"` |
| evalref | string | 必选 | 1/2 型给 `"NONE"`；6 型给 JSON 字符串 `{"raterGroupName":"组名","name":"组名"}`，组名必须在 raterGroups 中存在 |
| failsafe | string/null | 可选 | 缺失兜底策略 |
| showunits | string(JSON)/null | 可选 | **JSON 字符串**，内容为 unitkey 数组 |
| unitaggr | string/null | 可选 | 单元内多票聚合（票间），如 `avg`；单人单票单元（如 evaltype=1 只有本人一票）各聚合方式结果等价，照样例填 `avg` 即可 |
| itemagg | string/null | 可选 | 指标聚合，如 `weighted_sum` |
| formulaItem | string/null | 可选 | 票内指标汇总公式（文法见第 8 章）；仅 `itemagg="formula"` 时生效，不配对预检报错 |
| anonymous | string/null | 可选 | 匿名标志：`"1"`匿名（评价人身份对被评人脱敏，360 互评常用）、`"0"`实名（默认） |
| weight | number/null | 可选 | 单元权重，**真实参与算分不是摆设**：组内加权汇总时按各单元 weight 取值，留空按 0 处理等于该单元不占分；同组挂多个单元时务必显式给值，建议合计 100 |
| ratablejson | string(JSON)/null | 可选 | 共填配置 JSON 字符串，**顶层键是 indkey** 且必须在同组挂接中存在；值结构沿用系统共填配置，无需求时给 null |
| showvaluejson | string(JSON)/null | 可选 | 回显配置 JSON 字符串，键规则同 ratablejson |
| showrowlock | string/null | 可选 | 行锁定标志 |
| windjson | string(JSON)/null | 可选 | 评价时间窗配置 JSON 字符串 |
| sortcode | integer/null | 可选 | 排序号 |

> **三个聚合字段别混淆**：一个组挂多个单元（如本人自评 + 上级评 + 360）时，组得分按各单元 `weight` 加权；`unitaggr` 控制单元内多个评价人评分怎么合（如 `avg` 取平均），`itemagg` 控制单元内多个指标怎么合（如 `weighted_sum` 按挂接权重）。单元 `weight` 留空按 0 算，多单元场景务必显式给权重。

### 5.5 refLines[]（跨项目引用行，无把握给空数组）

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| grpkey | string | 必选 | 所属组 |
| refProkey | string | 必选 | 被引项目 prokey；目标库不存在则该行跳过并警告 |
| instaggr | string/null | 可选 | 实例聚合方式 |
| missingpolicy | string/null | 可选 | 缺失策略，如 `skip` |
| weight | number/null | 可选 | 权重 |
| sortcode | integer/null | 可选 | 排序号 |

### 5.6 rules[]（结果规则，无把握给空数组）

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| grade | string/null | 可选 | 触发等次 key（与 gradejson 内等次键同源） |
| triggertype | string/null | 可选 | 触发类型 |
| trignum | integer/null | 可选 | 触发次数 |
| actiontype | string | 必选 | 事件身份串；**目标库事件目录未登记则整条跳过并警告**，所以不了解目标库时不要编造 |
| parasjson | string(JSON)/null | 可选 | 动作参数 JSON 字符串 |
| sortcode | integer/null | 可选 | 排序号 |

### 5.7 indicators[]（指标与值槽）

| 字段 | 类型 | 必选 | 说明 |
|---|---|---|---|
| indkey | string | 必选 | 全局指标键，2~64 位；目标库已存在同名指标时**复用库内条目、本文件内容不覆盖** |
| name | string | 必选 | 指标名称 |
| scoreformula | string/null | 可选 | 指标得分公式（五段式坐标，文法见第 8 章）；≥2 个计分值槽时必填，公式中引用的每个 indkey 都必须在本段出现且同组闭合（公式闭包，AI 自行负责） |
| tags | string/null | 可选 | 目标标签 |
| content | string/null | 可选 | 指标说明 |
| targetPath | string/null | 可选 | 战略目标「根 / 叶」名称路径；目标库无唯一匹配则不绑定并警告，给 null 最安全 |
| itypePaths | string[] | 可选 | 指标分类名称路径数组，规则同 targetPath，无匹配不绑定并警告；无需求给 `[]` |
| closure | boolean | 可选 | 导出器专用标记（公式闭包补入的指标为 true），导入端不读取，可统一给 false 或省略 |
| values | object[] | 必选 | 值槽数组（空数组/缺失预检硬拦），结构见下 |

values[] 字段（valuekey/name/valuetype 必给，其余按类型给）：

| 字段 | 类型 | 说明 |
|---|---|---|
| valuekey | string | 值键，2~64 位；**作用域是单条指标内唯一**（不是全局键），不同指标可复用同一名字，单值指标惯例统一用 `value` |
| name | string | 值槽名（如「得分」），不可为空 |
| valuetype | string | 值类型码（预检白名单，越界即拦）：`"3"`数字 / `"11"`选项单选 / `"1"`文本 / `"2"`长文本 / `"4"`日期 / `"7"`附件。**注意 `"2"` 是长文本不是选项**；可计分类型只有 `"3"` 与 `"11"`，写错类型会让指标运行期出不了分 |
| minval / maxval | number/null | 最小/最大值（数字型给） |
| scale | integer/null | 小数位数（数字型给） |
| unit | string/null | 单位 |
| options | string(JSON)/null | 仅 valuetype=`"11"` 允许给，结构见下；其余类型带 options 预检直接报错 |
| exnames | string/null | 扩展名称 |
| isrequired / isassist | string/null | 必填/辅助标志（`"1"`/`"0"` 字符串态） |
| inputtip | string/null | 录入提示 |
| validlen | integer/null | 校验长度（文本型） |
| sortcode | integer/null | 排序号 |

选项型（valuetype=`"11"`）的 `options` 是**转义 JSON 字符串**，内容为对象数组，每个对象固定三个键：

| 键 | 说明 |
|---|---|
| label | 选项中文名（如「优秀」） |
| value | 选项存值，固定 `opt_` + 8 位小写字母数字（如 `opt_v9k2m7xq`），同一值槽内不可重复 |
| score | 该档位分数（数字，可为 null；档分也可导入后在设计器调） |

选项型值槽完整示例（注意 options 是字符串，内部引号要转义）：

```json
{
  "valuekey": "value",
  "name": "跟进质量等级",
  "valuetype": "11",
  "options": "[{\"label\":\"优秀\",\"value\":\"opt_v9k2m7xq\",\"score\":100},{\"label\":\"合格\",\"value\":\"opt_r4t8y2wn\",\"score\":80},{\"label\":\"待改进\",\"value\":\"opt_p6d3f8hj\",\"score\":60}]",
  "isrequired": "1",
  "sortcode": 1
}
```

## 6. 预检结构校验的实际规则（validate 与导入预检同一规则源，全部硬拦）

1. 每个 group 的 `parentGrpkey`：要么是 `"NONE"`，要么指向包内另一个 grpkey，且不能成环；断链/成环报「分组树存在无法定位父级的 grpkey」。
2. 每个 gitem 的 `grpkey` 必须在 groups 中存在。
3. 每个 unit 的 `grpkey` 必须在 groups 中存在。
4. unit 的 `evaltype` 仅 1/2/6；6 型 `evalref.raterGroupName` 必须命中 raterGroups 中某个 `name`。
5. unit 的 `ratablejson`、`showvaluejson` 解析后，每个顶层键（indkey）必须出现在 indicators 段定义中；正式导入还要求该 indkey 挂在同一个 grpkey 下。
6. gitem 的 `vetojson.action.scope` 若非空，必须是包内 grpkey。
7. gitems 引用的每个 indkey 必须在 indicators 段有定义且每条指标至少带 1 个值槽；scoreformula 的传递引用同理（运行期也依赖，别留悬空）。
8. 任何内嵌 JSON 字符串字段（evalref / vetojson / ratablejson / showvaluejson / paramjson / refgroups / showunits / gradejson / windjson / targetjson / mapjson / parasjson / warnjson / options）都必须是**转义后的合法 JSON 字符串**，不能直接塞对象。
9. 形态合规（同一关口校验）：所有 key 符合第 1 节铁律 6 的正则/长度/保留词；grpkey、unitkey、360 组名、指标内 valuekey 唯一，挂接 grpkey+indkey 不重复；`cycletype`/`grouptype`/`valuetype` 在白名单内；选项型（11）必带 `{label,value,score}` 数组且存值符合 `opt_` 形态，非选项型不许带 options。
10. 公式静态校验（文法见第 8 章）：四个公式字段的函数白名单、变量坐标与作用域、五段式值槽闭合、跨指标依赖环、组公式直接下级/自环/纯收集限制、公式与 `childaggr`/`itemagg` 的配对关系、多计分值槽必填公式（R23）全部机器校验，违反统一报 `PKG_FORMULA_INVALID`，具体对象与原因看 errors 中文文案。

## 7. 最小完整样例（可直接通过预检的骨架）

> 注意：样例 `cycletype` 取的是 `"2"`（季度），只做形状示范；**月度考核要改成 `"1"`**，完整码表见第 4 节。

```json
{
  "manifest": {
    "formatVersion": 1,
    "sourceProkey": "pro_demo_ai",
    "sourceName": "AI 生成示例方案",
    "exportedAt": "20261207120000"
  },
  "project": {
    "prokey": "pro_demo_ai",
    "name": "AI 生成示例方案",
    "postscope": null,
    "cycletype": "2",
    "cycleanchor": null,
    "nograde": "1",
    "needconfirm": "1",
    "needmgrconfirm": "1",
    "confirmdays": 3,
    "gradejson": "{\"distScope\":\"1\",\"segmentOrgs\":[],\"grades\":[]}",
    "publishdays": 5,
    "appealdays": 3,
    "interviewmode": "0",
    "interviewkey": null,
    "interviewname": null,
    "warnjson": null
  },
  "ptypePath": null,
  "groups": [
    {
      "grpkey": "g001",
      "parentGrpkey": "NONE",
      "name": "总分组",
      "grouptype": "1",
      "childaggr": "weighted_sum",
      "refgroups": null,
      "paramjson": null,
      "sortcode": 1
    },
    {
      "grpkey": "g002",
      "parentGrpkey": "g001",
      "name": "服务互评组",
      "grouptype": "2",
      "weight": 100,
      "childaggr": "weighted_sum",
      "refgroups": null,
      "paramjson": null,
      "sortcode": 1
    }
  ],
  "raterGroups": [
    {
      "name": "互评360组",
      "pickmode": "1",
      "ratercount": 3,
      "minrater": 2,
      "sortcode": 1
    }
  ],
  "gitems": [
    {
      "grpkey": "g002",
      "indkey": "i_demo_service",
      "weight": 100,
      "veto": "0",
      "vetojson": "{\"trigger\":{},\"review\":true}",
      "scoreformula": null,
      "sortcode": 1
    }
  ],
  "units": [
    {
      "grpkey": "g002",
      "unitkey": "u001",
      "name": "本人评价",
      "evaltype": "1",
      "evalref": "NONE",
      "unitaggr": "avg",
      "itemagg": "weighted_sum",
      "anonymous": "0",
      "failsafe": "1",
      "ratablejson": null,
      "showvaluejson": null,
      "showunits": null,
      "windjson": null,
      "sortcode": 1
    },
    {
      "grpkey": "g002",
      "unitkey": "u002",
      "name": "360互评",
      "evaltype": "6",
      "evalref": "{\"raterGroupName\":\"互评360组\",\"name\":\"互评360组\"}",
      "unitaggr": "avg",
      "itemagg": "weighted_sum",
      "anonymous": "0",
      "failsafe": "1",
      "ratablejson": null,
      "showvaluejson": null,
      "showunits": null,
      "windjson": null,
      "sortcode": 2
    }
  ],
  "refLines": [],
  "rules": [],
  "indicators": [
    {
      "indkey": "i_demo_service",
      "name": "服务态度",
      "scoreformula": null,
      "tags": null,
      "content": "AI 生成示例指标",
      "targetPath": null,
      "itypePaths": [],
      "closure": false,
      "values": [
        {
          "valuekey": "v_score",
          "name": "得分",
          "valuetype": "3",
          "minval": 0,
          "maxval": 100,
          "scale": 0,
          "unit": "分",
          "options": null,
          "isrequired": "1",
          "sortcode": 1
        }
      ]
    }
  ]
}
```

## 8. 公式语言（自定义算分，进阶可选）

> 普通考核用 `weight` 权重 + 加权/平均聚合就够了，**公式不是必选项**，本章四个字段都可以留空。
> 公式是给「达成率封顶 100 分」「按完成率分档给分」「手写加权比例」这类自定义算分准备的。
> 一旦填写，开放校验会按本章规则做静态校验（不通过即 `PKG_FORMULA_INVALID`），语法和引用错误在 validate 阶段就被拦住，不会进库。

### 8.1 语法总则

公式是**纯文本字符串**（不是 JSON 对象，直接放字段值里，注意 JSON 转义），由两部分组成：

- **变量**：花括号包起来的点号坐标，如 `{grp.g002.total}`、`{grp.unit.item.i_sales.value}`，全小写、点号分段；
- **算术表达式**：花括号外面的部分，支持普通四则运算和函数调用。

通用规则：

1. 全小写、大小写敏感；长度 ≤ 2048 字符；key 仍受铁律 6 的保留词约束。
2. 运算符：`+` `-` `*` `/` `%`（取余）、小括号 `()`；比较 `>` `>=` `<` `<=` `==` `!=`；逻辑 `&&`（与）、`||`（或）、`!`（非）。
3. 数字直接写（如 `100`、`0.6`），内部按高精度小数运算，不会出现浮点误差；字符串用引号，算分公式基本用不到。
4. 变量只能与运算符、空格、括号、逗号相邻，**不能和文字直接相连**：`{x}*100` 合法，`{x}100` 非法（预检拦）。
5. **缺数语义**：公式引用的变量在运行期没有值（缺票、缺数据、引用缺失）时，整条公式不出分（按缺数处理，**不是按 0 顶替**）。因此除法要自己用 `if` 做除零保护（见 8.7 示例 1）。

### 8.2 函数清单（只有这 7 个，写别的名字预检就拦）

| 函数 | 写法示例 | 语义 |
|---|---|---|
| sum | `sum({ind.a}, {ind.b}, {ind.c})` | 所有非空参数求和（至少 1 个参数） |
| avg | `avg({ind.a}, {ind.b})` | 非空参数算术平均 |
| max / min | `max({ind.a}, {ind.b})` | 取最大 / 最小值 |
| count | `count({ind.a}, {ind.b})` | 数非空参数的个数（空值不计，可 0 参） |
| if | `if(条件, 真值, 假值)` | 条件门面：条件成立取第二段，否则取第三段；**只有命中的分支会被计算**，所以能做除零保护 |
| case_range | `case_range(x, v0, t1, v1, …, tn, vn)` | 阶梯分档，详见下 |

`case_range(x, v0, t1, v1, t2, v2, …, tn, vn)` 是左闭右开的分段映射，参数总数为偶数且至少 4 个，阈值必须严格递增：

- `x < t1` 时取 `v0`；`t1 ≤ x < t2` 时取 `v1`；……；`x ≥ tn` 时取 `vn`。
- 例：`case_range({grp.unit.item.i_qcs.value}, 0, 60, 60, 80, 80, 90, 90, 100, 100)` 表示 60 分以下给 0、60~80 给 60、80~90 给 80、90~100 给 90、100 及以上给 100。
- 映射值 v（v0/v1/…/vn）静态校验**不限制值域**：可以给负分、也可以超过 100，预检只校参数个数与字面量阈值递增。但组级定稿分出口统一受该组 `minscore`/`maxscore` 钳制（下限默认 0 恒钳、上限配了 maxscore 才钳），指标级公式的直接结果不另外钳。

**不开放的名字**（写了必被拦，别猜）：`trimmean`/`median`/`count_ratio` 是单元聚合策略（走 `unitaggr` 字段，不是公式函数）；`has_event`/`event_count`/`opt_value` 是分档树条件专用，而分档树不进 v1 方案包。

### 8.3 四个公式字段、生效配对与作用域

| 字段 | 所在段 | 生效前提（不配对预检就拦） | 作用域 | 变量坐标系 |
|---|---|---|---|---|
| `scoreformula` | indicators[] | 指标有 ≥2 个计分值槽时**必填** | 指标级 | 五段式（8.4） |
| `scoreformula` | gitems[] | 可选；非空即覆盖同指标的指标库公式 | 指标级 | 五段式（8.4） |
| `formula` | groups[] | 必须同时 `childaggr="formula"`；共评组(4)走 ITEM，其余组走 CHILD | CHILD / ITEM | 8.5 |
| `formulaItem` | units[] | 必须同时 `itemagg="formula"` | ITEM | 8.6 |

配对纪律（与设计器保存闸同尺子）：

- 聚合方式不是 `formula` 时，公式字段必须留 `null`——配了也不会生效，预检直接报错；
- 聚合方式选了 `formula` 时，公式必填，空串/缺失同样报错；
- 不选公式模式时，`childaggr`/`itemagg` 沿用 `weighted_sum`/`avg`/`sum` 等普通聚合即可。

### 8.4 指标得分公式（indicators/gitems 的 scoreformula）

**变量形态是五段式**（`grp`/`unit`/`item` 是固定字面轴，原样照写，不要替换）：

```
{grp.unit.item.指标indkey.值槽valuekey}
```

- 第四段是指标 key、第五段是该指标的值槽 key，都必须在 indicators 段真实存在；坐标必须完整写在 `{}` 中，不要在花括号外裸写 `grp.unit.item...` 或 `grp['unit']...`，预检会拒；
- 数字型值槽还可挂属性（第六段），仅四种：`.targetval`（目标值）、`.baseval`（基线值）、`.stretchval`（挑战值）、`.unit`（单位），如 `{grp.unit.item.i_sales.value.targetval}`；
- 只能引用**非佐证的计分类型**值槽：数字型(3)、选项单选(11)；文本/长文本/日期/附件型只用于填写留痕，直接引用即拦。页面公式编辑器也不会列出这些不可用值（仅保留统一说明）。选项型取到的是该选项的档分（options[].score）；
- 标记为佐证值（`isassist="1"`）的值槽不参与算分，不能写进公式；
- **跨指标引用**：第四段可以写同组挂接的其他指标 key，但必须包内闭合（在 indicators 段有定义、且挂在同一个组）；指标之间不许循环引用（A 的公式引 B、B 又引 A，预检拦）；
- **自引合法**：用本指标自己的值槽算本指标的得分是常规用法（输入值算结果，不算循环）；
- 一个指标有 ≥2 个计分值槽却不给公式，预检按 R23 规则硬拦；只有 1 个计分值槽时公式可留空（系统直接取该值）；
- gitems 的挂接公式与指标库公式同文法；同组同指标上挂接公式非空时，**挂接公式生效、指标库公式被覆盖**。

### 8.5 组公式（groups[].formula）

先理清 `childaggr` 在不同组型上聚合的对象（同一个字段、两种下级）：

- 环评组(2)/共评组(4)的下级是**评价单元**，childaggr 聚合的是各单元的票分；
- 聚合组(1)/根组的下级是**子组**、引用组(3)的下级是**引用行**，childaggr 聚合的是子组/引用行的分。
- 选 `formula` 只是把"怎么聚合下级"交给 formula 文本表达，下级是谁不随聚合方式改变。

**CHILD 作用域**（聚合组 1 / 环评组 2 / 引用组 3，即默认情形）只能引用**直接下级**：

| 下级形态 | 可取坐标 | 含义 |
|---|---|---|
| 直接子组 | `{grp.子组grpkey.total}` | 子组定稿总分 |
| 直接子组 | `{grp.子组grpkey.maxscore}` / `.initscore` / `.weight` | 子组满分 / 初始分 / 权重（百分制，公式里自行 /100） |
| 环评组的评分单元 | `{grp.单元unitkey.total}` / `.weight` | 单元合计分 / 单元权重 |
| 引用组(3)的被引项目 | `{grp.被引项目prokey.total}` 等 | 配合 refLines 使用，无把握不要用 |
| 全局系数 | `{sheet.coef}` | 项目系数，免声明直接用 |

`total` 的量纲（重要，别和权重混淆）：`{grp.x.total}` 取的是该下级**自己的定稿得分**——已经走完加减分规则和 `[minscore, maxscore]` 钳制、四位小数取整，与该下级的 maxscore 同量纲（通常是百分制卷面分），**不是**乘过它在父级权重之后的绝对分。权重只在父级用 weighted_sum 之类普通聚合、或公式里显式取 `.weight` 时才参与；formula 模式下你不写 `.weight`，配置的权重就不进算式。

硬限制（全部预检拦）：不能引用本组自己（无自环）；不能跨层引用孙子组（跨层需求请调整分组结构）；不能引用纯收集组（子树里没有任何计分指标的环评组，结构上永远出不了分）。

**ITEM 作用域**：共评组(4)的组公式按票内公式处理，坐标体系同 8.6。

`{param.xxx}` 参数坐标需要组的 `paramjson` 先声明，而 paramjson 属第 9.1 节留空字段，**AI 不要使用 param 坐标**。

### 8.6 票内公式（units[].formulaItem；共评组 formula 同体系）

票内公式在「一张评价票内」合成各指标项的分，只能引用**本组挂接指标**，三种坐标：

| 坐标 | 含义 |
|---|---|
| `{ind.指标indkey}` | 该指标在本票内的得分（指标级公式/档分先算出的结果） |
| `{weight.指标indkey}` | 该挂接的权重（百分制，未配=0），用的时候自己 /100 |
| `{val.指标indkey.值槽valuekey}` | 该指标值槽的塌缩原始值（数字录入值或选项档分），只许引计分类型值槽；值槽缺值时整票按缺数处理 |

票内公式**不允许** `{grp.*}` 组级坐标（那是 8.5 的变量，预检拦）；同样支持 `{sheet.coef}`。

formula 模式的算分只认公式里**显式写出来的坐标**：不写 `{weight.指标key}`，挂接配置的 weight 就完全闲置、不会自动加权（自动加权只发生在 weighted_sum 等普通聚合模式）。需要权重就像示例 5 那样自己 `/100` 写进公式。

### 8.7 可过检示例集

以下示例均可直接通过开放校验；JSON 片段只演示相关字段，省略部分按第 7 节骨架补齐。

**示例 1｜达成率封顶 100 分 + 除零保护**（指标级，两个数字值槽：value=实际完成、target=目标值）

```json
{
  "indkey": "i_sales",
  "name": "销售额达成",
  "scoreformula": "if({grp.unit.item.i_sales.target} == 0, 0, if({grp.unit.item.i_sales.value} / {grp.unit.item.i_sales.target} > 1, 100, {grp.unit.item.i_sales.value} / {grp.unit.item.i_sales.target} * 100))",
  "values": [
    {"valuekey": "value", "name": "实际完成(万)", "valuetype": "3", "scale": 2, "unit": "万"},
    {"valuekey": "target", "name": "目标(万)", "valuetype": "3", "scale": 2, "unit": "万"}
  ]
}
```

**示例 2｜按得分率分档给分**（指标级，单数字值槽；注意 case_range 阈值严格递增、参数成对）

```json
{
  "indkey": "i_qcs",
  "name": "质检评分",
  "scoreformula": "case_range({grp.unit.item.i_qcs.value}, 0, 60, 60, 80, 80, 90, 90, 100, 100)",
  "values": [
    {"valuekey": "value", "name": "原始评分", "valuetype": "3", "minval": 0, "maxval": 100, "scale": 0}
  ]
}
```

**示例 3｜根组手写六四加权**（组公式，g002/g003 是 g001 的直接子组）

```json
{
  "grpkey": "g001",
  "parentGrpkey": "NONE",
  "grouptype": "1",
  "childaggr": "formula",
  "formula": "{grp.g002.total} * 0.6 + {grp.g003.total} * 0.4"
}
```

**示例 4｜票内两指标七三开**（单元公式，i_a/i_b 必须挂在该单元所属环评组下）

```json
{
  "grpkey": "g002",
  "unitkey": "u001",
  "evaltype": "1",
  "evalref": "NONE",
  "itemagg": "formula",
  "formulaItem": "{ind.i_a} * 0.7 + {ind.i_b} * 0.3"
}
```

**示例 5｜按挂接权重归一的票内公式**（权重百分制，先 /100）

```
({weight.i_a} / 100) * {ind.i_a} + ({weight.i_b} / 100) * {ind.i_b}
```

**示例 6｜否决标志压零**（票内公式；i_veto 是数字 0/1 标志值槽、i_main 是主指标，二者同组挂接）

```
if({val.i_veto.value} == 1, 0, {ind.i_main})
```

> **标志类指标的建模坑**：佐证值（isassist=1）不能写进公式，所以 0/1 否决标志只能做成普通计分值槽；而单计分值槽且指标无公式时，该指标的得分就是录入值本身（0 或 1）。这意味着该单元/组一旦从 formula 模式切回 weighted_sum 普通加权，这个 0/1 会被当成正常分数按权重计入总分。使用标志指标时请保持 formula 模式，或在导入后的设计器里确认聚合方式没有被改回普通加权。

### 8.8 预检对公式校什么、不校什么

**静态校验（validate 阶段，违规即 PKG_FORMULA_INVALID）**：括号/花括号配对与变量形态、函数白名单与 case_range 参数个数、Aviator 编译（坏算术直接拦）、五段式值槽存在性与类型、跨指标引用闭合与依赖环、组公式的直接下级/自环/纯收集限制、票内公式误用组坐标、公式与 `childaggr`/`itemagg` 的配对关系、多计分值槽必填公式（R23）。

**运行期才暴露、静态校不出来的**：case_range 用变量做阈值时的递增性（字面量阈值会校）、除零、引用变量缺值——前两者靠 `if` 保护，缺值属正常缺数语义；导入后请在设计器用试算功能验证一遍实际算分结果。

常见报错片段与修法（完整机器码对照在第 10 节）：

| 报错片段 | 修法 |
|---|---|
| 必须配置得分公式 | 指标有 ≥2 个计分值槽，补 scoreformula，或把不参与算分的值槽标 isassist=1 |
| 公式含未注册函数 | 只能用 8.2 的 7 个函数，蛇形小写 |
| 公式括号/花括号不配对、含无法识别的变量结构 | 检查括号配对；变量必须 `{小写点号坐标}` 形态且与运算符相邻 |
| 引用了当前指标不存在的值 / 不存在值槽 | 五段式第四、五段的 key 写错或没在 indicators 定义 |
| 覆盖公式引用了本组不存在的指标 | 跨指标只能引同组挂接且包内闭合的指标 |
| 指标得分公式存在循环引用 | 拆掉指标间的互引环（自引值槽不算环） |
| 公式不能引用本组 / 只能引用直接下级 / 为纯收集组 | 组公式只能引直接下级；纯收集组先挂计分指标或移除该变量 |
| 指标汇总公式不支持组级坐标 | formulaItem 里改用 ind./weight./val. 坐标 |
| 选了「公式」，公式表达式必填 | childaggr/itemagg=formula 时公式不能留空 |
| 配置了公式，但聚合方式不是「公式」，公式不会生效 | 删掉公式，或把聚合方式改成 formula |
| case_range 参数个数非法 | 除 x 外阈值与映射值成对出现，总数偶数且 ≥4 |

## 9. 导入后必须人工补配的内容（包内不带，属预期行为）

1. 考核范围（POSTSCOPE）：导入后默认全员，管理员重新圈定；
2. 360 评价人组候选人：raterGroups 导入为空壳；
3. 等次分段机构：gradejson 已重置为全体分段；
4. 面谈指定人：面谈模式已重置为不指定；
5. 被跳过的跨项目引用行、未登记事件规则：按预检警告在设计器中重建。

### 9.1 v1 不公开内部结构、AI 一律留空的字段

下列字段承载的规则依赖目标库环境或属于设计器高阶配置，本指南不公开其内部 JSON 结构；**AI 生成时一律给 `null`（数组类给 `[]`），导入后由管理员在设计器补配**。留空全部合法，预检不报错；臆造结构反而可能在设计器无法识别。

| 字段 | 位置 | 能表达但 v1 不落包的诉求 | 留空值 |
|---|---|---|---|
| targetjson | gitems | 指标目标值（如月度目标 100 万、超额封顶 150%） | null |
| mapjson | gitems | 选项档位到分数的映射（优秀=95、合格=80 等） | null |
| gradejson.grades | project | S/A/B/C 等次与强制分布（信封外壳照第 7 节给空 grades） | grades:[] |
| windjson | units | 评价时间窗（次月 1-5 日自评、6-10 日上级评等） | null |
| warnjson | project | 催办预警配置 | null |
| paramjson / refgroups | groups | 引用参数与引用组（配合 refLines 使用） | null |
| refLines / rules | 顶层数组 | 跨项目引用、事件驱动结果规则（依赖目标库目录，盲造会被跳过并警告） | [] |

其余样例中出现的枚举类小字段（`failsafe`、`pickmode`、`unitaggr`、`itemagg`、`childaggr`）直接沿用第 7 节样例值即可，语义微调在设计器完成，不要自行发明码值；`anonymous` 例外，其 1 匿名/0 实名语义已在 5.4 节列明，按是否需要匿名直接填。

## 10. 预检报错对照表（报错原文 → 成因 → 修法）

阻断问题（canImport=false，修完重新选文件预检）。机器码即响应 `errorCodes[]` 元素，与 `errors[]` 同序；同一机器码可能对应多条同类报错（粗粒度归并），具体出错对象看中文文案里的业务键。标「—」的是正式导入写入期才可能抛的异常，不进开放校验响应、无机器码。

| 机器码 | 报错原文（片段） | 成因 | 修法 |
|---|---|---|---|
| PKG_FILE_EMPTY | 上传文件为空 | 文件 0 字节 | 重新输出完整 JSON |
| PKG_JSON_MALFORMED | 方案包不是合法 JSON 文件 | JSON 语法错误（常见：内嵌 JSON 字符串没转义、多逗号、尾注释） | 用 JSON 解析器定位语法位置后修正 |
| PKG_ROOT_EMPTY | 方案包内容为空 | 根节点是 null | 输出第 2 节的完整对象 |
| PKG_MANIFEST_MISSING | 缺少 manifest 或 formatVersion，不是合法方案包 | 缺 manifest 段或其中无数字 formatVersion | 补 `manifest.formatVersion = 1` |
| PKG_VERSION_UNSUPPORTED | 方案包格式版本 vN 高于当前系统支持的 v1 | formatVersion 写了 >1 的值 | 改回 `1` |
| PKG_RAW_ID_LEAK | 方案包含未翻译的库内 ID，不符合纯模板格式，导入中止 | 主体段出现 32 位小写 hex 串 | 全文搜 `[0-9a-f]{32}`，把库 ID 全部换成业务键 |
| PKG_INTEGRITY_FINGERPRINT / PKG_INTEGRITY_COUNT | 完整性校验失败：指纹不一致… / X 段数量不一致… | 手滑输出了 manifest.integrity 且对不上 | 直接删除 integrity 字段，让系统走兼容包跳过 |
| PKG_PROJECT_MISSING | 缺少 project 段 | 没有 project 对象 | 按第 4 节补 project 段 |
| PKG_KEY_BLANK | 分组存在空 grpkey（同类：空 indkey/空 unitkey/空 valuekey/360 组空 name/挂接空 indkey） | 某行必填业务键为空 | 按文案点名的对象补符合命名规则的键 |
| PKG_GRPKEY_DANGLING | 分组「X」的父 grpkey 在包内不存在 | parentGrpkey 既不是 NONE 也找不到 | 改成已存在的 grpkey 或 NONE，并检查是否成环 |
| PKG_GRPKEY_DANGLING | 挂接引用了包内不存在的 grpkey:X | gitem 所属组未定义 | 在 groups 补该组或改挂到已有组 |
| PKG_GRPKEY_DANGLING | 单元引用了包内不存在的 grpkey:X | unit 所属组未定义 | 同上 |
| PKG_GRPKEY_DANGLING | 加减分规则作用域引用了包内不存在的 grpkey:X（同类：测试数据组行悬空） | vetojson.action.scope 或 testData 组行悬空 | 改成已存在的祖先 grpkey 或删除引用 |
| PKG_EVALTYPE_UNSUPPORTED | 单元「X」类型 Y 不是 v1 支持的 1/2/6 型 | evaltype 用了 3/4/5/7 或非法值 | 改成 1/2/6；3/4/5/7 型 v1 无法表达，需在设计器改造方案 |
| PKG_RATER_GROUP_DANGLING | 360 单元「X」引用的评价人组名在包内不存在 | evalref.raterGroupName 与 raterGroups 名字不一致 | 统一组名（大小写、空格完全一致）或补 raterGroups 行 |
| PKG_INDKEY_DANGLING | 单元「X」的可评指标/展示指标引用了包内不存在的 indkey:Y | ratablejson/showvaluejson 顶层键无对应挂接 | 在 gitems/indicators 补该指标，或从配置中删掉该键 |
| PKG_PROKEY_CONFLICT | 项目标识「X」在目标库已存在，请改用新标识 | prokey 撞库 | 在导入窗口直接填新标识即可，无需改文件；或改 manifest.sourceProkey 与 project.prokey 后重导 |
| —（写入期） | 项目key须为小写字母开头的小写字母/数字/下划线(2~64位):X / 撞保留词 | 窗口里的新项目标识不合规 | 换符合第 1 节铁律 6 的 key |
| —（写入期） | 挂接定位失败 grpkey=X indkey=Y | 正式写入时复合键找不到（预检结构闸理论上已拦） | 确认 gitems 中存在同 grpkey+indkey 行 |
| —（写入期） | 360 评价人组名无法定位:X / 共填/回显配置引用的指标在同组挂接中不存在:X/Y | 写入期二次映射失败 | 同对应预检规则修法 |
| PKG_GROUP_UNREACHABLE | 分组树存在无法定位父级的 grpkey:[…] | 父链断裂或成环 | 修 parentGrpkey 链，保证每个非根组都能递回到 NONE |
| PKG_CYCLETYPE_INVALID | 周期类型 cycletype="X" 不合法 | 周期码不在 0~5 白名单 | 按第 4 节码表改（月度="1"） |
| PKG_GROUPTYPE_INVALID | 分组「X」grouptype="Y" 不合法 | 组类型码不在 1~4 白名单 | 按第 5.1 节码表改（普通组 1、评分叶组 2） |
| PKG_KEY_FORMAT_INVALID | …key「X」不合规：须小写字母开头…且不撞保留词 | grpkey/unitkey/indkey/valuekey/prokey/sourceProkey 撞正则或保留词 | 按铁律 6 换名（如避开 count、grp 等保留词） |
| PKG_GRPKEY_DUPLICATE / PKG_UNITKEY_DUPLICATE / PKG_INDKEY_DUPLICATE / PKG_RATER_NAME_DUPLICATE | grpkey 包内重复 / unitkey 项目内重复 / indkey 包内重复 / 评价人组名项目内重复 | 唯一性范围见铁律 7 | 改名去重 |
| PKG_VALUEKEY_DUPLICATE | 指标「X」的值key在同一指标内重复 | 同一指标的值槽 valuekey 重名 | 值槽间改名（跨指标可都用 value） |
| PKG_GITEM_DUPLICATE | 挂接重复：grpkey=X indkey=Y | 同组内同一指标挂了两次 | 删掉重复挂接行 |
| PKG_INDKEY_DANGLING | 挂接引用了包内未在 indicators 段定义的 indkey:X | gitem 的指标没在 indicators 定义 | 在 indicators 补该指标（含值槽）或删挂接 |
| PKG_INDICATOR_NO_VALUES | 指标「X」缺少 values 值槽 | 指标没有值槽数组或为空 | 至少补 1 个值槽 |
| PKG_VALUETYPE_INVALID | 指标「X」值槽 valuetype="Y" 不合法 | 值类型码不在六码白名单 | 按第 5.7 节码表改（数字 3、选项单选 11，别把 2 长文本当选项） |
| PKG_OPTIONS_NOT_ALLOWED | 指标「X」非选项型值槽…不允许带 options | 只有 valuetype=11 能配选项 | 类型改 11 或删掉 options |
| PKG_OPTIONS_MISSING | 选项型值槽(valuetype=11)缺少 options / options 不是合法 JSON 数组 / 不能为空数组 | 选项型没给选项清单 | 按第 5.7 节示例补 `{label,value,score}` 数组 |
| PKG_OPTION_SHAPE_INVALID | 选项对象必须含 label/value/score 三个键（同类：options 元素必须是对象） | 选项对象键名猜错（如写成 name） | 改成 label/value/score 三键 |
| PKG_OPTION_VALUE_INVALID | 选项存值「X」不符合 opt_+8位小写字母数字形态 / 选项存值重复 | opt_ 形态错误或档内重码 | 重生成合规存值并去重 |
| PKG_FORMULA_INVALID | 指标「X」得分公式:… / 挂接「g/x」覆盖公式:… / 分组「X」公式:… / 单元「X」指标汇总公式:… | 公式语法错、用了未注册函数、变量坐标不存在或越作用域、跨指标成环、公式与 childaggr/itemagg 不配对、多计分值槽缺公式等（粗粒度一码，具体看文案） | 按第 8 章文法与 8.8 报错片段表修正公式后整包重提 |

警告（不阻断，导入按既定策略跳过/解绑，AI 应尽量消除；警告暂无机器码，按中文文案中的业务键处理）：

| 警告原文（片段） | 含义与处理 |
|---|---|
| 引用项目「X」在目标库不存在，对应引用行将跳过 | refLines/paramjson 的 refProkey 悬空；确认需要则导入后手工重建，否则删掉对应行 |
| 结果规则动作事件「X」未在目标库事件目录登记，该规则将跳过 | rules[].actiontype 目标库不认；不了解事件目录时 rules 给 `[]` |
| 指标「X」分类路径/战略目标路径「…」在目标库无唯一匹配，导入后不绑定 | itypePaths/targetPath 名称路径对不上；改路径或直接给 null/[] |
| 测试数据含源环境失效引用… | 仅系统导出包可能出现；AI 包不应有 testData 段，出现即删除该段 |

## 11. 生成前自检清单

- [ ] 单文件、UTF-8 无 BOM、根为对象、JSON 语法合法；
- [ ] manifest.formatVersion = 1；无 integrity、无 testData、无 diagnostics；
- [ ] 全文无独立 32 位小写 hex 串；
- [ ] 所有 key 符合长度/字符/保留词规则，grpkey、unitkey、indkey、组名无重复，指标内 valuekey 无重复；
- [ ] 枚举码全部取自白名单：cycletype（月度="1"）、grouptype（1/2/3/4）、valuetype（数字 3、选项 11，别误用 2 长文本）；
- [ ] 选项型 valuetype=11 必带 options 数组且元素为 `{label,value,score}`、存值符合 `opt_`+8 位形态；非选项型不带 options；
- [ ] evaltype 仅 1/2/6，6 型 evalref 组名与 raterGroups 完全一致；
- [ ] 所有 grpkey/indkey 引用包内闭合，父链回溯到 NONE 且无环；
- [ ] 内嵌 JSON 均为转义字符串，ratablejson/showvaluejson 键是 indkey；
- [ ] gitems 用到的 indkey（含 scoreformula 传递引用）全部在 indicators 定义且每条指标至少 1 个值槽；
- [ ] postscope=null、segmentOrgs=[]、interviewmode="0"；
- [ ] 不了解目标库环境时，refLines 与 rules 给 `[]`、targetPath=null、itypePaths=[]，第 9.1 节字段一律留空；
- [ ] 凡填了公式（scoreformula/formula/formulaItem）：函数只取 8.2 的 7 个、坐标符合 8.4~8.6 作用域、formula 配 childaggr=formula、formulaItem 配 itemagg=formula，多计分值槽指标已配 scoreformula。
