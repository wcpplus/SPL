# 绩效数据推送（/api/v1/perf/values/push）

## 接口说明

用于**外部系统把客观指标数据推入绩效数据池**（如 CRM 回款、考勤、合规结果）。推送前须先在「数据注册」页登记注册行，并复制其**注册Key（regKey，形态如 `P-i011-value`）**——这是注册行对外唯一且不可变的定位标识，服务端按注册快照做精度、区间、选项与推送窗口校验。逐行隔离：单行失败不影响同批其他行。

> **接入指引（regKey 与机构 ID 均可自助取得）**：
> 1. 合法 regKey 可调 `POST /api/v1/perf/registers/query` 自助查询（仅返回当前账号白名单内的启用注册行，含区间/精度/选项/窗口约束），也可仍由管理员在网页端「数据注册」页复制后线下提供；请勿臆造 regKey（`P-` 前缀形态不保证可用）；
> 2. `subjectKey` 的机构主体要填系统内部**机构 ID**，可调 `POST /api/v1/org/query` 用机构 code 自助换取（详见机构查询篇）；人的主体（登录名）不受影响。

批次号 `batchId` 是幂等锚点：同号同请求体重放原样返回首次结果、不重复写库；同号不同请求体判 `BATCH_CONFLICT`。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/perf/values/push` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取，接口账号须配 IP 白名单） |

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| batchId | 是 | string | 调用方批次号，≤64 字符，幂等锚点：同号同体重放、同号异体冲突 |
| items | 是 | array | 数据行数组，1~500 个元素 |

### items 元素字段

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| lineNo | 否 | int | 批次内行号，省略时按数组序从 1 编号 |
| regKey | 是 | string | 注册 key（注册行 REGKEY，如 P-i011-value），单字段定位 |
| subjectKey | 否 | string | 主体键：人=登录名，机构=机构 ID；公司型留空（服务端补 NONE） |
| occurDate | 是 | string | 业务发生日，8 位 yyyyMMdd，须为合法日历日 |
| value | 是 | string | 值（数字字符串或选项 value），按注册行类型校验 |

## 响应三态与错误码

> `code=1` 全部成功；`code=2` 部分成功或全部行失败（明细在 `data.errors[]`，含行号/错误码/中文文案）；`code=0` 请求级失败（整单退回，无 errors[]，机器码在 `data.errorCode`）。

### 请求级错误码（5 个，仅出现在 code=0）

| 错误码 | 含义 |
|---|---|
| AUTH_FAILED | 令牌缺失/失效或接口账号不存在 |
| IP_DENIED | 来源 IP 不在账号白名单 |
| RATE_LIMITED | 命中 perf_push 频控 |
| BATCH_CONFLICT | batchId 已存在但请求体与首次不一致 |
| BATCH_LIMIT | 单批超过 500 行上限 |

### 行级错误码（9 个，仅出现在 code=2 的 errors[]）

| 错误码 | 含义 |
|---|---|
| REGISTER_NOT_FOUND | regKey 未注册/已删除/不在范围（含主体键缺失等） |
| REGISTER_DISABLED | 注册行存在但已停用 |
| ACCOUNT_NOT_ALLOWED | 接口账号不在该注册行白名单 |
| OCCURDATE_OUT_OF_WINDOW | 业务日期非法或超出推送窗口 |
| VALUE_TYPE_UNSUPPORTED | 不支持推送的值类型/数字无法解析 |
| VALUE_OUT_OF_RANGE | 数值超出注册区间 MINVAL/MAXVAL |
| VALUE_SCALE | 小数位超出注册精度 SCALE |
| OPTION_NOT_FOUND | 选项值不在注册选项清单内 |
| DUPLICATE_LINE | 批次内行号重复 |

## 请求示例

```json
{
  "batchId": "crm-20261116-001",
  "items": [
    {
      "lineNo": 1,
      "regKey": "P-crm_amount-amount",
      "subjectKey": "zhangsan",
      "occurDate": "20261115",
      "value": "50"
    },
    {
      "lineNo": 2,
      "regKey": "P-crm_amount-amount",
      "subjectKey": "lisi",
      "occurDate": "20261115",
      "value": "80"
    }
  ]
}
```

## 成功响应示例（全部成功 code=1）

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "batchId": "crm-20261116-001",
    "total": 2,
    "success": 2,
    "fail": 0,
    "replayed": false,
    "errors": []
  },
  "version": "farm2"
}
```

### data 字段说明

| 字段名 | 类型 | 说明 |
|---|---|---|
| batchId | string | 回显本次批次号 |
| total | int | 本批总行数 |
| success | int | 成功落库行数 |
| fail | int | 失败行数 |
| replayed | boolean | 是否幂等重放（同号同体再次提交返回首单结果时为 true，不重复写库） |
| errors | array | 行级错误明细，全成功时为空数组；元素含 lineNo/errorCode/errorMessage |

> 空 batchId、空 items、batchId 超过 64 字符等**请求体形状问题**在入口抛 IllegalArgumentException，返回 code=0 且只有 msg 中文文案、**不带 data.errorCode**（与上表 5 个请求级错误码的形态不同；长度闸与库表 varchar(64) 对齐，避免超长批次号落到数据库才报通用错误）。

## 成功响应示例（部分失败 code=2）

```json
{
  "code": 2,
  "msg": "警告",
  "data": {
    "batchId": "crm-20261116-001",
    "total": 2,
    "success": 1,
    "fail": 1,
    "replayed": false,
    "errors": [
      {
        "lineNo": 2,
        "errorCode": "VALUE_OUT_OF_RANGE",
        "errorMessage": "数值超出注册区间"
      }
    ]
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/perf/values/push \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "batchId": "crm-20261116-001",
    "items": [
      {"lineNo": 1, "regKey": "P-crm_amount-amount", "subjectKey": "zhangsan",
       "occurDate": "20261115", "value": "50"},
      {"lineNo": 2, "regKey": "P-crm_amount-amount", "subjectKey": "lisi",
       "occurDate": "20261115", "value": "80"}
    ]
    }'
```

## 注意事项

- 调用者持有效令牌且来源 IP 在账号白名单内（白名单留空=不限制）；服务账号最佳实践为“接口用户”（userType=9）。
- 定位只认 `regKey`（可在网页端数据注册列表一键复制，或调 `/perf/registers/query` 自助查询本账号可用清单），无需传主体类型/指标 key/值 key 三元组，主体类型由注册行决定。
- 单批 `items` 最多 **500 行**，超出整单返回 `BATCH_LIMIT`。
- `lineNo` 可省，省略时按数组顺序从 1 编号；它是幂等键（来源+批次号+行号）的一部分。
- `subjectKey`：人填登录名、机构填机构 ID；公司型注册行**留空**，服务端自动补哨兵 `NONE`（查询同一公司型数据时则需显式传 `NONE`，见查询篇，两端填法不同需注意）。
- `value` 一律用字符串传：数字型服务端按注册快照解析、按 SCALE 四舍五入并校验 MINVAL/MAXVAL；选项型须在注册选项清单内。
- `occurDate` 为 8 位 `yyyyMMdd` 合法日历日；注册行配置推送窗口时，业务日期与当天相差超过窗口天数会被拒。
- 注册行 `allowedUsers` 非空时，当前接口账号必须在白名单内，否则逐行返回 `ACCOUNT_NOT_ALLOWED`。
- **batchId 长期保留**：批次号与请求体哈希持久化在批次台账表中，没有过期时间或定时清理，同号冲突/重放判断长期有效，请用带日期与业务前缀的稳定命名（如 `crm-20261207-001`），不要复用历史批次号。
- 推送受 `perf_push` 频控场景约束（默认 60 批/分/账号；总开关由运维侧控制，关闭期不生效）。
- 错误响应不含 token、IP 与异常原文，可直接透传给调用方。
