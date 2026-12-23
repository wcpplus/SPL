# E2E 真实录入验收（F6-2 L3，Playwright）

定义层表达力的浏览器实测：用真实界面把基准考核方案录进系统，点「校验方案」断言零错误。

## 前置

1. 前端 dev server：在 `frontend/` 目录 `npm run dev`（默认 5173；index.html 的 `data-config-base-url` 指向后端，默认 `http://192.168.31.43:8180/farm2/`，可用 `E2E_API` 覆盖）；
2. 后端已加载最新 farm2-perf（含 `POST /api/perfproject/{id}/validate`）；
3. 开发库内置 `sysadmin/111111`（免图形验证码）；
4. 已安装 Playwright Chromium（仓库 devDependencies 含 `playwright`/`@playwright/test`，首次需 `npx playwright install chromium`）。

## 运行

```bash
cd frontend
npx playwright test --config=e2e/playwright.config.ts            # 跑全部（约 16 分钟）
npx playwright test --config=e2e/playwright.config.ts specs/01-360.spec.ts --headed   # 看一套（有头）
npx playwright show-report e2e/report                            # 看上次报告/录像/trace
```

> 配置必须显式 `--config=e2e/playwright.config.ts`（chromium 用本机绝对路径，见 config 内注释）。

自定义地址：`E2E_BASE=http://127.0.0.1:5173 E2E_API=http://127.0.0.1:8180/farm2/api npx playwright test --config=e2e/playwright.config.ts`

## 数据纪律

- 所有项目名/标识/指标标识统一 `e2e_` 前缀（**小写开头**，后端 key 规则 `^[a-z]`；常量见 `helpers/env.ts`）；
- 每个 spec 前后自动调接口清理（项目级联删除+指标物理删），可重复执行；
- 指标库经 API 预置（指标定义界面不是本轮验证对象），**项目结构一律走真实界面**：建项目→设计器建组→建单元→挂指标配权重→校验。

## 覆盖（2026-10-30 拍板全录：18 spec 全绿）

| spec | 基准套 | 压测机制 |
|---|---|---|
| 01 | 14 360 度 | 多角色单元/匿名/人数/去极值/BARS 选项/不定档 |
| 02 | 销售年度 KPI | 常规 KPI 全链路、双评价人、档线、选项否决 setto(0)、**F7 结果规则 2 条（事件选择器+参数表单+E8 校验）**（L2 样板同套双路互证） |
| 03 | 11 汇川技术 | case_range 区间映射、跨项目引用参数、选项小数系数、根公式连乘 |
| 04 | 00 前公司模板 | 动态行、双列评分、{sheet.coef} 放行实测 |
| 05 | 10 渝开发 | 引用组（建组+挂被引项目两步）、指定人/上级职务单元、五档等次、申诉期 |
| 06 | 07 高校 | 指标级换算公式（当量课时/100）、不定档按点核拨 |
| 07 | 09 银行 | 五大类等权组 |
| 08 | 12 华为 PBC | 五级等次（A/B+/B/C/D）、里程碑选项 |
| 09 | 13 OKR | 季度周期、三 O 六 KR 进度值 |
| 10 | 01 事业单位 | 数据提取单元（7 型来源注记）、民主测评360组匿名 |
| 11 | 02 公务员 | 等次称谓自定义、公示申诉天数、360评价人组 |
| 12 | 03 泉州 | 数值触发跨级加减分（add 正负值）、公众评议数据提取 |
| 13 | 04 义教教师 | 师德一票否决（option→根组 setto 0）、指定人评议 |
| 14 | 05 公立医院 | 比率指标（分子/分母+SCOREFORMULA 相除）、定性选项 |
| 15 | 06 央企 | 不定期周期（任期项目）、三档目标、事件扣分 |
| 16 | 15 销售五因子 | 双值比率公式、线性扣分、case_range 多段 |
| 17 | 16 工程项目 | max 保底函数、评分调点、多角色结项（指定人×3+数据提取） |
| 18 | 17 车间计件 | 产值系数公式、同组双加减分、不对称斜率、纯规则组切"取平均" |

## 自带舞台纪律（2026-12 起）

全部真机用例均为**自带舞台型**：每个 spec 经 `helpers/confirmbed.ts` 自建 `e2e_` 前缀项目/周期/账号，afterAll 全量自清，空库可重复执行，不再依赖任何手工共享数据。

- 旧共享测试床「联创新港-绩效考核表-半年度」已退役：spec21~26（开窗对账/转人工/弹窗截图/失败台账/关窗/改期）随床删除，其业务规则由 farm2-perf 后端 2500+ 单测兜底（PerfEtaskReconcileServiceTest、PerfFailHandleServiceTest、PerfCycleStageAdvancerTest、PerfWindowDependencyValidatorTest 等）；
- spec27/28/29 已改造为自带床（员工评价主链/附件链路/任务纠错），是周期运行态的 UI 端到端证据；
- `helpers/perfcycle.ts` 只保留与具体床无关的查询原语（detailOf/sheetsOf/windowByUnit/ensureWindowRow）；造床统一走 confirmbed，指标值可用 `values` 自定义（附件床见 spec28）。

## helpers 速览

- `env.ts` 常量（API_BASE/PREFIX 小写/账号）；`auth.ts` 真实登录页 UI 登录；`api.ts` 浏览器内 fetch（token 不出进程）+ 指标预置 + teardown；
- `ui.ts` 设计器操作全封装（建项目/档线/聚合·评价·引用三型组/七型单元/挂接/权重/三级目标/档分覆盖/动态行/跨级加减分/引用参数/公式/校验/F7 结果规则：关设计器→编辑抽屉→结果规则页签→事件三级点选）。
- 常踩坑：定位必须避开惰性 locator 漂移（设计器本身是 el-drawer）；ElMessageBox 类名是 `.el-message-box`；FarmNotice（notice.bySuccess/byInfo/byError）走 ElNotification，类名 `.el-notification`（body 层、3 秒自关，文本在 `.el-notification__content`），别与 ElMessage 的 `.el-message` 混；"展开/收起"多为可点文本非按钮角色；valuekey 禁用 `total` 等保留词；R52 起测试录入默认开窗自动铺样本草稿（localStorage 键 `perf.tdata.autoFillUnits`，helper `setTdataAutoFill(page,false)` 关），零卡起步的手工建卡用例须在登录后显式关偏好；注意 7 型数据提取单元不参与手工补卡——环评组录入体对每个 7 型单元恒自动出一张「系统采集」提取卡（`.gt-card--extract`，不受偏好开关影响，也不在「＋新增样本」下拉里），断言卡片数时要把它算进去。
