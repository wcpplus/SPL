<div align="center">

# SPL人力资源管理系统

**让组织、人才与绩效管理形成闭环**

组织人事 · 绩效闭环 · 流程审批 · 知识协同 · AI 辅助

[![Java](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Vue](https://img.shields.io/badge/Vue-3-4FC08D?style=flat-square&logo=vuedotjs&logoColor=white)](https://vuejs.org/)
[![TypeScript](https://img.shields.io/badge/TypeScript-5-3178C6?style=flat-square&logo=typescript&logoColor=white)](https://www.typescriptlang.org/)
[![Vite](https://img.shields.io/badge/Vite-6-646CFF?style=flat-square&logo=vite&logoColor=white)](https://vite.dev/)
[![MySQL](https://img.shields.io/badge/MySQL-8-4479A1?style=flat-square&logo=mysql&logoColor=white)](https://www.mysql.com/)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue?style=flat-square)](./LICENSE)

[项目简介](#intro) · [下载与交流](#download) · [界面预览](#preview) · [功能特性](#features) · [技术栈](#tech-stack) · [系统架构](#architecture) · [快速开始](#quick-start) · [目录结构](#structure) · [常见问题](#faq) · [开源协议](#license)

[![一键安装包下载](https://img.shields.io/badge/📦_一键安装包-加QQ群获取-FF6A00?style=for-the-badge&logo=tencentqq&logoColor=white)](https://qm.qq.com/q/dSVPA4h5p6)
[![产品交流群](https://img.shields.io/badge/💬_产品交流群-点击加入-12B7F5?style=for-the-badge&logo=tencentqq&logoColor=white)](https://qm.qq.com/q/7MsLURVyIE)
[![官方网站](https://img.shields.io/badge/🌐_官方网站-skc.wcpknow.com-1F6FEB?style=for-the-badge)](http://skc.wcpknow.com/spl)

</div>

---

<a id="intro"></a>

## 📌 项目简介

**SPL人力资源管理系统**（以下简称 **SPL**）是一款面向企业人力资源全业务场景的一体化管理系统。

当前开源基线以绩效闭环为核心，已经具备组织权限、人事基础、流程表单、知识内容、AI 应用、搜索和系统管理等能力。未来，SPL 将持续扩展人力资源业务域，逐步形成覆盖员工全生命周期的一体化平台。

本仓库采用**前后端分离 + 后端 Maven 多模块**结构：前端按页面、组件和状态管理拆分，后端按业务领域划分模块，便于阅读、调试和二次开发。

> 🚧 项目正在持续迭代，部分业务能力和配套文档仍在完善中。欢迎通过 [Issue](https://gitee.com/macplus/OSPL/issues) 反馈问题，或提交 Pull Request 参与共建。

---

<a id="download"></a>

## 📦 下载与交流

不想本地编译、想直接体验一键安装包，或者希望和官方及其他用户交流，都可以通过下面的入口找到我们：

| 入口 | 用途说明 | 直达链接 |
| :--- | :--- | :--- |
| 📦 **一键安装包下载** | 加入 QQ 群 **【SPL资源下载】**，在群文件 / 群公告中获取一键安装包及配套资源 | [点击加入 QQ 群【SPL资源下载】](https://qm.qq.com/q/dSVPA4h5p6) |
| 💬 **产品交流群** | 加入 QQ 群 **【SPL产品交流群】**，交流产品使用、反馈问题、提出功能建议 | [点击加入 QQ 群【SPL产品交流群】](https://qm.qq.com/q/7MsLURVyIE) |
| 🌐 **官方网站** | 了解产品介绍、最新动态与更多官方资源 | [http://skc.wcpknow.com/spl](http://skc.wcpknow.com/spl) |

> 💡 小提示：QQ 加群链接需要在安装了 QQ 的电脑或手机上打开；如果点击没有反应，可以把链接复制到浏览器地址栏打开，或直接在 QQ 中搜索对应的群名申请加入。

---

<a id="preview"></a>

## 🖼️ 界面预览

<p align="center">
  <img src="docs/imgs/hr-dashboard.jpg" alt="SPL HR 数据看板" width="100%">
  <br>
  <sub><b>HR 数据看板</b>：人员结构、绩效概览与待办事项集中呈现</sub>
</p>

### 🎯 绩效闭环与人才发展

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/imgs/performance-dashboard.jpg" alt="绩效数据看板" width="100%">
      <br><sub><b>绩效数据看板</b>：掌握考核进展与结果分布</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/imgs/company-goals.jpg" alt="企业目标分解" width="100%">
      <br><sub><b>企业目标分解</b>：让组织目标层层承接、清晰可见</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="docs/imgs/performance-cycle-management.jpg" alt="考核周期管理" width="100%">
      <br><sub><b>考核周期管理</b>：统一管理考核节奏与执行过程</sub>
    </td>
    <td align="center">
      <img src="docs/imgs/talent-review.jpg" alt="人才盘点" width="100%">
      <br><sub><b>人才盘点</b>：辅助人才评估与梯队建设</sub>
    </td>
  </tr>
</table>

### 🔁 流程、AI 与员工协同

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/imgs/workflow-designer.jpg" alt="工作流设计器" width="100%">
      <br><sub><b>工作流设计器</b>：可视化配置业务流程与审批节点</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/imgs/ai-agent-flow.jpg" alt="AI 应用流程编排" width="100%">
      <br><sub><b>AI 应用编排</b>：将模型、智能体与业务流程连接起来</sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="docs/imgs/employee-workbench.jpg" alt="员工工作台" width="100%">
      <br><sub><b>员工工作台</b>：待办、消息、知识与常用入口一屏掌握</sub>
    </td>
    <td align="center">
      <img src="docs/imgs/user-detail.jpg" alt="员工用户详情" width="100%">
      <br><sub><b>员工与用户详情</b>：集中查看人员资料、角色与相关信息</sub>
    </td>
  </tr>
</table>

### 📱 移动端视图

<p align="center">
  <img src="docs/imgs/mobile-hr-dashboard.jpg" alt="移动端 HR 视图" width="300">
  &nbsp;&nbsp;&nbsp;&nbsp;
  <img src="docs/imgs/mobile-employee-workbench.jpg" alt="移动端员工视图" width="300">
  <br>
  <sub><b>移动端 HR 视图与员工视图</b>：随时随地处理待办、查看人事与绩效信息</sub>
</p>

---

<a id="features"></a>

## ✨ 功能特性

| 能力板块 | 当前基础能力 | 主要后端模块 |
| :--- | :--- | :--- |
| 🧑‍💼 **组织与权限** | 机构、用户、角色、权限、用户角色、在线用户等管理 | `farm2-base`、`farm2-auth` |
| 🗂️ **人事基础** | 职等职级、职务序列、人事相关流程与提醒等能力 | `farm2-hr` |
| 🎯 **绩效闭环** | 绩效窗口、点评面谈、结果计算、结果发布与相关事件处理 | `farm2-perf` |
| 🔁 **流程与表单** | 流程定义、表单定义、流程发起、待办、已办和实例管理 | `farm2-flow`、`farm2-form` |
| 📚 **知识与文件** | 知识分类、文档页面、标签、附件和文件在线预览 | `farm2-know`、`farm2-files` |
| 🤖 **AI 应用** | 模型接入、AI 应用与流程编排、智能体对话和流式输出 | `farm2-ai` |
| 🔎 **搜索与报表** | 站内内容检索，默认使用 Lucene，可选 Elasticsearch；提供报表能力 | `farm2-search`、`farm2-report` |
| 🔌 **开放与集成** | 开放接口，以及钉钉、企业微信等平台数据对接，按实际配置启用 | `farm2-openplatform`、`farm2-external` |
| ⚙️ **系统管理** | 字典、参数、缓存、资源文件、事件日志和接口文档等 | `farm2-main` 及相关基础模块 |

> 不同部署环境中启用的菜单和能力可能不同，请以实际初始化的数据库、角色权限和系统配置为准。

---

<a id="tech-stack"></a>

## 🧱 技术栈

| 分类 | 主要技术 |
| :--- | :--- |
| **后端** | Java 17、Spring Boot 3.4、Spring Security、MyBatis、Maven 多模块 |
| **鉴权与缓存** | JWT、Ehcache |
| **前端** | Vue 3、TypeScript、Vite 6、Element Plus、Pinia、Vue Router |
| **图表与编辑** | ECharts、Tiptap、Vue Flow、Markdown 相关组件 |
| **数据库** | MySQL 8 |
| **检索** | Lucene 9（默认）、Elasticsearch 8（可选） |
| **AI 与集成** | LangChain4j、大模型接口适配、开放平台对接 |

---

<a id="architecture"></a>

## 🏗️ 系统架构

整体采用前后端分离结构：

- **浏览器端**：Vue 3 单页应用，通过 HTTP 请求访问后端。
- **服务端**：Spring Boot 统一提供接口、鉴权、业务处理和定时任务。
- **数据层**：MySQL 存储业务数据；Lucene 或 Elasticsearch 提供检索能力。
- **扩展能力**：按配置接入 AI 模型、文件存储、报表和企业微信 / 钉钉等平台。

<p align="center">
  <img src="docs/imgs/system-architecture.png" alt="SPL人力资源管理系统总体架构图" width="100%">
</p>

<p align="center">
  <sub>上图为当前仓库的逻辑分层与主要模块示意，不代表必须采用多机部署。</sub>
  <br>
  <a href="docs/imgs/system-architecture.svg">查看 SVG 矢量版</a>
</p>

---

<a id="quick-start"></a>

## 🚀 快速开始

### 1. 环境要求

建议准备以下开发环境：

| 软件 | 版本建议 | 说明 |
| :--- | :--- | :--- |
| JDK | **17** | 后端编译与运行 |
| Maven | **3.8+** | 后端依赖构建 |
| Node.js | **18+，建议 20+** | 前端依赖安装与开发 |
| npm | 随 Node.js 安装 | 也可使用团队习惯的包管理工具，但需注意锁文件 |
| MySQL | **8.x** | 业务数据库 |

Elasticsearch、AI 模型和企业微信 / 钉钉等属于可选能力，初次本地启动无需全部配置。

### 2. 获取代码

```bash
git clone https://gitee.com/macplus/OSPL.git
cd OSPL
```

### 3. 初始化数据库

全新环境可以先导入 `sql/spl.sql`。该脚本会创建并使用 `spl` 数据库，同时包含表结构和基础数据：

```bash
mysql -u root -p < sql/spl.sql
```

然后根据实际需要决定是否执行 `sql/init.sql`：

- `init.sql` 是补充种子数据，并非所有新环境都必须执行。
- 该文件开头明确要求：**先执行文件末尾的“碰撞预检”，确认全部返回 0 行后再执行本文件**。请务必按文件头说明操作，避免与已有数据发生冲突。
- `sql/update/` 中的脚本用于旧版本逐级升级，**全新安装不要把这些升级脚本依次全部执行**。

### 4. 修改后端数据库配置

配置文件位置：

```text
backend/src/farm2-main/src/main/resources/jdbc.properties
```

请重点检查以下三项：

```properties
spring.datasource.url=jdbc:mysql://127.0.0.1:3306/spl?useUnicode=true&characterEncoding=utf-8&connectTimeout=10000&socketTimeout=60000&tcpKeepAlive=true
spring.datasource.username=root
spring.datasource.password=你的数据库密码
```

> ⚠️ 仓库示例中的数据库名是 `spl_trunk`，而 `spl.sql` 默认创建的是 `spl`。如果启动时报数据库不存在，请先将连接 URL 中的库名改成实际使用的数据库名。

如涉及文件存储、检索、AI 模型或第三方平台，请同时检查 `farm2-main/src/main/resources/` 下的其他配置文件及系统后台参数。不要把真实密码、密钥或令牌提交到仓库。

### 5. 启动后端

在根 `pom.xml` 所在目录执行：

```bash
cd backend/src
mvn clean install -DskipTests
mvn -pl farm2-main spring-boot:run
```

也可以使用 IDE 直接运行主启动类：

```text
org.farm2.main.AppMain
```

默认后端地址为：

```text
http://localhost:8180/farm2
```

### 6. 配置并启动前端

前端接口地址在 `frontend/index.html` 中配置。找到 `#app` 元素的 `data-config-base-url`：

```html
<div
  id="app"
  data-config-base-url="http://127.0.0.1:8180/farm2/"
  data-config-auth-jwt-model="local"
  data-config-xss-filter="true"
></div>
```

如果后端不在本机，或者端口、上下文路径不同，请将该地址改为实际后端地址，**建议保留末尾的 `/`**。

然后安装依赖并启动开发服务器：

```bash
cd frontend
npm install
npm run dev
```

浏览器访问：

```text
http://localhost:5173
```

> 🔐 初始管理员账号和密码请以实际交付或部署说明为准。首次登录后请及时修改默认密码；生产环境还应更换数据库口令及其他敏感配置。

---

## 🧰 常用命令

### 后端

在 `backend/src` 目录执行：

```bash
# 编译全部模块并运行测试
mvn clean install

# 跳过测试打包
mvn clean package -DskipTests

# 运行测试
mvn test

# 启动主应用
mvn -pl farm2-main spring-boot:run
```

### 前端

在 `frontend` 目录执行：

```bash
# 本地开发
npm run dev

# 类型检查
npm run type-check

# 类型检查 + 生产构建
npm run build

# 仅执行生产构建
npm run build-only

# 预览生产构建
npm run preview

# 代码检查并自动修复
npm run lint
```

构建产物位于 `frontend/dist/`，后端各模块产物位于各自的 `target/` 目录；这些文件已通过 `.gitignore` 忽略，不应提交到仓库。

---

<a id="structure"></a>

## 📁 目录结构

```text
OSPL/
├── backend/
│   ├── src/                         # Maven 根工程及各业务模块
│   │   ├── farm2-main/              # 主启动模块、全局配置
│   │   ├── farm2-base/              # 机构、用户、角色等基础能力
│   │   ├── farm2-auth/              # 登录认证与权限控制
│   │   ├── farm2-hr/                # 人事基础业务
│   │   ├── farm2-perf/              # 绩效管理核心模块
│   │   ├── farm2-flow/              # 流程中心
│   │   ├── farm2-form/              # 表单定义与相关能力
│   │   ├── farm2-know/              # 知识、文档与分类
│   │   ├── farm2-ai/                # AI 应用、模型与智能体能力
│   │   ├── farm2-search/            # Lucene / Elasticsearch 检索
│   │   ├── farm2-files/             # 文件与附件
│   │   ├── farm2-openplatform/      # 钉钉、企业微信等开放平台接入
│   │   └── ...                      # 其他业务、报表和支撑模块
│   └── collision-test/              # 数据碰撞检测相关内容
├── frontend/
│   ├── public/                      # 静态资源、PDF 预览等
│   └── src/
│       ├── views/                   # 业务页面
│       │   ├── back_console/        # 后台管理与业务配置
│       │   ├── flowcenter/          # 流程中心
│       │   ├── system/              # 系统管理
│       │   ├── web_page/            # 知识、搜索、AI、个人中心等页面
│       │   └── login/               # 登录页面
│       ├── components/              # 公共组件
│       ├── router/                  # 路由配置
│       ├── store/                   # Pinia 状态管理
│       ├── service/                 # 接口请求与服务封装
│       └── assets/                  # 样式、图片等资源
├── docs/
│   └── imgs/                        # README 系统截图与架构图（PNG / SVG）
├── sql/
│   ├── spl.sql                      # 数据库结构与基础数据
│   ├── init.sql                     # 可选补充种子数据
│   └── update/                      # 旧版本逐级升级脚本
├── LICENSE                          # AGPL-3.0 开源许可证
└── README.md
```

---

<a id="faq"></a>

## ❓ 常见问题

### 1. 后端启动时提示数据库连接失败或数据库不存在

优先检查：

1. MySQL 是否已启动，端口是否为 `3306`；
2. `jdbc.properties` 中的数据库名是否与实际导入的一致；
3. 仓库示例库名为 `spl_trunk`，脚本默认库名为 `spl`，两者需要统一；
4. 用户名、密码以及 MySQL 8 的认证方式是否正确。

### 2. 前端页面能打开，但登录或接口请求失败

请检查 `frontend/index.html` 中的 `data-config-base-url`：

- 地址是否指向正在运行的后端；
- 后端端口是否为 `8180`；
- 上下文路径是否为 `/farm2`；
- 地址末尾是否保留 `/`；
- 修改后是否重新启动了前端开发服务。

### 3. 本地开发必须安装 Elasticsearch 吗？

不需要。`application.properties` 中默认使用 `lucene`，本地可以不启动 Elasticsearch。只有将检索引擎切换为 `es` 时才需要配置 Elasticsearch；切换后通常还需要重启并重建索引，具体以检索模块说明为准。

### 4. `sql/update/` 里的脚本需要全部执行吗？

不需要。它们用于已有旧版本数据库的逐级升级。全新数据库导入当前 `spl.sql` 后，不应盲目执行全部历史升级脚本。

---

## 🤝 参与贡献

欢迎通过以下方式参与项目：

1. Fork 本仓库；
2. 新建功能分支，例如 `feature/your-feature`；
3. 提交清晰的改动说明；
4. 确认代码检查和相关测试通过后，提交 Pull Request。

提交前请注意：

- 不要提交数据库密码、API 密钥、访问令牌等敏感信息；
- 不要提交 `target/`、`node_modules/`、`dist/` 等构建产物；
- 较大的功能调整建议先通过 Issue 说明背景和方案，避免重复开发。

---

<a id="license"></a>

## 📄 开源协议

本项目基于 **GNU Affero General Public License v3.0（AGPL-3.0）** 开源，完整内容请查看 [LICENSE](./LICENSE)。

在使用、修改或通过网络提供服务时，请遵守许可证中关于源代码开放、版权声明和许可证传递等要求。

---

<div align="center">

**SPL人力资源管理系统**

如果这个项目对你有帮助，欢迎 ⭐ Star 支持，也欢迎提交 Issue 和 Pull Request。

[返回顶部](#spl人力资源管理系统)

</div>
