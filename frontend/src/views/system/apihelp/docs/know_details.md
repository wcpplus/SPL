# 知识详情列表（/api/v1/know/query/details）

## 接口说明

该接口通过一组知识 id 批量获取知识详情，**一次最多 50 条**，超出会被截断。接口用户无阅读权限或知识不存在的条目会被**静默跳过**（不报错、不出现在返回中）。

返回内容包括：知识标题、简述、**正文 HTML**（与 web 端 `/api/wknow/view` 一致，含图片/附件链接）、当前版本 id、创建/更新/发布时间、检索号、标签、分类、当前版本的附件列表；**不含任何人员相关字段**。

拿到 `files[].fileId` 后，调用方可通过 `/api/v1/file/download/{fileId}` 下载附件原文件（开放 API 链路，需 Bearer 头）。

> 注意区分两条下载链路：**程序调用下载**用 `/api/v1/file/download/{fileId}`（要 Bearer Token）；**正文 HTML 内嵌**的图片/附件链接用 `/farm2/api/files/download/{id}`（系统 context-path 下的浏览器链路，网页打开正文时直接可访问）。`text` 字段里出现的是后者，不要混用。同一个附件 id 在知识保存转正后，两条链路都能取到文件：浏览器链路供网页渲染，开放 API 链路供程序凭令牌拉取。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/know/query/details` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| knowIds | 是 | string[] | 知识 id 列表，最多 50 个（超出会被截断）；无权限或不存在的条目会被静默跳过 |

## 返回字段说明（每个详情项）

| 字段名 | 类型 | 说明 |
|---|---|---|
| id | string | 知识 id |
| title | string | 知识标题 |
| docdescribe | string | 知识简述（可能包含 html，可能为空） |
| text | string | 知识正文 HTML（含图片/附件链接的渲染版本） |
| versionId | string | 知识当前版本 id |
| source | string | 来源 |
| ctime | string | 创建时间，格式 yyyyMMddHHmmss |
| etime | string | 最近更新时间，格式 yyyyMMddHHmmss |
| pubtime | string | 发布时间，格式 yyyyMMddHHmmss |
| sno | int | 检索号 |
| tagKeys | string | 标签 keys，多个以英文逗号分隔 |
| tagTitles | string | 标签名称，多个以英文逗号分隔 |
| typeIds | string | 分类 id 路径，多个以英文逗号分隔 |
| typeTitles | string | 分类名称路径，多个以英文逗号分隔 |
| files | ApiFileInfoDto[] | 当前版本的"知识附件"列表（不含正文内嵌图片/媒体） |

## files 数组项字段（ApiFileInfoDto）

| 字段名 | 类型 | 说明 |
|---|---|---|
| fileId | string | 附件 id，可通过 /api/v1/file/download/{fileId} 下载原文件 |
| title | string | 附件标题（与上传时原文件名基本一致） |
| filename | string | 实际存储的文件名（含扩展名） |
| exname | string | 扩展名（不含点，全小写，如 pdf / docx / mp4） |
| filesize | long | 文件字节大小 |
| ctime | string | 上传时间，格式 yyyyMMddHHmmss |

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": [
    {
      "id": "know-id-001",
      "title": "安全生产管理规定",
      "docdescribe": "<p>本规定适用于公司所有生产经营场所</p>",
      "text": "<div><p>第一条 ...</p><p><a href=\"/farm2/api/files/download/file-id-aaa\">附件1</a></p></div>",
      "versionId": "version-id-x",
      "source": "内部文件",
      "ctime": "20240501093000",
      "etime": "20240612153000",
      "pubtime": "20240601090000",
      "sno": 100023,
      "tagKeys": "tag-key-1,tag-key-2",
      "tagTitles": "安全,生产",
      "typeIds": "type-001,type-001-01",
      "typeTitles": "制度/安全管理",
      "files": [
        {
          "fileId": "file-id-aaa",
          "title": "附件1.pdf",
          "filename": "attach1.pdf",
          "exname": "pdf",
          "filesize": 102400,
          "ctime": "20240501093030"
        }
      ]
    }
  ],
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/know/query/details \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "knowIds": ["know-id-001", "know-id-002"]
    }'
```

![知识详情查询示意](/images/apihelp/api_know_details.png)

## 注意事项

- 调用者持有效访问令牌且通过 IP 白名单即可（服务端不强制用户类型，最佳实践仍为专用“接口用户”账号）。
- `knowIds` 为**必填**，为空将抛出 `knowIds is required` 错误。
- 单次调用最多返回 **50** 条详情，超出部分被截断；调用前 id 会自动去重。
- 对接口用户**无阅读权限**或不存在的知识会被**静默跳过**，不出现在返回中、不会报错。
- `text` 字段为渲染版正文 HTML（含图片/附件 url），与 web 端展示一致。
- `files` 仅包含 `type=KNOW_FILE` 的“知识附件”，不含正文内嵌的图片/媒体/主文档。
- 所有时间字段统一格式：`yyyyMMddHHmmss`。
- 响应**不包含任何人员字段**（如 cuserkey、euserkey 等）。
