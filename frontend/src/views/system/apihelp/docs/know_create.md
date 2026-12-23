# 知识创建/更新上传（/api/v1/know/upload）

## 接口说明

该接口通过 Bearer Token 验证接口用户身份，供外部系统**上传（新建）或更新知识**。会按该接口用户的**分类写入/创建权限**做校验，无权限的分类将被拒绝。当前版本审批模块已移除，**知识提交即发布，不产生审核任务**，返回的 `audit` 恒为 `false`。

新建与更新的定位优先级：

1. 传了 `id` → 直接作为更新目标；
2. 否则传了 `syncid` 且系统中已存在同 `syncid` 的知识 → 取其 id 更新（**幂等**）；
3. 都未命中 → 新建；新建时会把 `syncid` 写入知识，供下次定位。

**正文格式：**正文 `text` 支持 **HTML** 与 **Markdown** 两种格式，通过 `contentFormat` 参数指定（默认 `html`）。当 `contentFormat=md` 时，服务端会先把 markdown 解析并**转换成 HTML** 再保存（系统底层富文本为 HTML 格式）。Markdown 支持 CommonMark 及常用 GFM 扩展（表格、删除线、任务列表、自动链接）。

## 支持的 HTML 正文格式

系统底层富文本基于服务部编辑器规范（tiptap），提交 HTML 正文时请使用下列受支持的标签与结构；**不在列表内的标签或属性在网页渲染消毒时会被清理或忽略（后端原样保存）**。Markdown 正文会被转换为等价的 HTML，同样遵循此规范。

| 能力 | HTML 标签 / 结构 | 说明 |
|---|---|---|
| 段落 / 换行 | `<p>、<br>` | 普通段落与硬换行，段落是最基础的块级容器 |
| 标题 | `<h1> ~ <h3>` | 三级标题（仅支持 h1–h3） |
| 文本样式（标记） | `<strong>、<em>、<s>、<code>` | 加粗、斜体、删除线、行内代码 |
| 字体颜色 / 字号 | `<span style="color:...; font-size:...">` | 通过 span 的内联 style 设置文字颜色与字号（font-size 建议用 px） |
| 引用 | `<blockquote>` | 引用块 |
| 列表 | `<ul>、<ol>、<li>` | 无序列表、有序列表及列表项 |
| 分割线 | `<hr>` | 水平分割线 |
| 超链接 | `<a href="...">` | 链接；默认不自动跳转（openOnClick=false） |
| 图片 | `<img src="/farm2/api/files/download/{附件id}" width height>` | src 指向**浏览器侧**附件下载地址（带系统 context-path，用户在网页打开正文时可直接加载，无需 Bearer 头）；附件 id 由附件上传接口返回；可选 width/height 属性。注意不要写成开放 API 的 `/api/v1/file/download/...`——那条路径要 Bearer 认证，浏览器渲染正文图片时无法访问 |
| 代码块 | `<pre><code>` | 带语法高亮的代码块，通过 class="language-语言名" 指定语言（如 language-java） |
| 表格 | `<table><tr><td>/<th>` | 支持表头、单元格合并（rowspan/colspan）、列宽（colwidth/width）、单元格对齐（data-text-align 等） |
| 附件（文件） | `<div class="skc-file" fileid="{附件id}"><img src="图标"><div>文件名</div></div>` | 文件下载卡片。外层 div 的 fileid 关联附件 id，内层 img 为文件图标、内层 div 为文件名（详见下方结构示例） |
| 链接卡片 | `<div class="skc-link-card">…<span class="skc-link">url</span></div>` | 链接卡片，内含图片、class="skc-text" 标题与 class="skc-link" 链接地址 |

- 正文应为 HTML **片段**（body 内的内容），无需 `<html>`/`<body>` 等外层标签。
- 颜色、字号等样式统一写在 `<span>` 的内联 `style` 上；不支持外部 CSS、`<style>` 标签与脚本。
- **安全口径**：后端保存时原样存储 HTML（不做标签白名单清洗），真正的消毒发生在网页渲染侧（DOMPurify 白名单）：`<script>`、内联事件（on*）、iframe/form 等危险标签与属性渲染时会被剥离，不会执行；标题在渲染白名单内支持到 h6，但编辑器只生成 h1–h3、目录也只提取 h1–h3，建议正文只用 h1–h3。
- 知识保存时会解析正文里的附件引用（img/video/audio 的 src、div 的 fileid），把对应临时附件自动挂载并转正，这是开放接口挂载知识附件的唯一通道。

## 图片与附件的引用方式（重要）

正文中引用图片、附件、音视频前，需先调用**附件上传接口** `/api/v1/file/upload` 上传文件，拿到返回的**附件 id**（`data.id`），再按下列结构写入正文。不同资源的引用方式不同：

- **图片**：`<img>` 的 `src` 指向**浏览器侧**附件下载地址 `/farm2/api/files/download/{附件id}`（系统 context-path 下的网页下载链路，区别于要 Bearer 头的开放 API `/api/v1/file/download/{fileId}`，两者用途不同，正文内嵌一律用前者）；
- **附件（文件）**：用 `<div class="skc-file">` 容器，通过 `fileid` 属性关联附件 id，内部 `<img>` 仅为文件图标、`<div>` 为文件名；知识保存后该附件随知识挂载为知识附件（KNOW_FILE），即可通过开放 API 下载；
- **音视频**：`<video>`/`<audio>` 的 `src` 同样指向 `/farm2/api/files/download/{附件id}`。

### 结构示例

```html
<!-- 图片：src 指向附件下载地址 -->
<img src="/farm2/api/files/download/019f2a789e7b72369b8138c0ea8ef6be" width="600" />

<!-- 附件（文件下载卡片）：靠外层 div 的 fileid 关联附件，img 只是文件图标 -->
<div class="skc-file" fileid="019f2a789e7b72369b8138c0ea8ef6be" style="text-align: center;">
  <img src="/icon/file.png" />
  <div style="text-align: center;">产品说明书.pdf</div>
</div>

<!-- 视频：video 的 src 指向附件下载地址，用 video-wrapper 包裹 -->
<div class="video-wrapper">
  <video src="/farm2/api/files/download/019f2a795c867d5d8b0570985d59d9ca" controls></video>
</div>

<!-- 音频：结构同视频，内层为 audio -->
<div class="video-wrapper">
  <audio src="/farm2/api/files/download/019f2a795c867d5d8b0570985d59d9ca" controls></audio>
</div>
```

其中 `{附件id}`、`fileid` 请替换为附件上传接口返回的真实 id。附件容器 `skc-file` 内 `<img>` 的 `src` 为文件图标（如 `/icon/file.png`），真正标识文件的是外层 `<div>` 上的 `fileid` 属性。

## 请求信息

| 项 | 值 |
|---|---|
| 方法 | POST |
| 路径 | `/api/v1/know/upload` |
| Content-Type | `application/json` |
| 认证方式 | `Authorization: Bearer <accessToken>`（需先调用 `/auth/token` 获取） |

## 认证示例

![Bearer Token 认证示意](/images/apihelp/api_token_bearer.png)

## 请求参数（Body）

| 参数名 | 必填 | 类型 | 说明 |
|---|---|---|---|
| id | 否 | string | 知识 id，可选。传了则直接作为更新目标 |
| syncid | 否 | string | 外部系统同步 id，可选。id 为空时用它定位已存在的知识（幂等），命中则更新、未命中则新建并写入 |
| title | 是 | string | 知识标题，必填，最大 256 字 |
| text | 是 | string | 正文，必填。格式由 contentFormat 指定：默认 html；为 md 时服务端会先转成 html 再保存 |
| contentFormat | 否 | string | 正文格式，可选，取值 html（默认）或 md，大小写不敏感。md 时按 markdown 解析并转成 html 后保存（系统底层富文本为 html） |
| typeIds | 是 | array | 所属分类 id 列表，必填，支持多选；作为写入权限校验对象，须对每个分类都有创建权限 |
| tagKeys | 否 | array | 标签 key 列表，可选；关联已有标签或按新标签处理 |
| docdescribe | 否 | string | 简述/摘要，可选，最大 512 字 |

## 返回字段说明（data）

| 字段名 | 类型 | 说明 |
|---|---|---|
| id | string | 知识 id（新建时为新生成的 id，更新时为目标知识 id） |
| versionId | string | 本次提交对应的知识版本 id |
| audit | boolean | 是否进入审核。当前版本审批模块已移除，**恒为 false**，知识提交即发布 |

## 请求示例（HTML 正文）

```json
{
  "syncid": "ext-sys-know-0001",
  "title": "安全生产管理规定",
  "text": "<p>本规定适用于公司所有生产经营场所……</p>",
  "contentFormat": "html",
  "docdescribe": "安全生产相关的管理制度说明",
  "typeIds": [
    "type-id-1",
    "type-id-2"
  ],
  "tagKeys": [
    "tag-key-1",
    "tag-key-2"
  ]
}
```

## 请求示例（Markdown 正文）

传 `contentFormat: "md"`，`text` 直接放 markdown 原文，服务端会转成 HTML 后保存。

```json
{
  "syncid": "ext-sys-know-0002",
  "title": "安全生产管理规定",
  "text": "# 安全生产管理规定\n\n## 一、总则\n\n- 本规定适用于**所有生产经营场所**\n- 各部门须严格执行\n\n| 项目 | 要求 |\n| --- | --- |\n| 巡检 | 每日一次 |",
  "contentFormat": "md",
  "docdescribe": "安全生产相关的管理制度说明",
  "typeIds": [
    "type-id-1",
    "type-id-2"
  ],
  "tagKeys": [
    "tag-key-1",
    "tag-key-2"
  ]
}
```

## 成功响应示例

```json
{
  "code": 1,
  "msg": "成功",
  "data": {
    "id": "know-id-001",
    "versionId": "version-id-001",
    "audit": false
  },
  "version": "farm2"
}
```

## 使用示例（curl）

```bash
curl -X POST http://your-api.com/farm2/api/v1/know/upload \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer YOUR_ACCESS_TOKEN" \
    -d '{
    "syncid": "ext-sys-know-0001",
    "title": "安全生产管理规定",
    "text": "<p>本规定适用于公司所有生产经营场所……</p>",
    "docdescribe": "安全生产相关的管理制度说明",
    "typeIds": ["type-id-1", "type-id-2"],
    "tagKeys": ["tag-key-1", "tag-key-2"]
    }'
```

## 注意事项

- 调用者持有效访问令牌且来源 IP 在白名单内即可（服务端不强制用户类型，最佳实践仍为专用“接口用户”账号，userType=9）。
- `title`、`text`、`typeIds` 为必填；`title` 最大 256 字，`docdescribe` 最大 512 字。
- 正文 `text` 默认按 **HTML** 处理；如需提交 **Markdown**，请设置 `contentFormat="md"`，服务端会自动转成 HTML 后保存。
- `typeIds` 为写入权限校验对象，接口用户须对**其中每一个分类**都有创建权限，否则整体拒绝。
- 更新时若接口用户对该知识**无删除权限**，则不允许改动其分类与编辑权限信息（分类字段将被忽略）。
- 当前版本无审核环节，提交成功即对外可见，`audit` 恒为 `false`。
- 推荐外部系统始终传 `syncid`，以获得幂等的“新建 or 更新”语义，避免重复创建。
- `tagKeys` 会以系统标签格式化：命中已有标签则关联，未命中按新标签处理。该自动建标签走知识保存链路，**不受**标签管理写接口开关（`farm2.config.openapi.tag.able`）影响；自动建标签的归类与权限以系统配置为准，建议优先使用 `/tag/query` 查到的既有 tagkey。
