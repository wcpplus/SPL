# 标签管理（/api/v1/tag）

## 接口说明

供外部 AI 系统直接**创建、批量创建、修改、删除系统标签**，并把标签绑定到标签类别。与只读接口 `/api/v1/tag/query` 配套。标签在知识上通过 `tagkey` 引用（见 `/api/v1/know/upload` 的 `tagKeys`）。

**幂等规则**：传了 `categoryIds` 时，**在这些类别中任一类别下已有同名标签即复用**（并补绑其余类别），所有类别下都没有同名标签才新建——因此**不同类别下允许存在同名标签**（各自独立 tagkey）；未传 `categoryIds` 时按名称全局判重。传 `updateIfExists=true` 时对命中的已有标签更新非空字段。

> **tagkey 稳定**：`tagkey` 由系统按标签名拼音自动生成；修改标签名**不会改变 tagkey**，以保证知识上已有的标签引用不失效。

> **接口开关：** 标签写接口（含标签类别）受系统参数 `farm2.config.openapi.tag.able` 控制。启用时可正常调用下列写接口；停用时下列写接口将返回「标签开放接口未启用」，查询接口不受影响。

## 端点总览

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/tag` | 创建单个标签（按 类别+name 幂等，可绑类别） |
| POST | `/api/v1/tag/batch` | 批量幂等创建标签 |
| POST | `/api/v1/tag/{id}/categories` | 全量覆盖标签的类别归属 |
| PUT | `/api/v1/tag/{id}` | 修改标签（不改 tagkey） |
| DELETE | `/api/v1/tag/{id}` | 删除标签（级联清理知识关联） |

## 1. 创建单个标签（POST /api/v1/tag）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| name | 是 | string | 标签名称（最长 256），按其幂等判重 |
| sortcode | 否 | int | 排序码 |
| state | 否 | string | 1=启用，0=禁用；空时默认启用 |
| note | 否 | string | 备注（最长 512） |
| categoryIds | 否 | array | 创建时绑定的类别 id 列表（已绑定的幂等跳过）；PUT 修改时忽略此字段 |
| updateIfExists | 否 | boolean | 同名命中时是否更新非空字段 |

### 请求示例

```json
{
  "name": "紧急",
  "categoryIds": ["01a013d2140279b6a66101fc3ccf8b3f"],
  "state": "1"
}
```

### 响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "id": "01a013d214307c19834c6fc43a0ddbba",
    "name": "紧急",
    "tagkey": "JinJiYbiBFF",
    "sortcode": 1,
    "state": "1",
    "note": null,
    "created": true
  },
  "version": "farm2"
}
```

## 2. 批量创建标签（POST /api/v1/tag/batch）

按 `names` 逐个创建：传了 `categoryId` 时在该类别下按名称判重（同类别同名复用、不同类别可同名），未传时全局按名称判重；单个名称最长 20 字符。

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| names | 是 | array | 标签名称数组，至少一个；单个最长 20 字符 |
| categoryId | 否 | string | 统一绑定的标签类别 id |

```json
{
  "names": ["高优先级", "中优先级", "低优先级", "紧急"],
  "categoryId": "01a013d2140279b6a66101fc3ccf8b3f"
}
```

## 3. 覆盖标签的类别归属（POST /api/v1/tag/{id}/categories）

请求体为**类别 id 数组**，标签的类别归属被**全量覆盖**：未在数组中的既有绑定会被解除，传空数组 `[]` 即清空。一个标签可同时归属多个类别。

```bash
curl -X POST http://your-api.com/farm2/api/v1/tag/<id>/categories \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '["类别id1", "类别id2"]'
```

## 4. 修改 / 删除

`PUT /api/v1/tag/{id}`：更新 `name / note / state / sortcode`，**不修改 tagkey**。调整类别归属请用上一节的覆盖接口。

`DELETE /api/v1/tag/{id}`：删除标签。沿用后台级联行为——清除所有知识上的该标签关联（按 tagkey）、删除标签-类别/分类绑定；返回 `affectedKnowCount` 表示本次清除了多少条知识-标签关联。

```json
{
  "code": 1,
  "msg": "成功",
  "data": { "id": "01a013d214307c19834c6fc43a0ddbba", "affectedKnowCount": 3 },
  "version": "farm2"
}
```

## 注意事项

- 所有请求需 Bearer Token 并通过 IP 白名单；任意有效接口用户均可增删改标签。
- 知识通过 `tagkey`（不是 id）引用标签；删除标签会从所有知识上移除该标签，请谨慎操作。
- 标签未归属任何类别时视为公共标签；归属类别后其标签分级类型由类别 `taglevel` 决定。
- 修改标签名不会重算 tagkey，旧拼音 key 继续有效，保证引用稳定。
