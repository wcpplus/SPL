# 数据注册行查询（/api/v1/perf/registers/query）

## 接口说明

供外部系统**自助取得本接口账号可用的注册 Key（regKey）清单与合规推送约束**，解决以往 regKey 只能由管理员网页端复制后线下提供的对接断点。拿到本接口返回的 regKey 后，可直接用于[绩效数据推送](perf_push.md)与[绩效数据查询](perf_query.md)，无需再线下传递。

纯只读接口：**不写库、不创建任何数据**。

**可见性口径（与推送校验同源）**：

- 只返回**启用态（STATE=1）**的注册行，已停用、已删除的行不出现；
- 只返回当前接口账号**有权使用**的行：注册行白名单为空（任意账号可用）或白名单包含当前账号时才返回；白名单专属其他账号的行**连存在性都不外露**，与推送时 `ACCOUNT_NOT_ALLOWED` 的判定同一套逻辑；
- 因此不同接口账号调本接口，看到的清单可能不同，这是预期行为不是数据缺失。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/perf/registers/query` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取，接口账号须配 IP 白名单） |
| 请求体 | 可整体省略（空体=无条件分页返回全部可见注册行） |

## 请求参数（Body，全部可选）

| 参数名 | 类型 | 说明 |
|---|---|---|
| regName | string | 注册名称模糊匹配（包含即命中），自动去首尾空白 |
| subjectType | string | 主体类型精确过滤：`1` 人、`2` 机构、`3` 公司 |
| page | int | 页码，从 1 开始，默认 1；传 0 或负数兜底为 1 |
| pageSize | int | 每页条数，默认 20，上限 500（超出截断为 500） |

## 返回结构（data：DataResult 分页信封）

| 字段名 | 类型 | 说明 |
|---|---|---|
| totalSize | int | 满足条件的可见注册行总数 |
| totalPage | int | 总页数 |
| page | int | 当前页码 |
| pageSize | int | 当前每页条数 |
| data | array | 注册行视图数组，元素字段见下表 |

### data[] 元素字段（camelCase）

> 注意本接口元素字段为驼峰风格，与[绩效数据查询](perf_query.md)池行的大写下划线列名不同。

| 字段名 | 类型 | 说明 |
|---|---|---|
| regKey | string | 对外注册 key（如 `P-i011-value`），推送/池查询的单字段定位锚点 |
| regName | string | 注册名称（如“CRM 回款金额”） |
| subjectType | string | 主体类型：`1` 人、`2` 机构、`3` 公司 |
| valueType | string | 值类型：`3` 数字、`11` 选项单选 |
| indKey | string | 指标业务键 |
| valueKey | string | 值槽业务键 |
| scale | int/null | 小数位约束（0~6），null 表示按默认 2 位处理 |
| minVal | number/null | 数值区间下限，null=不限 |
| maxVal | number/null | 数值区间上限，null=不限 |
| pushWindowDays | int/null | 允许提前推送的窗口天数，null=不限窗口 |
| options | array | 选项型注册行的合法选项清单，数字型为空数组 `[]`；元素含 `label`（显示名）、`value`（存值，`opt_` 前缀）、`score`（默认档分，可空） |

响应刻意**不包含**库内 32 位 ID、接口账号白名单、事件通道绑定等内部治理字段。

## 请求示例

```json
{
  "regName": "CRM",
  "subjectType": "1",
  "page": 1,
  "pageSize": 20
}
```

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "totalSize": 1,
    "totalPage": 1,
    "page": 1,
    "pageSize": 20,
    "data": [
      {
        "regKey": "P-crm_amount-amount",
        "regName": "CRM回款金额",
        "subjectType": "1",
        "valueType": "3",
        "indKey": "crm_amount",
        "valueKey": "amount",
        "scale": 2,
        "minVal": 0,
        "maxVal": 1000000,
        "pushWindowDays": 7,
        "options": []
      }
    ]
  },
  "version": "farm2"
}
```

选项型注册行的 `options` 形态：

```json
[
  {"label": "优秀", "value": "opt_abcd1234", "score": 90},
  {"label": "合格", "value": "opt_efgh5678", "score": 70}
]
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/perf/registers/query \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{"regName":"CRM","page":1,"pageSize":20}'
```

## 注意事项

- 本接口只解决“**我这个账号能推哪些 regKey、约束是什么**”；停用行与他账号专属行不返回，如需新增注册行或调整白名单，仍由管理员在网页端「数据注册」页操作。
- 注册行是治理配置数据，总量通常为几十到几百行；集成方建议初始化时全量拉取一次在本地建缓存，后续按 `regName` 条件增量核对即可，不要高频轮询。
- 返回的 `scale`/`minVal`/`maxVal`/`options`/`pushWindowDays` 与推送服务端校验口径完全同源（同一份注册快照），按这些约束构造的推送值可一次通过 `VALUE_OUT_OF_RANGE`、`VALUE_SCALE`、`OPTION_NOT_FOUND`、`OCCURDATE_OUT_OF_WINDOW` 等校验。
- 鉴权失败返回 `code=0` 安全信封，`data.errorCode` 为 `AUTH_FAILED`（令牌缺失/失效）或 `IP_DENIED`（来源 IP 不在白名单）；错误文案不含 token、IP 与异常原文。
