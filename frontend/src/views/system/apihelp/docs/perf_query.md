# 绩效数据查询（/api/v1/perf/values/query）

## 接口说明

供外部系统**按注册Key 回查已入池的客观数据**。`regKey` 必填（注册行唯一标识，形态 P-i011-value，在数据注册列表可复制），不提供全表扫描；仅返回有效行（作废行不对外暴露），默认按接收时间倒序分页。接口账号同样受注册行 `allowedUsers` 白名单约束。

> **regKey 与机构 ID 自助取得**：合法 regKey 可调 `POST /api/v1/perf/registers/query` 查询本账号可用清单（详见[数据注册行查询](perf_register_query.md)）；机构主体的 subjectKey 需内部机构 ID，可调 `POST /api/v1/org/query` 用机构 code 换取。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/perf/values/query` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| regKey | 是 | string | 注册 key（注册行 REGKEY，如 P-i011-value），单字段定位，禁止全表扫 |
| subjectKey | 否 | string | 主体键：登录名/机构 ID；公司型传 NONE；不传=不限主体 |
| beginDate | 否 | string | 发生日区间起（含），8 位 yyyyMMdd |
| endDate | 否 | string | 发生日区间止（含），8 位 yyyyMMdd |
| page | 否 | int | 页码，从 1 开始，默认 1 |
| pageSize | 否 | int | 每页条数，默认 20，上限 500 |

## 返回字段说明（data.data 每个池行）

| 字段名 | 类型 | 说明 |
|---|---|---|
| ID | string | 池行 ID |
| REGISTERID | string | 所属数据注册行 ID |
| SUBJECTTYPE | string | 主体类型，枚举见下方说明 |
| SUBJECTKEY | string | 主体键（公司型为 NONE） |
| INDKEY | string | 指标 key 冗余 |
| VALUEKEY | string | 指标值 key 冗余 |
| OCCURDATE | string | 业务发生日 yyyyMMdd |
| NUMVAL | decimal | 数字值（数字型注册行），库型 decimal(18,6)，序列化通常带 6 位小数（如 50.000000） |
| OPTVAL | string | 选项原始值（选项型注册行） |
| SOURCE | string | 来源：1 HTTP 推送 / 2 Excel 导入 / 3 事件 / 4 手工录入（开放接口推送行恒为 1） |
| BATCHID | string | 接收批次号（幂等溯源） |
| LINENO | int | 批次内行号 |
| RECEIVETIME | string | 接收时间 14 位 yyyyMMddHHmmss |
| CTIME | string | 审计列：创建时间 14 位 |
| ETIME | string | 审计列：编辑时间 14 位 |
| CUSERKEY | string | 审计列：创建者 key |
| EUSERKEY | string | 审计列：最后编辑者 key |
| STATE | string | 审计列：行状态，1=有效（本接口只返回有效行） |

> 本接口字段名为大写下划线风格（直接映射库表列名），与其他接口的 camelCase 不同，属既有约定，对接时请按本表原名取值。

### SUBJECTTYPE 主体类型枚举

| 值 | 含义 | SUBJECTKEY 口径 |
|---|---|---|
| 1 | 人（PERSON） | 登录名 loginname |
| 2 | 机构（ORG） | 系统内部机构 ID（非机构 code，可经 `/org/query` 用 code 换取） |
| 3 | 公司（COMPANY） | 恒为哨兵 `NONE` |

接口直接返回库表原始码值，不做码值到中文的翻译。

## 请求示例

```json
{
  "regKey": "P-crm_amount-amount",
  "subjectKey": "zhangsan",
  "beginDate": "20261101",
  "endDate": "20261130",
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
        "ID": "01a1e3fc9c177254981c09b952349d3b",
        "REGISTERID": "01a1e393a37271b7b5431ba33a9d8f5e",
        "SUBJECTTYPE": "1",
        "SUBJECTKEY": "zhangsan",
        "INDKEY": "crm_amount",
        "VALUEKEY": "amount",
        "OCCURDATE": "20261115",
        "NUMVAL": 50.000000,
        "OPTVAL": null,
        "SOURCE": "1",
        "BATCHID": "crm-20261116-001",
        "LINENO": 1,
        "RECEIVETIME": "20261116185225"
      }
    ]
  },
  "version": "farm2"
}
```

> 上例为节省篇幅只展示主要列，实际每个池行还带字段表中的 `CTIME`/`ETIME`/`CUSERKEY`/`EUSERKEY`/`STATE` 五个审计列，解析时请按字段名按需取用、容忍新增列。

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/perf/values/query \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "regKey": "P-crm_amount-amount",
    "subjectKey": "zhangsan",
    "beginDate": "20261101",
    "endDate": "20261130",
    "page": 1,
    "pageSize": 20
    }'
```

## 注意事项

- `regKey` 必填且须能定位到启用注册行，否则返回业务失败；无需传主体类型/指标 key 三元组。
- 仅返回 `STATE=1` 的有效行；作废行（软删）不暴露，其留痕在系统内部审计与批次日志。
- `subjectKey` 可选：公司型注册行传 `NONE`（推送时同一公司型是留空由服务端补 `NONE`，两端填法不同）；不传则返回该注册行下全部主体的数据。
- 日期区间按 `OCCURDATE`（业务发生日）过滤，8 位 `yyyyMMdd`，闭区间，可单端或两端为空。
- `page` 不传按 1 处理；`pageSize` 不传按 20，上限 500。注意本接口没有“<5 兜底为 20”的规则，传 1–4 会原样生效（仅传 0 或负数时被底层兜为 1）。
- 数字值在 `NUMVAL`、选项值在 `OPTVAL`，按注册行值类型二选一落列。
