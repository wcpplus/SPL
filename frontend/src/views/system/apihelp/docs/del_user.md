# 删除用户（/api/v1/user/del）

## 接口说明

该接口用于通过服务账号（接口用户）**逻辑删除单个用户**。仅当目标用户的 `EUSERKEY`（最后操作者）等于当前接口用户的 `loginName` 时，才允许删除。删除操作为**逻辑删除**：状态置为 `state=9` 并给登录名追加后缀以释放原名，不会物理移除数据。

接口账号在「账户管理」中创建（用户类型为“接口用户”）；系统共享密钥在「系统参数」中配置，参数键为 `farm2.config.safe.restful.api.secret`。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/user/del` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

传递一个包含 `loginName` 的用户对象，用于指定要删除的用户：

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| loginName | 是 | string | 要删除的用户的登录名（唯一标识） |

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
curl -X POST http://your-api.com/farm2/api/v1/user/del \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
  "loginName": "wangwu"
}'
```

![删除用户流程示意](/images/apihelp/api_user_del.png)

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（本端点不强制用户类型；type=9 强制只存在于 /org/sync 与 /user/sync，最佳实践仍为专用“接口用户”账号）。
- 仅能删除 `EUSERKEY` 等于当前接口用户 `loginName` 的用户（即自己创建或最后修改的用户）。
- 两类失败均返回 code=0，但文案不同，可据此区分：登录名不存在时 msg=`用户不存在：<loginName>`；用户存在但归属其他接口用户时 msg=`无权限删除该用户`。
- 删除为**逻辑删除**，用户数据仍保留在数据库中，状态标记为 `state=9`（逻辑删除态；停用另有 state=8，勿混淆），登录名同时追加 16 位后缀释放原名，联系方式随改名迁移。
- 两个边界：① 用户命中系统保护名单时服务端静默跳过删除，但接口仍返回 code=1（即返回成功不代表一定发生了删除，可再查用户状态确认）；② HR 等业务模块的删除否决规则命中时返回 code=0 并给出业务否决文案。
- 请谨慎使用，避免误删仍在使用的用户账号。
