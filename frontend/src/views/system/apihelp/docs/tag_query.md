# 系统标签查询（/api/v1/tag/query）

## 接口说明

供外部 AI 系统在调用 `/api/v1/know/upload` 之前查询合法的 **`tagkey`**。支持按**标签等级**（`taglevel`）、**标签类别**（`categoryIds` / `categoryNames`）、标签名称模糊（`word`）、精确 `tagkey` 列表（`tagKeys`）等条件灵活组合过滤。注意 `word` 只匹配标签名称、不直接匹配 tagkey，按 tagkey 校验请走 `tagKeys`。

**权限收口**：若标签未挂任何分类，视为公共标签；否则要求接口用户在标签绑定的至少一个分类上有**写**权限（与内部标签选择器一致）。

**扁平返回策略**：一个标签可能挂在多个类别下，返回时按 `(tag × 命中类别)` 展平 —— 同一 `tagkey` 若归属 N 个命中类别就返回 N 条记录（`categoryId` / `categoryName` / `taglevel` 不同）。调用方拿到结果后按 `tagkey` 去重即可，也方便按类别筛选。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/tag/query` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| word | 否 | string | 标签名称模糊匹配（不匹配 tagkey；按 tagkey 精确查询请用 tagKeys） |
| taglevel | 否 | string | 标签等级：DOMAIN / ENTITY / SCENE / MANAGE；空表示不限 |
| categoryIds | 否 | string[] | 标签类别 id 列表（多个之间 OR） |
| categoryNames | 否 | string[] | 标签类别名称列表（模糊匹配，多个之间 OR）；便于外部 AI 只知名不知 id 时使用 |
| tagKeys | 否 | string[] | 精确匹配的 tagkey 列表；常用于批量校验 AI 已选中的 tagkey 是否合法 |
| onlyEnabled | 否 | boolean | 是否仅返回启用状态（state=1）；默认 true |
| page | 否 | int | 当前页，<=0 按 1 |
| pagesize | 否 | int | 每页数量，<5 按 20，>200 按 200 |

## 标签等级（taglevel）取值说明

| 值 | 含义 | 典型使用场景 |
|---|---|---|
| DOMAIN | 领域 | 业务域 / 大类主题，分级最上层的粗分类。 |
| ENTITY | 实体 | 业务对象 / 具体事物（人、组织、设备、制度等）。 |
| SCENE | 场景 | 使用场景 / 业务情境，用于描述知识适用的上下文。 |
| MANAGE | 管理 | 管理属性 / 组织维度（部门、职能、密级等）。 |

> `taglevel` 定义在标签类别（`SkcTagCategory`）上，一个标签的标签等级来自其所属类别。类别未定义 `taglevel` 表示该类别**不设分级**，其下标签的 `taglevel` 字段返回 `null`。

## 返回字段说明

顶层为 `ApiTagQueryResultDto`：

| 字段名 | 类型 | 说明 |
|---|---|---|
| page | int | 当前页 |
| pageSize | int | 每页数量 |
| totalSize | int | 过滤后的记录总数（同一 tagkey 挂 N 类别算 N 条） |
| totalPage | int | 总页数 |
| data | ApiTagItemDto[] | 标签列表项 |

列表项 `ApiTagItemDto`：

| 字段名 | 类型 | 说明 |
|---|---|---|
| tagkey | string | 标签唯一键（调 /api/v1/know/upload 时 tagKeys 传的就是这个） |
| name | string | 标签显示名称 |
| sortcode | int | 排序码 |
| state | string | 1=启用，0=禁用 |
| note | string | 备注 |
| categoryId | string | 所属类别 id；标签未挂类别或未启用类别过滤时为 null |
| categoryName | string | 所属类别名称 |
| taglevel | string | 标签等级 DOMAIN/ENTITY/SCENE/MANAGE；类别未定义分级或未挂类别时为 null |

## 请求示例

**按标签等级查询“实体”类标签**：

```json
{
  "taglevel": "ENTITY",
  "onlyEnabled": true,
  "page": 1,
  "pagesize": 20
}
```

**按标签类别名称模糊查询**：

```json
{
  "categoryNames": ["安全", "合规"],
  "onlyEnabled": true,
  "page": 1,
  "pagesize": 20
}
```

**批量校验一组已选中的 tagkey 是否合法**：

```json
{
  "tagKeys": ["aqsc", "zdgl", "yjcz"]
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
    "totalSize": 2,
    "totalPage": 1,
    "data": [
      {
        "tagkey": "aqsc",
        "name": "安全生产",
        "sortcode": 10,
        "state": "1",
        "note": null,
        "categoryId": "cat-001",
        "categoryName": "安全管理",
        "taglevel": "ENTITY"
      },
      {
        "tagkey": "aqsc",
        "name": "安全生产",
        "sortcode": 10,
        "state": "1",
        "note": null,
        "categoryId": "cat-002",
        "categoryName": "合规主题",
        "taglevel": "SCENE"
      }
    ]
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/tag/query \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "word": "安全",
    "taglevel": "ENTITY",
    "onlyEnabled": true,
    "page": 1,
    "pagesize": 20
    }'
```

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（服务端不强制用户类型，最佳实践仍为专用“接口用户”账号）。
- 所有过滤条件均可空；**不传任何条件**时返回当前接口用户可用的**全部启用标签**（分页）。
- `taglevel` / `categoryIds` / `categoryNames` 是“类别相关”过滤，三者之间是 AND 关系；命中类别集合为空时直接返回空结果。
- `categoryNames` 采用模糊命中：类别名 `contains` 任一传入值即视为命中。
- **同一 tagkey 可能返回多条**（挂在多个命中类别下时），调用方应按 `tagkey` 去重后再使用。这种设计是有意为之：便于 AI 看到某标签来自哪些类别、属于哪个标签等级。
- 标签级权限过滤发生在内存中，可能导致某一页凑不满 `pagesize`；`totalSize` 是过滤后的真实总数。
- `page` 不传或 ≤0 时按 1 处理；`pagesize` <5 时按 20 处理，>200 时按 200 处理。
- 每个“命中类别”最多拉取其下 5000 个标签（超出会被截断，一般不会触发）。
