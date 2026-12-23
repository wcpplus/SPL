# 接入指南与全局约定

本篇是全部开放接口（`/api/v1/**`）的公共约定，调用任何具体接口前建议先读完本篇。各接口文档只描述自身差异，不再重复这里的规则。

## 1. 基础地址（base URL）

开放接口的完整 URL = `部署域名（含端口）` + 系统 context-path（固定 `/farm2`） + 接口路径。

```text
https://<部署主机>[:端口]/farm2/api/v1/<接口路径>
```

- 部署主机、端口与协议（http/https）由实施方在交付时提供，各篇示例里的 `http://your-api.com` 仅为占位，不是真实地址。
- 前端门户地址与 API 地址可能不同源，免登链接（见 SSO 篇）使用的是**门户地址**，由实施方另行提供。
- 系统强制 UTF-8 编码（含请求与响应），JSON 请求体请按 UTF-8 发送。

## 2. 认证与令牌生命周期

1. 用接口账号（用户类型=接口用户，`type=9`）调 `POST /api/v1/auth/token`，凭账号名、密码、系统共享密钥换取访问令牌；
2. 后续请求统一带头：`Authorization: Bearer <accessToken>`；
3. 令牌有效期 **1800 秒（30 分钟）**，无 refresh token 机制，过期后重新调用 `/auth/token` 换发；重复换发不作废旧令牌，同一账号可同时持有多个有效令牌；
4. 每个接口账号可配置 **IP 白名单**，白名单为空=不限制来源 IP；
5. 鉴权失败统一收口为 HTTP 200 + `code=0`（见下节），调用方应把 `code!=1` 作为令牌失效的兜底重换信号。

## 3. 统一响应信封

所有接口共用同一个信封；文件下载成功时返回字节流，但失败时仍返回本信封：

```json
{
  "code": 1,
  "msg": "成功",
  "data": { },
  "version": "farm2"
}
```

| code | 含义 | 调用方处理 |
|---|---|---|
| 1 | 成功 | 读 `data` |
| 0 | 失败（含鉴权失败、参数形状错误、业务硬失败） | 看 `msg`；部分接口的请求级失败在 `data.errorCode` 给机器码 |
| 2 | 警告（目前仅绩效推送：部分行成功，也可能整批行全失败） | 业务生效情况必须读 `data` 内 total/success/fail/errors 明细判断，不能假设总有成功行 |

要点：

- **HTTP 状态码恒为 200**（含附件下载的各类失败），成败看信封 `code`，不要只按 HTTP 状态码判断；
- 错误响应不回显令牌、IP 与异常堆栈，`msg` 是可直接展示/回喂给 AI 的安全中文文案（少数鉴权文案为英文固定串）；
- `data` 可能为 `null`（无数据的成功或失败场景）。

## 4. 时间与分页约定

### 4.1 时间格式

| 形态 | 格式 | 典型字段 |
|---|---|---|
| 日期 | 8 位 `yyyyMMdd`，如 `20261207` | occurDate、beginDate/endDate |
| 时间戳 | 14 位 `yyyyMMddHHmmss`，如 `20261207163000` | 消息 startTime/endTime、ctime、etime、issuedAt、RECEIVETIME |

日期区间一律为闭区间，允许只传一端。

### 4.2 分页参数对照（同名参数在不同接口默认值不同，以本表为准）

| 接口 | 参数名 | 缺省值 | 下限兜底 | 上限 |
|---|---|---|---|---|
| 知识全文检索 search、分类知识 typeknows | page / pagesize | page=1，pagesize=10 | pagesize<5 按 10 | 无硬上限 |
| 分类查询 type/query、标签查询 tag/query | page / pagesize | page=1，pagesize=20 | pagesize<5 按 20 | pagesize>200 按 200 |
| 消息查询 msg/query | page / pagesize | page=1，pagesize=20 | page≤0 按 1；pagesize≤0 按 20（无 <5 兜底，1–4 原样生效） | 100（>100 截断为 100） |
| 绩效数据查询 perf/values/query | page / **pageSize**（驼峰） | page=1，pageSize=20 | 无 <5 兜底，传 1–4 原样生效；传 0/负数才兜为 1 | 500 |

注意绩效查询的参数名是驼峰 `pageSize`，其余接口是小写 `pagesize`，勿混用。`page` 一律从 1 开始。知识检索系（search/typeknows）没有服务端 pagesize 硬上限，调用方应自行控制取值。

## 5. 接口账号与用户类型

| type 值 | 含义 |
|---|---|
| 1 | 系统用户 |
| 3 | 超级管理员用户 |
| 4 | 授权超限降级用户（不可作为 SSO 免登目标） |
| 9 | 接口用户（开放接口专用账号） |

- `/auth/token` 本身不校验用户类型，但机构/用户同步类接口在服务端强制 `type=9`，其余接口只认令牌；最佳实践是开放接口全程使用专用接口用户；
- 接口用户之间数据隔离：同步进来的机构/用户记录创建者（CUSERKEY）为当前接口账号登录名，删除/清理只作用于本账号创建的数据。
- `/user/sync`、`/user/update` 新建用户的默认值（接口只收 name/loginName/orgCode 三个字段）：STATE 置 `1`（可用）、TYPE 置 `1`（系统用户）；不传密码，服务端取系统参数 `farm2.config.password.default` 作为初始密码加密入库，该参数默认值为 `111111`，部署方可改。同步出来的用户可凭该初始密码登录网页端。

### 5.1 各域 state 取值不同，勿跨域套用

`state` 在不同业务域语义完全不同，对接时按所属接口理解：

| 业务域 | 取值 |
|---|---|
| 用户 | `1` 可用、`8` 停用、`9` 逻辑删除（用户域没有 0） |
| 附件 | `0` 临时（未转正）、`1` 已持久化转正 |
| 标签 / 知识分类 | `1` 启用、`0` 禁用 |
| 绩效池行 | `1` 有效（查询接口只返回有效行，软删行不外露） |

## 6. 限流与附件约束

- 绩效推送接口受 `perf_push` 频控场景约束，默认 **60 批/分钟/账号**，超限返回 code=0 + `RATE_LIMITED`；
- 附件扩展名白名单由参数 `farm2.config.file.exnames` 控制，默认 22 个（png/jpg/jpeg/zip/doc/docx/xls/xlsx/pdf/ppt/pptx/web/rar/txt/flv/mp3/mp4/dcr/gif/ico/ofd/md）；单文件大小上限由 `farm2.config.file.length.max` 控制，默认约 477 MB；
- 临时附件（state=0）每天 02:40 定时清理，仅删除创建时间早于保留天数（参数 `farm2.config.file.clear.days`，默认 7 天）的未转正附件；
- 绩效推送的批次号（batchId）与请求体哈希**持久化留存、无过期清理**，同号冲突/重放判断长期有效。

## 7. 两条文件下载链路（勿混用）

| 链路 | 路径形态 | 认证方式 | 用途 |
|---|---|---|---|
| 开放 API 下载 | `/farm2/api/v1/file/download/{fileId}` | Bearer Token | 程序调用下载附件原文件 |
| 浏览器侧下载 | `/farm2/api/files/download/{id}` | 网页登录会话 | 知识正文 HTML 内嵌图片/音视频/附件链接 |

在 know/upload 的正文 HTML 里只能写浏览器侧路径；写开放 API 路径会导致网页正文里的图片因缺少 Bearer 头而无法加载。

## 8. 开关控制与能力边界

- 知识分类管理、标签类别管理、标签管理三组写接口受系统参数（`farm2.config.openapi.type.able` / `farm2.config.openapi.tag.able`）控制，开关关闭时导航树与全量 MD 导出均不包含这些篇；需要时由管理员开启；
- 绩效推送的 `regKey` 可经 `POST /api/v1/perf/registers/query` 自助查询（仅返回当前账号白名单内的启用注册行，含推送约束）；机构主体所需的内部机构 ID 可经 `POST /api/v1/org/query` 用机构 code 换取，详见各接口篇；
- 考核方案包的完整格式定义通过 `GET /api/v1/perf/package/guide` 下载 Markdown 说明书获取。

## 9. 术语表

| 术语 | 含义 |
|---|---|
| 接口用户 | 用户类型 type=9 的专用账号，开放接口的调用身份 |
| 业务键 | 方案包内的人工可读标识（grpkey/unitkey/indkey/prokey 等），区别于库内 32 位 ID |
| regKey | 绩效数据注册行对外唯一键，绩效推送/查询的定位锚点 |
| 临时附件 | file/upload 产出的 state=0 附件，业务保存转正后才持久化 |
| 信封 | 所有 JSON 响应的统一外层结构 code/msg/data/version |
