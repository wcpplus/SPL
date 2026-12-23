import type { Page, Locator } from '@playwright/test';
import { expect } from '@playwright/test';
import { PREFIX } from './env';

/**
 * 设计器 UI 操作封装（F6-2 L3）。定位以中文文案/表单标签为主（业务文案稳定），
 * 弹窗多 teleport 到 body，统一在可见的 .el-dialog/.el-drawer 内查找。
 */

/** 当前可见弹窗/抽屉中的表单项（按标签文本） */
export function formItem(page: Page, label: string, root?: Locator): Locator {
  const scope = root ?? page.locator('.el-dialog:visible, .el-drawer:visible').last();
  return scope.locator('.el-form-item').filter({ hasText: label }).first();
}

/** el-select 选值：点选择器→点下拉项 */
export async function selectOption(page: Page, trigger: Locator, label: string): Promise<void> {
  await trigger.click();
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
    .filter({ hasText: label }).first().click();
}

/** R52 测试录入自动补齐偏好（localStorage 键 perf.tdata.autoFillUnits，默认开）。
 *  既有手工建卡用例须在登录后显式关闭，否则开窗即自动铺卡会冲掉"零卡起步"前置 */
export async function setTdataAutoFill(page: Page, on: boolean): Promise<void> {
  await page.evaluate((v) => localStorage.setItem('perf.tdata.autoFillUnits', v ? '1' : '0'), on);
}

/** 校验方案（R31 起入口=测试抽屉把手组上的「校验」把手）并返回报告窗 */
export async function runValidation(page: Page): Promise<Locator> {
  await page.locator('.ptd-vhandle').click();
  const dlg = page.locator('.perf-validate-win').locator('..').first();
  await page.locator('.perf-validate-win .pv-summary').waitFor({ state: 'visible' });
  return dlg;
}

/** 报告窗摘要文本（断言零错误用） */
export async function validationSummary(page: Page): Promise<string> {
  return (await page.locator('.perf-validate-win .pv-summary').innerText()).replace(/\s+/g, ' ');
}

/** 项目列表：新建项目抽屉 */
export async function openCreateProject(page: Page): Promise<void> {
  await page.goto('/system/perfproject');
  await page.getByRole('button', { name: '新建项目' }).click();
  await page.locator('.el-drawer:visible').waitFor({ state: 'visible' });
}

/** 填项目名/标识（名带 E2E_ 前缀；R34 起抽屉仅基本信息，周期在设计页周期定义窗配） */
export async function fillProjectBase(page: Page, name: string, prokey: string): Promise<void> {
  await formItem(page, '项目名称').locator('input').fill(PREFIX + name);
  await formItem(page, '项目标识').locator('input').fill(PREFIX + prokey);
}

/** 项目创建组合入口（R34）：基本信息建项目（默认不定档+季度+5/5 天）→进设计页→
 *  按需配周期/公示申诉（周期定义窗）与等次线（等次规则窗，给了即翻定档） */
export interface CreateProjectSpec {
  name: string;
  prokey: string;
  /**周期节奏文案（季度=创建默认，跳过不设）*/
  cycleLabel?: string;
  /**等次线：给了即翻定档并配线（新建默认不定档）*/
  grades?: { key?: string; name?: string; min?: number; max?: number }[];
  /**结果公示天数（创建默认 5，不设跳过）*/
  publishDays?: number;
  /**申诉期天数*/
  appealDays?: number;
  /**建完不进设计页（连续建多项目时中间项目用）*/
  enterDesigner?: boolean;
  /**R40 目标确认：开关+期限（工作日，可负=周期开始前）*/
  needConfirm?: boolean;
  confirmDays?: number;
}

export async function createProject(page: Page, spec: CreateProjectSpec): Promise<void> {
  await openCreateProject(page);
  await fillProjectBase(page, spec.name, spec.prokey);
  await submitCreateProject(page);
  if (spec.enterDesigner === false) { return; }
  await openDesignerByName(page, spec.name);
  const cycleNeeded = !!spec.cycleLabel && spec.cycleLabel !== '季度';
  const daysNeeded = spec.publishDays != null || spec.appealDays != null;
  const confirmNeeded = spec.needConfirm != null;
  if (cycleNeeded || daysNeeded || confirmNeeded) {
    await setCycleConfig(page, {
      cycleLabel: cycleNeeded ? spec.cycleLabel : undefined,
      publishDays: spec.publishDays,
      appealDays: spec.appealDays,
      needConfirm: spec.needConfirm,
      confirmDays: spec.confirmDays,
    });
  }
  if (spec.grades?.length) {
    await setGradeLines(page, spec.grades);
  }
}

export async function submitCreateProject(page: Page): Promise<void> {
  await page.locator('.el-drawer:visible').getByRole('button', { name: '提交创建' }).click();
  await page.locator('.el-drawer:visible').waitFor({ state: 'hidden', timeout: 20000 });
}

/** 列表里按项目名进设计器 */
export async function openDesignerByName(page: Page, name: string): Promise<void> {
  const row = page.locator('.el-table__row').filter({ hasText: PREFIX + name }).first();
  await row.getByRole('button', { name: '设计' }).click();
  await page.locator('.perf-design-drawer').waitFor({ state: 'visible' });
}

/** 选中树节点（按组名） */
export async function selectTreeNode(page: Page, name: string): Promise<void> {
  await page.locator('.group-tree .group-node-card').filter({ hasText: name }).first().click();
}

/** R35 组卡片 ⋯ 菜单项（树工具条已撤除；作用对象=当前选中卡，菜单项文案同旧按钮）。
 *  每卡一个下拉实例，teleport 弹层关闭后仍留 DOM——必须 :visible 限定当前打开的那层 */
async function openCardMenu(page: Page, itemText: string): Promise<void> {
  const card = page.locator('.el-tree-node.is-current .group-node-card').first();
  await card.hover();
  await card.locator('.node-more').click();
  const item = page.locator('.perf-card-menu:visible .el-dropdown-menu__item')
    .filter({ hasText: itemText });
  await item.click();
  await page.locator('.perf-card-menu:visible').waitFor({ state: 'hidden', timeout: 5000 })
    .catch(() => undefined);
}

/** 在当前选中聚合组下添加环评组（F7 术语统一：评价组→环评组，菜单项文案同步） */
export async function addEvalGroup(page: Page, name: string, key: string): Promise<void> {
  await openCardMenu(page, '添加环评组');
  const dlg = page.locator('.el-dialog:visible').last();
  await formItem(page, '分组名称', dlg).locator('input').fill(name);
  await formItem(page, '分组标识', dlg).locator('input').fill(key);
  const respP = page.waitForResponse(
    (r) => r.url().includes('/api/perfgroup') && r.request().method() === 'POST',
    { timeout: 8000 },
  ).catch(() => null);
  await dlg.getByRole('button', { name: '保存' }).click();
  const resp = await respP;
  if (resp) {
    const body = await resp.text();
    if (!body.includes('"code":1')) {
      throw new Error('新建评价组接口返回失败: ' + body);
    }
  }
  await assertDialogClosed(page, dlg, '新建评价组');
}

/** 弹窗保存后应关闭；未关闭时抓 toast/表单错误，便于诊断 */
async function assertDialogClosed(page: Page, dlg: Locator, what: string): Promise<void> {
  try {
    await dlg.waitFor({ state: 'hidden', timeout: 8000 });
  } catch {
    const toast = await page.locator('.el-message:visible').allInnerTexts().catch(() => []);
    const formErr = await dlg.locator('.el-form-item__error:visible').allInnerTexts().catch(() => []);
    throw new Error(`${what}保存后弹窗未关闭；toast=${toast.join('|')}；表单错误=${formErr.join('|')}`);
  }
}

/** 右侧基本信息卡设置组权重并保存（前置：已选中要设权重的组——根组无权重字段）。
 *  F7 面板改版后：基本信息卡默认折叠（basicOpen=false），权重与标识同处 .key-weight 行，
 *  数字框锚定 .pair-input（不再用含"权重"文字的 form-item，避免误中"汇总"只读 select）。
 *  两个 2026-12 漂移点：
 *  ①设计器简化（801778e0）后建组弹窗自带权重（默认 100），同值填充不翻脏标记——先填过渡值
 *    再填目标值强制 dirtyBasic 翻真；且必须走完整 savePanel（成功回调清其他保存域脏标记+重载，
 *    旧用例切节点不弹「未保存」确认框依赖这一下）。
 *  ②DOM 重排后全设计器有三个「保存修改」按钮（基本信息/评价人单元/指标项三保存域），
 *    裸 .first() 会命中别的域（其脏标记不随权重翻→恒禁用）；保存钮按输入框所在 form 就近定位。 */
export async function setPanelWeight(page: Page, weight: number): Promise<void> {
  const panel = page.locator('.designer-body');
  const num = panel.locator('.pair-input input[type="number"]').first();
  //卡折叠时权重框不在可见 DOM，先点首张卡（基本信息）的「展开」
  if (!(await num.isVisible().catch(() => false))) {
    await panel.locator('.fds-toggle').first().click();
    await num.waitFor({ state: 'visible', timeout: 8000 });
  }
  //权重输入与本卡保存钮同处一个 .prop-form，按最近 form 锁定本保存域，避开同名按钮
  const saveBtn = num.locator('xpath=ancestor::form[1]')
    .getByRole('button', { name: '保存修改' });
  //过渡值恒与目标值不同（权重非负；目标为 0 时用 1），两次填充后终值=目标值且脏标记必翻真
  const interim = weight > 0 ? weight - 1 : 1;
  await num.fill(String(interim));
  await num.blur();
  await num.fill(String(weight));
  await num.blur();
  await saveBtn.waitFor({ state: 'visible', enabled: true, timeout: 8000 });
  await saveBtn.click();
  await page.waitForTimeout(300);
}

/** 添加评价人单元（七型+权重+票间聚合等通过 options 传入，选项文本见 utils） */
export async function addUnit(page: Page, cfg: {
  name: string;
  key: string;
  weight: number;
  typeLabel: string;
  /**多人聚合选项文案，如 去极值平均 */
  aggrLabel?: string;
  /**trimmean 去掉最高最低各 N 个 */
  trimN?: number;
  /**6 型：引用的360评价人组名称（须先用 createRaterGroup 建好） */
  raterGroupName?: string;
  failsafeLabel?: string;
  anonymous?: boolean;
  sourceName?: string;   //7 型数据提取：数据来源注记
  pickUsers?: string[];  //5 型指定人：选择人员窗勾选的登录名
  pickFirstPost?: boolean;  //3 型上级岗位：选择窗勾第一行
  pickFirstDuty?: boolean;  //4 型上级职务：选择窗勾第一行
}): Promise<void> {
  await page.getByRole('button', { name: /添加评价人单元/ }).click();
  const dlg = page.locator('.el-dialog:visible').last();
  await formItem(page, '单元名称', dlg).locator('input').fill(cfg.name);
  await formItem(page, '单元标识', dlg).locator('input').fill(cfg.key);
  await formItem(page, '单元权重', dlg).locator('input').fill(String(cfg.weight));
  await selectOption(page, formItem(page, '评价人类型', dlg).locator('.el-select'), cfg.typeLabel);

  if (cfg.pickFirstPost) {
    //不能按标签过滤 form-item：「评价人类型」项显示值也含"上级岗位"，直接按按钮名找
    await dlg.getByRole('button', { name: '选择岗位' }).click();
    await chooseFirstRow(page);
  }
  if (cfg.pickFirstDuty) {
    await dlg.getByRole('button', { name: '选择职务' }).click();
    await chooseFirstRow(page);
  }
  if (cfg.pickUsers) {
    await dlg.getByRole('button', { name: '选择人员' }).click();
    const choose = page.locator('.el-dialog:visible').filter({ hasText: '选择用户' }).last();
    //等表格加载完成+静默期再勾选：复开窗时勾选若落在数据替换前会被清（竞态，实测抓出）
    await choose.locator('.el-loading-mask').first()
      .waitFor({ state: 'hidden', timeout: 8000 }).catch(() => undefined);
    await page.waitForTimeout(600);
    for (const login of cfg.pickUsers) {
      const row = choose.locator('.el-table__row').filter({ hasText: login }).first();
      await row.waitFor({ state: 'visible' });
      const cb = row.locator('.el-checkbox').first();
      for (let i = 0; i < 3; i++) {
        if ((await cb.getAttribute('class'))?.includes('is-checked')) { break; }
        await row.locator('.el-checkbox__inner').first().click();
        await page.waitForTimeout(400);
      }
      await expect(cb).toHaveClass(/is-checked/);
    }
    await expect(choose.getByRole('button', { name: '批量选择' })).toBeEnabled();
    await choose.getByRole('button', { name: '批量选择' }).click();
    //批量选择二次确认（ElMessageBox"确认选择?"）→ 确定
    const okBtn = page.getByRole('button', { name: /确定|OK/ }).last();
    await okBtn.click();
    await choose.waitFor({ state: 'hidden' });
  }
  //F6-5 起 7 型「数据来源/规则名称」输入框废弃，改为按指标计分值的数据提取规则矩阵；
  //建单元时尚未挂指标、矩阵为空可直接保存（接管校验在项目发布闸，不在单元保存）。
  //cfg.sourceName 字段保留仅向后兼容旧 spec 传参，不再有对应控件可填。
  if (cfg.raterGroupName) {
    await selectOption(page, formItem(page, '评价人组', dlg).locator('.el-select'),
      cfg.raterGroupName);
  }
  if (cfg.aggrLabel) {
    await selectOption(page, formItem(page, '多人聚合', dlg).locator('.el-select'), cfg.aggrLabel);
    if (cfg.trimN != null) {
      await formItem(page, '多人聚合', dlg).locator('.aggr-num input').fill(String(cfg.trimN));
    }
  }
  if (cfg.failsafeLabel) {
    await selectOption(page, formItem(page, '解析失败', dlg).locator('.el-select'), cfg.failsafeLabel);
  }
  if (cfg.anonymous) {
    const sw = formItem(page, '匿名评价', dlg).locator('.el-switch');
    const cls = await sw.getAttribute('class');
    if (!cls?.includes('is-checked')) {
      await sw.click();
    }
  }
  //保存后立即监听 toast（el-message 3 秒即逝，事后抓取为空）
  const toastP = page.locator('.el-message').first().waitFor({ state: 'visible', timeout: 4000 })
    .then(() => page.locator('.el-message').first().innerText())
    .catch(() => '');
  await dlg.getByRole('button', { name: '保存' }).click();
  const toast = await toastP;
  try {
    await dlg.waitFor({ state: 'hidden', timeout: 8000 });
  } catch {
    throw new Error(`单元${cfg.name}保存后弹窗未关闭；toast=${toast || '(无)'}`);
  }
}

/** 打开设计器头部「360评价组」管理窗（须在设计器页内） */
export async function openRaterGroups(page: Page): Promise<void> {
  await page.getByRole('button', { name: '360评价组' }).click();
  const dlg = page.locator('.el-dialog:visible').last();
  await dlg.getByText('候选组列表').waitFor({ state: 'visible' });
}

/** 关闭360评价组管理窗 */
export async function closeRaterGroups(page: Page): Promise<void> {
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '候选组列表' }).last();
  await dlg.locator('.el-dialog__headerbtn').click();
  await dlg.waitFor({ state: 'hidden', timeout: 8000 });
}

/**
 * 在已打开的360组管理窗内新建一个评价人组（候选范围=勾选第一个角色）。
 * raterCount=评价人数 N（空=全员；直接发卷候选>N 随机取 N，HR圈定为建议人数）；
 * minVotes=最少有效票（算分闸）。建成后管理窗保持打开，可连续建多个。
 */
export async function createRaterGroup(page: Page, cfg: {
  name: string;
  raterCount?: number;
  minVotes?: number;
  pickModeLabel?: string;  //默认"直接发卷"，可传"HR圈定"
}): Promise<void> {
  const listDlg = page.locator('.el-dialog:visible').filter({ hasText: '候选组列表' }).last();
  await listDlg.getByRole('button', { name: '新建评价人组' }).click();
  const edit = page.locator('.el-dialog:visible').last();
  await formItem(page, '组名', edit).locator('input').fill(cfg.name);
  if (cfg.pickModeLabel) {
    await edit.locator('.el-radio').filter({ hasText: cfg.pickModeLabel }).click();
  }
  //候选范围：角色选择抽屉，第一行行内「选择」链接（单选直填即关）
  await edit.getByRole('button', { name: '选择角色' }).click();
  const drawer = page.locator('.el-drawer:visible').last();
  await drawer.locator('.el-table__row').first().waitFor({ state: 'visible' });
  await drawer.locator('.el-table__row').first().getByRole('button', { name: '选择' }).click();
  await drawer.waitFor({ state: 'hidden', timeout: 8000 });
  if (cfg.raterCount != null) {
    await formItem(page, '评价人数', edit).locator('input').fill(String(cfg.raterCount));
  }
  if (cfg.minVotes != null) {
    await formItem(page, '最少有效票', edit).locator('input').fill(String(cfg.minVotes));
  }
  await edit.getByRole('button', { name: '保存' }).last().click();
  await edit.waitFor({ state: 'hidden', timeout: 8000 });
  await listDlg.getByText(cfg.name).first().waitFor({ state: 'visible' });
}

/** 岗位/职务选择窗：点第一行行内「选择」链接（单选直填即关窗） */
async function chooseFirstRow(page: Page): Promise<void> {
  const choose = page.locator('.el-dialog:visible').last();
  const row = choose.locator('.el-table__row').first();
  await row.waitFor({ state: 'visible' });
  await row.getByRole('button', { name: '选择' }).click();
  await choose.waitFor({ state: 'hidden', timeout: 8000 }).catch(() => undefined);
}

/** 挂接指标：「+添加指标」是下拉菜单，先选「指标库引用」开抽屉→按名称查→勾选→批量挂接 */
export async function attachIndicator(page: Page, indNameWithPrefix: string): Promise<void> {
  await page.getByRole('button', { name: '添加指标' }).click();
  await page.locator('.el-dropdown-menu:visible .el-dropdown-menu__item')
    .filter({ hasText: '指标库引用' }).click();
  //用特征文本锁定本抽屉：不能 .el-drawer.last()——设计器本身也是 el-drawer，
  //挂接抽屉关闭后惰性 locator 会漂移到设计器大抽屉上（waitFor hidden 永远超时）
  const drawer = page.locator('.el-drawer:visible').filter({ hasText: '挂接指标到' });
  await drawer.waitFor({ state: 'visible' });
  //Data_querys 名称|标识 查询框
  await drawer.locator('input').first().fill(indNameWithPrefix);
  await drawer.locator('input').first().press('Enter');
  const row = drawer.locator('.el-table__row').filter({ hasText: indNameWithPrefix }).first();
  await row.waitFor({ state: 'visible' });
  //点可视方块（.el-checkbox__inner）；点 label 整体在表格行内偶发落空
  await row.locator('.el-checkbox__inner').first().click();
  await expect(row.locator('.el-checkbox').first()).toHaveClass(/is-checked/);
  await drawer.getByRole('button', { name: /批量挂接/ }).click();
  //二次确认（ElMessageBox：类名是 .el-message-box 非 .el-dialog）→ 开始挂接
  const confirmBtn = page.getByRole('dialog').filter({ hasText: '开始挂接' })
    .getByRole('button', { name: '开始挂接' });
  await confirmBtn.click();
  //挂接成功后行按钮变「已挂接」；无头抽屉（with-header=false）无关闭钮，ESC 关闭。
  //先等确认框完全消失（残留 overlay 会吃掉按键）
  await expect(drawer.getByRole('button', { name: '已挂接' }).first()).toBeVisible();
  await page.locator('.el-message-box').waitFor({ state: 'hidden', timeout: 5000 }).catch(() => {});
  await page.waitForTimeout(400);
  await page.keyboard.press('Escape');
  await drawer.waitFor({ state: 'hidden', timeout: 8000 });
}

/** 打开挂接指标项编辑窗（点指标项卡片主体），返回弹窗 locator */
export async function openGitemEditor(page: Page, indNameWithPrefix: string): Promise<Locator> {
  const card = page.locator('.unit-card').filter({ hasText: indNameWithPrefix }).first();
  await card.locator('.unit-card__main').click();
  //挂接窗改版后"取值方式"文案已移除，编辑态弹窗标题=「配置挂接指标」（新增态才是「挂接指标」）
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '配置挂接指标' }).last();
  await dlg.waitFor({ state: 'visible' });
  return dlg;
}

/** 编辑窗保存并等待关闭 */
async function saveGitemEditor(page: Page, dlg: Locator): Promise<void> {
  await dlg.getByRole('button', { name: '保存' }).click();
  await dlg.waitFor({ state: 'hidden', timeout: 10000 });
}

/** 打开挂接卡片配置权重并保存 */
export async function setGitemWeight(page: Page, indNameWithPrefix: string, weight: number): Promise<void> {
  const dlg = await openGitemEditor(page, indNameWithPrefix);
  await formItem(page, '指标权重', dlg).locator('input[type="number"]').fill(String(weight));
  await saveGitemEditor(page, dlg);
}

/** 挂接卡片配三级目标（底线/目标/挑战）。valueName=数字指标值名称（行定位用） */
export async function setGitemTarget(
  page: Page,
  indNameWithPrefix: string,
  valueName: string,
  t: { base?: number; target?: number; stretch?: number },
): Promise<void> {
  const dlg = await openGitemEditor(page, indNameWithPrefix);
  //档分锚点/三级目标值是两个分区各带独立「展开」文本钮；目标区的在 DOM 序靠后（选项型
  //指标档分区默认展开时钮变「收起」，last() 恒指向目标区）
  const expander = dlg.getByText('展开', { exact: true }).last();
  if (await expander.isVisible().catch(() => false)) {
    await expander.click();
  }
  const row = dlg.locator('.target-row').filter({ hasText: valueName }).first();
  await row.waitFor({ state: 'visible' });
  const nums = row.locator('.target-num input');
  if (t.base != null) { await nums.nth(0).fill(String(t.base)); }
  if (t.target != null) { await nums.nth(1).fill(String(t.target)); }
  if (t.stretch != null) { await nums.nth(2).fill(String(t.stretch)); }
  await nums.first().blur();
  await saveGitemEditor(page, dlg);
}

/** 挂接卡片配跨级加减分。trigger=option 勾档触发 / number 录入值入范围触发；action=setto 置分 / add 加减 */
export async function setGitemVeto(page: Page, indNameWithPrefix: string, cfg: {
  valueName: string;   //触发指标值名（下拉项 label 前缀，如"是否成立（vc·选项）"）
  optLabel?: string;   //option 触发：触发档 label（如"投诉成立"）
  rangeMin?: number;   //number 触发：录入值下限（不填=不限）
  rangeMax?: number;   //number 触发：录入值上限
  action: 'setto' | 'add';
  scopeText: string;   //作用域下拉项（如"总分（总分）"）
  value: number;
}): Promise<void> {
  const dlg = await openGitemEditor(page, indNameWithPrefix);
  //规则开关
  const sw = dlg.locator('.el-form-item').filter({ hasText: '规则开关' }).locator('.el-switch');
  if (!(await sw.getAttribute('class'))?.includes('is-checked')) {
    await sw.click();
  }
  //触发条件：指标值下拉 → 触发档（option）或范围（number）
  const trig = dlg.locator('.el-form-item').filter({ hasText: '触发条件' }).first();
  await selectOption(page, trig.locator('.el-select').first(), cfg.valueName);
  if (cfg.optLabel != null) {
    await selectOption(page, trig.locator('.el-select').nth(1), cfg.optLabel);
  } else {
    const range = trig.locator('.veto-range input');
    if (cfg.rangeMin != null) { await range.nth(0).fill(String(cfg.rangeMin)); }
    if (cfg.rangeMax != null) { await range.nth(1).fill(String(cfg.rangeMax)); }
  }
  //动作：置为固定分 / 加减分
  const radioText = cfg.action === 'add' ? '加减分' : '置为固定分';
  await dlg.locator('.el-radio').filter({ hasText: radioText }).click();
  //执行规则：作用域 + 值
  const exec = dlg.locator('.el-form-item').filter({ hasText: '执行规则' }).first();
  await selectOption(page, exec.locator('.el-select').first(), cfg.scopeText);
  await exec.locator('.veto-num input').fill(String(cfg.value));
  await saveGitemEditor(page, dlg);
}

/** 当前选中聚合组下添加引用组：两步——先分组表单建组（名称/标识），再选中组面板
 *  「添加项目」挂被引项目行（项目+权重+实例聚合+缺失策略） */
export async function addRefGroup(page: Page, name: string, key: string, cfg: {
  refProjectName: string;
  weight?: number;
  aggrLabel: string; //实例聚合：平均/累加/取最近/取最大/取最小
  missingLabel?: string; //实例缺失：跳过/按 0/阻塞
}): Promise<void> {
  await openCardMenu(page, '添加引用组');
  const gdlg = page.locator('.el-dialog:visible').last();
  await formItem(page, '分组名称', gdlg).locator('input').fill(name);
  await formItem(page, '分组标识', gdlg).locator('input').fill(key);
  await gdlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, gdlg, '新建引用组');

  await selectTreeNode(page, name);
  await page.getByRole('button', { name: '添加项目' }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '被引项目' }).last();
  await dlg.waitFor({ state: 'visible' });
  //被引项目是 filterable 下拉且全量项目很多，直接点选项会因虚拟滚动/不可见超时；先输入名称过滤再选
  const refSelect = formItem(page, '被引项目', dlg).locator('.el-select');
  await refSelect.click();
  await refSelect.locator('input').fill(cfg.refProjectName);
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item')
    .filter({ hasText: cfg.refProjectName }).first().click();
  if (cfg.weight != null) {
    await formItem(page, '权重', dlg).locator('input').fill(String(cfg.weight));
  }
  await selectOption(page, formItem(page, '实例聚合', dlg).locator('.el-select'), cfg.aggrLabel);
  if (cfg.missingLabel) {
    await selectOption(page, formItem(page, '实例缺失', dlg).locator('.el-select'), cfg.missingLabel);
  }
  await dlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, dlg, '引用项目行');
}

/** 等次规则窗（设计页头部按钮，R34）：先确保定档（新建默认不定档，表格隐藏在开关之下），
 *  行数对齐（删多余/点「添加等次」补不够，新行 key 空需手填），可改 key/名称+只填分数下限
 *  （上限列只读，自动=上一档下限），保存关窗。max 传期望值用于断言派生结果。 */
/** 打开等次规则窗（不定档开关关掉）并铺好档字典（键/名），行数对齐；两向导共用前导 */
async function openGradeRuleWithDict(
  page: Page,
  lines: { key?: string; name?: string }[],
): Promise<Locator> {
  await page.getByRole('button', { name: '等次规则' }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '等次规则' }).last();
  await dlg.waitFor({ state: 'visible' });
  //不定档开关若开着（新项目默认）先关掉，等次清单表格随之出现（空表）
  const sw = dlg.locator('.el-switch').first();
  if ((await sw.getAttribute('class'))?.includes('is-checked')) {
    await sw.click();
  }
  //档字典（P3-F5：档行无分数线列，key/名称/位次；行数对齐）
  const rows = dlg.locator('.grade-table .el-table__row');
  while ((await rows.count()) > lines.length) {
    await rows.nth(1).getByRole('button', { name: '删' }).click();
  }
  while ((await rows.count()) < lines.length) {
    await dlg.getByRole('button', { name: '添加等次' }).click();
  }
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (line == null) { continue; }
    const row = rows.nth(i);
    const textInputs = row.locator('.el-input__inner');
    if (line.key) {
      await textInputs.nth(0).fill(line.key);
    }
    if (line.name) {
      await textInputs.nth(1).fill(line.name);
    }
  }
  return dlg;
}

export async function setGradeLines(
  page: Page,
  lines: { key?: string; name?: string; min?: number; max?: number }[],
): Promise<void> {
  const dlg = await openGradeRuleWithDict(page, lines);
  //分数线走「添加规则→⭐向导：按分数线定档」（向导已并入添加规则菜单；v4 去容器层）
  await dlg.getByRole('button', { name: '添加规则 ▾' }).first().click();
  await page.locator('.el-dropdown-menu:visible .el-dropdown-menu__item')
    .filter({ hasText: '按分数线定档' }).click();
  const wiz = dlg.locator('.wiz');
  await wiz.waitFor({ state: 'visible' });
  const wizRows = wiz.locator('.wiz-line');
  for (let i = 0; i < lines.length; i++) {
    if (lines[i]?.min != null) {
      await wizRows.nth(i).locator('.score-input input').fill(String(lines[i].min));
      await wizRows.nth(i).locator('.score-input input').blur();
    }
  }
  await wiz.getByRole('button', { name: '生成树（覆盖现有树）' }).click();
  await wiz.waitFor({ state: 'hidden' });
  //树已生成（保存期后端 normalize 树 schema=保存闸；max 参数随区间派生不再单列断言）
  await dlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, dlg, '等次规则');
}

/**
 * F6b 向导二「分数线劈池+池内比例槽」（10 号式 rank 树）：line 分以下直定 belowGrade，
 * 以上入池按 slots（高档在前，label=档字典 "key 名称"）比例取人、restGrade 承接剩余。
 * 保存关窗；随后可重开等次窗用等次测试卡直测时间线/名额台账。
 */
export async function setGradeRankWizard(
  page: Page,
  grades: { key?: string; name?: string }[],
  cfg: { line: number; below: string; slots: { grade: string; pct: number }[]; rest: string },
): Promise<void> {
  const dlg = await openGradeRuleWithDict(page, grades);
  await dlg.getByRole('button', { name: '添加规则 ▾' }).first().click();
  await page.locator('.el-dropdown-menu:visible .el-dropdown-menu__item')
    .filter({ hasText: '分数线+比例名额' }).click();
  const wiz = dlg.locator('.wiz');
  await wiz.waitFor({ state: 'visible' });
  /**
   * 向导内 select 选项：槽行打开时已预选默认档，EP 会自动滚动到已选项致 option
   * 短暂 not stable——force 点击跳过稳定判定（项已 resolved 且 visible）。
   */
  const selectInWiz = async (trigger: Locator, label: string): Promise<void> => {
    //向导内连续多个 select：teleport 面板关闭有动画，:visible 可能同时命中新旧面板，
    //取最后一个=刚打开的；选完等该面板隐藏再继续。仍偶发串台（2026-11-03 全量回归实踩：
    //兜底档选成上一步的"线下直定档"），故选后校验 trigger 显示值，不符重选，最多 3 次。
    const want = label.replace(/\s+/g, '');
    for (let attempt = 1; attempt <= 3; attempt++) {
      await trigger.click();
      const pop = page.locator('.el-select-dropdown:visible').last();
      await pop.waitFor({ state: 'visible' });
      const item = pop.locator('.el-select-dropdown__item')
        .filter({ hasText: label }).first();
      await item.click({ force: true });
      await pop.waitFor({ state: 'hidden' });
      const shown = ((await trigger.textContent()) || '').replace(/\s+/g, '');
      if (shown.includes(want)) {
        return;
      }
    }
    throw new Error(`向导下拉选择「${label}」连续 3 次未生效（下拉面板串台）`);
  };
  //注意：「组内比例槽」抬头行也带 wiz-line 类（wiz-line--head），数据行用 :not 排除后重数：
  //nth0=达标线行、nth(1+i)=比例槽行、末行=兜底档
  const dataLines = wiz.locator('.wiz-line:not(.wiz-line--head)');
  //第一行=达标线 + 线下直定档
  await dataLines.nth(0).locator('.score-input input').fill(String(cfg.line));
  await selectInWiz(dataLines.nth(0).locator('.wiz-select'), cfg.below);
  //比例槽行（初始 1 行，不足点「＋比例槽」补）
  for (let i = 0; i < cfg.slots.length; i++) {
    if (i > 0) {
      await wiz.getByRole('button', { name: '＋比例槽' }).click();
    }
    const slotRow = dataLines.nth(1 + i);
    await selectInWiz(slotRow.locator('.wiz-select'), cfg.slots[i].grade);
    await slotRow.locator('.score-input input').fill(String(cfg.slots[i].pct));
  }
  //末行=兜底档
  const lineCount = await dataLines.count();
  await selectInWiz(dataLines.nth(lineCount - 1).locator('.wiz-select'), cfg.rest);
  await wiz.getByRole('button', { name: '生成树（覆盖现有树）' }).click();
  await wiz.waitFor({ state: 'hidden' });
  await dlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, dlg, '等次规则');
}

/** 周期定义窗（设计页头部按钮，R34）：按需设节奏/公示/申诉后保存关窗（至少传一项） */
export async function setCycleConfig(page: Page, cfg: {
  cycleLabel?: string;
  publishDays?: number;
  appealDays?: number;
  /**R40 目标确认：开关+期限（工作日，可负=周期开始前；null 期限=只开开关不限期）*/
  needConfirm?: boolean;
  confirmDays?: number | null;
}): Promise<void> {
  await page.getByRole('button', { name: '周期定义' }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '周期定义' }).last();
  await dlg.waitFor({ state: 'visible' });
  if (cfg.cycleLabel) {
    await selectOption(page, formItem(page, '周期节奏', dlg).locator('.el-select'), cfg.cycleLabel);
  }
  if (cfg.needConfirm != null) {
    const item = formItem(page, '确认开关', dlg);
    const isOn = await item.locator('.el-switch').evaluate(
      (el) => el.classList.contains('is-checked'));
    if (isOn !== cfg.needConfirm) {
      await item.locator('.el-switch').click();
    }
    if (cfg.needConfirm && cfg.confirmDays != null) {
      const days = formItem(page, '确认期限', dlg);
      await days.locator('input').fill(String(cfg.confirmDays));
      await days.locator('input').blur();
    }
  }
  if (cfg.publishDays != null) {
    const item = formItem(page, '结果公示', dlg);
    await item.locator('input').fill(String(cfg.publishDays));
    await item.locator('input').blur();
  }
  if (cfg.appealDays != null) {
    const item = formItem(page, '申诉期', dlg);
    await item.locator('input').fill(String(cfg.appealDays));
    await item.locator('input').blur();
  }
  await dlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, dlg, '周期定义');
}

/** 在当前选中聚合组下添加聚合组（叶评价组用 addEvalGroup） */
export async function addAggGroup(page: Page, name: string, key: string): Promise<void> {
  await openCardMenu(page, '添加聚合组');
  const dlg = page.locator('.el-dialog:visible').last();
  await formItem(page, '分组名称', dlg).locator('input').fill(name);
  await formItem(page, '分组标识', dlg).locator('input').fill(key);
  await dlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, dlg, '新建聚合组');
}

/**
 * 公式编辑器换代后（2026-11-27）的填写链路：主表单只剩只读回显条 .fe-strip，
 * textarea 在 teleport 到 body 的编辑器弹窗内——点回显条开窗→弹窗内填写→弹窗"保存"回写→关窗。
 * @param editorRoot 回显条所在的宿主容器（面板/分区卡）
 */
async function fillFormulaViaEditor(page: Page, editorRoot: Locator, formula: string): Promise<void> {
  await editorRoot.locator('.formula-editor .fe-strip').click();
  const dlg = page.locator('.farm-section-dialog:visible').last();
  await dlg.waitFor({ state: 'visible' });
  await dlg.locator('textarea').fill(formula);
  await dlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, dlg, '公式编辑器');
}

/** 聚合组/根组面板：汇总方式切「公式」+填公式+保存（公式经编辑器弹窗录入） */
export async function setGroupFormula(page: Page, formula: string): Promise<void> {
  const panel = page.locator('.designer-body');
  await selectOption(page,
    formItem(page, '汇总', panel).locator('.el-select'), '公式（自定义子组汇总表达式）');
  await fillFormulaViaEditor(page, panel, formula);
  await panel.locator('.prop-form .save-row').getByRole('button', { name: '保存修改' }).click();
  await page.waitForTimeout(600);
}

/** 评价组面板：指标汇总方式切「公式」+填公式+保存（指标项卡独立保存域） */
export async function setItemAggrFormula(page: Page, formula: string): Promise<void> {
  await setItemAggr(page, '公式（自定义指标汇总表达式）');
  const panel = page.locator('.designer-body');
  const box = panel.locator('.child-aggr').filter({ hasText: '指标汇总到评价人' });
  await fillFormulaViaEditor(page, box, formula);
  await box.locator('.save-row').getByRole('button', { name: '保存修改' }).click();
  await page.waitForTimeout(600);
}

/** 评价组面板：指标汇总方式切换（如"取平均分（指标权重不参与）"——纯加减分规则组用） */
export async function setItemAggr(page: Page, aggrLabel: string): Promise<void> {
  const panel = page.locator('.designer-body');
  const box = panel.locator('.child-aggr').filter({ hasText: '指标汇总到评价人' });
  await selectOption(page, box.locator('.el-select').first(), aggrLabel);
  await box.locator('.save-row').getByRole('button', { name: '保存修改' }).click();
  await page.waitForTimeout(600);
}

/** 当前评价组声明引用参数（F4 起增删改即时落库，弹窗保存即 PUT，无需再点基本信息卡） */
export async function addRefParam(page: Page, refProjectName: string, aggrLabel: string): Promise<void> {
  const panel = page.locator('.designer-body');
  await panel.getByRole('button', { name: '添加引用项目' }).click();
  const dlg = page.locator('.el-dialog:visible').last();
  await selectOption(page, formItem(page, '引用项目', dlg).locator('.el-select'), refProjectName);
  await selectOption(page, formItem(page, '实例聚合', dlg).locator('.el-select'), aggrLabel);
  await dlg.getByRole('button', { name: '保存' }).click();
  await assertDialogClosed(page, dlg, '引用参数');
  //即时保存 PUT 完成（成功提示出现）
  await page.getByText('引用参数已保存').first().waitFor({ state: 'visible', timeout: 10000 });
  await page.waitForTimeout(300);
}

/** 挂接卡片档分锚点覆盖：按档名改档分（选项型挂接默认展开） */
export async function overrideOptionScore(
  page: Page, indNameWithPrefix: string, optLabel: string, score: number,
): Promise<void> {
  const dlg = await openGitemEditor(page, indNameWithPrefix);
  const row = dlg.locator('.map-row').filter({ hasText: optLabel }).first();
  await row.waitFor({ state: 'visible' });
  await row.locator('.map-score input').fill(String(score));
  await row.locator('.map-score input').blur();
  await saveGitemEditor(page, dlg);
}

/** 挂接卡片开启动态行+选行聚合 */
export async function setGitemDynamic(
  page: Page, indNameWithPrefix: string, aggrLabel: string,
): Promise<void> {
  const dlg = await openGitemEditor(page, indNameWithPrefix);
  const sw = formItem(page, '动态加行', dlg).locator('.el-switch');
  if (!(await sw.getAttribute('class'))?.includes('is-checked')) {
    await sw.click();
  }
  await selectOption(page, formItem(page, '行聚合', dlg).locator('.el-select'), aggrLabel);
  await saveGitemEditor(page, dlg);
}

/** 关闭校验报告窗（footer「知道了」） */
export async function closeValidation(page: Page): Promise<void> {
  const btn = page.getByRole('button', { name: '知道了' });
  if (await btn.isVisible().catch(() => false)) {
    await btn.click();
    await btn.waitFor({ state: 'hidden' });
  }
}

/*--------------------------------- F7 结果运用规则 ---------------------------------*/

/** 关闭设计器大抽屉（贴边把手；若有未保存面板修改弹确认则走"直接关闭"） */
export async function closeDesigner(page: Page): Promise<void> {
  await page.locator('.perf-design-drawer .drawer-pull').first().click();
  const box = page.locator('.el-message-box:visible').filter({ hasText: '未保存' });
  if (await box.count()) {
    await box.getByRole('button', { name: '直接关闭' }).click();
  }
  await page.locator('.perf-design-drawer').waitFor({ state: 'hidden', timeout: 15000 });
}

/** 打开设计页头部「结果规则」窗（R34；规则即改即存，关窗不影响已存规则） */
export async function openResultRuleWin(page: Page): Promise<void> {
  await page.getByRole('button', { name: '结果规则' }).click();
  await page.locator('.el-dialog:visible').filter({ hasText: '结果规则' }).last()
    .waitFor({ state: 'visible' });
}

/** 关闭结果规则窗（右上 X 与取消同路径；无本地态不弹确认） */
export async function closeResultRuleWin(page: Page): Promise<void> {
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '结果规则' }).last();
  await dlg.getByRole('button', { name: '取消' }).click();
  await dlg.waitFor({ state: 'hidden', timeout: 15000 });
}

export interface ResultRuleSpec {
  /** 等次 key（D/A/...）或 EXEMPT */
  grade: string;
  /** 触发类型文案：当次 / 连续 N 次 / 累计 N 次，默认当次 */
  triggerLabel?: string;
  /** 连续/累计次数 N（≥1） */
  num?: number;
  /** 事件选择器：分组标题（如 员工与组织） */
  eventGroup: string;
  /** 事件选择器：对象标题（如 用户） */
  eventObject: string;
  /** 事件选择器：动作标题（如 调岗） */
  eventAction: string;
  /** 事件静态参数（按参数中文名填值），全选填 */
  params?: { label: string; value: string }[];
}

/** 在设计页"结果规则"窗添加一条规则（弹窗内完成事件三级点选+参数+保存） */
export async function addResultRule(page: Page, spec: ResultRuleSpec): Promise<void> {
  const win = page.locator('.el-dialog:visible').filter({ hasText: '结果规则' }).last();
  await win.getByRole('button', { name: '添加规则' }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '添加结果规则' }).last();
  await dlg.waitFor({ state: 'visible' });

  //等次（选项形态 "D 差"；EXEMPT 固定项含长文案）
  const gradeTrigger = formItem(page, '等次', dlg).locator('.el-select').first();
  await selectOption(page, gradeTrigger, spec.grade === 'EXEMPT' ? 'EXEMPT' : spec.grade);

  //触发类型
  await dlg.locator('.el-radio').filter({ hasText: spec.triggerLabel ?? '当次' }).first().click();
  if (spec.num != null) {
    await formItem(page, '次数 N', dlg).locator('input[type="number"]').fill(String(spec.num));
  }

  //事件选择器：分组→对象→动作（event_choose 三级点选弹窗）。
  //用其独有的 .evc-body/搜索框锁定（规则弹窗本身也含"选择事件"按钮文字，不能只靠标题 filter）
  await dlg.getByRole('button', { name: '选择事件' }).click();
  const chooser = page.locator('.el-dialog:visible').filter({ has: page.locator('.evc-body') }).last();
  await chooser.waitFor({ state: 'visible' });
  await chooser.locator('.evc-group').filter({ hasText: spec.eventGroup }).first().click();
  const objCard = chooser.locator('.evc-object').filter({ hasText: spec.eventObject }).first();
  await objCard.locator('.evc-action').filter({ hasText: spec.eventAction }).first().click();
  await chooser.waitFor({ state: 'hidden' });

  //事件静态参数（按参数行中文名定位；TEXT=textarea/input、数值=number、日期=date 输入）
  for (const p of spec.params ?? []) {
    const row = dlg.locator('.param-row').filter({ hasText: p.label }).first();
    const ta = row.locator('textarea');
    if (await ta.count()) {
      await ta.fill(p.value);
    } else {
      const num = row.locator('input[type="number"]');
      if (await num.count()) {
        await num.fill(p.value);
      } else {
        await row.locator('input').first().fill(p.value);
      }
    }
  }

  await dlg.getByRole('button', { name: '保存' }).click();
  await dlg.waitFor({ state: 'hidden', timeout: 15000 });
  await page.waitForTimeout(400);
}

/** "结果规则"窗表格内规则行数 */
export async function resultRuleCount(page: Page): Promise<number> {
  return page.locator('.el-dialog:visible .rp-table .el-table__row').count();
}
