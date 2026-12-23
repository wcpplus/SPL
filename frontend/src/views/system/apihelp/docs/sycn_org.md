# 同步组织机构（/api/v1/org/sync）

## 接口说明

该接口用于通过服务账号（接口用户）全量同步组织机构数据。支持新增、更新机构信息，并自动清理已废弃的机构（由同一接口用户创建且未在本次请求中包含的机构）。同步过程保留机构原有 ID，确保已绑定该机构的用户关系不受影响。

接口账号在「账户管理」中创建（用户类型为“接口用户”）；系统共享密钥在「系统参数」中配置，参数键为 `farm2.config.safe.restful.api.secret`。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/org/sync` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

根对象包含一个 `orgs` 数组，每个元素代表一个机构：

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| code | 是 | string | 机构唯一编码，全局唯一，不能为空，且不能为 "NONE" |
| name | 是 | string | 机构名称 |
| parentCode | 否 | string | 父机构的 code；若为空或 "NONE"（不区分大小写），表示顶级机构 |

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": null,
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/org/sync \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "orgs": [
    {
    "code": "GROUP",
    "name": "集团总部",
    "parentCode": ""
    },
    {
    "code": "TECH",
    "name": "技术研发中心",
    "parentCode": "GROUP"
    },
    {
    "code": "DEV",
    "name": "软件开发部",
    "parentCode": "TECH"
    }
    ]
    }'
```

![同步组织机构流程示意](/images/apihelp/apiOrgSycn.png)

## 注意事项

- 服务层强制校验调用者为“接口用户”（userType=9）类型账号，非接口用户调用返回“非接口用户无法执行同步操作”；且须持有有效访问令牌。
- 机构 `code` 必须全局唯一，且不能为 `NONE`（不区分大小写），该值为系统保留字。
- 数据顺序应满足“父节点在子节点之前”。顺序错误**不会报错**，但父机构排在子机构之后时，重建出的层级路径（treecode）会错乱且不会自动修复，请务必保证父先子后。
- 同步后，**未在本次请求中出现的、由该接口用户创建的旧机构将被自动删除**（仅当本次 `orgs` 非空时才执行该清理）。
- 已存在的机构仅更新名称、父级等字段，**ID 保持不变**，确保用户绑定关系有效。
- 空数组 `{"orgs":[]}` 会在入口被拦截，返回 code=0、msg=`机构列表不能为空`，**不会清空任何数据**；本接口不提供“一键清空机构”能力。
