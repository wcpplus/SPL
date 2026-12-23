# 考核方案包校验（/api/v1/perf/package/validate）

## 接口说明

供外部 AI/系统在正式导入前**自验考核方案包 JSON**。请求体直接放完整方案包（与系统「导入考核方案」窗口接受的 v1 包格式完全一致，无需 multipart 文件包装），服务端跑与导入预检**完全相同的校验链**：格式版本闸、32 位库内 ID 零泄漏闸、结构自洽（分组/挂接/单元/指标闭合、父链无环、公式语言静态校验——scoreformula/formula/formulaItem 的文法、函数白名单、坐标作用域与聚合方式配对，违规统一归 PKG_FORMULA_INVALID，公式写法见《AI 格式说明书》第 8 章）、形态合规（key 正则与保留词、唯一性、cycletype/grouptype/valuetype 枚举白名单、选项型 options 结构）、完整性指纹（无指纹包自动跳过）、项目标识冲突、悬空引用与未登记事件探测。

纯只读接口：**不创建任何项目、不写库**。AI 可按「下载格式说明书 → 生成 → 校验 → 按 errors 修正 → 再校验」循环调用，直到 canImport=true 再交给用户在界面导入。

## 前置：获取完整包格式说明书

本页只给顶层段概览和最小样例，**逐字段定义、全部枚举取值、业务键规则与完整样例在《AI 考核方案包格式说明书》（perf-package-v1-guide.md）中**。该说明书与系统导入窗口同源，可凭令牌直接下载，无需登录网页端：

```bash
curl -X GET http://your-api.com/farm2/api/v1/perf/package/guide \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -O -J
```

| 项 | 值 |
|---|---|
| 方法 | GET |
| 路径 | `/api/v1/perf/package/guide` |
| 认证 | `Authorization: Bearer <accessToken>`（同校验接口，含 IP 白名单） |
| 响应 | 成功为 `text/markdown;charset=UTF-8` 文件流（带 Content-Disposition 附件头）；鉴权/IP/内部异常时不返回文件，而是 code=0 的 JSON 信封，`data.errorCode` 取 AUTH_FAILED/IP_DENIED/INTERNAL_ERROR，文案不含 token、IP 与异常原文 |

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/perf/package/validate` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取，接口账号须配 IP 白名单） |

## 请求参数（Body）

Body 不是普通参数对象，**而是完整方案包本身**。顶层固定段如下，每个段的逐字段定义以《AI 格式说明书》为准：

| 顶层段 | 必填 | 说明 |
|---|---|---|
| manifest | 是 | 包元信息，formatVersion 必须为数字 1，含 sourceProkey/sourceName |
| project | 是 | 项目主参数（周期、等次、确认/公示/申诉天数等），纯模板口径 |
| groups | 是 | 考核分组树，grpkey 包内唯一，根组 parentGrpkey=NONE |
| raterGroups | 否 | 360 评价人组（空壳，无候选人），有 6 型单元时必填 |
| gitems | 是 | 指标挂接（grpkey+indkey 复合定位） |
| units | 是 | 评价单元，evaltype 仅 1/2/6，6 型 evalref 按组名锚定 raterGroups |
| refLines | 否 | 跨项目引用行，悬空 refProkey 导入时跳过并警告 |
| rules | 否 | 结果规则，actiontype 未在目标库登记则跳过并警告 |
| indicators | 是 | 指标库条目（含值槽 values），挂接引用的 indkey 必须在此定义 |
| testData | 否 | 试算测试数据，AI 包约定不输出 |
| diagnostics | 否 | 导出器自用诊断段，导入端不读取 |

## 返回字段说明（data）

| 字段名 | 类型 | 说明 |
|---|---|---|
| canImport | boolean | false=存在硬错误，不可导入；修正后重新提交即可 |
| errors | string[] | 阻断问题中文清单，文案精确到 grpkey/unitkey/indkey，可直接据此定位修正 |
| errorCodes | string[] | 阻断问题稳定机器码清单，与 errors 等长同序、按下标一一对应；`PKG_` 前缀，只增不改不删，完整码表与修法见《AI 格式说明书》第 10 节，自动修包应优先按码匹配 |
| warnings | string[] | 可恢复警告（不阻断，导入时按既定策略跳过/解绑，暂无机器码） |
| formatVersion | int | 包格式版本，当前支持 v1 |
| sourceProkey | string | 包内项目标识 |
| sourceName | string | 包内项目名称 |
| prokeyConflict | boolean | 项目标识与目标库冲突标志（errors 同时给中文说明） |
| summary | object | 将创建内容的计数摘要，字段见下表 |

### data.summary 摘要字段（全部为整数）

| 字段名 | 说明 |
|---|---|
| groups | 分组数 |
| raterGroups | 360 评价人组数 |
| gitems | 指标挂接数 |
| units | 评价单元数 |
| refLines | 引用项目行数 |
| rules | 结果规则数 |
| indicatorsNew | 目标库不存在、将新建的指标数 |
| indicatorsReused | 目标库已存在、将复用不覆盖的指标数 |
| skippedRefs | 预计跳过的悬空引用行数 |
| skippedRules | 预计跳过的未登记事件规则数 |
| testDataSets | 包内试算测试数据套数（AI 包通常为 0） |

## 请求级错误码（code=0 时 data.errorCode，共 4 个）

| 错误码 | 含义 |
|---|---|
| AUTH_FAILED | 令牌缺失/失效或接口账号不存在 |
| IP_DENIED | 来源 IP 不在该接口账号白名单内 |
| EMPTY_BODY | 请求体为空或不是可读取的 JSON 请求体 |
| INTERNAL_ERROR | 未预期的服务端异常（细节只记服务端日志，响应不泄露） |

> 方案包本身的问题（坏 JSON、结构不闭合、标识冲突等）**不是请求级失败**：HTTP 调用仍返回 code=1，结论在 `data.canImport=false` 与 `data.errors[]` 中。

## 请求示例（最小方案包）

> 样例 `cycletype="2"` 是季度码，仅作形状示范；月度考核填 `"1"`，全部枚举码表见《AI 格式说明书》第 4/5 节。

```json
{
  "manifest": {
    "formatVersion": 1,
    "sourceProkey": "pro_demo_ai",
    "sourceName": "AI 生成示例方案"
  },
  "project": {
    "prokey": "pro_demo_ai",
    "name": "AI 生成示例方案",
    "postscope": null,
    "cycletype": "2",
    "nograde": "1",
    "gradejson": "{\"distScope\":\"1\",\"segmentOrgs\":[],\"grades\":[]}",
    "interviewmode": "0"
  },
  "groups": [
    {
      "grpkey": "g001",
      "parentGrpkey": "NONE",
      "name": "总分组",
      "grouptype": "1",
      "sortcode": 1
    }
  ],
  "raterGroups": [],
  "gitems": [
    {
      "grpkey": "g001",
      "indkey": "i_demo_service",
      "veto": "0",
      "sortcode": 1
    }
  ],
  "units": [
    {
      "grpkey": "g001",
      "unitkey": "u001",
      "name": "本人评价",
      "evaltype": "1",
      "evalref": "NONE",
      "sortcode": 1
    }
  ],
  "refLines": [],
  "rules": [],
  "indicators": [
    {
      "indkey": "i_demo_service",
      "name": "服务态度",
      "targetPath": null,
      "itypePaths": [],
      "values": [
        {
          "valuekey": "v_score",
          "name": "得分",
          "valuetype": "3",
          "sortcode": 1
        }
      ]
    }
  ]
}
```

## 成功响应示例（方案包有阻断问题，canImport=false）

> 下例是**另一个故意构造的坏包**（含 u002/g999 等问题标识，summary 计数也对应那个包），不是上面最小样例的响应，仅用于展示错误返回形态。`errorCodes` 与 `errors` 等长同序：机器码管"是什么问题、怎么修"（码表见《AI 格式说明书》第 10 节），中文文案里的 grpkey/unitkey/indkey 管"改哪个对象"。

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "canImport": false,
    "errors": [
      "单元「u002」类型 7 不是 v1 支持的 1/2/6 型",
      "挂接引用了包内不存在的 grpkey:g999"
    ],
    "errorCodes": [
      "PKG_EVALTYPE_UNSUPPORTED",
      "PKG_GRPKEY_DANGLING"
    ],
    "warnings": [
      "引用项目「other_pro」在目标库不存在，对应引用行将跳过"
    ],
    "formatVersion": 1,
    "sourceProkey": "pro_demo_ai",
    "sourceName": "AI 生成示例方案",
    "prokeyConflict": false,
    "summary": {
      "groups": 2,
      "raterGroups": 0,
      "gitems": 3,
      "units": 2,
      "refLines": 1,
      "rules": 0,
      "indicatorsReused": 0,
      "indicatorsNew": 3,
      "skippedRefs": 1,
      "skippedRules": 0,
      "testDataSets": 0
    }
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/perf/package/validate \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    --data-binary @pro_demo_ai-20261207.json
```

## 注意事项

- 外层 `code=1` 只代表校验调用成功，**能否导入必须看 `data.canImport`**；为 false 时按 `errors[]` 逐条修正后重新提交，自动处理优先匹配同序 `errorCodes[]` 中的稳定机器码（不要依赖中文文案整句匹配）。
- 方案包内禁止出现 32 位库内 ID，只许使用 grpkey/unitkey/indkey/valuekey/prokey/360 组名等业务键；评价单元仅支持 1 本人 / 2 直属上级 / 6-360 组三型。
- AI 生成的包不要输出 `manifest.integrity` 与 `testData` 段：无指纹包自动跳过指纹校验，测试数据段本接口不负责生成。
- `prokeyConflict=true` 表示项目标识在目标库已存在：界面导入时可直接改新标识，无需改包；API 场景请更换 manifest.sourceProkey 后再校验。
- warnings 不阻断导入（悬空引用行、未登记事件规则会在导入时跳过），但 AI 应尽量消除。
