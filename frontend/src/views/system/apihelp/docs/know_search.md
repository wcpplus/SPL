# 全文检索知识列表（/api/v1/know/query/search）

## 接口说明

该接口通过 Bearer Token 验证接口用户身份，按该接口用户的**可读知识权限范围**做全文检索。支持关键字检索（`word`），同时支持按日期/标签/分类等高级条件过滤；高级条件可空，关键字也可空（此时返回该用户权限范围内的所有匹配高级条件的知识）。

当 `includeFiles=true` 时，会同时返回知识（`KNOW_DOC`）和附件文本（`FILE`）两类命中项；默认仅返回知识，保持向后兼容。返回结果**不包含任何人员相关信息**。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/know/query/search` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| word | 否 | string | 检索关键字，可为空；支持空格分隔多关键词（宽松模式多词为或关系，精确模式为短语匹配）；标签/分类过滤请用 limits 的 TAGS/TYPES 条件 |
| page | 否 | int | 当前页，从 1 开始；不传或 ≤0 时按 1 处理 |
| pagesize | 否 | int | 每页数量，<5 时按 10 处理 |
| limits | 否 | array | 高级检索条件数组，详见下方“高级条件 limits 说明” |
| includeFiles | 否 | boolean | 是否同时检索附件文本，默认 false（仅检索知识）；为 true 时同时返回 KNOW_DOC 与 FILE 两类命中项 |

## 高级条件 limits 说明

`limits` 是一个 `SearchLimitDto` 数组，每项包含 `model` 和 `val` 两个字段：

| model | val 取值 | 说明 |
|---|---|---|
| DATE | [startDate, endDate] | 按更新时间范围过滤，格式 yyyyMMdd 或 yyyyMMddHHmmss，任一端可空 |
| TAGS | [tagKey1, tagKey2 ...] | 按标签 key 精确过滤（多个为或关系，统一小写匹配） |
| TYPES | [typeId1, typeId2 ...] | 按分类 id 精确过滤（大小写归一）；命中包含其下所有子孙分类 |
| WORD | [word] | 对标题和正文做短语精确匹配（遗留兼容条件，当前前端不再生产，按需可用） |
| ACCURATE | ["2"] | 关键词精确模式开关：**val 首元素为 "2" 时启用精确短语匹配**（整词按短语命中、slop=0）；传其他值（含旧档 0/1）或不传均为宽松模式（多词按 OR 分词匹配）。未传时取系统参数 `farm2.config.lucene.search.accurate`，缺省为宽松 |

## 返回字段说明（每个列表项）

| 字段名 | 类型 | 说明 |
|---|---|---|
| model | string | 索引对象类型：KNOW_DOC=知识，FILE=附件文本（仅当 includeFiles=true 可能返回） |
| id | string | 索引项 id：知识时等于知识 id；附件时等于附件 id（与 fileId 相同） |
| knowId | string | 归属知识 id（无论 model 是 KNOW_DOC 还是 FILE 都指向归属知识） |
| fileId | string | 附件 id，仅 model=FILE 时有值 |
| title | string | 标题：知识时为知识标题；附件时为附件文件标题 |
| summary | string | 摘要（已去 html 标签的纯文本，最多 128 字符） |
| tagTitles | string | 标签名称，多个以英文逗号分隔 |
| typeIds | string | 分类 id 路径，多个以英文逗号分隔 |
| typeTitles | string | 分类名称路径，多个以英文逗号分隔 |
| etime | string | 最近更新时间，格式 yyyyMMddHHmmss |

## 请求示例

```json
{
  "word": "安全生产",
  "page": 1,
  "pagesize": 10,
  "includeFiles": false,
  "limits": [
    {
      "model": "DATE",
      "val": [
        "20240101",
        "20241231"
      ]
    },
    {
      "model": "TAGS",
      "val": [
        "tag-key-1"
      ]
    },
    {
      "model": "TYPES",
      "val": [
        "type-id-1"
      ]
    }
  ]
}
```

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "page": 1,
    "pageSize": 10,
    "totalSize": 1,
    "totalPage": 1,
    "data": [
      {
        "model": "KNOW_DOC",
        "id": "know-id-001",
        "knowId": "know-id-001",
        "fileId": null,
        "title": "安全生产管理规定",
        "summary": "本规定适用于公司所有生产经营场所...",
        "tagTitles": "安全,生产",
        "typeIds": "type-001,type-001-01",
        "typeTitles": "制度/安全管理",
        "etime": "20240612153000"
      }
    ]
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/know/query/search \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "word": "安全生产",
    "page": 1,
    "pagesize": 10,
    "includeFiles": false,
    "limits": [
    { "model": "DATE",  "val": ["20240101", "20241231"] },
    { "model": "TAGS",  "val": ["tag-key-1"] },
    { "model": "TYPES", "val": ["type-id-1"] }
    ]
    }'
```

![全文检索调用示意](/images/apihelp/api_know_query_search.png)

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（服务端不强制用户类型，最佳实践仍为专用“接口用户”账号）。
- 检索结果会自动按该接口用户的**可读知识权限**做白名单过滤，未授权的知识不会出现在结果中。
- `page` 不传或 ≤0 时按 1 处理；`pagesize` <5 时按 10 处理。
- `includeFiles=true` 时返回项 `model` 可能为 `KNOW_DOC` 或 `FILE`；附件项的 `fileId` 不为空，可调用附件下载接口取原文件。**`includeFiles=false`（缺省）时 FILE 命中在检索引擎层即被排除**，响应中不会出现 FILE 项。
- 附件文本索引有自身过滤：图片、html 扩展名不索引，文档需经转换产生文本后才可被全文检索。
- `limits` 中的 `TYPES` 值会做小写匹配；`DATE` 时间格式为 `yyyyMMdd` 或 `yyyyMMddHHmmss`。
- `summary` 为去标签后的纯文本摘要（最多 128 字符），`tagTitles/typeTitles` 已剥离高亮 html 标签。
