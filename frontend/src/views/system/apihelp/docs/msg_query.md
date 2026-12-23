# 用户消息查询（/api/v1/msg/query）

## 接口说明

该接口用于**系统消息（站内信）同步**场景。通过 Bearer Token 认证接口用户后，按时间范围 / 关键字 / 读状态 / 接收人等条件筛选用户消息列表，支持分页。

`readUserKey` 不传时返回符合其它条件的**全部消息（跨用户）**，主要用于系统集成场景下的全量增量同步；非空时仅返回收件人为指定 `loginname` 的消息。访问控制由 token + IP 白名单负责。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/msg/query` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| word | 否 | string | 关键字，对消息标题与内容做 like 模糊匹配；为空不限 |
| startTime | 否 | string | 起始发送时间，14 位 yyyyMMddHHmmss（包含），可空 |
| endTime | 否 | string | 结束发送时间，14 位 yyyyMMddHHmmss（包含），可空 |
| readUserKey | 否 | string | 接收人登录名；为空时不限定接收人（跨用户全量），非空时仅返回该 loginname 收件的消息 |
| readState | 否 | string | 读状态：0=未读，1=已读；为空不限 |
| page | 否 | int | 当前页，从 1 开始；不传或 ≤0 时按 1 处理 |
| pagesize | 否 | int | 每页数量；不传按 20 处理，最大 100 |

## 返回字段说明（每个消息项）

| 字段名 | 类型 | 说明 |
|---|---|---|
| id | string | 消息 id |
| title | string | 消息主题/标题 |
| content | string | 消息内容（可能含 html） |
| ctime | string | 发送时间，14 位 yyyyMMddHHmmss |
| readState | string | 读状态：0=未读，1=已读 |
| readUserKey | string | 接收人登录名 |
| readUserName | string | 接收人姓名（来自 LocalUser.name，用户不存在时为 null） |
| readUserNote | string | 接收人备注（来自 LocalUser.note，用户不存在时为 null） |

## 请求示例

```json
{
  "word": "审批",
  "startTime": "20240101000000",
  "endTime": "20241231235959",
  "readState": "0",
  "readUserKey": "zhangsan",
  "page": 1,
  "pagesize": 20
}
```

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "page": 1,
    "pageSize": 20,
    "totalSize": 1,
    "totalPage": 1,
    "data": [
      {
        "id": "msg-id-001",
        "title": "您有一条新的审批待处理",
        "content": "<p>请尽快前往工作台处理审批任务。</p>",
        "ctime": "20240612153000",
        "readState": "0",
        "readUserKey": "zhangsan",
        "readUserName": "张三",
        "readUserNote": "研发中心"
      }
    ]
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/msg/query \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "word": "审批",
    "startTime": "20240101000000",
    "endTime": "20241231235959",
    "readState": "0",
    "readUserKey": "zhangsan",
    "page": 1,
    "pagesize": 20
    }'
```

![用户消息查询示意](/images/apihelp/api_msg_query.png)

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（服务端不强制用户类型，最佳实践仍为专用“接口用户”账号）。
- 所有时间字段统一格式：**14 位 `yyyyMMddHHmmss`**，闭区间，可单端或两端为空。
- `word` 对消息**标题与内容**做 like 模糊匹配（任一命中即返回）。
- `readState` 仅支持 `0`（未读）/ `1`（已读）；为空或不传则不限。
- `readUserKey` 为空时返回**跨用户**的全量消息，非空时仅返回该 loginname 收件的消息。
- `page` 不传或 ≤0 时按 1 处理；`pagesize` 不传或 ≤0 时按 **20** 处理（无 <5 兜底，传 1–4 会原样生效），大于 **100** 时截断为 100。
- 返回结果按消息发送时间（`ctime`）**倒序**排列。
- 不走缓存，每次返回数据库的最新数据，适合做增量同步。
