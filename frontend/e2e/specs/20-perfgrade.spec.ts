import { test, expect, type Page } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight, setGradeLines, setGradeRankWizard,
  setTdataAutoFill,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * P3-F4 分档树定档引擎·编辑现场试算（详设 §2.3/§11，R42）：
 * 向导一生成四档分数线树→录票→根组「运算（含定档）」一次出分+档位+名次；
 * 分档卡（等次规则窗内）草稿树 gradeOverride 直测。
 * 引擎边界（并列溢出/末位全降/资格跳过/分段/双跑）在后端矩阵单测覆盖。
 */

const card = (page: Page) => page.locator('.tdc');

async function openTestDrawer(page: Page): Promise<void> {
  await page.locator('.ptd-handle').click();
  await card(page).waitFor({ state: 'visible' });
}

async function addPerson(page: Page, name: string): Promise<void> {
  await card(page).getByRole('button', { name: /添加被评人/ }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '添加被评人' });
  await dlg.waitFor({ state: 'visible' });
  await dlg.locator('.pp-form input').first().fill(name);
  await dlg.getByRole('button', { name: '添加' }).click();
  await dlg.waitFor({ state: 'hidden' });
}

const personCard = (page: Page, name: string) =>
  card(page).locator('.tdc-card').filter({ hasText: name });

/** 评价组人卡录一张分值票（2026-11-04 起：数据录入→身份小窗建样本→数字行内直录→存入）*/
async function fillScoreTicket(page: Page, person: string, num: number): Promise<void> {
  await personCard(page, person).getByRole('button', { name: '数据录入' }).click();
  const dlg = page.locator('.el-dialog:visible').filter({ hasText: '测试数据-' });
  await dlg.waitFor({ state: 'visible' });
  //＋新增样本→身份小窗：选单元（唯一项）→评价人本人型预填→创建并录入
  await dlg.locator('.gt-card-add').click();
  //按弹窗标题精确定位内层小窗：外层录入窗含「＋新增样本」按钮文案，hasText 过滤会误匹配
  const add = page.locator('.el-dialog:visible')
    .filter({ has: page.locator('.el-dialog__title', { hasText: '新增样本' }) });
  await add.waitFor({ state: 'visible' });
  await add.locator('.el-select').first().click();
  await page.locator('.el-select-dropdown:visible .el-select-dropdown__item').first().click();
  await add.getByRole('button', { name: '创建并录入' }).click();
  await add.waitFor({ state: 'hidden' });
  //数字值行内直录
  const input = dlg.locator('.gp-card__line').filter({ hasText: '分值' })
    .locator('.gp-inline--num input');
  await input.fill(String(num));
  await input.blur();
  await dlg.getByRole('button', { name: '存入测试数据' }).click();
  //2026-11 起单组窗附「事件记录」页=两页签形态，存完留窗，显式 ×关窗
  await dlg.locator('.el-dialog__headerbtn').click();
  await dlg.waitFor({ state: 'hidden' });
}

test.describe('F4 分档树定档', () => {
  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    //R52 自动补齐默认开；本 spec 走零卡起步手工建卡，显式关偏好保持原前置
    await setTdataAutoFill(page, false);
    await teardownE2E(page);
  });
  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('分数线四档：根组一次运算出分+档位+名次', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'f4_score', name: '考评分_F4',
      values: [{ valuekey: 'score', name: '分值', valuetype: '3', scale: 2 }],
    });
    await createProject(page, { name: '定档_F4', prokey: 'f4_grade' });

    //方案：评价组（权重100）+本人单元+指标（权重100）
    await addEvalGroup(page, '民主测评', 'f4ce');
    await selectTreeNode(page, '民主测评');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '本人', key: 'f4self', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, PREFIX + '考评分_F4');
    await setGitemWeight(page, PREFIX + '考评分_F4', 100);

    //等次：向导一四档（行序=位次高→低；向导反转生成升序区间：<60 D、60~ C、80~ B、90~ A）
    await setGradeLines(page, [
      { key: 'A', name: '优秀', min: 90 },
      { key: 'B', name: '良好', min: 80 },
      { key: 'C', name: '合格', min: 60 },
      { key: 'D', name: '待改进', min: undefined },
    ]);

    //录三人三票：95→A、85→B、50→D
    await selectTreeNode(page, '民主测评');
    await openTestDrawer(page);
    await addPerson(page, '甲高分');
    await fillScoreTicket(page, '甲高分', 95);
    await addPerson(page, '乙中分');
    await fillScoreTicket(page, '乙中分', 85);
    await addPerson(page, '丙低分');
    await fillScoreTicket(page, '丙低分', 50);

    //根组「运算（含定档）」：一次请求①~⑨
    await selectTreeNode(page, '总分');
    await openTestDrawer(page);
    await card(page).getByRole('button', { name: /运算/ }).click();

    //分与档同卡出现
    await expect(personCard(page, '甲高分').locator('.tdc-score-num')).toHaveText('95');
    await expect(personCard(page, '甲高分').locator('.tdc-grade-tag')).toContainText('A 优秀');
    await expect(personCard(page, '乙中分').locator('.tdc-grade-tag')).toContainText('B 良好');
    await expect(personCard(page, '丙低分').locator('.tdc-grade-tag')).toContainText('D 待改进');
    //名次 n/N（全体一段 3 人，并列无；按分降序 1/2/3）
    await expect(personCard(page, '甲高分').locator('.tdc-grade-rank')).toContainText('1/3');
    await expect(personCard(page, '丙低分').locator('.tdc-grade-rank')).toContainText('3/3');

    //F6b 抽屉算分卡：得分明细内「定档过程」静态步骤条（分数线树=一步定档，路径带区间）
    await personCard(page, '甲高分').locator('.tdc-drill-toggle').click();
    const timeline = personCard(page, '甲高分').locator('.gtl');
    await expect(timeline).toBeVisible();
    await expect(timeline).toContainText('定档');
    await expect(timeline.locator('.gtl-path').first()).toContainText('分数');
  });

  test('等次窗测试卡：草稿树 gradeOverride 直测（不保存也出档）', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'f4_draft', name: '考评分_F4D',
      values: [{ valuekey: 'score', name: '分值', valuetype: '3', scale: 2 }],
    });
    await createProject(page, { name: '草稿定档_F4', prokey: 'f4_draft' });
    await addEvalGroup(page, '评价', 'f4dce');
    await selectTreeNode(page, '评价');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '本人', key: 'f4dself', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, PREFIX + '考评分_F4D');
    await setGitemWeight(page, PREFIX + '考评分_F4D', 100);

    //录一个 77 分的人
    await openTestDrawer(page);
    await addPerson(page, '丁七');
    await fillScoreTicket(page, '丁七', 77);

    //关测试抽屉（遮挡头部按钮）→等次窗：向导两档（高档在上：C 60+ / D <60）
    await page.locator('.ptd-handle').click();
    await setGradeLines(page, [
      { key: 'C', name: '合格', min: 60 },
      { key: 'D', name: '待改进', min: undefined },
    ]);
    await page.getByRole('button', { name: '等次规则' }).click();
    const win = page.locator('.el-dialog:visible').filter({ hasText: '等次规则' }).last();
    await win.waitFor({ state: 'visible' });
    await win.locator('.gtc-section').getByRole('button', { name: '运算定档' }).click();
    //77≥60 → C 合格；名次 1/1
    const row = win.locator('.gtc-table .el-table__row').filter({ hasText: '丁七' });
    await expect(row.locator('.el-tag').filter({ hasText: 'C 合格' })).toBeVisible();
    await expect(row).toContainText('1/1');
    await win.getByRole('button', { name: '取消' }).click();
  });

  test('F6b 比例池+同分溢出：段台账名额与逐人定档时间线', async ({ page }) => {
    await seedIndicator(page, {
      indkey: 'f6b_rank', name: '考评分_F6B',
      values: [{ valuekey: 'score', name: '分值', valuetype: '3', scale: 2 }],
    });
    await createProject(page, { name: '比例定档_F6B', prokey: 'f6b_rank' });
    await addEvalGroup(page, '民主测评', 'f6bce');
    await selectTreeNode(page, '民主测评');
    await setPanelWeight(page, 100);
    await addUnit(page, { name: '本人', key: 'f6bself', weight: 100, typeLabel: '本人' });
    await attachIndicator(page, PREFIX + '考评分_F6B');
    await setGitemWeight(page, PREFIX + '考评分_F6B', 100);

    //四人四票：100/90/90/70——乙二、丙三同分于 A 槽 50% 截断边界（名额 2）
    await selectTreeNode(page, '民主测评');
    await openTestDrawer(page);
    const roster: Array<[string, number]> = [['甲一', 100], ['乙二', 90], ['丙三', 90], ['丁四', 70]];
    for (const [name, score] of roster) {
      await addPerson(page, name);
      await fillScoreTicket(page, name, score);
    }
    //关抽屉（遮挡头部按钮）→向导二：达标线 0 全入池，A 50%，兜底 B，线下直定 D
    await page.locator('.ptd-handle').click();
    const grades = [
      { key: 'A', name: '优秀' },
      { key: 'B', name: '合格' },
      { key: 'D', name: '待改进' },
    ];
    await setGradeRankWizard(page, grades, {
      line: 0, below: 'D 待改进',
      slots: [{ grade: 'A 优秀', pct: 50 }], rest: 'B 合格',
    });

    //等次窗测试卡：草稿已保存→重开运算
    await page.getByRole('button', { name: '等次规则' }).click();
    const win = page.locator('.el-dialog:visible').filter({ hasText: '等次规则' }).last();
    await win.waitFor({ state: 'visible' });
    await win.locator('.gtc-section').getByRole('button', { name: '运算定档' }).click();
    await win.locator('.gtc-table .el-table__row').first().waitFor({ state: 'visible' });

    //段台账（R43 按档字典逐档列）：R0=4 入档 4；
    //A=比例槽 3 人/名额 2 同分溢出；B=兜底承接 1 人；D=线下直定档 0 人（非"未引用"）
    const seg = win.locator('.gtc-seg');
    await expect(seg).toContainText('参评 4 人');
    await expect(seg).toContainText('入档 4 人');
    const gradeChip = (label: string) =>
      seg.locator('.gg-cell').filter({ hasText: label });
    await expect(gradeChip('A 优秀')).toContainText('3人');
    await expect(gradeChip('A 优秀')).toContainText('名额 2');
    await expect(gradeChip('A 优秀')).toContainText('同分溢出');
    await expect(gradeChip('B 合格')).toContainText('1人');
    await expect(gradeChip('B 合格')).toContainText('兜底承接');
    const dChip = gradeChip('D 待改进');
    await expect(dChip).toContainText('0人');
    await expect(dChip).not.toContainText('规则未引用');

    //展开行看时间线。注意同分次级序=objkey 升序（Unicode：丙 U+4E19 < 乙 U+4E59），
    //90 分两人中丙三排在截断位（RATIO_KEEP），溢出位是乙二（TIED_OVERFLOW 同分并列
    //保留→A）；丁四=RATIO_PRESS 压入兜底槽→B。EP 展开内容也是 tr.el-table__row，
    //用「主行→紧邻兄弟展开行」精确定位防串台。
    //时间线文本不含人名，filter(hasText) 任何时候只命中该人主行（无需再按图标过滤）
    const mainRowOf = (name: string) =>
      win.locator('.gtc-table tbody tr.el-table__row')
        .filter({ hasText: name }).first();
    const expand = async (name: string) => {
      await mainRowOf(name).locator('.el-table__expand-icon').click();
      const panel = mainRowOf(name).locator('xpath=following-sibling::tr[1]');
      await panel.locator('.gtl').waitFor({ state: 'visible' });
      return panel;
    };

    const yiPanel = await expand('乙二');
    await expect(yiPanel.locator('.gtl')).toContainText('同分并列保留');
    await expect(yiPanel.locator('.gtl')).toContainText('A 优秀');

    const dingPanel = await expand('丁四');
    await expect(dingPanel.locator('.gtl')).toContainText('压入后名额');
    await expect(dingPanel.locator('.gtl')).toContainText('B 合格');

    await win.getByRole('button', { name: '取消' }).click();
  });
});
