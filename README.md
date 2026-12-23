# SPL

> SPL・Smart Performance Loop（智能绩效闭环）

本仓库当前为前后端一体化工程基线，仅说明技术选型与构建命令，不描述具体业务。

## 目录结构

```
.
├── backend/    后端工程（Maven 多模块）
│   └── src/    Maven 根工程（根 pom.xml 与各模块）
├── frontend/   前端工程（Vite + Vue3）
└── sql/        数据库初始化与升级脚本
```

## 技术选型

**后端**

- 语言/运行时：Java 17
- 框架：Spring Boot、Spring Security
- 持久层：MyBatis、MySQL
- 构建：Maven（多模块）
- 其他：JWT 鉴权、Ehcache 缓存

**前端**

- 框架：Vue 3 + TypeScript
- 构建：Vite
- UI：Element Plus
- 状态/路由：Pinia、Vue Router
- 图表：ECharts

## 环境要求

- JDK 17
- Maven 3.8+
- Node.js 18+（建议 20+）、npm
- MySQL 8

## 后端常用命令

在 `backend/src` 目录（根 `pom.xml` 所在目录）执行：

```bash
# 编译全部模块
mvn clean install

# 跳过测试打包
mvn clean package -DskipTests

# 启动应用（主启动模块 farm2-main）
mvn -pl farm2-main spring-boot:run

# 运行测试
mvn test
```

打包产物位于各模块的 `target/` 目录（该目录不入库）。

## 前端常用命令

在 `frontend` 目录执行：

```bash
# 安装依赖
npm install

# 本地开发启动
npm run dev

# 生产构建
npm run build

# 类型检查
npm run type-check

# 代码检查并修复
npm run lint
```

## 说明

- `target/`、`node_modules/`、`dist/` 等构建产物已通过 `.gitignore` 忽略，不入库。
- 基线版本标签：`baseline-import`。
