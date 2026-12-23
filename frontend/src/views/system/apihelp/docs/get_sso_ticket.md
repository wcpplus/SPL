# 获取临时登录票据（/sso/ticket）

## 接口说明

该接口用于已认证的服务端（持有有效 Access Token）为指定业务用户生成一次性免登票据（Ticket）。生成的 Ticket 可用于构造免登链接，供用户浏览器自动登录系统。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/sso/ticket` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <access_token>` |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

请求体为 JSON 对象，使用 `key` 字段指定目标用户登录名：

| 字段 | 必填 | 类型 | 说明 |
|---|---|---|---|
| key | 是 | string | 目标业务用户的登录名（如 zhangsan） |

> 注：DTO 类为 `KeyValueDto`，仅需填写 `key` 字段（代表目标用户登录名）。

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "ticket": "TICKET-019bda2e7c4e7e438c65e875cae10fa0",
    "expiresIn": 300,
    "userKey": "zhangsan",
    "issuedAt": "20260120145358"
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/sso/ticket \
    -H "Authorization: Bearer TOKEN-a1b2c3d4e5f6..." \
    -H "Content-Type: application/json" \
    -d '{"key": "zhangsan"}'
```

![免登票据流程示意](/images/apihelp/apiSsoTicket2.png)

## 后续使用流程

1. 获取 Access Token；
2. 调用 `/sso/ticket` 生成 Ticket；
3. 构造免登链接。

将返回的 `ticket` 拼接到**前端门户地址**的免登入口。门户域名/地址由部署实施方提供（与 API 基础地址可能不同源，以下用 `https://your-portal.example.com` 占位，请替换为实际门户地址，勿使用开发环境地址）：

```text
https://your-portal.example.com/sso/login?ticket=TICKET-019bd5930339791c8d59b43ecc0ad7f8&path=/proj/view/tasks
```

用户点击该链接后，系统将自动登录并跳转至 `path` 指定页面；省略 `path` 时进入门户默认首页。

### 免登入口参数规则（前端 /sso/login）

- 只识别 `ticket` 与 `path` 两个 query 参数，没有第三个；
- `ticket` 缺失时页面提示`ticket不可为空`，停留登录页不发起登录；
- `path` 必须以单个 `/` 开头且不能以 `//` 开头（防开放重定向），不合规则忽略该参数；省略或被忽略时按浏览器本地记录的跳转地址、再到系统参数 `farm2.config.sys.home.url`（默认 `/info`）的顺序决定落地页；
- 票据无效、过期、已消费或目标用户状态异常时，页面弹错误通知（约 3 秒），**不跳转、不写登录态**，需重新换取票据；
- 票据在登录成功后立即一次性消费删除，重复点击同一链接会失败。

### path 路由目录（免登落地页取值清单）

`path` 没有服务端白名单，只要是前端注册过的路由都能跳；能否看到页面内容由**目标用户自己的菜单权限**决定。因此实施方应按目标用户的角色选 path，无权限的页面落地后可能出现空态或报错。系统未配置 404 兜底路由，**填写不存在的路由会得到空白页**，请以下列实际路由为准。

**1. 拼装规则**

| 页面类型 | 拼法 | 示例 |
|---|---|---|
| 门户页 | 直接写门户路由 | `/home`、`/info` |
| 后台管理页 | 固定前缀 `/system/` + 菜单路由 | `/system/perfconfirm` |
| 知识前台页 | 直接写前台路由（含动态 ID） | `/aimin`、`/knowview/{知识ID}` |

后台菜单路由与菜单 key 同构（如菜单 key 为 `/system/perfconfirm`，path 就填 `/system/perfconfirm`），可在系统「菜单权限」中核对完整 key。

**2. 常用落地页清单（基于当前版本，路由随版本演进，以目标系统实际菜单为准）**

| 用途 | path |
|---|---|
| 移动门户首页 | `/home` |
| 门户信息页（默认首页） | `/info` |
| 智能问答 | `/aimin` |
| 我的绩效 | `/system/perfconfirm` |
| 我的评价（待办任务） | `/system/perfetask` |
| 考核项目 | `/system/perfproject` |
| 考核周期 | `/system/perfcycle` |
| 目标管理 | `/system/perftarget` |
| 指标管理 | `/system/perfindicator` |
| 流程待办中心 | `/system/flowcenter/flowtask` |
| 流程发起中心 | `/system/flowcenter/flowstart` |
| 我发起的流程 | `/system/flowcenter/flowmine` |
| 员工管理 | `/system/hremproster` |
| 岗位管理 | `/system/hrposition` |
| 账户管理 | `/system/localuser` |
| 组织机构 | `/system/localorg` |
| 知识管理 | `/system/skcknow` |

**3. 带动态 ID 的路由**

知识详情类路由含路径参数，需把 `:id` 替换为真实 32 位知识 ID：

```text
/knowview/{id}   知识浏览页，如 /knowview/019df0dd74867056a6b8c04c747d0736
/share/{id}      知识分享页，替换规则同上
```

扫码登录类路由（`/scan/:qrKey`、`/dingtalk-scan/:qrKey`）是登录流程内部页，不适合作为免登落地页，请勿使用。

**4. path 自带查询参数时必须 URL 编码**

免登入口只识别 `ticket`、`path` 两个 query 参数，若 path 自身还带 `?`/`&` 查询串，必须整体百分号编码，否则查询串会被切走、落到错误地址：

```text
# 错误写法：path 内的 ?tab=done 会被当成平级参数丢弃
.../sso/login?ticket=TICKET-xxx&path=/system/flowcenter/flowtask?tab=done

# 正确写法：path 值整体编码
.../sso/login?ticket=TICKET-xxx&path=%2Fsystem%2Fflowcenter%2Fflowtask%3Ftab%3Ddone
```

## 注意事项

- 调用方必须持有有效的 **Access Token**（通过 `/auth/token` 获取）。
- 调用方 IP 必须在服务账号的 **IP 白名单**中（白名单为空=不限制）。
- 目标用户（`key`）必须状态正常（state=1），且用户类型不属于接口用户（type=9）与授权超限降级用户（type=4）；普通系统用户、管理员用户均可作为免登目标。
- 目标用户登录名不存在时返回 code=0，msg=`目标用户不存在：<key>`；状态/类型不合规时 msg 为`登录用户状态异常state：<state>,type:<type>`（注意 state 后是全角冒号、type 前是半角逗号，以服务端实际文案为准）。
- Ticket 有效期为 **5 分钟（300 秒）**，且 **一次性使用**，使用后立即失效。
- 免登链接应通过安全渠道发送，避免公开暴露。
