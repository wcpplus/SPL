# 附件上传（/api/v1/file/upload）

## 接口说明

该接口通过 Bearer Token 验证接口用户身份，供外部系统**上传附件文件**。以 `multipart/form-data` 提交，表单字段名固定为 `file`；服务端对文件做类型/大小校验后，返回附件元数据（含**附件 id**）。

> 本接口**只做暂存、不做持久化**：上传成功后附件为**临时附件**（`state=0`）。真正的持久化由后续**业务功能**完成——业务保存数据时会将附件**转正**（`state=1`）并写入注册关系；**未被任何业务转正**的临时附件会被系统定时任务**自动清理**。

典型用法：先调用本接口上传附件拿到 `data.id`，再把该 id 作为参数提交到对应的业务接口，由业务功能完成附件的正式持久化。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/file/upload` |
| Content-Type | `multipart/form-data` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Form Data）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| file | 是 | file | 待上传的附件文件，multipart/form-data 表单字段名固定为 file，不能为空 |

## 返回字段说明（data）

| 字段名 | 类型 | 说明 |
|---|---|---|
| id | string | 附件 id（临时附件），供业务功能持久化时引用 |
| title | string | 附件标题，默认取原始文件名 |
| filename | string | 服务端存储文件名 |
| exname | string | 扩展名（不含点，小写） |
| filesize | long | 文件字节大小 |
| relativepath | string | 相对存储路径 |
| resourcekey | string | 资源存储 key |
| state | string | 附件状态：0=临时（未持久化），1=已转正持久化 |
| ctime | string | 上传时间 yyyyMMddHHmmss |
| cuserkey | string | 上传人 key |

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "id": "file-id-001",
    "title": "document.pdf",
    "filename": "a1b2c3d4.pdf",
    "exname": "pdf",
    "filesize": 204800,
    "relativepath": "2026/07/04",
    "resourcekey": "default",
    "state": "0",
    "ctime": "20260704120000",
    "cuserkey": "api-user-key"
  },
  "version": "farm2"
}
```

## 失败响应示例

```json
{
  "code": 0,
  "msg": "请上传文件",
  "data": null,
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/file/upload \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -F "file=@/path/to/local/document.pdf"
```

> `-F "file=@..."` 让 curl 以 `multipart/form-data` 方式提交本地文件，字段名必须是 `file`。

## 注意事项

- 调用者持有效访问令牌且来源 IP 在白名单内（最佳实践为“接口用户”账号，userType=9）。
- 表单字段名固定为 `file`，且不能为空文件，否则返回 `code=0` 且提示“请上传文件”。
- **扩展名白名单**（系统参数 `farm2.config.file.exnames` 可配，默认 22 个）：png、jpg、jpeg、zip、doc、docx、xls、xlsx、pdf、ppt、pptx、web、rar、txt、flv、mp3、mp4、dcr、gif、ico、ofd、md；不在名单内返回 `不允许的文件扩展名: <扩展名>`。
- **单文件大小上限**：系统参数 `farm2.config.file.length.max`，默认 501048576 字节（约 477 MB），超限返回 `文件超出最大限制: 477 MB`；外层 multipart 容器另有 2 GB 兜底限制。
- **本接口不做持久化**：返回的附件为临时附件（`state=0`），需由业务功能后续转正（state=1）才会正式保存。
- **临时件清理机制**：定时任务每天 02:40 执行（开关 `farm2.config.data.file.clear.auto` 默认开），物理删除 `state=0` 且创建时间早于“当前时间−保留天数”的附件，保留天数由 `farm2.config.file.clear.days` 控制、**默认 7 天**，每轮最多清理 5000 行。请在窗口期内用返回的 `id` 完成业务转正。
- **知识场景的唯一转正通道**：调 `/know/upload` 时把附件 id 写进正文 HTML——`<img src>` 自动挂载为知识图片、`<video>/<audio>` 挂载为媒体、`<div fileid="...">` 挂载为知识附件（KNOW_FILE）；知识保存即自动转正，开放接口没有单独的附件挂载参数。
- `title` 默认取上传文件的原始文件名。
- 该接口为 `multipart/form-data` 请求，与其它 JSON 接口不同，注意区分。
