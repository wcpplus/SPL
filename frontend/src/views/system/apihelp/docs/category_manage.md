# 标签类别管理（/api/v1/category）

## 接口说明

标签类别用于把**标签分组**，并可为类别标注标签分级（`DOMAIN`/`ENTITY`/`SCENE`/`MANAGE`）。外部 AI 系统可通过本接口创建/修改/删除标签类别，并在创建标签时用 `categoryId` 把标签归入类别。

**幂等规则**：按 `name` 判重，同名类别已存在时直接返回其 id；传 `updateIfExists=true` 时同时更新非空字段。

> **接口开关：** 标签类别写接口与标签写接口共用系统参数 `farm2.config.openapi.tag.able`。启用时可正常调用下列写接口；停用时类别和标签写接口将返回「标签开放接口未启用」，列表查询不受影响。

## 端点总览

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/category` | 创建标签类别（按 name 幂等） |
| POST | `/api/v1/category/list` | 分页查询类别列表（不受写开关影响） |
| PUT | `/api/v1/category/{id}` | 修改类别 |
| DELETE | `/api/v1/category/{id}` | 删除类别（级联解绑标签） |

## 1. 创建标签类别（POST /api/v1/category）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| name | 是 | string | 类别名称（最长 256），按其幂等判重 |
| taglevel | 否 | string | 标签分级 DOMAIN/ENTITY/SCENE/MANAGE；空表示不设分级 |
| sortcode | 否 | int | 排序码 |
| state | 否 | string | 1=启用，0=禁用；空时默认启用 |
| note | 否 | string | 备注（最长 512） |
| appmodel | 否 | array | 应用模式字符串数组（实体里逗号拼接存储） |
| updateIfExists | 否 | boolean | 同名命中时是否更新非空字段 |

### 请求示例

```json
{
  "name": "业务领域",
  "taglevel": "DOMAIN",
  "sortcode": 1,
  "note": "按业务线划分的标签组"
}
```

### 响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "id": "01a013d2140279b6a66101fc3ccf8b3f",
    "name": "业务领域",
    "taglevel": "DOMAIN",
    "sortcode": 1,
    "state": "1",
    "note": "按业务线划分的标签组",
    "created": true
  },
  "version": "farm2"
}
```

## 2. 查询类别列表（POST /api/v1/category/list）

分页返回类别，供外部系统拿到 `id` 用于绑定标签。`pagesize` <5 按 20、>200 按 200 处理。

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| word | 否 | string | 类别名称模糊匹配 |
| taglevel | 否 | string | 按标签分级精确过滤 |
| onlyEnabled | 否 | boolean | 默认 true |
| page | 否 | int | 页码，默认 1 |
| pagesize | 否 | int | 每页条数，默认 20，最大 200 |

```json
{ "word": "业务", "taglevel": "DOMAIN", "onlyEnabled": true, "page": 1, "pagesize": 20 }
```

## 3. 修改 / 删除

`PUT /api/v1/category/{id}`：更新类别（未传字段保持不变；`taglevel` 传空串表示不设分级）。

`DELETE /api/v1/category/{id}`：删除类别并**级联解除该类别与标签的绑定**（不删除标签本身）。类别不直接挂知识，`affectedKnowCount` 恒为 0。

```bash
curl -X DELETE http://your-api.com/farm2/api/v1/category/<id> \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN"
```

## 注意事项

- 所有写请求需 Bearer Token 并通过 IP 白名单；任意有效接口用户均可增删改类别。
- `taglevel` 影响标签的标签分级类型：一个标签归属多个类别时，取其中最高优先级分型（领域 > 实体 > 场景 > 管理）。
- 删除类别会清空该类别与标签的绑定关系，可能影响标签分型，缓存会自动刷新。
