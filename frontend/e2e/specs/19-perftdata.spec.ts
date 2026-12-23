import { test, expect, type Page, type Locator } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { apiFetch, seedIndicator, teardownE2E, unwrapId } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, addRefGroup, setGitemWeight, setTdataAutoFill,
  openDesignerByName,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';
import { createConfirmProject } from '../helpers/confirmbed';

/**本文件用例登记的数据注册行 id（独立实体不随项目级联删，afterEach 显式清）*/
const regIds: string[] = [];

/**
 * P3-F6a 编辑现场测试体系（详设 §2.3/R14~R19）：
 * ①评价组绿卡全链路（建套→启用→预览窗测试模式录票→回显→运算出分→下钻）；
 * ②聚合/根组完整性预检（R17 缺数据拦截→强制运算逃生门→补数后放行）；
 * ③引用组独立录入窗（实例分→运算）；
 * ④R52 按评价单元一键补齐样本骨架（手工单元自动铺卡、7 型改走自动提取卡、幂等禁用态）。
 * 前置：后端已带 F6a（perftdata 域 + trycalc）。
 */

/** 测试抽屉内容 locator（R22：平铺无卡壳，根=.tdc） */
const card = (page: import('@playwright/test').Page) => page.locator('.tdc');

/** R21：展开右侧测试抽屉（贴边把手，无遮罩，与设计同屏；切组自动收起） */
async function openTestDrawer(page: import('@playwright/test').Page): Promise<void> {
  await page.locator('.ptd-handle').click();
  await card(page).waitFor({ state: 'visible' });
}

/** R22：添加被评人（完整表单窗：姓名必填其余可选） */
async function addPerson(page: import('@playwright/test').Page, name: string): Promise<void> {
  await card(page).getByRole('button', { name: /添加被评人/ }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '添加被评人' });
  await dlg.waitFor({ state: 'visible' });
  await dlg.locator('.pp-form input').first().fill(name);
  await dlg.getByRole('button', { name: '添加' }).click();
  await dlg.waitFor({ state: 'hidden' });
  await expect(personCard(page, name)).toBeVisible();
}

/** R22：被评人卡片 locator */
const personCard = (page: import('@playwright/test').Page, name: string) =>
  card(page).locator('.tdc-card').filter({ hasText: name });

/** 2026-11-04 起：「＋新增样本」先弹身份小窗（单元+评价人），提交后卡内数字型直接行内录入 */
async function createSample(page: Page, scope: Locator): Promise<void> {
  await scope.locator('.gt-card-add').click();
  //按弹窗标题精确定位内层小窗：外层录入窗含「＋新增样本」按钮文案，hasText 过滤会误匹配
  const add = page.locator('.el-dialog:visible')
    .filter({ has: page.locator('.el-dialog__title', { hasText: '新增样本' }) });
  await add.waitFor({ state: 'visible' });
  await add.locator('.el-select').first().click();
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().click();
  //本人型单元评价人自动预填「本人」，直接创建
  await add.getByRole('button', { name: '创建并录入' }).click();
  await add.waitFor({ state: 'hidden' });
}

/**行内数字录入（值名定位到所在竖行，填 .gp-inline--num）*/
async function fillInlineNum(scope: Locator, slotText: string, num: number): Promise<void> {
  const line = scope.locator('.gp-card__line').filter({ hasText: slotText });
  const input = line.locator('.gp-inline--num input');
  await input.fill(String(num));
  await input.blur();
}

/** 测试模式：建样本卡+数字值行内录入，存入测试票（新建/编辑共用；标题=测试数据-组名）*/
async function fillEvalTicket(page: Page,
  person: string, values: { slotText: string; num: number }[], ensureNew = true): Promise<void> {
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
  await dlg.waitFor({ state: 'visible' });
  //被评人不在窗内，名字进标题
  await expect(dlg.locator('.el-dialog__title')).toContainText(person);
  if (ensureNew) {
    await createSample(page, dlg);
    await expect(dlg.locator('.gt-card')).toHaveCount(1);
  }
  for (const v of values) {
    await fillInlineNum(dlg, v.slotText, v.num);
  }
  await dlg.getByRole('button', { name: '存入测试数据' }).click();
  //2026-11 起单组窗统一附「事件记录」页=两页签形态，存完留窗；事件页签在场后显式 ×关窗
  await expect(dlg.locator('.el-tabs__item').filter({ hasText: '事件记录' })).toBeVisible();
  await dlg.locator('.el-dialog__headerbtn').click();
  await dlg.waitFor({ state: 'hidden' });
}

test.describe('F6a 编辑现场测试体系', () => {
  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    //R52 自动补齐默认开；本文件旧用例都是零卡起步手工建卡，统一关偏好保持原前置
    await setTdataAutoFill(page, false);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    if (regIds.length) {
      await apiFetch(page, 'DELETE', '/perfdataregister/batch', regIds).catch(() => undefined);
      await apiFetch(page, 'POST', '/perfdataregister/purge', regIds).catch(() => undefined);
      regIds.length = 0;
    }
    await teardownE2E(page);
  });

  test('评价组绿卡：建套录票运算出分+根组预检/强制运算', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'f6a_workload', name: '工作数量_F6A',
      values: [{ valuekey: 'score', name: '分值', valuetype: '3', scale: 2 }],
    });
    //建项目（季度不定档——创建默认即不定档+季度）并进设计页
    await createProject(page, { name: '测试体系_F6A', prokey: 'f6a_tdata' });

    await addEvalGroup(page, '服务对象评价', 'serve');
    await selectTreeNode(page, '服务对象评价');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '自评', key: 'self', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, '工作数量_F6A');
    await setGitemWeight(page, '工作数量_F6A', 100);

    //①展开测试抽屉+ 添加被评人（完整表单，项目共享）
    await openTestDrawer(page);
    await addPerson(page, '张三');
    //人卡出现且含三按钮+未录数据徽标+未运算
    await expect(personCard(page, '张三').getByRole('button', { name: '数据录入' })).toBeVisible();
    await expect(personCard(page, '张三').getByRole('button', { name: '编辑' })).toBeVisible();
    await expect(personCard(page, '张三').getByRole('button', { name: '删除' })).toBeVisible();
    await expect(personCard(page, '张三').locator('.tdc-badge.is-off')).toContainText('未录数据');
    await expect(personCard(page, '张三').getByText('未运算')).toBeVisible();

    //②根组预检：有被评人但组无数据→中文报错+强制运算逃生门（R17）
    //（R21：切换组抽屉自动收起——重开即当前组全新态）
    await selectTreeNode(page, '总分');
    await openTestDrawer(page);
    await card(page).getByRole('button', { name: /运 算|运算/ }).click();
    const precheck = page.locator('.el-message-box').filter({ hasText: '测试数据不完整' });
    await precheck.waitFor({ state: 'visible' });
    await expect(precheck.locator('.el-message-box__message')).toContainText('还没有测试数据');
    await precheck.getByRole('button', { name: '去补数' }).click();
    await expect(personCard(page, '张三').getByText('未运算')).toBeVisible();

    //③人卡右上角「数据录入」=空白票录入（评价组）
    await selectTreeNode(page, '服务对象评价');
    await openTestDrawer(page);
    await personCard(page, '张三').getByRole('button', { name: '数据录入' }).click();
    await fillEvalTicket(page, '张三', [{ slotText: '分值', num: 80 }]);
    //人卡票签+已录徽标出现
    await expect(personCard(page, '张三').locator('.tdc-ticket')).toBeVisible();
    await expect(personCard(page, '张三').locator('.tdc-badge.is-on')).toContainText('已录 1 样本');

    //④样本签点击=该票成卡载入（预填 80）→改 90 存入（R29 卡化：按人整体覆盖）
    await personCard(page, '张三').locator('.tdc-ticket').click();
    const editDlg = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
    await editDlg.waitFor({ state: 'visible' });
    await expect(editDlg.locator('.gt-card')).toHaveCount(1);
    await expect(editDlg.locator('.gt-card-tag')).toHaveText('样本 1');
    //数字型行内直录：已存 80 按 scale=2 显示 80.00，改为 90
    const editInput = editDlg.locator('.gp-inline--num input').first();
    await expect(editInput).toHaveValue('80.00');
    await editInput.fill('90');
    await editInput.blur();
    await editDlg.getByRole('button', { name: '存入测试数据' }).click();
    await editDlg.locator('.el-dialog__headerbtn').click();
    await editDlg.waitFor({ state: 'hidden' });

    //⑤运算：得分进人卡（票分=组分=90）+明细下钻（R25 得分树：组行+评价组下挂单元行）
    await card(page).getByRole('button', { name: /运 算|运算/ }).click();
    await expect(personCard(page, '张三').locator('.tdc-score-num')).toHaveText('90');
    await personCard(page, '张三').locator('.tdc-drill-toggle').click();
    await expect(personCard(page, '张三').getByText('得分树')).toBeVisible();
    //R47：树默认全收缩，先点「全展开」再断言单元行
    await personCard(page, '张三').getByRole('button', { name: '全展开' }).click();
    await expect(personCard(page, '张三').locator('.pdt-tree-unit').first()).toBeVisible();
    //单元行：左侧样本数、右侧纯分值（R25 修订：样本数在名字旁不在分数列）
    const unitRow = personCard(page, '张三').locator('.pdt-tree-node').filter({ hasText: '自评' });
    //单元节点下有两个 pdt-tree-count（N 个样本 + 平均分注），取首个=样本数
    await expect(unitRow.locator('.pdt-tree-count').first()).toHaveText('1 个样本');
    await expect(unitRow.locator('.pdt-line-val b')).toHaveText('90');

    //⑥根组补数后放行：总分=90
    await selectTreeNode(page, '总分');
    await openTestDrawer(page);
    await card(page).getByRole('button', { name: /运 算|运算/ }).click();
    await expect(personCard(page, '张三').locator('.tdc-score-num')).toHaveText('90');
  });

  test('引用组绿卡：独立录入窗实例分→运算', async ({ page }) => {
    //PUB-4：引用组只能引用已发布项目（下拉硬过滤 STATE=1 且 PUBSTATE=1）。
    //用 confirmbed 纯 API 造最小可发布方案并显式发布；teardown 按 e2e_ 前缀级联清
    const srcBed = await createConfirmProject(page, {
      prokey: PREFIX + 'f6arsrc', name: PREFIX + '引用源_F6A',
      needMgrConfirm: '0', needConfirm: '0',
    });
    await apiFetch(page, 'POST', `/perfproject/${srcBed.projectId}/publish`, {});

    //主项目：引用组+引用行（取最近一次实例；季度不定档=创建默认）
    await createProject(page, { name: '引用测试_F6A', prokey: 'f6a_ref' });
    await addRefGroup(page, '民主测评', 'refdemo', {
      refProjectName: PREFIX + '引用源_F6A', weight: 100, aggrLabel: '取最近',
    });
    await selectTreeNode(page, '民主测评');
    await setPanelWeight(page, 100);

    //展开抽屉+建人（表单）→人卡「数据录入」录引用分（取最近实例 88）
    await openTestDrawer(page);
    await addPerson(page, '张三');
    await personCard(page, '张三').getByRole('button', { name: '数据录入' }).click();
    const dlg = page.locator('.el-dialog:visible').filter({ hasText: '引用分-' });
    await dlg.waitFor({ state: 'visible' });
    await expect(dlg.locator('.el-dialog__title')).toContainText('张三');
    await dlg.locator('.tr-score-input input').first().fill('88');
    await dlg.getByRole('button', { name: '存入测试数据' }).click();
    await dlg.locator('.el-dialog__headerbtn').click();
    await dlg.waitFor({ state: 'hidden' });

    //人卡摘要回显 88+已录徽标；运算：取最近实例→引用组分 88
    await expect(personCard(page, '张三').locator('.tdc-badge.is-on')).toContainText('已录引用分');
    await expect(personCard(page, '张三').locator('.tdc-data')).toContainText('88');
    await card(page).getByRole('button', { name: /运 算|运算/ }).click();
    await expect(personCard(page, '张三').locator('.tdc-score-num')).toHaveText('88');
  });

  /** R38 聚合组一站式录入：根组人卡「数据录入」=子树评价组各一页 tab，逐页存入后运算 */
  test('聚合组 tab 一站式录入：两评价组各一页逐页存入，根组运算出分', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'f6a_biz_a', name: '业务A_F6A',
      values: [{ valuekey: 'score', name: '分值A', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'f6a_biz_b', name: '业务B_F6A',
      values: [{ valuekey: 'score', name: '分值B', valuetype: '3', scale: 2 }],
    });
    await createProject(page, { name: '聚合录入_F6A', prokey: 'f6a_batch' });
    //两评价组 60/40（根组初始即选中）
    await addEvalGroup(page, '组考评A', 'bat_a');
    await selectTreeNode(page, '组考评A');
    await setPanelWeight(page, 60);
    await addUnit(page, { name: '自评A', key: 'bat_selfa', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, PREFIX + '业务A_F6A');
    await setGitemWeight(page, PREFIX + '业务A_F6A', 100);
    //R35：添加子组入口只在聚合/根组卡——选回根组再建第二评价组（同 spec 12 模式）
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '组考评B', 'bat_b');
    await selectTreeNode(page, '组考评B');
    await setPanelWeight(page, 40);
    await addUnit(page, { name: '自评B', key: 'bat_selfb', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, PREFIX + '业务B_F6A');
    await setGitemWeight(page, PREFIX + '业务B_F6A', 100);

    //根组开抽屉+建人；人卡「数据录入」=tab 窗（批模式：录入测试数据-总分 · 张三）
    await selectTreeNode(page, '总分');
    await openTestDrawer(page);
    await addPerson(page, '张三');
    await personCard(page, '张三').getByRole('button', { name: '数据录入' }).click();
    const dlg = page.locator('.el-dialog:visible').filter({ hasText: '录入测试数据-' });
    await dlg.waitFor({ state: 'visible' });
    await expect(dlg.locator('.el-dialog__title')).toContainText('总分');
    await expect(dlg.locator('.el-dialog__title')).toContainText('张三');
    await expect(dlg.locator('.el-tabs__item').filter({ hasText: '组考评A' })).toBeVisible();
    await expect(dlg.locator('.el-tabs__item').filter({ hasText: '组考评B' })).toBeVisible();
    //人级事件记录页固定沉底（铃铛页签，不属任何分组）
    await expect(dlg.locator('.el-tabs__item').filter({ hasText: '事件记录' })).toBeVisible();

    //活动页限定（el-tabs 隐藏页签不卸载——同类按钮/槽每页一份，必须锁 :visible 页）
    const paneA = () => dlg.locator('.el-tab-pane:visible');
    const fillActive = async (slotText: string, num: number): Promise<void> => {
      await createSample(page, paneA());
      await fillInlineNum(paneA(), slotText, num);
    };
    //页A：80 存入（批模式存完留窗）
    await fillActive('分值A', 80);
    await paneA().getByRole('button', { name: '存入测试数据' }).click();
    await page.waitForTimeout(600);
    //切页B：90 存入（切页=显隐切换，A 页草稿常驻不丢）
    await dlg.locator('.el-tabs__item').filter({ hasText: '组考评B' }).click();
    await fillActive('分值B', 90);
    await paneA().getByRole('button', { name: '存入测试数据' }).click();
    await page.waitForTimeout(600);
    //批模式无完成钮（真机验收修订）：关窗走右上 ×
    await dlg.locator('.el-dialog__headerbtn').click();
    await dlg.waitFor({ state: 'hidden' });

    //根组运算：80×60% + 90×40% = 84
    await card(page).getByRole('button', { name: /运 算|运算/ }).click();
    await expect(personCard(page, '张三').locator('.tdc-score-num')).toHaveText('84');
  });

  /** R39 真机修复回归：挂接走"补拉指标详情"路径（指标不在 /design 快照里），
   * 详情 DTO 的 options 是对象数组——修复前未归一成 JSON 串，预览/录入值槽点开无任何选项 */
  test('挂接后选项即取即用（补拉形态归一）：挂接→预览值槽选项非空', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'f6a_grade', name: '等级指标_F6A',
      values: [{
        valuekey: 'vc', name: '评级', valuetype: '11', scale: 2,
        options: [
          { label: '优', value: 'opt_aaaaaaaa', score: 100 },
          { label: '良', value: 'opt_bbbbbbbb', score: 80 },
        ],
      }],
    });
    await createProject(page, { name: '选项归一_F6A', prokey: 'f6a_optnorm' });
    await addEvalGroup(page, '业绩', 'optgrp');
    await selectTreeNode(page, '业绩');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '自评', key: 'optself', weight: 100, typeLabel: '本人' });
    //批量挂接（指标不在快照→走补拉路径=修复前污染源）+配权重
    await attachIndicator(page, PREFIX + '等级指标_F6A');
    await setGitemWeight(page, PREFIX + '等级指标_F6A', 100);

    //预览：少选项（≤6）行内直录——单选胶囊直接在卡片内渲染（优/良两档；修复前选项静默空）
    await page.getByRole('button', { name: '预览' }).click();
    const dlg = page.locator('.el-dialog:visible').filter({ hasText: '评价表预览-' });
    await dlg.waitFor({ state: 'visible' });
    await expect(dlg.locator('.gp-inline--opts .el-radio')).toHaveCount(2);
    await expect(dlg.locator('.gp-inline--opts .el-radio').first()).toContainText('优');
  });

  /** R52 复选框偏好：默认选中；关闭时手工单元零卡（手工新增），7 型提取卡不受偏好影响恒自动出；
   *  开启后开窗自动铺手工骨架卡（仅草稿不入库），存入后重开不重复铺（幂等） */
  test('录入偏好：按评价单元自动补齐样本（手工单元铺卡、7 型自动提取卡、草稿态、幂等）', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'r52_fill', name: '补齐指标_R52',
      values: [{ valuekey: 'score', name: '分值', valuetype: '3', scale: 2 }],
    });
    await createProject(page, { name: '补齐样本_R52', prokey: 'r52_fill' });

    await addEvalGroup(page, '综合评价', 'r52grp');
    await selectTreeNode(page, '综合评价');
    await setPanelWeight(page, 100);
    //F6-5 后 7 型单元保存闸强制接管计分值，故先挂指标（接管矩阵依赖计分值已存在）
    await attachIndicator(page, '补齐指标_R52');
    await setGitemWeight(page, '补齐指标_R52', 100);
    //两个手工单元（R52 补卡目标），UI 建
    await addUnit(page, { name: '自评', key: 'r52_self', weight: 40, typeLabel: '本人' });
    await addUnit(page, { name: '上级评', key: 'r52_leader', weight: 30, typeLabel: '直属上级' });
    //7 型数据提取单元：F6-5 起 UI 裸建被接管闸拦截，改 API 接线——先注册数据源再建带 evalref 矩阵的单元。
    //用途是验证 7 型不走 R52 手工补卡、而是开窗恒自动出一张系统提取卡（断言见下方）
    //query 接口返回形态在裸数组/{data}/{records} 间漂移，按 helpers/api.queryAll 同款兼容取值
    const projResp = await apiFetch<unknown>(page, 'POST', '/perfproject/query', {
      page: 1, pageSize: 500,
      rules: [{ key: 'PROKEY', value: PREFIX + 'r52_fill%', compara: 'LIKE' }],
    });
    const projRows = (Array.isArray(projResp)
      ? projResp
      : (projResp as { data?: unknown[]; records?: unknown[] }).data
        ?? (projResp as { records?: unknown[] }).records ?? []) as { ID: string; PROKEY: string }[];
    const r52ProjectId = projRows.find((p) => p.PROKEY === PREFIX + 'r52_fill')!.ID;
    const design = await apiFetch<{
      groups: { id: string; grpkey: string }[];
      gitems: { id: string; indid: string; groupid: string }[];
    }>(page, 'GET', `/perfproject/${r52ProjectId}/design`);
    const r52Group = design.groups.find((g) => g.grpkey === 'r52grp')!;
    const r52Gitem = design.gitems.find((g) => g.groupid === r52Group.id)!;
    const reg = await apiFetch<{ id: string }>(page, 'POST', '/perfdataregister', {
      regname: PREFIX + 'r52_reg', indid: r52Gitem.indid, valuekey: 'score',
      subjecttype: '1', retaindays: 365, state: '1',
    });
    regIds.push(reg.id);
    const extractRef = JSON.stringify({
      name: '数据提取',
      items: { [r52Gitem.id]: { values: { score: { aggr: 'last', missing: 'block', defval: null } } } },
    });
    const extractUnitId = unwrapId(await apiFetch<string | { id: string }>(page, 'POST', '/perfeunit', {
      groupid: r52Group.id, name: '满意度取数', unitkey: 'r52_extract',
      evaltype: '7', evalref: extractRef, failsafe: '1',
      unitaggr: 'avg', itemagg: 'weighted_sum', anonymous: '0', weight: 30,
    }));
    //新建单元固定落末位（两个手工单元 UI 先建=位次 1/2），补卡断言只数卡片数量不依赖 sortcode，无需再 PUT 调序
    expect(extractUnitId).toBeTruthy();

    //API 裸建单元绕过设计器本地状态（UI 建单元以 loadDesign 收尾会自带刷新），重载设计器让
    //7 型单元进入测试抽屉的 units，否则开窗不渲染系统提取卡（/design 端点数据已验证存在）
    await page.reload();
    await openDesignerByName(page, '补齐样本_R52');
    await selectTreeNode(page, '综合评价');

    await openTestDrawer(page);
    //无偏好键=默认选中：添加被评人窗里复选框自带勾选
    await page.evaluate(() => localStorage.removeItem('perf.tdata.autoFillUnits'));
    await card(page).getByRole('button', { name: /添加被评人/ }).click();
    const personDlg = page.locator('.el-dialog:visible').filter({ hasText: '添加被评人' });
    await personDlg.waitFor({ state: 'visible' });
    const prefCheck = personDlg.locator('.el-checkbox').filter({ hasText: '按评价单元补齐样本' });
    await expect(prefCheck).toHaveClass(/is-checked/);
    await personDlg.locator('.pp-form input').first().fill('张三');
    await personDlg.getByRole('button', { name: '添加' }).click();
    await personDlg.waitFor({ state: 'hidden' });

    //关偏好：手工单元零卡（回到手工「＋新增样本」形态），但 7 型提取卡不受偏好影响仍自动出
    await setTdataAutoFill(page, false);
    await personCard(page, '张三').getByRole('button', { name: '数据录入' }).click();
    let dlg = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
    await dlg.waitFor({ state: 'visible' });
    await expect(dlg.locator('.gt-card')).toHaveCount(1);
    await expect(dlg.locator('.gt-card--extract .gt-head-unitname')).toHaveText('满意度取数');
    await expect(dlg.locator('.gt-card-tag--sys')).toContainText('系统采集');
    //手工新增入口仍在（组内还有两个人工单元），但下拉选不到 7 型单元
    await expect(dlg.locator('.gt-card-add')).toContainText('新增样本');
    await dlg.locator('.el-dialog__headerbtn').click();
    await dlg.waitFor({ state: 'hidden' });

    //编辑被评人勾回偏好（修改被评人窗同开关）
    await personCard(page, '张三').getByRole('button', { name: '编辑' }).click();
    const editDlg = page.locator('.el-dialog:visible').filter({ hasText: '修改被评人' });
    await editDlg.waitFor({ state: 'visible' });
    await editDlg.locator('.el-checkbox').filter({ hasText: '按评价单元补齐样本' }).click();
    await editDlg.getByRole('button', { name: '保存修改' }).click();
    await editDlg.waitFor({ state: 'hidden' });

    //再开窗：自动铺两张手工骨架卡 + 一张 7 型系统提取卡（手工卡在前、提取卡在末位）
    await personCard(page, '张三').getByRole('button', { name: '数据录入' }).click();
    dlg = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
    await dlg.waitFor({ state: 'visible' });
    await expect(dlg.locator('.gt-card')).toHaveCount(3);
    await expect(dlg.locator('.gt-head-unitname')).toHaveText(['自评', '上级评', '满意度取数']);
    await expect(dlg.locator('.gt-card').nth(0).locator('.gt-head-rater-text')).toContainText('本人');
    await expect(dlg.locator('.gt-card').nth(1).locator('.gt-head-rater-text')).toContainText('直属上级');
    await expect(dlg.locator('.gt-card').nth(2).locator('.gt-card-tag--sys')).toContainText('系统采集');

    //两卡各录值后存入（现附事件记录页=两页签，存完留窗，显式 ×关窗）；草稿不自行落库，徽标以存入票数为准
    await fillInlineNum(dlg.locator('.gt-card').nth(0), '分值', 80);
    await fillInlineNum(dlg.locator('.gt-card').nth(1), '分值', 90);
    await dlg.getByRole('button', { name: '存入测试数据' }).click();
    //提取卡未取数=计分值空缺残票提示（测试数据可强存，与手工残票同尺），确认框选「仍要存入」
    const gapBox = page.locator('.el-message-box:visible').filter({ hasText: '存在未填项' });
    await gapBox.waitFor({ state: 'visible' });
    await gapBox.getByRole('button', { name: '仍要存入' }).click();
    await gapBox.waitFor({ state: 'hidden' });
    await dlg.locator('.el-dialog__headerbtn').click();
    await dlg.waitFor({ state: 'hidden' });
    await expect(personCard(page, '张三').locator('.tdc-badge.is-on')).toContainText('已录 2 样本');

    //重开：两张手工票回显成卡+提取卡仍自动出（可补手工单元为空，幂等不重复铺）
    await personCard(page, '张三').getByRole('button', { name: '数据录入' }).click();
    const reopen = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
    await reopen.waitFor({ state: 'visible' });
    await expect(reopen.locator('.gt-card')).toHaveCount(3);
    await expect(reopen.locator('.gt-head-unitname')).toHaveText(['自评', '上级评', '满意度取数']);
    await reopen.locator('.el-dialog__headerbtn').click();
    await reopen.waitFor({ state: 'hidden' });
  });
});
