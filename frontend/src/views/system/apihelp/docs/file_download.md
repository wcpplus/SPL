# 附件下载（/api/v1/file/download/{fileId}）

## 接口说明

该接口用于通过**附件 id** 下载知识附件的原文件。通过 Bearer Token 认证接口用户身份，权限规则：附件必须归属于**至少一个该接口用户具有阅读权限的知识**；不挂在任何知识上的孤儿附件不允许下载。**任何失败（令牌/IP 校验失败、附件不存在、无下载权限、内部异常）都不返回非 200 状态码，而是 HTTP 200 + 统一 JSON 信封（`code=0`）**；附件不存在与无权限返回完全相同的文案，调用方无法据响应区分 fileId 是否真实存在（防枚举探测）。

对大于 **100 MB** 的附件自动启用 `Range` 分段下载（支持断点续传），否则直接整文件输出。文件名取自 `ResourceFile.title`，`Content-Type` 为 `application/octet-stream`。

上游接口 `/api/v1/know/query/details` 返回的 `files[].fileId` 可直接用于此接口。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | GET |
| 路径 | `/api/v1/file/download/{fileId}` |
| 响应类型 | 成功：`application/octet-stream`（文件流）；失败：`application/json`（统一信封，`code=0`） |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 路径参数

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| fileId | 是 | string | 附件 id（即 SkcKnowFile.fileid 或 ResourceFile.id），可从 /api/v1/know/query/details 的 files[].fileId 拿到 |

## 响应说明

成功时该接口直接**输出文件二进制流**（不返回 JSON）。常见响应头：

| 响应头 | 说明 |
|---|---|
| Content-Type | 固定为 application/octet-stream |
| Content-Disposition | 小文件直出形态为 `attachment;fileName=<编码文件名>`（文件名按 GBK/ISO-8859-1 编码，无引号）；>100MB 的 Range 模式为带引号并附 `filename*=utf-8''` 的形态 |
| Content-Length | 文件字节大小（小文件直接输出时携带） |
| Accept-Ranges | bytes（大文件 Range 模式下返回） |
| Content-Range | 当请求带 Range 时返回，形如 bytes 0-1048575/52428800 |

异常情况**统一收口为 HTTP 200 + `code=0` 的 JSON 信封**（`data` 为 null），不再有容器错误页或非 200 状态码。按 `msg` 区分原因：

| msg 文案 | 触发场景 |
|---|---|
| 令牌校验失败或来源 IP 未授权 | 未带/失效令牌、来源 IP 不在白名单、接口账号无效或停用 |
| 附件不存在或无下载权限 | fileId 不存在、孤儿附件、或接口用户对附件归属知识无阅读权限（三类同文案） |
| 附件下载失败，请稍后重试 | 服务端未预期异常（真实原因仅记服务端日志，不随响应外泄） |

响应体不包含 token、IP、fileId 与服务器本地路径。调用方应按 `Content-Type`（或直接解析 JSON）判断本次拿到的是文件流还是错误信封。

## 使用示例（curl）

```bash
curl -X GET http://your-api.com/farm2/api/v1/file/download/file-id-001 \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -O -J
```

> `-O -J` 让 curl 按服务器返回的 `Content-Disposition` 文件名保存到本地。

## 使用示例（断点续传 / 分段下载）

```bash
curl -X GET http://your-api.com/farm2/api/v1/file/download/big-file-id \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -H "Range: bytes=0-1048575" \
    -o part1.bin
```

> 附件 > 100 MB 时服务端自动启用 Range 分段下载，客户端可携带 `Range: bytes=start-end` 获取指定区间的字节。

![附件下载与分段下载示意](/images/apihelp/api_file_download.png)

## 注意事项

- 调用者持有有效访问令牌且通过 IP 白名单即可（接口用户类型限制只在机构/用户同步类接口服务端强制，最佳实践仍是仅使用“接口用户”账号）。
- `fileId` 不存在时不返回 404，而是 HTTP 200 + code=0，msg 为「附件不存在或无下载权限」，响应体不回显 fileId。
- 权限校验规则：附件必须挂载在至少一个接口用户**有阅读权限的知识**上；**孤儿附件**（不挂在任何知识上）**不允许下载**。
- 权限校验失败与附件不存在返回**完全相同**的响应（HTTP 200 + code=0 + 同一 msg），这是有意的防枚举设计；请不要按 HTTP 403 分支处理，历史版本的 403 行为已废止。
- 大文件（> 100 MB）自动启用 `Range` 分段下载，客户端可发送 `Range` 请求头实现断点续传。
- 响应 `Content-Type` 固定为 `application/octet-stream`；具体 MIME 由调用方根据扩展名判断。
- 该接口与 `GET /perf/package/guide` 是少数 GET 请求（方便浏览器/下载工具直接访问）；分类/标签管理类接口含 PUT/DELETE，其余业务接口多为 POST，方法以各篇端点表为准。
