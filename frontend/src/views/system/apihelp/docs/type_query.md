# 知识分类查询（/api/v1/type/query）

## 接口说明

供外部 AI 系统在调用 `/api/v1/know/upload` 之前查询合法的知识分类 id。默认返回**扁平分页列表**（`returnMode=flat`），便于 AI 按名称筛选后取 id；传 `returnTree=true` 时返回**完整树形结构**（`returnMode=tree`，不分页）。

**权限收口**：结果一律用接口用户可读分类白名单过滤，无权限分类不会出现在返回中；接口用户没有任何可读分类时直接返回空列表（不抛错）。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/type/query` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| word | 否 | string | 分类名称模糊匹配 |
| parentId | 否 | string | 父分类 id 过滤；根节点值为 "NONE"，不传表示不按父级过滤 |
| onlyEnabled | 否 | boolean | 是否仅返回启用状态（state=1），默认 true |
| returnTree | 否 | boolean | false=扁平分页（默认），true=返回完整树（不分页） |
| page | 否 | int | 扁平模式当前页，<=0 按 1；树形模式忽略 |
| pagesize | 否 | int | 扁平模式每页数量，<5 按 20，>200 按 200；树形模式忽略 |

## 返回字段说明

顶层为 `ApiTypeQueryResultDto`：

| 字段名 | 类型 | 说明 |
|---|---|---|
| page | int | 当前页 |
| pageSize | int | 每页数量 |
| totalSize | int | 记录总数（树形模式=可读节点数） |
| totalPage | int | 总页数（树形模式恒为 1 或 0） |
| returnMode | string | 本次返回模式：flat=扁平，tree=树形 |
| data | ApiTypeItemDto[] | 分类列表项 |

列表项 `ApiTypeItemDto`：

| 字段名 | 类型 | 说明 |
|---|---|---|
| id | string | 分类 id（调 /api/v1/know/upload 时 typeIds 传的就是这个） |
| name | string | 分类名称 |
| parentId | string | 父分类 id；根节点为 "NONE" |
| treecode | string | 树路径编码，每级 32 字符拼接 |
| level | int | 层级（treecode.length / 32） |
| sortcode | int | 排序码，升序 |
| knownum | int | 该分类自身下的知识数量（不含子分类） |
| state | string | 1=启用，0=禁用 |
| note | string | 备注 |
| children | ApiTypeItemDto[] | 子分类；仅 returnTree=true 时递归返回；扁平模式下为空数组 |

## 请求示例（扁平分页）

```json
{
  "word": "安全",
  "onlyEnabled": true,
  "returnTree": false,
  "page": 1,
  "pagesize": 20
}
```

## 请求示例（树形结构）

```json
{
  "onlyEnabled": true,
  "returnTree": true
}
```

## 成功响应示例（扁平分页）

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "page": 1,
    "pageSize": 20,
    "totalSize": 2,
    "totalPage": 1,
    "returnMode": "flat",
    "data": [
      {
        "id": "type-001",
        "name": "安全管理",
        "parentId": "NONE",
        "treecode": "00000000000000000000000000000001",
        "level": 1,
        "sortcode": 10,
        "knownum": 12,
        "state": "1",
        "note": null,
        "children": []
      },
      {
        "id": "type-001-01",
        "name": "安全生产",
        "parentId": "type-001",
        "treecode": "0000000000000000000000000000000100000000000000000000000000000001",
        "level": 2,
        "sortcode": 10,
        "knownum": 5,
        "state": "1",
        "note": null,
        "children": []
      }
    ]
  },
  "version": "farm2"
}
```

## 成功响应示例（树形结构）

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "page": 1,
    "pageSize": 2,
    "totalSize": 2,
    "totalPage": 1,
    "returnMode": "tree",
    "data": [
      {
        "id": "type-001",
        "name": "安全管理",
        "parentId": "NONE",
        "treecode": "00000000000000000000000000000001",
        "level": 1,
        "sortcode": 10,
        "knownum": 12,
        "state": "1",
        "note": null,
        "children": [
          {
            "id": "type-001-01",
            "name": "安全生产",
            "parentId": "type-001",
            "treecode": "0000000000000000000000000000000100000000000000000000000000000001",
            "level": 2,
            "sortcode": 10,
            "knownum": 5,
            "state": "1",
            "note": null,
            "children": []
          }
        ]
      }
    ]
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/type/query \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "word": "安全",
    "onlyEnabled": true,
    "returnTree": false,
    "page": 1,
    "pagesize": 20
    }'
```

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（服务端不强制用户类型，最佳实践仍为专用“接口用户”账号）。
- 接口用户对某分类**没有阅读权限**时，该分类不会出现在返回中；不报错。
- 扁平模式：`page` 不传或 ≤0 时按 1 处理；`pagesize` <5 时按 20 处理，>200 时按 200 处理。
- 树形模式：单次最多返回 5000 个可读分类（超出会被截断，一般不会触发）。
- 树形模式中，若父分类未通过条件/权限过滤，其可读子分类会作为顶层节点直接出现，不做虚拟父节点填充。
- `level` 由 `treecode.length / 32` 计算得出；根节点的父 id 值为 `"NONE"`。
