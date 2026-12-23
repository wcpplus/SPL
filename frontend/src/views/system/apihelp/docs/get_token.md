# 获取 API 访问令牌（/auth/token）

## 接口说明

该接口用于服务账号通过用户名、密码和系统密钥换取短期有效的访问令牌（Access Token）。获取到的 Token 可用于调用其他受保护的 API（如 `/sso/ticket`）。

接口账号在「账户管理」中创建（用户类型为“接口用户”）；系统共享密钥在「系统参数」中配置，参数键为 `farm2.config.safe.restful.api.secret`。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/auth/token` |
| Content-Type | `application/json` |
| 认证方式 | 免 Token（本接口即换 Token 入口，需 secret 与账号密码） |

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| apiUserKey | 是 | string | 服务账号的登录名（如 hr_service） |
| apiUserPwd | 是 | string | 服务账号的明文密码 |
| secret | 是 | string | 系统共享密钥，需与后端参数 `farm2.config.safe.restful.api.secret` 一致 |

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "accessToken": "TOKEN-019bda95b7e47ef28400778ef2d7289a",
    "tokenType": "Bearer",
    "expiresIn": 1800,
    "scope": "all",
    "issuedAt": "20260120164643"
  },
  "version": "farm2"
}
```

## 失败响应示例

secret 错误、账号不存在、密码错误三种情况返回**完全相同**的文案（不透露到底是哪一项错，防探测），经全局异常收口为 HTTP 200 + code=0：

```json
{
  "code": 0,
  "msg": "Invalid apiUserKey or clientSecret or clientPassword",
  "data": null,
  "version": "farm2"
}
```

来源 IP 不在白名单时同样为 code=0，msg 为 IP 校验相关文案。令牌过期/失效后调用业务接口也会收到 code=0 鉴权失败，重新调用本接口换发即可，**没有 refresh token 机制**。

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/auth/token \
    -H "Content-Type: application/json" \
    -d '{
    "apiUserKey": "hr_service",
    "apiUserPwd": "your_plain_password",
    "secret": "your_system_shared_secret"
    }'
```

![认证流程示意](/images/apihelp/apiAuthToken.png)

## 注意事项

- `secret` 是系统级配置项（`farm2.config.safe.restful.api.secret`），需与后端一致。
- 服务账号（在账户管理中创建类型为“接口用户”的用户）必须已存在，且调用方 IP 在其白名单中（白名单为空=不限制）。`/auth/token` 本身不校验用户类型，任何本地用户理论上都能换 token，但机构/用户同步类接口在服务端强制要求接口用户（type=9），最佳实践是专用接口账号。
- 返回的 Token 有效期为 **30 分钟（1800 秒）**，过期后需重新申请。
- `scope` 当前固定返回 `all`，没有其他取值；`issuedAt` 为 14 位签发时间 `yyyyMMddHHmmss`。
- 每次调用都签发**新令牌且不作废旧令牌**：同一账号可同时持有多个有效 token，各自独立计时到期，调用方应自行保管并复用，避免频繁换发。
- Token 使用方式：在请求头中添加 `Authorization: Bearer <accessToken>`。
- 示例中的 `http://your-api.com` 是占位地址，实际 API 基础地址（base URL，含部署 context-path）由实施方提供，见《接入指南与全局约定》。
