# 单用户插入或更新（/api/v1/user/update）

## 接口说明

该接口用于通过服务账号（接口用户）插入或更新**单个用户**。若用户（以 `loginName` 为唯一标识）不存在，则创建；若已存在且由当前接口用户创建，则更新。 该接口**不会删除任何用户**，也不影响其他用户数据。

接口账号在「账户管理」中创建（用户类型为“接口用户”）；系统共享密钥在「系统参数」中配置，参数键为 `farm2.config.safe.restful.api.secret`。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/user/update` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

直接传递一个用户对象，字段说明如下：

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| name | 是 | string | 用户真实姓名，长度 1–32 个字符 |
| loginName | 是 | string | 用户登录名，作为唯一标识，长度 1–32 个字符 |
| orgCode | 是 | string | 所属机构的 code；建议先通过 `/org/sync` 同步好机构（编码不存在时不报错，兜底规则见注意事项） |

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
curl -X POST http://your-api.com/farm2/api/v1/user/update \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "name": "王五",
    "loginName": "wangwu",
    "orgCode": "HR"
    }'
```

![单用户插入或更新流程示意](/images/apihelp/api_user_update.png)

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（本端点不强制用户类型；type=9 强制只存在于 /org/sync 与 /user/sync，最佳实践仍为专用“接口用户”账号）。
- `loginName` 是用户的唯一标识，不能为空。
- 仅能管理**自己创建的用户**：若该 `loginName` 已被其他接口用户创建，将无法更新。
- `orgCode` 查不到对应机构时**不报错、不阻断**：新建用户机构字段置空，已存在用户保持原机构不变（不会把已有机构改坏）。为保证数据质量，仍应先调 `/api/v1/org/sync` 同步机构。
- 该接口为**增量操作**，不会触发任何用户删除逻辑。
- 新用户创建时，`CUSERKEY` 和 `EUSERKEY` 自动设为当前接口用户的 `loginName`。
