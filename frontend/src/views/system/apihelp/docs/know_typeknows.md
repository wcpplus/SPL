# 分类知识查询列表（/api/v1/know/query/typeknows）

## 接口说明

该接口按**分类 id** 获取该分类（含**所有子孙分类**）下的知识列表，支持分页。走与 `/api/v1/know/query/search` 相同的权限过滤路径，仅返回该接口用户可读的知识。

实现说明：分类 id 会被索引到知识文档的 `typeIds` 字段中（包含自身及父级路径），因此对父分类查询时其下所有子分类的知识也会被命中，调用方**无需自行展开层级**。如果接口用户对该分类没有阅读权限，将直接返回空列表（不抛错）。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/know/query/typeknows` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| typeId | 是 | string | 分类 id；返回结果包含此分类及其所有子孙分类下的知识 |
| page | 否 | int | 当前页，从 1 开始；不传或 ≤0 时按 1 处理 |
| pagesize | 否 | int | 每页数量，<5 时按 10 处理 |

## 返回字段说明（每个列表项）

返回结构与全文检索接口一致（`ApiKnowSearchResultDto`），列表项字段如下（仅返回知识，`model` 恒为 `KNOW_DOC`）：

| 字段名 | 类型 | 说明 |
|---|---|---|
| model | string | 索引对象类型，恒为 KNOW_DOC |
| id | string | 索引项 id，等于知识 id |
| knowId | string | 知识 id |
| fileId | string | 附件 id，本接口恒为空 |
| title | string | 知识标题 |
| summary | string | 摘要（已去 html 标签的纯文本，最多 128 字符） |
| tagTitles | string | 标签名称，多个以英文逗号分隔 |
| typeIds | string | 分类 id 路径，多个以英文逗号分隔 |
| typeTitles | string | 分类名称路径，多个以英文逗号分隔 |
| etime | string | 最近更新时间，格式 yyyyMMddHHmmss |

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
curl -X POST http://your-api.com/farm2/api/v1/know/query/typeknows \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "typeId": "type-001",
    "page": 1,
    "pagesize": 10
    }'
```

![分类知识查询示意](/images/apihelp/api_type_know.png)

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（服务端不强制用户类型，最佳实践仍为专用“接口用户”账号）。
- `typeId` 为**必填**，为空将抛出 `typeId is required` 错误。
- 接口用户对该分类**无阅读权限**时直接返回空列表（不报错），用以与"无数据"的语义区分时请检查权限配置。
- 查询包含目标分类自身及其**全部子孙分类**下的知识，无需调用方拆分层级。
- `page` 不传或 ≤0 时按 1 处理；`pagesize` <5 时按 10 处理。
- 列表项返回结构与 `/api/v1/know/query/search` 相同，但 `model` 恒为 `KNOW_DOC`，`fileId` 始终为空。
