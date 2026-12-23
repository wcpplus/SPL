# 机构查询（/api/v1/org/query）

## 接口说明

供外部系统**按机构编码（code）查询系统内部机构 ID，或分页拉取全量机构清单**，解决纯 API 集成方无法自助取得机构 ID 的对接断点：[绩效数据推送](perf_push.md)的机构主体 `subjectKey` 需要填系统内部机构 ID，而[机构同步](sycn_org.md)只收发机构 code，本接口补齐 code→ID 的映射通路。

纯只读接口，不写库、不影响同步数据。

**口径说明**：

- **全局可查**：不按接口账号隔离，任何有效令牌都能查询全部机构（机构为系统基础主数据）；
- 逻辑删除（STATE=9）的机构不返回；停用（STATE=0）的机构保留返回并回显状态，由调用方自行判断是否可用；
- 传 `code` 为精确匹配；同一 code 在库中存在多行时（不同接口账号分别同步过相同编码会产生此情况），**命中行全部返回**，不做随机取一，调用方应按数组处理；
- 不传 `code` 则分页返回全量机构，适合初始化时一次性自建 code→ID 映射表。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/org/query` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取，接口账号须配 IP 白名单） |
| 请求体 | 可整体省略（空体=全量分页） |

## 请求参数（Body，全部可选）

| 参数名 | 类型 | 说明 |
|---|---|---|
| code | string | 机构编码精确匹配，自动去首尾空白；不传=全量分页 |
| page | int | 页码，从 1 开始，默认 1；传 0 或负数兜底为 1 |
| pagesize | int | 每页条数，默认 20，上限 200（超出截断为 200）。注意本接口是小写 `pagesize`，与绩效域的驼峰 `pageSize` 不同 |

## 返回结构（data：DataResult 分页信封）

| 字段名 | 类型 | 说明 |
|---|---|---|
| totalSize | int | 命中总数 |
| totalPage | int | 总页数 |
| page | int | 当前页码 |
| pageSize | int | 当前每页条数 |
| data | array | 机构视图数组，元素字段见下表 |

### data[] 元素字段

| 字段名 | 类型 | 说明 |
|---|---|---|
| id | string | 机构内部 ID（机构主体绩效推送的 `subjectKey` 即填此值） |
| code | string | 机构编码（与 `/org/sync` 收发的 code 同源） |
| name | string | 机构名称 |
| state | string | 状态：`1` 启用、`0` 停用（`9` 逻辑删除不返回） |
| parentId | string | 父机构 ID，根机构为 `NONE` |
| source | string/null | 数据来源：`LOCAL`/`WECOM`/`DINGTALK`/`FEISHU`，历史数据可能为 null |
| sortcode | int | 同层级位次 |

响应已剔除内部树路径串（treecode）、审计账号与备注等内部字段。

## 请求示例

按 code 精确查：

```json
{
  "code": "TECH"
}
```

全量分页拉取：

```json
{
  "page": 1,
  "pagesize": 200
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
        "id": "8f3c2a1b9d4e4f60a5b7c8d9e0f1a2b3",
        "code": "TECH",
        "name": "技术研发中心",
        "state": "1",
        "parentId": "NONE",
        "source": "WECOM",
        "sortcode": 2
      }
    ]
  },
  "version": "farm2"
}
```

查无命中时不是错误，返回成功信封加空数组：

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "totalSize": 0,
    "totalPage": 0,
    "page": 1,
    "pageSize": 20,
    "data": []
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/org/query \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{"code":"TECH"}'
```

## 注意事项

- 本接口仅做查询，不会像 `/org/sync` 那样创建、修改或清理机构；写操作仍走同步接口。
- 机构数据量通常不大，建议初始化时全量拉取一次在本地缓存映射，之后用 `code` 精确查核对新增机构，不要高频全量轮询。
- 若 `code` 查询返回多条，说明多个接口账号曾同步过相同编码的机构，请结合 `name`/`source`/`parentId` 人工确认目标行，不要默认取数组第一条。
- 鉴权失败或服务端异常返回 `code=0` 安全信封，`data.errorCode` 给稳定机器码（`IP_DENIED` 来源 IP 不在白名单、`AUTH_FAILED` 令牌缺失或失效、`INTERNAL_ERROR` 服务端异常），错误文案不含 token、IP 与异常原文。
