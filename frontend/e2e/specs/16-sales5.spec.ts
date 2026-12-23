import { test, expect } from '@playwright/test';
import { uiLogin } from '../helpers/auth';
import { seedIndicator, teardownE2E } from '../helpers/api';
import {
  createProject, addEvalGroup, selectTreeNode, setPanelWeight,
  addUnit, attachIndicator, setGitemWeight,
  runValidation, validationSummary,
} from '../helpers/ui';
import { PREFIX } from '../helpers/env';

/**
 * L3-⑯ 销售五因子（15 号套，比率公式与线性扣分验证套）。
 * 月度 NOGRADE（月计分季发奖）；五评价组 20/40/30/5/5：
 * 收益率=双值比率公式 20+(盈余/销售额)/0.001*1.5；完成率=40*实际/目标；
 * 回收期=30-超期天数*0.5（可负）；呆账率=case_range 分档；事务管理=报表迟送扣分；
 * 单元=销售主管+自评；校验零错误。
 */
test.describe('L3 销售五因子真实录入', () => {
  const name = '销售五因子_L3';
  const prokey = 'l3_sf';

  test.beforeEach(async ({ page }) => {
    await uiLogin(page);
    await teardownE2E(page);
  });

  test.afterEach(async ({ page }) => {
    await teardownE2E(page);
  });

  test('五因子比率公式+线性扣分+case_range，校验零错误', async ({ page }) => {
    const P = PREFIX + 'l3_sf_';
    await seedIndicator(page, {
      indkey: 'l3_sf_profit', name: '收益率_L3',
      values: [
        { valuekey: 'surplus', name: '盈余额', valuetype: '3', scale: 2 },
        { valuekey: 'sales', name: '销售额', valuetype: '3', scale: 2 },
      ],
      scoreformula: `20+({grp.unit.item.${P}profit.surplus}/{grp.unit.item.${P}profit.sales})/0.001*1.5`,
    });
    await seedIndicator(page, {
      indkey: 'l3_sf_done', name: '销售完成率_L3',
      values: [
        { valuekey: 'actual', name: '实际净销售额', valuetype: '3', scale: 2 },
        { valuekey: 'goal', name: '目标额', valuetype: '3', scale: 2 },
      ],
      scoreformula: `40*{grp.unit.item.${P}done.actual}/{grp.unit.item.${P}done.goal}`,
    });
    await seedIndicator(page, {
      indkey: 'l3_sf_back', name: '货款回收期_L3',
      values: [{ valuekey: 'days', name: '超期天数', valuetype: '3', scale: 0 }],
      scoreformula: `30-{grp.unit.item.${P}back.days}*0.5`,
    });
    await seedIndicator(page, {
      indkey: 'l3_sf_bad', name: '呆账率_L3',
      values: [{ valuekey: 'pct', name: '呆账率%', valuetype: '3', scale: 2 }],
      scoreformula:
        `case_range({grp.unit.item.${P}bad.pct},5,0.001,3,0.002,0,0.01,0)`,
    });
    await seedIndicator(page, {
      indkey: 'l3_sf_office', name: '事务管理_L3',
      values: [{ valuekey: 'late', name: '报表迟送次数', valuetype: '3', scale: 0 }],
      scoreformula: `5-{grp.unit.item.${P}office.late}*1`,
    });

    //建项目（月度不定档——创建默认即不定档）并进设计页
    await createProject(page, { name, prokey, cycleLabel: '月度' });

    const groups: [string, string, string, number][] = [
      ['收益率', 'g_profit', '收益率_L3', 20],
      ['销售完成率', 'g_done', '销售完成率_L3', 40],
      ['货款回收期', 'g_back', '货款回收期_L3', 30],
      ['呆账率', 'g_bad', '呆账率_L3', 5],
      ['事务管理', 'g_office', '事务管理_L3', 5],
    ];
    for (const [gname, gkey, ind, weight] of groups) {
      await selectTreeNode(page, '总分');
      await addEvalGroup(page, gname, gkey);
      await selectTreeNode(page, gname);
      await setPanelWeight(page, weight);
      await addUnit(page, { name: '自评', key: 'u_s_' + gkey.replace('g_', ''), weight: 30, typeLabel: '本人' });
      await addUnit(page, { name: '销售主管评', key: 'u_m_' + gkey.replace('g_', ''), weight: 70, typeLabel: '直属上级' });
      await attachIndicator(page, PREFIX + ind);
      await setGitemWeight(page, PREFIX + ind, 100);
    }

    await runValidation(page);
    expect(await validationSummary(page)).toContain('未发现错误');
  });
});
