# 同步用户信息（/api/v1/user/sync）

## 接口说明

该接口用于通过服务账号（接口用户）全量同步用户数据。支持新增、更新用户信息，并自动清理已废弃的用户（由同一接口用户创建且未在本次请求中包含的用户）。同步过程保留用户原有 ID 和登录名，确保已绑定的角色、权限等关系不受影响。

接口账号在「账户管理」中创建（用户类型为“接口用户”）；系统共享密钥在「系统参数」中配置，参数键为 `farm2.config.safe.restful.api.secret`。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/user/sync` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

根对象包含一个 `users` 数组，每个元素代表一个用户：

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| name | 是 | string | 用户真实姓名，长度 1–32 个字符 |
| loginName | 是 | string | 用户登录名，全局唯一，长度 1–32 个字符 |
| orgCode | 是 | string | 所属机构的 code；建议先通过 `/org/sync` 建好对应机构（编码不存在时不报错，兜底规则见注意事项） |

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
curl -X POST http://your-api.com/farm2/api/v1/user/sync \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "users": [
    {
    "name": "张三",
    "loginName": "zhangsan",
    "orgCode": "TECH"
    },
    {
    "name": "李四",
    "loginName": "lisi",
    "orgCode": "DEV"
    }
    ]
    }'
```

![同步用户信息流程示意](/images/apihelp/api_user_sycn.png)

## 注意事项

- 服务层强制校验调用者为“接口用户”（userType=9）类型账号，非接口用户调用返回“非接口用户无法执行同步操作”；且须持有有效访问令牌。
- `loginName` 必须全局唯一、不能为空。同一批请求里出现重复 loginName 不会报错，按数组顺序逐条 upsert，**后出现的记录覆盖先出现的**，请在调用方自行去重。
- `orgCode` 查不到对应机构时**不报错、不阻断**：新建用户机构字段置空，已存在用户保持原机构不变。为保证数据质量，仍应先调 `/api/v1/org/sync` 同步机构。
- 同步后，**未在本次请求中出现的、由该接口用户创建的旧用户将被自动逻辑删除**：状态置为 `state=9`，同时登录名追加后缀释放原名（历史同名数据可追溯）。
- 已存在的用户仅更新姓名、所属机构等字段，**ID 和 loginName 不变**，确保绑定关系有效。
- 空数组 `{"users":[]}` 会在入口被拦截，返回 code=0、msg=`用户列表不能为空`，**不会清空任何用户**。
- 用户创建者（CUSERKEY）自动设为当前接口用户的 `loginName`，不同接口用户的数据相互隔离。
- 本接口只接收上表三个字段，不传密码；新建用户的初始状态等默认值见《接入指南与全局约定》。
