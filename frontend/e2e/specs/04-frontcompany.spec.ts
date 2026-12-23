import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, addAggGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight, setGitemDynamic,
  setGroupFormula, addRefParam, closeValidation, runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-④ 前公司模板（00 号套，中高层半年版）：嵌套聚合+双列评分+动态行+负荷系数。
 * 总分 → 业绩表现(80,聚合) → [本职工作(70)/协同工作(30)两评价组]；管理能力(10)；职业素质(10)；
 * 本职组自评50+考核者50 双单元；重点工作指标开动态行（4 值：文本/长文本/工时数字/评分数字）+行聚合累加；
 * 四档等次 A≥90/B[80,90)/C[75,80)/D[0,75)。
 * 根公式先按原文 {grp.yj.total}*{sheet.coef}（负荷系数）——{sheet.} 为运行期变量，
 * 若定义期校验拦截则实测绕行（负荷系数改外部参数），绕行成本即 B-1 缺口定性数据。
 */
test.describe('L3 前公司模板真实录入', () => {
  const name = '中高层半年_L3';
  const prokey = 'l3_front';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('嵌套聚合+动态行+双列评分+负荷系数，校验零错误', async ({ page }) => {
    //指标库预置（API）：重点工作（动态行 4 值）+ 协同 + 管理能力 + 职业素质
    await seedIndicator(page, {
      indkey: 'l3_front_key', name: '重点工作_L3',
      values: [
        { valuekey: 'vt', name: '工作内容', valuetype: '2' },
        { valuekey: 'vg', name: '工作目标', valuetype: '2' },
        { valuekey: 'vh', name: '工时', valuetype: '3', scale: 0 },
        { valuekey: 'vs', name: '评分', valuetype: '3', scale: 1 },
      ],
      //多数字值必配得分公式（R23 得分四态）：评分值本身即得分，工时仅佐证
      scoreformula: `{grp.unit.item.${PREFIX}l3_front_key.vs}`,
    });
    await seedIndicator(page, {
      indkey: 'l3_front_xt', name: '协同工作_L3',
      values: [{ valuekey: 'vn', name: '达成度', valuetype: '3', scale: 2 }],
    });
    await seedIndicator(page, {
      indkey: 'l3_front_gl', name: '管理能力_L3',
      values: [{
        valuekey: 'vc', name: '评级', valuetype: '11', scale: 2,
        options: [
          { label: '优秀', value: 'opt_aaaaaaaa', score: 100 },
          { label: '良好', value: 'opt_bbbbbbbb', score: 85 },
          { label: '待改进', value: 'opt_cccccccc', score: 70 },
        ],
      }],
    });
    await seedIndicator(page, {
      indkey: 'l3_front_zy', name: '职业素质_L3',
      values: [{ valuekey: 'vn', name: '评分', valuetype: '3', scale: 1 }],
    });

    //建项目（半年·四档线+目标确认-3 工作日=周期开始前完成确认，R40 周期定义窗）并进设计页
    await createProject(page, {
      name, prokey, cycleLabel: '半年',
      needConfirm: true, confirmDays: -3,
      grades: [{ min: 90 }, { min: 80, max: 90 }, { min: 75, max: 80 }, { max: 75 }],
    });
    //读回断言：重开周期定义窗，开关在+期限=-3（R40 迁窗后配置面回归锚点）
    {
      await page.getByRole('button', { name: '周期定义' }).click();
      const dlg = page.locator('.el-dialog:visible').filter({ hasText: '周期定义' }).last();
      await dlg.waitFor({ state: 'visible' });
      const switchEl = dlg.locator('.el-form-item').filter({ hasText: '确认开关' }).locator('.el-switch');
      await expect(switchEl).toHaveClass(/is-checked/);
      await expect(dlg.locator('.el-form-item').filter({ hasText: '确认期限' })
        .locator('input')).toHaveValue('-3');
      await dlg.locator('.el-dialog__headerbtn').click();
      await dlg.waitFor({ state: 'hidden' });
    }

    //组树：业绩表现(聚合) → 本职/协同；管理/素质挂根
    await addAggGroup(page, '业绩表现', 'yj');
    await selectTreeNode(page, '业绩表现');
    await addEvalGroup(page, '本职工作', 'g_bz');
    await selectTreeNode(page, '业绩表现');
    await addEvalGroup(page, '协同工作', 'g_xt');
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '管理能力', 'g_gl');
    await selectTreeNode(page, '总分');
    await addEvalGroup(page, '职业素质', 'g_zy');

    //本职工作(70)：自评50+考核者50 双列评分；重点工作动态行+行聚合累加
    await selectTreeNode(page, '本职工作');
    await setPanelWeight(page, 70);
    await addUnit(page, { name: '自评', key: 'u_self', weight: 50, typeLabel: '本人' });
    await addUnit(page, { name: '考核者评', key: 'u_mgr', weight: 50, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '重点工作_L3');
    await setGitemWeight(page, PREFIX + '重点工作_L3', 100);
    await setGitemDynamic(page, PREFIX + '重点工作_L3', '累加');

    //协同工作(30)：单单元+数字指标
    await selectTreeNode(page, '协同工作');
    await setPanelWeight(page, 30);
    await addUnit(page, { name: '考核者评', key: 'u_xt', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '协同工作_L3');
    await setGitemWeight(page, PREFIX + '协同工作_L3', 100);

    //管理能力(10)+职业素质(10)
    await selectTreeNode(page, '管理能力');
    await setPanelWeight(page, 10);
    await addUnit(page, { name: '考核者评', key: 'u_gl', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '管理能力_L3');
    await setGitemWeight(page, PREFIX + '管理能力_L3', 100);
    await selectTreeNode(page, '职业素质');
    await setPanelWeight(page, 10);
    await addUnit(page, { name: '考核者评', key: 'u_zy', weight: 100, typeLabel: '直属上级' });
    await attachIndicator(page, PREFIX + '职业素质_L3');
    await setGitemWeight(page, PREFIX + '职业素质_L3', 100);

    //根公式先按模板原文：{grp.yj.total}*{sheet.coef}（负荷系数）
    await selectTreeNode(page, '总分');
    await setGroupFormula(page, '{grp.yj.total}*{sheet.coef}');

    await runValidation(page);
    const first = await validationSummary(page);
    console.log('[l3-04] 根公式含 {sheet.coef} 首次校验摘要:', first);
    if (first.includes('未发现错误')) {
      //负荷系数变量定义期即放行（超出预期，记录为发现）
      test.info().annotations.push({ type: 'note', description: '{sheet.coef} 定义期未被拦截' });
      return;
    }
    //预期路径：{sheet.} 为运行期变量域，定义期校验拦截 → 实测绕行：
    //负荷系数改外部参数（本人历史周期实例，缺省值兜底），公式引用 {param.本项目}
    await closeValidation(page);
    await selectTreeNode(page, '职业素质');
    await addRefParam(page, PREFIX + name, '取最近（取最近一个完成实例）');
    await selectTreeNode(page, '总分');
    await setGroupFormula(page, `{grp.yj.total}*{param.${PREFIX + prokey}}`);

    await runValidation(page);
    const summary = await validationSummary(page);
    expect(summary).toContain('未发现错误');
  });
});
