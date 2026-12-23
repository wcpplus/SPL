# 知识分类管理（/api/v1/type）

## 接口说明

供外部 AI 系统直接**创建、修改、删除知识分类**，支持单节点增改删，也支持一次提交整棵分类树幂等批量创建。与只读接口 `/api/v1/type/query` 配套：先建分类，再用查询接口拿到分类 id，最后在 `/api/v1/know/upload` 中通过 `typeIds` 绑定知识。

**幂等规则**：同一父分类下按 `name` 判重，已存在同名分类时直接返回其 id，不重复创建；传 `updateIfExists=true` 时会同时用请求中的非空字段更新该分类。

> **接口开关：** 受系统参数 `farm2.config.openapi.type.able` 控制（后台「系统参数 → 安全」中可启停）。启用时可正常调用下列写接口；停用时下列写接口将返回「分类开放接口未启用」，查询接口 /type/query 不受影响。

## 端点总览

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/type` | 创建单个分类（按 parentId+name 幂等） |
| POST | `/api/v1/type/tree` | 批量幂等创建整棵分类树 |
| PUT | `/api/v1/type/{id}` | 修改分类（传 parentId 即移动节点） |
| DELETE | `/api/v1/type/{id}` | 删除分类（有子分类时拒绝） |

## 1. 创建单个分类（POST /api/v1/type）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| name | 是 | string | 分类名称（最长 512） |
| parentId | 否 | string | 父分类 id，空时默认根节点 "NONE" |
| sortcode | 否 | int | 排序码，空时自动追加到同级末尾 |
| state | 否 | string | 1=启用，0=禁用；空时默认启用 |
| note | 否 | string | 备注（最长 512） |
| updateIfExists | 否 | boolean | 同名命中时是否更新非空字段，默认 false 只返回 id |

### 请求示例

```json
{
  "name": "客服",
  "parentId": "NONE",
  "note": "客户服务大类",
  "state": "1"
}
```

### 响应示例（data 为分类节点）

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "id": "01a013d213bc7bcc8b3a96120ebea6c2",
    "name": "客服",
    "parentId": "NONE",
    "treecode": "01a013d213bc7bcc8b3a96120ebea6c2",
    "level": 1,
    "sortcode": 1,
    "knownum": 0,
    "state": "1",
    "note": "客户服务大类",
    "children": []
  },
  "version": "farm2"
}
```

## 2. 批量创建分类树（POST /api/v1/type/tree）

以 `baseParentId`（默认根 `"NONE"`）为根，递归创建 `nodes` 描述的整棵树。同一父级下同名节点幂等复用，已存在的分类不会被覆盖。整棵树在一个事务内创建，任一节点失败整体回滚。返回创建/复用的全部节点（含 id、parentId、treecode、level），父子平铺、按前序顺序。

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| baseParentId | 否 | string | 树根挂载的父分类 id，空时默认 "NONE" |
| nodes | 是 | array | 顶层节点列表，至少一个；每个节点可递归携带 children |
| nodes[].name | 是 | string | 节点名称（同级下按其幂等判重） |
| nodes[].note/state/sortcode | 否 | mixed | 与单节点创建字段一致 |
| nodes[].children | 否 | array | 子节点列表，结构与 nodes 相同（递归） |

### 请求示例

```json
{
  "baseParentId": "NONE",
  "nodes": [
    {
      "name": "客服",
      "children": [
        { "name": "投诉处理", "note": "叶子节点" },
        { "name": "咨询应答" }
      ]
    },
    {
      "name": "研发",
      "children": [
        { "name": "缺陷管理" }
      ]
    }
  ]
}
```

### curl 示例

```bash
curl -X POST http://your-api.com/farm2/api/v1/type/tree \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d @tree.json
```

## 3. 修改分类（PUT /api/v1/type/{id}）

修改 `name / note / state / sortcode`。**传 `parentId` 即移动节点**（内部会重建本节点及所有子孙的 treecode）；不能移动到自身或其子孙下。未传的字段保持不变。

```bash
curl -X PUT http://your-api.com/farm2/api/v1/type/<id> \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{"name":"投诉工单","note":"已改名"}'
```

## 4. 删除分类（DELETE /api/v1/type/{id}）

删除分类。沿用后台既有级联行为：解绑该分类下的知识-分类关联；**若存在子分类则删除失败**（须先删子节点）。返回 `affectedKnowCount` 表示本次解绑了多少条知识关联。

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "id": "01a013d213c07bc7b258874645bc10ce",
    "affectedKnowCount": 0
  },
  "version": "farm2"
}
```

## 注意事项

- 所有请求均需 `Authorization: Bearer <accessToken>`，并通过调用方 IP 白名单校验。
- 分类为树形结构：根节点父 id 为 `"NONE"`；`treecode` 每级 32 字符，`level = treecode.length / 32`。
- 父分类不存在时创建/移动会被拒绝（避免 treecode 拼接异常）。
- 删除分类不会删除其下知识，只解除知识与该分类的绑定关系；但有子分类时必须先删子分类。
- 写操作权限由「有效接口用户 + 系统开关」统一收口，不再要求分类管理（TYPE_MNG）角色权限。
